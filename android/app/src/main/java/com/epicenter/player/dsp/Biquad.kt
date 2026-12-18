package com.epicenter.player.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/** Coeficientes de un filtro de 2º orden (ya divididos entre a0). */
class BiquadCoef {
    var b0 = 1.0
    var b1 = 0.0
    var b2 = 0.0
    var a1 = 0.0
    var a2 = 0.0

    fun setUnity() {
        b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
    }
}

/** Fórmulas del "Audio EQ Cookbook" (Robert Bristow-Johnson). */
object Rbj {

    private fun finish(c: BiquadCoef, b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) {
        val inv = 1.0 / a0
        c.b0 = b0 * inv
        c.b1 = b1 * inv
        c.b2 = b2 * inv
        c.a1 = a1 * inv
        c.a2 = a2 * inv
    }

    private fun omega(fs: Double, f0: Double): Double {
        val f = f0.coerceIn(10.0, fs * 0.49)
        return 2.0 * PI * f / fs
    }

    private fun alphaBandwidth(w0: Double, bwOctaves: Double): Double {
        val s = sin(w0)
        return s * sinh(ln(2.0) / 2.0 * bwOctaves * w0 / s)
    }

    fun peaking(c: BiquadCoef, fs: Double, f0: Double, bwOctaves: Double, gainDb: Double) {
        val w0 = omega(fs, f0)
        val a = 10.0.pow(gainDb / 40.0)
        val alpha = alphaBandwidth(w0, bwOctaves)
        val cs = cos(w0)
        finish(c, 1 + alpha * a, -2 * cs, 1 - alpha * a, 1 + alpha / a, -2 * cs, 1 - alpha / a)
    }

    fun lowShelf(c: BiquadCoef, fs: Double, f0: Double, gainDb: Double) {
        val w0 = omega(fs, f0)
        val a = 10.0.pow(gainDb / 40.0)
        val cs = cos(w0)
        val alpha = sin(w0) / 2.0 * sqrt(2.0)
        val t = 2.0 * sqrt(a) * alpha
        finish(
            c,
            a * ((a + 1) - (a - 1) * cs + t),
            2 * a * ((a - 1) - (a + 1) * cs),
            a * ((a + 1) - (a - 1) * cs - t),
            (a + 1) + (a - 1) * cs + t,
            -2 * ((a - 1) + (a + 1) * cs),
            (a + 1) + (a - 1) * cs - t
        )
    }

    fun highShelf(c: BiquadCoef, fs: Double, f0: Double, gainDb: Double) {
        val w0 = omega(fs, f0)
        val a = 10.0.pow(gainDb / 40.0)
        val cs = cos(w0)
        val alpha = sin(w0) / 2.0 * sqrt(2.0)
        val t = 2.0 * sqrt(a) * alpha
        finish(
            c,
            a * ((a + 1) + (a - 1) * cs + t),
            -2 * a * ((a - 1) + (a + 1) * cs),
            a * ((a + 1) + (a - 1) * cs - t),
            (a + 1) - (a - 1) * cs + t,
            2 * ((a - 1) - (a + 1) * cs),
            (a + 1) - (a - 1) * cs - t
        )
    }

    fun lowPass(c: BiquadCoef, fs: Double, f0: Double, q: Double = 0.70710678) {
        val w0 = omega(fs, f0)
        val cs = cos(w0)
        val alpha = sin(w0) / (2 * q)
        finish(c, (1 - cs) / 2, 1 - cs, (1 - cs) / 2, 1 + alpha, -2 * cs, 1 - alpha)
    }

    fun highPass(c: BiquadCoef, fs: Double, f0: Double, q: Double = 0.70710678) {
        val w0 = omega(fs, f0)
        val cs = cos(w0)
        val alpha = sin(w0) / (2 * q)
        finish(c, (1 + cs) / 2, -(1 + cs), (1 + cs) / 2, 1 + alpha, -2 * cs, 1 - alpha)
    }

    fun bandPass(c: BiquadCoef, fs: Double, f0: Double, bwOctaves: Double) {
        val w0 = omega(fs, f0)
        val cs = cos(w0)
        val alpha = alphaBandwidth(w0, bwOctaves)
        finish(c, alpha, 0.0, -alpha, 1 + alpha, -2 * cs, 1 - alpha)
    }

    fun notch(c: BiquadCoef, fs: Double, f0: Double, bwOctaves: Double) {
        val w0 = omega(fs, f0)
        val cs = cos(w0)
        val alpha = alphaBandwidth(w0, bwOctaves)
        finish(c, 1.0, -2 * cs, 1.0, 1 + alpha, -2 * cs, 1 - alpha)
    }
}

/** Un filtro de 2º orden para dos canales (forma transpuesta, en doble precisión). */
class Biquad2ch {
    val coef = BiquadCoef()
    private var l1 = 0.0
    private var l2 = 0.0
    private var r1 = 0.0
    private var r2 = 0.0

    fun reset() {
        l1 = 0.0; l2 = 0.0; r1 = 0.0; r2 = 0.0
    }

    fun process(left: FloatArray, right: FloatArray, n: Int) {
        val b0 = coef.b0
        val b1 = coef.b1
        val b2 = coef.b2
        val a1 = coef.a1
        val a2 = coef.a2
        var z1 = l1
        var z2 = l2
        for (i in 0 until n) {
            val x = left[i].toDouble()
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            left[i] = y.toFloat()
        }
        l1 = z1; l2 = z2
        z1 = r1; z2 = r2
        for (i in 0 until n) {
            val x = right[i].toDouble()
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            right[i] = y.toFloat()
        }
        r1 = z1; r2 = z2
    }
}

/** El ecualizador de 32 bandas (cada una con su frecuencia, ancho, tipo y ganancia). */
class EqBank {
    private val n = Eq.BANDS
    private val coef = DoubleArray(n * 5)
    private val z = DoubleArray(n * 4)
    private val active = IntArray(n)
    private var activeCount = 0
    private val tmp = BiquadCoef()

    fun reset() {
        z.fill(0.0)
    }

    fun configure(s: Settings, fs: Double) {
        activeCount = 0
        val count = minOf(n, s.eqFreqs.size, s.eqGains.size, s.eqWidths.size, s.eqTypes.size)
        for (b in 0 until count) {
            val type = s.eqTypes[b].coerceIn(0, 6)
            val f = s.eqFreqs[b].coerceIn(20f, 20000f).toDouble()
            val bw = s.eqWidths[b].coerceIn(0.05f, 5f).toDouble()
            val gain = s.eqGains[b].coerceIn(-12f, 12f).toDouble()

            // Una campana o shelf sin ganancia no hace nada: se salta para ahorrar cuentas.
            if (Eq.typeUsesGain(type) && kotlin.math.abs(gain) < 0.05) continue

            when (type) {
                0 -> Rbj.peaking(tmp, fs, f, bw, gain)
                1 -> Rbj.lowShelf(tmp, fs, f, gain)
                2 -> Rbj.highShelf(tmp, fs, f, gain)
                3 -> Rbj.lowPass(tmp, fs, f)
                4 -> Rbj.highPass(tmp, fs, f)
                5 -> Rbj.bandPass(tmp, fs, f, bw)
                else -> Rbj.notch(tmp, fs, f, bw)
            }
            val o = b * 5
            coef[o] = tmp.b0
            coef[o + 1] = tmp.b1
            coef[o + 2] = tmp.b2
            coef[o + 3] = tmp.a1
            coef[o + 4] = tmp.a2
            active[activeCount++] = b
        }
    }

    fun process(left: FloatArray, right: FloatArray, frames: Int) {
        for (k in 0 until activeCount) {
            val b = active[k]
            val o = b * 5
            val b0 = coef[o]
            val b1 = coef[o + 1]
            val b2 = coef[o + 2]
            val a1 = coef[o + 3]
            val a2 = coef[o + 4]
            val zo = b * 4

            var z1 = z[zo]
            var z2 = z[zo + 1]
            for (i in 0 until frames) {
                val x = left[i].toDouble()
                val y = b0 * x + z1
                z1 = b1 * x - a1 * y + z2
                z2 = b2 * x - a2 * y
                left[i] = y.toFloat()
            }
            z[zo] = z1
            z[zo + 1] = z2

            z1 = z[zo + 2]
            z2 = z[zo + 3]
            for (i in 0 until frames) {
                val x = right[i].toDouble()
                val y = b0 * x + z1
                z1 = b1 * x - a1 * y + z2
                z2 = b2 * x - a2 * y
                right[i] = y.toFloat()
            }
            z[zo + 2] = z1
            z[zo + 3] = z2
        }
    }
}
