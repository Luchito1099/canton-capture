package com.cantoncapture.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

data class StandSummary(
    val stand: Stand,
    val photos: Int,
    val videos: Int,
    val audioSegments: Int,
    val audioMs: Long,
    val marks: Int,
    val totalFiles: Int,
    val verifiedFiles: Int,
    val bytes: Long,
)

data class UploadProgress(val total: Int, val verified: Int, val pendingBytes: Long)

/**
 * Toda la escritura local pasa por aquí. Llamar desde un hilo de IO.
 * Cada operación es una transacción: un cierre forzado deja la base consistente.
 */
class Repo(private val ctx: Context) {
    private val helper = Db(ctx)
    private val db: SQLiteDatabase get() = helper.writableDatabase

    private val _changes = MutableStateFlow(0L)
    /** Sube cada vez que cambia algo; la UI lo observa para recargar. */
    val changes: StateFlow<Long> = _changes
    fun touch() { _changes.value = _changes.value + 1 }

    val mediaRoot: File get() = File(ctx.filesDir, "media").apply { mkdirs() }
    fun standDir(standId: String) = File(mediaRoot, standId).apply { mkdirs() }

    // ---------- puestos ----------

    fun today(): String = LocalDate.now(ZoneId.systemDefault()).toString()

    fun dayOf(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    fun currentStand(): Stand? =
        db.rawQuery("SELECT * FROM stand_local WHERE state='capturing' ORDER BY started_at DESC LIMIT 1", null)
            .mapAll { it.toStand() }.firstOrNull()

    fun stand(id: String): Stand? =
        db.rawQuery("SELECT * FROM stand_local WHERE id=?", arrayOf(id)).mapAll { it.toStand() }.firstOrNull()

    fun openStand(tripId: String, now: Long): Stand {
        val day = dayOf(now)
        val d = db
        d.beginTransaction()
        try {
            val seq = d.rawQuery("SELECT COALESCE(MAX(seq),0)+1 FROM stand_local WHERE day=? AND trip_id=?", arrayOf(day, tripId))
                .use { it.moveToFirst(); it.getInt(0) }
            val s = Stand(UUID.randomUUID().toString(), tripId, seq, day, now, null, false, "capturing", false)
            d.insertOrThrow(
                "stand_local", null, cv(
                    "id" to s.id, "trip_id" to tripId, "seq" to seq, "day" to day,
                    "started_at" to now, "ended_at" to null, "starred" to 0, "state" to "capturing",
                )
            )
            d.setTransactionSuccessful()
            return s
        } finally {
            d.endTransaction(); touch()
        }
    }

    fun closeStand(id: String, endedAt: Long) {
        db.update("stand_local", cv("ended_at" to endedAt, "state" to "closed", "remote_synced" to 0), "id=?", arrayOf(id))
        touch()
    }

    /**
     * Deshacer "Siguiente puesto": todo lo capturado en el puesto nuevo vuelve al anterior
     * (con su desfase recalculado), el puesto nuevo se borra y el anterior sigue abierto.
     */
    fun undoNext(prevId: String, newId: String) {
        val prev = stand(prevId) ?: return
        val new = stand(newId) ?: return
        val shift = new.startedAt - prev.startedAt
        val d = db
        d.beginTransaction()
        try {
            var nextIdx = nextSegmentIdx(prevId)
            val newMedia = d.rawQuery("SELECT * FROM media_local WHERE stand_id=? ORDER BY captured_at", arrayOf(newId)).mapAll { it.toMedia() }
            for (m in newMedia) {
                val vals = cv("stand_id" to prevId, "offset_ms" to (m.offsetMs + shift))
                if (m.kind == "audio") vals.put("segment_idx", nextIdx++)
                d.update("media_local", vals, "id=?", arrayOf(m.id))
            }
            d.execSQL("UPDATE mark_local SET stand_id=?, offset_ms=offset_ms+? WHERE stand_id=?", arrayOf<Any>(prevId, shift, newId))
            if (new.starred) d.update("stand_local", cv("starred" to 1), "id=?", arrayOf(prevId))
            d.delete("stand_local", "id=?", arrayOf(newId))
            d.update("stand_local", cv("ended_at" to null, "state" to "capturing", "remote_synced" to 0), "id=?", arrayOf(prevId))
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction(); touch()
        }
    }

    fun standsOfDay(day: String): List<StandSummary> {
        val stands = db.rawQuery("SELECT * FROM stand_local WHERE day=? ORDER BY seq DESC", arrayOf(day)).mapAll { it.toStand() }
        return stands.map { summary(it) }
    }

    fun summary(s: Stand): StandSummary {
        val media = mediaOf(s.id)
        val marks = db.rawQuery("SELECT COUNT(*) FROM mark_local WHERE stand_id=?", arrayOf(s.id)).use { it.moveToFirst(); it.getInt(0) }
        val audio = media.filter { it.kind == "audio" }
        return StandSummary(
            stand = s,
            photos = media.count { it.kind == "photo" },
            videos = media.count { it.kind == "video" },
            audioSegments = audio.size,
            audioMs = audio.sumOf { it.durationMs ?: 0 },
            marks = marks,
            totalFiles = media.size,
            verifiedFiles = media.count { it.state == "verified" },
            bytes = media.sumOf { it.bytes },
        )
    }

    fun countStandsOfDay(day: String): Int =
        db.rawQuery("SELECT COUNT(*) FROM stand_local WHERE day=?", arrayOf(day)).use { it.moveToFirst(); it.getInt(0) }

    fun photoCount(standId: String): Int =
        db.rawQuery("SELECT COUNT(*) FROM media_local WHERE stand_id=? AND kind IN ('photo','video')", arrayOf(standId))
            .use { it.moveToFirst(); it.getInt(0) }

    // ---------- media ----------

    fun mediaOf(standId: String): List<Media> =
        db.rawQuery("SELECT * FROM media_local WHERE stand_id=? ORDER BY captured_at", arrayOf(standId)).mapAll { it.toMedia() }

    fun media(id: String): Media? =
        db.rawQuery("SELECT * FROM media_local WHERE id=?", arrayOf(id)).mapAll { it.toMedia() }.firstOrNull()

    fun nextSegmentIdx(standId: String): Int =
        db.rawQuery("SELECT COALESCE(MAX(segment_idx),-1)+1 FROM media_local WHERE stand_id=? AND kind='audio'", arrayOf(standId))
            .use { it.moveToFirst(); it.getInt(0) }

    /** Registra un archivo que se está escribiendo (audio o video). */
    fun insertRecording(
        id: String, standId: String, kind: String, capturedAt: Long, offsetMs: Long,
        segmentIdx: Int?, path: String, mime: String,
    ) {
        db.insertOrThrow(
            "media_local", null, cv(
                "id" to id, "stand_id" to standId, "kind" to kind, "captured_at" to capturedAt,
                "offset_ms" to offsetMs, "segment_idx" to segmentIdx, "local_path" to path,
                "mime" to mime, "bytes" to 0L, "state" to "recording",
            )
        )
        touch()
    }

    /** Cierra un archivo: tamaño, hash y estado ready (listo para subir). */
    fun finalizeMedia(id: String, durationMs: Long?) {
        val m = media(id) ?: return
        val f = File(m.localPath)
        if (!f.exists() || f.length() == 0L) {
            db.delete("media_local", "id=?", arrayOf(id))
            f.delete()
        } else {
            db.update(
                "media_local", cv(
                    "duration_ms" to durationMs, "bytes" to f.length(), "sha256" to sha256(f), "state" to "ready",
                ), "id=?", arrayOf(id)
            )
        }
        touch()
    }

    fun insertPhoto(id: String, standId: String, capturedAt: Long, offsetMs: Long, file: File, w: Int?, h: Int?) {
        db.insertOrThrow(
            "media_local", null, cv(
                "id" to id, "stand_id" to standId, "kind" to "photo", "captured_at" to capturedAt,
                "offset_ms" to offsetMs, "local_path" to file.absolutePath, "mime" to "image/jpeg",
                "bytes" to file.length(), "sha256" to sha256(file), "state" to "ready", "width" to w, "height" to h,
            )
        )
        touch()
    }

    /**
     * Tras un cierre forzado: todo archivo que quedó "grabando" se cierra con lo que alcanzó
     * a escribirse. El audio es AAC-ADTS, legible aunque se corte a la mitad.
     */
    fun recoverDangling() {
        val dangling = db.rawQuery("SELECT * FROM media_local WHERE state='recording'", null).mapAll { it.toMedia() }
        for (m in dangling) {
            val f = File(m.localPath)
            val dur = if (f.exists()) (f.lastModified() - m.capturedAt).coerceAtLeast(0) else null
            finalizeMedia(m.id, dur)
        }
    }

    // ---------- estrellas ----------

    fun addStar(standId: String, offsetMs: Long) {
        val d = db
        d.beginTransaction()
        try {
            d.insertOrThrow("mark_local", null, cv("id" to UUID.randomUUID().toString(), "stand_id" to standId, "kind" to "star", "offset_ms" to offsetMs))
            d.update("stand_local", cv("starred" to 1, "remote_synced" to 0), "id=?", arrayOf(standId))
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction(); touch()
        }
    }

    fun marksOf(standId: String): List<Mark> =
        db.rawQuery("SELECT * FROM mark_local WHERE stand_id=? ORDER BY offset_ms", arrayOf(standId)).mapAll { it.toMark() }

    // ---------- subida ----------

    fun uploadProgress(): UploadProgress {
        val rows = db.rawQuery("SELECT state, bytes FROM media_local WHERE state<>'recording'", null)
            .mapAll { it.getString(0) to it.getLong(1) }
        return UploadProgress(
            total = rows.size,
            verified = rows.count { it.first == "verified" },
            pendingBytes = rows.filter { it.first != "verified" }.sumOf { it.second },
        )
    }

    /** Puestos con algo pendiente, los de estrella primero. */
    fun standsToSync(): List<Stand> =
        db.rawQuery(
            """SELECT * FROM stand_local s WHERE s.state<>'synced' OR s.remote_synced=0
               OR EXISTS (SELECT 1 FROM media_local m WHERE m.stand_id=s.id AND m.state NOT IN ('verified','recording'))
               ORDER BY s.starred DESC, s.started_at""", null
        ).mapAll { it.toStand() }

    fun setStandRemoteSynced(id: String, startedAt: Long, endedAt: Long?, starred: Boolean) {
        // Solo si nada cambió mientras se enviaba.
        db.update(
            "stand_local", cv("remote_synced" to 1),
            "id=? AND started_at=? AND starred=? AND " + (if (endedAt == null) "ended_at IS NULL" else "ended_at=$endedAt"),
            arrayOf(id, startedAt.toString(), if (starred) "1" else "0"),
        )
        db.update("mark_local", cv("synced" to 1), "stand_id=?", arrayOf(id))
    }

    fun setStandState(id: String, state: String) {
        db.update("stand_local", cv("state" to state), "id=?", arrayOf(id)); touch()
    }

    fun setUpload(id: String, uploadId: String?, chunksDone: String?, state: String) {
        db.update("media_local", cv("upload_id" to uploadId, "chunks_done" to chunksDone, "state" to state), "id=?", arrayOf(id))
        touch()
    }

    // ---------- espacio ----------

    /** Bytes capturados hoy por hora de puesto, para estimar horas restantes. */
    fun bytesPerHourToday(): Long? {
        val day = today()
        val stands = db.rawQuery("SELECT * FROM stand_local WHERE day=?", arrayOf(day)).mapAll { it.toStand() }
        val now = System.currentTimeMillis()
        val ms = stands.sumOf { (it.endedAt ?: now) - it.startedAt }
        if (ms < 15 * 60_000) return null
        val bytes = db.rawQuery(
            "SELECT COALESCE(SUM(m.bytes),0) FROM media_local m JOIN stand_local s ON s.id=m.stand_id WHERE s.day=?",
            arrayOf(day)
        ).use { it.moveToFirst(); it.getLong(0) }
        return bytes * 3_600_000 / ms
    }

    companion object {
        fun sha256(f: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            f.inputStream().use { inp ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
