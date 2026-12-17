package com.nrlptt.pttapp.network

import com.nrlptt.pttapp.protocol.HomebrewConfiguration
import com.nrlptt.pttapp.protocol.HomebrewProtocol
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomebrewClientTest {
    private val clients = mutableListOf<HomebrewClient>()
    private val callbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After fun cleanup() {
        clients.forEach { runCatching { it.close() } }
        callbackScope.cancel()
    }

    @Test fun handshakeOrderAndOptionsOnlyConnectAfterFinalAck() {
        val factory = FakeFactory()
        val client = client(factory)
        client.connect(config(options = "TS2=2601"))
        await { factory.transports.size == 1 }
        val transport = factory.transports.single()
        transport.emit(HomebrewTransportEvent.Ready)
        await { transport.sent.size == 1 }
        assertArrayEquals(HomebrewProtocol.rptl(config().essid), transport.sent[0])
        assertEquals(HomebrewConnectionState.CONNECTING, client.state.value)
        transport.receive("RPTACK".toByteArray() + byteArrayOf(1, 2, 3, 4))
        await { transport.sent.size == 2 }
        assertEquals(HomebrewConnectionState.AUTHENTICATING, client.state.value)
        assertArrayEquals(HomebrewProtocol.rptk(config().essid, byteArrayOf(1, 2, 3, 4), "password"), transport.sent[1])
        transport.receive("RPTACK".toByteArray())
        await { transport.sent.size == 3 }
        assertEquals(HomebrewConnectionState.CONFIGURING, client.state.value)
        assertEquals(302, transport.sent[2].size)
        transport.receive("RPTACK".toByteArray())
        await { client.state.value == HomebrewConnectionState.CONNECTED && transport.sent.size == 4 }
        assertArrayEquals(HomebrewProtocol.rptOptions(config().essid, "TS2=2601"), transport.sent[3])
    }

    @Test fun pingRequiresAuthenticationAndPeriodicPongKeepsConnection() {
        val factory = FakeFactory()
        val client = client(factory, pingMs = 20)
        client.sendPing()
        assertTrue(factory.transports.isEmpty())
        val transport = connect(client, factory)
        val initial = transport.sent.size
        await { transport.sent.count { String(it, 0, minOf(7, it.size)) == "RPTPING" } >= 2 }
        transport.receive("MSTPONG".toByteArray() + byteArrayOf(1, 2, 3, 4))
        assertEquals(HomebrewConnectionState.CONNECTED, client.state.value)
        assertTrue(transport.sent.size >= initial + 2)
    }

    @Test fun manualPingCannotBypassHandshake() {
        val factory = FakeFactory()
        val client = client(factory)
        client.connect(config())
        await { factory.transports.size == 1 }
        val transport = factory.transports.single()
        transport.emit(HomebrewTransportEvent.Ready)
        await { transport.sent.size == 1 }
        client.sendPing()
        Thread.sleep(40)
        assertEquals(1, transport.sent.size)
    }

    @Test fun nakAndMasterCloseReconnectWithNewGenerationAndIgnoreStaleEvents() {
        listOf("MSTNAK", "MSTCL").forEach { tag ->
            val factory = FakeFactory()
            val client = client(factory, reconnectMs = 20)
            val old = connect(client, factory)
            val generation = client.connectionGeneration
            old.receive(tag.toByteArray() + byteArrayOf(1, 2, 3, 4))
            await { factory.transports.size == 2 }
            assertTrue(client.connectionGeneration > generation)
            assertTrue(old.cancelled)
            old.receive("RPTACK".toByteArray())
            val replacement = factory.transports.last()
            replacement.emit(HomebrewTransportEvent.Ready)
            await { replacement.sent.size == 1 }
            assertArrayEquals(HomebrewProtocol.rptl(config().essid), replacement.sent.single())
            assertEquals(HomebrewConnectionState.CONNECTING, client.state.value)
            client.disconnect()
        }
    }

    @Test fun transportFailureReconnectsAndStaleAckCannotAuthenticateReplacement() {
        val factory = FakeFactory()
        val client = client(factory, reconnectMs = 20)
        client.connect(config())
        await { factory.transports.size == 1 }
        val old = factory.transports.single()
        old.emit(HomebrewTransportEvent.Ready)
        await { old.sent.size == 1 }
        old.emit(HomebrewTransportEvent.Failed("socket failed"))
        await { factory.transports.size == 2 }
        val replacement = factory.transports.last()
        old.receive("RPTACK".toByteArray() + byteArrayOf(1, 2, 3, 4))
        replacement.emit(HomebrewTransportEvent.Ready)
        await { replacement.sent.size == 1 }
        Thread.sleep(40)
        assertEquals(HomebrewConnectionState.CONNECTING, client.state.value)
        assertEquals(1, old.sent.size)
        assertEquals(1, replacement.sent.size)
    }

    @Test fun disconnectSendsCloseStopsReconnectAndDropsFrames() {
        val factory = FakeFactory()
        val client = client(factory)
        val transport = connect(client, factory)
        client.disconnect()
        assertArrayEquals(HomebrewProtocol.rptClose(config().essid), transport.sent.last())
        assertEquals(HomebrewConnectionState.DISCONNECTED, client.state.value)
        assertFalse(client.sendFrame(ByteArray(55)))
        transport.receive("MSTNAK".toByteArray() + byteArrayOf(1, 2, 3, 4))
        Thread.sleep(40)
        assertEquals(1, factory.transports.size)
    }

    @Test fun dmrdOnlyFlowsAndSendsAfterAuthentication() {
        val factory = FakeFactory()
        val client = client(factory)
        client.connect(config())
        await { factory.transports.size == 1 }
        val transport = factory.transports.single()
        transport.emit(HomebrewTransportEvent.Ready)
        await { transport.sent.size == 1 }
        val frame = "DMRD".toByteArray() + ByteArray(51) { 0x44 }
        transport.receive(frame)
        assertFalse(client.sendFrame(frame))
        finishHandshake(transport, client)
        val received = CopyOnWriteArrayList<ByteArray>()
        client.subscribeForTest(received)
        transport.receive(frame)
        await { received.size == 1 }
        assertTrue(client.sendFrame(frame))
        await { transport.sent.last().contentEquals(frame) }
        assertFalse(client.sendFrame(ByteArray(54)))
    }

    @Test fun reconnectPerformsSecondCompleteHandshake() {
        val factory = FakeFactory()
        val client = client(factory, reconnectMs = 20)
        val first = connect(client, factory)
        first.receive("MSTCL".toByteArray() + byteArrayOf(1, 2, 3, 4))
        await { factory.transports.size == 2 }
        val second = factory.transports.last()
        second.emit(HomebrewTransportEvent.Ready)
        await { second.sent.size == 1 }
        assertEquals(HomebrewConnectionState.CONNECTING, client.state.value)
        second.receive("RPTACK".toByteArray() + byteArrayOf(10, 11, 12, 13))
        await { second.sent.size == 2 }
        assertEquals(HomebrewConnectionState.AUTHENTICATING, client.state.value)
        assertArrayEquals(HomebrewProtocol.rptk(config().essid, byteArrayOf(10, 11, 12, 13), "password"), second.sent[1])
        second.receive("RPTACK".toByteArray())
        await { second.sent.size == 3 }
        assertEquals(HomebrewConnectionState.CONFIGURING, client.state.value)
        second.receive("RPTACK".toByteArray())
        await { client.state.value == HomebrewConnectionState.CONNECTED }
        assertEquals(3, second.sent.size)
    }

    @Test fun disconnectWhileStateCollectorIsBlockedDropsQueuedStates() {
        val factory = FakeFactory()
        val client = client(factory)
        val connectingStarted = CountDownLatch(1)
        val allowConnecting = CountDownLatch(1)
        val callbacks = CopyOnWriteArrayList<HomebrewConnectionState>()
        callbackScope.launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            client.state.drop(1).collect { status ->
                if (status == HomebrewConnectionState.CONNECTING) {
                    connectingStarted.countDown()
                    allowConnecting.await(2, TimeUnit.SECONDS)
                }
                callbacks += status
            }
        }
        client.connect(config())
        assertTrue(connectingStarted.await(2, TimeUnit.SECONDS))
        await { factory.transports.size == 1 }
        val transport = factory.transports.single()
        transport.emit(HomebrewTransportEvent.Ready)
        await { transport.sent.size == 1 }
        finishHandshake(transport, client)
        client.disconnect()
        allowConnecting.countDown()
        await { callbacks.contains(HomebrewConnectionState.DISCONNECTED) }
        Thread.sleep(50)
        assertEquals(listOf(HomebrewConnectionState.CONNECTING, HomebrewConnectionState.DISCONNECTED), callbacks)
    }

    @Test fun disconnectWhileFrameCollectorIsBlockedDropsQueuedFrame() {
        val factory = FakeFactory()
        val client = client(factory)
        val transport = connect(client, factory)
        val firstStarted = CountDownLatch(1)
        val allowFirst = CountDownLatch(1)
        val firstFinished = CountDownLatch(1)
        val frames = CopyOnWriteArrayList<ByteArray>()
        callbackScope.launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            client.frames.collect { frame ->
                frames += frame
                if (frames.size == 1) {
                    firstStarted.countDown()
                    allowFirst.await(2, TimeUnit.SECONDS)
                    firstFinished.countDown()
                }
            }
        }
        val first = "DMRD".toByteArray() + ByteArray(51) { 0x11 }
        val second = "DMRD".toByteArray() + ByteArray(51) { 0x22 }
        transport.receive(first)
        assertTrue(firstStarted.await(2, TimeUnit.SECONDS))
        transport.receive(second)
        client.disconnect()
        allowFirst.countDown()
        assertTrue(firstFinished.await(2, TimeUnit.SECONDS))
        Thread.sleep(60)
        assertEquals(1, frames.size)
        assertArrayEquals(first, frames.single())
    }

    @Test fun dmrdSendingIsOrderedAndQueuedSendsDropAfterDisconnect() {
        val factory = FakeFactory()
        val client = client(factory)
        val transport = connect(client, factory)
        val sendStarted = CountDownLatch(1)
        val allowSend = CountDownLatch(1)
        var didBlock = false
        transport.onSend = {
            val shouldBlock = synchronized(this) {
                if (didBlock) false else { didBlock = true; true }
            }
            if (shouldBlock) {
                sendStarted.countDown()
                allowSend.await(2, TimeUnit.SECONDS)
            }
        }
        val frames = (0 until 20).map { sequence ->
            "DMRD".toByteArray() + byteArrayOf(sequence.toByte()) + ByteArray(50) { sequence.toByte() }
        }
        frames.forEach { assertTrue(client.sendFrame(it)) }
        assertTrue(sendStarted.await(2, TimeUnit.SECONDS))
        client.disconnect()
        allowSend.countDown()
        Thread.sleep(80)
        val delivered = transport.sent.filter { String(it, 0, minOf(4, it.size)) == "DMRD" }
        assertEquals(1, delivered.size)
        assertArrayEquals(frames.first(), delivered.single())
    }

    @Test fun dmrdSendingIsOrderedWithoutWaitingForTransportCallback() {
        val factory = FakeFactory()
        val client = client(factory)
        val transport = connect(client, factory)
        val sendStarted = CountDownLatch(1)
        val allowSend = CountDownLatch(1)
        var didBlock = false
        transport.onSend = {
            val shouldBlock = synchronized(this) {
                if (didBlock) false else { didBlock = true; true }
            }
            if (shouldBlock) {
                sendStarted.countDown()
                allowSend.await(2, TimeUnit.SECONDS)
            }
        }
        val frames = (0 until 20).map { sequence ->
            "DMRD".toByteArray() + byteArrayOf(sequence.toByte()) + ByteArray(50) { sequence.toByte() }
        }
        frames.forEach { assertTrue(client.sendFrame(it)) }
        assertTrue(sendStarted.await(2, TimeUnit.SECONDS))
        allowSend.countDown()
        await { transport.sent.filter { String(it, 0, minOf(4, it.size)) == "DMRD" }.size == frames.size }
        val actual = transport.sent.filter { String(it, 0, minOf(4, it.size)) == "DMRD" }
        frames.indices.forEach { assertArrayEquals(frames[it], actual[it]) }
    }

    @Test fun connectingHandshakeTimeoutReportsErrorThenReconnects() {
        val factory = FakeFactory()
        val client = client(factory, reconnectMs = 50, timeoutMs = 20)
        client.connect(config())
        await { factory.transports.size == 1 }
        await { client.state.value == HomebrewConnectionState.ERROR }
        assertEquals(HomebrewClient.HANDSHAKE_TIMEOUT_MESSAGE, client.lastError.value)
        assertTrue(factory.transports.single().cancelled)
        assertEquals(1, factory.transports.size)
        await { factory.transports.size == 2 }
    }

    @Test fun authenticatingAndConfiguringHandshakeTimeout() {
        listOf(1, 2).forEach { acknowledgements ->
            val factory = FakeFactory()
            val client = client(factory, reconnectMs = 10_000, timeoutMs = 30)
            client.connect(config())
            await { factory.transports.size == 1 }
            val transport = factory.transports.single()
            transport.emit(HomebrewTransportEvent.Ready)
            await { transport.sent.size == 1 }
            repeat(acknowledgements) {
                transport.receive("RPTACK".toByteArray() + if (it == 0) byteArrayOf(1, 2, 3, 4) else ByteArray(0))
                await { transport.sent.size == it + 2 }
            }
            await { client.state.value == HomebrewConnectionState.ERROR }
            assertTrue(transport.cancelled)
            client.disconnect()
        }
    }

    @Test fun finalAckCancelsHandshakeTimeout() {
        val factory = FakeFactory()
        val client = client(factory, timeoutMs = 30)
        val transport = connect(client, factory)
        Thread.sleep(70)
        assertEquals(HomebrewConnectionState.CONNECTED, client.state.value)
        assertFalse(transport.cancelled)
        assertNull(client.lastError.value)
    }

    @Test fun replacedHandshakeTimerCannotAffectNewGeneration() {
        val factory = FakeFactory()
        val client = client(factory, reconnectMs = 10_000, timeoutMs = 60)
        client.connect(config())
        await { factory.transports.size == 1 }
        val old = factory.transports.single()
        client.connect(config())
        await { factory.transports.size == 2 }
        assertTrue(old.cancelled)
        val replacement = factory.transports.last()
        replacement.emit(HomebrewTransportEvent.Ready)
        await { replacement.sent.size == 1 }
        finishHandshake(replacement, client)
        Thread.sleep(100)
        assertEquals(HomebrewConnectionState.CONNECTED, client.state.value)
        assertFalse(replacement.cancelled)
        assertEquals(2, factory.transports.size)
    }

    @Test fun disconnectDuringHandshakeCancelsTimeoutAndReconnect() {
        val factory = FakeFactory()
        val client = client(factory, reconnectMs = 10, timeoutMs = 30)
        client.connect(config())
        await { factory.transports.size == 1 }
        client.disconnect()
        Thread.sleep(70)
        assertEquals(HomebrewConnectionState.DISCONNECTED, client.state.value)
        assertTrue(factory.transports.single().cancelled)
        assertEquals(1, factory.transports.size)
    }

    @Test fun nakDuringHandshakeReportsAuthenticationErrorAndCancelsTimeout() {
        val factory = FakeFactory()
        val client = client(factory, reconnectMs = 100, timeoutMs = 30)
        client.connect(config())
        await { factory.transports.size == 1 }
        val transport = factory.transports.single()
        transport.receive("MSTNAK".toByteArray() + byteArrayOf(1, 2, 3, 4))
        await { client.state.value == HomebrewConnectionState.ERROR }
        assertEquals(HomebrewClient.AUTHENTICATION_REJECTED_MESSAGE, client.lastError.value)
        Thread.sleep(60)
        assertEquals(HomebrewConnectionState.ERROR, client.state.value)
        assertTrue(transport.cancelled)
    }

    @Test fun nakDuringConfiguringReportsConfigurationError() {
        val factory = FakeFactory()
        val client = client(factory, reconnectMs = 100, timeoutMs = 1000)
        client.connect(config())
        await { factory.transports.size == 1 }
        val transport = factory.transports.single()
        transport.emit(HomebrewTransportEvent.Ready)
        await { transport.sent.size == 1 }
        transport.receive("RPTACK".toByteArray() + byteArrayOf(1, 2, 3, 4))
        await { transport.sent.size == 2 }
        transport.receive("RPTACK".toByteArray())
        await { client.state.value == HomebrewConnectionState.CONFIGURING && transport.sent.size == 3 }
        transport.receive("MSTNAK".toByteArray() + byteArrayOf(1, 2, 3, 4))
        await { client.state.value == HomebrewConnectionState.ERROR }
        assertEquals(HomebrewClient.CONFIGURATION_REJECTED_MESSAGE, client.lastError.value)
        assertTrue(transport.cancelled)
    }

    @Test fun emptyHostFailsWithoutCreatingTransport() {
        val factory = FakeFactory()
        val client = client(factory)
        client.connect(config().copy(host = "  "))
        assertEquals(HomebrewConnectionState.ERROR, client.state.value)
        assertTrue(factory.transports.isEmpty())
        assertFalse(client.lastError.value.isNullOrBlank())
    }

    @Test fun satisfiedNetworkChangeRestartsAndIgnoresDuplicateCallbacks() {
        val factory = FakeFactory()
        val client = client(factory, reconnectMs = 10_000)
        val first = connect(client, factory)
        client.onNetworkChanged("wifi:1", available = true)
        Thread.sleep(30)
        assertEquals(1, factory.transports.size)
        client.onNetworkChanged("cell:2", available = true)
        await { factory.transports.size == 2 }
        assertTrue(first.cancelled)
        assertEquals(HomebrewConnectionState.CONNECTING, client.state.value)
        val second = factory.transports.last()
        second.emit(HomebrewTransportEvent.Ready)
        await { second.sent.size == 1 }
        finishHandshake(second, client)
        assertEquals(HomebrewConnectionState.CONNECTED, client.state.value)
        client.onNetworkChanged("cell:2", available = true)
        Thread.sleep(30)
        assertEquals(2, factory.transports.size)
    }

    @Test fun unknownPacketWhileConnectedDoesNotDisconnectSession() {
        val factory = FakeFactory()
        val client = client(factory, reconnectMs = 20)
        val received = CopyOnWriteArrayList<ByteArray>()
        client.subscribeForTest(received)
        val transport = connect(client, factory)

        transport.receive("RPTSBKN".toByteArray() + byteArrayOf(1, 2, 3, 4))
        val frame = "DMRD".toByteArray() + ByteArray(51) { 0x44 }
        transport.receive(frame)

        await { received.size == 1 }
        assertEquals(HomebrewConnectionState.CONNECTED, client.state.value)
        assertEquals(1, factory.transports.size)
    }

    private fun HomebrewClient.subscribeForTest(target: MutableList<ByteArray>) {
        callbackScope.launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            frames.collect { target += it }
        }
    }

    private fun client(factory: FakeFactory, pingMs: Long = 5000, reconnectMs: Long = 10000, timeoutMs: Long = 10000) = HomebrewClient(
        factory = factory, pingIntervalMs = pingMs, reconnectDelayMs = reconnectMs, handshakeTimeoutMs = timeoutMs,
    ).also(clients::add)

    private fun connect(client: HomebrewClient, factory: FakeFactory): FakeTransport {
        client.connect(config())
        await { factory.transports.size == 1 }
        return factory.transports.single().also { transport ->
            transport.emit(HomebrewTransportEvent.Ready)
            await { transport.sent.size == 1 }
            finishHandshake(transport, client)
        }
    }

    private fun finishHandshake(transport: FakeTransport, client: HomebrewClient) {
        transport.receive("RPTACK".toByteArray() + byteArrayOf(1, 2, 3, 4))
        await { transport.sent.size >= 2 }
        transport.receive("RPTACK".toByteArray())
        await { transport.sent.size >= 3 }
        transport.receive("RPTACK".toByteArray())
        await { client.state.value == HomebrewConnectionState.CONNECTED }
    }

    private fun config(options: String = "") = HomebrewServerConfiguration(
        "unit.test", 62031, 123456789, "password", "N0CALL", options = options,
        protocol = HomebrewConfiguration(123456789, "N0CALL"),
    )

    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertTrue(condition())
    }
}

internal class FakeFactory : HomebrewTransportFactory {
    val transports = CopyOnWriteArrayList<FakeTransport>()
    override fun create(host: String, port: Int): HomebrewTransport = FakeTransport().also(transports::add)
}

internal class FakeTransport : HomebrewTransport {
    private val lock = Any()
    private var handler: ((HomebrewTransportEvent) -> Unit)? = null
    private val pending = mutableListOf<HomebrewTransportEvent>()
    val sent = CopyOnWriteArrayList<ByteArray>()
    @Volatile var cancelled = false
    @Volatile var onSend: (() -> Unit)? = null
    override fun start(handler: (HomebrewTransportEvent) -> Unit) {
        val toDeliver = synchronized(lock) {
            this.handler = handler
            pending.toList().also { pending.clear() }
        }
        toDeliver.forEach(handler)
    }
    override fun send(data: ByteArray): Boolean {
        onSend?.invoke()
        sent += data.copyOf()
        return true
    }
    override fun cancel() { cancelled = true }
    fun emit(event: HomebrewTransportEvent) {
        val target = synchronized(lock) {
            val h = handler
            if (h == null) pending += event
            h
        }
        target?.invoke(event)
    }
    fun receive(data: ByteArray) = emit(HomebrewTransportEvent.Received(data))
}

