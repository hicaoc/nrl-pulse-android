package com.nrlptt.pttapp.network.mqtt

import com.nrlptt.pttapp.security.fmo.FmoIdentity
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MqttClientTest {
    private val clients = mutableListOf<MqttClient>()
    @After fun cleanup() { clients.forEach { it.close() } }
    @Test fun remainingLengthReferenceVectorsAndMalformed() {
        val vectors = listOf(0 to "00", 127 to "7f", 128 to "8001", 16383 to "ff7f", 16384 to "808001", 2097151 to "ffff7f", 2097152 to "80808001", 268435455 to "ffffff7f")
        vectors.forEach { (value, encoded) ->
            assertArrayEquals(hex(encoded), MqttRemainingLength.encode(value))
            assertEquals(value to hex(encoded).size, MqttRemainingLength.decode(hex(encoded)))
        }
        assertTrue(runCatching { MqttRemainingLength.encode(-1) }.isFailure)
        assertTrue(runCatching { MqttRemainingLength.encode(268435456) }.isFailure)
        assertNull(MqttRemainingLength.decode(hex("80")))
        assertTrue(runCatching { MqttRemainingLength.decode(hex("8000")) }.isFailure)
        assertTrue(runCatching { MqttRemainingLength.decode(hex("8080808000")) }.isFailure)
    }
    @Test fun connectPacketMatchesReferenceAndClientIdsRoles() {
        assertArrayEquals(hex("103900044d51545405c2003c000013464d4f2d4244345847542d3739362d41314232" +
            "0006424434584754000f7369676e65642d70617373776f7264"),
            MqttPacket.connect("FMO-BD4XGT-796-A1B2", "BD4XGT", "signed-password"))
        assertEquals("FMO-BG8LLD-42-A1B2", MqttClient.clientId("bg8lld", 42u, "a1b2"))
        assertEquals("FMO-N0CALL-0-0000", MqttClient.clientId("", 0u, "0000"))
        assertEquals("super", configuration(server = "BD4XGT").initialRole)
        assertEquals("user", configuration(server = "BI1THT").initialRole)
        assertEquals("user", configuration(initialRole = "invalid").initialRole)
    }
    @Test fun connackSubscribesAllCertificateTopics() {
        val fixture = connected()
        await { fixture.transport.sent.size == 2 }
        val subscribe = fixture.transport.sent.last()
        listOf("FMO/RAW", "FMO/TELE", "FMO/SERVER_INFO", "FMO/PROFILE", "FMO/LATE/UID_V1/796", "FMO/QSO/UID/#").forEach {
            assertTrue(String(subscribe).contains(it))
        }
        assertEquals("user", fixture.client.currentRole)
    }
    @Test fun fragmentedCoalescedPacketsAndSizeLimits() {
        val connack = hex("2003000000")
        val publish = MqttPacket.publish("FMO/RAW", byteArrayOf(1, 2, 3))
        val ping = hex("d000")
        val stream = connack + publish + ping
        val decoder = MqttPacketDecoder(1024)
        val packets = mutableListOf<ByteArray>()
        stream.forEach { packets += decoder.append(byteArrayOf(it)) }
        assertEquals(3, packets.size)
        assertEquals(3, MqttPacketDecoder(1024).append(stream).size)
        assertTrue(runCatching { MqttPacketDecoder(16).append(hex("307f") + ByteArray(127)) }.isFailure)
        val malformed = MqttPacketDecoder()
        assertTrue(runCatching { malformed.append(hex("308080808000")) }.isFailure)
        assertArrayEquals(ping, malformed.append(ping).single())
    }
    @Test fun protocolErrorAndFailedSubackDoNotRemainConnected() {
        val protocol = connected()
        protocol.transport.receive(hex("308080808000"))
        await { protocol.client.state.value is MqttConnectionState.Failed }
        assertNull(protocol.client.currentRole)
        val suback = connected()
        suback.transport.receive(hex("900300010080"))
        await { suback.client.state.value is MqttConnectionState.Failed }
        assertNull(suback.client.currentRole)
    }
    @Test fun authenticationFailureRetriesEveryRoleWithSameClientId() {
        val factory = FakeMqttFactory()
        val roles = mutableListOf<String>()
        val client = client(factory)
        client.connect(configuration(server = "BD4XGT", credentials = { role -> roles += role; MqttCredentials("BD4XGT", "password-$role") }))
        await { factory.transports.size == 1 }
        listOf(0x87, 0x86).forEachIndexed { index, reason ->
            val transport = factory.transports[index]
            transport.emit(MqttTransportEvent.Ready)
            await { transport.sent.isNotEmpty() }
            transport.receive(byteArrayOf(0x20, 3, 0, reason.toByte(), 0))
            await { factory.transports.size == index + 2 }
        }
        val final = factory.transports[2]
        final.emit(MqttTransportEvent.Ready)
        await { final.sent.isNotEmpty() }
        final.receive(hex("2003000000"))
        await { client.state.value == MqttConnectionState.Connected }
        assertEquals(listOf("super", "user", "admin"), roles)
        assertEquals("admin", client.currentRole)
        factory.transports.forEach { assertTrue(String(it.sent.first()).contains("FMO-BD4XGT-796-A1B2")) }
    }
    @Test fun credentialFailureDoesNotCreateTransport() {
        val factory = FakeMqttFactory()
        val client = client(factory)
        client.connect(configuration(credentials = { error("missing certificate") }))
        await { client.state.value is MqttConnectionState.Failed }
        assertTrue(factory.transports.isEmpty())
    }
    @Test fun qos0PublishRequiresConnectionAndMatchesReference() {
        val factory = FakeMqttFactory()
        val client = client(factory)
        assertFalse(client.publish("FMO/RAW", byteArrayOf(1)))
        client.connect(configuration())
        await { factory.transports.size == 1 }
        val transport = factory.transports.single()
        transport.emit(MqttTransportEvent.Ready)
        await { transport.sent.isNotEmpty() }
        transport.receive(hex("2003000000"))
        await { client.state.value == MqttConnectionState.Connected }
        assertTrue(client.publish("FMO/RAW", byteArrayOf(0xaa.toByte(), 0xbb.toByte())))
        await { transport.sent.last().contentEquals(hex("300c0007464d4f2f52415700aabb")) }
    }
    @Test fun keepAliveDisconnectAndStaleGeneration() {
        val factory = FakeMqttFactory()
        val client = client(factory, pingMs = 20)
        client.connect(configuration())
        await { factory.transports.size == 1 }
        val old = factory.transports.single()
        old.emit(MqttTransportEvent.Ready)
        await { old.sent.isNotEmpty() }
        old.receive(hex("2003000000"))
        await { old.sent.any { it.contentEquals(hex("c000")) } }
        old.receive(hex("d000"))
        client.connect(configuration(host = "new.test"))
        await { factory.transports.size == 2 }
        old.receive(hex("2003000000"))
        assertEquals(MqttConnectionState.Connecting, client.state.value)
        val replacement = factory.transports.last()
        replacement.emit(MqttTransportEvent.Ready)
        await { replacement.sent.isNotEmpty() }
        replacement.receive(hex("2003000000"))
        await { client.state.value == MqttConnectionState.Connected }
        client.disconnect()
        assertArrayEquals(hex("e000"), replacement.sent.last())
        assertEquals(MqttConnectionState.Disconnected, client.state.value)
        assertNull(client.currentRole)
    }
    @Test fun disconnectReasonPropertyFormsAccepted() {
        listOf("e000", "e00100", "e0020000").forEach {
            assertArrayEquals(hex(it), MqttPacketDecoder(32).append(hex(it)).single())
        }
    }
    private fun connected(): Fixture {
        val factory = FakeMqttFactory()
        val client = client(factory)
        client.connect(configuration())
        await { factory.transports.size == 1 }
        val transport = factory.transports.single()
        transport.emit(MqttTransportEvent.Ready)
        await { transport.sent.isNotEmpty() }
        transport.receive(hex("2003000000"))
        await { client.state.value == MqttConnectionState.Connected }
        return Fixture(client, transport)
    }
    private fun client(factory: FakeMqttFactory, pingMs: Long = 5000) = MqttClient(factory, "A1B2", pingIntervalMs = pingMs).also(clients::add)
    private fun configuration(host: String = "unit.test", server: String = "BI1THT", initialRole: String? = null, credentials: (String) -> MqttCredentials = { MqttCredentials("BD4XGT", "password-$it") }) =
        MqttConfiguration(host, identity = FmoIdentity("BD4XGT", 796u), serverCallsign = server, initialRole = initialRole, credentials = credentials)
    private data class Fixture(val client: MqttClient, val transport: FakeMqttTransport)
    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertTrue(condition())
    }
    private fun hex(value: String) = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

private class FakeMqttFactory : MqttTransportFactory {
    val transports = CopyOnWriteArrayList<FakeMqttTransport>()
    override fun create(host: String, port: Int, tls: Boolean): MqttTransport = FakeMqttTransport().also(transports::add)
}
private class FakeMqttTransport : MqttTransport {
    private val lock = Any()
    private var handler: ((MqttTransportEvent) -> Unit)? = null
    private val pending = mutableListOf<MqttTransportEvent>()
    val sent = CopyOnWriteArrayList<ByteArray>()
    override fun start(handler: (MqttTransportEvent) -> Unit) {
        val toDeliver = synchronized(lock) {
            this.handler = handler
            pending.toList().also { pending.clear() }
        }
        toDeliver.forEach(handler)
    }
    override fun send(data: ByteArray): Boolean { sent += data.copyOf(); return true }
    override fun cancel() = Unit
    fun emit(event: MqttTransportEvent) {
        val target = synchronized(lock) {
            val h = handler
            if (h == null) pending += event
            h
        }
        target?.invoke(event)
    }
    fun receive(data: ByteArray) = emit(MqttTransportEvent.Received(data))
}
