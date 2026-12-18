package com.epicenter.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.epicenter.player.dsp.CustomEqPreset
import com.epicenter.player.dsp.Eq
import com.epicenter.player.dsp.EqPreset
import com.epicenter.player.dsp.EqState
import com.epicenter.player.dsp.OutputKind
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

private enum class EqMode(val title: String) { CURVE("CURVA"), PARAMETRIC("PARAMÉTRICO"), FADERS("FADERS") }

fun formatFrequency(hz: Float): String =
    if (hz >= 1000f) {
        val k = hz / 1000f
        if (k >= 10f) "${k.roundToInt()} kHz" else String.format(Locale.US, "%.1f kHz", k)
    } else "${hz.roundToInt()} Hz"

private fun shortFrequency(hz: Float): String =
    if (hz >= 1000f) {
        val k = hz / 1000f
        if (k >= 10f) "${k.roundToInt()}k" else String.format(Locale.US, "%.1fk", k)
    } else "${hz.roundToInt()}"

private fun outputIcon(kind: OutputKind): ImageVector = when (kind) {
    OutputKind.SPEAKER -> Icons.Filled.PhoneAndroid
    OutputKind.WIRED -> Icons.Filled.Headphones
    OutputKind.BLUETOOTH -> Icons.Filled.Bluetooth
    OutputKind.OTHER -> Icons.Filled.Usb
}

@Composable
private fun PresetCard(name: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().cardStyle(highlight = selected, radius = 30.dp)
                .pointerInput(onLong) {
                    detectTapGestures(
                        onTap = { onClick() },
                        onLongPress = { if (onLong != null) menu = true }
                    )
                }
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            Icon(icon, null, tint = Theme.red, modifier = Modifier.size(24.dp))
            Text(name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        if (onLong != null) {
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Eliminar", color = Theme.red) }, onClick = { menu = false; onLong() })
            }
        }
    }
}

@Composable
fun EqualizerScreen() {
    val engine = LocalEngine.current
    val s = engine.settings
    var mode by remember { mutableStateOf(EqMode.CURVE) }
    var selectedBand by remember { mutableStateOf(0) }
    var saveOpen by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }

    ScreenScroll {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) { ScreenHeader("DSP EQUALIZER", "ECUALIZADOR") }
            PillSwitch(if (s.eqEnabled) "ON" else "OFF", s.eqEnabled) { v -> engine.update { it.copy(eqEnabled = v) } }
        }

        // Salida actual
        Row(
            Modifier.fillMaxWidth().cardStyle(radius = 26.dp).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(Modifier.size(50.dp).clip(RoundedCornerShape(16.dp)).background(gray(0.15f)), contentAlignment = Alignment.Center) {
                Icon(outputIcon(engine.outputKind), null, tint = Theme.red)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Eyebrow("SALIDA ACTUAL", Theme.muted)
                Text(engine.outputKind.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Muted(
                    if (s.profilesEnabled) "EQ, epicenter, Hall y ampliador se guardan aparte para esta salida."
                    else "Perfiles por salida apagados.", 13.sp
                )
            }
            PillSwitch(if (s.profilesEnabled) "PERFIL" else "OFF", s.profilesEnabled) { v -> engine.update { it.copy(profilesEnabled = v) } }
        }

        // Presets
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val cards = mutableListOf<@Composable (Modifier) -> Unit>()
            for (p in EqPreset.all) {
                val st = p.state()
                cards.add { m -> PresetCard(p.name, Icons.Filled.AutoAwesome, s.eqEquals(st), m) { engine.update { it.withEq(st) } } }
            }
            for (p in engine.customEqPresets) {
                cards.add { m ->
                    PresetCard(p.name, Icons.Filled.Person, s.eqEquals(p.state), m, onLong = { engine.deleteCustomPreset(p.id) }) {
                        engine.update { it.withEq(p.state) }
                    }
                }
            }
            TwoColumns(cards)
            Row(
                Modifier.fillMaxWidth().cardStyle(radius = 24.dp).clickable { presetName = ""; saveOpen = true }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(Modifier.size(50.dp).clip(RoundedCornerShape(16.dp)).background(gray(0.15f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Add, null, tint = Theme.red)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Guardar mi preset", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Muted("Guarda las bandas como están ahora. Mantén presionado uno propio para borrarlo.", 13.sp)
                }
            }
        }

        // Bandas
        Column(
            Modifier.fillMaxWidth().cardStyle(radius = 30.dp).alpha(if (s.eqEnabled) 1f else 0.45f).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DisplayText("32 BANDAS", 20.sp)
                    Muted("20 Hz a 20 kHz · ±12 dB", 14.sp)
                }
                Text(
                    "PLANO", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp,
                    modifier = Modifier.clip(CircleShape).background(gray(0.06f)).border(1.dp, Theme.red.copy(alpha = 0.6f), CircleShape)
                        .clickable { engine.resetEqualizer() }.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (option in EqMode.values()) {
                    Text(
                        option.title, color = if (mode == option) Color.White else Theme.muted, fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, maxLines = 1,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.weight(1f).clip(CircleShape).background(if (mode == option) Theme.red else gray(0.1f))
                            .clickable { mode = option }.padding(vertical = 12.dp)
                    )
                }
            }
            Muted(
                when (mode) {
                    EqMode.CURVE -> "Pasa el dedo sobre la gráfica para dibujar tu curva: arriba sube, abajo baja."
                    EqMode.PARAMETRIC -> "Toca una banda para elegirla. Arrastra su punto para mover frecuencia y ganancia, o afínala abajo con Q y tipo de filtro."
                    EqMode.FADERS -> "Un fader por banda, como en una consola."
                }, 14.sp
            )
            when (mode) {
                EqMode.CURVE -> EqCurve(false, selectedBand) { selectedBand = it }
                EqMode.PARAMETRIC -> {
                    EqCurve(true, selectedBand) { selectedBand = it }
                    BandEditor(selectedBand) { selectedBand = it }
                }
                EqMode.FADERS -> Faders()
            }
        }
    }

    if (saveOpen) {
        AlertDialog(
            onDismissRequest = { saveOpen = false },
            title = { Text("Guardar preset") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Guarda las 32 bandas tal como están ahora, con su frecuencia, Q y tipo de filtro.", fontSize = 14.sp)
                    OutlinedTextField(value = presetName, onValueChange = { presetName = it }, singleLine = true, placeholder = { Text("Nombre") })
                }
            },
            confirmButton = { TextButton(onClick = { engine.saveCustomPreset(presetName); saveOpen = false }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { saveOpen = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun Faders() {
    val engine = LocalEngine.current
    val s = engine.settings
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val perRow = if (maxWidth >= 480.dp) 16 else 8
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            for (start in 0 until Eq.BANDS step perRow) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    for (index in start until start + perRow) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val g = s.eqGains[index]
                            Text(
                                if (abs(g) < 0.05f) "0" else String.format(Locale.US, "%+.1f", g), color = Theme.muted, fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace, maxLines = 1
                            )
                            VerticalFader(g, -12f..12f, 120.dp) { v ->
                                engine.update { st -> st.copy(eqGains = st.eqGains.toMutableList().also { it[index] = v }) }
                            }
                            Text(shortFrequency(s.eqFreqs[index]), color = Theme.muted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Gráfica de la curva
// ---------------------------------------------------------------------------------------------

private class CurveDragState {
    var lastX = 0f
    var lastGain = 0f
    var hasLast = false
    var band = -2   // -2 nada, -1 solo seleccionar
}

@Composable
private fun EqCurve(parametric: Boolean, selected: Int, onSelect: (Int) -> Unit) {
    val engine = LocalEngine.current
    val measurer = rememberTextMeasurer()
    val dragState = remember { CurveDragState() }

    Canvas(
        Modifier
            .fillMaxWidth().height(250.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(22.dp))
            .pointerInput(parametric) {
                val insetX = 14.dp.toPx()
                val insetTop = 10.dp.toPx()
                val insetBottom = 22.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val r = PlotRect(insetX, insetTop, (size.width - insetX * 2).coerceAtLeast(1f), (size.height - insetTop - insetBottom).coerceAtLeast(1f))
                    dragState.hasLast = false
                    dragState.band = -2
                    handleDrag(engine, parametric, dragState, r, down.position, down.position, onSelect)
                    drag(down.id) { change ->
                        change.consume()
                        handleDrag(engine, parametric, dragState, r, down.position, change.position, onSelect)
                    }
                    dragState.hasLast = false
                    dragState.band = -2
                }
            }
    ) { drawEq(measurer, engine, parametric, selected) }
}

private class PlotRect(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right get() = left + width
    val bottom get() = top + height
}

private fun xFor(hz: Float, r: PlotRect): Float {
    val t = ((log10(max(hz, 20f).toDouble()) - log10(20.0)) / 3.0).coerceIn(0.0, 1.0)
    return r.left + t.toFloat() * r.width
}

private fun hzFor(x: Float, r: PlotRect): Float {
    val t = ((x - r.left) / r.width).coerceIn(0f, 1f).toDouble()
    return (20.0 * 10.0.pow(3.0 * t)).toFloat()
}

private fun yFor(gain: Float, r: PlotRect): Float {
    val g = gain.coerceIn(-12f, 12f)
    return r.top + r.height * (1f - (g + 12f) / 24f)
}

private fun gainFor(y: Float, r: PlotRect): Float {
    val t = ((y - r.top) / r.height).coerceIn(0f, 1f)
    return 12f - 24f * t
}

private fun snap(g: Float): Float = ((g * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)

private fun nearestBand(freqs: List<Float>, x: Float, r: PlotRect): Int {
    var best = 0
    var bestD = Float.MAX_VALUE
    for (b in freqs.indices) {
        val d = abs(xFor(freqs[b], r) - x)
        if (d < bestD) { bestD = d; best = b }
    }
    return best
}

private fun handleDrag(
    engine: com.epicenter.player.audio.AudioEngine, parametric: Boolean, st: CurveDragState, r: PlotRect,
    start: Offset, p: Offset, onSelect: (Int) -> Unit
) {
    val s = engine.settings
    if (!s.eqEnabled) return
    if (!parametric) {
        // Modo CURVA: pinta la ganancia, rellenando las bandas que el dedo se salta
        val gain = snap(gainFor(p.y, r))
        val gains = s.eqGains.toMutableList()
        val fromX = if (st.hasLast) st.lastX else p.x
        val fromG = if (st.hasLast) st.lastGain else gain
        val dx = p.x - fromX
        val steps = max(1, (abs(dx) / 3f).toInt())
        for (step in 1..steps) {
          val t = step.toFloat() / steps
            gains[nearestBand(s.eqFreqs, fromX + dx * t, r)] = snap(fromG + (gain - fromG) * t)
        }
        if (!st.hasLast) gains[nearestBand(s.eqFreqs, p.x, r)] = gain
        engine.update { it.copy(eqGains = gains) }
        st.lastX = p.x; st.lastGain = gain; st.hasLast = true
        return
    }
    // Modo PARAMÉTRICO
    if (st.band == -2) {
        var best = -1
        var bestD = 44f * 2.5f // ~44 dp en px aproximados (se ajusta abajo)
        for (b in s.eqFreqs.indices) {
            val g = if (Eq.typeUsesGain(s.eqTypes[b])) s.eqGains[b] else 0f
            val d = hypot(xFor(s.eqFreqs[b], r) - start.x, yFor(g, r) - start.y)
            if (d < bestD) { bestD = d; best = b }
        }
        if (best >= 0) {
            st.band = best
            onSelect(best)
        } else {
            onSelect(nearestBand(s.eqFreqs, start.x, r))
            st.band = -1
        }
    }
    val band = st.band
    if (band >= 0) {
        val freqs = s.eqFreqs.toMutableList()
        freqs[band] = hzFor(p.x, r)
        val gains = s.eqGains.toMutableList()
        if (Eq.typeUsesGain(s.eqTypes[band])) gains[band] = snap(gainFor(p.y, r))
        engine.update { it.copy(eqFreqs = freqs, eqGains = gains) }
    }
}

private fun DrawScope.drawEq(measurer: TextMeasurer, engine: com.epicenter.player.audio.AudioEngine, parametric: Boolean, selected: Int) {
    val s = engine.settings
    val insetX = 14.dp.toPx(); val insetTop = 10.dp.toPx(); val insetBottom = 22.dp.toPx()
    val r = PlotRect(insetX, insetTop, (size.width - insetX * 2).coerceAtLeast(1f), (size.height - insetTop - insetBottom).coerceAtLeast(1f))
    val label = TextStyle(color = Theme.muted, fontSize = 9.sp, fontWeight = FontWeight.Medium)

    for (db in listOf(-12, -6, 0, 6, 12)) {
        val y = yFor(db.toFloat(), r)
        drawLine(Color.White.copy(alpha = if (db == 0) 0.22f else 0.07f), Offset(r.left, y), Offset(r.right, y), 1f)
        val m = measurer.measure(if (db > 0) "+$db" else "$db", label)
        drawText(m, topLeft = Offset(r.left + 2.dp.toPx(), y - 7.dp.toPx() - m.size.height / 2f))
    }
    val labelX = TextStyle(color = Theme.muted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    for ((hz, text) in listOf(50f to "50", 100f to "100", 200f to "200", 500f to "500", 1000f to "1k", 2000f to "2k", 5000f to "5k", 10000f to "10k")) {
        val x = xFor(hz, r)
        drawLine(Color.White.copy(alpha = 0.06f), Offset(x, r.top), Offset(x, r.bottom), 1f)
        val m = measurer.measure(text, labelX)
        drawText(m, topLeft = Offset(x - m.size.width / 2f, r.bottom + 11.dp.toPx() - m.size.height / 2f))
    }

    // Espectro tenue
    val bars = engine.frame.bars
    for (i in bars.indices) {
        val hz = (28.0 * (18000.0 / 28.0).pow((i + 0.5) / bars.size)).toFloat()
        val x = xFor(hz, r)
        val h = bars[i].coerceIn(0f, 1f) * r.height * 0.55f
        drawRoundRect(Theme.red.copy(alpha = 0.16f), Offset(x - 3.dp.toPx(), r.bottom - h), androidx.compose.ui.geometry.Size(6.dp.toPx(), h), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
    }

    val count = minOf(s.eqFreqs.size, s.eqGains.size, s.eqTypes.size)
    if (count < 2) return
    fun eff(b: Int) = if (Eq.typeUsesGain(s.eqTypes[b])) s.eqGains[b] else 0f
    val order = (0 until count).sortedBy { s.eqFreqs[it] }
    val pts = order.map { Offset(xFor(s.eqFreqs[it], r), yFor(eff(it), r)) }
    val curve = Path().apply {
        moveTo(pts[0].x, pts[0].y)
        for (i in 1 until pts.size - 1) {
            quadraticBezierTo(pts[i].x, pts[i].y, (pts[i].x + pts[i + 1].x) / 2f, (pts[i].y + pts[i + 1].y) / 2f)
        }
        lineTo(pts.last().x, pts.last().y)
    }
    val zeroY = yFor(0f, r)
    val fill = Path().apply {
        addPath(curve)
        lineTo(pts.last().x, zeroY)
        lineTo(pts[0].x, zeroY)
        close()
    }
    val a = if (s.eqEnabled) 1f else 0.35f
    drawPath(fill, Theme.red.copy(alpha = 0.16f * a))
    drawPath(curve, Theme.red.copy(alpha = 0.28f * a), style = Stroke(8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(curve, Theme.red.copy(alpha = a), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

    for (b in 0 until count) {
        val p = Offset(xFor(s.eqFreqs[b], r), yFor(eff(b), r))
        if (parametric && b == selected) {
            drawCircle(Theme.red, 9.dp.toPx(), p)
            drawCircle(Color.White, 9.dp.toPx(), p, style = Stroke(2.dp.toPx()))
        } else if (parametric) {
            drawCircle(Color.Black, 5.dp.toPx(), p)
            drawCircle(Color.White.copy(alpha = 0.75f), 5.dp.toPx(), p, style = Stroke(1.5.dp.toPx()))
        } else {
            drawCircle(Color.White.copy(alpha = 0.55f), 2.5.dp.toPx(), p)
        }
    }

    if (parametric && selected < count) {
        val gainText = if (Eq.typeUsesGain(s.eqTypes[selected])) String.format(Locale.US, "%+.1f dB", s.eqGains[selected])
        else Eq.filterNames[s.eqTypes[selected].coerceIn(0, Eq.filterNames.size - 1)]
        val m = measurer.measure("${formatFrequency(s.eqFreqs[selected])} · $gainText", TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold))
        drawText(m, topLeft = Offset(r.left + 6.dp.toPx(), r.top + 8.dp.toPx() - m.size.height / 2f))
    }
}

// ---------------------------------------------------------------------------------------------
// Editor de una banda
// ---------------------------------------------------------------------------------------------

@Composable
private fun BandEditor(band: Int, onBand: (Int) -> Unit) {
    val engine = LocalEngine.current
    val s = engine.settings
    val b = band.coerceIn(0, Eq.BANDS - 1)
    val usesGain = Eq.typeUsesGain(s.eqTypes[b])
    val sorted = (0 until Eq.BANDS).sortedBy { s.eqFreqs[it] }
    val sliderColors = SliderDefaults.colors(thumbColor = Theme.red, activeTrackColor = Theme.red, inactiveTrackColor = Color.White.copy(alpha = 0.15f))

    fun edit(change: (com.epicenter.player.dsp.Settings) -> com.epicenter.player.dsp.Settings) = engine.update(change)
    fun step(offset: Int) {
        val pos = sorted.indexOf(b)
        onBand(sorted[(pos + offset).coerceIn(0, sorted.size - 1)])
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.04f)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(gray(0.12f)).clickable { step(-1) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.ChevronLeft, null, tint = Color.White)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Eyebrow("BANDA ${b + 1}")
                DisplayText(formatFrequency(s.eqFreqs[b]), 24.sp)
            }
            Box(Modifier.size(46.dp).clip(CircleShape).background(gray(0.12f)).clickable { step(1) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.ChevronRight, null, tint = Color.White)
            }
        }

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in Eq.filterNames.indices) {
        val on = s.eqTypes[b] == i
                Text(
                    Eq.filterNames[i], color = if (on) Color.White else Theme.muted, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).background(if (on) Theme.red else gray(0.12f))
                        .clickable { edit { st -> st.copy(eqTypes = st.eqTypes.toMutableList().also { it[b] = i }) } }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        SliderTitle("FRECUENCIA", formatFrequency(s.eqFreqs[b]))
        val t = ((log10(max(s.eqFreqs[b], 20f).toDouble()) - log10(20.0)) / 3.0).coerceIn(0.0, 1.0).toFloat()
        Slider(
            value = t, onValueChange = { v ->
                val hz = (20.0 * 10.0.pow(3.0 * v.toDouble())).toFloat()
                edit { st -> st.copy(eqFreqs = st.eqFreqs.toMutableList().also { it[b] = hz }) }
            }, valueRange = 0f..1f, colors = sliderColors
        )

        val width = s.eqWidths[b]
        val n = 2f.pow(width)
        val q = sqrt(n) / max(n - 1f, 0.001f)
        SliderTitle("ANCHO (Q)", String.format(Locale.US, "%.2f oct · Q %.1f", width, q))
        Slider(
            value = width, onValueChange = { v -> edit { st -> st.copy(eqWidths = st.eqWidths.toMutableList().also { it[b] = v }) } },
            valueRange = 0.05f..3f, colors = sliderColors
        )

        SliderTitle("GANANCIA", if (usesGain) String.format(Locale.US, "%+.1f dB", s.eqGains[b]) else "no aplica")
        Slider(
            value = s.eqGains[b], enabled = usesGain,
            onValueChange = { v -> edit { st -> st.copy(eqGains = st.eqGains.toMutableList().also { it[b] = (v * 2f).roundToInt() / 2f }) } },
            valueRange = -12f..12f, colors = sliderColors, modifier = Modifier.alpha(if (usesGain) 1f else 0.35f)
        )
        if (!usesGain) Muted("Los filtros de paso no usan ganancia: solo cortan o dejan pasar.", 13.sp)

        Text(
            "RESTABLECER ESTA BANDA", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp,
            modifier = Modifier.clip(CircleShape).background(gray(0.08f)).border(1.dp, Theme.red.copy(alpha = 0.6f), CircleShape)
                .clickable {
                    edit { st ->
                        st.copy(
                            eqFreqs = st.eqFreqs.toMutableList().also { it[b] = Eq.frequencies[b] },
                            eqWidths = st.eqWidths.toMutableList().also { it[b] = 0.5f },
                            eqTypes = st.eqTypes.toMutableList().also { it[b] = 0 },
                            eqGains = st.eqGains.toMutableList().also { it[b] = 0f }
                        )
                    }
                }.padding(horizontal = 16.dp, vertical = 11.dp)
        )
    }
}

@Composable
private fun SliderTitle(title: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Eyebrow(title, Theme.muted)
        Text(value, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}
