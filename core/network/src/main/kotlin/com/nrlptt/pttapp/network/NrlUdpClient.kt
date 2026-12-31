package com.nrlptt.pttapp.network

import com.nrlptt.pttapp.protocol.Nrl21Protocol
import com.nrlptt.pttapp.protocol.NrlPacket
import com.nrlptt.pttapp.protocol.NrlPacketType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicLong

data class UdpStats(
    val sentPackets: Long = 0,
    val sentBytes: Long = 0,
    val sentVoicePackets: Long = 0,
    val sentOpusPackets: Long = 0,
    val sendFailures: Long = 0,
    val receivedPackets: Long = 0,
    val receivedBytes: Long = 0,
    val invalidPackets: Long = 0,
    val lostPackets: Long = 0,
    val outOfOrderPackets: Long = 0,
    val lastReceivedAt: Long? = null,
)

class NrlUdpClient(
    private val socketFactory: () -> DatagramSocket = { DatagramSocket() },
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val offlineCheckMs: Long = 1000,
    private val offlineTimeoutMs: Long = 6000,
    private val heartbeatIntervalMs: Long = 2000,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleLock = Any()
    private val connectAttempt = AtomicLong(0)
    @Volatile private var socket: DatagramSocket? = null
    @Volatile private var address: InetAddress? = null
    @Volatile private var port: Int = 60050
    private var receiveJob: Job? = null
    private var heartbeatJob: Job? = null
    private var monitorJob: Job? = null
    @Volatile private var generation = 0L
    @Volatile private var sequence = 0
    @Volatile private var callsign = "N0CALL"
    @Volatile private var ssid = Nrl21Protocol.DEFAULT_SSID
    @Volatile private var latitude: Double? = null
    @Volatile private var longitude: Double? = null
    private val statsLock = Any()
    private val lastReceived = AtomicLong()
    private val lastSequences = mutableMapOf<String, Int>()
    @Volatile var stats = UdpStats()
        private set

    private val _packets = MutableSharedFlow<NrlPacket>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val packets = _packets.asSharedFlow()
    private val _connected = MutableStateFlow(false)
    val connected = _connected.asStateFlow()
    val localPort: Int get() = socket?.localPort ?: -1
    val remoteDescription: String get() = "${address?.hostAddress ?: address?.hostName ?: "未连接"}:$port"

    fun connect(host: String, port: Int, callsign: String, ssid: Int) {
        val attempt = synchronized(lifecycleLock) {
            closeLocked()
            connectAttempt.incrementAndGet()
        }
        val remote = InetAddress.getByName(host)
        synchronized(lifecycleLock) {
            // If close() or a newer connect() arrived while DNS was resolving, abort cleanly.
            if (connectAttempt.get() != attempt) return
            closeLocked()
            this.port = port
            this.callsign = callsign
            this.ssid = ssid
            synchronized(statsLock) {
                stats = UdpStats()
                lastSequences.clear()
            }
            address = remote
            val activeSocket = socketFactory().apply {
                soTimeout = 1000
                runCatching { receiveBufferSize = 262_144 }
            }
            socket = activeSocket
            val current = ++generation
            receiveJob = scope.launch { receiveLoop(activeSocket, current) }
            heartbeatJob = scope.launch {
                while (isActive && generation == current && socket === activeSocket && !activeSocket.isClosed) {
                    sendDirect(
                        activeSocket,
                        remote,
                        port,
                        Nrl21Protocol.heartbeat(this@NrlUdpClient.callsign, this@NrlUdpClient.ssid, latitude, longitude),
                        NrlPacketType.HEARTBEAT,
                    )
                    delay(heartbeatIntervalMs)
                }
            }
            monitorJob = scope.launch {
                while (isActive && generation == current && socket === activeSocket) {
                    delay(offlineCheckMs)
                    if (generation == current && _connected.value && nowMs() - lastReceived.get() > offlineTimeoutMs) {
                        _connected.value = false
                    }
                }
            }
        }
    }

    fun updateLocation(latitude: Double?, longitude: Double?) {
        this.latitude = latitude
        this.longitude = longitude
    }

    fun sendText(text: String) = send(Nrl21Protocol.text(text, callsign, ssid), NrlPacketType.TEXT)
    fun sendCom(payload: ByteArray): Boolean {
        nextSequence()
        return send(Nrl21Protocol.com(payload, sequence, callsign, ssid), NrlPacketType.COM)
    }
    fun sendVoice(payload: ByteArray) {
        nextSequence()
        send(Nrl21Protocol.voice(payload, sequence, callsign, ssid, latitude, longitude), NrlPacketType.VOICE)
    }
    fun sendOpus(payload: ByteArray) {
        nextSequence()
        send(Nrl21Protocol.opus(payload, sequence, callsign, ssid, latitude, longitude), NrlPacketType.OPUS)
    }

    @Synchronized private fun nextSequence() { sequence = (sequence + 1) and 0xffff }

    private fun send(data: ByteArray, type: NrlPacketType): Boolean {
        val activeSocket = socket ?: return false
        val remote = address ?: return false
        val targetPort = port
        val isMainThread = runCatching {
            android.os.Looper.getMainLooper()?.thread === Thread.currentThread()
        }.getOrDefault(false)
        if (isMainThread) {
            scope.launch { sendDirect(activeSocket, remote, targetPort, data, type) }
            return true
        }
        return sendDirect(activeSocket, remote, targetPort, data, type)
    }

    private fun sendDirect(
        activeSocket: DatagramSocket,
        remote: InetAddress,
        targetPort: Int,
        data: ByteArray,
        type: NrlPacketType,
    ): Boolean {
        if (activeSocket.isClosed) return false
        val success = runCatching { activeSocket.send(DatagramPacket(data, data.size, remote, targetPort)) }.isSuccess
        synchronized(statsLock) {
            stats = if (success) stats.copy(
                sentPackets = stats.sentPackets + 1, sentBytes = stats.sentBytes + data.size,
                sentVoicePackets = stats.sentVoicePackets + if (type == NrlPacketType.VOICE) 1 else 0,
                sentOpusPackets = stats.sentOpusPackets + if (type == NrlPacketType.OPUS) 1 else 0,
            ) else stats.copy(sendFailures = stats.sendFailures + 1)
        }
        return success
    }

    private fun receiveLoop(activeSocket: DatagramSocket, expectedGeneration: Long) {
        val buffer = ByteArray(65_507)
        while (socket === activeSocket && generation == expectedGeneration && !activeSocket.isClosed) {
            try {
                val packet = DatagramPacket(buffer, buffer.size)
                activeSocket.receive(packet)
                if (generation != expectedGeneration || socket !== activeSocket) break
                val bytes = packet.data.copyOf(packet.length)
                val parsed = Nrl21Protocol.parse(bytes)
                if (parsed == null) {
                    synchronized(statsLock) { stats = stats.copy(invalidPackets = stats.invalidPackets + 1) }
                    continue
                }
                val timestamp = nowMs()
                lastReceived.set(timestamp)
                updateReceiveStats(parsed, bytes.size, timestamp)
                _connected.value = true
                _packets.tryEmit(parsed)
            } catch (_: java.net.SocketTimeoutException) {
            } catch (_: java.net.PortUnreachableException) {
            } catch (_: Exception) {
                if (generation != expectedGeneration || socket !== activeSocket || activeSocket.isClosed) break
                _connected.value = false
                try { Thread.sleep(200) } catch (_: InterruptedException) { break }
            }
        }
    }

    private fun updateReceiveStats(packet: NrlPacket, bytes: Int, timestamp: Long) = synchronized(statsLock) {
        var lost = 0L
        var outOfOrder = 0L
        if (packet.type in listOf(NrlPacketType.VOICE, NrlPacketType.OPUS, NrlPacketType.SERVER_VOICE)) {
            val key = "${packet.displayCallsign}-${packet.displaySsid}"
            val previous = lastSequences[key]
            if (previous != null) {
                val delta = (packet.sequence - previous) and 0xffff
                when {
                    delta == 0 -> outOfOrder = 1
                    delta < 0x8000 -> lost = (delta - 1).toLong()
                    else -> outOfOrder = 1
                }
            }
            if (previous == null || ((packet.sequence - previous) and 0xffff) in 1 until 0x8000) {
                lastSequences[key] = packet.sequence
            }
        }
        stats = stats.copy(
            receivedPackets = stats.receivedPackets + 1, receivedBytes = stats.receivedBytes + bytes,
            lostPackets = stats.lostPackets + lost, outOfOrderPackets = stats.outOfOrderPackets + outOfOrder,
            lastReceivedAt = timestamp,
        )
    }

    fun close() {
        synchronized(lifecycleLock) {
            connectAttempt.incrementAndGet()
            closeLocked()
        }
    }

    private fun closeLocked() {
        generation++
        heartbeatJob?.cancel()
        heartbeatJob = null
        receiveJob?.cancel()
        receiveJob = null
        monitorJob?.cancel()
        monitorJob = null
        val activeSocket = socket
        socket = null
        address = null
        runCatching { activeSocket?.close() }
        _connected.value = false
    }
}
