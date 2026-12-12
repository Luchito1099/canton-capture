package com.cantoncapture.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.cantoncapture.app.rec.Capture
import kotlinx.coroutines.launch

enum class Screen { Capture, Today, Settings }

class MainActivity : ComponentActivity() {
    private var hasPerms by mutableStateOf(false)
    private var screen by mutableStateOf(Screen.Capture)

    /** Lo fija la pantalla de captura: los botones de volumen disparan foto. */
    var onVolumeShutter: (() -> Unit)? = null

    private val required = buildList {
        add(Manifest.permission.CAMERA)
        add(Manifest.permission.RECORD_AUDIO)
    }

    private val askPerms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { checkPerms() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // De pantalla bloqueada a foto: la app se muestra sobre el bloqueo si estaba al frente.
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        hasPerms = required.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
        if (!hasPerms) requestPerms()
        setContent {
            CantonTheme {
                if (!hasPerms) PermissionScreen(::requestPerms, ::openAppSettings)
                else {
                    BackHandler(enabled = screen != Screen.Capture) { screen = if (screen == Screen.Settings) Screen.Today else Screen.Capture }
                    when (screen) {
                        Screen.Capture -> CaptureScreen(this, onOpenToday = { screen = Screen.Today })
                        Screen.Today -> TodayScreen(onBack = { screen = Screen.Capture }, onSettings = { screen = Screen.Settings })
                        Screen.Settings -> SettingsScreen(onBack = { screen = Screen.Today })
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        checkPerms()
    }

    private fun checkPerms() {
        hasPerms = required.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
        if (hasPerms) lifecycleScope.launch { Capture.init(this@MainActivity) }
    }

    private fun requestPerms() {
        val all = required.toMutableList()
        if (Build.VERSION.SDK_INT >= 33) all += Manifest.permission.POST_NOTIFICATIONS
        askPerms.launch(all.toTypedArray())
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) && screen == Screen.Capture) {
            val cb = onVolumeShutter
            if (cb != null) {
                if (event.repeatCount == 0) cb()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) && screen == Screen.Capture && onVolumeShutter != null) return true
        return super.onKeyUp(keyCode, event)
    }
}

@Composable
private fun PermissionScreen(onAsk: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(C.dark).padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start,
    ) {
        Text("Cantón Capture", color = C.accentOnDark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("Necesito cámara y micrófono", color = C.onDark, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            "En cada puesto se graba el audio de corrido y se toman fotos. Todo queda en el teléfono " +
                "hasta que lo subas a tu servidor. Las notificaciones muestran que se está grabando.",
            color = C.onDark2, fontSize = 15.sp,
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onAsk, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = C.accent, contentColor = C.accentInk),
        ) { Text("Dar permisos", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        TextButton(onClick = onSettings, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text("Abrir ajustes de la app", color = C.onDark2)
        }
    }
}
