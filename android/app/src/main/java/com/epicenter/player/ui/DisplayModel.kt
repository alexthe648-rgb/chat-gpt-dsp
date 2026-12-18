package com.epicenter.player.ui

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** Lo que el motor mide en este instante. */
class DisplaySnapshot(
    val spectrum: FloatArray,
    val leftDb: Float,
    val rightDb: Float,
    val lowDb: Float,
    val woofer: Float,
    val beatTick: Int,
    val beatStrength: Float,
    val playing: Boolean
)

/** Una onda que sale del woofer cuando pega un golpe de grave. */
class DisplayRing(val id: Int, val birth: Double, val strength: Double)

/** Lo que se dibuja en un cuadro de la pantalla (ya suavizado). */
class ShownFrame(
    val bars: DoubleArray,
    val peaks: DoubleArray,
    val history: List<DoubleArray>,
    val drift: Double,
    val left: Double,
    val right: Double,
    val leftPeak: Double,
    val rightPeak: Double,
    val leftDb: Double,
    val rightDb: Double,
    val lowDb: Double,
    val cone: Double,
    val flash: Double,
    val rings: List<DisplayRing>,
    val time: Double
) {
    companion object {
        val EMPTY = ShownFrame(
            DoubleArray(0), DoubleArray(0), emptyList(), 0.0, 0.0, 0.0, 0.0, 0.0, -80.0, -80.0, -80.0, 0.0, 0.0, emptyList(), 0.0
        )
    }
}

/**
 * Suaviza las mediciones para que se vea como un aparato de verdad:
 * sube rápido, baja lento y los picos se quedan un momento arriba.
 */
class DisplayModel {
    private var lastTime = 0.0
    private var bars = DoubleArray(0)
    private var peaks = DoubleArray(0)
    private var peakHold = DoubleArray(0)

    private var history = ArrayList<DoubleArray>()
    private var lastPush = 0.0
    private val pushInterval = 0.07
    private val maxRows = 11

    private var left = 0.0
    private var right = 0.0
    private var leftPeak = 0.0
    private var rightPeak = 0.0
    private var leftHold = 0.0
    private var rightHold = 0.0

    private var lowDb = -80.0
    private var cone = 0.0
    private var kick = 0.0
    private var flash = 0.0
    private var lastBeatTick = -1
    private var rings = ArrayList<DisplayRing>()
    private var ringCounter = 0

    /** true cuando ya todo está en cero (la pantalla puede dejar de animarse). */
    var settled = true
        private set

    private fun fraction(db: Float): Double = ((db + 60.0) / 60.0).coerceIn(0.0, 1.0)

    /** `now` en segundos (cualquier reloj que avance). */
    fun advance(now: Double, s: DisplaySnapshot): ShownFrame {
        var dt = now - lastTime
        if (lastTime == 0.0 || dt > 0.25) dt = 1.0 / 45.0
        dt = dt.coerceIn(0.001, 0.1)
        lastTime = now

        val count = s.spectrum.size
        if (bars.size != count) {
            bars = DoubleArray(count)
            peaks = DoubleArray(count)
            peakHold = DoubleArray(count)
            history = ArrayList()
        }
        val attack = 1 - exp(-dt / 0.035)
        val release = 1 - exp(-dt / 0.16)
        var motion = false
        for (i in 0 until count) {
            val target = if (s.playing) s.spectrum[i].coerceIn(0f, 1f).toDouble() else 0.0
            val amount = if (target > bars[i]) attack else release
            bars[i] += (target - bars[i]) * amount

            if (bars[i] >= peaks[i]) {
                peaks[i] = bars[i]
                peakHold[i] = 0.45
            } else if (peakHold[i] > 0) {
                peakHold[i] -= dt
            } else {
                peaks[i] = max(bars[i], peaks[i] - 0.9 * dt)
            }
            if (bars[i] > 0.01 || peaks[i] > 0.01) motion = true
        }

        // Estela: cada ratito se guarda una copia del espectro y se aleja hacia el fondo
        if (lastPush == 0.0 || now - lastPush > 0.5) lastPush = now
        if (now - lastPush >= pushInterval) {
            lastPush = now
            history.add(0, bars.copyOf())
            if (history.size > maxRows) history.removeAt(history.size - 1)
        }
        val drift = ((now - lastPush) / pushInterval).coerceIn(0.0, 1.0)
        var trailActive = false
        for (row in history) {
            if ((row.maxOrNull() ?: 0.0) > 0.01) { trailActive = true; break }
        }

        // Volumen izquierdo y derecho
        val targetL = if (s.playing) fraction(s.leftDb) else 0.0
        val targetR = if (s.playing) fraction(s.rightDb) else 0.0
        val fast = 1 - exp(-dt / 0.02)
        val slow = 1 - exp(-dt / 0.28)
        left += (targetL - left) * (if (targetL > left) fast else slow)
        right += (targetR - right) * (if (targetR > right) fast else slow)

        if (left >= leftPeak) { leftPeak = left; leftHold = 1.0 }
        else if (leftHold > 0) leftHold -= dt
        else leftPeak = max(left, leftPeak - 0.4 * dt)
        if (right >= rightPeak) { rightPeak = right; rightHold = 1.0 }
        else if (rightHold > 0) rightHold -= dt
        else rightPeak = max(right, rightPeak - 0.4 * dt)

        // Grave
        val targetLow = if (s.playing) s.lowDb.toDouble() else -80.0
        val lowRate = if (targetLow > lowDb) 1 - exp(-dt / 0.05) else 1 - exp(-dt / 0.25)
        lowDb += (targetLow - lowDb) * lowRate

        val targetCone = if (s.playing) s.woofer.coerceIn(0f, 1f).toDouble() else 0.0
        val coneRate = if (targetCone > cone) 1 - exp(-dt / 0.03) else 1 - exp(-dt / 0.12)
        cone += (targetCone - cone) * coneRate

        // Golpes de grave: onda, destello y empujón del cono
        if (s.beatTick != lastBeatTick) {
            if (lastBeatTick >= 0 && s.playing) {
                val strength = s.beatStrength.coerceIn(0f, 1f).toDouble()
                ringCounter += 1
                rings.add(DisplayRing(ringCounter, now, strength))
                flash = max(flash, strength)
                kick = max(kick, strength)
            }
            lastBeatTick = s.beatTick
        }
        flash *= exp(-dt / 0.18)
        kick *= exp(-dt / 0.12)
        rings.removeAll { now - it.birth > 0.9 }

        val shownCone = min(cone * 0.75 + kick * 0.5, 1.0)

        settled = !motion && !trailActive && shownCone < 0.01 && flash < 0.01 && left < 0.005 &&
            right < 0.005 && rings.isEmpty()

        return ShownFrame(
            bars = bars.copyOf(), peaks = peaks.copyOf(), history = history.toList(), drift = drift,
            left = left, right = right, leftPeak = leftPeak, rightPeak = rightPeak,
            leftDb = if (left < 0.005) -80.0 else left * 60 - 60,
            rightDb = if (right < 0.005) -80.0 else right * 60 - 60,
            lowDb = lowDb, cone = shownCone, flash = flash, rings = rings.toList(), time = now
        )
    }
}
