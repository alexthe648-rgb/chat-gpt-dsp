package com.epicenter.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun EmptyCard(icon: ImageVector, text: String) {
    Column(
        Modifier.fillMaxWidth().cardStyle().padding(vertical = 40.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(icon, null, tint = Theme.red, modifier = Modifier.size(36.dp))
        Text(text, color = gray(0.7f), fontSize = 17.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun PillSwitch(text: String, isOn: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(gray(0.06f))
            .border(1.dp, if (isOn) Theme.gold.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.1f), CircleShape)
            .clickable { onChange(!isOn) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(text, color = Theme.muted, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
        Box(
            Modifier
                .size(46.dp, 26.dp)
                .clip(CircleShape)
                .background(if (isOn) Theme.fire else Brush.linearGradient(listOf(gray(0.22f), gray(0.22f)))),
            contentAlignment = if (isOn) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(Modifier.padding(3.dp).size(20.dp).clip(CircleShape).background(Color.White))
        }
    }
}

@Composable
fun StatusPill(text: String, isLive: Boolean = true) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.6f))
            .border(1.dp, Theme.gold.copy(alpha = if (isLive) 0.6f else 0.25f), CircleShape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(if (isLive) Theme.gold else gray(0.35f)))
        Text(text, color = gray(0.75f), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.8.sp)
    }
}

/** Botón chico (shuffle, repeat, sueño). */
@Composable
fun ChipButton(icon: ImageVector, isOn: Boolean, text: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(gray(0.08f))
            .border(1.dp, if (isOn) Theme.gold.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.08f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, tint = if (isOn) Theme.gold else Theme.muted, modifier = Modifier.size(20.dp))
        if (text != null) Text(text, color = if (isOn) Theme.gold else Theme.muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** Sección de efecto con título, subtítulo y (opcional) interruptor. */
@Composable
fun FXSection(
    title: String,
    subtitle: String,
    isOn: Boolean? = null,
    onToggle: ((Boolean) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DisplayText(title, 22.sp)
                Muted(subtitle)
            }
            if (isOn != null && onToggle != null) PillSwitch(if (isOn) "ON" else "OFF", isOn, onToggle)
        }
        content()
    }
}

/** Perilla rotatoria: arrastra hacia arriba para subir, hacia abajo para bajar. */
@Composable
fun Knob(value: Float, range: ClosedFloatingPointRange<Float>, size: Dp = 96.dp, isActive: Boolean = true, onChange: (Float) -> Unit) {
    val span = range.endInclusive - range.start
    val norm = if (span > 0) ((value - range.start) / span).coerceIn(0f, 1f) else 0f
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    var dragStart by remember { mutableStateOf<Float?>(null) }
    var dragTotal by remember { mutableStateOf(0f) }

    Canvas(
        Modifier
            .size(size)
            .pointerInput(range) {
                detectDragGestures(
                    onDragStart = { dragStart = current; dragTotal = 0f },
                    onDragEnd = { dragStart = null },
                    onDragCancel = { dragStart = null }
                ) { c, drag ->
                    c.consume()
                    dragTotal += drag.y
                    val sensitivity = max(size.toPx() * 1.4f, 140.dp.toPx())
                    val delta = -dragTotal / sensitivity * span
                    val base = dragStart ?: current
                    change((base + delta).coerceIn(range.start, range.endInclusive))
                }
            }
    ) {
        val s = this.size.width
        val lw = s * 0.05f
        val arcRect = Size(s - lw, s - lw)
        val topLeft = Offset(lw / 2, lw / 2)
        drawArc(Color.White.copy(alpha = 0.09f), 135f, 270f, false, topLeft, arcRect, style = Stroke(lw, cap = StrokeCap.Round))
        if (norm > 0f) {
            val brush = Brush.sweepGradient(
                0f to Theme.goldDeep, 0.375f to Theme.gold, 0.75f to Theme.hot, 1f to Theme.hot, center = center
            )
            rotate(135f) {
                drawArc(
                    brush, 0f, 270f * norm, false, topLeft, arcRect, style = Stroke(lw, cap = StrokeCap.Round),
                    alpha = if (isActive) 1f else 0.2f
                )
            }
        }
        // marcas
        val c = center
        val r = s / 2
        val ticks = 27
        for (i in 0 until ticks) {
            val t = i.toFloat() / (ticks - 1)
            val a = Math.toRadians((135 + 270 * t).toDouble())
            val lit = isActive && t <= norm
            val inner = r * (if (i % 5 == 0) 0.78f else 0.83f)
            val outer = r * 0.89f
            drawLine(
                if (lit) Theme.gold else Color.White.copy(alpha = 0.13f),
                Offset(c.x + cos(a).toFloat() * inner, c.y + sin(a).toFloat() * inner),
                Offset(c.x + cos(a).toFloat() * outer, c.y + sin(a).toFloat() * outer),
                1.4.dp.toPx(), StrokeCap.Round
            )
        }
        // cuerpo
        val bodyR = r - s * 0.11f
        drawCircle(
            Brush.radialGradient(listOf(gray(0.20f), gray(0.06f)), center = Offset(c.x - bodyR * 0.5f, c.y - bodyR * 0.5f), radius = s * 0.8f),
            bodyR, c
        )
        drawCircle(Theme.gold.copy(alpha = 0.45f), bodyR, c, style = Stroke(1.5.dp.toPx()))
        // indicador
        rotate(-135f + 270f * norm, c) {
            drawLine(
                if (isActive) Theme.gold else gray(0.4f),
                Offset(c.x, c.y - s * 0.24f - s * 0.085f), Offset(c.x, c.y - s * 0.24f + s * 0.085f),
                max(s * 0.03f, 2.5f), StrokeCap.Round
            )
        }
        drawCircle(gray(0.02f), s * 0.035f, c)
    }
}

@Composable
fun KnobCard(
    title: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier, isActive: Boolean = true, knobSize: Dp = 110.dp, onChange: (Float) -> Unit
) {
    Column(
        modifier.fillMaxWidth().cardStyle().padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Knob(value, range, knobSize, isActive, onChange)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = Theme.muted, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.5.sp, maxLines = 1)
            DisplayText(valueText, 20.sp)
        }
    }
}

/** Fader vertical para las bandas del ecualizador. */
@Composable
fun VerticalFader(value: Float, range: ClosedFloatingPointRange<Float>, height: Dp = 120.dp, step: Float = 0.5f, onChange: (Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val span = range.endInclusive - range.start
    val norm = ((value - range.start) / span).coerceIn(0f, 1f)
    Canvas(
        Modifier
            .size(28.dp, height)
            .pointerInput(range) {
                fun apply(y: Float) {
                    val t = 1f - (y / size.height).coerceIn(0f, 1f)
                    var v = range.start + t * span
                    v = (v / step).roundToInt() * step
                    change(v.coerceIn(range.start, range.endInclusive))
                }
                detectTapGestures(onPress = { apply(it.y) })
            }
            .pointerInput(range) {
                detectDragGestures(onDragStart = { }, onDrag = { pointer, _ ->
                    pointer.consume()
                    val t = 1f - (pointer.position.y / size.height).coerceIn(0f, 1f)
                    var v = range.start + t * span
                    v = (v / step).roundToInt() * step
                    change(v.coerceIn(range.start, range.endInclusive))
                })
            }
    ) {
        val h = size.height
        val cx = size.width / 2
        val y = h * (1 - norm)
        drawLine(Color.White.copy(alpha = 0.1f), Offset(cx, 0f), Offset(cx, h), 4.dp.toPx(), StrokeCap.Round)
        drawLine(Theme.gold, Offset(cx, h / 2), Offset(cx, y), 4.dp.toPx(), StrokeCap.Round)
        drawLine(Color.White.copy(alpha = 0.35f), Offset(cx - 7.dp.toPx(), h / 2), Offset(cx + 7.dp.toPx(), h / 2), 2.dp.toPx())
        drawCircle(Brush.verticalGradient(listOf(gray(0.95f), gray(0.7f)), startY = y - 11.dp.toPx(), endY = y + 11.dp.toPx()), 11.dp.toPx(), Offset(cx, y))
    }
}

@Composable
fun LevelMeter(level: Float) {
    Canvas(Modifier.fillMaxWidth().height(14.dp)) {
        val h = size.height
        drawRoundRect(Color.White.copy(alpha = 0.08f), size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2))
        val w = max(8.dp.toPx(), size.width * level.coerceIn(0f, 1f))
        drawRoundRect(
            Brush.horizontalGradient(listOf(Theme.goldDeep, Theme.gold, Theme.hot)),
            size = Size(w, h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2)
        )
    }
}

/** Barras que salen del audio de verdad (FFT). */
@Composable
fun SpectrumView(levels: FloatArray, active: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .border(1.dp, Color.White.copy(alpha = 0.06f), CircleShape)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Canvas(Modifier.fillMaxWidth().height(42.dp)) {
            val n = levels.size
            if (n == 0) return@Canvas
            val gap = 3.dp.toPx()
            val bw = ((size.width - gap * (n - 1)) / n).coerceAtLeast(1f)
            val color = Theme.red.copy(alpha = if (active) 0.95f else 0.35f)
            for (i in 0 until n) {
                val h = max(4.dp.toPx(), levels[i].coerceIn(0f, 1f) * size.height)
                drawRoundRect(
                    color, Offset(i * (bw + gap), size.height - h), Size(bw, h),
                    androidx.compose.ui.geometry.CornerRadius(bw / 2)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Barra inferior
// ---------------------------------------------------------------------------------------------

enum class AppTab(val title: String, val icon: ImageVector) {
    HOME("INICIO", Icons.Filled.Album),
    LIBRARY("MÚSICA", Icons.Filled.LibraryMusic),
    SEARCH("BUSCAR", Icons.Filled.Search),
    EPICENTER("EPICENTER", Icons.Filled.GraphicEq),
    EQ("EQ", Icons.Filled.Tune),
    EFFECTS("EFECTOS", Icons.Filled.Waves),
    SETTINGS("AJUSTES", Icons.Filled.Settings)
}

@Composable
fun AppTabBar(selection: AppTab, onSelect: (AppTab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(gray(0.07f)).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp)) {
            for (tab in AppTab.values()) {
                val on = tab == selection
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(Modifier.size(26.dp, 3.dp).clip(CircleShape).background(if (on) Theme.gold else Color.Transparent))
                    Icon(tab.icon, null, tint = if (on) Theme.gold else Theme.muted, modifier = Modifier.size(24.dp))
                    Text(tab.title, color = if (on) Theme.gold else Theme.muted, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Acceso al motor y a la biblioteca desde cualquier pantalla
// ---------------------------------------------------------------------------------------------

val LocalEngine = androidx.compose.runtime.staticCompositionLocalOf<com.epicenter.player.audio.AudioEngine> {
    error("Sin motor de audio")
}
val LocalLibrary = androidx.compose.runtime.staticCompositionLocalOf<com.epicenter.player.library.MusicLibrary> {
    error("Sin biblioteca")
}

/** Selector con varias opciones en cápsulas (CANCIONES / ARTISTAS / PLAYLISTS). */
@Composable
fun OptionPicker(options: List<String>, selection: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(gray(0.07f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
            .padding(4.dp)
    ) {
        options.forEachIndexed { index, text ->
            val on = index == selection
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (on) Theme.fire else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                    .clickable { onSelect(index) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text, color = if (on) Color.White else Theme.muted, fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, maxLines = 1
                )
            }
        }
    }
}

/** Hoja a pantalla completa (cola, exportar, pantalla digital...). */
@Composable
fun FullSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppBackground {
            Box(Modifier.fillMaxSize().statusBarsPadding()) { content() }
        }
    }
}

/** Rejilla de 2 columnas con tarjetas (las perillas). */
@Composable
fun TwoColumns(items: List<@Composable (Modifier) -> Unit>) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        for (pair in items.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for (item in pair) item(Modifier.weight(1f))
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun Note(text: String) {
    Text(text, color = Theme.muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 4.dp))
}
