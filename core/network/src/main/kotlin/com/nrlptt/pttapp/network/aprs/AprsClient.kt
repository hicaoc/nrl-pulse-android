package com.nrlptt.pttapp.network.aprs

import com.nrlptt.pttapp.protocol.AprsLineDecoder
import com.nrlptt.pttapp.protocol.AprsMessageKind
import com.nrlptt.pttapp.protocol.AprsParser
import com.nrlptt.pttapp.security.fmo.FmoIdentity
import java.net.Socket
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class AprsChannel { READER, UPLINK }
enum class AprsConnectionState { DISCONNECTED, CONNECTING, CONNECTED, LISTEN_ONLY, VERIFIED, RECONNECTING }
data class AprsClientState(
    val reader: AprsConnectionState = AprsConnectionState.DISCONNECTED,
    val uplink: AprsConnectionState = AprsConnectionState.DISCONNECTED,
    val readerError: String? = null,
    val uplinkError: String? = null,
)

class AprsClientConfiguration(host: String, val identity: FmoIdentity, val ssid: Int? = null) {
    val host = host.trim().also { require(it.isNotEmpty()) { "Invalid APRS host" } }
    val callsign = identity.aprsCallsign(ssid)
    val passcode = com.nrlptt.pttapp.protocol.FmoProtocol.aprsPasscode(identity.callsign)
}

sealed interface AprsTransportEvent {
    data object Ready : AprsTransportEvent
    class Received(val data: ByteArray) : AprsTransportEvent
    data object Closed : AprsTransportEvent
    data class Failed(val reason: String) : AprsTransportEvent
}
interface AprsTransport {
    fun start(handler: (AprsTransportEvent) -> Unit)
    fun send(data: ByteArray): Boolean
    fun cancel()
}
fun interface AprsTransportFactory { fun create(host: String, port: Int): AprsTransport }

class TcpAprsTransport(private val host: String, private val port: Int) : AprsTransport {
    private val socket = Socket()
    @Volatile private var running = true
    override fun start(handler: (AprsTransportEvent) -> Unit) {
        thread(isDaemon = true, name = "fmo-aprs-$port") {
            try {
                val address = java.net.InetSocketAddress(host, port)
                socket.connect(address, 10_000)
                socket.tcpNoDelay = true
                handler(AprsTransportEvent.Ready)
                val input = socket.getInputStream()
                val buffer = ByteArray(8192)
                while (running) {
                    val count = input.read(buffer)
                    if (count < 0) { handler(AprsTransportEvent.Closed); break }
                    if (count > 0) handler(AprsTransportEvent.Received(buffer.copyOf(count)))
                }
            } catch (error: Throwable) { if (running) handler(AprsTransportEvent.Failed(error.message ?: "APRS failure")) }
        }
    }
    @Synchronized override fun send(data: ByteArray): Boolean = runCatching {
        socket.getOutputStream().apply { write(data); flush() }
    }.isSuccess
    override fun cancel() { running = false; runCatching { socket.close() } }
}

class AprsClient(
    private val configuration: AprsClientConfiguration,
    private val factory: AprsTransportFactory = AprsTransportFactory(::TcpAprsTransport),
    private val reconnectDelaysMs: List<Long> = listOf(1000, 2000, 4000, 8000, 16000, 30000, 60000),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }),
    maxDevicesPerType: Int = DEFAULT_MAX_DEVICES_PER_TYPE,
    initialDistanceFilter: AprsDistanceFilter = AprsDistanceFilter(),
    private val snapshotThrottleMs: Long = 0L,
) : AutoCloseable {
    private class Session(val owner: Long, val transport: AprsTransport, var decoder: AprsLineDecoder = AprsLineDecoder())
    private val lock = Any()
    private val dataLock = Any()
    private val commands = Channel<() -> Unit>(Channel.UNLIMITED)
    private var generation = 0L
    private var running = false
    private var desired = emptyList<AprsChannel>()
    private val sessions = mutableMapOf<AprsChannel, Session>()
    private val reconnectJobs = mutableMapOf<AprsChannel, Job>()
    private val attempts = mutableMapOf<AprsChannel, Int>()
    private val table = AprsTable()
    private val locations = AprsDeviceLocationStore(
        capacity = maxDevicesPerType.coerceIn(100, 10_000),
        aprsCapacity = maxDevicesPerType.coerceIn(100, 10_000),
        perNetworkIndependent = true,
    )
    private var distanceFilter = initialDistanceFilter
    private var snapshotDirty = false
    private var snapshotFlushJob: Job? = null
    private var lastSnapshotEmitMs = 0L
    private val mutableState = MutableStateFlow(AprsClientState())
    val state = mutableState.asStateFlow()
    private val mutableSnapshot = MutableStateFlow(AprsSnapshot())
    val snapshot = mutableSnapshot.asStateFlow()

    init { scope.launch { for (command in commands) runCatching { command() } } }
    private fun enqueue(command: () -> Unit) { commands.trySend(command) }

    fun connect(readOnly: Boolean = false) {
        invalidate()
        synchronized(lock) {
            running = true
            desired = if (readOnly) listOf(AprsChannel.READER) else listOf(AprsChannel.READER, AprsChannel.UPLINK)
            generation++
        }
        desired.forEach(::startSession)
    }

    private fun startSession(channel: AprsChannel) {
        val owner = synchronized(lock) {
            if (!running || channel !in desired) return
            generation++
            generation
        }
        val port = if (channel == AprsChannel.READER) 10152 else 14580
        val transport = try { factory.create(configuration.host, port) } catch (error: Throwable) {
            setState(channel, AprsConnectionState.RECONNECTING, error.message)
            return
        }
        val session = Session(owner, transport)
        synchronized(lock) { sessions[channel] = session }
        setState(channel, AprsConnectionState.CONNECTING)
        transport.start { event -> enqueue { handle(event, channel, session) } }
    }

    private fun handle(event: AprsTransportEvent, channel: AprsChannel, session: Session) {
        if (!isCurrent(channel, session)) return
        when (event) {
            AprsTransportEvent.Ready -> {
                setState(channel, AprsConnectionState.CONNECTED)
                val passcode = if (channel == AprsChannel.READER) "-1" else configuration.passcode
                session.transport.send("user ${configuration.callsign} pass $passcode vers PTTApp 1.0\r\n".toByteArray())
            }
            is AprsTransportEvent.Received -> try {
                session.decoder.append(event.data).forEach { line -> process(line, channel) }
            } catch (error: Throwable) { fail(channel, session, error.message ?: "APRS decode failure") }
            AprsTransportEvent.Closed -> fail(channel, session, "APRS 对端关闭连接")
            is AprsTransportEvent.Failed -> fail(channel, session, event.reason)
        }
    }

    private fun process(line: ByteArray, channel: AprsChannel) {
        val text = AprsParser.decodeText(line)
        if (text.startsWith("# logresp")) {
            val response = text.lowercase()
            if ("unverified" in response) setState(channel, AprsConnectionState.LISTEN_ONLY)
            else if ("verified" in response) setState(channel, AprsConnectionState.VERIFIED)
            return
        }
        if (text.startsWith("#")) return
        val message = AprsParser.parse(line) ?: return
        val serverDiscovery = message.network == com.nrlptt.pttapp.protocol.AprsNetwork.FMO &&
            message.deviceKind == com.nrlptt.pttapp.protocol.AprsDeviceKind.FMO_SERVER && !message.host.isNullOrEmpty()
        synchronized(dataLock) {
            val withinDistance = distanceFilter.allows(message.latitude, message.longitude)
            if (message.kind == AprsMessageKind.STATUS) {
                val known = table.contains(message.network, message.callsign) || locations.contains(message.network, message.callsign)
                if (!known) return
            } else if (!serverDiscovery && message.latitude != null && message.longitude != null && !withinDistance) return
            table.update(message)
            if (withinDistance) locations.update(message)
            scheduleSnapshotLocked()
        }
    }

    private fun scheduleSnapshotLocked() {
        val now = System.currentTimeMillis()
        if (snapshotThrottleMs <= 0L || now - lastSnapshotEmitMs >= snapshotThrottleMs) {
            snapshotDirty = false
            lastSnapshotEmitMs = now
            mutableSnapshot.value = table.snapshot(locations.snapshot())
            return
        }
        snapshotDirty = true
        if (snapshotFlushJob?.isActive == true) return
        val waitMs = (snapshotThrottleMs - (now - lastSnapshotEmitMs)).coerceAtLeast(50L)
        snapshotFlushJob = scope.launch {
            delay(waitMs)
            synchronized(dataLock) {
                if (snapshotDirty) {
                    snapshotDirty = false
                    lastSnapshotEmitMs = System.currentTimeMillis()
                    mutableSnapshot.value = table.snapshot(locations.snapshot())
                }
            }
        }
    }

    private fun fail(channel: AprsChannel, session: Session, reason: String) {
        if (!isCurrent(channel, session)) return
        synchronized(lock) {
            sessions.remove(channel)
            session.transport.cancel()
            attempts[channel] = (attempts[channel] ?: 0) + 1
        }
        setState(channel, AprsConnectionState.RECONNECTING, reason)
        val attempt = attempts[channel] ?: 1
        val delayMs = reconnectDelaysMs[(attempt - 1).coerceAtMost(reconnectDelaysMs.lastIndex)]
        reconnectJobs[channel] = scope.launch {
            delay(delayMs)
            synchronized(lock) {
                if (!running || channel !in desired || sessions[channel] != null) return@synchronized
                enqueue { startSession(channel) }
            }
        }
    }

    private fun setState(channel: AprsChannel, status: AprsConnectionState, error: String? = null) {
        mutableState.value = when (channel) {
            AprsChannel.READER -> state.value.copy(reader = status, readerError = error)
            AprsChannel.UPLINK -> state.value.copy(uplink = status, uplinkError = error)
        }
    }

    fun updateDistanceFilter(value: AprsDistanceFilter) {
        synchronized(dataLock) {
            distanceFilter = value
            if (value.isActive) {
                table.retain(value)
                locations.retain(value)
            }
            snapshotDirty = false
            lastSnapshotEmitMs = System.currentTimeMillis()
            mutableSnapshot.value = table.snapshot(locations.snapshot())
        }
    }

    fun updateMaxDevicesPerType(limit: Int) {
        synchronized(dataLock) {
            locations.updateCapacity(limit)
            snapshotDirty = false
            lastSnapshotEmitMs = System.currentTimeMillis()
            mutableSnapshot.value = table.snapshot(locations.snapshot())
        }
    }

    fun sendRawPacket(packet: ByteArray): Boolean {
        val session = synchronized(lock) { sessions[AprsChannel.UPLINK] } ?: return false
        if (state.value.uplink != AprsConnectionState.VERIFIED) return false
        val data = if (packet.takeLast(2).toByteArray().contentEquals(byteArrayOf(13, 10))) packet else packet + byteArrayOf(13, 10)
        return session.transport.send(data)
    }

    fun disconnect() {
        invalidate()
        mutableState.value = AprsClientState()
    }
    private fun invalidate() {
        val old = synchronized(lock) {
            running = false
            generation++
            desired = emptyList()
            reconnectJobs.values.forEach(Job::cancel)
            reconnectJobs.clear()
            sessions.values.toList().also { sessions.clear() }
        }
        old.forEach { it.transport.cancel() }
    }
    private fun isCurrent(channel: AprsChannel, session: Session) = synchronized(lock) {
        running && generation >= session.owner && sessions[channel] === session
    }
    override fun close() {
        snapshotFlushJob?.cancel()
        disconnect()
        commands.close()
        scope.cancel()
    }

    companion object {
        const val DEFAULT_MAX_DEVICES_PER_TYPE = 2000
    }
}
