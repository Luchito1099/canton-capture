package com.cantoncapture.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.File

/**
 * Cámara trasera siempre lista: vista previa + foto a resolución completa + video 720p.
 * El video va sin audio: el micrófono ya lo está grabando el puesto, de corrido.
 * Ligada al ciclo de vida: con la pantalla apagada la cámara se libera y el audio sigue.
 */
class CameraHelper(private val ctx: Context) {
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    var ready = false; private set
    val videoSupported get() = videoCapture != null

    fun bind(owner: LifecycleOwner, view: PreviewView, onError: (String) -> Unit) {
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                val img = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setTargetRotation(view.display?.rotation ?: 0)
                    .build()
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.HD)))
                    .build()
                val vid = VideoCapture.withOutput(recorder)
                provider.unbindAll()
                try {
                    provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, img, vid)
                    videoCapture = vid
                } catch (e: Exception) {
                    // Algunos equipos no admiten las tres a la vez: se prioriza la foto.
                    Log.w(TAG, "Sin video simultáneo", e)
                    provider.unbindAll()
                    provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, img)
                    videoCapture = null
                }
                imageCapture = img
                ready = true
            } catch (e: Exception) {
                Log.e(TAG, "bind", e)
                onError("No se pudo abrir la cámara: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(ctx))
    }

    fun takePhoto(file: File, onSaved: () -> Unit, onError: (String) -> Unit) {
        val ic = imageCapture ?: return onError("La cámara aún no está lista")
        ic.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(ctx),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) = onSaved()
                override fun onError(exception: ImageCaptureException) {
                    file.delete()
                    onError("No se guardó la foto: ${exception.message}")
                }
            },
        )
    }

    /** Devuelve false si no se pudo empezar. onDone recibe la duración en ms. */
    @SuppressLint("MissingPermission")
    fun startVideo(file: File, onDone: (Long) -> Unit): Boolean {
        val vc = videoCapture ?: return false
        if (recording != null) return false
        val opts = FileOutputOptions.Builder(file).setDurationLimitMillis(60_000).build()
        recording = vc.output.prepareRecording(ctx, opts)
            .start(ContextCompat.getMainExecutor(ctx)) { ev ->
                if (ev is VideoRecordEvent.Finalize) {
                    recording = null
                    onDone(ev.recordingStats.recordedDurationNanos / 1_000_000)
                }
            }
        return true
    }

    fun stopVideo() {
        recording?.stop()
    }

    val isRecordingVideo get() = recording != null

    companion object { private const val TAG = "CameraHelper" }
}
