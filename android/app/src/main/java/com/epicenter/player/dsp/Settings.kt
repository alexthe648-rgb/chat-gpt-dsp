package com.epicenter.player.dsp

import kotlin.math.log10
import kotlin.math.pow

/** Constantes del ecualizador de 32 bandas. */
object Eq {
    const val BANDS = 32

    /** 32 frecuencias repartidas de forma logarítmica entre 20 Hz y 20 kHz. */
    val frequencies: List<Float> = List(BANDS) { index ->
        val t = index.toFloat() / (BANDS - 1)
        20f * 1000f.pow(t)
    }

    val filterNames = listOf(
        "Campana", "Shelf grave", "Shelf agudo", "Pasa bajos", "Pasa altos", "Pasa banda", "Notch"
    )

    /** Solo la campana y los shelf usan la ganancia; los demás la ignoran. */
    fun typeUsesGain(type: Int): Boolean = type in 0..2
}

/** Por dónde está saliendo el audio ahora mismo. */
enum class OutputKind(val title: String, val key: String) {
    SPEAKER("Bocina del teléfono", "speaker"),
    WIRED("Audífonos con cable", "wired"),
    BLUETOOTH("Bluetooth", "bluetooth"),
    OTHER("Otra salida", "other")
}

/**
 * Todo lo que define el sonido y que se guarda solo.
 * Es inmutable: para cambiar algo se hace una copia (`copy`) y el motor de audio
 * la recoge en el siguiente bloque.
 */
data class Settings(
    val volume: Float = 0.8f,
    val limiterEnabled: Boolean = true,
    val profilesEnabled: Boolean = true,

    // Ecualizador
    val eqEnabled: Boolean = true,
    val eqGains: List<Float> = List(Eq.BANDS) { 0f },
    val eqFreqs: List<Float> = Eq.frequencies,
    val eqWidths: List<Float> = List(Eq.BANDS) { 0.5f },
    val eqTypes: List<Int> = List(Eq.BANDS) { 0 },

    // Epicenter
    val epEnabled: Boolean = true,
    val epPower: Float = 10f,
    val epSweep: Float = 80f,
    val epSub: Float = 0.7f,
    val epSubOct: Int = 0,
    val epWave: Float = 0.25f,
    val epFloor: Float = 10f,
    val epHarm: Float = 0.5f,
    val epChar: Float = 0.4f,
    val epDrive: Float = 0.4f,
    val epCeil: Float = 260f,
    val epPunch: Float = 0.38f,
    val epBody: Float = 0.72f,
    val epDens: Float = 0.48f,
    val epClean: Float = 0.3f,
    val epHead: Float = 0.3f,

    // Ampliador estéreo
    val wideEnabled: Boolean = false,
    val wideAmount: Float = 1.4f,

    // Surround
    val surEnabled: Boolean = false,
    /** 0 Cine, 2 Disco, 3 8D (el 1, Concierto, vive solo en Concert Hall) */
    val surMode: Int = 0,
    val surAmount: Float = 0.7f,
    val surAmbience: Float = 0.5f,
    val surSpeed: Float = 40f,

    // Concert Hall: prende el Hall y el Surround (Concierto) juntos
    val concertEnabled: Boolean = false,
    val concertRow: Float = 0.35f,
    val concertRoom: Float = 0.6f,
    val concertCrowd: Float = 0.5f,

    // Transición suave entre canciones de la biblioteca local.
    val crossfadeEnabled: Boolean = true,
    val crossfadeDurationMs: Int = 5000
) : java.io.Serializable {
    // ---- Lo que de verdad suena en el Hall y el Surround ----
    // Con Concert Hall prendido, él manda sobre los dos; al apagarlo, el Surround
    // vuelve solo a como lo tenías.

    val hallOn: Boolean get() = concertEnabled
    val hallDistance: Float get() = 0.18f + 0.55f * concertRow.coerceIn(0f, 1f)
    val hallSize: Float get() = 0.45f + 0.5f * concertRoom.coerceIn(0f, 1f)
    val hallBrightness: Float get() = 0.78f - 0.3f * concertRow.coerceIn(0f, 1f)
    val hallBass: Float get() = 0.25f

    val surroundOn: Boolean get() = concertEnabled || surEnabled
    val surroundMode: Int get() = if (concertEnabled) 1 else surMode
    val surroundAmount: Float
        get() = if (concertEnabled) {
            (0.45f + 0.35f * concertRow.coerceIn(0f, 1f) + 0.2f * concertCrowd.coerceIn(0f, 1f)).coerceAtMost(1f)
        } else surAmount
    val surroundAmbience: Float
        get() = if (concertEnabled) 0.25f + 0.7f * concertCrowd.coerceIn(0f, 1f) else surAmbience

    val hallSizeName: String
        get() {
            val index = (hallSize * 5).let { Math.round(it) }.coerceIn(0, 5)
            return HALL_NAMES[index]
        }

    val concertRowName: String
        get() = when {
            concertRow < 0.15f -> "1ª FILA"
            concertRow < 0.4f -> "CERCA"
            concertRow < 0.65f -> "MEDIA"
            concertRow < 0.88f -> "LEJOS"
            else -> "FONDO"
        }

    /** ¿Las 32 bandas están como el preset? (para marcarlo en pantalla) */
    fun eqEquals(other: EqState): Boolean =
        eqGains == other.gains && eqFreqs == other.freqs && eqWidths == other.widths && eqTypes == other.types

    fun withEq(state: EqState): Settings = copy(
        eqGains = state.gains, eqFreqs = state.freqs, eqWidths = state.widths, eqTypes = state.types
    )

    fun eqState(): EqState = EqState(eqGains, eqFreqs, eqWidths, eqTypes)

    companion object {
        val HALL_NAMES = listOf("Salón chico", "Salón", "Hall", "Hall grande", "Auditorio", "Catedral")
    }
}

/** Las 32 bandas completas: ganancia, frecuencia, ancho (en octavas) y tipo de filtro. */
data class EqState(
    val gains: List<Float>,
    val freqs: List<Float>,
    val widths: List<Float>,
    val types: List<Int>
) {
    val isValid: Boolean
        get() = gains.size == Eq.BANDS && freqs.size == Eq.BANDS && widths.size == Eq.BANDS && types.size == Eq.BANDS

    companion object {
        fun flat() = EqState(
            gains = List(Eq.BANDS) { 0f },
            freqs = Eq.frequencies,
            widths = List(Eq.BANDS) { 0.5f },
            types = List(Eq.BANDS) { 0 }
        )
    }
}

data class CustomEqPreset(val id: String, val name: String, val state: EqState)

// ---------------------------------------------------------------------------------------------
// Presets del ecualizador
// ---------------------------------------------------------------------------------------------

class EqPreset(val name: String, private val points: List<Pair<Float, Float>>) {

    private fun gainAt(frequency: Float): Float {
        val first = points.first()
        val last = points.last()
        if (frequency <= first.first) return first.second
        if (frequency >= last.first) return last.second
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            if (frequency <= b.first) {
                val t = (log10(frequency) - log10(a.first)) / (log10(b.first) - log10(a.first))
                return a.second + (b.second - a.second) * t
            }
        }
        return last.second
    }

    /** El preset completo: bandas en su lugar de fábrica y solo cambian las ganancias. */
    fun state(): EqState = EqState.flat().copy(gains = Eq.frequencies.map { gainAt(it) })

    companion object {
        val all = listOf(
            EqPreset("Neutral", listOf(20f to 0f, 20000f to 0f)),
            EqPreset("Bass Boost", listOf(20f to 5f, 60f to 6f, 120f to 4f, 250f to 1f, 500f to 0f, 20000f to 0f)),
            EqPreset(
                "Vocal",
                listOf(20f to -2f, 150f to -1f, 400f to 0f, 1000f to 2f, 3000f to 4f, 6000f to 2f, 10000f to 0f, 20000f to -1f)
            ),
            EqPreset(
                "Warm",
                listOf(20f to 2f, 120f to 3f, 400f to 2f, 1500f to 0f, 4000f to -1.5f, 10000f to -3f, 20000f to -4f)
            ),
            EqPreset(
                "Rock",
                listOf(20f to 4f, 80f to 4f, 250f to 1f, 800f to -1f, 2500f to 2f, 6000f to 4f, 12000f to 3f, 20000f to 2f)
            ),
            EqPreset(
                "Electronic",
                listOf(20f to 5f, 60f to 5f, 200f to 1f, 1000f to -1f, 3000f to 1f, 8000f to 3f, 16000f to 4f, 20000f to 3f)
            )
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Presets del epicenter (puntos de partida para el carro)
// ---------------------------------------------------------------------------------------------

class EpicenterPreset(
    val name: String,
    val power: Float, val sweep: Float, val sub: Float, val subOctave: Int, val wave: Float,
    val floorHz: Float, val harmonics: Float, val character: Float, val drive: Float,
    val ceilingHz: Float, val punch: Float, val body: Float, val density: Float,
    val clean: Float, val headroom: Float
) {
    fun applyTo(s: Settings): Settings = s.copy(
        epPower = power, epSweep = sweep, epSub = sub, epSubOct = subOctave, epWave = wave,
        epFloor = floorHz, epHarm = harmonics, epChar = character, epDrive = drive,
        epCeil = ceilingHz, epPunch = punch, epBody = body, epDens = density,
        epClean = clean, epHead = headroom
    )

    companion object {
        val balanced = EpicenterPreset(
            "BALANCEADO", 10f, 80f, 0.78f, 0, 0.12f, 10f, 0.55f, 0.38f, 0.32f, 260f, 0.38f, 0.72f, 0.48f, 0.3f, 0.3f
        )
        val boom = EpicenterPreset(
            "BOOM", 16f, 70f, 0.95f, 2, 0.5f, 20f, 0.35f, 0.2f, 0.3f, 200f, 0.35f, 0.8f, 0.6f, 0.5f, 0.5f
        )
        val tight = EpicenterPreset(
            "GOLPE SECO", 12f, 100f, 0.55f, 0, 0.1f, 26f, 0.6f, 0.6f, 0.55f, 320f, 0.95f, 0.2f, 0.5f, 0.35f, 0.3f
        )
        val warm = EpicenterPreset(
            "CÁLIDO", 9f, 85f, 0.6f, 0, 0f, 24f, 0.7f, 0.05f, 0.15f, 220f, 0.4f, 0.6f, 0.35f, 0.25f, 0.25f
        )
        val aggressive = EpicenterPreset(
            "AGRESIVO", 13f, 110f, 0.6f, 0, 0.75f, 25f, 0.85f, 0.9f, 0.85f, 420f, 0.7f, 0.4f, 0.65f, 0.3f, 0.4f
        )
        val hifi = EpicenterPreset(
            "LIMPIO", 6f, 70f, 0.45f, 0, 0f, 24f, 0.25f, 0.3f, 0.1f, 180f, 0.3f, 0.5f, 0.2f, 0.15f, 0.15f
        )
        val deep = EpicenterPreset(
            "PROFUNDO", 14f, 60f, 1f, 1, 0.15f, 18f, 0.3f, 0.2f, 0.2f, 160f, 0.3f, 0.9f, 0.5f, 0.5f, 0.45f
        )

        val all = listOf(balanced, boom, tight, warm, aggressive, hifi, deep)
    }
}
