package com.nrlptt.pttapp.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

class HomebrewNetworkMonitor(context: Context, private val client: HomebrewClient) : AutoCloseable {
    private val manager: ConnectivityManager? = runCatching { context.getSystemService(ConnectivityManager::class.java) }.getOrNull()
    private val signatures = mutableMapOf<Network, String>()
    private var registered = false
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            report(network, runCatching { manager?.getNetworkCapabilities(network) }.getOrNull(), available = true)
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            report(network, capabilities, available = true)
        }

        override fun onLost(network: Network) {
            val signature = synchronized(signatures) { signatures.remove(network) } ?: network.toString()
            client.onNetworkChanged(signature, available = false)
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
        val transports = capabilities?.let { value ->
            (0..31).filter { value.hasTransport(it) }.joinToString(",")
        }.orEmpty()
        val signature = "$network:$transports"
        synchronized(signatures) { signatures[network] = signature }
        client.onNetworkChanged(signature, available)
    }

    override fun close() {
        if (registered) runCatching { manager?.unregisterNetworkCallback(callback) }
        registered = false
    }
}
