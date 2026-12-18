package com.epicenter.player.dsp

import kotlin.math.pow

/**
 * Toda la cadena de audio en un solo lugar. Cada bloque pasa por:
 *
 *   entrada ─┬─> limpieza del grave ─> EQ 32 bandas ─┬───────────────┐
 *            │                                        └─> Hall (reverb) ──┤
 *            └─> Epicenter (sintetizador de bajos) ──────────────────────┤
 *                                                                          ▼
 *                    salida < volumen < limitador < ampliador < surround < suma
 *
 * La usa el reproductor (por dentro de ExoPlayer) y también la exportación (fuera de línea),
 * así lo que exportas suena igual a lo que oyes.
 */
class DspChain(private val liveTaps: Boolean = true) {

    companion object {
        private const val BLOCK = 1024
        const val RING = 32768
        private const val RING_MASK = RING - 1
    }

    @Volatile var settings: Settings = Settings()

    /** 1 normal; baja a 0 al final del temporizador de sueño. */
    @Volatile var fade: Float = 1f

    /** Si es false, el volumen del reproductor no cuenta (para exportar). */
    @Volatile var applyVolume: Boolean = true

    // Mediciones para la pantalla
    val meter = LowBandMeter()
    private val mixRing = FloatArray(RING)
    private val subRing = FloatArray(RING)
    @Volatile private var mixWritten = 0L
    @Volatile private var subWritten = 0L
    @Volatile var sampleRate = 48000f
        private set
    @Volatile var epicenterPeak = 0f
        private set
    @Volatile var trackedHz = 0f
        private set

    private val epic = EpicenterSynth()
    private val eq = EqBank()
    private val clean = Biquad2ch()
    private var cleanActive = false
    private var cleanGain = 1f
    private val hallHp = Biquad2ch()
    private val hallLp = Biquad2ch()
    private val reverb = HallReverb()
    private val surround = SurroundFx()
    private val limiter = MasterLimiter()

    // Pre-retraso del Hall
    private val preL = FloatArray(8192)
    private val preR = FloatArray(8192)
    private var preIndex = 0
    private var preDelaySamples = 0
    private var hallSend = 0f
    private var hallOn = false

    private var applied: Settings? = null

    // Memoria de trabajo (no se reserva nada mientras suena)
    private val wl = FloatArray(BLOCK)
    private val wr = FloatArray(BLOCK)
    private val ep = FloatArray(BLOCK)
    private val sendL = FloatArray(BLOCK)
    private val sendR = FloatArray(BLOCK)
    private val wetL = FloatArray(BLOCK)
    private val wetR = FloatArray(BLOCK)

    init {
        configure(48000)
    }

    fun configure(rate: Int) {
        sampleRate = rate.toFloat()
        epic.configure(sampleRate)
        surround.configure(sampleRate)
        reverb.configure(sampleRate)
        applied = null
        reset()
    }

    fun reset() {
        epic.reset()
        eq.reset()
        clean.reset()
        hallHp.reset()
        hallLp.reset()
        reverb.reset()
        surround.reset()
        limiter.reset()
        preL.fill(0f)
        preR.fill(0f)
        preIndex = 0
        meter.reset()
    }

    // ---------------------------------------------------------------------------------------
    // Ajustes -> filtros y parámetros
    // ---------------------------------------------------------------------------------------

    private fun reconfigure(s: Settings) {
        val fs = sampleRate.toDouble()

        // EQ
        eq.configure(s, fs)

        // Epicenter
        val p = epic.p
        p[0] = if (s.epEnabled) 1f else 0f
        p[1] = s.epPower.coerceIn(0f, 30f)
        p[2] = s.epSweep.coerceIn(40f, 200f)
        p[3] = s.epSub.coerceIn(0f, 1f)
        p[4] = s.epSubOct.coerceIn(0, 2).toFloat()
        p[5] = s.epWave.coerceIn(0f, 1f)
        p[6] = s.epFloor.coerceIn(15f, 40f)
        p[7] = s.epHarm.coerceIn(0f, 1f)
        p[8] = s.epChar.coerceIn(0f, 1f)
        p[9] = s.epDrive.coerceIn(0f, 1f)
        p[10] = s.epCeil.coerceIn(100f, 600f)
        p[11] = s.epPunch.coerceIn(0f, 1f)
        p[12] = s.epBody.coerceIn(0f, 1f)
        p[13] = s.epDens.coerceIn(0f, 1f)

        // Limpieza del grave original (para dejarle espacio al sintetizador) y prioridad del bajo
        val cleaning = s.epEnabled && s.epClean > 0.01f
        val cleanDb = if (cleaning) -9.0 * s.epClean.coerceIn(0f, 1f) else 0.0
        val headroomDb = if (s.epEnabled) -5f * s.epHead.coerceIn(0f, 1f) else 0f
        cleanActive = cleaning || headroomDb < -0.1f
        cleanGain = 10f.pow(headroomDb / 20f)
        if (cleaning) {
            Rbj.peaking(clean.coef, fs, (s.epSweep * 0.6f).coerceIn(40f, 120f).toDouble(), 1.6, cleanDb)
        } else {
            clean.coef.setUnity()
        }

        // Hall
        hallOn = s.hallOn
        val distance = s.hallDistance.coerceIn(0f, 1f)
        preDelaySamples = ((0.008f + 0.07f * distance) * sampleRate).toInt().coerceIn(1, 8000)
        val sendDb = if (hallOn && distance > 0.001f) (-24f + 30f * distance) else -96f
        hallSend = 10f.pow(sendDb / 20f)
        Rbj.highPass(hallHp.coef, fs, (20f + (1f - s.hallBass.coerceIn(0f, 1f)) * 280f).toDouble())
        Rbj.lowPass(hallLp.coef, fs, (3000f + s.hallBrightness.coerceIn(0f, 1f) * 13000f).toDouble())
        reverb.setSize(s.hallSize)

        // Surround
        val sp = surround.p
        sp[0] = if (s.surroundOn) 1f else 0f
        sp[1] = s.surroundMode.coerceIn(0, 3).toFloat()
        sp[2] = s.surroundAmount
        sp[3] = s.surroundAmbience
        sp[4] = s.surSpeed

        applied = s
    }

    // ---------------------------------------------------------------------------------------
    // Proceso
    // ---------------------------------------------------------------------------------------

    /** Procesa `n` cuadros estéreo en su lugar. */
    fun process(left: FloatArray, right: FloatArray, n: Int) {
        var done = 0
        while (done < n) {
            val m = minOf(BLOCK, n - done)
            System.arraycopy(left, done, wl, 0, m)
            System.arraycopy(right, done, wr, 0, m)
            processBlock(m)
            System.arraycopy(wl, 0, left, done, m)
            System.arraycopy(wr, 0, right, done, m)
            done += m
        }
    }

    private fun processBlock(m: Int) {
        val s = settings
        if (s !== applied) reconfigure(s)

        // 1. Epicenter: escucha la señal original
        if (s.epEnabled) {
            epic.render(wl, wr, ep, m)
        } else {
            for (i in 0 until m) ep[i] = 0f
            epic.p[0] = 0f
        }
        epicenterPeak = epic.peak
        trackedHz = epic.trackedHz

        // 2. Limpieza del grave y prioridad del bajo
        if (cleanActive) {
            clean.process(wl, wr, m)
            if (cleanGain != 1f) {
                for (i in 0 until m) {
                    wl[i] *= cleanGain
                    wr[i] *= cleanGain
                }
            }
        }

        // 3. Ecualizador
        if (s.eqEnabled) eq.process(wl, wr, m)

        // 4. Hall (solo con Concert Hall): pre-retraso -> filtros -> envío -> reverb
        if (hallOn) {
            for (i in 0 until m) {
                val readIdx = (preIndex - preDelaySamples) and 8191
                preL[preIndex] = wl[i]
                preR[preIndex] = wr[i]
                sendL[i] = preL[readIdx] * hallSend
                sendR[i] = preR[readIdx] * hallSend
                preIndex = (preIndex + 1) and 8191
            }
            hallHp.process(sendL, sendR, m)
            hallLp.process(sendL, sendR, m)
            reverb.process(sendL, sendR, wetL, wetR, m)
            for (i in 0 until m) {
                wl[i] += wetL[i]
                wr[i] += wetR[i]
            }
        }

        // 5. Suma con el epicenter (centrado)
        for (i in 0 until m) {
            wl[i] += ep[i]
            wr[i] += ep[i]
        }
        if (liveTaps) pushRing(subRing, ep, m, true)

        // 6. Surround y ampliador estéreo
        surround.process(wl, wr, m)
        if (s.wideEnabled) StereoWidener.process(wl, wr, m, s.wideAmount)

        // 7. Limitador y volumen
        limiter.process(wl, wr, m, sampleRate, s.limiterEnabled)
        val gain = if (applyVolume) s.volume.coerceIn(0f, 1f) * fade else 1f
        if (gain != 1f) {
            for (i in 0 until m) {
                wl[i] *= gain
                wr[i] *= gain
            }
        }

        // 8. Lo que oye el usuario se mide y se guarda para dibujarlo
        if (liveTaps) {
            meter.process(wl, wr, m, sampleRate)
            for (i in 0 until m) ep[i] = 0.5f * (wl[i] + wr[i])
            pushRing(mixRing, ep, m, false)
        }
    }

    private fun pushRing(ring: FloatArray, data: FloatArray, m: Int, isSub: Boolean) {
        var w = (if (isSub) subWritten else mixWritten)
        for (i in 0 until m) {
            ring[(w and RING_MASK.toLong()).toInt()] = data[i]
            w++
        }
        if (isSub) subWritten = w else mixWritten = w
    }

    /** Copia el audio más reciente de la mezcla (el más viejo primero). Devuelve cuánto hay. */
    fun snapshotMix(dest: FloatArray, count: Int): Int = snapshot(mixRing, mixWritten, dest, count)

    /** Igual, pero de la salida del epicenter. */
    fun snapshotSub(dest: FloatArray, count: Int): Int = snapshot(subRing, subWritten, dest, count)

    private fun snapshot(ring: FloatArray, written: Long, dest: FloatArray, count: Int): Int {
        val available = minOf(written, RING.toLong()).toInt()
        val n = minOf(count, available)
        // Lo que no hay se rellena con silencio al principio
        val pad = count - n
        for (i in 0 until pad) dest[i] = 0f
        val start = written - n
        for (i in 0 until n) {
            dest[pad + i] = ring[((start + i) and RING_MASK.toLong()).toInt()]
        }
        return n
    }

    /** Para que la pantalla se apague cuando se pausa. */
    fun clearTaps() {
        mixWritten = 0
        subWritten = 0
        mixRing.fill(0f)
        subRing.fill(0f)
        meter.reset()
        epicenterPeak = 0f
    }

    /** Cuántos segundos extra hay que seguir procesando para que el Hall se apague. */
    fun tailSeconds(): Float {
        val s = settings
        return if (s.hallOn) 6f else 0.5f
    }
}
