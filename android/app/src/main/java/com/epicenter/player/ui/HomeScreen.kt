package com.epicenter.player.ui

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.epicenter.player.audio.ExportFormat
import com.epicenter.player.library.RepeatMode

@Composable
fun HomeScreen(onTab: (AppTab) -> Unit) {
    val engine = LocalEngine.current
    val library = LocalLibrary.current
    var queueOpen by remember { mutableStateOf(false) }
    var exportOpen by remember { mutableStateOf(false) }
    var displayOpen by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubTime by remember { mutableStateOf(0f) }

    ScreenScroll(spacing = 24.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) { ScreenHeader("EPICENTER DSP 2.6122", "REPRODUCTOR") }
            Text(
                "COLA (${library.queue.size})", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp,
                modifier = Modifier.clip(CircleShape).background(gray(0.06f)).border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                    .clickable { queueOpen = true }.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        // Carátula con anillo que late con el grave
        val level = engine.frame.epicenterLevel
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.widthIn(max = 320.dp).fillMaxWidth().aspectRatio(1f)
                    .clip(RoundedCornerShape(44.dp))
                    .background(Brush.linearGradient(listOf(gray(0.22f), gray(0.11f))))
                    .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(44.dp))
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = center
                    if (engine.isPlaying) {
                        drawCircle(Theme.red.copy(alpha = 0.55f), (130.dp.toPx() + level * 90.dp.toPx()) / 2, c, style = Stroke(2.dp.toPx()))
                    }
                    drawCircle(Color.White.copy(alpha = 0.14f), 55.dp.toPx(), c, style = Stroke(6.dp.toPx()))
                    drawCircle(Color.White.copy(alpha = 0.14f), 15.dp.toPx(), c, style = Stroke(6.dp.toPx()))
                }
            }
        }

        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                library.currentSong?.title ?: "Sin canción", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
            )
            Muted(library.queueDescription, 16.sp)
        }

        // Barra de tiempo
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val duration = engine.duration.toFloat().coerceAtLeast(0.01f)
            Slider(
                value = (if (scrubbing) scrubTime else engine.position.toFloat()).coerceIn(0f, duration),
                onValueChange = { scrubbing = true; scrubTime = it },
                onValueChangeFinished = { engine.seekTo(scrubTime.toDouble()); scrubbing = false },
                valueRange = 0f..duration,
                enabled = engine.hasTrack,
                colors = SliderDefaults.colors(
                    thumbColor = Theme.red, activeTrackColor = Theme.red, inactiveTrackColor = Color.White.copy(alpha = 0.15f)
                )
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Muted(formatTime(if (scrubbing) scrubTime.toDouble() else engine.position), 14.sp)
                Muted(formatTime(engine.duration), 14.sp)
            }
        }

        // Controles
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(40.dp).clickable { library.playPrevious(engine) })
            Box(
                Modifier.size(80.dp)
                    .shadow(if (engine.isPlaying) 16.dp else 6.dp, CircleShape, ambientColor = Theme.red, spotColor = Theme.red)
                    .clip(CircleShape).background(gray(0.12f)).border(2.dp, Theme.red.copy(alpha = 0.6f), CircleShape)
                    .alpha(if (engine.hasTrack) 1f else 0.5f)
                    .clickable(enabled = engine.hasTrack) { engine.toggle() },
                contentAlignment = Alignment.Center
            ) {
                Icon(if (engine.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(38.dp))
            }
            Icon(Icons.Filled.SkipNext, null, tint = Color.White, modifier = Modifier.size(40.dp).clickable { library.playNext(engine) })
        }

        // Extras
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
            ChipButton(Icons.Filled.Shuffle, library.isShuffled) { library.toggleShuffle() }
            ChipButton(
                if (library.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                library.repeatMode != RepeatMode.OFF
            ) { library.cycleRepeat() }
            ChipButton(
                Icons.Filled.Bedtime, engine.sleepRemaining > 0,
                if (engine.sleepRemaining > 0) formatTime(engine.sleepRemaining.toDouble()) else null
            ) { engine.cycleSleepTimer() }
            Box(Modifier.alpha(if (engine.hasTrack) 1f else 0.4f)) {
                ChipButton(Icons.Filled.Share, false) { if (engine.hasTrack) exportOpen = true }
            }
        }

        // Motor y pantalla digital
        Column(Modifier.fillMaxWidth().cardStyle(radius = 26.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                StatusPill(
                    if (engine.settings.epEnabled) "EPICENTER ACTIVO" else "EPICENTER BYPASS",
                    engine.settings.epEnabled
                )
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(gray(0.08f)).border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        .clickable { onTab(AppTab.EPICENTER) },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.Tune, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
            Box(Modifier.clickable { displayOpen = true }) { DigitalDisplay(compact = true) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.OpenInFull, null, tint = Theme.muted, modifier = Modifier.size(12.dp))
                Text("  TOCA LA PANTALLA PARA VERLA EN GRANDE", color = Theme.muted, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            }
        }
    }

    if (queueOpen) FullSheet({ queueOpen = false }) { QueueSheet { queueOpen = false } }
    if (exportOpen) FullSheet({ if (engine.exportProgress == null) exportOpen = false }) { ExportSheet { exportOpen = false } }
    if (displayOpen) FullSheet({ displayOpen = false }) { FullDisplay { displayOpen = false } }
}

@Composable
private fun QueueSheet(onDone: () -> Unit) {
    val engine = LocalEngine.current
    val library = LocalLibrary.current
    Column(Modifier.widthIn(max = 600.dp).fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            ScreenHeader("PLAY QUEUE", "COLA")
            Text("Listo", color = Theme.red, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onDone).padding(8.dp))
        }
        if (library.queue.isEmpty()) {
            EmptyCard(Icons.Filled.FormatListBulleted, "La cola está vacía.\nElige una canción en MÚSICA.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(library.queue, key = { it.id }) { song ->
                    if (song == library.currentSong) {
                        SongRow(song, true) { library.playFromQueue(song, engine) }
                    } else {
                        SongRow(song, false, removeLabel = "Quitar de la fila", onRemove = { library.removeFromQueue(song) }) {
                            library.playFromQueue(song, engine)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportSheet(onDone: () -> Unit) {
    val engine = LocalEngine.current
    val library = LocalLibrary.current
    val context = LocalContext.current
    val busy = engine.exportProgress != null

    ScreenScroll {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            ScreenHeader("EXPORT", "EXPORTAR")
            Text(
                "Listo", color = if (busy) Theme.muted else Theme.red, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(enabled = !busy) { engine.clearExport(); onDone() }.padding(8.dp)
            )
        }
        Column(Modifier.fillMaxWidth().cardStyle(radius = 24.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Eyebrow("CANCIÓN", Theme.muted)
            Text(library.currentSong?.title ?: engine.title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2)
        }
        if (!busy) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((format, detail) in listOf(ExportFormat.M4A to "Ocupa poco", ExportFormat.WAV to "Sin pérdida, pesa mucho")) {
                    Column(
                        Modifier.weight(1f).cardStyle(highlight = engine.exportFormat == format, radius = 24.dp)
                            .clickable { engine.chooseExportFormat(format) }.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DisplayText(format.extension.uppercase(), 24.sp)
                        Muted(detail, 14.sp)
                    }
                }
            }
        }
        Muted(
            "Procesa la canción completa con tu ecualizador, epicenter, Hall, surround, ampliador y limitador, sin esperar a que suene, " +
                "y suena igual que en vivo. Se guarda en Música/Epicenter. El volumen del reproductor no cuenta. Al final se agrega un momento para que el Hall se apague.",
            14.sp
        )

        val progress = engine.exportProgress
        if (progress != null) {
            Column(Modifier.fillMaxWidth().cardStyle(radius = 24.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Theme.red, trackColor = Color.White.copy(alpha = 0.1f))
                Text("Procesando… ${(progress * 100).toInt()}%", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            Text(
                if (engine.exportResult == null) "EXPORTAR AHORA" else "EXPORTAR DE NUEVO",
                color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(CircleShape).background(Theme.red).clickable { engine.startExport() }.padding(vertical = 18.dp)
            )
            val result = engine.exportResult
            if (result != null) {
                Text(
                    "Guardado: Música/Epicenter/${result.name}", color = Theme.red, fontSize = 14.sp, fontWeight = FontWeight.SemiBold
                )
                Row(
                    Modifier.fillMaxWidth().clip(CircleShape).background(gray(0.1f)).border(1.dp, Theme.red.copy(alpha = 0.7f), CircleShape)
                        .clickable {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = result.mime
                                putExtra(Intent.EXTRA_STREAM, result.uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(send, "Compartir").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Share, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text("  Compartir", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            engine.exportError?.let { Text("No se pudo exportar: $it", color = Theme.hot, fontSize = 14.sp) }
        }
    }
}
