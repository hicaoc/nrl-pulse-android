package com.nrlptt.pttapp.network

class NetworkSwitchCoordinator(
    private val onOffline: () -> Unit,
    private val onAvailable: () -> Unit,
) {
    private var signature: String? = null
    private var available = false
    var generation = 0L
        private set

    @Synchronized fun onEvent(network: String, transports: String, isAvailable: Boolean): Long {
        val next = "$network:$transports"
        if (next == signature && available == isAvailable) return generation
        signature = next
        available = isAvailable
        generation++
        if (isAvailable) onAvailable() else onOffline()
        return generation
    }
}
