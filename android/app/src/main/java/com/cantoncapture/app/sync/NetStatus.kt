package com.cantoncapture.app.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Net(val online: Boolean, val unmetered: Boolean)

/** Estado de la red para la línea de estado de la pantalla de captura. */
class NetStatus(ctx: Context) {
    private val cm = ctx.getSystemService(ConnectivityManager::class.java)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<Net> = _state

    init {
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { _state.value = read() }
            override fun onLost(network: Network) { _state.value = Net(false, false) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { _state.value = from(caps) }
        })
    }

    private fun read(): Net = cm.getNetworkCapabilities(cm.activeNetwork)?.let { from(it) } ?: Net(false, false)

    private fun from(c: NetworkCapabilities) = Net(
        online = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        unmetered = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
    )
}
