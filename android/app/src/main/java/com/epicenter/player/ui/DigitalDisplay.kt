package com.epicenter.player.ui

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// Pantalla digital
// ---------------------------------------------------------------------------------------------

@Composable
private fun Lcd(text: String, size: Float, color: Color = LCD.gold, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = color, fontSize = size.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1)
}

@Composable
private fun LcdBadge(text: String, isOn: Boolean, color: Color = LCD.gold) {
    Text(
        text, color = if (isOn) Color.Black else Color.White.copy(alpha = 0.25f), fontSize = 10.sp,
        fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace,
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(if (isOn) color else Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 6.dp, vertical = 3.dp)
    )
}

@Composable
fun DigitalDisplay(compact: Boolean) {
    val engine = LocalEngine.current
    val model = remember { DisplayModel() }
    var f by remember { mutableStateOf(ShownFrame.EMPTY) }

    LaunchedEffect(engine.isPlaying) {
        while (true) {
            val t = androidx.compose.runtime.withFrameNanos { it } / 1e9
            val raw = engine.frame
            f = model.advance(
                t,
                DisplaySnapshot(raw.bars, raw.peakLeftDb, raw.peakRightDb, raw.lowBandDb, raw.woofer, raw.beatTick, raw.beatStrength, engine.isPlaying)
            )
            if (!engine.isPlaying && model.settled) break
        }
    }

    val corner = if (compact) 22.dp else 30.dp
    val shape = RoundedCornerShape(corner)
    val s = engine.settings
    val flash = f.flash.toFloat()

    Column(
        Modifier.fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0.085f, 0.060f, 0.040f), LCD.ink)))
            .border(
                1.5.dp,
                Brush.linearGradient(listOf(Theme.gold.copy(alpha = (0.35f + 0.6f * flash).coerceAtMost(1f)), Theme.red.copy(alpha = (0.18f + 0.6f * flash).coerceAtMost(1f)))),
                shape
            )
            .padding(if (compact) 14.dp else 22.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 16.dp)
    ) {
        // Fila superior
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Lcd(if (engine.isPlaying) "PLAY" else "PAUSE", if (compact) 12f else 14f, if (engine.isPlaying) LCD.gold else LCD.amber)
            Lcd(formatTime(engine.position), if (compact) 12f else 14f, LCD.gold, Modifier.padding(start = 4.dp))
            Spacer(Modifier.weight(1f))
            LcdBadge("EQ", s.eqEnabled)
            LcdBadge("EPI", s.epEnabled)
            LcdBadge("CONC", s.concertEnabled)
            LcdBadge("SURR", s.surroundOn)
            LcdBadge("LIM", s.limiterEnabled, LCD.amber)
            LcdBadge("PEAK", f.leftPeak > 0.985 || f.rightPeak > 0.985, LCD.red)
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp)) {
            Waterfall(f, compact, Modifier.weight(1f).height(if (compact) 150.dp else 280.dp))
            Woofer(f, Modifier.size(if (compact) 92.dp else 190.dp))
        }

        // Medidores L/R
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MeterRow("L", f.left, f.leftPeak, compact)
            MeterRow("R", f.right, f.rightPeak, compact)
            DbScale()
        }

        // Lecturas
        Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 14.dp else 26.dp)) {
            Readout("L", dbText(f.leftDb), "dB", LCD.level(f.left.toFloat()), compact)
            Readout("R", dbText(f.rightDb), "dB", LCD.level(f.right.toFloat()), compact)
            Readout("BASS", dbText(f.lowDb), "dB", LCD.amber, compact)
            Readout("SUB", if (engine.subNoteHz > 0) String.format(Locale.US, "%.0f", engine.subNoteHz) else "---", "Hz", LCD.gold, compact)
        }
    }
}

private fun dbText(db: Double): String = if (db < -79) "-∞" else String.format(Locale.US, "%.1f", db)

@Composable
private fun Readout(title: String, value: String, unit: String, color: Color, compact: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = LCD.label, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Lcd(value, if (compact) 17f else 30f, color)
            Text(unit, color = LCD.label, fontSize = if (compact) 9.sp else 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun MeterRow(name: String, value: Double, peak: Double, compact: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(name, color = LCD.label, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, modifier = Modifier.size(14.dp, 16.dp))
        GlowMeter(value, peak, if (compact) 7f else 11f, Modifier.weight(1f))
    }
}

@Composable
private fun GlowMeter(value: Double, peak: Double, heightDp: Float, modifier: Modifier) {
    Canvas(modifier.height((heightDp + 4).dp)) {
        val h = heightDp.dp.toPx()
        val top = (size.height - h) / 2
        val w = size.width
        val v = value.coerceIn(0.0, 1.0).toFloat()
        val p = peak.coerceIn(0.0, 1.0).toFloat()
        drawRoundRect(Color.White.copy(alpha = 0.06f), Offset(0f, top), Size(w, h), CornerRadius(h / 2))
        val bw = max(h, w * v)
        drawRoundRect(
            Brush.horizontalGradient(listOf(Theme.goldDeep, Theme.gold, Theme.gold, Theme.hot), startX = 0f, endX = w),
            Offset(0f, top), Size(bw, h), CornerRadius(h / 2), alpha = if (v > 0.004f) 1f else 0.25f
        )
        if (p > 0.04f) {
            drawRoundRect(
                if (p > 0.9f) Theme.hot else Color.White.copy(alpha = 0.9f),
                Offset(max(0f, w * p - 3.dp.toPx()), top - 2.dp.toPx()), Size(3.dp.toPx(), h + 4.dp.toPx()), CornerRadius(1.dp.toPx())
            )
        }
    }
}

@Composable
private fun DbScale() {
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().height(11.dp).padding(start = 22.dp)) {
        val style = TextStyle(color = LCD.label, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        for ((text, frac) in listOf("-60" to 0f, "-40" to 1f / 3f, "-20" to 2f / 3f, "-10" to 5f / 6f, "0" to 1f)) {
            val m = measurer.measure(text, style)
            val x = (frac * size.width - m.size.width / 2f).coerceIn(0f, size.width - m.size.width)
            drawText(m, topLeft = Offset(x, (size.height - m.size.height) / 2f))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Espectro en 3D
// ---------------------------------------------------------------------------------------------

private const val DEPTH_ROWS = 11.0

private class Geo(val x0: Float, val width: Float, val base: Float, val amp: Float)

private fun geo(depth: Double, w: Float, h: Float): Geo {
    val p = (depth / DEPTH_ROWS).coerceIn(0.0, 1.0)
    val scale = 1 - 0.30 * p
    val width = (w * scale).toFloat()
    return Geo((w - width) / 2f, width, (h * 0.86 - h * 0.40 * p).toFloat(), (h * 0.56 * scale * (1 - 0.25 * p)).toFloat())
}

private fun pointsOf(values: DoubleArray, g: Geo): Array<Offset> {
    val n = values.size
    return Array(n) { i ->
        Offset(g.x0 + i.toFloat() / max(n - 1, 1) * g.width, g.base - values[i].coerceIn(0.0, 1.0).toFloat() * g.amp)
    }
}

private fun smoothPath(pts: Array<Offset>): Path = Path().apply {
    if (pts.size <= 2) return@apply
    moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size - 1) {
        quadraticBezierTo(pts[i].x, pts[i].y, (pts[i].x + pts[i + 1].x) / 2f, (pts[i].y + pts[i + 1].y) / 2f)
    }
    lineTo(pts.last().x, pts.last().y)
}

private fun areaPath(line: Path, pts: Array<Offset>, g: Geo): Path = Path().apply {
    addPath(line)
    lineTo(pts.last().x, g.base)
    lineTo(pts.first().x, g.base)
    close()
}

private fun fractionFor(hz: Double): Float = (ln(hz / 28) / ln(18000.0 / 28)).coerceIn(0.0, 1.0).toFloat()

@Composable
private fun Waterfall(f: ShownFrame, compact: Boolean, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier) { drawWaterfall(measurer, f, compact) }
}

private fun DrawScope.drawWaterfall(measurer: TextMeasurer, f: ShownFrame, compact: Boolean) {
    val count = f.bars.size
    if (count <= 2) return
    val w = size.width
    val h = size.height
    val front = geo(0.0, w, h)
    val back = geo(DEPTH_ROWS, w, h)

    // Piso con perspectiva
    for (row in 0..DEPTH_ROWS.toInt()) {
        val g = geo(row.toDouble(), w, h)
        val fade = 1 - row / DEPTH_ROWS
        drawLine(Theme.gold.copy(alpha = (0.03 + 0.07 * fade).toFloat()), Offset(g.x0, g.base), Offset(g.x0 + g.width, g.base), 1f)
    }
    val labelStyle = TextStyle(color = LCD.label, fontSize = if (compact) 8.sp else 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    for ((text, hz) in listOf("50" to 50.0, "100" to 100.0, "200" to 200.0, "500" to 500.0, "1K" to 1000.0, "2K" to 2000.0, "5K" to 5000.0, "10K" to 10000.0)) {
        val fr = fractionFor(hz)
        drawLine(Theme.gold.copy(alpha = 0.07f), Offset(front.x0 + fr * front.width, front.base), Offset(back.x0 + fr * back.width, back.base), 1f)
        val m = measurer.measure(text, labelStyle)
        drawText(m, topLeft = Offset(front.x0 + fr * front.width - m.size.width / 2f, front.base + (if (compact) 11 else 14).dp.toPx() - m.size.height / 2f))
    }

    // Curvas de atrás hacia adelante
    val rows = f.history
    for (k in rows.indices.reversed()) {
        if (rows[k].size != count) continue
        val depth = k + f.drift
        val g = geo(depth, w, h)
        val pts = pointsOf(rows[k], g)
        val line = smoothPath(pts)
        val area = areaPath(line, pts, g)
        val p = min(depth / DEPTH_ROWS, 1.0).toFloat()
        drawPath(area, LCD.ink)
        drawPath(area, Brush.verticalGradient(listOf(Theme.gold.copy(alpha = 0.14f * (1 - p)), Color.Transparent), startY = g.base - g.amp, endY = g.base))
        drawPath(
            line, Brush.verticalGradient(listOf(Theme.hot, Theme.gold, Theme.goldDeep), startY = g.base - g.amp, endY = g.base),
            alpha = (0.9f * (1 - p) + 0.05f).coerceIn(0f, 1f),
            style = Stroke((1 + 1.3f * (1 - p)).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }

    // Curva de enfrente
    val pts = pointsOf(f.bars, front)
    val line = smoothPath(pts)
    val area = areaPath(line, pts, front)
    drawPath(area, LCD.ink)
    drawPath(
        area,
        Brush.verticalGradient(listOf(Theme.gold.copy(alpha = 0.60f), Theme.goldDeep.copy(alpha = 0.20f), Color.Transparent), startY = front.base - front.amp, endY = front.base)
    )
    if (f.peaks.size == count) {
        drawPath(
            smoothPath(pointsOf(f.peaks, front)), Theme.hot.copy(alpha = 0.45f),
            style = Stroke(1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())))
        )
    }
    val lineBrush = Brush.verticalGradient(listOf(Theme.hot, Theme.gold, Theme.gold), startY = front.base - front.amp, endY = front.base)
    drawPath(line, Theme.gold.copy(alpha = 0.30f), style = Stroke((if (compact) 7 else 11).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(line, lineBrush, style = Stroke((if (compact) 2f else 2.8f).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

    // Pico más fuerte con su frecuencia
    var top = 0
    for (i in 1 until count) if (f.bars[i] > f.bars[top]) top = i
    if (f.bars[top] > 0.12) {
        val pt = pts[top]
        drawLine(Theme.gold.copy(alpha = 0.75f), Offset(pt.x, front.base), pt, 1.2.dp.toPx())
        drawCircle(Color.White, 3.5.dp.toPx(), pt)
        val hz = 28 * (18000.0 / 28.0).pow(top.toDouble() / (count - 1))
        val label = if (hz >= 1000) String.format(Locale.US, "%.1f kHz", hz / 1000) else String.format(Locale.US, "%.0f Hz", hz)
        val bw = (if (compact) 52 else 64).dp.toPx()
        val bh = (if (compact) 17 else 21).dp.toPx()
        val cx = pt.x.coerceIn(bw / 2 + 2.dp.toPx(), size.width - bw / 2 - 2.dp.toPx())
        val cy = max(pt.y - bh - 4.dp.toPx(), bh / 2 + 2.dp.toPx())
        drawRoundRect(Theme.gold, Offset(cx - bw / 2, cy - bh / 2), Size(bw, bh), CornerRadius(bh / 2))
        val m = measurer.measure(label, TextStyle(color = Color.Black, fontSize = if (compact) 10.sp else 12.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace))
        drawText(m, topLeft = Offset(cx - m.size.width / 2f, cy - m.size.height / 2f))
    }
}

// ---------------------------------------------------------------------------------------------
// Bocina dorada
// ---------------------------------------------------------------------------------------------

@Composable
private fun Woofer(f: ShownFrame, modifier: Modifier) {
    Canvas(modifier) {
        val cone = f.cone.toFloat()
        val middle = center
        val half = min(size.width, size.height) / 2f
        val radius = half * 0.62f

        // Resplandor
        drawCircle(
            Brush.radialGradient(listOf(Theme.gold.copy(alpha = 0.08f + 0.30f * cone), Color.Transparent), center = middle, radius = half),
            half, middle
        )
        // Ondas
        for (ring in f.rings) {
            val age = ((f.time - ring.birth) / 0.9)
            if (age < 0 || age > 1) continue
            val r = radius * (1.0 + 0.6 * age).toFloat()
            val alpha = ((1 - age) * (0.3 + 0.5 * ring.strength)).toFloat()
            drawCircle((if (ring.strength > 0.7) Theme.hot else Theme.gold).copy(alpha = alpha), r, middle, style = Stroke((2.8 - 1.8 * age).toFloat().dp.toPx()))
        }
        // Vibración
        val shake = sin(f.time * 70).toFloat() * cone * half * 0.018f
        val c = Offset(middle.x + shake, middle.y)

        // Aro metálico
        rotate(-40f, c) {
            drawCircle(
                Brush.sweepGradient(
                    listOf(Theme.gold, Theme.goldDeep, gray(0.10f), Theme.gold.copy(alpha = 0.9f), Theme.goldDeep, Theme.gold), center = c
                ),
                radius, c
            )
        }
        // Hule
        drawCircle(Color.Black.copy(alpha = 0.92f), radius * 0.86f, c, style = Stroke(radius * 0.16f))
        // Sombra y cono
        val coneR = radius * 0.72f * (1 + 0.05f * cone)
        drawCircle(Color.Black.copy(alpha = 0.55f), coneR, Offset(c.x, c.y + radius * 0.05f))
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0.36f, 0.27f, 0.12f), Color(0.05f, 0.04f, 0.03f)),
                center = Offset(c.x - coneR * 0.3f, c.y - coneR * 0.35f), radius = coneR * 1.4f
            ),
            coneR, c
        )
        for (factor in listOf(0.9f, 0.78f, 0.66f)) {
            drawCircle(Color.White.copy(alpha = 0.05f), coneR * factor, c, style = Stroke(1.dp.toPx()))
        }
        drawCircle(Theme.gold.copy(alpha = (0.18f + 0.7f * cone).coerceAtMost(1f)), coneR, c, style = Stroke(1.8.dp.toPx()))

        // Capuchón
        val capColor = if (cone > 0.85f) Theme.hot else Theme.gold
        val glowR = radius * 0.55f * (1 + 0.45f * cone)
        drawCircle(Brush.radialGradient(listOf(capColor.copy(alpha = 0.55f * cone), Color.Transparent), center = c, radius = glowR), glowR, c)
        val capR = radius * 0.30f * (1 + 0.30f * cone)
        drawCircle(
            Brush.radialGradient(
                listOf(Color(1f, 0.95f, 0.75f), capColor, Theme.goldDeep),
                center = Offset(c.x - capR * 0.35f, c.y - capR * 0.4f), radius = capR * 1.3f
            ),
            capR, c
        )
        drawCircle(Color.Black.copy(alpha = 0.35f), capR, c, style = Stroke(1.dp.toPx()))
        drawOval(Color.White.copy(alpha = 0.45f), Offset(c.x - capR * 0.55f, c.y - capR * 0.7f), Size(capR * 0.5f, capR * 0.3f))
    }
}

// ---------------------------------------------------------------------------------------------
// Pantalla completa
// ---------------------------------------------------------------------------------------------

@Composable
fun FullDisplay(onClose: () -> Unit) {
    val engine = LocalEngine.current
    val library = LocalLibrary.current
    val view = LocalView.current
    // Mantiene la pantalla encendida mientras está abierta
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    Column(
        Modifier.widthIn(max = 1000.dp).fillMaxSize().padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Lcd("EPICENTER DSP 2.6122", 13f, LCD.label)
                Lcd(library.currentSong?.title ?: "Sin canción", 20f, LCD.gold)
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(gray(0.1f)).border(1.dp, Theme.gold.copy(alpha = 0.4f), CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Close, null, tint = Color.White) }
        }

        Spacer(Modifier.weight(1f))
        DigitalDisplay(compact = false)

        // Progreso
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val fraction = if (engine.duration > 0) (engine.position / engine.duration).coerceIn(0.0, 1.0).toFloat() else 0f
            Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                drawRoundRect(LCD.off, size = size, cornerRadius = CornerRadius(3.dp.toPx()))
                if (fraction > 0f) {
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(Theme.goldDeep, Theme.gold, Theme.hot), endX = size.width),
                        size = Size(size.width * fraction, size.height), cornerRadius = CornerRadius(3.dp.toPx())
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Lcd(formatTime(engine.position), 13f, LCD.label)
                Lcd(formatTime(engine.duration), 13f, LCD.label)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(38.dp).clickable { library.playPrevious(engine) })
            Box(
                Modifier.size(76.dp).clip(CircleShape).background(gray(0.1f)).border(2.dp, Theme.gold.copy(alpha = 0.7f), CircleShape)
                    .clickable(enabled = engine.hasTrack) { engine.toggle() },
                contentAlignment = Alignment.Center
            ) { Icon(if (engine.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp)) }
            Icon(Icons.Filled.SkipNext, null, tint = Color.White, modifier = Modifier.size(38.dp).clickable { library.playNext(engine) })
        }
        Spacer(Modifier.weight(1f))
    }
}
