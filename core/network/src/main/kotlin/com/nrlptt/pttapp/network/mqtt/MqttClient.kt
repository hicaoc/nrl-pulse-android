package com.nrlptt.pttapp.network.mqtt

import com.nrlptt.pttapp.security.fmo.FmoIdentity
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface MqttConnectionState {
    data object Disconnected : MqttConnectionState
    data object Connecting : MqttConnectionState
    data object Connected : MqttConnectionState
    data class Failed(val reason: String) : MqttConnectionState
}
data class MqttCredentials(val username: String, val password: String)
class MqttConfiguration(
    val host: String,
    val port: Int = 1883,
    tls: Boolean = false,
    val identity: FmoIdentity,
    val serverCallsign: String,
    initialRole: String? = null,
    val keepAlive: Int = 60,
    val credentials: (String) -> MqttCredentials,
) {
    val tls = if (port == 1883) false else if (port == 8883) true else tls
    val initialRole = (initialRole ?: if (identity.callsign.equals(serverCallsign, true)) "super" else "user").takeIf { it in ROLES } ?: "user"
    companion object { val ROLES = listOf("user", "super", "admin") }
}

sealed interface MqttTransportEvent {
    data object Ready : MqttTransportEvent
    class Received(val data: ByteArray) : MqttTransportEvent
    data object Closed : MqttTransportEvent
    data class Failed(val reason: String) : MqttTransportEvent
}
interface MqttTransport {
    fun start(handler: (MqttTransportEvent) -> Unit)
    fun send(data: ByteArray): Boolean
    fun cancel()
}
fun interface MqttTransportFactory { fun create(host: String, port: Int, tls: Boolean): MqttTransport }

class TcpMqttTransport(private val host: String, private val port: Int, private val tls: Boolean) : MqttTransport {
    private val socket: Socket = if (tls) SSLSocketFactory.getDefault().createSocket() else Socket()
    @Volatile private var running = true
    override fun start(handler: (MqttTransportEvent) -> Unit) {
        thread(isDaemon = true, name = "fmo-mqtt") {
            try {
                val address = java.net.InetSocketAddress(host, port)
                socket.connect(address, 10_000)
                socket.tcpNoDelay = true
                if (socket is javax.net.ssl.SSLSocket) socket.startHandshake()
                handler(MqttTransportEvent.Ready)
                val input = socket.getInputStream()
                val buffer = ByteArray(8192)
                while (running) {
                    val count = input.read(buffer)
                    if (count < 0) { handler(MqttTransportEvent.Closed); break }
                    if (count > 0) handler(MqttTransportEvent.Received(buffer.copyOf(count)))
                }
            } catch (error: Throwable) { if (running) handler(MqttTransportEvent.Failed(error.message ?: "MQTT failure")) }
        }
    }
    @Synchronized override fun send(data: ByteArray): Boolean = runCatching { socket.getOutputStream().apply { write(data); flush() } }.isSuccess
    override fun cancel() { running = false; runCatching { socket.close() } }
}

class MqttClient(
    private val factory: MqttTransportFactory = MqttTransportFactory(::TcpMqttTransport),
    private val clientSuffix: String = (0..65535).random().toString(16).uppercase().padStart(4, '0'),
    private val maxPacketSize: Int = 1048576,
    private val pingIntervalMs: Long = 30000,
    private val reconnectDelayMs: Long = 3000,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }),
) : AutoCloseable {
    private class Session(val id: Long, val role: String, val transport: MqttTransport, val connectPacket: ByteArray, var decoder: MqttPacketDecoder)
    private val lock = Any()
    private val commands = Channel<() -> Unit>(Channel.UNLIMITED)
    private var generation = 0L
    private var configuration: MqttConfiguration? = null
    private var session: Session? = null
    private var clientId = ""
    private var remainingRoles = emptyList<String>()
    private var pingJob: Job? = null
    private var reconnectJob: Job? = null
    private val mutableState = MutableStateFlow<MqttConnectionState>(MqttConnectionState.Disconnected)
    val state = mutableState.asStateFlow()
    @Volatile var currentRole: String? = null
        private set
    val connectionGeneration: Long get() = synchronized(lock) { generation }
    private val mutableRaw = MutableSharedFlow<ByteArray>(extraBufferCapacity = 128)
    val rawPayloads = mutableRaw.asSharedFlow()
    private val mutablePackets = MutableSharedFlow<Pair<String, ByteArray>>(extraBufferCapacity = 128)
    val incomingPackets = mutablePackets.asSharedFlow()

    init { scope.launch { for (command in commands) runCatching { command() } } }
    private fun enqueue(command: () -> Unit) { commands.trySend(command) }

    fun connect(config: MqttConfiguration) {
        invalidate(false)
        synchronized(lock) {
            configuration = config
            remainingRoles = MqttConfiguration.ROLES.filter { it != config.initialRole }
            clientId = clientId(config.identity.callsign, config.identity.uid, clientSuffix)
            mutableState.value = MqttConnectionState.Connecting
        }
        enqueue { startAttempt(config.initialRole) }
    }

    private fun startAttempt(role: String) {
        val config = configuration ?: return
        val credentials = try { config.credentials(role) } catch (error: Throwable) { fail(error.message ?: "MQTT credentials", reconnect = false); return }
        val transport = try { factory.create(config.host, config.port, config.tls) } catch (error: Throwable) { fail(error.message ?: "MQTT transport"); return }
        val connectPacket = try {
            MqttPacket.connect(clientId, credentials.username, credentials.password, config.keepAlive)
        } catch (error: Throwable) {
            fail(error.message ?: "MQTT packet encode failure", reconnect = false)
            return
        }
        val owner = synchronized(lock) {
            generation++
            val created = Session(generation, role, transport, connectPacket, MqttPacketDecoder(maxPacketSize))
            session = created
            mutableState.value = MqttConnectionState.Connecting
            created
        }
        transport.start { event -> enqueue { handle(event, owner) } }
    }

    private fun handle(event: MqttTransportEvent, owner: Session) {
        if (!isCurrent(owner)) return
        when (event) {
            MqttTransportEvent.Ready -> {
                if (!owner.transport.send(owner.connectPacket)) fail("MQTT CONNECT send failed")
            }
            is MqttTransportEvent.Received -> try {
                owner.decoder.append(event.data).forEach { process(it, owner) }
            } catch (error: Throwable) { fail(error.message ?: "MQTT protocol", reconnect = false) }
            MqttTransportEvent.Closed -> fail("MQTT 对端关闭连接")
            is MqttTransportEvent.Failed -> fail(event.reason)
        }
    }

    private fun process(packet: ByteArray, owner: Session) {
        when (packet[0].toInt() and 0xff) {
            0x20 -> {
                val reason = MqttPacket.connackReason(packet)
                if (reason == 0) {
                    currentRole = owner.role
                    mutableState.value = MqttConnectionState.Connected
                    startPing(owner)
                    val uid = configuration?.identity?.uid ?: return
                    owner.transport.send(MqttPacket.subscribe(1, listOf(
                        "FMO/RAW", "FMO/TELE", "FMO/SERVER_INFO", "FMO/PROFILE", "FMO/LATE/UID_V1/$uid", "FMO/QSO/UID/#",
                    )))
                } else if (reason in listOf(0x86, 0x87)) retryRole(owner) else fail("MQTT CONNACK reason $reason", reconnect = false)
            }
            0x90 -> {
                val (_, reasons) = MqttPacket.suback(packet)
                if (reasons.any { it >= 0x80 }) fail("MQTT SUBACK rejected", reconnect = false)
            }
            0x30, 0x31 -> {
                val (topic, payload) = MqttPacket.incomingPublish(packet)
                if (topic == "FMO/RAW") mutableRaw.tryEmit(payload)
                mutablePackets.tryEmit(topic to payload)
            }
            0xd0 -> Unit
            0xe0 -> Unit
        }
    }

    private fun retryRole(owner: Session) {
        val next = remainingRoles.firstOrNull()
        if (next == null) { fail("MQTT CONNACK authentication rejected", reconnect = false); return }
        remainingRoles = remainingRoles.drop(1)
        synchronized(lock) { if (session === owner) session = null }
        owner.transport.cancel()
        currentRole = null
        startAttempt(next)
    }

    private fun startPing(owner: Session) {
        pingJob?.cancel()
        if (pingIntervalMs <= 0) return
        pingJob = scope.launch {
            while (isCurrent(owner) && state.value == MqttConnectionState.Connected) {
                delay(pingIntervalMs)
                if (isCurrent(owner)) owner.transport.send(byteArrayOf(0xc0.toByte(), 0))
            }
        }
    }

    fun publish(topic: String, payload: ByteArray): Boolean {
        val owner = synchronized(lock) { session?.takeIf { state.value == MqttConnectionState.Connected } } ?: return false
        val packet = MqttPacket.publish(topic, payload)
        enqueue { if (isCurrent(owner)) owner.transport.send(packet) }
        return true
    }

    private fun fail(reason: String, reconnect: Boolean = true) {
        val old = synchronized(lock) { session.also { session = null; generation++ } }
        pingJob?.cancel()
        currentRole = null
        mutableState.value = MqttConnectionState.Failed(reason)
        old?.transport?.cancel()
        if (reconnect && configuration != null) {
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                delay(reconnectDelayMs)
                enqueue {
                    val config = synchronized(lock) { configuration } ?: return@enqueue
                    remainingRoles = MqttConfiguration.ROLES.filter { it != config.initialRole }
                    mutableState.value = MqttConnectionState.Connecting
                    startAttempt(config.initialRole)
                }
            }
        }
    }

    private fun flush() {
        val latch = CountDownLatch(1)
        if (commands.trySend { latch.countDown() }.isSuccess) latch.await(2, TimeUnit.SECONDS)
    }

    fun onNetworkChanged() {
        val config: MqttConfiguration
        val old: Session?
        synchronized(lock) {
            config = configuration ?: return
            generation++
            old = session
            session = null
        }
        pingJob?.cancel()
        reconnectJob?.cancel()
        currentRole = null
        old?.transport?.cancel()
        mutableState.value = MqttConnectionState.Connecting
        enqueue { startAttempt(config.initialRole) }
    }

    fun disconnect() {
        flush()
        invalidate(true)
        mutableState.value = MqttConnectionState.Disconnected
    }
    private fun invalidate(sendDisconnect: Boolean) {
        val old = synchronized(lock) {
            generation++
            configuration = null
            session.also { session = null }
        }
        pingJob?.cancel()
        reconnectJob?.cancel()
        currentRole = null
        if (sendDisconnect) old?.transport?.send(byteArrayOf(0xe0.toByte(), 0))
        old?.transport?.cancel()
    }
    private fun isCurrent(owner: Session) = synchronized(lock) { session === owner && generation == owner.id }

    override fun close() { disconnect(); commands.close(); scope.cancel() }

    companion object {
        fun clientId(callsign: String, uid: ULong, suffix: String) =
            "FMO-${callsign.uppercase().ifEmpty { "N0CALL" }}-$uid-${suffix.uppercase()}"
    }
}
