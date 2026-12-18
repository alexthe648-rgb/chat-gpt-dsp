package com.epicenter.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

object Theme {
    val red = Color(1.0f, 0.09f, 0.25f)
    val redDeep = Color(0.20f, 0.03f, 0.06f)
    val background = Color(0.03f, 0.03f, 0.035f)
    val card = Color(0.085f, 0.085f, 0.085f)
    val muted = Color(0.55f, 0.55f, 0.55f)
    val gold = Color(1.0f, 0.78f, 0.30f)
    val goldDeep = Color(0.74f, 0.50f, 0.12f)
    val hot = Color(1.0f, 0.36f, 0.40f)
    val fire: Brush get() = Brush.horizontalGradient(listOf(goldDeep, red))
}

@Composable
fun EpicenterTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Theme.gold, onPrimary = Color.Black,
            background = Theme.background, surface = Theme.card,
            onBackground = Color.White, onSurface = Color.White
        ),
        content = content
    )
}

fun gray(v: Float) = Color(v, v, v)

fun formatTime(seconds: Double): String {
    if (!seconds.isFinite() || seconds < 0) return "0:00"
    val total = seconds.toInt()
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}

/** Título negro, como "ECUALIZADOR". */
@Composable
fun DisplayText(text: String, size: TextUnit, color: Color = Color.White, modifier: Modifier = Modifier, align: TextAlign? = null) {
    Text(
        text, modifier = modifier, color = color, fontSize = size, fontWeight = FontWeight.Black,
        maxLines = 1, overflow = TextOverflow.Ellipsis, letterSpacing = 0.5.sp, textAlign = align
    )
}

/** Etiqueta chica en mayúsculas, como "DSP EQUALIZER". */
@Composable
fun Eyebrow(text: String, color: Color = Theme.gold, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = color, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp)
}

@Composable
fun Muted(text: String, size: TextUnit = 15.sp, modifier: Modifier = Modifier, align: TextAlign? = null) {
    Text(text, modifier = modifier, color = Theme.muted, fontSize = size, textAlign = align)
}

/** Fondo con resplandor dorado y cuadrícula tenue. */
@Composable
fun AppBackground(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Theme.background)
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(Theme.gold.copy(alpha = 0.14f), Theme.redDeep.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(size.width / 2, 0f), radius = 560.dp.toPx()
                    ),
                    size = Size(size.width, 620.dp.toPx())
                )
                val step = 46.dp.toPx()
                val gridH = 520.dp.toPx()
                var x = 0f
                val line = Theme.gold.copy(alpha = 0.04f)
                while (x <= size.width) {
                    drawLine(line, Offset(x, 0f), Offset(x, gridH), 1f)
                    x += step
                }
                var y = 0f
                while (y <= gridH) {
                    drawLine(line, Offset(0f, y), Offset(size.width, y), 1f)
                    y += step
                }
            },
        content = content
    )
}

/** Marco de tarjeta estilo HUD. */
fun Modifier.cardStyle(highlight: Boolean = false, radius: Dp = 28.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    val fill = if (highlight) {
        Brush.linearGradient(listOf(Color(0.20f, 0.05f, 0.07f), Color(0.09f, 0.02f, 0.04f)))
    } else {
        Brush.linearGradient(listOf(Color(0.125f, 0.105f, 0.090f), Color(0.070f, 0.060f, 0.055f)))
    }
    val stroke = if (highlight) {
        Brush.linearGradient(listOf(Theme.hot, Theme.gold.copy(alpha = 0.6f)))
    } else {
        Brush.linearGradient(listOf(Theme.gold.copy(alpha = 0.38f), Color.White.copy(alpha = 0.05f), Theme.red.copy(alpha = 0.28f)))
    }
    return this
        .clip(shape)
        .background(fill)
        .border(if (highlight) 1.6.dp else 1.dp, stroke, shape)
        .then(if (radius >= 22.dp) Modifier.drawBehind { drawHudCorners(highlight) } else Modifier)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHudCorners(highlight: Boolean) {
    val inset = 9.dp.toPx()
    val l = minOf(14.dp.toPx(), (size.width - 2 * inset) / 3, (size.height - 2 * inset) / 3)
    if (l <= 2f) return
    val left = inset
    val top = inset
    val right = size.width - inset
    val bottom = size.height - inset
    val p = Path().apply {
        moveTo(left, top + l); lineTo(left, top); lineTo(left + l, top)
        moveTo(right - l, top); lineTo(right, top); lineTo(right, top + l)
        moveTo(right, bottom - l); lineTo(right, bottom); lineTo(right - l, bottom)
        moveTo(left + l, bottom); lineTo(left, bottom); lineTo(left, bottom - l)
    }
    drawPath(p, Theme.gold.copy(alpha = if (highlight) 0.9f else 0.5f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
}

/** Scroll vertical con el contenido centrado en una columna de 600 dp. */
@Composable
fun ScreenScroll(spacing: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 18.dp, bottom = 28.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(spacing),
            content = content
        )
    }
}

@Composable
fun ScreenHeader(eyebrow: String, title: String, subtitle: String? = null) {
    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
        Eyebrow(eyebrow)
        Text(title, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, maxLines = 2, letterSpacing = 0.5.sp)
        if (subtitle != null) Muted(subtitle, 16.sp)
    }
}

@Composable
fun Gap(h: Dp) = Spacer(Modifier.height(h))
