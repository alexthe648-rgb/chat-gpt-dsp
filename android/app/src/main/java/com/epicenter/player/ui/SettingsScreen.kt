package com.epicenter.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.epicenter.player.audio.AudioEngine

@Composable
private fun ActionRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().cardStyle(radius = 24.dp).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(Modifier.size(50.dp).clip(RoundedCornerShape(16.dp)).background(gray(0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Theme.red)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Muted(subtitle, 14.sp)
        }
        Icon(Icons.Filled.ChevronRight, null, tint = Theme.muted)
    }
}

@Composable
private fun InfoCard(title: String, text: String) {
    Column(Modifier.fillMaxWidth().cardStyle(radius = 24.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Eyebrow(title, Theme.muted)
        Text(text, color = Color.White, fontSize = 15.sp)
    }
}

@Composable
fun SettingsScreen() {
    val engine = LocalEngine.current
    val library = LocalLibrary.current

    ScreenScroll {
        ScreenHeader("PREFERENCES", "AJUSTES")

        // Ecualizador nativo conectado a la mezcla global de Android (sesión 0).
        Column(
            Modifier.fillMaxWidth().cardStyle(radius = 24.dp).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Eyebrow("PROCESAMIENTO DEL SISTEMA", Theme.gold)
                    Text("Audio global", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                PillSwitch(if (engine.globalAudio.isEnabled) "ON" else "OFF", engine.globalAudio.isEnabled) {
                    engine.globalAudio.setGlobalEnabled(it)
                }
            }
            Muted(
                "Intenta aplicar el ecualizador del sistema a la mezcla principal del teléfono, incluyendo otras apps. Depende de Android y del fabricante.",
                14.sp
            )
            Muted(engine.globalAudio.statusMessage, 13.sp)

            if (engine.globalAudio.isEnabled) {
                if (engine.globalAudio.bands.isNotEmpty()) {
                    Eyebrow("ECUALIZADOR GLOBAL", Theme.muted)
                    engine.globalAudio.bands.forEach { band ->
                        val frequencyLabel = if (band.frequencyHz >= 1000) {
                            "${band.frequencyHz / 1000f} kHz"
                        } else {
                            "${band.frequencyHz} Hz"
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(frequencyLabel, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Muted("${if (band.gainDb > 0f) "+" else ""}${"%.1f".format(band.gainDb)} dB", 12.sp)
                        }
                        Slider(
                            value = band.gainDb,
                            onValueChange = { engine.globalAudio.setBandGain(band.index, it) },
                            valueRange = engine.globalAudio.minGainDb..engine.globalAudio.maxGainDb,
                            colors = SliderDefaults.colors(
                                thumbColor = Theme.gold,
                                activeTrackColor = Theme.gold,
                                inactiveTrackColor = Color.White.copy(alpha = 0.14f)
                            )
                        )
                    }
                }
                if (engine.globalAudio.bassBoostAvailable) {
                    Eyebrow("REFUERZO DE BAJOS GLOBAL", Theme.muted)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Bass Boost", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Muted("${engine.globalAudio.bassBoostPercent.toInt()}%", 13.sp)
                    }
                    Slider(
                        value = engine.globalAudio.bassBoostPercent,
                        onValueChange = { engine.globalAudio.setBassBoost(it) },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = Theme.red,
                            activeTrackColor = Theme.red,
                            inactiveTrackColor = Color.White.copy(alpha = 0.14f)
                        )
                    )
                }
            }

            Muted(
                "Esta primera versión usa los efectos globales que ofrece Android. Todavía no inyecta el sintetizador subarmónico, Concert Hall ni el DSP personalizado de Epicenter.",
                12.sp
            )
        }

        // Temporizador de sueño
        Column(Modifier.fillMaxWidth().cardStyle(radius = 24.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Eyebrow("TEMPORIZADOR DE SUEÑO", Theme.muted)
                Text(
                    if (engine.sleepRemaining > 0) formatTime(engine.sleepRemaining.toDouble()) else "Apagado",
                    color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val options = listOf<Int?>(null) + AudioEngine.sleepOptions
                for (minutes in options) {
                    val selected = (minutes ?: 0) == engine.sleepMinutes
                    Text(
                        minutes?.toString() ?: "OFF", color = if (selected) Color.White else Theme.muted,
                        fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).clip(CircleShape).background(if (selected) Theme.red else gray(0.1f))
                            .clickable { engine.setSleepTimer(minutes) }.padding(vertical = 12.dp)
                    )
                }
            }
            Muted("Cuando se acaba el tiempo, la música baja de volumen poco a poco y se pausa.", 14.sp)
        }

        ActionRow(Icons.Filled.RestartAlt, "Restablecer ecualizador", "Deja las 32 bandas en 0 dB") { engine.resetEqualizer() }
        ActionRow(Icons.Filled.GraphicEq, "Restablecer epicenter", "Deja el sintetizador de bajos con los valores de fábrica") { engine.resetEpicenter() }
        ActionRow(Icons.Filled.Waves, "Restablecer efectos", "Concert Hall, surround y ampliador estéreo") { engine.resetEffects() }

        // Perfiles por salida
        Column(Modifier.fillMaxWidth().cardStyle(radius = 24.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Eyebrow("PERFIL POR SALIDA", Theme.muted)
                    Text("Salida actual: ${engine.outputKind.title}", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                PillSwitch(if (engine.settings.profilesEnabled) "ON" else "OFF", engine.settings.profilesEnabled) { on ->
                    engine.update { it.copy(profilesEnabled = on) }
                }
            }
            Muted("Guarda un sonido distinto para la bocina, los audífonos con cable y el Bluetooth (el del carro). Se cambia solo al conectar o desconectar. El volumen no cambia.", 14.sp)
        }

        Column(Modifier.fillMaxWidth().cardStyle(radius = 24.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Eyebrow("LIMITADOR MAESTRO", Theme.muted)
                    Muted("Evita que el sonido se corte (clip) con los graves fuertes.", 14.sp)
                }
                PillSwitch(if (engine.settings.limiterEnabled) "ON" else "OFF", engine.settings.limiterEnabled) { on ->
                    engine.update { it.copy(limiterEnabled = on) }
                }
            }
        }

        InfoCard("BIBLIOTECA", "${library.songs.size} canciones guardadas dentro de la app.")
        InfoCard("MOTORES DE AUDIO PROPIOS", "Epicenter (sintetizador de bajos), ecualizador de 32 bandas, Concert Hall, Surround, ampliador estéreo y limitador, escritos en Kotlin y procesados en tiempo real.")
        InfoCard(
            "VERSIÓN",
            "Epicenter DSP 2.6122 para Android: subgrave que sigue la nota (1 o 2 octavas abajo), capa de armónicos, dinámica, presets y lupa del grave de 15 a 300 Hz. Sin modo Audífonos. Además: exportar fiel, pantalla digital, surround, biblioteca y Concert Hall."
        )
        InfoCard("GUARDADO AUTOMÁTICO", "Tus ajustes del ecualizador, epicenter, efectos y volumen se guardan solos y vuelven cuando abres la app.")
    }
}
