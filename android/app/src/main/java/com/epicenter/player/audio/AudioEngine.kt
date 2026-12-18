package com.epicenter.player.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import com.epicenter.player.dsp.BassAnalysis
import com.epicenter.player.dsp.BassAnalyzer
import com.epicenter.player.dsp.AutoTuner
import com.epicenter.player.dsp.CustomEqPreset
import com.epicenter.player.dsp.DspChain
import com.epicenter.player.dsp.EpicenterPreset
import com.epicenter.player.dsp.EqState
import com.epicenter.player.dsp.OutputKind
import com.epicenter.player.dsp.Settings
import com.epicenter.player.dsp.SpectrumAnalyzer
import com.epicenter.player.library.MusicLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.log10

/** Lo que dibuja la pantalla digital en cada cuadro. Inmutable: se cambia el objeto completo. */
class DisplayFrame(
    val bars: FloatArray,
    val peakLeftDb: Float,
    val peakRightDb: Float,
    val lowBandDb: Float,
    val woofer: Float,
    val beatTick: Int,
    val beatStrength: Float,
    val epicenterLevel: Float
) {
    companion object {
        const val BAR_COUNT = 36
        val EMPTY = DisplayFrame(FloatArray(BAR_COUNT), -80f, -80f, -80f, 0f, 0, 0f, 0f)
    }
}

/** El motor: reproductor, DSP, ajustes, temporizador, análisis, auto-tune y exportar. */
@UnstableApi
class AudioEngine(private val context: Context) {

    companion object {
        val sleepOptions = listOf(15, 30, 45, 60, 90)
    }

    val chain = DspChain()
    private val processor = DspAudioProcessor(chain)
    private val store = SettingsStore(context)
    val nativeDsp = NativeDspController(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    lateinit var library: MusicLibrary

    val player: ExoPlayer

    /** Lo que ve el sistema (notificación, bluetooth): "siguiente" y "anterior" usan la cola. */
    val sessionPlayer: Player

    // ---- Estado visible ----
    var settings by mutableStateOf(store.loadSettings()); private set
    var customEqPresets by mutableStateOf(store.loadCustomPresets()); private set

    var isPlaying by mutableStateOf(false); private set
    var position by mutableStateOf(0.0); private set
    var duration by mutableStateOf(0.0); private set
    var title by mutableStateOf(""); private set
    var artist by mutableStateOf(""); private set
    var hasTrack by mutableStateOf(false); private set

    var outputKind by mutableStateOf(OutputKind.SPEAKER); private set

    var frame by mutableStateOf(DisplayFrame.EMPTY); private set
    var bassMix by mutableStateOf(FloatArray(BassAnalyzer.POINT_COUNT)); private set
    var bassSub by mutableStateOf(FloatArray(BassAnalyzer.POINT_COUNT)); private set
    var subPeakDb by mutableFloatStateOf(-90f); private set
    var subNoteHz by mutableFloatStateOf(0f); private set
    var trackedHz by mutableFloatStateOf(0f); private set

    /** La pantalla del Epicenter lo prende para que se calcule la lupa del grave. */
    @Volatile var wantsBass = false

    var sleepMinutes by mutableIntStateOf(0); private set
    var sleepRemaining by mutableIntStateOf(0); private set

    var isAutoTuning by mutableStateOf(false); private set
    var autoTuneMessage by mutableStateOf<String?>(null); private set

    var exportProgress by mutableStateOf<Float?>(null); private set
    var exportResult by mutableStateOf<ExportResult?>(null); private set
    var exportError by mutableStateOf<String?>(null); private set
    var exportFormat by mutableStateOf(ExportFormat.values().getOrElse(store.exportFormat) { ExportFormat.M4A }); private set

    val currentTime: Double get() = player.currentPosition / 1000.0

    private var currentFile: File? = null
    private var profiles: MutableMap<OutputKind, Settings> = store.loadProfiles().toMutableMap()

    private var tickerJob: Job? = null
    private var sleepJob: Job? = null
    private var saveJob: Job? = null
    private var analyzing = false

    private val spectrum = SpectrumAnalyzer()
    private val bassMixAnalyzer = BassAnalyzer()
    private val bassSubAnalyzer = BassAnalyzer()
    private val mixBuffer = FloatArray(BassAnalyzer.FFT_SIZE)
    private val subBuffer = FloatArray(BassAnalyzer.FFT_SIZE)
    private val spectrumIn = FloatArray(SpectrumAnalyzer.FFT_SIZE)
    private var smoothBars = FloatArray(DisplayFrame.BAR_COUNT)
    private var smoothMix = FloatArray(BassAnalyzer.POINT_COUNT)
    private var smoothSub = FloatArray(BassAnalyzer.POINT_COUNT)

    init {
        chain.settings = settings
        nativeDsp.syncSettings(settings)

        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                // Buffer corto (~120–200 ms) para que las gráficas vayan con lo que se oye
                val buffers = DefaultAudioTrackBufferSizeProvider.Builder()
                    .setMinPcmBufferDurationUs(120_000)
                    .setMaxPcmBufferDurationUs(200_000)
                    .build()
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(processor))
                    .setAudioTrackBufferSizeProvider(buffers)
                    .build()
            }
        }

        player = ExoPlayer.Builder(context, renderers)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) startTicker() else stopTicker()
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) duration = player.duration.coerceAtLeast(0) / 1000.0
                if (state == Player.STATE_ENDED) library.trackFinished(this@AudioEngine)
            }

            override fun onPlayerError(error: PlaybackException) {
                val cause = error.cause
                val detail = (cause?.javaClass?.simpleName ?: "") + " " + (cause?.message ?: error.message ?: "")
                library.showToast("No pude reproducir: ${error.errorCodeName} $detail".take(220), 12000)
            }
        })

        sessionPlayer = object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands =
                super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()

            override fun isCommandAvailable(command: Int): Boolean =
                command == Player.COMMAND_SEEK_TO_NEXT || command == Player.COMMAND_SEEK_TO_PREVIOUS ||
                    command == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM || command == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ||
                    super.isCommandAvailable(command)

            override fun hasNextMediaItem(): Boolean = true
            override fun hasPreviousMediaItem(): Boolean = true
            override fun seekToNext() = library.playNext(this@AudioEngine)
            override fun seekToNextMediaItem() = library.playNext(this@AudioEngine)
            override fun seekToPrevious() = library.playPrevious(this@AudioEngine)
            override fun seekToPreviousMediaItem() = library.playPrevious(this@AudioEngine)
        }

        audioManager.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = detectOutput()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = detectOutput()
        }, null)
        detectOutput(initial = true)
    }

    // ---------------------------------------------------------------------------------------
    // Reproducción
    // ---------------------------------------------------------------------------------------

    fun load(file: File, songTitle: String, songArtist: String) {
        currentFile = file
        title = songTitle
        artist = songArtist
        hasTrack = true
        position = 0.0
        duration = 0.0
        autoTuneMessage = null
        val item = MediaItem.Builder()
            .setUri(Uri.fromFile(file))
            .setMediaMetadata(MediaMetadata.Builder().setTitle(songTitle).setArtist(songArtist).build())
            .build()
        player.setMediaItem(item)
        player.prepare()
    }

    fun play() {
        if (!hasTrack) return
        player.play()
    }

    fun pause() {
        player.pause()
    }

    fun toggle() {
        if (player.isPlaying) pause() else play()
    }

    fun seekTo(seconds: Double) {
        player.seekTo((seconds * 1000).toLong().coerceAtLeast(0))
        position = seconds
        if (!player.isPlaying) chain.clearTaps()
    }

    /** Se acabó la última canción de la cola: se queda lista al principio, en pausa. */
    fun finishedLast() {
        player.pause()
        player.seekTo(0)
        position = 0.0
    }

    // ---------------------------------------------------------------------------------------
    // Ajustes
    // ---------------------------------------------------------------------------------------

    fun update(change: (Settings) -> Settings) {
        val next = change(settings)
        if (next == settings) return
        settings = next
        chain.settings = next
        nativeDsp.syncSettings(next)
        if (next.profilesEnabled) profiles[outputKind] = next
        scheduleSave()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(400)
            store.saveSettings(settings)
            store.saveProfiles(profiles)
        }
    }

    fun setVolume(v: Float) = update { it.copy(volume = v.coerceIn(0f, 1f)) }

    fun resetEqualizer() = update { it.withEq(EqState.flat()).copy(eqEnabled = true) }

    fun resetEpicenter() = update { EpicenterPreset.balanced.applyTo(it).copy(epEnabled = true) }

    fun resetEffects() = update {
        it.copy(
            wideEnabled = false, wideAmount = 1.4f,
            surEnabled = false, surMode = 0, surAmount = 0.7f, surAmbience = 0.5f, surSpeed = 40f,
            concertEnabled = false, concertRow = 0.35f, concertRoom = 0.6f, concertCrowd = 0.5f
        )
    }

    fun saveCustomPreset(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        customEqPresets = customEqPresets + CustomEqPreset(UUID.randomUUID().toString(), clean, settings.eqState())
        store.saveCustomPresets(customEqPresets)
    }

    fun deleteCustomPreset(id: String) {
        customEqPresets = customEqPresets.filter { it.id != id }
        store.saveCustomPresets(customEqPresets)
    }

    fun chooseExportFormat(format: ExportFormat) {
        exportFormat = format
        store.exportFormat = format.ordinal
    }

    // ---------------------------------------------------------------------------------------
    // Salida de audio y perfiles
    // ---------------------------------------------------------------------------------------

    private fun detectOutput(initial: Boolean = false) {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        fun has(vararg types: Int) = devices.any { it.type in types }
        val kind = when {
            has(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET) -> OutputKind.BLUETOOTH
            has(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_USB_HEADSET) -> OutputKind.WIRED
            has(AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY, AudioDeviceInfo.TYPE_HDMI,
                AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL, AudioDeviceInfo.TYPE_DOCK) -> OutputKind.OTHER
            else -> OutputKind.SPEAKER
        }
        if (kind == outputKind && !initial) return
        outputKind = kind
        applyProfile(kind)
    }

    /** Si los perfiles están activos, carga lo guardado para esta salida (menos volumen y limiter). */
    private fun applyProfile(kind: OutputKind) {
        val current = settings
        if (!current.profilesEnabled) return
        val saved = profiles[kind]
        if (saved == null) {
            profiles[kind] = current
            scheduleSave()
            return
        }
        val next = saved.copy(volume = current.volume, limiterEnabled = current.limiterEnabled, profilesEnabled = true)
        settings = next
        chain.settings = next
        scheduleSave()
    }

    // ---------------------------------------------------------------------------------------
    // Temporizador de apagado
    // ---------------------------------------------------------------------------------------

    fun cycleSleepTimer() {
        val index = sleepOptions.indexOf(sleepMinutes)
        when {
            sleepMinutes == 0 -> setSleepTimer(sleepOptions[0])
            index >= 0 && index + 1 < sleepOptions.size -> setSleepTimer(sleepOptions[index + 1])
            else -> setSleepTimer(null)
        }
    }

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        sleepJob = null
        chain.fade = 1f
        if (minutes == null) {
            sleepMinutes = 0
            sleepRemaining = 0
            return
        }
        sleepMinutes = minutes
        val deadline = System.currentTimeMillis() + minutes * 60_000L
        sleepRemaining = minutes * 60
        sleepJob = scope.launch {
            while (isActive) {
                delay(500)
                val remaining = (deadline - System.currentTimeMillis()) / 1000.0
                sleepRemaining = remaining.coerceAtLeast(0.0).toInt()
                if (remaining in 0.0..10.0) {
                    chain.fade = (remaining / 10.0).toFloat()
                } else if (remaining <= 0) {
                    pause()
                    setSleepTimer(null)
                    return@launch
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Ajuste automático del epicenter
    // ---------------------------------------------------------------------------------------

    fun autoAdjustEpicenter() {
        val file = currentFile ?: return
        if (isAutoTuning) return
        isAutoTuning = true
        autoTuneMessage = null
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                val data = AutoTuneReader.chunks(file)
                if (data == null) null else AutoTuner.analyze(data.first, data.second)
            }
            isAutoTuning = false
            if (result != null) {
                update { it.copy(epSweep = result.sweep, epPower = result.power) }
                autoTuneMessage = "Listo: sweep ${result.sweep.toInt()} Hz y potencia +${result.power.toInt()} dB"
            } else {
                autoTuneMessage = "No pude analizar esta canción"
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Exportar
    // ---------------------------------------------------------------------------------------

    fun startExport() {
        val file = currentFile ?: return
        if (exportProgress != null) return
        exportProgress = 0f
        exportResult = null
        exportError = null
        val snapshot = settings
        val format = exportFormat
        val name = title
        scope.launch {
            try {
                val result = Exporter.export(context, file, name, snapshot, format) { p ->
                    scope.launch { exportProgress = p }
                }
                exportResult = result
            } catch (e: Exception) {
                exportError = e.message ?: "No se pudo exportar"
            }
            exportProgress = null
        }
    }

    fun clearExport() {
        exportResult = null
        exportError = null
    }

    // ---------------------------------------------------------------------------------------
    // Análisis para las pantallas
    // ---------------------------------------------------------------------------------------

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                position = player.currentPosition / 1000.0
                if (duration <= 0.0 && player.duration > 0) duration = player.duration / 1000.0
                if (!analyzing) {
                    analyzing = true
                    launch(Dispatchers.Default) {
                        try { analyze() } finally { analyzing = false }
                    }
                }
                delay(33)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
        position = player.currentPosition / 1000.0
        // Deja que se apaguen las gráficas
        scope.launch {
            delay(150)
            if (!player.isPlaying) {
                chain.clearTaps()
                smoothBars = FloatArray(DisplayFrame.BAR_COUNT)
                smoothMix = FloatArray(BassAnalyzer.POINT_COUNT)
                smoothSub = FloatArray(BassAnalyzer.POINT_COUNT)
                frame = DisplayFrame.EMPTY
                bassMix = smoothMix
                bassSub = smoothSub
                subPeakDb = -90f
                subNoteHz = 0f
                trackedHz = 0f
            }
        }
    }

    private fun analyze() {
        val rate = chain.sampleRate
        chain.snapshotMix(spectrumIn, SpectrumAnalyzer.FFT_SIZE)
        val bars = FloatArray(DisplayFrame.BAR_COUNT)
        spectrum.bars(spectrumIn, SpectrumAnalyzer.FFT_SIZE, rate, DisplayFrame.BAR_COUNT, bars)
        val next = FloatArray(DisplayFrame.BAR_COUNT) { maxOf(bars[it], smoothBars[it] * 0.78f) }
        smoothBars = next
        var lows = 0f
        for (i in 0 until 8) lows += next[i]

        val m = chain.meter
        val newFrame = DisplayFrame(
            next, m.peakLeftDB, m.peakRightDB, m.lowBandDB, m.woofer, m.beatTick, m.beatStrength, lows / 8f
        )

        var mixOut: FloatArray? = null
        var subOut: FloatArray? = null
        var note = subNoteHz
        if (wantsBass) {
            val got = chain.snapshotMix(mixBuffer, BassAnalyzer.FFT_SIZE)
            bassMixAnalyzer.analyze(mixBuffer, got, rate)?.let { a ->
                mixOut = FloatArray(a.points.size) { maxOf(a.points[it], smoothMix[it] * 0.85f) }
                smoothMix = mixOut!!
            }
            val gotSub = chain.snapshotSub(subBuffer, BassAnalyzer.FFT_SIZE)
            bassSubAnalyzer.analyze(subBuffer, gotSub, rate)?.let { a ->
                subOut = FloatArray(a.points.size) { maxOf(a.points[it], smoothSub[it] * 0.85f) }
                smoothSub = subOut!!
                note = if (a.peakDB > -75f) a.peakHz else 0f
            }
        }
        val peak = chain.epicenterPeak
        val peakDb = if (peak > 0.00002f) 20f * log10(peak) else -90f
        val hz = chain.trackedHz

        frame = newFrame
        mixOut?.let { bassMix = it }
        subOut?.let { bassSub = it }
        subPeakDb = peakDb
        subNoteHz = note
        trackedHz = hz
    }
}
