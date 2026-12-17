package com.nrlptt.pttapp.network

import com.nrlptt.pttapp.protocol.HomebrewConfiguration
import com.nrlptt.pttapp.protocol.HomebrewPacket
import com.nrlptt.pttapp.protocol.HomebrewProtocol
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class HomebrewConnectionState { DISCONNECTED, CONNECTING, AUTHENTICATING, CONFIGURING, CONNECTED, RECONNECTING, ERROR }

data class HomebrewServerConfiguration(
    val host: String,
    val port: Int,
    val essid: Long,
    val password: String,
    val callsign: String,
    val colorCode: Int = 1,
    val options: String = "",
    val protocol: HomebrewConfiguration = HomebrewConfiguration(essid, callsign, colorCode = colorCode),
)

sealed interface HomebrewTransportEvent {
    data object Ready : HomebrewTransportEvent
    data class Received(val data: ByteArray) : HomebrewTransportEvent
    data object Closed : HomebrewTransportEvent
    data class Failed(val reason: String) : HomebrewTransportEvent
}

interface HomebrewTransport {
    fun start(handler: (HomebrewTransportEvent) -> Unit)
    fun send(data: ByteArray): Boolean
    fun cancel()
}

fun interface HomebrewTransportFactory {
    fun create(host: String, port: Int): HomebrewTransport
}

class HomebrewClient(
    private val factory: HomebrewTransportFactory = HomebrewTransportFactory { host, port -> UdpHomebrewTransport(host, port) },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }),
    private val pingIntervalMs: Long = 5000,
    private val reconnectDelayMs: Long = 10_000,
    private val handshakeTimeoutMs: Long = 10_000,
) : AutoCloseable {
    private data class OwnedFrame(val data: ByteArray, val owner: Long)

    private val lock = Any()
    private var generation = 0L
    private var configuration: HomebrewServerConfiguration? = null
    private var transport: HomebrewTransport? = null
    private var shouldReconnect = false
    private var pingJob: Job? = null
    private var reconnectJob: Job? = null
    private var timeoutJob: Job? = null
    private var lastNetworkSignature: String? = null
    private val commands = Channel<() -> Unit>(Channel.UNLIMITED)
    private val mutableState = MutableStateFlow(HomebrewConnectionState.DISCONNECTED)
    val state = mutableState.asStateFlow()
    private val mutableLastError = MutableStateFlow<String?>(null)
    val lastError = mutableLastError.asStateFlow()
    private val receivedFrames = MutableSharedFlow<OwnedFrame>(extraBufferCapacity = 128)
    val frames: Flow<ByteArray> = receivedFrames
        .filter { frame -> isCurrent(frame.owner) && mutableState.value == HomebrewConnectionState.CONNECTED }
        .map { frame -> frame.data }
    val connectionGeneration: Long get() = synchronized(lock) { generation }

    init {
        scope.launch {
            for (command in commands) runCatching { command() }
        }
    }

    fun connect(value: HomebrewServerConfiguration) {
        invalidate(sendClose = false)
        if (value.host.isBlank()) {
            mutableLastError.value = "DMR 服务器地址不能为空"
            mutableState.value = HomebrewConnectionState.ERROR
            return
        }
        synchronized(lock) {
            configuration = value
            shouldReconnect = true
            mutableLastError.value = null
            mutableState.value = HomebrewConnectionState.CONNECTING
        }
        startAttempt()
    }

    private fun enqueue(command: () -> Unit) {
        commands.trySend(command)
    }

    private fun startAttempt() {
        val config = synchronized(lock) { if (!shouldReconnect) null else configuration } ?: return
        val created = try { factory.create(config.host, config.port) } catch (error: Throwable) {
            reconnect(error.message ?: "Unable to create UDP transport")
            return
        }
        val owner = synchronized(lock) {
            if (!shouldReconnect || configuration != config) return
            generation++
            transport = created
            mutableState.value = HomebrewConnectionState.CONNECTING
            generation
        }
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(handshakeTimeoutMs)
            if (isCurrent(owner) && mutableState.value != HomebrewConnectionState.CONNECTED) {
                reconnect(HANDSHAKE_TIMEOUT_MESSAGE, reportError = true)
            }
        }
        created.start { event -> enqueue { handle(event, owner) } }
    }

    private fun handle(event: HomebrewTransportEvent, owner: Long) {
        if (!isCurrent(owner)) return
        when (event) {
            HomebrewTransportEvent.Ready -> send(HomebrewProtocol.rptl(currentConfig()?.essid ?: return), owner)
            is HomebrewTransportEvent.Received -> try {
                process(HomebrewProtocol.parse(event.data), owner)
            } catch (error: Throwable) {
                if (mutableState.value != HomebrewConnectionState.CONNECTED) {
                    reconnect(error.message ?: "Malformed master packet")
                }
            }
            HomebrewTransportEvent.Closed -> reconnect("Master closed UDP transport")
            is HomebrewTransportEvent.Failed -> reconnect(event.reason)
        }
    }

    private fun process(packet: HomebrewPacket, owner: Long) {
        val config = currentConfig() ?: return
        when (packet) {
            is HomebrewPacket.Acknowledgement -> when (mutableState.value) {
                HomebrewConnectionState.CONNECTING -> {
                    require(packet.salt.size == 4)
                    mutableState.value = HomebrewConnectionState.AUTHENTICATING
                    send(HomebrewProtocol.rptk(config.essid, packet.salt, config.password), owner)
                }
                HomebrewConnectionState.AUTHENTICATING -> {
                    mutableState.value = HomebrewConnectionState.CONFIGURING
                    send(HomebrewProtocol.rptc(config.protocol), owner)
                }
                HomebrewConnectionState.CONFIGURING -> {
                    timeoutJob?.cancel()
                    mutableState.value = HomebrewConnectionState.CONNECTED
                    startPing(owner)
                    if (config.options.isNotBlank()) send(HomebrewProtocol.rptOptions(config.essid, config.options), owner)
                }
                else -> Unit
            }
            HomebrewPacket.Pong -> Unit
            HomebrewPacket.NegativeAcknowledgement -> {
                val message = if (mutableState.value == HomebrewConnectionState.CONFIGURING) {
                    CONFIGURATION_REJECTED_MESSAGE
                } else {
                    AUTHENTICATION_REJECTED_MESSAGE
                }
                reconnect(message, reportError = true)
            }
            HomebrewPacket.MasterClosed -> reconnect("Master closed connection")
            is HomebrewPacket.Dmrd -> if (mutableState.value == HomebrewConnectionState.CONNECTED && isCurrent(owner)) {
                receivedFrames.tryEmit(OwnedFrame(packet.data.copyOf(), owner))
            }
        }
    }

    private fun startPing(owner: Long) {
        pingJob?.cancel()
        if (pingIntervalMs <= 0) return
        pingJob = scope.launch {
            while (isActive && isCurrent(owner) && mutableState.value == HomebrewConnectionState.CONNECTED) {
                delay(pingIntervalMs)
                enqueue {
                    if (isCurrent(owner) && mutableState.value == HomebrewConnectionState.CONNECTED) {
                        send(HomebrewProtocol.rptPing(currentConfig()?.essid ?: return@enqueue), owner)
                    }
                }
            }
        }
    }

    fun sendPing() {
        val owner = synchronized(lock) {
            if (mutableState.value == HomebrewConnectionState.CONNECTED) generation else null
        } ?: return
        enqueue { send(HomebrewProtocol.rptPing(currentConfig()?.essid ?: return@enqueue), owner) }
    }

    fun sendFrame(frame: ByteArray): Boolean {
        if (frame.size != 55) return false
        val owner = synchronized(lock) {
            if (mutableState.value == HomebrewConnectionState.CONNECTED) generation else null
        } ?: return false
        val data = frame.copyOf()
        enqueue { send(data, owner) }
        return true
    }

    fun flushPendingFrames(timeoutMs: Long = 2000): Boolean {
        val flushed = CountDownLatch(1)
        val result = commands.trySend { flushed.countDown() }
        return result.isSuccess && flushed.await(timeoutMs, TimeUnit.MILLISECONDS)
    }

    private fun send(data: ByteArray, owner: Long): Boolean {
        val active = synchronized(lock) { if (generation == owner) transport else null } ?: return false
        val sent = active.send(data)
        if (!sent) enqueue { if (isCurrent(owner)) reconnect("UDP send failed") }
        return sent
    }

    private fun reconnect(reason: String, reportError: Boolean = false) {
        val active: HomebrewTransport?
        val config: HomebrewServerConfiguration
        synchronized(lock) {
            if (!shouldReconnect || configuration == null) return
            generation++
            active = transport
            transport = null
            pingJob?.cancel()
            timeoutJob?.cancel()
            mutableLastError.value = reason
            mutableState.value = if (reportError) HomebrewConnectionState.ERROR else HomebrewConnectionState.RECONNECTING
            config = configuration!!
        }
        active?.cancel()
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(reconnectDelayMs)
            if (synchronized(lock) { shouldReconnect && configuration == config }) startAttempt()
        }
    }

    fun onNetworkChanged(signature: String, available: Boolean) {
        enqueue {
            if (signature == lastNetworkSignature) return@enqueue
            val hadPreviousNetwork = lastNetworkSignature != null
            lastNetworkSignature = signature
            if (!available) {
                reconnectJob?.cancel()
                reconnectJob = null
                return@enqueue
            }
            if (!hadPreviousNetwork) return@enqueue
            val active: HomebrewTransport?
            synchronized(lock) {
                if (!shouldReconnect || configuration == null) return@enqueue
                generation++
                active = transport
                transport = null
                pingJob?.cancel()
                timeoutJob?.cancel()
                reconnectJob?.cancel()
                reconnectJob = null
                mutableState.value = HomebrewConnectionState.CONNECTING
            }
            active?.cancel()
            startAttempt()
        }
    }

    fun disconnect() {
        invalidate(sendClose = true)
        mutableLastError.value = null
        mutableState.value = HomebrewConnectionState.DISCONNECTED
    }

    private fun invalidate(sendClose: Boolean) {
        val active: HomebrewTransport?
        val config: HomebrewServerConfiguration?
        val wasConnected: Boolean
        synchronized(lock) {
            shouldReconnect = false
            generation++
            active = transport
            config = configuration
            wasConnected = mutableState.value == HomebrewConnectionState.CONNECTED
            transport = null
            configuration = null
            pingJob?.cancel()
            reconnectJob?.cancel()
            timeoutJob?.cancel()
        }
        if (sendClose && config != null && active != null && wasConnected) {
            runCatching { active.send(HomebrewProtocol.rptClose(config.essid)) }
        }
        active?.cancel()
    }

    private fun isCurrent(owner: Long) = synchronized(lock) { shouldReconnect && generation == owner && transport != null }
    private fun currentConfig() = synchronized(lock) { configuration }

    override fun close() {
        disconnect()
        commands.close()
        scope.cancel()
    }

    companion object {
        const val DEFAULT_PING_INTERVAL_MS = 5000L
        const val DEFAULT_RECONNECT_DELAY_MS = 10_000L
        const val DEFAULT_HANDSHAKE_TIMEOUT_MS = 10_000L
        const val HANDSHAKE_TIMEOUT_MESSAGE = "连接 DMR 服务器超时，请检查服务器地址或网络"
        const val AUTHENTICATION_REJECTED_MESSAGE = "服务器拒绝连接，请检查 DMR ID、ESSID 或热点密码"
        const val CONFIGURATION_REJECTED_MESSAGE = "服务器拒绝配置参数（RPTC），请检查呼号、DMR ID 或频率配置"
    }
}

private class UdpHomebrewTransport(private val remoteHost: String, private val remotePort: Int) : HomebrewTransport {
    @Volatile private var socket: DatagramSocket? = null
    @Volatile private var running = true
    private var worker: Thread? = null

    override fun start(handler: (HomebrewTransportEvent) -> Unit) {
        worker = thread(isDaemon = true, name = "homebrew-udp") {
            val activeSocket = try {
                require(remotePort in 1..65535) { "Invalid DMR port: $remotePort" }
                DatagramSocket().apply {
                    soTimeout = 1000
                    connect(InetAddress.getByName(remoteHost), remotePort)
                }
            } catch (error: Throwable) {
                if (running) handler(HomebrewTransportEvent.Failed(error.message ?: error.javaClass.simpleName))
                return@thread
            }
            if (!running) {
                runCatching { activeSocket.close() }
                return@thread
            }
            socket = activeSocket
            handler(HomebrewTransportEvent.Ready)
            val buffer = ByteArray(65_507)
            while (running) {
                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    activeSocket.receive(packet)
                    handler(HomebrewTransportEvent.Received(packet.data.copyOf(packet.length)))
                } catch (_: java.net.SocketTimeoutException) {
                } catch (error: Throwable) {
                    if (running) handler(HomebrewTransportEvent.Failed(error.message ?: "UDP failure"))
                    break
                }
            }
            runCatching { activeSocket.close() }
        }
    }

    override fun send(data: ByteArray): Boolean {
        val activeSocket = socket ?: return false
        val isMainThread = runCatching { android.os.Looper.getMainLooper()?.thread === Thread.currentThread() }.getOrDefault(false)
        return if (isMainThread) {
            val copy = data.copyOf()
            thread(isDaemon = true, name = "homebrew-udp-tx") {
                runCatching { activeSocket.send(DatagramPacket(copy, copy.size)) }
            }
            true
        } else {
            runCatching { activeSocket.send(DatagramPacket(data, data.size)) }.isSuccess
        }
    }

    override fun cancel() {
        running = false
        val activeSocket = socket
        socket = null
        runCatching { activeSocket?.close() }
    }
}
