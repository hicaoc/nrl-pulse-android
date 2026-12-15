package com.nrlptt.pttapp.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

class SessionNetworkMonitor(context: Context, private val onChange: (Boolean) -> Unit) : AutoCloseable {
    private val manager: ConnectivityManager? = runCatching { context.getSystemService(ConnectivityManager::class.java) }.getOrNull()
    private val signatures = mutableMapOf<Network, String>()
    private var registered = false
    private val coordinator = NetworkSwitchCoordinator(
        onOffline = { onChange(false) },
        onAvailable = { onChange(true) },
    )
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = report(network, runCatching { manager?.getNetworkCapabilities(network) }.getOrNull(), true)
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = report(network, capabilities, true)
        override fun onLost(network: Network) {
            val signature = synchronized(signatures) { signatures.remove(network) }.orEmpty()
            val parts = signature.split(":", limit = 2)
            coordinator.onEvent(parts.firstOrNull() ?: network.toString(), parts.getOrElse(1) { "" }, false)
        }
    }

    init {
        registered = runCatching {
            manager?.registerDefaultNetworkCallback(callback)
            manager != null
        }.getOrElse {
            runCatching {
                manager?.registerNetworkCallback(NetworkRequest.Builder().build(), callback)
                manager != null
            }.getOrDefault(false)
        }
    }

    private fun report(network: Network, capabilities: NetworkCapabilities?, available: Boolean) {
        if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == false) return
        val transports = capabilities?.let { value -> (0..31).filter(value::hasTransport).joinToString(",") }.orEmpty()
        synchronized(signatures) { signatures[network] = "$network:$transports" }
        coordinator.onEvent(network.toString(), transports, available)
    }

    override fun close() {
        if (registered) runCatching { manager?.unregisterNetworkCallback(callback) }
        registered = false
    }
}
