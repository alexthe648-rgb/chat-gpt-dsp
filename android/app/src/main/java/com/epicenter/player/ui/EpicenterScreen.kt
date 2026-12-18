package com.epicenter.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.epicenter.player.dsp.BassAnalyzer
import com.epicenter.player.dsp.EpicenterPreset
import java.util.Locale
import kotlin.math.ln
import kotlin.math.roundToInt

object LCD {
    val gold = Theme.gold
    val amber = Color(1.0f, 0.55f, 0.20f)
    val red = Theme.hot
    val off = Color.White.copy(alpha = 0.07f)
    val label = Color(0.90f, 0.78f, 0.55f).copy(alpha = 0.55f)
    val ink = Color(0.040f, 0.030f, 0.026f)
    fun level(fraction: Float): Color = when {
        fraction >= 0.9f -> red
        fraction >= 0.7f -> amber
        else -> gold
    }
}

private fun pct(v: Float) = "${(v * 100).roundToInt()}%"

@Composable
fun EpicenterScreen(onTab: (AppTab) -> Unit) {
    val engine = LocalEngine.current
    val s = engine.settings
    var selectedPreset by remember { mutableStateOf<String?>(null) }
    val on = s.epEnabled

    ScreenScroll {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) { ScreenHeader("EPICENTER DSP 2.6122", "EPICENTER DSP", "Sintetizador de bajos") }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (engine.isAutoTuning) "ANALIZANDO…" else "AJUSTE AUTO", color = Color.White, fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp,
                    modifier = Modifier.alpha(if (engine.hasTrack) 1f else 0.5f).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))
                        .border(1.dp, Theme.red.copy(alpha = 0.7f), CircleShape)
                        .clickable(enabled = engine.hasTrack && !engine.isAutoTuning) { engine.autoAdjustEpicenter() }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                )
                PillSwitch(if (on) "ACTIVE" else "BYPASS", on) { v -> engine.update { it.copy(epEnabled = v) } }
            }
        }

        Note("Escucha el grave de tu música, sigue la nota y fabrica por su cuenta un subgrave limpio y una capa de armónicos. Los armónicos son lo que hace que el bajo se sienta aunque la bocina no llegue tan abajo. Tú decides cuánto de cada cosa.")

        // Presets
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Eyebrow("PRESETS PARA EL CARRO", Theme.muted)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (preset in EpicenterPreset.all) {
                    val sel = selectedPreset == preset.name
                    Text(
                        preset.name, color = if (sel) Color.White else Theme.muted, fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp,
                        modifier = Modifier.clip(CircleShape)
                            .background(if (sel) Theme.fire else Brush.linearGradient(listOf(gray(0.1f), gray(0.1f))))
                            .clickable { engine.update { preset.applyTo(it) }; selectedPreset = preset.name }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
            Muted("Son puntos de partida: elige uno y luego muévele a las perillas hasta que se sienta como lo quieres.", 13.sp)
        }

        // Tarjeta principal
        Column(
            Modifier.fillMaxWidth().cardStyle(radius = 34.dp).padding(vertical = 26.dp, horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            StatusPill(
                if (!on) "EPICENTER ENGINE BYPASS" else if (engine.isPlaying) "EPICENTER ENGINE ACTIVE" else "EPICENTER ENGINE STANDBY",
                on && engine.isPlaying
            )
            DisplayText(if (s.epPower < 0.5f) "0 dB" else "+${s.epPower.roundToInt()} dB", 52.sp)
            Knob(s.epPower, 0f..30f, 200.dp, on) { v -> engine.update { it.copy(epPower = v) } }
            Text("POTENCIA", color = Theme.muted, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
            engine.autoTuneMessage?.let { Text(it, color = Theme.red, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        }

        // Lupa del grave
        Column(Modifier.fillMaxWidth().cardStyle(radius = 30.dp).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DisplayText("GRAVE EN VIVO", 20.sp)
                Muted("De 15 a 300 Hz. Dorado: lo que oyes. Rojo: lo que genera el epicenter (sub y armónicos). Líneas punteadas: el piso y el sweep.", 14.sp)
            }
            BassScope()
        }

        // ENTRADA
        FXSection("ENTRADA", "Qué parte del grave de tu música escucha") {
            TwoColumns(listOf { m ->
                KnobCard("SWEEP", "${s.epSweep.roundToInt()} Hz", s.epSweep, 40f..200f, m, on, 104.dp) { v -> engine.update { it.copy(epSweep = v) } }
            })
            Note("El epicenter analiza el grave de 24 Hz hasta el sweep. Más bajo (50 a 70 Hz): solo bombo y subgrave. Más alto (100 a 150 Hz): también el bajo eléctrico y las notas graves.")
        }

        // SUBGRAVE
        FXSection("SUBGRAVE", "Una onda limpia, enganchada a cada nota, una o dos octavas abajo") {
            OptionPicker(listOf("1 OCTAVA", "2 OCTAVAS", "AMBAS"), s.epSubOct.coerceIn(0, 2)) { i -> engine.update { it.copy(epSubOct = i) } }
            val wave = s.epWave
            val waveName = when {
                wave < 0.15f -> "SENO"; wave < 0.42f -> "SENO+"; wave < 0.58f -> "TRIÁNGULO"; wave < 0.85f -> "TRI+"; else -> "CUADRADA"
            }
            TwoColumns(
                listOf(
                    { m -> KnobCard("SUB", pct(s.epSub), s.epSub, 0f..1f, m, on, 104.dp) { v -> engine.update { it.copy(epSub = v) } } },
                    { m -> KnobCard("ONDA", waveName, s.epWave, 0f..1f, m, on, 104.dp) { v -> engine.update { it.copy(epWave = v) } } },
                    { m -> KnobCard("PISO", "${s.epFloor.roundToInt()} Hz", s.epFloor, 8f..35f, m, on, 104.dp) { v -> engine.update { it.copy(epFloor = v) } } }
                )
            )
            Note("Onda: el seno da el subgrave más suave; las formas más agresivas añaden armónicos. Piso: límite inferior del subgrave generado. Con 10–12 Hz permites notas de 16–20 Hz en un sistema capaz de reproducirlas; en bocinas pequeñas esas frecuencias pueden no sentirse.")
        }

        // ARMÓNICOS
        FXSection("ARMÓNICOS", "Lo que hace que el bajo se escuche y se sienta aunque la bocina no llegue") {
            val ch = s.epChar
            val charName = if (ch < 0.15f) "PARES" else if (ch > 0.85f) "IMPARES" else "MIXTO"
            TwoColumns(
                listOf(
                    { m -> KnobCard("ARMÓNICOS", pct(s.epHarm), s.epHarm, 0f..1f, m, on, 104.dp) { v -> engine.update { it.copy(epHarm = v) } } },
                    { m -> KnobCard("CARÁCTER", charName, s.epChar, 0f..1f, m, on, 104.dp) { v -> engine.update { it.copy(epChar = v) } } },
                    { m -> KnobCard("DRIVE", pct(s.epDrive), s.epDrive, 0f..1f, m, on, 104.dp) { v -> engine.update { it.copy(epDrive = v) } } },
                    { m -> KnobCard("TECHO", "${s.epCeil.roundToInt()} Hz", s.epCeil, 100f..600f, m, on, 104.dp) { v -> engine.update { it.copy(epCeil = v) } } }
                )
            )
            Note("Carácter: los pares suenan cálidos y redondos; los impares, más duros y con mordida. Drive: más saturación, que agrega armónicos más altos. Techo: hasta dónde llegan; más bajo es más limpio, más alto da más presencia.")
        }

        // DINÁMICA
        FXSection("DINÁMICA", "Cómo entra y cuánto dura cada nota") {
            TwoColumns(
                listOf(
                    { m -> KnobCard("GOLPE", pct(s.epPunch), s.epPunch, 0f..1f, m, on, 104.dp) { v -> engine.update { it.copy(epPunch = v) } } },
                    { m -> KnobCard("CUERPO", pct(s.epBody), s.epBody, 0f..1f, m, on, 104.dp) { v -> engine.update { it.copy(epBody = v) } } },
                    { m -> KnobCard("DENSIDAD", pct(s.epDens), s.epDens, 0f..1f, m, on, 104.dp) { v -> engine.update { it.copy(epDens = v) } } }
                )
            )
            Note("Golpe: resalta el ataque del bombo. Cuerpo: cuánto se sostiene la nota (alto = boom largo, bajo = seco). Densidad: compresión, para que el bajo no suba y baje de volumen.")
        }

        // MEZCLA
        FXSection("MEZCLA", "Cómo convive con el grave original") {
            TwoColumns(
                listOf(
                    { m -> KnobCard("LIMPIEZA", if (s.epClean < 0.01f) "OFF" else pct(s.epClean), s.epClean, 0f..1f, m, on, 104.dp) { v -> engine.update { it.copy(epClean = v) } } },
                    { m -> KnobCard("PRIORIDAD", if (s.epHead < 0.01f) "OFF" else pct(s.epHead), s.epHead, 0f..1f, m, on, 104.dp) { v -> engine.update { it.copy(epHead = v) } } },
                    { m -> KnobCard("VOLUME", pct(s.volume), s.volume, 0f..1f, m, true, 104.dp) { v -> engine.setVolume(v) } }
                )
            )
            Note("Limpieza: baja un poco el grave original donde entra el sintetizador, para que no se amontonen. Prioridad: baja toda la música hasta 5 dB para que el bajo tenga espacio sin chocar con el limitador. Potencia: de 0 a +30 dB; arriba de +18 dB pega muy fuerte, sube poco a poco.")
        }

        // Atajos
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            for ((icon, title, text, target) in listOf(
                Quad(Icons.Filled.Tune, "ECUALIZADOR", "Presets y 32 bandas", AppTab.EQ),
                Quad(Icons.Filled.Waves, "EFECTOS", "Concert Hall y surround", AppTab.EFFECTS)
            )) {
                Column(
                    Modifier.weight(1f).cardStyle(radius = 28.dp).clickable { onTab(target) }.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(icon, null, tint = Theme.gold, modifier = Modifier.size(24.dp))
                    DisplayText(title, 16.sp)
                    Muted(text, 14.sp)
                }
            }
        }
    }
}

private data class Quad(val a: androidx.compose.ui.graphics.vector.ImageVector, val b: String, val c: String, val d: AppTab)

// ---------------------------------------------------------------------------------------------
// Lupa del grave
// ---------------------------------------------------------------------------------------------

private const val LOW_HZ = 15f
private const val HIGH_HZ = 300f

@Composable
fun BassScope() {
    val engine = LocalEngine.current
    val measurer = rememberTextMeasurer()
    DisposableEffect(Unit) {
        engine.wantsBass = true
        onDispose { engine.wantsBass = false }
    }
    val mix = engine.bassMix
    val sub = engine.bassSub
    val floorHz = engine.settings.epFloor
    val sweepHz = engine.settings.epSweep

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Column {
                Eyebrow("SUB", Theme.muted)
                val hz = engine.subNoteHz
                Text(
                    if (hz > 0) String.format(Locale.US, "%.0f Hz", hz) else "— Hz",
                    color = if (hz > 0) Theme.gold else Theme.muted, fontSize = 30.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace
                )
            }
            Column {
                Eyebrow("NIVEL", Theme.muted)
                val db = engine.subPeakDb
                Text(
                    if (db > -89f) String.format(Locale.US, "%.0f dB", db) else "— dB",
                    color = if (db > -89f) Color.White else Theme.muted, fontSize = 30.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace
                )
            }
        }

        Canvas(
            Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(18.dp))
                .background(Brush.verticalGradient(listOf(Color(0.075f, 0.055f, 0.040f), LCD.ink)))
                .border(1.dp, Theme.gold.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
        ) { drawScope(measurer, mix, sub, floorHz, sweepHz) }

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendDot(Theme.gold, "Lo que oyes")
            LegendDot(Theme.hot, "Sub y armónicos generados")
        }
    }
}

@Composable
private fun LegendDot(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(9.dp)) { drawCircle(color) }
        Muted(text, 13.sp)
    }
}

private fun xFor(hz: Float, left: Float, width: Float): Float {
    val c = hz.coerceIn(LOW_HZ, HIGH_HZ)
    val t = ln(c / LOW_HZ) / ln(HIGH_HZ / LOW_HZ)
    return left + t * width
}

private fun DrawScope.drawScope(measurer: TextMeasurer, mix: FloatArray, sub: FloatArray, floorHz: Float, sweepHz: Float) {
    val left = 10.dp.toPx()
    val top = 34.dp.toPx()
    val width = (size.width - 20.dp.toPx()).coerceAtLeast(1f)
    val height = (size.height - 58.dp.toPx()).coerceAtLeast(1f)
    val bottom = top + height
    val right = left + width

    for (step in 1..3) {
        val y = bottom - height * step / 4f
        drawLine(Theme.gold.copy(alpha = 0.06f), Offset(left, y), Offset(right, y), 1f)
    }
    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
    val fx = xFor(floorHz, left, width)
    drawLine(Theme.hot.copy(alpha = 0.6f), Offset(fx, top), Offset(fx, bottom), 1.5.dp.toPx(), pathEffect = dash)
    val sx = xFor(sweepHz, left, width)
    drawLine(Theme.gold.copy(alpha = 0.6f), Offset(sx, top), Offset(sx, bottom), 1.5.dp.toPx(), pathEffect = dash)

    val labelStyle = TextStyle(color = LCD.label, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    for ((hz, label) in listOf(20f to "20", 30f to "30", 50f to "50", 75f to "75", 100f to "100", 150f to "150", 300f to "300 Hz")) {
        val x = xFor(hz, left, width)
        drawLine(Theme.gold.copy(alpha = 0.07f), Offset(x, top), Offset(x, bottom), 1f)
        val m = measurer.measure(label, labelStyle)
        val cx = minOf(x, right - 14.dp.toPx())
        drawText(m, topLeft = Offset(cx - m.size.width / 2f, bottom + 14.dp.toPx() - m.size.height / 2f))
    }

    drawCurve(mix, Theme.gold, 0.55f, left, width, top, bottom)
    drawCurve(sub, Theme.hot, 0.40f, left, width, top, bottom)
    drawPeakLabel(measurer, mix, left, width, top, bottom)
}

private fun DrawScope.drawCurve(values: FloatArray, color: Color, fillAlpha: Float, left: Float, width: Float, top: Float, bottom: Float) {
    if (values.size <= 2) return
    val h = bottom - top
    val xs = FloatArray(values.size) { xFor(LOW_HZ + it, left, width) }
    val ys = FloatArray(values.size) { bottom - values[it].coerceIn(0f, 1f) * h }
    val line = Path().apply {
        moveTo(xs[0], ys[0])
        for (i in 1 until values.size - 1) {
            quadraticBezierTo(xs[i], ys[i], (xs[i] + xs[i + 1]) / 2f, (ys[i] + ys[i + 1]) / 2f)
        }
        lineTo(xs.last(), ys.last())
    }
    val area = Path().apply {
        addPath(line)
        lineTo(xs.last(), bottom)
        lineTo(xs[0], bottom)
        close()
    }
    drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = fillAlpha), Color.Transparent), startY = top, endY = bottom))
    // brillo suave y línea
    drawPath(line, color.copy(alpha = 0.25f), style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(line, color, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawPeakLabel(measurer: TextMeasurer, values: FloatArray, left: Float, width: Float, top: Float, bottom: Float) {
    if (values.size <= 2) return
    var best = 0
    for (i in 1 until values.size) if (values[i] > values[best]) best = i
    if (values[best] <= 0.12f) return
    val hz = LOW_HZ + best
    val x = xFor(hz, left, width)
    val y = bottom - values[best].coerceIn(0f, 1f) * (bottom - top)
    drawLine(Theme.gold.copy(alpha = 0.8f), Offset(x, bottom), Offset(x, y), 1.2.dp.toPx())
    drawCircle(Color.White, 3.5.dp.toPx(), Offset(x, y))
    val w = 62.dp.toPx()
    val h = 22.dp.toPx()
    val cx = x.coerceIn(w / 2 + 2.dp.toPx(), size.width - w / 2 - 2.dp.toPx())
    val cy = maxOf(y - h - 5.dp.toPx(), h / 2 + 3.dp.toPx())
    drawRoundRect(Theme.gold, Offset(cx - w / 2, cy - h / 2), Size(w, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
    val m = measurer.measure(
        String.format(Locale.US, "%.0f Hz", hz),
        TextStyle(color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
    )
    drawText(m, topLeft = Offset(cx - m.size.width / 2f, cy - m.size.height / 2f))
}
