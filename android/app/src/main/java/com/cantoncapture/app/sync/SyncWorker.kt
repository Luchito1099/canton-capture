package com.cantoncapture.app.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.cantoncapture.app.App
import com.cantoncapture.app.BuildConfig
import com.cantoncapture.app.data.Media
import com.cantoncapture.app.data.Stand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.time.Instant

/**
 * Subida reanudable por partes. Orden: datos del puesto, audio, fotos, video
 * (video solo con wifi salvo "subir todo con datos"). Puestos con estrella primero.
 * Toda llamada es idempotente; una parte fallida no reinicia el archivo.
 * Nada se borra del teléfono: solo se marca "verified" cuando el servidor confirma el SHA-256.
 */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    private val app = App.instance
    private val repo = app.repo
    private val prefs = app.prefs

    override suspend fun doWork(): Result {
        if (!prefs.syncConfigured) return Result.success()
        val api = Api(prefs.serverUrl, prefs.token)
        _running.value = true
        return try {
            withContext(Dispatchers.IO) { runOnce(api) }
            Result.success()
        } catch (e: HttpError) {
            Log.w(TAG, "sync http", e)
            _lastError.value = e.message
            if (e.code == 401 || e.code == 403) Result.failure() else Result.retry()
        } catch (e: IOException) {
            Log.w(TAG, "sync io", e)
            _lastError.value = e.message
            Result.retry()
        } finally {
            _running.value = false
        }
    }

    private suspend fun <T> db(block: () -> T): T = withContext(app.dbDispatcher) { block() }

    private suspend fun runOnce(api: Api) {
        val stands = db { repo.standsToSync() }

        // 1. Datos de cada puesto (con sus estrellas).
        for (s in stands) if (!s.remoteSynced) putStand(api, s)

        // 2-4. Archivos por prioridad.
        val unmetered = app.net.state.value.unmetered
        for (kind in listOf("audio", "photo", "video")) {
            if (kind == "video" && !unmetered && !prefs.uploadAllOnMobile) continue
            for (s in stands) {
                val pending = db { repo.mediaOf(s.id) }.filter { it.kind == kind && it.state in UPLOADABLE }
                for (m in pending) upload(api, m)
            }
        }

        // 5. Puestos cerrados con todo verificado: avisar al servidor.
        for (s in db { repo.standsToSync() }) {
            val fresh = db { repo.stand(s.id) } ?: continue
            if (fresh.state != "closed") continue
            if (!fresh.remoteSynced) putStand(api, fresh)
            val media = db { repo.mediaOf(s.id) }
            if (media.any { it.state != "verified" }) continue
            api.json("POST", "/api/v1/stands/${s.id}/close", JSONObject().put("media_ids", JSONArray(media.map { it.id })))
            db { repo.setStandState(s.id, "synced") }
        }
        _lastError.value = null
    }

    private suspend fun putStand(api: Api, s: Stand) {
        val marks = db { repo.marksOf(s.id) }
        val body = JSONObject()
            .put("trip_id", s.tripId)
            .put("trip_name", prefs.tripName)
            .put("seq", s.seq)
            .put("day", s.day)
            .put("started_at", iso(s.startedAt))
            .put("ended_at", s.endedAt?.let { iso(it) } ?: JSONObject.NULL)
            .put("starred", s.starred)
            .put("device_id", prefs.deviceId)
            .put("app_version", BuildConfig.VERSION_NAME)
            .put("marks", JSONArray(marks.map { JSONObject().put("id", it.id).put("kind", it.kind).put("offset_ms", it.offsetMs) }))
        api.json("PUT", "/api/v1/stands/${s.id}", body)
        db { repo.setStandRemoteSynced(s.id, s.startedAt, s.endedAt, s.starred) }
    }

    private suspend fun upload(api: Api, m: Media) {
        val f = File(m.localPath)
        if (!f.exists() || m.sha256 == null) return
        val init = api.json(
            "POST", "/api/v1/uploads", JSONObject()
                .put("media_id", m.id).put("stand_id", m.standId).put("kind", m.kind)
                .put("mime", m.mime).put("bytes", m.bytes).put("sha256", m.sha256)
                .put("captured_at", iso(m.capturedAt)).put("offset_ms", m.offsetMs)
                .put("duration_ms", m.durationMs ?: JSONObject.NULL)
                .put("segment_idx", m.segmentIdx ?: JSONObject.NULL)
                .put("width", m.width ?: JSONObject.NULL).put("height", m.height ?: JSONObject.NULL)
        )
        if (init.optBoolean("verified", false)) {
            db { repo.setUpload(m.id, init.optString("upload_id", m.uploadId ?: ""), m.chunksDone, "verified") }
            return
        }
        val uploadId = init.getString("upload_id")
        val status = api.json("GET", "/api/v1/uploads/$uploadId")
        val chunkSize = status.optInt("chunk_size", init.optInt("chunk_size", DEFAULT_CHUNK))
        val done = HashSet<Int>()
        status.optJSONArray("chunks_done")?.let { a -> for (i in 0 until a.length()) done += a.getInt(i) }
        db { repo.setUpload(m.id, uploadId, done.sorted().joinToString(","), "uploading") }

        val total = ((m.bytes + chunkSize - 1) / chunkSize).toInt()
        val buf = ByteArray(chunkSize)
        RandomAccessFile(f, "r").use { raf ->
            for (n in 0 until total) {
                if (n in done) continue
                raf.seek(n.toLong() * chunkSize)
                val len = minOf(chunkSize.toLong(), m.bytes - n.toLong() * chunkSize).toInt()
                raf.readFully(buf, 0, len)
                api.binary("PUT", "/api/v1/uploads/$uploadId/chunks/$n", buf, len)
                done += n
                db { repo.setUpload(m.id, uploadId, done.sorted().joinToString(","), "uploading") }
            }
        }
        db { repo.setUpload(m.id, uploadId, done.sorted().joinToString(","), "uploaded") }
        val res = api.json("POST", "/api/v1/uploads/$uploadId/complete")
        if (res.optBoolean("verified", false)) {
            db { repo.setUpload(m.id, uploadId, done.sorted().joinToString(","), "verified") }
        } else {
            // El hash no coincidió: se vuelve a subir entero en el próximo intento.
            db { repo.setUpload(m.id, null, null, "ready") }
            throw IOException("SHA-256 no coincide en ${m.id}")
        }
    }

    private fun iso(ms: Long) = Instant.ofEpochMilli(ms).toString()

    companion object {
        private const val TAG = "SyncWorker"
        private const val DEFAULT_CHUNK = 2 * 1024 * 1024
        private val UPLOADABLE = setOf("ready", "uploading", "uploaded")
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running
        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError
    }
}
