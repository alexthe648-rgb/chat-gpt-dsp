package com.epicenter.player.audio

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.epicenter.player.BuildConfig
import com.epicenter.player.dsp.Settings
import rikka.shizuku.Shizuku

/**
 * Control del modo Native DSP. El procesamiento corre en un UserService Shizuku
 * (UID shell), mientras los controles normales de la app siguen siendo la fuente
 * única de Settings.
 */
class NativeDspController(context: Context) {

    companion object {
        private const val REQUEST_CODE = 7421
        private const val SETTINGS_KEY = "settings"
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var remote: IGlobalDspService? = null
    private var bound = false
    private var pendingStart = false
    @Volatile private var latestSettings: Settings = Settings()

    var isEnabled by mutableStateOf(false)
        private set
    var statusMessage by mutableStateOf(
        "Desactivado. El modo DSP global requiere Shizuku activo y Android 13 o posterior."
    )
        private set

    private val args = Shizuku.UserServiceArgs(
        ComponentName(appContext, NativeDspUserService::class.java)
    ).daemon(false)
        .processNameSuffix("epicenter_native_dsp")
        .debuggable(BuildConfig.DEBUG)
        .version(1)

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE) {
                if (grantResult == PackageManager.PERMISSION_GRANTED && pendingStart) {
                    pendingStart = false
                    bindAndStart()
                } else {
                    pendingStart = false
                    statusMessage = "No se concedió el permiso de Shizuku."
                }
            }
        }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val service = IGlobalDspService.Stub.asInterface(binder)
            remote = service
            if (service == null) {
                statusMessage = "Shizuku conectó, pero el servicio DSP no respondió."
                return
            }
            try {
                service.setSettings(settingsBundle(latestSettings))
                val result = service.start()
                isEnabled = service.isRunning()
                statusMessage = result
            } catch (e: Exception) {
                isEnabled = false
                statusMessage = "No se pudo iniciar Native DSP: ${e.message ?: "error Binder"}"
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remote = null
            bound = false
            isEnabled = false
            statusMessage = "Se perdió la conexión con Shizuku."
        }
    }

    init {
        Shizuku.addRequestPermissionResultListener(permissionListener)
    }

    fun syncSettings(settings: Settings) {
        latestSettings = settings
        try {
            remote?.setSettings(settingsBundle(settings))
        } catch (e: Exception) {
            statusMessage = "No se pudieron sincronizar los ajustes DSP: ${e.message ?: "error"}"
        }
    }

    fun setEnabled(enable: Boolean, settings: Settings) {
        latestSettings = settings
        if (!enable) {
            stop()
            return
        }

        if (Build.VERSION.SDK_INT < 33) {
            statusMessage = "Native DSP requiere Android 13 o posterior."
            isEnabled = false
            return
        }

        try {
            if (!Shizuku.pingBinder()) {
                statusMessage = "Abre Shizuku y activa su servicio mediante Depuración inalámbrica."
                isEnabled = false
                return
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                pendingStart = true
                Shizuku.requestPermission(REQUEST_CODE)
                statusMessage = "Autoriza Epicenter DSP dentro de Shizuku."
                return
            }
            bindAndStart()
        } catch (e: Exception) {
            isEnabled = false
            statusMessage = "Shizuku no está disponible: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun bindAndStart() {
        if (bound) {
            val service = remote
            if (service != null) {
                try {
                    service.setSettings(settingsBundle(latestSettings))
                    statusMessage = service.start()
                    isEnabled = service.isRunning()
                } catch (e: Exception) {
                    isEnabled = false
                    statusMessage = "Error iniciando DSP global: ${e.message ?: "desconocido"}"
                }
            }
            return
        }
        try {
            statusMessage = "Conectando con el servicio Native DSP de Shizuku…"
            Shizuku.bindUserService(args, connection)
            bound = true
        } catch (e: Exception) {
            bound = false
            isEnabled = false
            statusMessage = "No pude iniciar el servicio Shizuku: ${e.message ?: "error"}"
        }
    }

    fun stop() {
        pendingStart = false
        val service = remote
        remote = null
        isEnabled = false
        try {
            service?.stop()
        } catch (_: Exception) { }
        if (bound) {
            try {
                Shizuku.unbindUserService(args, connection, true)
            } catch (_: Exception) { }
        }
        bound = false
        statusMessage = "DSP global detenido."
    }

    private fun settingsBundle(settings: Settings): Bundle =
        Bundle().apply {
            putSerializable(SETTINGS_KEY, settings)
        }
}
