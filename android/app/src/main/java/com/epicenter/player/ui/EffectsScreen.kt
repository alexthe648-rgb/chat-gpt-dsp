package com.epicenter.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import kotlin.math.max
import kotlin.math.roundToInt

private fun pct(v: Float) = "${(v * 100).roundToInt()}%"

@Composable
fun EffectsScreen() {
    val engine = LocalEngine.current
    val s = engine.settings

    ScreenScroll(spacing = 28.dp) {
        ScreenHeader("DSP EFFECTS", "EFECTOS", "Concert Hall, surround y ampliador estéreo")

        // ---- Concert Hall ----
        FXSection(
            "CONCERT HALL", "Una sala de conciertos: tú eliges en qué fila te sientas",
            s.concertEnabled, { on -> engine.update { it.copy(concertEnabled = on) } }
        ) {
            TwoColumns(
                listOf(
                    { m -> KnobCard("FILA", s.concertRowName, s.concertRow, 0f..1f, m, s.concertEnabled, 104.dp) { v -> engine.update { it.copy(concertRow = v) } } },
                    { m -> KnobCard("SALA", s.hallSizeName, s.concertRoom, 0f..1f, m, s.concertEnabled, 104.dp) { v -> engine.update { it.copy(concertRoom = v) } } },
                    { m -> KnobCard("PÚBLICO", pct(s.concertCrowd), s.concertCrowd, 0f..1f, m, s.concertEnabled, 104.dp) { v -> engine.update { it.copy(concertCrowd = v) } } }
                )
            )
            Note("Fila: de primera fila (sonido directo) hasta el fondo (más sala y más lejos). Público: cuánto ambiente suena alrededor. Al apagarlo, el Surround vuelve a como lo tenías. Mejor con audífonos; no toca los graves.")
        }

        // ---- Surround ----
        FXSection(
            "SURROUND", "Sonido que te rodea, pensado para audífonos",
            s.surEnabled, { on -> engine.update { it.copy(surEnabled = on) } }
        ) {
            if (s.concertEnabled) {
                Note("Concert Hall está controlando el surround mientras esté prendido. Apágalo para elegir Cine, Disco o 8D.")
            } else {
                val modes = listOf(0, 2, 3)
                val pick = modes.indexOf(s.surMode).coerceAtLeast(0)
                OptionPicker(listOf("CINE", "DISCO", "8D"), pick) { i -> engine.update { it.copy(surMode = modes[i]) } }
                Note(
                    when (s.surMode) {
                        0 -> "Cine: las voces al centro y los efectos suenan detrás de ti."
                        2 -> "Disco: el sonido te rodea por los lados y por atrás."
                        else -> "8D: el sonido da vueltas alrededor de tu cabeza. Ajusta qué tan rápido con GIRO."
                    }
                )
                val knobs = mutableListOf<@Composable (Modifier) -> Unit>(
                    { m -> KnobCard("CANTIDAD", pct(s.surAmount), s.surAmount, 0f..1f, m, s.surEnabled, 104.dp) { v -> engine.update { it.copy(surAmount = v) } } },
                    { m -> KnobCard("AMBIENTE", pct(s.surAmbience), s.surAmbience, 0f..1f, m, s.surEnabled, 104.dp) { v -> engine.update { it.copy(surAmbience = v) } } }
                )
                if (s.surMode == 3) {
                    knobs.add { m ->
                        KnobCard(
                            "GIRO", "${(360f / max(s.surSpeed, 1f)).roundToInt()} s/vuelta", s.surSpeed, 10f..360f, m, s.surEnabled, 104.dp
                        ) { v -> engine.update { it.copy(surSpeed = v) } }
                    }
                }
                TwoColumns(knobs)
            }
            Note("Funciona mejor con audífonos. No toca los graves (menos de 140 Hz), así que el epicenter queda igual.")
        }

        // ---- Ampliador ----
        FXSection(
            "AMPLIADOR ESTÉREO", "Abre o cierra el ancho del sonido",
            s.wideEnabled, { on -> engine.update { it.copy(wideEnabled = on) } }
        ) {
            TwoColumns(
                listOf { m -> KnobCard("AMPLITUD", pct(s.wideAmount), s.wideAmount, 0f..2.5f, m, s.wideEnabled, 104.dp) { v -> engine.update { it.copy(wideAmount = v) } } }
            )
            Note("100% es el sonido original. Menos de 100% lo junta hacia el centro; más lo abre.")
        }

        // ---- Salida ----
        FXSection(
            "SALIDA", "Volumen y limitador",
            s.limiterEnabled, { on -> engine.update { it.copy(limiterEnabled = on) } }
        ) {
            Column(
                Modifier.fillMaxWidth().cardStyle(radius = 30.dp).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                DisplayText(pct(s.volume), 40.sp)
                Knob(s.volume, 0f..1f, 160.dp) { v -> engine.setVolume(v) }
                Text("VOLUMEN", color = Theme.muted, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Eyebrow("NIVEL DE SALIDA", Theme.muted)
                    val f = engine.frame
                    LevelMeter(((max(f.peakLeftDb, f.peakRightDb) + 60f) / 60f).coerceIn(0f, 1f))
                }
            }
            Note("El interruptor de arriba es el limitador maestro: evita que el sonido se pase del tope y distorsione cuando subes la potencia del epicenter.")
        }
    }
}
