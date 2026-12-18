package com.epicenter.player.audio

import android.content.Context
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

data class GlobalEqBand(
    val index: Int,
    val frequencyHz: Int,
    val gainDb: Float
)

/**
 * Ecualizador global opcional del sistema (sesión de salida 0).
 * Android marca esta conexión como obsoleta y algunos fabricantes no la permiten.
 */
class GlobalAudioEffects(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "epicenter_global_audio",
        Context.MODE_PRIVATE
    )
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null

    var isEnabled by mutableStateOf(false)
        private set
    var isSupported by mutableStateOf<Boolean?>(null)
        private set
    var statusMessage by mutableStateOf(
        "Desactivado. Actívalo para comprobar si el sistema permite procesar la mezcla global."
    )
        private set
    var bands by mutableStateOf<List<GlobalEqBand>>(emptyList())
        private set
    var minGainDb by mutableFloatStateOf(-12f)
        private set
    var maxGainDb by mutableFloatStateOf(12f)
        private set
    var bassBoostAvailable by mutableStateOf(false)
        private set
    var bassBoostPercent by mutableFloatStateOf(
        prefs.getInt("bass_percent", 0).toFloat().coerceIn(0f, 100f)
    )
        private set

    init {
        if (prefs.getBoolean("enabled", false)) setEnabled(true)
    }

    fun setEnabled(enable: Boolean) {
        if (!enable) {
            try {
                equalizer?.enabled = false
                bassBoost?.enabled = false
            } catch (_: Exception) { }
            isEnabled = false
            prefs.edit().putBoolean("enabled", false).apply()
            statusMessage = "Audio global desactivado."
            return
        }

        try {
            val effect = equalizer ?: Equalizer(0, 0).also { equalizer = it }
            if (effect.state != AudioEffect.STATE_INITIALIZED) {
                throw IllegalStateException("Android no inicializó el ecualizador global.")
            }
            if (!effect.hasControl()) {
                throw IllegalStateException("Otro servicio de audio tiene el control del ecualizador global.")
            }
            val count = effect.numberOfBands.toInt()
            if (count <= 0) throw IllegalStateException("El dispositivo no expone bandas globales.")
            val range = effect.bandLevelRange
            if (range.size < 2 || range[1] <= range[0]) {
                throw IllegalStateException("El sistema devolvió un rango de ecualización inválido.")
            }
            minGainDb = range[0].toFloat() / 100f
            maxGainDb = range[1].toFloat() / 100f

            val nextBands = (0 until count).map { index ->
                val saved = prefs.getFloat("band_$index", Float.NaN)
                val current = if (saved.isNaN()) effect.getBandLevel(index.toShort()).toFloat() / 100f else saved
                val frequency = (effect.getCenterFreq(index.toShort()) / 1000).coerceAtLeast(1)
                GlobalEqBand(index, frequency, current.coerceIn(minGainDb, maxGainDb))
            }
            nextBands.forEach { band ->
                val level = (band.gainDb * 100f).roundToInt()
                    .coerceIn(range[0].toInt(), range[1].toInt()).toShort()
                effect.setBandLevel(band.index.toShort(), level)
            }

            effect.enabled = true
            if (!effect.enabled) throw IllegalStateException("Android no permitió activar el ecualizador global.")
            bands = nextBands
            isSupported = true
            isEnabled = true
            prefs.edit().putBoolean("enabled", true).apply()
            activateBassBoostIfAvailable()
            statusMessage = "Activo: ecualizador conectado a la mezcla global del sistema."
        } catch (e: SecurityException) {
            fail("Android denegó el permiso para modificar el audio global.")
        } catch (e: Exception) {
            fail(e.message ?: "Este dispositivo no admite el ecualizador global.")
        }
    }

    fun setBandGain(index: Int, gainDb: Float) {
        val effect = equalizer ?: return
        if (!isEnabled || !effect.hasControl() || index !in bands.indices) return
        val value = gainDb.coerceIn(minGainDb, maxGainDb)
        try {
            effect.setBandLevel(index.toShort(), (value * 100f).roundToInt().toShort())
            bands = bands.map { band -> if (band.index == index) band.copy(gainDb = value) else band }
            prefs.edit().putFloat("band_$index", value).apply()
        } catch (e: Exception) {
            statusMessage = "Se perdió el control del ecualizador global: ${e.message ?: "error"}"
        }
    }

    fun setBassBoost(percent: Float) {
        val value = percent.coerceIn(0f, 100f)
        bassBoostPercent = value
        prefs.edit().putInt("bass_percent", value.roundToInt()).apply()
        if (!isEnabled) return
        try {
            val effect = bassBoost ?: BassBoost(0, 0).also { bassBoost = it }
            if (effect.state != AudioEffect.STATE_INITIALIZED || !effect.hasControl() || !effect.strengthSupported) {
                bassBoostAvailable = false
                statusMessage = "Ecualizador global activo; el refuerzo de bajos global no está disponible."
                return
            }
            bassBoostAvailable = true
            effect.setStrength((value * 10f).roundToInt().coerceIn(0, 1000).toShort())
            effect.enabled = value > 0f
        } catch (_: Exception) {
            bassBoostAvailable = false
            statusMessage = "Ecualizador global activo; refuerzo de bajos no disponible."
        }
    }

    private fun activateBassBoostIfAvailable() {
        try {
            val effect = bassBoost ?: BassBoost(0, 0).also { bassBoost = it }
            bassBoostAvailable = effect.state == AudioEffect.STATE_INITIALIZED &&
                effect.hasControl() && effect.strengthSupported
            if (bassBoostAvailable) {
                effect.setStrength((bassBoostPercent * 10f).roundToInt().coerceIn(0, 1000).toShort())
                effect.enabled = bassBoostPercent > 0f
            }
        } catch (_: Exception) {
            bassBoostAvailable = false
        }
    }

    private fun fail(message: String) {
        isSupported = false
        isEnabled = false
        statusMessage = message
        prefs.edit().putBoolean("enabled", false).apply()
        try { equalizer?.release() } catch (_: Exception) { }
        try { bassBoost?.release() } catch (_: Exception) { }
        equalizer = null
        bassBoost = null
        bands = emptyList()
        bassBoostAvailable = false
    }
}
