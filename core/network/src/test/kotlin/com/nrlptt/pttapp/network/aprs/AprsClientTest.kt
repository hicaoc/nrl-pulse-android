package com.nrlptt.pttapp.network.aprs

import com.nrlptt.pttapp.security.fmo.FmoIdentity
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AprsClientTest {
    private val clients = mutableListOf<AprsClient>()
    @After fun cleanup() { clients.forEach { it.close() } }
    @Test fun dualChannelsUseFullFeedAndVerifiedUplinkLogins() {
        val factory = FakeAprsFactory()
        val client = client(factory)
        client.connect()
        await { factory.connections.size == 2 }
        assertEquals(listOf(10152, 14580), factory.connections.map { it.port })
        factory.connections.forEach { it.emit(AprsTransportEvent.Ready) }
        await { factory.connections.all { it.sent.size == 1 } }
        assertEquals("user BG9JYT-7 pass -1 vers PTTApp 1.0\r\n", String(factory.connections[0].sent[0]))
        assertEquals("user BG9JYT-7 pass 20923 vers PTTApp 1.0\r\n", String(factory.connections[1].sent[0]))
        factory.connections[1].receive("# logresp BG9JYT-7 verified\r\n")
        await { client.state.value.uplink == AprsConnectionState.VERIFIED }
        assertTrue(factory.connections[0].sent.single().isNotEmpty())
    }
    @Test fun fragmentedPacketProducesSnapshotWithoutUplinkTraffic() {
        val factory = FakeAprsFactory()
        val client = client(factory)
        client.connect()
        await { factory.connections.size == 2 }
        factory.connections.forEach { it.emit(AprsTransportEvent.Ready) }
        val line = "BG9JYT>APFMO4:FMO-V4,STATION,CN,测试,fmo.srv.ink,P1883\r\n".toByteArray()
        factory.connections[0].receiveBytes(line.copyOfRange(0, 17))
        factory.connections[0].receiveBytes(line.copyOfRange(17, line.size))
        await { client.snapshot.value.servers.size == 1 }
        assertEquals("fmo.srv.ink", client.snapshot.value.servers.single().host)
        assertEquals(1, factory.connections[0].sent.size)
        assertEquals(1, factory.connections[1].sent.size)
    }
    @Test fun readerFailureReconnectsWithoutRestartingUplinkAndStaleEventsIgnored() {
        val factory = FakeAprsFactory()
        val client = client(factory, listOf(10, 50))
        client.connect()
        await { factory.connections.size == 2 }
        val reader = factory.connections[0]
        val uplink = factory.connections[1]
        reader.emit(AprsTransportEvent.Ready); uplink.emit(AprsTransportEvent.Ready)
        reader.emit(AprsTransportEvent.Failed("lost"))
        await { factory.connections.count { it.port == 10152 } == 2 }
        assertEquals(1, factory.connections.count { it.port == 14580 })
        val replacement = factory.connections.last()
        reader.receive("# logresp BG9JYT-7 verified\r\n")
        assertTrue(replacement !== reader)
        replacement.emit(AprsTransportEvent.Ready)
        await { replacement.sent.size == 1 }
    }
    @Test fun readOnlyConnectsOnlyReaderAndDisconnectStopsReconnect() {
        val factory = FakeAprsFactory()
        val client = client(factory)
        client.connect(readOnly = true)
        await { factory.connections.size == 1 }
        assertEquals(10152, factory.connections.single().port)
        client.disconnect()
        assertEquals(AprsConnectionState.DISCONNECTED, client.state.value.reader)
        Thread.sleep(40)
        assertEquals(1, factory.connections.size)
    }
    private fun client(factory: FakeAprsFactory, delays: List<Long> = listOf(10, 20)) = AprsClient(
        AprsClientConfiguration("unit.test", FmoIdentity("BG9JYT", 447u), 7), factory, delays,
    ).also(clients::add)
    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 2000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertTrue(condition())
    }
}

private class FakeAprsFactory : AprsTransportFactory {
    val connections = CopyOnWriteArrayList<FakeAprsTransport>()
    override fun create(host: String, port: Int): AprsTransport = FakeAprsTransport(port).also(connections::add)
}
private class FakeAprsTransport(val port: Int) : AprsTransport {
    private val lock = Any()
    private var handler: ((AprsTransportEvent) -> Unit)? = null
    private val pending = mutableListOf<AprsTransportEvent>()
    val sent = CopyOnWriteArrayList<ByteArray>()
    override fun start(handler: (AprsTransportEvent) -> Unit) {
        val toDeliver = synchronized(lock) {
            this.handler = handler
            pending.toList().also { pending.clear() }
        }
        toDeliver.forEach(handler)
    }
    override fun send(data: ByteArray): Boolean { sent += data; return true }
    override fun cancel() = Unit
    fun emit(event: AprsTransportEvent) {
        val target = synchronized(lock) {
            val h = handler
            if (h == null) pending += event
            h
        }
        target?.invoke(event)
    }
    fun receive(text: String) = receiveBytes(text.toByteArray())
    fun receiveBytes(data: ByteArray) { emit(AprsTransportEvent.Received(data)) }
}
