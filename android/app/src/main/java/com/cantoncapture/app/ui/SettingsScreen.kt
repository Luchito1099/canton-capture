package com.cantoncapture.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cantoncapture.app.App
import com.cantoncapture.app.BuildConfig
import com.cantoncapture.app.sync.SyncScheduler
import com.cantoncapture.app.sync.SyncWorker

/** Ajustes fuera de la captura: servidor, token, viaje y regla de video. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val prefs = App.instance.prefs
    val ctx = LocalContext.current
    var url by remember { mutableStateOf(prefs.serverUrl) }
    var token by remember { mutableStateOf(prefs.token) }
    var trip by remember { mutableStateOf(prefs.tripName) }
    var allMobile by remember { mutableStateOf(prefs.uploadAllOnMobile) }
    var saved by remember { mutableStateOf(false) }
    val lastError by SyncWorker.lastError.collectAsState()

    fun save() {
        prefs.serverUrl = url
        prefs.token = token
        prefs.tripName = trip
        prefs.uploadAllOnMobile = allMobile
        saved = true
        SyncScheduler.kick(ctx)
    }

    Column(
        Modifier.fillMaxSize().background(C.dark).statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(bottom = 24.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            TextButton(onClick = onBack, modifier = Modifier.height(48.dp)) { Text("‹ Hoy", color = C.accentOnDark, fontSize = 16.sp) }
        }
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Ajustes", color = C.onDark, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)

            Section("Servidor")
            Field("URL del servidor (https://…)", url, KeyboardType.Uri) { url = it; saved = false }
            Field("Token del dispositivo", token, KeyboardType.Password, secret = true) { token = it; saved = false }
            if (url.isNotBlank() && !url.trim().startsWith("https://")) {
                Text("La URL debe empezar con https://", color = C.warningOnDark, fontSize = 13.sp)
            }

            Section("Viaje")
            Field("Nombre del viaje", trip, KeyboardType.Text) { trip = it; saved = false }
            Text("ID: ${prefs.tripId}", color = C.onDark2, fontSize = 12.sp, fontFamily = Mono)

            Section("Subida")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Subir todo con datos móviles", color = C.onDark, fontSize = 15.sp)
                    Text("Si está apagado, el video sube solo con wifi.", color = C.onDark2, fontSize = 13.sp)
                }
                Switch(
                    checked = allMobile, onCheckedChange = { allMobile = it; saved = false },
                    colors = SwitchDefaults.colors(checkedTrackColor = C.accent, checkedThumbColor = C.accentInk),
                )
            }

            Spacer(Modifier.height(4.dp))
            SmallButton(if (saved) "Guardado ✓" else "Guardar", Modifier.fillMaxWidth()) { save() }
            lastError?.let { Text("Último error de subida: $it", color = C.warningOnDark, fontSize = 13.sp) }

            Spacer(Modifier.height(12.dp))
            Text(
                "Cantón Capture ${BuildConfig.VERSION_NAME}\nLa app solo habla con tu servidor. Nada se borra del " +
                    "teléfono hasta que el servidor confirma el archivo.",
                color = C.onDark2, fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun Section(t: String) {
    Text(t.uppercase(), color = C.accentOnDark, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Field(label: String, value: String, type: KeyboardType, secret: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = C.accent, unfocusedBorderColor = C.dark3,
            focusedLabelColor = C.accentOnDark, unfocusedLabelColor = C.onDark2,
            focusedTextColor = C.onDark, unfocusedTextColor = C.onDark, cursorColor = C.accent,
        ),
    )
}
