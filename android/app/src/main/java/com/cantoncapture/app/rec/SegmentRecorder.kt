package com.cantoncapture.app.rec

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.cantoncapture.app.data.Repo
import java.io.File
import java.util.UUID

/**
 * Graba el audio del puesto en segmentos AAC-ADTS mono 16 kHz.
 * ADTS no necesita cabecera final: si la app muere a mitad de un segmento,
 * lo escrito hasta ese momento sigue siendo audio válido.
 * Usar siempre desde el mismo hilo (el de la base).
 */
class SegmentRecorder(private val ctx: Context, private val repo: Repo) {
    private var recorder: MediaRecorder? = null
    private var mediaId: String? = null
    private var startedElapsed = 0L
    var standId: String? = null; private set

    val isRecording get() = recorder != null

    fun start(standId: String, standStartedAt: Long) {
        stop()
        this.standId = standId
        val id = UUID.randomUUID().toString()
        val idx = repo.nextSegmentIdx(standId)
        val file = File(repo.standDir(standId), "audio_%03d_%s.aac".format(idx, id.take(8)))
        val now = System.currentTimeMillis()
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(16_000)
            r.setAudioEncodingBitRate(40_000)
            r.setOutputFile(file.absolutePath)
            r.prepare()
            // La fila se crea antes de empezar: si se corta, recoverDangling la cierra.
            repo.insertRecording(id, standId, "audio", now, (now - standStartedAt).coerceAtLeast(0), idx, file.absolutePath, "audio/aac")
            r.start()
            startedElapsed = SystemClock.elapsedRealtime()
            recorder = r
            mediaId = id
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo iniciar la grabación", e)
            runCatching { r.release() }
            repo.finalizeMedia(id, 0)
            this.standId = null
            throw e
        }
    }

    /** Cierra el segmento en curso (si lo hay) y lo deja listo para subir. */
    fun stop() {
        val r = recorder ?: return
        val id = mediaId
        val dur = SystemClock.elapsedRealtime() - startedElapsed
        try {
            r.stop()
        } catch (e: RuntimeException) {
            Log.w(TAG, "stop() falló; se conserva lo escrito", e)
        } finally {
            runCatching { r.release() }
            recorder = null
            mediaId = null
        }
        if (id != null) repo.finalizeMedia(id, dur)
    }

    companion object { private const val TAG = "SegmentRecorder" }
}
