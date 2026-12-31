package com.nrlptt.pttapp.network

import com.nrlptt.pttapp.protocol.NrlPacket
import com.nrlptt.pttapp.protocol.NrlPacketType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class NrlConnectionState { DISCONNECTED, CONNECTING, CONNECTED, ERROR }
class NrlTxToken internal constructor(val generation: Long, val id: Long)
data class NrlSessionState(
    val connection: NrlConnectionState = NrlConnectionState.DISCONNECTED,
    val activeSpeaker: String? = null,
    val isTransmitting: Boolean = false,
    val stats: UdpStats = UdpStats(),
)

class NrlSession(
    private val udp: NrlUdpClient = NrlUdpClient(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val speakerTimeoutMs: Long = 700,
) : AutoCloseable {
    private val lock = Any()
    private var generation = 0L
    private var nextToken = 0L
    private var token: NrlTxToken? = null
    private var activeEndpoint: Quadruple? = null

    private data class Quadruple(val host: String, val port: Int, val callsign: String, val ssid: Int)

    fun isConnectedTo(host: String, port: Int, callsign: String, ssid: Int): Boolean = synchronized(lock) {
        val ep = activeEndpoint
        ep != null &&
            ep.host.equals(host.trim(), ignoreCase = true) &&
            ep.port == port &&
            ep.callsign.equals(callsign.trim(), ignoreCase = true) &&
            ep.ssid == ssid &&
            mutableState.value.connection in setOf(NrlConnectionState.CONNECTING, NrlConnectionState.CONNECTED)
    }
    private var speakerJob: Job? = null
    private var connectedJob: Job? = null
    private var packetsJob: Job? = null
    private var statsJob: Job? = null
    private val mutableState = MutableStateFlow(NrlSessionState())
    val state = mutableState.asStateFlow()
    private val mutableEvents = MutableSharedFlow<NrlPacket>(extraBufferCapacity = 128)
    val events = mutableEvents.asSharedFlow()
    val localPort: Int get() = udp.localPort

    fun connect(host: String, port: Int, callsign: String, ssid: Int) {
        disconnect()
        val normalizedHost = host.trim()
        val normalizedCallsign = callsign.trim()
        val current = synchronized(lock) {
            activeEndpoint = Quadruple(normalizedHost, port, normalizedCallsign, ssid)
            ++generation
        }
        mutableState.value = NrlSessionState(connection = NrlConnectionState.CONNECTING)
        connectedJob?.cancel()
        packetsJob?.cancel()
        statsJob?.cancel()
        // Subscribe to SharedFlow/StateFlow synchronously before opening the UDP socket so early
        // incoming packets cannot be dropped before packetsJob begins collecting.
        connectedJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            udp.connected.collect { connected ->
                if (synchronized(lock) { generation == current }) mutableState.value = mutableState.value.copy(
                    connection = if (connected) NrlConnectionState.CONNECTED
                    else if (mutableState.value.connection == NrlConnectionState.CONNECTED) NrlConnectionState.DISCONNECTED
                    else mutableState.value.connection,
                    stats = udp.stats,
                )
            }
        }
        packetsJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            udp.packets.collect { packet ->
                if (synchronized(lock) { generation != current }) return@collect
                mutableEvents.tryEmit(packet)
                mutableState.value = mutableState.value.copy(
                    connection = NrlConnectionState.CONNECTED,
                    activeSpeaker = if (packet.type in voiceTypes) "${packet.displayCallsign}-${packet.displaySsid}" else mutableState.value.activeSpeaker,
                    stats = udp.stats,
                )
                if (packet.type in voiceTypes) scheduleSpeakerTimeout(current, "${packet.displayCallsign}-${packet.displaySsid}")
            }
        }
        try {
            udp.connect(normalizedHost, port, normalizedCallsign, ssid)
        } catch (error: Throwable) {
            connectedJob?.cancel()
            packetsJob?.cancel()
            if (synchronized(lock) { generation == current }) {
                synchronized(lock) { activeEndpoint = null }
                mutableState.value = NrlSessionState(connection = NrlConnectionState.ERROR)
            }
            throw error
        }
        statsJob = scope.launch {
            while (synchronized(lock) { generation == current }) {
                delay(1000)
                if (synchronized(lock) { generation == current }) mutableState.value = mutableState.value.copy(stats = udp.stats)
            }
        }
    }

    suspend fun requestPtt(permission: suspend () -> Boolean): NrlTxToken? {
        val current = synchronized(lock) {
            if (mutableState.value.connection == NrlConnectionState.DISCONNECTED || token != null || !permissionReady()) null else generation
        } ?: return null
        if (!permission()) return null
        return synchronized(lock) {
            if (generation != current || token != null || mutableState.value.connection == NrlConnectionState.DISCONNECTED) return@synchronized null
            val granted = NrlTxToken(current, ++nextToken)
            token = granted
            mutableState.value = mutableState.value.copy(isTransmitting = true)
            granted
        }
    }

    fun stopPtt(owner: NrlTxToken): Boolean = synchronized(lock) {
        if (token != owner || generation != owner.generation) return@synchronized false
        token = null
        mutableState.value = mutableState.value.copy(isTransmitting = false)
        true
    }

    fun sendVoiceFrame(owner: NrlTxToken, payload: ByteArray): Boolean = synchronized(lock) {
        if (!owns(owner)) return@synchronized false
        udp.sendVoice(payload)
        true
    }

    fun sendOpusFrame(owner: NrlTxToken, payload: ByteArray): Boolean = synchronized(lock) {
        if (!owns(owner)) return@synchronized false
        udp.sendOpus(payload)
        true
    }

    fun sendText(text: String) = udp.sendText(text)
    fun sendCom(payload: ByteArray): Boolean = udp.sendCom(payload)
    fun updateLocation(latitude: Double?, longitude: Double?) = udp.updateLocation(latitude, longitude)

    fun disconnect() {
        speakerJob?.cancel()
        connectedJob?.cancel()
        packetsJob?.cancel()
        statsJob?.cancel()
        synchronized(lock) {
            generation++
            token = null
            activeEndpoint = null
            mutableState.value = NrlSessionState()
        }
        udp.close()
    }

    override fun close() {
        disconnect()
        scope.cancel()
    }

    private fun owns(owner: NrlTxToken) = token == owner && generation == owner.generation
    private fun permissionReady() = mutableState.value.connection in setOf(NrlConnectionState.CONNECTING, NrlConnectionState.CONNECTED)
    private fun scheduleSpeakerTimeout(owner: Long, speaker: String) {
        speakerJob?.cancel()
        speakerJob = scope.launch {
            delay(speakerTimeoutMs)
            if (synchronized(lock) { generation == owner } && mutableState.value.activeSpeaker == speaker) {
                mutableState.value = mutableState.value.copy(activeSpeaker = null)
            }
        }
    }

    private companion object {
        val voiceTypes = setOf(NrlPacketType.VOICE, NrlPacketType.OPUS, NrlPacketType.SERVER_VOICE)
    }
}
