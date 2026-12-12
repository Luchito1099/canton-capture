package com.cantoncapture.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.cantoncapture.app.data.Repo
import com.cantoncapture.app.sync.NetStatus
import com.cantoncapture.app.sync.SyncScheduler
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher

class App : Application() {
    lateinit var repo: Repo; private set
    lateinit var prefs: Prefs; private set
    lateinit var net: NetStatus; private set

    /** Un solo hilo para escribir en la base: orden estricto y sin carreras. */
    val dbDispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "db").apply { priority = Thread.NORM_PRIORITY + 1 } }
        .asCoroutineDispatcher()
    val scope = CoroutineScope(SupervisorJob() + dbDispatcher)

    override fun onCreate() {
        super.onCreate()
        instance = this
        repo = Repo(this)
        prefs = Prefs(this)
        net = NetStatus(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_REC, "Grabación del puesto", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Aviso fijo mientras se graba el audio del puesto"
                setShowBadge(false)
            }
        )
        SyncScheduler.schedulePeriodic(this)
    }

    companion object {
        const val CHANNEL_REC = "recording"
        lateinit var instance: App; private set
    }
}
