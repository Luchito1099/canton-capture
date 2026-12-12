package com.cantoncapture.app.ui

import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cantoncapture.app.App
import com.cantoncapture.app.data.StandSummary
import com.cantoncapture.app.rec.Capture
import com.cantoncapture.app.sync.SyncScheduler
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Lista simple "Hoy": cada puesto con sus conteos, para comprobar que todo quedó. */
@Composable
fun TodayScreen(onBack: () -> Unit, onSettings: () -> Unit) {
    val app = App.instance
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val changes by app.repo.changes.collectAsState()
    val st by Capture.state.collectAsState()
    var rows by remember { mutableStateOf<List<StandSummary>>(emptyList()) }
    var free by remember { mutableLongStateOf(0L) }
    var confirmEnd by remember { mutableStateOf(false) }
    val day = remember { app.repo.today() }

    LaunchedEffect(changes) {
        withContext(app.dbDispatcher) {
            rows = app.repo.standsOfDay(day)
            free = StatFs(ctx.filesDir.path).availableBytes
        }
    }

    Column(Modifier.fillMaxSize().background(C.dark).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, modifier = Modifier.height(48.dp)) { Text("‹ Cámara", color = C.accentOnDark, fontSize = 16.sp) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onSettings, modifier = Modifier.height(48.dp)) { Text("Ajustes", color = C.onDark2, fontSize = 16.sp) }
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("Hoy", color = C.onDark, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            val photos = rows.sumOf { it.photos }
            val starred = rows.count { it.stand.starred }
            val files = rows.sumOf { it.totalFiles }
            val verified = rows.sumOf { it.verifiedFiles }
            Text(
                "${rows.size} puestos · $photos fotos · $starred con estrella · subidos $verified de $files",
                color = C.onDark2, fontSize = 14.sp,
            )
            Text(
                "%.1f GB libres en el teléfono".format(free / 1e9),
                color = if (free < 5_000_000_000L) C.warningOnDark else C.onDark2, fontSize = 13.sp,
            )
            Spacer(Modifier.height(12.dp))
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(rows, key = { it.stand.id }) { StandRow(it) }
            if (rows.isEmpty()) item {
                Text("Todavía no hay puestos hoy.", color = C.onDark2, modifier = Modifier.padding(8.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton("Subir ahora", Modifier.weight(1f)) { SyncScheduler.kick(ctx) }
            if (st.stand != null) SmallButton("Terminar el día", Modifier.weight(1f), danger = true) { confirmEnd = true }
        }
    }

    if (confirmEnd) {
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            containerColor = C.dark2,
            title = { Text("¿Terminar el día?", color = C.onDark, fontWeight = FontWeight.Bold) },
            text = { Text("Se cierra el puesto ${st.stand?.seq ?: ""} y se apaga el micrófono. Queda en cola para subir.", color = C.onDark2) },
            confirmButton = {
                TextButton(onClick = { confirmEnd = false; scope.launch { Capture.endDay(ctx) } }, modifier = Modifier.height(48.dp)) {
                    Text("Terminar", color = C.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEnd = false }, modifier = Modifier.height(48.dp)) { Text("Seguir", color = C.onDark) }
            },
        )
    }
}

@Composable
private fun StandRow(r: StandSummary) {
    val s = r.stand
    val time = SimpleDateFormat("HH:mm", Locale.getDefault())
    val dur = (s.endedAt ?: System.currentTimeMillis()) - s.startedAt
    val (stateText, stateColor) = when {
        s.state == "capturing" -> "grabando" to C.error
        r.totalFiles > 0 && r.verifiedFiles == r.totalFiles -> "subido" to C.accentOnDark
        r.verifiedFiles > 0 -> "subiendo ${r.verifiedFiles}/${r.totalFiles}" to C.warningOnDark
        else -> "en el teléfono" to C.onDark2
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.dark2).padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Puesto ${s.seq}", color = C.onDark, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (s.starred) { Spacer(Modifier.width(6.dp)); Text("★", color = C.warningOnDark, fontSize = 18.sp) }
            Spacer(Modifier.weight(1f))
            Text(stateText, color = stateColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "${time.format(Date(s.startedAt))} · ${fmt(dur)} · audio ${fmt(r.audioMs)} en ${r.audioSegments} partes",
            color = C.onDark2, fontSize = 13.sp, fontFamily = Mono,
        )
        Text(
            "${r.photos} fotos · ${r.videos} videos · ${r.marks} estrellas · %.1f MB".format(r.bytes / 1e6),
            color = C.onDark2, fontSize = 13.sp, fontFamily = Mono,
        )
    }
}

@Composable
fun SmallButton(text: String, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.height(52.dp).clip(RoundedCornerShape(12.dp))
            .background(if (danger) C.dark3 else C.accent).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (danger) Color(0xFFFF8A8B) else C.accentInk, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}
