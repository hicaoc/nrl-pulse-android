package com.nrlptt.pttapp.model

/**
 * Pure selection policy for choosing which FMO server to highlight and automatically connect to
 * when entering FMO mode, hydrating persisted servers, or receiving APRS/probe updates.
 */
object FmoAutoConnectPolicy {
    fun isConnectableCandidate(
        server: FmoServer,
        probeStates: Map<String, FmoServerProbeStatus>,
    ): Boolean = server.uid > 0L &&
        server.fingerprint.isNotBlank() &&
        probeStates[server.id]?.kind != "untrusted"

    /**
     * Picks the UI-selected server during startup hydration or APRS directory refresh.
     *
     * When [preferCurrentOverLastConnected] is true (e.g. live APRS updates during an active
     * session), an already-chosen real server stays selected; otherwise (startup hydration)
     * [lastConnectedServerId] takes precedence over the placeholder default server.
     */
    fun selectDisplayServer(
        servers: List<FmoServer>,
        current: FmoServer,
        lastConnectedServerId: String,
        probeStates: Map<String, FmoServerProbeStatus> = emptyMap(),
        preferCurrentOverLastConnected: Boolean = false,
    ): FmoServer {
        if (servers.isEmpty()) return current
        val lastId = lastConnectedServerId.trim()
        val currentMatch = current.id.takeIf { it.isNotBlank() && it != DEFAULT_SERVER_ID }
            ?.let { id -> servers.firstOrNull { it.id == id } }
        val lastMatch = lastId.takeIf { it.isNotEmpty() }
            ?.let { id -> servers.firstOrNull { it.id == id } }
        val firstConnectable = servers.firstOrNull {
            isConnectableCandidate(it, probeStates) && probeStates[it.id]?.kind == "connectable"
        }
        return if (preferCurrentOverLastConnected) {
            currentMatch ?: lastMatch ?: firstConnectable ?: servers.first()
        } else {
            lastMatch ?: currentMatch ?: firstConnectable ?: servers.first()
        }
    }

    /**
     * Picks the server that FMO mode should automatically connect its MQTT session to:
     * 1. The last successfully connected server (as long as it has valid UID + fingerprint and
     *    is not marked `untrusted`).
     * 2. The currently selected non-default server if it has been probed `connectable`.
     * 3. The first discovered server probed `connectable`.
     */
    fun selectAutoConnectTarget(
        servers: List<FmoServer>,
        current: FmoServer,
        lastConnectedServerId: String,
        probeStates: Map<String, FmoServerProbeStatus>,
    ): FmoServer? {
        val lastId = lastConnectedServerId.trim()
        if (lastId.isNotEmpty()) {
            val lastServer = servers.firstOrNull { it.id == lastId }
                ?: current.takeIf { it.id == lastId }
            if (lastServer != null && isConnectableCandidate(lastServer, probeStates)) {
                return lastServer
            }
        }

        val currentCandidate = current.id.takeIf { it.isNotBlank() && it != DEFAULT_SERVER_ID }
            ?.let { id -> servers.firstOrNull { it.id == id } ?: current }
        if (currentCandidate != null &&
            isConnectableCandidate(currentCandidate, probeStates) &&
            probeStates[currentCandidate.id]?.kind == "connectable"
        ) {
            return currentCandidate
        }

        return servers.firstOrNull {
            isConnectableCandidate(it, probeStates) && probeStates[it.id]?.kind == "connectable"
        }
    }

    private const val DEFAULT_SERVER_ID = "default"
}
