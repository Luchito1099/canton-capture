package com.cantoncapture.app.rec

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.cantoncapture.app.App
import com.cantoncapture.app.R
import com.cantoncapture.app.ui.MainActivity

/**
 * Servicio en primer plano de tipo micrófono: mantiene viva la grabación con la pantalla
 * apagada o la app en segundo plano, con notificación fija. La grabación en sí la maneja
 * [Capture]; este servicio solo sostiene el proceso y la CPU.
 */
class RecorderService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CantonCapture:rec")
            .apply { setReferenceCounted(false); acquire() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val seq = intent?.getIntExtra(EXTRA_SEQ, 0) ?: 0
        val startedAt = intent?.getLongExtra(EXTRA_STARTED_AT, System.currentTimeMillis()) ?: System.currentTimeMillis()
        val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, notification(seq, startedAt), type)
        // Si el sistema mata el proceso, no se reinicia solo: al abrir la app se retoma el puesto.
        return START_NOT_STICKY
    }

    private fun notification(seq: Int, startedAt: Long): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, App.CHANNEL_REC)
            .setSmallIcon(R.drawable.ic_stat_rec)
            .setContentTitle(if (seq > 0) "Grabando · Puesto $seq" else "Grabando")
            .setContentText("Todo se guarda en el teléfono")
            .setWhen(startedAt)
            .setUsesChronometer(true)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .build()
    }

    override fun onDestroy() {
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        const val NOTIF_ID = 7
        const val EXTRA_SEQ = "seq"
        const val EXTRA_STARTED_AT = "started_at"
    }
}
