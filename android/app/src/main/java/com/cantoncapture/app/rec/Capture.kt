package com.cantoncapture.app.rec

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.cantoncapture.app.App
import com.cantoncapture.app.data.Stand
import com.cantoncapture.app.sync.SyncScheduler
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CaptureState(
    val ready: Boolean = false,
    val stand: Stand? = null,
    val recording: Boolean = false,
    val pausedAt: Long = 0,
    val error: String? = null,
)

/**
 * Orquesta el puesto en curso: grabación continua, siguiente puesto, deshacer, pausa.
 * Todo corre en el hilo único de la base, así nunca hay dos cambios a la vez.
 */
object Capture {
    const val SEGMENT_MS = 5 * 60_000L
    /** Pausa más larga que esto: al volver se pregunta "¿Mismo puesto o nuevo?". */
    const val LONG_PAUSE_MS = 10 * 60_000L

    private val app get() = App.instance
    private val _state = MutableStateFlow(CaptureState())
    val state: StateFlow<CaptureState> = _state

    private var recorder: SegmentRecorder? = null
    private var rotation: Job? = null

    private fun rec(): SegmentRecorder =
        recorder ?: SegmentRecorder(app, app.repo).also { recorder = it }

    private suspend fun <T> onDb(block: suspend () -> T): T = withContext(app.dbDispatcher) { block() }

    /** Al abrir la app (con permisos): recupera lo cortado y retoma el puesto abierto. */
    suspend fun init(ctx: Context) = onDb {
        if (_state.value.ready && recorder?.isRecording == true) return@onDb
        app.repo.recoverDangling()
        val current = app.repo.currentStand()
        val paused = app.prefs.pausedAt
        _state.value = CaptureState(ready = true, stand = current, recording = false, pausedAt = if (current != null) paused else 0)
        if (current != null && paused == 0L) startRecording(ctx, current)
        SyncScheduler.kick(app)
    }

    /** Primer puesto del día (o tras "Terminar"). */
    suspend fun startNew(ctx: Context) = onDb {
        if (app.repo.currentStand() != null) return@onDb
        val s = app.repo.openStand(app.prefs.tripId, System.currentTimeMillis())
        app.prefs.pausedAt = 0
        _state.value = _state.value.copy(stand = s, pausedAt = 0)
        startRecording(ctx, s)
    }

    /** Cierra el puesto actual y abre el siguiente sin pausa. Devuelve (anterior, nuevo) para deshacer. */
    suspend fun next(ctx: Context): Pair<String, String>? = onDb {
        val cur = app.repo.currentStand() ?: return@onDb null
        val now = System.currentTimeMillis()
        rec().stop()
        app.repo.closeStand(cur.id, now)
        val s = app.repo.openStand(app.prefs.tripId, now)
        app.prefs.pausedAt = 0
        _state.value = _state.value.copy(stand = s, pausedAt = 0)
        startRecording(ctx, s)
        SyncScheduler.kick(app)
        cur.id to s.id
    }

    suspend fun undoNext(ctx: Context, prevId: String, newId: String) = onDb {
        val wasRecording = recorder?.isRecording == true
        rec().stop()
        app.repo.undoNext(prevId, newId)
        val s = app.repo.stand(prevId) ?: return@onDb
        _state.value = _state.value.copy(stand = s)
        if (wasRecording) startRecording(ctx, s)
    }

    suspend fun star(): Boolean = onDb {
        val s = _state.value.stand ?: return@onDb false
        app.repo.addStar(s.id, System.currentTimeMillis() - s.startedAt)
        _state.value = _state.value.copy(stand = app.repo.stand(s.id))
        true
    }

    suspend fun pause(ctx: Context) = onDb {
        if (_state.value.stand == null || _state.value.pausedAt != 0L) return@onDb
        stopRecording(ctx)
        val now = System.currentTimeMillis()
        app.prefs.pausedAt = now
        _state.value = _state.value.copy(pausedAt = now)
    }

    /** Volver de la pausa. newStand=true cierra el puesto al momento de la pausa y abre otro. */
    suspend fun resume(ctx: Context, newStand: Boolean) = onDb {
        val cur = app.repo.currentStand()
        val pausedAt = app.prefs.pausedAt
        app.prefs.pausedAt = 0
        val s = if (cur == null) {
            app.repo.openStand(app.prefs.tripId, System.currentTimeMillis())
        } else if (newStand) {
            app.repo.closeStand(cur.id, if (pausedAt > 0) pausedAt else System.currentTimeMillis())
            SyncScheduler.kick(app)
            app.repo.openStand(app.prefs.tripId, System.currentTimeMillis())
        } else cur
        _state.value = _state.value.copy(stand = s, pausedAt = 0)
        startRecording(ctx, s)
    }

    /** Fin de la jornada: cierra el puesto abierto y apaga el micrófono. */
    suspend fun endDay(ctx: Context) = onDb {
        val cur = app.repo.currentStand()
        stopRecording(ctx)
        val pausedAt = app.prefs.pausedAt
        if (cur != null) app.repo.closeStand(cur.id, if (pausedAt > 0) pausedAt else System.currentTimeMillis())
        app.prefs.pausedAt = 0
        _state.value = _state.value.copy(stand = null, pausedAt = 0)
        SyncScheduler.kick(app)
    }

    // ---------- interno ----------

    private fun startRecording(ctx: Context, s: Stand) {
        ContextCompat.startForegroundService(
            ctx, Intent(ctx, RecorderService::class.java)
                .putExtra(RecorderService.EXTRA_SEQ, s.seq)
                .putExtra(RecorderService.EXTRA_STARTED_AT, s.startedAt)
        )
        try {
            rec().start(s.id, s.startedAt)
            _state.value = _state.value.copy(recording = true, error = null)
        } catch (e: Exception) {
            Log.e("Capture", "start", e)
            _state.value = _state.value.copy(recording = false, error = "No se pudo usar el micrófono: ${e.message}")
            ctx.stopService(Intent(ctx, RecorderService::class.java))
            return
        }
        rotation?.cancel()
        rotation = app.scope.launch {
            while (isActive) {
                delay(SEGMENT_MS)
                val r = recorder ?: break
                val sid = r.standId ?: break
                val stand = app.repo.stand(sid) ?: break
                if (!r.isRecording) break
                try {
                    r.start(stand.id, stand.startedAt) // start() cierra el segmento anterior
                } catch (e: Exception) {
                    _state.value = _state.value.copy(recording = false, error = "Se cortó el micrófono: ${e.message}")
                    break
                }
                SyncScheduler.kick(app)
            }
        }
    }

    private fun stopRecording(ctx: Context) {
        rotation?.cancel(); rotation = null
        recorder?.stop()
        _state.value = _state.value.copy(recording = false)
        ctx.stopService(Intent(ctx, RecorderService::class.java))
    }
}
