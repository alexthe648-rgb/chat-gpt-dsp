package com.epicenter.player.audio

import android.content.Context
import android.media.audiofx.DynamicsProcessing
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.epicenter.player.dsp.Eq
import com.epicenter.player.dsp.Settings
import kotlin.math.max
import kotlin.math.min

/**
 * Ecualización global experimental mediante DynamicsProcessing en la sesión 0.
 * Android aplica este efecto en la mezcla de salida; el fabricante puede rechazarlo.
 * No ejecuta el DspChain Kotlin ni sintetiza subarmónicos personalizados.
 */
class NativeDspController(@Suppress("UNUSED_PARAMETER") context: Context) {

    companion object {
        private const val PRIORITY = Int.MAX_VALUE
        private const val CHANNELS = 2
    }

    private var effect: DynamicsProcessing? = null
    @Volatile private var latestSettings: Settings = Settings()

    var isEnabled by mutableStateOf(false)
        private set

    var statusMessage by mutableStateOf(
        "Desactivado. Ecualización global experimental; depende del firmware."
    )
        private set

    fun syncSettings(settings: Settings) {
        latestSettings = settings
        val current = effect ?: return
        applySettings(current, settings)
    }

    fun setEnabled(enable: Boolean, settings: Settings) {
        latestSettings = settings
        if (!enable) {
            stop()
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            isEnabled = false
            statusMessage = "Este modo requiere Android 9 o posterior."
            return
        }

        try {
            if (effect == null) {
                statusMessage = "Solicitando ecualización global al sistema..."
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    CHANNELS,
                    true, Eq.BANDS,
                    false, 0,
                    false, 0,
                    true
                ).build()

                val created = DynamicsProcessing(PRIORITY, 0, config)
                effect = created
                created.setControlStatusListener { audioEffect, granted ->
                    val dp = audioEffect as? DynamicsProcessing
                    if (granted && dp != null) {
                        try {
                            dp.enabled = true
                            applySettings(dp, latestSettings)
                            isEnabled = dp.enabled && dp.hasControl()
                            statusMessage = if (isEnabled) {
                                "Ecualización global activa en la salida del dispositivo."
                            } else {
                                "Android no permitió activar el efecto global."
                            }
                        } catch (e: Exception) {
                            isEnabled = false
                            statusMessage = "Error al activar el efecto global: " +
                                (e.message ?: e.javaClass.simpleName)
                        }
                    } else {
                        isEnabled = false
                        statusMessage = "Android retiró el control de la mezcla global."
                    }
                }
                created.setEnableStatusListener { audioEffect, enabled ->
                    val dp = audioEffect as? DynamicsProcessing
                    isEnabled = enabled && dp?.hasControl() == true
                }

                if (!created.hasControl()) {
                    isEnabled = false
                    statusMessage = "El firmware no concedió control de la mezcla global. " +
                        "Prueba desactivar otros ecualizadores del sistema."
                    return
                }
            }

            val active = effect ?: throw IllegalStateException("El efecto global no se creó.")
            if (!active.hasControl()) {
                isEnabled = false
                statusMessage = "El sistema no concedió control de la mezcla global."
                return
            }
            active.enabled = true
            applySettings(active, settings)
            isEnabled = active.enabled && active.hasControl()
            statusMessage = if (isEnabled) {
                "Ecualización global activa: EQ de 32 bandas aplicado a la mezcla de salida."
            } else {
                "Android no permitió activar el efecto global en este firmware."
            }
        } catch (e: Exception) {
            isEnabled = false
            statusMessage = "Error al crear el efecto global: " +
                (e.message ?: e.javaClass.simpleName)
            releaseEffect()
        }
    }

    private fun applySettings(dp: DynamicsProcessing, settings: Settings) {
        if (!dp.hasControl()) {
            isEnabled = false
            statusMessage = "Se perdió el control del ecualizador global."
            return
        }

        for (i in 0 until Eq.BANDS) {
            val requestedFrequency = settings.eqFreqs.getOrElse(i) { Eq.frequencies[i] }
            val frequency = min(20_000f, max(20f, requestedFrequency))
            val gain = if (settings.eqEnabled) {
                settings.eqGains.getOrElse(i) { 0f }.coerceIn(-15f, 15f)
            } else {
                0f
            }
            dp.setPreEqBandAllChannelsTo(
                i,
                DynamicsProcessing.EqBand(true, frequency, gain)
            )
        }
        isEnabled = dp.enabled && dp.hasControl()
    }

    fun stop() {
        releaseEffect()
        isEnabled = false
        statusMessage = "Ecualización global detenida."
    }

    private fun releaseEffect() {
        val current = effect
        effect = null
        try { current?.enabled = false } catch (_: Exception) { }
        try { current?.release() } catch (_: Exception) { }
    }
}
