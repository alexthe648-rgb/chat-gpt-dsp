package com.epicenter.player.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/*
 * Sintetizador de bajos Epicenter. Es la traducción literal a Kotlin del que ya probaste en el
 * iPad (y del prototipo en C con el que se afinó): mismos filtros, mismas cuentas, misma
 * memoria de estado. No reserva memoria mientras suena.
 */

/** Un filtro de 2º orden con coeficientes y estado sueltos en arreglos (c: 5 valores, z: 2). */
@Suppress("NOTHING_TO_INLINE")
private inline fun bq(x: Float, c: FloatArray, co: Int, z: FloatArray, zo: Int): Float {
    val y = c[co] * x + z[zo]
    z[zo] = c[co + 1] * x - c[co + 3] * y + z[zo + 1]
    z[zo + 1] = c[co + 2] * x - c[co + 4] * y
    return y
}

private fun lowpassCoefs(fc: Float, sr: Float, c: FloatArray, o: Int) {
    val w0 = 2f * PI.toFloat() * min(fc, sr * 0.45f) / sr
    val cosw = cos(w0)
    val alpha = sin(w0) / (2f * 0.70710678f)
    val a0 = 1f + alpha
    c[o] = ((1f - cosw) / 2f) / a0
    c[o + 1] = (1f - cosw) / a0
    c[o + 2] = c[o]
    c[o + 3] = (-2f * cosw) / a0
    c[o + 4] = (1f - alpha) / a0
}

private fun highpassCoefs(fc: Float, sr: Float, c: FloatArray, o: Int) {
    val w0 = 2f * PI.toFloat() * min(fc, sr * 0.45f) / sr
    val cosw = cos(w0)
    val alpha = sin(w0) / (2f * 0.70710678f)
    val a0 = 1f + alpha
    c[o] = ((1f + cosw) / 2f) / a0
    c[o + 1] = (-(1f + cosw)) / a0
    c[o + 2] = c[o]
    c[o + 3] = (-2f * cosw) / a0
    c[o + 4] = (1f - alpha) / a0
}

@Suppress("NOTHING_TO_INLINE")
private inline fun clampf(v: Float, lo: Float, hi: Float): Float = min(max(v, lo), hi)

/**
 * Forma de onda del subgrave. `phase` va de 0 a 1 y siempre arranca en 0 (cruce por cero),
 * así que cuando el seguimiento reinicia la fase no hay clics.
 * `morph`: 0 = seno, 0.5 = triángulo, 1 = cuadrada suave.
 */
private fun subWave(phase: Float, morph: Float): Float {
    val sine = sin(phase * 2f * PI.toFloat())
    if (morph < 0.001f) return sine
    val tri = (2f / PI.toFloat()) * asin(clampf(sine, -1f, 1f))
    val square = tanh(5f * sine)
    if (morph < 0.5f) {
        val t = morph * 2f
        return sine + (tri - sine) * t
    }
    val t = (morph - 0.5f) * 2f
    return tri + (square - tri) * t
}

/**
 * Parámetros (p):
 *  0 activo · 1 potencia dB (0 a 30) · 2 sweep Hz (40 a 200) · 3 sub (0 a 1)
 *  4 octavas del sub (0 una abajo, 1 dos abajo, 2 ambas) · 5 onda (0 seno, .5 triángulo, 1 cuadrada)
 *  6 piso Hz (15 a 40) · 7 armónicos (0 a 1) · 8 carácter (0 pares, 1 impares) · 9 drive (0 a 1)
 *  10 techo Hz (100 a 600) · 11 golpe (0 a 1) · 12 cuerpo (0 a 1) · 13 densidad (0 a 1)
 * s[120] = pico de la salida · s[21] = frecuencia de la nota que se está siguiendo.
 */
class EpicenterSynth {
    val p = FloatArray(32)
    val s = FloatArray(256)
    private val c = FloatArray(128)

    val peak: Float get() = s[120]
    val trackedHz: Float get() = s[21]

    fun configure(sampleRate: Float) {
        s[0] = sampleRate
    }

    fun reset() {
        val sr = s[0]
        s.fill(0f)
        s[0] = sr
    }

    /** Lee izquierda y derecha, y escribe el resultado (centrado, mono) en `out`. */
    fun render(left: FloatArray, right: FloatArray, out: FloatArray, frames: Int) {
        if (p[0] < 0.5f) {
            for (i in 0 until frames) out[i] = 0f
            s[120] = 0f
            return
        }

        val sr = max(s[0], 8000f)
        val powerDB = clampf(p[1], 0f, 30f)
        val sweep = clampf(p[2], 40f, 200f)
        val subAmount = clampf(p[3], 0f, 1f)
        val subOctaves = (clampf(p[4], 0f, 2f) + 0.5f).toInt()
        val morph = clampf(p[5], 0f, 1f)
        val floorHz = clampf(p[6], 8f, 40f)
        val harmAmount = clampf(p[7], 0f, 1f)
        val character = clampf(p[8], 0f, 1f)
        val drive = clampf(p[9], 0f, 1f)
        val ceilingHz = clampf(p[10], 100f, 600f)
        val punch = clampf(p[11], 0f, 1f)
        val body = clampf(p[12], 0f, 1f)
        val density = clampf(p[13], 0f, 1f)

        // Filtros de este bloque. El de los armónicos sigue la nota que se está tocando:
        // corta justo arriba de la fundamental para que solo pasen los armónicos.
        highpassCoefs(24f, sr, c, 0)
        lowpassCoefs(sweep, sr, c, 5)
        val tracked = s[21]
        val followHz = if (tracked >= 20f) tracked * 1.4f else sweep * 0.5f
        highpassCoefs(clampf(followHz, 35f, 300f), sr, c, 10)
        lowpassCoefs(ceilingHz, sr, c, 15)
        highpassCoefs(floorHz, sr, c, 20)
        lowpassCoefs(700f, sr, c, 25)

        // Tiempos y constantes del bloque
        val attackFast = 1f - exp(-1f / (0.0015f * sr))
        val releaseFast = 1f - exp(-1f / (0.025f * sr))
        val attackBody = 1f - exp(-1f / (0.006f * sr))
        val releaseBody = 1f - exp(-1f / ((0.10f + 0.65f * body) * sr))
        val knee = 0.12f
        val ratioInv = 1f - 0.85f * density
        val makeup = 1f + 1.2f * density
        val k = 1f + 7f * drive
        val invTanhK = 1f / tanh(k)
        val gain = 0.5f * 10f.pow(powerDB / 20f)
        val guardAttack = 1f - exp(-1f / (0.003f * sr))
        val guardRelease = 1f - exp(-1f / (0.12f * sr))
        val ceiling = 0.95f
        val minPeriod = sr / (sweep * 1.4f)
        val maxPeriod = sr / (24f * 0.7f)
        val target1 = if (subOctaves == 1) 0f else 1f
        val target2 = if (subOctaves == 0) 0f else (if (subOctaves == 1) 1f else 0.8f)

        if (s[61] <= 0f) s[61] = 1f
        var peak = 0f

        for (i in 0 until frames) {
            val x = 0.5f * (left[i] + right[i])

            // 1. Banda del bajo: pasa altos de 24 Hz y pasa bajos en el sweep (4º orden cada uno)
            var b = bq(x, c, 0, s, 8)
            b = bq(b, c, 0, s, 10)
            b = bq(b, c, 5, s, 12)
            b = bq(b, c, 5, s, 14)

            // 2. Envolventes: la rápida (golpe) y la que tiene cuerpo
            val mag = abs(b)
            var envFast = s[16]
            envFast += (mag - envFast) * (if (mag > envFast) attackFast else releaseFast)
            s[16] = envFast
            var envBody = s[17]
            envBody += (mag - envBody) * (if (mag > envBody) attackBody else releaseBody)
            s[17] = envBody

            var amp = envBody
            if (amp > knee) amp = knee + (amp - knee) * ratioInv
            amp += max(envFast - envBody, 0f) * punch * 1.5f
            amp *= makeup

            // Compuerta suave: nada suena si la banda está vacía
            val open = if (envBody > 0.0015f) 1f else 0f
            var gate = s[28]
            gate += (open - gate) * 0.004f
            s[28] = gate

            // 3. Seguimiento de la nota: cruces por cero hacia arriba
            var since = s[19] + 1f
            if (since > 100000f) since = 100000f
            var armed = s[20]
            if (b < -(0.1f * envBody + 0.00001f)) armed = 1f
            if (armed > 0.5f && s[18] <= 0f && b > 0f) {
                armed = 0f
                if (since >= minPeriod && since <= maxPeriod) {
                    val f = sr / since
                    val fs = if (s[21] < 1f) f else s[21] + 0.5f * (f - s[21])
                    s[21] = fs
                    // Cuántas veces hay que dividir: si caería abajo del piso, no se divide
                    val div1 = if (fs * 0.5f >= floorHz) 2f else 1f
                    val div2 = if (fs * 0.25f >= floorHz) 4f else (if (fs * 0.5f >= floorHz) 2f else 1f)
                    s[22] += 1f
                    if (s[22] >= div1) { s[22] = 0f; s[23] = 0f }
                    s[25] += 1f
                    if (s[25] >= div2) { s[25] = 0f; s[26] = 0f }
                    s[24] = fs / div1 / sr
                    s[27] = fs / div2 / sr
                }
                since = 0f
            }
            s[20] = armed
            s[18] = b
            s[19] = since

            // 4. Capa SUB: onda limpia enganchada a la nota, una o dos octavas abajo
            // Acumulador de fase circular: al completar un ciclo vuelve a 0.
            // Antes se saturaba en 1.0 y la senoide se congelaba en silencio.
            var phase1 = s[23] + s[24]
            if (phase1 >= 1f) phase1 -= 1f
            s[23] = phase1
            var phase2 = s[26] + s[27]
            if (phase2 >= 1f) phase2 -= 1f
            s[26] = phase2
            s[29] += (target1 - s[29]) * 0.0005f
            s[30] += (target2 - s[30]) * 0.0005f
            var sub = 0f
            if (subAmount > 0.001f) {
                val w1 = subWave(phase1, morph) * s[29]
                val w2 = subWave(phase2, morph) * s[30]
                sub = (w1 + w2) * amp * gate * subAmount
            }

            // 5. Capa ARMÓNICOS: el bajo normalizado se deforma y se queda solo lo de arriba
            var harm = 0f
            if (harmAmount > 0.001f) {
                val norm = 1f / max(envBody, 0.003f)
                val xn = clampf(b * norm, -1.25f, 1.25f)
                // Pares: x² (2º armónico limpio) hacia |x| (suma 4º, 6º) al subir el drive
                val even = (1f - drive) * (xn * xn) + drive * abs(xn)
                // Impares: tanh, más cuadrada al subir el drive (3º, 5º, 7º)
                val odd = tanh(k * xn) * invTanhK
                var h = (1f - character) * even + character * odd
                h = bq(h, c, 10, s, 32)
                h = bq(h, c, 10, s, 34)
                h = bq(h, c, 10, s, 36)
                h = bq(h, c, 15, s, 38)
                h = bq(h, c, 15, s, 40)
                harm = h * amp * gate * harmAmount * 3.2f
            }

            // 6. Salida: corta lo que baja del piso y lo que sube de 700 Hz
            var o = sub + harm
            o = bq(o, c, 20, s, 44)
            o = bq(o, c, 20, s, 46)
            o = bq(o, c, 25, s, 48)

            // Potencia y limitador por ganancia (sin recortar la onda)
            val boosted = o * gain
            val a = abs(boosted)
            var guardEnv = s[60]
            guardEnv += (a - guardEnv) * (if (a > guardEnv) 0.2f else 0.0004f)
            s[60] = guardEnv
            var guardGain = s[61]
            val target = if (guardEnv > ceiling) ceiling / guardEnv else 1f
            guardGain += (target - guardGain) * (if (target < guardGain) guardAttack else guardRelease)
            s[61] = guardGain

            val result = clampf(boosted * guardGain, -1f, 1f)
            out[i] = result
            peak = max(peak, abs(result))
        }
        s[120] = peak
    }
}
