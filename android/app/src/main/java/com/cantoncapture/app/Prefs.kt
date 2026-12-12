package com.cantoncapture.app

import android.content.Context
import android.provider.Settings
import java.util.UUID

/** Ajustes simples. El token se guarda solo en el teléfono, nunca en el repo. */
class Prefs(private val ctx: Context) {
    private val sp = ctx.getSharedPreferences("canton", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = sp.getString("server_url", "") ?: ""
        set(v) = sp.edit().putString("server_url", v.trim().trimEnd('/')).apply()

    var token: String
        get() = sp.getString("token", "") ?: ""
        set(v) = sp.edit().putString("token", v.trim()).apply()

    var tripName: String
        get() = sp.getString("trip_name", "Cantón") ?: "Cantón"
        set(v) = sp.edit().putString("trip_name", v.trim()).apply()

    val tripId: String
        get() = sp.getString("trip_id", null) ?: UUID.randomUUID().toString().also {
            sp.edit().putString("trip_id", it).apply()
        }

    fun newTrip(name: String) {
        sp.edit().putString("trip_id", UUID.randomUUID().toString()).putString("trip_name", name.trim()).apply()
    }

    /** Video también con datos móviles (por defecto solo wifi). */
    var uploadAllOnMobile: Boolean
        get() = sp.getBoolean("upload_all_mobile", false)
        set(v) = sp.edit().putBoolean("upload_all_mobile", v).apply()

    /** Momento en que se pausó la grabación; 0 si no está en pausa. Sobrevive a cierres. */
    var pausedAt: Long
        get() = sp.getLong("paused_at", 0)
        set(v) = sp.edit().putLong("paused_at", v).commit().let { }

    val deviceId: String
        get() = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"

    val syncConfigured: Boolean get() = serverUrl.startsWith("https://") && token.isNotEmpty()
}
