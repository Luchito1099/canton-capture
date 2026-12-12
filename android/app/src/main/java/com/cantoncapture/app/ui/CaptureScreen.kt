package com.cantoncapture.app.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cantoncapture.app.App
import com.cantoncapture.app.rec.Capture
import com.cantoncapture.app.sync.SyncWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun CaptureScreen(activity: MainActivity, onOpenToday: () -> Unit) {
    val ctx = LocalContext.current
    val app = App.instance
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current
    val st by Capture.state.collectAsState()
    val changes by app.repo.changes.collectAsState()
    val net by app.net.state.collectAsState()
    val syncing by SyncWorker.running.collectAsState()

    val camera = remember { CameraHelper(ctx) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var shots by remember { mutableIntStateOf(0) }
    var todayCount by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    var statusWarn by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf<Pair<String, String>?>(null) }
    var undoSeq by remember { mutableIntStateOf(0) }
    var askSameOrNew by remember { mutableStateOf(false) }
    var videoStart by remember { mutableLongStateOf(0L) }
    var toast by remember { mutableStateOf<String?>(null) }
    val flash = remember { Animatable(0f) }

    val stand = st.stand
    val paused = st.pausedAt != 0L

    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

    // Conteos y línea de estado.
    LaunchedEffect(changes, stand?.id, net, syncing) {
        withContext(app.dbDispatcher) {
            shots = stand?.let { app.repo.photoCount(it.id) } ?: 0
            todayCount = app.repo.countStandsOfDay(app.repo.today())
            val p = app.repo.uploadProgress()
            val pending = p.total - p.verified
            val free = StatFs(ctx.filesDir.path).availableBytes
            val bph = app.repo.bytesPerHourToday() ?: (350L shl 20)
            val hours = free / bph.coerceAtLeast(1)
            val space = "%.1f GB libres · ~%d h".format(free / 1e9, hours)
            statusWarn = free < 5_000_000_000L
            val sync = when {
                !net.online -> "Sin señal · todo guardado en el teléfono"
                !app.prefs.syncConfigured -> "Todo guardado en el teléfono · servidor sin configurar"
                pending == 0 -> "Todo subido"
                syncing -> "Subiendo ${p.verified + 1} de ${p.total}"
                else -> "Faltan $pending por subir (%.0f MB)".format(p.pendingBytes / 1e6)
            }
            status = if (statusWarn) "Poco espacio: $space" else sync
        }
    }

    LaunchedEffect(undo) { if (undo != null) { delay(5000); undo = null } }
    LaunchedEffect(toast) { if (toast != null) { delay(3000); toast = null } }

    fun takePhoto() {
        val s = Capture.state.value.stand ?: run { toast = "Primero empieza un puesto"; return }
        val id = UUID.randomUUID().toString()
        val file = File(app.repo.standDir(s.id), "photo_$id.jpg")
        val capturedAt = System.currentTimeMillis()
        scope.launch { flash.snapTo(0.7f); flash.animateTo(0f, tween(220)) }
        buzz(ctx, 15)
        camera.takePhoto(file, onSaved = {
            app.scope.launch {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, o)
                // Si el puesto se deshizo entre el disparo y el guardado, va al puesto abierto.
                val target = app.repo.stand(s.id) ?: app.repo.currentStand() ?: s
                app.repo.insertPhoto(id, target.id, capturedAt, (capturedAt - target.startedAt).coerceAtLeast(0), file,
                    o.outWidth.takeIf { it > 0 }, o.outHeight.takeIf { it > 0 })
            }
        }, onError = { toast = it })
    }

    fun startVideo() {
        val s = Capture.state.value.stand ?: run { toast = "Primero empieza un puesto"; return }
        if (!camera.videoSupported) { toast = "Este teléfono no permite video junto a la foto"; return }
        val id = UUID.randomUUID().toString()
        val file = File(app.repo.standDir(s.id), "video_$id.mp4")
        val capturedAt = System.currentTimeMillis()
        app.scope.launch {
            app.repo.insertRecording(id, s.id, "video", capturedAt, (capturedAt - s.startedAt).coerceAtLeast(0), null, file.absolutePath, "video/mp4")
        }
        val ok = camera.startVideo(file) { durMs ->
            videoStart = 0
            app.scope.launch { app.repo.finalizeMedia(id, durMs) }
        }
        if (ok) { videoStart = capturedAt; buzz(ctx, 40) }
        else app.scope.launch { app.repo.finalizeMedia(id, 0) }
    }

    val tapPhoto by rememberUpdatedState(::takePhoto)
    val holdStart by rememberUpdatedState(::startVideo)

    DisposableEffect(activity) {
        activity.onVolumeShutter = { tapPhoto() }
        onDispose { activity.onVolumeShutter = null }
    }

    fun nextStand() {
        scope.launch {
            if (paused) {
                Capture.resume(ctx, newStand = true)
            } else {
                val r = Capture.next(ctx) ?: return@launch
                undo = r
                undoSeq = Capture.state.value.stand?.seq ?: 0
            }
            buzz(ctx, 60)
        }
    }

    fun togglePause() {
        scope.launch {
            if (!paused) { Capture.pause(ctx); buzz(ctx, 30) }
            else if (System.currentTimeMillis() - st.pausedAt > Capture.LONG_PAUSE_MS) askSameOrNew = true
            else { Capture.resume(ctx, newStand = false); buzz(ctx, 30) }
        }
    }

    Box(Modifier.fillMaxSize().background(C.dark)) {
        // ---- cámara a pantalla completa ----
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                PreviewView(c).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    camera.bind(lifecycle, this) { cameraError = it }
                }
            },
        )
        Box(Modifier.fillMaxSize().alpha(flash.value).background(Color.White))

        // ---- arriba ----
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(C.dark.copy(alpha = 0.92f), C.dark.copy(alpha = 0f))))
                .statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RecPill(
                    recording = st.recording, paused = paused, hasStand = stand != null,
                    elapsed = stand?.let { now - it.startedAt } ?: 0,
                    onLongPress = { if (stand != null) togglePause() },
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(C.dark2.copy(alpha = 0.85f))
                        .clickable(onClick = onOpenToday).padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text("Hoy: $todayCount puestos", color = C.onDark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(10.dp))
            if (stand != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Puesto ${stand.seq}", color = C.onDark, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                    if (stand.starred) {
                        Spacer(Modifier.width(10.dp))
                        Text("★", color = C.warningOnDark, fontSize = 26.sp)
                    }
                }
            }
            st.error?.let { Banner(it, C.error) }
            cameraError?.let { Banner(it, C.error) }
        }

        // ---- abajo ----
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(C.dark.copy(alpha = 0f), C.dark.copy(alpha = 0.95f), C.dark)))
                .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            toast?.let { Banner(it, C.dark3); Spacer(Modifier.height(8.dp)) }
            undo?.let { u ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.dark3)
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Puesto $undoSeq abierto", color = C.onDark, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        undo = null
                        scope.launch { Capture.undoNext(ctx, u.first, u.second); buzz(ctx, 30) }
                    }, modifier = Modifier.height(48.dp)) {
                        Text("Deshacer", color = C.accentOnDark, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            if (stand == null) {
                BigButton("Empezar puesto ${todayCount + 1}", C.accent, C.accentInk) {
                    scope.launch { Capture.startNew(ctx); buzz(ctx, 60) }
                }
                Spacer(Modifier.height(10.dp))
                Text(status, color = C.onDark2, fontSize = 13.sp)
                return@Column
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // contador de fotos
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$shots", color = C.onDark, fontSize = 26.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
                    Text("fotos", color = C.onDark2, fontSize = 12.sp)
                }
                // disparador: toque = foto, mantener = video
                Shutter(
                    videoMs = if (videoStart > 0) now - videoStart else -1,
                    onTap = { tapPhoto() },
                    onHoldStart = { holdStart() },
                    onHoldEnd = { camera.stopVideo() },
                )
                // estrella
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val on = stand.starred
                    Box(
                        Modifier.size(60.dp).clip(CircleShape)
                            .background(if (on) C.warningOnDark else Color.Transparent)
                            .border(2.dp, C.warningOnDark, CircleShape)
                            .clickable { scope.launch { if (Capture.star()) buzz(ctx, 25) } },
                        contentAlignment = Alignment.Center,
                    ) { Text("★", color = if (on) C.dark else C.warningOnDark, fontSize = 28.sp) }
                    Spacer(Modifier.height(4.dp))
                    Text("me interesa", color = C.onDark2, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Toca = foto · Mantén = video · También con el botón de volumen",
                color = C.onDark2, fontSize = 12.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            BigButton("Siguiente puesto", C.accent, C.accentInk, ::nextStand)
            Spacer(Modifier.height(10.dp))
            Text(status, color = if (statusWarn) C.warningOnDark else C.onDark2, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }

    if (askSameOrNew) {
        AlertDialog(
            onDismissRequest = { askSameOrNew = false },
            containerColor = C.dark2,
            title = { Text("¿Mismo puesto o nuevo?", color = C.onDark, fontWeight = FontWeight.Bold) },
            text = { Text("Estuviste en pausa ${(now - st.pausedAt) / 60_000} min.", color = C.onDark2) },
            confirmButton = {
                TextButton(onClick = { askSameOrNew = false; scope.launch { Capture.resume(ctx, newStand = true); buzz(ctx, 60) } },
                    modifier = Modifier.height(48.dp)) { Text("Puesto nuevo", color = C.accentOnDark, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { askSameOrNew = false; scope.launch { Capture.resume(ctx, newStand = false) } },
                    modifier = Modifier.height(48.dp)) { Text("Mismo puesto", color = C.onDark) }
            },
        )
    }
}

@Composable
private fun RecPill(recording: Boolean, paused: Boolean, hasStand: Boolean, elapsed: Long, onLongPress: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "rec")
    val a by pulse.animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    val longPress by rememberUpdatedState(onLongPress)
    val label = when {
        !hasStand -> "Sin grabar"
        paused -> "En pausa · mantén para seguir"
        recording -> "Grabando"
        else -> "Micrófono detenido"
    }
    Row(
        Modifier.clip(RoundedCornerShape(24.dp)).background(C.dark2.copy(alpha = 0.85f))
            .pointerInput(Unit) { detectTapGestures(onLongPress = { longPress() }) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(10.dp).clip(CircleShape)
                .background(if (recording) C.error.copy(alpha = a) else if (paused) C.warningOnDark else C.onDark2)
        )
        Spacer(Modifier.width(8.dp))
        Text(label, color = C.onDark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        if (hasStand && !paused) {
            Spacer(Modifier.width(8.dp))
            Text(fmt(elapsed), color = C.onDark, fontSize = 14.sp, fontFamily = Mono)
        }
    }
}

@Composable
private fun Shutter(videoMs: Long, onTap: () -> Unit, onHoldStart: () -> Unit, onHoldEnd: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val start by rememberUpdatedState(onHoldStart)
    val end by rememberUpdatedState(onHoldEnd)
    val rec = videoMs >= 0
    Box(contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(88.dp).clip(CircleShape).border(5.dp, if (rec) C.error else Color.White, CircleShape)
                .padding(9.dp).clip(CircleShape).background(if (rec) C.error else Color.White)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        val t0 = System.currentTimeMillis()
                        val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
                        val held = System.currentTimeMillis() - t0 >= viewConfiguration.longPressTimeoutMillis
                        if (!held) {
                            if (up != null) tap()
                        } else {
                            start()
                            waitForUpOrCancellation()
                            end()
                        }
                    }
                }
        )
        if (rec) Text(fmt(videoMs), color = Color.White, fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BigButton(text: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(16.dp)).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = fg, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold) }
}

@Composable
private fun Banner(text: String, bg: Color) {
    Box(
        Modifier.padding(top = 8.dp).widthIn(max = 520.dp).clip(RoundedCornerShape(10.dp)).background(bg)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) { Text(text, color = Color.White, fontSize = 13.sp) }
}

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

fun buzz(ctx: Context, ms: Long) {
    val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31)
        ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)
    v?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
}
