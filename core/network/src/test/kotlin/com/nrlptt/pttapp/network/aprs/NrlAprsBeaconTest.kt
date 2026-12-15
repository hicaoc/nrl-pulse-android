package com.nrlptt.pttapp.network.aprs

import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NrlAprsBeaconTest {
    @Test fun independentAprsIsLoginPacketAndRateLimit() {
        val factory = BeaconFactory()
        val client = NrlAprsBeaconClient(factory)
        try {
            val settings = NrlAprsBeaconSettings(true, "n0call", 7, "unit.test", 14580, "12345", "/>", "Android", 600, 39.88, 119 + 31.57 / 60)
            client.connect(settings)
            val transport = factory.transports.single()
            transport.emit(AprsTransportEvent.Ready)
            await { transport.sent.size == 1 }
            assertEquals("user N0CALL-7 pass 12345 vers PTTApp Android 1.0\r\n", String(transport.sent[0]))
            transport.receive("# logresp N0CALL-7 verified\r\n")
            await { client.verified.value }
            val packet = client.sendNow(1000)
            assertEquals("N0CALL-7>NRLAND,TCPIP*:=3952.80N/11931.57E>Android", packet)
            assertEquals(packet + "\r\n", String(transport.sent[1]))
            assertTrue(runCatching { client.sendNow(1010) }.isFailure)
            assertEquals(2, transport.sent.size)
        } finally { client.close() }
    }
    @Test fun validationRejectsInvalidCoordinatesSymbolAndInterval() {
        listOf(
            NrlAprsBeaconSettings(),
            NrlAprsBeaconSettings(latitude = 100.0, longitude = 116.0),
            NrlAprsBeaconSettings(latitude = 39.0, longitude = 116.0, symbol = "bad"),
            NrlAprsBeaconSettings(latitude = 39.0, longitude = 116.0, intervalSeconds = 30),
        ).forEach { assertTrue(runCatching { NrlAprsPacket.position(it) }.isFailure) }
    }
    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 2000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertTrue(condition())
    }
}
private class BeaconFactory : AprsTransportFactory {
    val transports = CopyOnWriteArrayList<BeaconTransport>()
    override fun create(host: String, port: Int): AprsTransport = BeaconTransport().also(transports::add)
}
private class BeaconTransport : AprsTransport {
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
    fun receive(text: String) = emit(AprsTransportEvent.Received(text.toByteArray()))
}
