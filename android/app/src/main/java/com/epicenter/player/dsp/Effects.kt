package com.epicenter.player.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

// ---------------------------------------------------------------------------------------------
// Ampliador estéreo
// ---------------------------------------------------------------------------------------------

/** Separa el centro (mid) de los lados (side) y le sube o baja volumen a los lados. */
object StereoWidener {
    fun process(left: FloatArray, right: FloatArray, frames: Int, amount: Float) {
        val width = amount.coerceIn(0f, 2.5f)
        for (i in 0 until frames) {
            val mid = 0.5f * (left[i] + right[i])
            val side = 0.5f * (left[i] - right[i]) * width
            left[i] = mid + side
            right[i] = mid - side
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Surround virtual (Cine, Concierto, Disco, 8D)
// ---------------------------------------------------------------------------------------------

/**
 * Parámetros (p): 0 activo, 1 modo (0 Cine, 1 Concierto, 2 Disco, 3 giro 8D),
 * 2 cantidad (0 a 1), 3 ambiente trasero (0 a 1), 4 velocidad del giro en grados por segundo.
 *
 * Separa el grave (menos de 140 Hz, que se queda intacto para no tocar el epicenter) del resto.
 * Con el resto arma cinco bocinas virtuales (izquierda, derecha, centro y dos traseras con un
 * poco de retraso y ambiente) y las coloca alrededor de tu cabeza con diferencias de volumen,
 * retraso y brillo entre oídos. En el modo 8D el par izquierda-derecha gira alrededor de ti.
 */
class SurroundFx {
    val p = FloatArray(8)
    private val s = FloatArray(256)
    private val lines = FloatArray(5 * 4096)

    fun configure(sampleRate: Float) {
        s[0] = sampleRate
    }

    fun reset() {
        val sr = s[0]
        s.fill(0f)
        s[0] = sr
        lines.fill(0f)
    }

    private fun readDelayLine(base: Int, w: Int, delay: Float): Float {
        val d = min(max(delay, 0f), 4000f)
        val position = w.toFloat() - d
        val b = floor(position).toInt()
        val frac = position - b.toFloat()
        val i0 = b and 4095
        val i1 = (b + 1) and 4095
        return lines[base + i0] * (1f - frac) + lines[base + i1] * frac
    }

    /**
     * Cómo se oye una bocina virtual: volumen en cada oído, retraso entre oídos y qué tan
     * "oscuro" llega el sonido. `azimuth`: 0 = al frente, positivo = a la derecha.
     */
    private fun placeSource(o: Int, azimuth: Float, gain: Float, baseDelay: Float, brightness: Float, sr: Float) {
        val pan = sin(azimuth)      // -1 izquierda ... +1 derecha
        val front = cos(azimuth)    //  1 frente ... -1 atrás
        val angle = (pan + 1f) * PI.toFloat() / 4f

        s[o] = max(cos(angle), 0.3f) * gain
        s[o + 1] = max(sin(angle), 0.3f) * gain

        val itd = abs(pan) * 0.00066f * sr
        s[o + 2] = baseDelay + (if (pan > 0f) itd else 0f)   // oreja izquierda
        s[o + 3] = baseDelay + (if (pan < 0f) itd else 0f)   // oreja derecha

        var cut = 18000f * brightness
        if (front < 0f) cut *= 0.35f + 0.65f * (1f + front)  // atrás: más oscuro
        val shadow = 1f - 0.8f * abs(pan)                    // la oreja lejana pierde agudos
        val cutLeft = cut * (if (pan > 0f) shadow else 1f)
        val cutRight = cut * (if (pan < 0f) shadow else 1f)
        s[o + 4] = 1f - exp(-2f * PI.toFloat() * max(cutLeft, 800f) / sr)
        s[o + 5] = 1f - exp(-2f * PI.toFloat() * max(cutRight, 800f) / sr)
    }

    fun process(left: FloatArray, right: FloatArray, frames: Int) {
        if (p[0] < 0.5f) return

        val sr = max(s[0], 8000f)
        val d2r = PI.toFloat() / 180f
        val mode = (min(max(p[1], 0f), 3f) + 0.5f).toInt()
        val amount = min(max(p[2], 0f), 1f)
        val rear = 0.4f + 1.2f * min(max(p[3], 0f), 1f)
        val speed = min(max(p[4], 0f), 360f)

        // Destino de cada bocina virtual en este bloque (8 valores cada una, desde s[100])
        val t0 = 100
        val t1 = 108
        val t2 = 116
        val t3 = 124
        val t4 = 132

        when (mode) {
            0 -> { // Cine: voces al centro, efectos atrás
                placeSource(t0, -30f * d2r, 0.85f, 0f, 1f, sr)
                placeSource(t1, 30f * d2r, 0.85f, 0f, 1f, sr)
                placeSource(t2, 0f, 0.95f, 0f, 1f, sr)
                placeSource(t3, -110f * d2r, 0.65f * rear, 0.015f * sr, 0.8f, sr)
                placeSource(t4, 110f * d2r, 0.65f * rear, 0.015f * sr, 0.8f, sr)
            }
            1 -> { // Concierto: escenario al frente, sala atrás
                placeSource(t0, -45f * d2r, 0.9f, 0f, 1f, sr)
                placeSource(t1, 45f * d2r, 0.9f, 0f, 1f, sr)
                placeSource(t2, 0f, 0.45f, 0f, 1f, sr)
                placeSource(t3, -135f * d2r, 0.5f * rear, 0.026f * sr, 0.6f, sr)
                placeSource(t4, 135f * d2r, 0.5f * rear, 0.026f * sr, 0.6f, sr)
            }
            2 -> { // Disco: el sonido te rodea
                placeSource(t0, -35f * d2r, 0.7f, 0f, 1f, sr)
                placeSource(t1, 35f * d2r, 0.7f, 0f, 1f, sr)
                placeSource(t2, 0f, 0.4f, 0f, 1f, sr)
                placeSource(t3, -100f * d2r, 0.95f * rear, 0.009f * sr, 0.9f, sr)
                placeSource(t4, 100f * d2r, 0.95f * rear, 0.009f * sr, 0.9f, sr)
            }
            else -> { // 8D: el par izquierda-derecha da vueltas alrededor de tu cabeza
                var theta = s[2] + speed * d2r * frames.toFloat() / sr
                if (theta > 2f * PI.toFloat()) theta -= 2f * PI.toFloat()
                s[2] = theta
                placeSource(t0, theta - 35f * d2r, 1f, 0f, 1f, sr)
                placeSource(t1, theta + 35f * d2r, 1f, 0f, 1f, sr)
                s[t2] = 0f; s[t2 + 1] = 0f
                s[t3] = 0f; s[t3 + 1] = 0f
                s[t4] = 0f; s[t4 + 1] = 0f
            }
        }

        val smooth = 0.01f
        val split = 1f - exp(-2f * PI.toFloat() * 140f / sr)
        var lowL = s[3]
        var lowR = s[4]
        var w = s[1].toInt() and 4095

        for (i in 0 until frames) {
            val inL = left[i]
            val inR = right[i]

            // El grave (menos de 140 Hz) pasa derecho; solo el resto se mueve
            lowL += split * (inL - lowL)
            lowR += split * (inR - lowR)
            val hiL = inL - lowL
            val hiR = inR - lowR
            val mid = 0.5f * (hiL + hiR)
            val side = 0.5f * (hiL - hiR)

            var outL = 0f
            var outR = 0f

            for (k in 0 until 5) {
                val st = 8 + k * 12
                val tg = 100 + k * 8

                // Los cambios entre bloques se suavizan para que no truenen
                for (j in 0 until 6) {
                    s[st + j] += (s[tg + j] - s[st + j]) * smooth
                }

                val signal = when (k) {
                    0 -> hiL
                    1 -> hiR
                    2 -> mid
                    3 -> 1.4f * side + 0.3f * hiL
                    else -> -1.4f * side + 0.3f * hiR
                }

                val base = k * 4096
                lines[base + w] = signal

                val earL = readDelayLine(base, w, s[st + 2])
                s[st + 6] += s[st + 4] * (earL - s[st + 6])
                outL += s[st + 6] * s[st]

                val earR = readDelayLine(base, w, s[st + 3])
                s[st + 7] += s[st + 5] * (earR - s[st + 7])
                outR += s[st + 7] * s[st + 1]
            }

            val wet = 0.6f
            left[i] = lowL + (1f - amount) * hiL + amount * wet * outL
            right[i] = lowR + (1f - amount) * hiR + amount * wet * outR
            w = (w + 1) and 4095
        }

        s[1] = w.toFloat()
        s[3] = lowL
        s[4] = lowR
    }
}

// ---------------------------------------------------------------------------------------------
// Reverb de sala (Hall): 8 peines + 4 pasa todo por canal, al estilo Freeverb
// ---------------------------------------------------------------------------------------------

class HallReverb {
    private val combBase = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
    private val allpassBase = intArrayOf(556, 441, 341, 225)
    private val spread = 23

    private var sr = 0f
    private var combL: Array<FloatArray> = emptyArray()
    private var combR: Array<FloatArray> = emptyArray()
    private var apL: Array<FloatArray> = emptyArray()
    private var apR: Array<FloatArray> = emptyArray()
    private var combIdxL = IntArray(8)
    private var combIdxR = IntArray(8)
    private var apIdxL = IntArray(4)
    private var apIdxR = IntArray(4)
    private val storeL = FloatArray(8)
    private val storeR = FloatArray(8)
    private val feedbackL = FloatArray(8)
    private val feedbackR = FloatArray(8)
    private var damp = 0.25f
    private var outScale = 1f
    private var lastRt60 = -1f

    fun configure(sampleRate: Float) {
        if (sampleRate == sr && combL.isNotEmpty()) return
        sr = sampleRate
        val k = sampleRate / 44100f
        combL = Array(8) { FloatArray(max((combBase[it] * k).toInt(), 8)) }
        combR = Array(8) { FloatArray(max(((combBase[it] + spread) * k).toInt(), 8)) }
        apL = Array(4) { FloatArray(max((allpassBase[it] * k).toInt(), 4)) }
        apR = Array(4) { FloatArray(max(((allpassBase[it] + spread) * k).toInt(), 4)) }
        combIdxL = IntArray(8); combIdxR = IntArray(8)
        apIdxL = IntArray(4); apIdxR = IntArray(4)
        storeL.fill(0f); storeR.fill(0f)
        lastRt60 = -1f
    }

    fun reset() {
        for (b in combL) b.fill(0f)
        for (b in combR) b.fill(0f)
        for (b in apL) b.fill(0f)
        for (b in apR) b.fill(0f)
        storeL.fill(0f); storeR.fill(0f)
    }

    /** `size` va de 0 (salón chico) a 1 (catedral): el tiempo de cola va de 0.5 a 5.5 segundos. */
    fun setSize(size: Float) {
        val rt60 = 0.5f * (11f).pow(size.coerceIn(0f, 1f))
        if (abs(rt60 - lastRt60) < 0.001f) return
        lastRt60 = rt60
        var energy = 0f
        for (i in 0 until 8) {
            val gl = 10f.pow(-3f * combL[i].size / (sr * rt60))
            val gr = 10f.pow(-3f * combR[i].size / (sr * rt60))
            feedbackL[i] = gl
            feedbackR[i] = gr
            energy += 1f / (1f - gl * gl)
        }
        // Que 100% mojado suene más o menos del mismo volumen que la entrada
        outScale = 1f / sqrt(energy)
    }

    /** Entrada y salida (la salida es solo la parte mojada). */
    fun process(inL: FloatArray, inR: FloatArray, outL: FloatArray, outR: FloatArray, frames: Int) {
        val damp1 = damp
        val damp2 = 1f - damp
        for (n in 0 until frames) {
            val input = 0.5f * (inL[n] + inR[n])
            var accL = 0f
            var accR = 0f

            for (i in 0 until 8) {
                val bl = combL[i]
                val il = combIdxL[i]
                val tapL = bl[il]
                storeL[i] = tapL * damp2 + storeL[i] * damp1
                bl[il] = input + storeL[i] * feedbackL[i]
                combIdxL[i] = if (il + 1 >= bl.size) 0 else il + 1
                accL += tapL

                val br = combR[i]
                val ir = combIdxR[i]
                val tapR = br[ir]
                storeR[i] = tapR * damp2 + storeR[i] * damp1
                br[ir] = input + storeR[i] * feedbackR[i]
                combIdxR[i] = if (ir + 1 >= br.size) 0 else ir + 1
                accR += tapR
            }

            for (i in 0 until 4) {
                val al = apL[i]
                val jl = apIdxL[i]
                val bufL = al[jl]
                val outAL = -accL + bufL
                al[jl] = accL + bufL * 0.5f
                apIdxL[i] = if (jl + 1 >= al.size) 0 else jl + 1
                accL = outAL

                val ar = apR[i]
                val jr = apIdxR[i]
                val bufR = ar[jr]
                val outAR = -accR + bufR
                ar[jr] = accR + bufR * 0.5f
                apIdxR[i] = if (jr + 1 >= ar.size) 0 else jr + 1
                accR = outAR
            }

            outL[n] = accL * outScale
            outR[n] = accR * outScale
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Limitador maestro
// ---------------------------------------------------------------------------------------------

/** Baja la ganancia cuando algo pasa del tope y la regresa poco a poco. */
class MasterLimiter {
    private var gain = 1f

    fun reset() {
        gain = 1f
    }

    fun process(left: FloatArray, right: FloatArray, frames: Int, sampleRate: Float, enabled: Boolean) {
        val threshold = 0.97f
        val attack = 1f - exp(-1f / (0.0005f * sampleRate))
        val release = 1f - exp(-1f / (0.09f * sampleRate))
        var g = gain
        for (i in 0 until frames) {
            var l = left[i]
            var r = right[i]
            if (enabled) {
                val peak = max(abs(l), abs(r))
                val target = if (peak * g > threshold) threshold / peak else 1f
                g += (target - g) * (if (target < g) attack else release)
                l *= g
                r *= g
            } else {
                g = 1f
            }
            left[i] = softClip(l)
            right[i] = softClip(r)
        }
        gain = g
    }

    /** Pase lo que pase, nada se sale de ±1 (y cerca del tope se redondea en vez de cortarse). */
    private fun softClip(x: Float): Float {
        val knee = 0.98f
        val a = abs(x)
        if (a <= knee) return x
        val over = tanh((a - knee) / (1f - knee)) * (1f - knee)
        return if (x < 0f) -(knee + over) else knee + over
    }
}
