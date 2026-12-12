package com.cantoncapture.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Base local. Mismo modelo que docs/schema/telefono_sqlite.sql.
 * Se usa SQLite del sistema (sin Room) para no depender de procesadores de anotaciones:
 * son tres tablas y pocas consultas.
 */
class Db(context: Context) : SQLiteOpenHelper(context, "capture.db", null, 1) {

    override fun onConfigure(db: SQLiteDatabase) {
        // WAL: escrituras atómicas y lectura concurrente; sobrevive a un cierre forzado.
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE stand_local (
                id TEXT PRIMARY KEY, trip_id TEXT, seq INTEGER, day TEXT,
                started_at INTEGER, ended_at INTEGER, starred INTEGER DEFAULT 0,
                state TEXT, remote_synced INTEGER DEFAULT 0
            )"""
        )
        db.execSQL(
            """CREATE TABLE media_local (
                id TEXT PRIMARY KEY, stand_id TEXT, kind TEXT,
                captured_at INTEGER, offset_ms INTEGER, duration_ms INTEGER, segment_idx INTEGER,
                local_path TEXT, mime TEXT, bytes INTEGER, sha256 TEXT,
                upload_id TEXT, chunks_done TEXT,
                state TEXT, width INTEGER, height INTEGER
            )"""
        )
        db.execSQL(
            """CREATE TABLE mark_local (
                id TEXT PRIMARY KEY, stand_id TEXT, kind TEXT, offset_ms INTEGER, synced INTEGER DEFAULT 0
            )"""
        )
        db.execSQL("CREATE INDEX media_stand ON media_local(stand_id)")
        db.execSQL("CREATE INDEX media_state ON media_local(state)")
        db.execSQL("CREATE INDEX stand_day ON stand_local(day, seq)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
}

data class Stand(
    val id: String,
    val tripId: String,
    val seq: Int,
    val day: String,
    val startedAt: Long,
    val endedAt: Long?,
    val starred: Boolean,
    val state: String, // capturing | closed | synced
    val remoteSynced: Boolean,
)

data class Media(
    val id: String,
    val standId: String,
    val kind: String, // audio | photo | video
    val capturedAt: Long,
    val offsetMs: Long,
    val durationMs: Long?,
    val segmentIdx: Int?,
    val localPath: String,
    val mime: String,
    val bytes: Long,
    val sha256: String?,
    val uploadId: String?,
    val chunksDone: String?,
    val state: String, // recording | ready | uploading | uploaded | verified
    val width: Int?,
    val height: Int?,
)

data class Mark(val id: String, val standId: String, val kind: String, val offsetMs: Long, val synced: Boolean)

internal fun Cursor.str(c: String): String? = getColumnIndexOrThrow(c).let { if (isNull(it)) null else getString(it) }
internal fun Cursor.lng(c: String): Long? = getColumnIndexOrThrow(c).let { if (isNull(it)) null else getLong(it) }

internal fun Cursor.toStand() = Stand(
    id = str("id")!!, tripId = str("trip_id") ?: "", seq = lng("seq")!!.toInt(), day = str("day")!!,
    startedAt = lng("started_at")!!, endedAt = lng("ended_at"), starred = (lng("starred") ?: 0) == 1L,
    state = str("state")!!, remoteSynced = (lng("remote_synced") ?: 0) == 1L,
)

internal fun Cursor.toMedia() = Media(
    id = str("id")!!, standId = str("stand_id")!!, kind = str("kind")!!,
    capturedAt = lng("captured_at")!!, offsetMs = lng("offset_ms")!!, durationMs = lng("duration_ms"),
    segmentIdx = lng("segment_idx")?.toInt(), localPath = str("local_path")!!, mime = str("mime")!!,
    bytes = lng("bytes") ?: 0, sha256 = str("sha256"), uploadId = str("upload_id"),
    chunksDone = str("chunks_done"), state = str("state")!!,
    width = lng("width")?.toInt(), height = lng("height")?.toInt(),
)

internal fun Cursor.toMark() = Mark(
    id = str("id")!!, standId = str("stand_id")!!, kind = str("kind")!!,
    offsetMs = lng("offset_ms")!!, synced = (lng("synced") ?: 0) == 1L,
)

internal fun <T> Cursor.mapAll(f: (Cursor) -> T): List<T> = use { c ->
    val out = ArrayList<T>(c.count)
    while (c.moveToNext()) out += f(c)
    out
}

internal fun cv(vararg pairs: Pair<String, Any?>) = ContentValues().apply {
    for ((k, v) in pairs) when (v) {
        null -> putNull(k)
        is String -> put(k, v)
        is Int -> put(k, v)
        is Long -> put(k, v)
        is Boolean -> put(k, if (v) 1 else 0)
        else -> put(k, v.toString())
    }
}
