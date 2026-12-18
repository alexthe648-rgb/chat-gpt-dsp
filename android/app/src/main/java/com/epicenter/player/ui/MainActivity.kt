package com.epicenter.player.ui

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.epicenter.player.audio.EpicenterApp
import com.epicenter.player.audio.PlaybackService

class MainActivity : ComponentActivity() {

    private var controller: MediaController? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as EpicenterApp

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Conecta con el servicio para que la música siga con la pantalla apagada
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        future.addListener({ controller = try { future.get() } catch (_: Exception) { null } }, ContextCompat.getMainExecutor(this))

        setContent {
            EpicenterTheme {
                CompositionLocalProvider(LocalEngine provides app.engine, LocalLibrary provides app.library) {
                    AppRoot()
                }
            }
        }
    }

    override fun onDestroy() {
        controller?.release()
        controller = null
        super.onDestroy()
    }
}

@androidx.compose.runtime.Composable
private fun AppRoot() {
    val library = LocalLibrary.current
    var tab by rememberSaveable { mutableStateOf(AppTab.HOME) }

    AppBackground {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxSize()) {
                when (tab) {
                    AppTab.HOME -> HomeScreen { tab = it }
                    AppTab.LIBRARY -> LibraryScreen()
                    AppTab.SEARCH -> SearchScreen()
                    AppTab.EPICENTER -> EpicenterScreen { tab = it }
                    AppTab.EQ -> EqualizerScreen()
                    AppTab.EFFECTS -> EffectsScreen()
                    AppTab.SETTINGS -> SettingsScreen()
                }
            }
            AppTabBar(tab) { tab = it }
        }

        AnimatedVisibility(
            visible = library.toast != null, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp, start = 16.dp, end = 16.dp)
        ) {
            Text(
                library.toast ?: "", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(gray(0.14f)).border(1.dp, Theme.red.copy(alpha = 0.7f), CircleShape)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            )
        }
    }
}
