package com.epicenter.player.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** FFT compleja (radix 2) sobre arreglos sueltos. Una copia por hilo. */
class Fft(val n: Int) {
    private val cosTable = FloatArray(n / 2)
    private val sinTable = FloatArray(n / 2)
    private val reverse = IntArray(n)

    init {
        for (i in 0 until n / 2) {
            val a = -2.0 * PI * i / n
            cosTable[i] = cos(a).toFloat()
            sinTable[i] = sin(a).toFloat()
        }
        var bits = 0
        while ((1 shl bits) < n) bits++
        for (i in 0 until n) {
            var x = i
            var r = 0
            for (b in 0 until bits) {
                r = (r shl 1) or (x and 1)
                x = x shr 1
            }
            reverse[i] = r
        }
    }

    fun transform(re: FloatArray, im: FloatArray) {
        for (i in 0 until n) {
            val j = reverse[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var size = 2
        while (size <= n) {
            val half = size / 2
            val step = n / size
            var start = 0
            while (start < n) {
                var k = 0
                for (j in start until start + half) {
                    val wr = cosTable[k]
                    val wi = sinTable[k]
                    val xr = re[j + half] * wr - im[j + half] * wi
                    val xi = re[j + half] * wi + im[j + half] * wr
                    re[j + half] = re[j] - xr
                    im[j + half] = im[j] - xi
                    re[j] += xr
                    im[j] += xi
                    k += step
                }
                start += size
            }
            size *= 2
        }
    }
}

/** Barras de espectro de verdad (FFT de 4096 puntos). No es seguro usarlo desde dos hilos. */
class SpectrumAnalyzer {
    companion object {
        const val FFT_SIZE = 4096
    }

    private val size = FFT_SIZE
    val half = FFT_SIZE / 2
    private val fft = Fft(size)
    private val window = FloatArray(size) { 0.5f * (1f - cos(2f * PI.toFloat() * it / (size - 1))) }
    private val re = FloatArray(size)
    private val im = FloatArray(size)
    val power = FloatArray(half)

    /**
     * Calcula la potencia de cada frecuencia (la mitad del tamaño de la FFT) con el audio mono
     * `mono[0 until count]`. La escala es la misma que usaba el iPad (vDSP).
     */
    fun analyze(mono: FloatArray, count: Int): FloatArray {
        val used = min(count, size)
        for (i in 0 until used) re[i] = mono[i] * window[i]
        for (i in used until size) re[i] = 0f
        im.fill(0f)
        fft.transform(re, im)
        for (k in 0 until half) power[k] = 4f * (re[k] * re[k] + im[k] * im[k])
        return power
    }

    /** Barras de 0 a 1, repartidas de forma logarítmica entre ~28 Hz y 18 kHz. */
    fun bars(mono: FloatArray, count: Int, sampleRate: Float, barCount: Int, out: FloatArray) {
        val p = analyze(mono, count)
        val binWidth = sampleRate / size
        val fMin = 28f
        val fMax = min(18000f, sampleRate / 2f - 100f)
        val ratio = fMax / fMin

        for (i in 0 until barCount) {
            val lo = fMin * ratio.pow(i.toFloat() / barCount)
            val hi = fMin * ratio.pow((i + 1).toFloat() / barCount)
            val center = sqrt(lo * hi)

            var amplitude: Float
            if ((hi - lo) < binWidth) {
                // Barra más angosta que un "casillero" de la FFT: interpolamos.
                val position = center / binWidth
                val k0 = position.toInt().coerceIn(1, half - 2)
                val t = (position - k0).coerceIn(0f, 1f)
                amplitude = sqrt(p[k0]) * (1f - t) + sqrt(p[k0 + 1]) * t
            } else {
                val k0 = (lo / binWidth).toInt().coerceIn(1, half - 2)
                val k1 = (hi / binWidth).toInt().coerceIn(k0, half - 1)
                var peak = 0f
                for (k in k0..k1) peak = max(peak, p[k])
                amplitude = sqrt(peak)
            }

            amplitude /= size
            var db = 20f * log10(max(amplitude, 1e-7f))
            db += 1.5f * log2(center / 200f)   // compensa que los agudos traen menos energía
            out[i] = ((db + 80f) / 60f).coerceIn(0f, 1f)
        }
    }
}

class BassAnalysis(
    /** Un valor de 0 a 1 por cada Hz entre 15 y 300 Hz. */
    val points: FloatArray,
    /** Frecuencia (aprox.) del grave más fuerte entre 18 y 60 Hz. */
    val peakHz: Float,
    /** Nivel de ese pico en dB (0 es el tope digital). */
    val peakDB: Float
)

/** Lupa del grave: FFT de 16384 puntos (separa de 3 en 3 Hz) con el audio más reciente. */
class BassAnalyzer {
    companion object {
        const val FFT_SIZE = 16384
        const val LOW_HZ = 15
        const val HIGH_HZ = 300
        const val POINT_COUNT = HIGH_HZ - LOW_HZ + 1
    }

    private val size = FFT_SIZE
    private val half = FFT_SIZE / 2
    private val fft = Fft(size)
    private val window = FloatArray(size) { 0.5f * (1f - cos(2f * PI.toFloat() * it / (size - 1))) }
    private val re = FloatArray(size)
    private val im = FloatArray(size)
    private val power = FloatArray(half)

    /** `mono[0 until size]` debe traer el audio más viejo primero. `available` = cuánto audio hay. */
    fun analyze(mono: FloatArray, available: Int, sampleRate: Float): BassAnalysis? {
        // Con muy poco audio guardado la lupa no es confiable.
        if (available < size / 2 || sampleRate <= 8000f) return null

        for (i in 0 until size) re[i] = mono[i] * window[i]
        im.fill(0f)
        fft.transform(re, im)
        for (k in 0 until half) power[k] = 4f * (re[k] * re[k] + im[k] * im[k])

        val binWidth = sampleRate / size
        val norm = 1f / size

        val points = FloatArray(POINT_COUNT)
        for (i in 0 until POINT_COUNT) {
            val hz = (LOW_HZ + i).toFloat()
            val position = hz / binWidth
            val k0 = position.toInt().coerceIn(1, half - 2)
            val t = (position - k0).coerceIn(0f, 1f)
            val amplitude = (sqrt(power[k0]) * (1f - t) + sqrt(power[k0 + 1]) * t) * norm
            val db = 20f * log10(max(amplitude, 1e-7f))
            points[i] = ((db + 95f) / 70f).coerceIn(0f, 1f)
        }

        // Pico del grave entre 18 y 60 Hz
        val firstBin = max(kotlin.math.ceil(18f / binWidth).toInt(), 1)
        val lastBin = min((60f / binWidth).toInt(), half - 2)
        var bestBin = firstBin
        var bestPower = 0f
        if (firstBin <= lastBin) {
            for (k in firstBin..lastBin) {
                if (power[k] > bestPower) {
                    bestPower = power[k]
                    bestBin = k
                }
            }
        }
        val peakAmplitude = sqrt(bestPower) * norm
        val peakDB = 20f * log10(max(peakAmplitude, 1e-7f))
        return BassAnalysis(points, bestBin * binWidth, peakDB)
    }
}

/**
 * Mide lo que necesita la pantalla digital: volumen de cada lado (en dB), cuánto "empuja" el grave
 * (para el cono del woofer) y detecta los golpes (bombo). Se usa solo desde el hilo de audio.
 * El tiempo se cuenta en muestras (no en reloj), porque el audio se procesa por adelantado.
 */
class LowBandMeter {
    @Volatile var peakLeftDB = -80f
    @Volatile var peakRightDB = -80f
    @Volatile var lowBandDB = -80f
    @Volatile var woofer = 0f
    @Volatile var beatTick = 0
    @Volatile var beatStrength = 0f

    private var lowL1 = 0f
    private var lowL2 = 0f
    private var lowR1 = 0f
    private var lowR2 = 0f
    private var ema = 0f
    private var clockSamples = 0L
    private var lastBeatSamples = -1_000_000L
    private var previousPeak = 0f

    fun reset() {
        lowL1 = 0f; lowL2 = 0f; lowR1 = 0f; lowR2 = 0f
        ema = 0f
        previousPeak = 0f
        lastBeatSamples = clockSamples - 1_000_000L
        peakLeftDB = -80f; peakRightDB = -80f; lowBandDB = -80f; woofer = 0f
    }

    private fun toDB(value: Float): Float =
        if (value > 0.00001f) max(20f * log10(value), -80f) else -80f

    fun process(left: FloatArray, right: FloatArray, count: Int, sampleRate: Float) {
        if (count <= 0 || sampleRate < 1000f) return
        val coefficient = 1f - exp(-2f * PI.toFloat() * 120f / sampleRate)

        var peakL = 0f
        var peakR = 0f
        var lowPeak = 0f
        var lowSum = 0f

        for (i in 0 until count) {
            val l = left[i]
            val r = right[i]
            val al = abs(l)
            val ar = abs(r)
            if (al > peakL) peakL = al
            if (ar > peakR) peakR = ar

            lowL1 += coefficient * (l - lowL1)
            lowL2 += coefficient * (lowL1 - lowL2)
            lowR1 += coefficient * (r - lowR1)
            lowR2 += coefficient * (lowR1 - lowR2)

            val mono = 0.5f * (lowL2 + lowR2)
            val am = abs(mono)
            if (am > lowPeak) lowPeak = am
            lowSum += mono * mono
        }
        clockSamples += count

        val lowRMS = sqrt(lowSum / count)
        peakLeftDB = toDB(peakL)
        peakRightDB = toDB(peakR)
        lowBandDB = toDB(lowRMS * 1.4142f)
        woofer = ((lowBandDB + 40f) / 32f).coerceIn(0f, 1f)

        // Detección de golpes: el grave sube de golpe por encima de su promedio
        val sinceBeat = (clockSamples - lastBeatSamples) / sampleRate
        val rising = lowPeak > previousPeak
        if (lowPeak > 0.03f && lowPeak > ema * 1.4f + 0.008f && rising && sinceBeat > 0.2f) {
            beatStrength = ((lowPeak - ema) / 0.35f).coerceIn(0.25f, 1f)
            beatTick += 1
            lastBeatSamples = clockSamples
        }

        // El promedio sube más rápido y baja lento
        val blend = if (lowPeak > ema) 0.5f else 0.08f
        ema += blend * (lowPeak - ema)
        previousPeak = lowPeak
    }
}

/** Ajuste automático del epicenter a partir de trocitos de la canción. */
object AutoTuner {
    class Result(val sweep: Float, val power: Float)

    /** Posiciones (de 0 a 1) donde se escuchan los 40 trocitos. */
    fun positions(): List<Double> = List(40) { 0.12 + 0.76 * it / 39.0 }

    /** `chunks`: trocitos mono de 4096 muestras repartidos por la canción. */
    fun analyze(chunks: List<FloatArray>, sampleRate: Float): Result? {
        if (chunks.isEmpty()) return null
        val analyzer = SpectrumAnalyzer()
        val half = analyzer.half
        val accumulated = FloatArray(half)
        var used = 0
        for (chunk in chunks) {
            if (chunk.size < SpectrumAnalyzer.FFT_SIZE / 2) continue
            val p = analyzer.analyze(chunk, chunk.size)
            for (k in 0 until half) accumulated[k] += p[k]
            used++
        }
        if (used == 0) return null

        val binWidth = sampleRate / SpectrumAnalyzer.FFT_SIZE
        fun bin(hz: Float): Int = Math.round(hz / binWidth).coerceIn(1, half - 1)

        val lowBin = bin(25f)
        val bassTop = bin(150f)
        val top = bin(16000f)

        var bassPower = 0f
        var totalPower = 0f
        var peakBin = lowBin
        var peakValue = 0f
        for (k in bin(20f)..top) {
            val v = accumulated[k]
            totalPower += v
            if (k <= bassTop) bassPower += v
            if (k in lowBin..bassTop && v > peakValue) {
                peakValue = v
                peakBin = k
            }
        }
        if (totalPower <= 0f) return null

        val ratio = bassPower / totalPower
        val peakHz = peakBin * binWidth
        val sweep = Math.round(peakHz * 1.4f).toFloat().coerceIn(40f, 120f)
        val t = ((ratio - 0.55f) / 0.40f).coerceIn(0f, 1f)
        val power = Math.round(16f - 10f * t).toFloat()
        return Result(sweep, power)
    }
}
