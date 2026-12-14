package com.nrlptt.pttapp.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

class SessionNetworkMonitor(context: Context, private val onChange: (Boolean) -> Unit) : AutoCloseable {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val signatures = mutableMapOf<Network, String>()
    private val coordinator = NetworkSwitchCoordinator(
        onOffline = { onChange(false) },
        onAvailable = { onChange(true) },
    )
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = report(network, manager.getNetworkCapabilities(network), true)
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = report(network, capabilities, true)
        override fun onLost(network: Network) {
            val signature = synchronized(signatures) { signatures.remove(network) }.orEmpty()
            val parts = signature.split(":", limit = 2)
            coordinator.onEvent(parts.firstOrNull() ?: network.toString(), parts.getOrElse(1) { "" }, false)
        }
    }

    init { manager.registerDefaultNetworkCallback(callback) }

    private fun report(network: Network, capabilities: NetworkCapabilities?, available: Boolean) {
        if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == false) return
        val transports = capabilities?.let { value -> (0..31).filter(value::hasTransport).joinToString(",") }.orEmpty()
        synchronized(signatures) { signatures[network] = "$network:$transports" }
        coordinator.onEvent(network.toString(), transports, available)
    }

    override fun close() { runCatching { manager.unregisterNetworkCallback(callback) } }
}
