package com.nrlptt.pttapp.model

enum class CompanionNetwork { NRL, DMR, FMO }
enum class CompanionConnection { DISCONNECTED, CONNECTING, CONNECTED, ERROR }
data class CompanionSnapshot(
    val network: CompanionNetwork = CompanionNetwork.NRL,
    val destination: String = "",
    val speaker: String = "",
    val connection: CompanionConnection = CompanionConnection.DISCONNECTED,
    val isTransmitting: Boolean = false,
    val isReceiving: Boolean = false,
    val generation: Long = 0,
    val updatedAt: Long = 0,
    val actionToken: String = "",
    val actionExpiresAt: Long = 0,
    val callsign: String = "",
    val groupLabel: String = "",
    val channelCode: String = "",
    val channelName: String = "",
) {
    val title get() = when {
        isTransmitting -> "$network · TX"
        isReceiving && speaker.isNotBlank() -> "$network · $speaker"
        destination.isNotBlank() -> "$network · $destination"
        else -> network.name
    }
    val subtitle get() = when {
        isTransmitting && isReceiving -> "Full duplex · $speaker"
        isTransmitting -> "Transmitting"
        isReceiving -> if (speaker.isBlank()) "Receiving" else "Listening to $speaker"
        else -> connection.name.lowercase().replaceFirstChar(Char::uppercase)
    }
    fun isStale(now: Long, maximumAgeMs: Long = 30_000) = now - updatedAt > maximumAgeMs
}

sealed interface CompanionAction {
    data object Talk : CompanionAction
    data object Stop : CompanionAction
    data class Join(val destination: String) : CompanionAction
}

object WidgetActionValidator {
    fun validate(snapshot: CompanionSnapshot, action: CompanionAction, token: String, generation: Long, now: Long): Boolean {
        if (token.isBlank() || token != snapshot.actionToken || generation != snapshot.generation) return false
        if (now > snapshot.actionExpiresAt || snapshot.isStale(now)) return false
        return when (action) {
            CompanionAction.Talk -> snapshot.connection == CompanionConnection.CONNECTED && !snapshot.isTransmitting
            CompanionAction.Stop -> true
            is CompanionAction.Join -> action.destination.isNotBlank() && snapshot.connection != CompanionConnection.ERROR
        }
    }
    fun shouldStopStaleTransmission(snapshot: CompanionSnapshot, generation: Long) = snapshot.isTransmitting && generation != snapshot.generation
}

class CompanionUpdateGate(private val throttleMs: Long = 250) {
    private var lastUpdate = Long.MIN_VALUE
    private var lastFingerprint = ""
    @Synchronized fun shouldUpdate(snapshot: CompanionSnapshot, now: Long): Boolean {
        val fingerprint = listOf(snapshot.network, snapshot.destination, snapshot.speaker, snapshot.connection,
            snapshot.isTransmitting, snapshot.isReceiving, snapshot.generation, snapshot.callsign, snapshot.groupLabel,
            snapshot.channelCode, snapshot.channelName).joinToString()
        if (fingerprint == lastFingerprint && now - lastUpdate < throttleMs) return false
        val urgent = snapshot.isTransmitting || snapshot.isReceiving || fingerprint != lastFingerprint
        if (lastUpdate != Long.MIN_VALUE && now - lastUpdate < throttleMs && !urgent) return false
        lastUpdate = now
        lastFingerprint = fingerprint
        return true
    }
}
