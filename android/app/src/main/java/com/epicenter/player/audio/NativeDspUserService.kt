package com.epicenter.player.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.os.Bundle
import android.os.Process
import androidx.annotation.Keep
import com.epicenter.player.dsp.DspChain
import com.epicenter.player.dsp.Settings
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Shizuku user-service: corre con identidad shell (ADB), registra una AudioPolicy
 * de loopback y procesa los streams redirigidos con el mismo DspChain del reproductor.
 */
class NativeDspUserService : IGlobalDspService.Stub() {

    private var context: Context? = null
    private val running = AtomicBoolean(false)
    private val chain = DspChain(liveTaps = false)
    @Volatile private var status = "Servicio nativo listo."
    @Volatile private var worker: Thread? = null

    private var audioManager: Any? = null
    private var audioPolicy: Any? = null
    private var input: AudioRecord? = null
    private var output: AudioTrack? = null

    constructor() {}

    @Keep
    constructor(context: Context) : this() {
        this.context = context
    }

    override fun setSettings(bundle: Bundle) {
        try {
            bundle.classLoader = Settings::class.java.classLoader
            @Suppress("DEPRECATION")
            val next = bundle.getSerializable("settings") as? Settings
                ?: throw IllegalArgumentException("No llegaron los ajustes DSP.")
            chain.settings = next
            chain.applyVolume = false
            status = "Ajustes de Epicenter sincronizados."
        } catch (e: Exception) {
            status = "No pude leer los ajustes: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    override fun start(): String {
        if (running.get()) return status
        return try {
            val ctx = context ?: throw IllegalStateException(
                "Shizuku API 13 o posterior es necesaria para iniciar el servicio."
            )
            chain.configure(SAMPLE_RATE)
            chain.applyVolume = false

            val (policy, mix, manager) = createLoopbackPolicy(ctx)
            audioManager = manager
            audioPolicy = policy

            val record = policy.javaClass
                .getMethod("createAudioRecordSink", mix.javaClass)
                .invoke(policy, mix) as? AudioRecord
                ?: throw IllegalStateException("Android no creó el canal de captura de audio.")

            val outBuffer = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(BLOCK_FRAMES * 4 * 4)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(outBuffer)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                track.release()
                throw IllegalStateException("El canal de captura no se inicializó.")
            }
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                record.release()
                track.release()
                throw IllegalStateException("La salida de audio no se inicializó.")
            }

            input = record
            output = track
            record.startRecording()
            track.play()

            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IllegalStateException("Android no permitió iniciar la captura de audio.")
            }

            running.set(true)
            worker = Thread({ processAudio(record, track) }, "Epicenter-NativeDSP").apply {
                priority = Thread.MAX_PRIORITY
                start()
            }
            status = "DSP global activo: mezcla conectada al motor Epicenter."
            status
        } catch (e: Exception) {
            stopInternal()
            status = "ERROR: ${e.message ?: e.javaClass.simpleName}"
            status
        }
    }

    override fun stop() {
        stopInternal()
        status = "DSP global detenido."
    }

    override fun isRunning(): Boolean = running.get()

    override fun getStatus(): String = status

    private fun createLoopbackPolicy(ctx: Context): Triple<Any, Any, Any> {
        val manager = ctx.getSystemService(Context.AUDIO_SERVICE)
            ?: throw IllegalStateException("No se pudo obtener AudioManager.")

        val ruleClass = Class.forName("android.media.audiopolicy.AudioMixingRule")
        val ruleBuilderClass = Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder")
        val ruleBuilder = ruleBuilderClass.getConstructor().newInstance()
        val usageRule = ruleClass.getField("RULE_MATCH_ATTRIBUTE_USAGE").getInt(null)

        val addRule = ruleBuilderClass.getMethod(
            "addRule", AudioAttributes::class.java, Int::class.javaPrimitiveType!!
        )
        listOf(
            AudioAttributes.USAGE_UNKNOWN,
            AudioAttributes.USAGE_MEDIA,
            AudioAttributes.USAGE_GAME
        ).forEach { usage ->
            val attributes = AudioAttributes.Builder().setUsage(usage).build()
            addRule.invoke(ruleBuilder, attributes, usageRule)
        }

        // Excluye la propia salida de Epicenter para evitar realimentación del loopback.
        val matchUid = ruleClass.getField("RULE_MATCH_UID").getInt(null)
        ruleBuilderClass.getMethod(
            "excludeMixRule", Int::class.javaPrimitiveType!!, Any::class.java
        ).invoke(ruleBuilder, matchUid, Process.myUid())

        val rule = ruleBuilderClass.getMethod("build").invoke(ruleBuilder)
        val mixClass = Class.forName("android.media.audiopolicy.AudioMix")
        val mixBuilderClass = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
        val mixBuilder = mixBuilderClass.getConstructor(ruleClass).newInstance(rule)
        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build()
        mixBuilderClass.getMethod("setFormat", AudioFormat::class.java)
            .invoke(mixBuilder, format)
        val loopbackFlag = mixClass.getField("ROUTE_FLAG_LOOP_BACK").getInt(null)
        mixBuilderClass.getMethod("setRouteFlags", Int::class.javaPrimitiveType!!)
            .invoke(mixBuilder, loopbackFlag)
        val mix = mixBuilderClass.getMethod("build").invoke(mixBuilder)

        val policyClass = Class.forName("android.media.audiopolicy.AudioPolicy")
        val policyBuilderClass = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")
        val policyBuilder = policyBuilderClass.getConstructor(Context::class.java).newInstance(ctx)
        policyBuilderClass.getMethod("addMix", mixClass).invoke(policyBuilder, mix)
        val policy = policyBuilderClass.getMethod("build").invoke(policyBuilder)

        val result = manager.javaClass
            .getMethod("registerAudioPolicy", policyClass)
            .invoke(manager, policy) as Int
        if (result != 0) {
            throw IllegalStateException("No se pudo registrar la política de audio (código $result).")
        }
        return Triple(policy, mix, manager)
    }

    private fun processAudio(record: AudioRecord, track: AudioTrack) {
        val inputShorts = ShortArray(BLOCK_FRAMES * 2)
        val outputShorts = ShortArray(BLOCK_FRAMES * 2)
        val left = FloatArray(BLOCK_FRAMES)
        val right = FloatArray(BLOCK_FRAMES)

        try {
            while (running.get()) {
                val read = record.read(inputShorts, 0, inputShorts.size, AudioRecord.READ_BLOCKING)
                if (read < 0) throw IllegalStateException("AudioRecord devolvió $read.")
                val frames = (read / 2).coerceAtMost(BLOCK_FRAMES)
                if (frames == 0) continue

                for (i in 0 until frames) {
                    left[i] = inputShorts[i * 2] / 32768f
                    right[i] = inputShorts[i * 2 + 1] / 32768f
                }

                chain.process(left, right, frames)

                for (i in 0 until frames) {
                    outputShorts[i * 2] = toPcm16(left[i])
                    outputShorts[i * 2 + 1] = toPcm16(right[i])
                }

                val written = track.write(
                    outputShorts, 0, frames * 2, AudioTrack.WRITE_BLOCKING
                )
                if (written < 0) throw IllegalStateException("AudioTrack devolvió $written.")
            }
        } catch (e: Exception) {
            if (running.get()) {
                status = "ERROR durante DSP global: ${e.message ?: e.javaClass.simpleName}"
                stopInternal()
            }
        }
    }

    private fun toPcm16(sample: Float): Short =
        (sample.coerceIn(-1f, 1f) * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()

    private fun stopInternal() {
        running.set(false)
        try { input?.stop() } catch (_: Exception) { }
        try { worker?.join(350) } catch (_: Exception) { }
        worker = null
        try { input?.release() } catch (_: Exception) { }
        input = null
        try { output?.pause() } catch (_: Exception) { }
        try { output?.flush() } catch (_: Exception) { }
        try { output?.stop() } catch (_: Exception) { }
        try { output?.release() } catch (_: Exception) { }
        output = null
        val manager = audioManager
        val policy = audioPolicy
        if (manager != null && policy != null) {
            try {
                manager.javaClass.getMethod(
                    "unregisterAudioPolicy", policy.javaClass
                ).invoke(manager, policy)
            } catch (_: Exception) { }
        }
        audioManager = null
        audioPolicy = null
    }

    override fun destroy() {
        stopInternal()
        System.exit(0)
    }

    companion object {
        private const val SAMPLE_RATE = 48_000
        private const val BLOCK_FRAMES = 512
    }
}
