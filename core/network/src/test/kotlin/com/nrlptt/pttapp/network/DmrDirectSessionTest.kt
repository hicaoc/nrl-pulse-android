package com.nrlptt.pttapp.network

import com.nrlptt.pttapp.codec.AmbePlusCodec
import com.nrlptt.pttapp.protocol.DmrDFrame
import com.nrlptt.pttapp.protocol.DmrFrameCodec
import com.nrlptt.pttapp.protocol.DmrFrameParameters
import com.nrlptt.pttapp.protocol.HomebrewConfiguration
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DmrDirectSessionTest {
    private val ambe = hex("99caa0700550352a6ba8f8a2720754652a6bddc48253706559e3ef")
    private val resources = mutableListOf<AutoCloseable>()
    @After fun cleanup() { resources.reversed().forEach { runCatching { it.close() } } }

    @Test fun txProducesHeaderAndVoiceBurstForEachThreePcmFrames() {
        val fixture = fixture()
        assertTrue(fixture.session.startPtt())
        repeat(3) { fixture.session.appendPcm(pcm(it)) }
        await { fixture.transport.sent.dmrd().size == 2 }
        val sent = fixture.transport.sent.dmrd()
        assertHex("444d5244000123456789ab11223344a1040302010983283a423826189991f043a46d5d7f77fd757159f047384031abe30a8573833f0000", sent[0])
        assertHex("444d5244010123456789ab11223344900403020199caa0700550352a6ba8f8a27207f7d5dd57dfd754652a6bddc48253706559e3ef0000", sent[1])
    }

    @Test fun stopFlushesDelayedCodecFramesBeforeTerminator() {
        val vocoder = FakeVocoder(delayed = true)
        val fixture = fixture(vocoder)
        fixture.session.startPtt()
        fixture.session.appendPcm(ShortArray(160) { 0x11 })
        fixture.session.appendPcm(ShortArray(160) { 0x22 })
        fixture.session.stopPtt()
        await { fixture.transport.sent.dmrd().size == 4 }
        val sent = fixture.transport.sent.dmrd().map { DmrDFrame.parse(it) }
        assertEquals(4, vocoder.inputs.size)
        assertTrue(vocoder.inputs.takeLast(2).all { it.all { sample -> sample == 0.toShort() } })
        assertArrayEquals(hex("f0f0f0f0f0f0f0f0f0f1f1f1f1f1f1f1f1f1111111111111111111"), sent[1].ambeFrames.flat())
        assertEquals(0x22, sent[2].ambeFrames[0][0].toInt())
        assertArrayEquals(DmrDirectSession.SILENCE_AMBE, sent[2].ambeFrames[1])
        assertArrayEquals(DmrDirectSession.SILENCE_AMBE, sent[2].ambeFrames[2])
        assertTrue(sent[3].isEndOfTransmission)
    }

    @Test fun precomputedTailBurstsPrecedeTerminatorAtSixtyMilliseconds() {
        val fixture = fixture()
        val tail = listOf(0xa1, 0xa2, 0xa3, 0xa4).map { marker -> ByteArray(9) { marker.toByte() } }
        fixture.session.startPtt()
        fixture.session.setTailToneFrames(tail)
        val started = System.nanoTime()
        fixture.session.stopPtt()
        await { fixture.transport.sent.dmrd().size == 4 }
        val sent = fixture.transport.sent.dmrd().map { DmrDFrame.parse(it) }
        tail.take(3).indices.forEach { assertArrayEquals(tail[it], sent[1].ambeFrames[it]) }
        assertArrayEquals(tail[3], sent[2].ambeFrames[0])
        assertTrue(sent[3].isEndOfTransmission)
        assertTrue((System.nanoTime() - started) / 1_000_000 >= 90)
    }

    @Test fun everyPttUsesFreshStreamSequenceAndVocoder() {
        val vocoders = mutableListOf<FakeVocoder>()
        val streams = ArrayDeque(listOf(0x01020304L, 0x05060708L))
        val fixture = fixture(factory = { FakeVocoder().also(vocoders::add) }, streamIds = { streams.removeFirst() })
        repeat(2) {
            fixture.session.startPtt()
            fixture.session.appendPcm(pcm(it))
            fixture.session.stopPtt()
        }
        await { fixture.transport.sent.dmrd().count { it[15].toInt() and 0x0f == 1 } == 2 }
        val headerPackets = fixture.transport.sent.dmrd().filter { it[15].toInt() and 0x0f == 1 }
        val headers = headerPackets.map { DmrDFrame.parse(it) }
        assertEquals(listOf(0x01020304L, 0x05060708L), headers.map(DmrDFrame::streamId))
        assertEquals(listOf(0, 0), headers.map(DmrDFrame::sequence))
        assertEquals(2, vocoders.size)
    }

    @Test fun rxDecodesThreeAmbeFramesAndDropsFramesAfterDisconnect() {
        val fixture = fixture()
        val pcm = CopyOnWriteArrayList<ShortArray>()
        val starts = CopyOnWriteArrayList<Long>()
        var ends = 0
        fixture.session.onPcm = { pcm += it }
        fixture.session.onRxStart = { source, _, _ -> starts += source }
        fixture.session.onRxEnd = { ends++ }
        val parameters = parameters()
        fixture.transport.receive(DmrFrameCodec.voiceLcHeader(parameters))
        fixture.transport.receive(DmrFrameCodec.voiceBurst(ambe, 0, 1, parameters))
        fixture.transport.receive(DmrFrameCodec.terminator(2, parameters))
        await { pcm.size == 3 && ends == 1 }
        assertEquals(listOf(0x012345L), starts)
        assertTrue(pcm.all { it.size == 160 })
        fixture.session.disconnect()
        fixture.transport.receive(DmrFrameCodec.voiceBurst(ambe, 1, 2, parameters))
        Thread.sleep(50)
        assertEquals(3, pcm.size)
    }

    @Test fun rxFiltersSlotAcceptsOtherStaticTalkgroupsAndRequiresMatchingEnd() {
        val fixture = fixture()
        val starts = CopyOnWriteArrayList<Long>()
        val talkgroups = CopyOnWriteArrayList<Long>()
        var pcmCount = 0
        var ends = 0
        fixture.session.onPcm = { pcmCount++ }
        fixture.session.onRxStart = { source, _, tg -> starts += source; talkgroups += tg }
        fixture.session.onRxEnd = { ends++ }
        val parameters = parameters()
        val wrongSlot = parameters.copy(slot = 1)
        fixture.transport.receive(DmrFrameCodec.voiceLcHeader(wrongSlot))
        fixture.transport.receive(DmrFrameCodec.voiceBurst(ambe, 0, 1, wrongSlot))
        Thread.sleep(40)
        assertEquals(0, pcmCount)
        assertTrue(starts.isEmpty())
        val otherTg = parameters.copy(destinationId = 0x111111, streamId = 0x10203040)
        receiveCall(fixture.transport, otherTg)
        await { pcmCount == 3 && ends == 1 }
        assertEquals(listOf(0x111111L), talkgroups)
        fixture.transport.receive(DmrFrameCodec.voiceLcHeader(parameters))
        fixture.transport.receive(DmrFrameCodec.voiceBurst(ambe, 0, 1, parameters))
        fixture.transport.receive(DmrFrameCodec.terminator(2, parameters.copy(streamId = 0x05060708)))
        fixture.transport.receive(DmrFrameCodec.terminator(2, parameters.copy(sourceId = 0x054321)))
        Thread.sleep(40)
        assertEquals(6, pcmCount)
        assertEquals(1, ends)
        fixture.transport.receive(DmrFrameCodec.terminator(2, parameters))
        await { ends == 2 }
    }

    @Test fun activeRxStreamIsNotPreempted() {
        val fixture = fixture()
        val starts = CopyOnWriteArrayList<Long>()
        var pcmCount = 0
        var ends = 0
        fixture.session.onPcm = { pcmCount++ }
        fixture.session.onRxStart = { source, _, _ -> starts += source }
        fixture.session.onRxEnd = { ends++ }
        val a = parameters(sourceId = 0x011111, destinationId = 46001, streamId = 0xaaaa0001)
        val b = parameters(sourceId = 0x022222, destinationId = 46002, streamId = 0xbbbb0002)
        fixture.transport.receive(DmrFrameCodec.voiceLcHeader(a))
        fixture.transport.receive(DmrFrameCodec.voiceBurst(ambe, 0, 1, a))
        fixture.transport.receive(DmrFrameCodec.voiceLcHeader(b))
        fixture.transport.receive(DmrFrameCodec.voiceBurst(ambe, 0, 1, b))
        Thread.sleep(50)
        assertEquals(listOf(0x011111L), starts)
        assertEquals(3, pcmCount)
        assertEquals(0, ends)
        fixture.transport.receive(DmrFrameCodec.terminator(2, a))
        fixture.transport.receive(DmrFrameCodec.voiceLcHeader(b))
        fixture.transport.receive(DmrFrameCodec.voiceBurst(ambe, 0, 1, b))
        await { starts == listOf(0x011111L, 0x022222L) && pcmCount == 6 && ends == 1 }
    }

    @Test fun rxWatchdogClearsMissingEndAndResetsDecoder() {
        var vocoderCount = 0
        val fixture = fixture(factory = { vocoderCount++; FakeVocoder() }, rxTimeoutMs = 40)
        var starts = 0
        var ends = 0
        fixture.session.onRxStart = { _, _, _ -> starts++ }
        fixture.session.onRxEnd = { ends++ }
        val voice = DmrFrameCodec.voiceBurst(ambe, 0, 1, parameters())
        fixture.transport.receive(voice)
        await { ends == 1 }
        fixture.transport.receive(voice)
        await { starts == 2 && vocoderCount == 2 }
    }

    @Test fun pendingTalkgroupDoesNotChangeActiveTxStream() {
        val fixture = fixture()
        fixture.session.startPtt()
        fixture.session.selectTalkgroup(0x111111)
        repeat(3) { fixture.session.appendPcm(pcm(it)) }
        fixture.session.stopPtt()
        await { fixture.transport.sent.dmrd().size >= 4 }
        val first = fixture.transport.sent.dmrd().map { DmrDFrame.parse(it) }
        assertTrue(first.all { it.destinationId == 0x6789abL })
        assertTrue(first.last().isEndOfTransmission)
        fixture.session.startPtt()
        await { fixture.transport.sent.dmrd().size == 5 }
        assertEquals(0x111111L, DmrDFrame.parse(fixture.transport.sent.dmrd().last()).destinationId)
    }

    @Test fun startFailureAndIncompleteHandshakeCannotTransmit() {
        val fixture = fixture(factory = { error("vocoder unavailable") }, connect = false)
        assertFalse(fixture.session.startPtt())
        finishHandshake(fixture.client, fixture.transport)
        assertFalse(fixture.session.startPtt())
        assertFalse(fixture.session.isTransmitting)
        assertTrue(fixture.transport.sent.dmrd().isEmpty())
    }

    @Test fun disconnectImmediatelyAfterNormalStopDeliversTerminator() {
        val fixture = fixture()
        fixture.session.startPtt()
        fixture.session.stopPtt()
        fixture.session.disconnect()
        val frames = fixture.transport.sent.dmrd()
        assertTrue(DmrDFrame.parse(frames.last()).isEndOfTransmission)
    }

    @Test fun dualSlotMonitorReceivesBothSlotsAndSwitchesTxSlotLive() {
        val fixture = fixture()
        val events = CopyOnWriteArrayList<List<Long>>()
        fixture.session.onRxStart = { source, slot, tg -> events += listOf(source, slot.toLong(), tg) }
        fixture.session.configureSlots(2, 4601, 46001, true)
        val slot1 = parameters(sourceId = 0x011111, destinationId = 4601, streamId = 0xaaaaaaaa, slot = 1)
        val slot2 = parameters(sourceId = 0x022222, destinationId = 46001, streamId = 0xbbbbbbbb, slot = 2)
        receiveCall(fixture.transport, slot1)
        receiveCall(fixture.transport, slot2)
        await { events.size == 2 }
        assertEquals(listOf(0x011111L, 1L, 4601L), events[0])
        assertEquals(listOf(0x022222L, 2L, 46001L), events[1])
        fixture.session.configureSlots(1, 4601, 46001, true)
        assertTrue(fixture.session.startPtt())
        await { fixture.transport.sent.dmrd().isNotEmpty() }
        val header = DmrDFrame.parse(fixture.transport.sent.dmrd().last())
        assertEquals(1, header.slot)
        assertEquals(4601, header.destinationId)
    }

    @Test fun dualSlotSimultaneousRxDecodesBothSlotsConcurrently() {
        val fixture = fixture(factory = { FakeVocoder() })
        val slot1Frames = CopyOnWriteArrayList<ShortArray>()
        val slot2Frames = CopyOnWriteArrayList<ShortArray>()
        val endedSlots = CopyOnWriteArrayList<Int>()
        fixture.session.onSlotPcm = { slot, samples ->
            if (slot == 1) slot1Frames += samples else slot2Frames += samples
        }
        fixture.session.onSlotRxEnd = { slot -> endedSlots += slot }
        fixture.session.configureSlots(2, 4601, 46001, true)

        val ts1 = parameters(sourceId = 0x011111, destinationId = 4601, streamId = 0xaaaa0001, slot = 1)
        val ts2 = parameters(sourceId = 0x022222, destinationId = 46001, streamId = 0xbbbb0002, slot = 2)
        // Interleave TS1 and TS2 simultaneously before either terminates
        fixture.transport.receive(DmrFrameCodec.voiceLcHeader(ts1))
        fixture.transport.receive(DmrFrameCodec.voiceLcHeader(ts2))
        fixture.transport.receive(DmrFrameCodec.voiceBurst(ambe, 0, 1, ts1))
        fixture.transport.receive(DmrFrameCodec.voiceBurst(ambe, 0, 1, ts2))
        await { slot1Frames.size == 3 && slot2Frames.size == 3 }

        // Ending TS1 must NOT interrupt TS2
        fixture.transport.receive(DmrFrameCodec.terminator(2, ts1))
        await { endedSlots.contains(1) }
        fixture.transport.receive(DmrFrameCodec.voiceBurst(ambe, 1, 2, ts2))
        await { slot2Frames.size == 6 }
        fixture.transport.receive(DmrFrameCodec.terminator(3, ts2))
        await { endedSlots.containsAll(listOf(1, 2)) }
    }

    @Test fun ongoingRxResumesCleanlyAfterBriefPttInterrupt() {
        val fixture = fixture(factory = { FakeVocoder() })
        val slot1Frames = CopyOnWriteArrayList<ShortArray>()
        val rxStarts = CopyOnWriteArrayList<Long>()
        fixture.session.onSlotPcm = { slot, samples -> if (slot == 1) slot1Frames += samples }
        fixture.session.onRxStart = { source, slot, _ -> if (slot == 1) rxStarts += source }
        fixture.session.configureSlots(2, 4601, 46001, true)

        val remote = parameters(sourceId = 0x011111, destinationId = 4601, streamId = 0xcccc1111, slot = 1)
        fixture.transport.receive(DmrFrameCodec.voiceLcHeader(remote))
        fixture.transport.receive(DmrFrameCodec.voiceBurst(ambe, 0, 1, remote))
        await { slot1Frames.size == 3 && rxStarts.size == 1 }

        // Brief PTT key-up and release while remote station continues transmitting
        assertTrue(fixture.session.startPtt())
        fixture.session.stopPtt()
        assertFalse(fixture.session.isTransmitting)

        // Subsequent voice bursts of the SAME ongoing remote stream must immediately resume decoding
        fixture.transport.receive(DmrFrameCodec.voiceBurst(ambe, 1, 2, remote))
        await { slot1Frames.size == 6 && rxStarts.size == 2 }
    }

    @Test fun sequenceAndBurstRolloverAndStaleTailCancellation() {
        val fixture = fixture()
        fixture.session.startPtt()
        repeat(254 * 3) { fixture.session.appendPcm(pcm(0)) }
        await { fixture.transport.sent.dmrd().count { DmrDFrame.parse(it).isVoice } == 254 }
        val voices = fixture.transport.sent.dmrd().filter { DmrDFrame.parse(it).isVoice }.map { DmrDFrame.parse(it) }
        assertEquals(254, voices.size)
        assertEquals((1..254).toList(), voices.map(DmrDFrame::sequence))
        fixture.session.stopPtt()
        val terminator = DmrDFrame.parse(fixture.transport.sent.dmrd().last())
        assertTrue(terminator.isEndOfTransmission)
        assertEquals(0, terminator.sequence)
        val framesBeforeTail = fixture.transport.sent.dmrd().size
        fixture.session.startPtt()
        await { fixture.transport.sent.dmrd().size > framesBeforeTail }
        fixture.session.setTailToneFrames(List(7) { ByteArray(9) { 0x44 } })
        fixture.session.stopPtt()
        fixture.session.disconnect()
        Thread.sleep(250)
        assertFalse(DmrDFrame.parse(fixture.transport.sent.dmrd().last()).isEndOfTransmission)
        assertFalse(fixture.session.isTransmitting)
    }

    private fun fixture(
        vocoder: FakeVocoder = FakeVocoder(),
        factory: () -> AmbePlusCodec = { vocoder },
        streamIds: () -> Long = { 0x01020304 },
        rxTimeoutMs: Long = 2000,
        connect: Boolean = true,
    ): Fixture {
        val fakeFactory = FakeFactory()
        val client = HomebrewClient(factory = fakeFactory, pingIntervalMs = 0, reconnectDelayMs = 10000)
        val session = DmrDirectSession(client, factory, streamIds, rxTimeoutMs)
        resources += AutoCloseable { session.close(); client.close() }
        val fixture = Fixture(session, client, fakeFactory.transports)
        session.connect(serverConfiguration(), 0x012345, 0x6789ab, 2, 9)
        await { fakeFactory.transports.size == 1 }
        fixture.transport.emit(HomebrewTransportEvent.Ready)
        await { fixture.transport.sent.size == 1 }
        if (connect) finishHandshake(client, fixture.transport)
        else {
            fixture.transport.receive("RPTACK".toByteArray() + byteArrayOf(1, 2, 3, 4))
            await { fixture.transport.sent.size == 2 }
            fixture.transport.receive("RPTACK".toByteArray())
            await { fixture.transport.sent.size == 3 }
        }
        return fixture
    }

    private fun finishHandshake(client: HomebrewClient, transport: FakeTransport) {
        transport.receive("RPTACK".toByteArray() + byteArrayOf(1, 2, 3, 4))
        await { transport.sent.size >= 2 }
        transport.receive("RPTACK".toByteArray())
        await { transport.sent.size >= 3 }
        transport.receive("RPTACK".toByteArray())
        await { client.state.value == HomebrewConnectionState.CONNECTED }
    }

    private fun receiveCall(transport: FakeTransport, parameters: DmrFrameParameters) {
        transport.receive(DmrFrameCodec.voiceLcHeader(parameters))
        transport.receive(DmrFrameCodec.voiceBurst(ambe, 0, 1, parameters))
        transport.receive(DmrFrameCodec.terminator(2, parameters))
    }

    private fun parameters(sourceId: Long = 0x012345, destinationId: Long = 0x6789ab, streamId: Long = 0x01020304, slot: Int = 2) =
        DmrFrameParameters(sourceId, destinationId, 0x11223344, streamId, slot, 9)

    private fun pcm(frame: Int) = ShortArray(160) { index -> (frame * 160 + index).toShort() }
    private fun serverConfiguration() = HomebrewServerConfiguration("unit.test", 62031, 0x11223344, "password", "N0CALL", protocol = HomebrewConfiguration(0x11223344, "N0CALL"))
    private fun List<ByteArray>.dmrd() = filter { it.size >= 4 && String(it, 0, 4) == "DMRD" }
    private fun assertHex(expected: String, actual: ByteArray) = assertArrayEquals(hex(expected), actual)
    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 3000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertTrue(condition())
    }

    private data class Fixture(val session: DmrDirectSession, val client: HomebrewClient, private val transports: List<FakeTransport>) {
        val transport: FakeTransport get() = transports.single()
    }
}

private class FakeVocoder(private val delayed: Boolean = false) : AmbePlusCodec {
    val inputs = CopyOnWriteArrayList<ShortArray>()
    private var encodeCount = 0
    private val pending = ArrayDeque<ByteArray>().apply {
        if (delayed) {
            add(ByteArray(9) { 0xf0.toByte() })
            add(ByteArray(9) { 0xf1.toByte() })
        }
    }
    @Synchronized override fun encode(pcm: ShortArray): ByteArray {
        inputs += pcm.copyOf()
        val reference = listOf(hex("99caa0700550352a6b"), hex("a8f8a2720754652a6b"), hex("ddc48253706559e3ef"))
        val output = if (delayed) ByteArray(9) { pcm[0].toByte() } else reference[encodeCount++ % 3]
        if (delayed) {
            pending += output
            return pending.removeFirst()
        }
        return output
    }
    override fun decode(ambe: ByteArray) = ShortArray(160) { ambe[0].toShort() }
    override fun close() = Unit
}

private fun List<ByteArray>.flat(): ByteArray = fold(ByteArray(0)) { result, bytes -> result + bytes }
private fun hex(value: String): ByteArray = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
