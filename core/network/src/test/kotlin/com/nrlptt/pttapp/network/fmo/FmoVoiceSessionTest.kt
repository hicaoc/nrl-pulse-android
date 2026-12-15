package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.codec.OpusCodec
import com.nrlptt.pttapp.network.mqtt.MqttClient
import com.nrlptt.pttapp.network.mqtt.MqttConfiguration
import com.nrlptt.pttapp.network.mqtt.MqttConnectionState
import com.nrlptt.pttapp.network.mqtt.MqttCredentials
import com.nrlptt.pttapp.network.mqtt.MqttPacket
import com.nrlptt.pttapp.network.mqtt.MqttTransport
import com.nrlptt.pttapp.network.mqtt.MqttTransportEvent
import com.nrlptt.pttapp.network.mqtt.MqttTransportFactory
import com.nrlptt.pttapp.protocol.FmoFrame
import com.nrlptt.pttapp.security.fmo.FmoIdentity
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FmoVoiceSessionTest {
    private val resources = mutableListOf<AutoCloseable>()
    @After fun cleanup() { resources.reversed().forEach { runCatching { it.close() } } }
    @Test fun pttRequiresActualMqttConnection() {
        val fixture = fixture(connect = false)
        assertTrue(runCatching { fixture.session.startPtt() }.isFailure)
        fixture.client.connect(config())
        await { fixture.factory.transports.size == 1 }
        fixture.transport.emit(MqttTransportEvent.Ready)
        assertTrue(runCatching { fixture.session.startPtt() }.isFailure)
        connectHandshake(fixture)
        fixture.session.startPtt()
        assertTrue(fixture.session.isTransmitting)
    }
    @Test fun opusTxUsesSixPacketsTimestampsDepthAndUid() {
        val fixture = fixture(now = 1234)
        fixture.session.startPtt()
        val samples = ShortArray(4 * 1920) { it.toShort() }
        fixture.session.feedPcm(samples.copyOfRange(0, 68))
        fixture.session.feedPcm(samples.copyOfRange(68, samples.size))
        await { rawPublishes(fixture.transport).size == 4 }
        val frames = rawPublishes(fixture.transport).map(FmoFrame::parse)
        assertEquals(listOf(1234u, 1234u, 1234u, 1234u), frames.map(FmoFrame::timestamp1))
        assertEquals(listOf(1234u, 1474u, 1714u, 1954u), frames.map(FmoFrame::timestamp2))
        assertEquals(listOf(0, 0, 0, 9), frames.map(FmoFrame::bufferDepth))
        assertTrue(frames.all { it.uid == 42u && it.callsign == "BD4XGT" && it.blocks.size == 6 })
        assertEquals(24, fixture.codec.encodedPcm.size)
        assertEquals(4uL, fixture.session.statistics.value.attemptedTxFrames)
        assertEquals(24uL, fixture.session.statistics.value.attemptedTxPackets)
    }
    @Test fun stopFlushesPartialOpusWithRepeatedLastSample() {
        val fixture = fixture(now = 10000)
        fixture.session.startPtt()
        fixture.session.feedPcm(ShortArray(2020) { (it * 3).toShort() })
        fixture.session.stopPtt()
        await { rawPublishes(fixture.transport).size == 2 }
        val final = FmoFrame.parse(rawPublishes(fixture.transport)[1])
        assertEquals(1, final.blocks.size)
        assertEquals(10240u, final.timestamp2)
        assertEquals(320, fixture.codec.encodedPcm.last().size)
        assertEquals((2019 * 3).toShort(), fixture.codec.encodedPcm.last().last())
        assertFalse(fixture.session.isTransmitting)
    }
    @Test fun precomputedTailSplitsIntoSixPacketsAndCancelsOnDisconnect() {
        val fixture = fixture()
        fixture.session.startPtt()
        fixture.session.setTailTonePackets((1..7).map { byteArrayOf(it.toByte()) })
        fixture.session.stopPtt()
        await { rawPublishes(fixture.transport).size == 2 }
        val frames = rawPublishes(fixture.transport).map(FmoFrame::parse)
        assertEquals(listOf(6, 1), frames.map { it.blocks.size })
        fixture.session.startPtt()
        fixture.session.stopPtt()
    }
    @Test fun adpcmTxAndFlushMatchBlockLayout() {
        val fixture = fixture(now = 20000)
        fixture.session.startPtt(FmoVoiceMode.ADPCM)
        fixture.session.feedPcm(ShortArray(2020) { (it - 1000).toShort() })
        fixture.session.stopPtt()
        await { rawPublishes(fixture.transport).size == 2 }
        val frames = rawPublishes(fixture.transport).map(FmoFrame::parse)
        assertEquals(listOf(3, 1), frames.map { it.blocks.size })
        assertEquals(listOf(20000u, 20240u), frames.map(FmoFrame::timestamp2))
        assertEquals(328, frames[0].adpcmPayloads[0].size)
        assertArrayEquals(byteArrayOf(0, 0x40, 0xaa.toByte()), frames[0].adpcmPayloads[0].copyOfRange(5, 8))
        assertEquals(1.toByte(), frames[0].adpcmPayloads[1][0])
        assertEquals(3.toByte(), frames[1].adpcmPayloads[0][0])
    }
    @Test fun rxOpusDecodesEveryPacketAndAdpcmUsesEmbeddedState() {
        val fixture = fixture()
        val pcm = CopyOnWriteArrayList<ShortArray>()
        fixture.session.onPcm = { pcm += it }
        val frame = FmoFrame.buildOpus("bg9jyt", 109207u, 1000u, 1040u, listOf(byteArrayOf(0x11), byteArrayOf(0x22)), 9)
        fixture.transport.receive(MqttPacket.publish("FMO/RAW", frame.encode()))
        await { pcm.size == 2 }
        assertTrue(pcm.all { it.size == 320 })
        assertEquals("BG9JYT", fixture.session.statistics.value.activeSpeaker)
        assertEquals(2uL, fixture.session.statistics.value.rxPackets)
    }
    @Test fun disconnectStopsTxAndReplacementRejectsOldInput() {
        val fixture = fixture()
        fixture.session.startPtt()
        fixture.session.feedPcm(ShortArray(100) { 7 })
        fixture.transport.emit(MqttTransportEvent.Closed)
        await { !fixture.session.isTransmitting }
        assertTrue(rawPublishes(fixture.transport).isEmpty())
        assertTrue(runCatching { fixture.session.feedPcm(shortArrayOf(1)) }.isFailure)
        assertTrue(runCatching { fixture.session.startPtt() }.isFailure)
    }
    private fun fixture(now: Long = 1000, connect: Boolean = true): Fixture {
        val factory = VoiceFakeFactory()
        val client = MqttClient(factory, "A1B2", pingIntervalMs = 0)
        val codec = VoiceFakeCodec()
        val session = FmoVoiceSession(client, FmoIdentity("BD4XGT", 0x10000002au), codec, { now })
        resources += AutoCloseable { session.close(); client.close() }
        val fixture = Fixture(client, session, factory, codec)
        if (connect) {
            client.connect(config())
            await { factory.transports.size == 1 }
            fixture.transport.emit(MqttTransportEvent.Ready)
            connectHandshake(fixture)
        }
        return fixture
    }
    private fun connectHandshake(fixture: Fixture) {
        await { fixture.transport.sent.isNotEmpty() }
        fixture.transport.receive(byteArrayOf(0x20, 3, 0, 0, 0))
        await { fixture.client.state.value == MqttConnectionState.Connected }
    }
    private fun config() = MqttConfiguration("unit.test", identity = FmoIdentity("BD4XGT", 42u), serverCallsign = "BI1THT", credentials = { MqttCredentials("BD4XGT", "signed") })
    private fun rawPublishes(transport: VoiceFakeTransport): List<ByteArray> = transport.sent.mapNotNull { packet ->
        runCatching { MqttPacket.incomingPublish(packet) }.getOrNull()?.takeIf { it.first == "FMO/RAW" }?.second
    }
    private data class Fixture(val client: MqttClient, val session: FmoVoiceSession, val factory: VoiceFakeFactory, val codec: VoiceFakeCodec) {
        val transport get() = factory.transports.single()
    }
    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 2000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertTrue(condition())
    }
}

private class VoiceFakeCodec : OpusCodec {
    val encodedPcm = CopyOnWriteArrayList<ShortArray>()
    private var count = 0
    override fun encode(pcm: ShortArray): ByteArray { encodedPcm += pcm.copyOf(); count++; return byteArrayOf(count.toByte()) }
    override fun decode(packet: ByteArray) = ShortArray(320) { packet[0].toShort() }
    override fun close() = Unit
}
private class VoiceFakeFactory : MqttTransportFactory {
    val transports = CopyOnWriteArrayList<VoiceFakeTransport>()
    override fun create(host: String, port: Int, tls: Boolean): MqttTransport = VoiceFakeTransport().also(transports::add)
}
private class VoiceFakeTransport : MqttTransport {
    private val lock = Any()
    private var handler: ((MqttTransportEvent) -> Unit)? = null
    private val pending = mutableListOf<MqttTransportEvent>()
    val sent = CopyOnWriteArrayList<ByteArray>()
    override fun start(handler: (MqttTransportEvent) -> Unit) {
        val toDeliver = synchronized(lock) {
            this.handler = handler
            pending.toList().also { pending.clear() }
        }
        handler(MqttTransportEvent.Ready)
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
