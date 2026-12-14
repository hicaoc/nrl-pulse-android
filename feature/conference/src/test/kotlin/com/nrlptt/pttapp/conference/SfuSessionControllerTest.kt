package com.nrlptt.pttapp.conference

import com.nrlptt.pttapp.codec.OpusCodec
import com.nrlptt.pttapp.codec.OpusRecording
import com.nrlptt.pttapp.protocol.NrlPacket
import com.nrlptt.pttapp.protocol.NrlPacketType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SfuSessionControllerTest {
    @Test fun simultaneousSpeakersDecodeIndependentlyAndMuteSeparately() {
        val output = mutableListOf<String>()
        val receiver = SfuAudioReceiver(sink = { speaker, _ -> output += speaker }, opusFactory = { FakeOpus() })
        receiver.accept(packet(1, "A"), 0)
        receiver.accept(packet(2, "A"), 0)
        receiver.accept(packet(1, "B"), 0)
        receiver.accept(packet(2, "B"), 0)
        receiver.tick(20)
        assertEquals(setOf("A-1", "B-1"), output.toSet())
        receiver.setMuted("A-1", true)
        receiver.accept(packet(3, "A"), 30)
        receiver.accept(packet(3, "B"), 30)
        output.clear()
        receiver.tick(40)
        assertEquals(listOf("B-1"), output)
        receiver.tick(6100)
        assertTrue(receiver.speakers(6100).isEmpty())
        receiver.close()
    }

    @Test fun interleavedPacketsProduceOneChronologicalRecordPerSpeaker() {
        val tracker = SfuRecordTracker(idFactory = listOf("a-record", "b-record").iterator()::next)
        tracker.accept(packet(1, "A"), 0)
        tracker.accept(packet(1, "B"), 50)
        tracker.accept(packet(2, "A"), 100)
        val completed = tracker.finishIdle(1000)
        assertEquals(setOf("A-1", "B-1"), completed.map { it.speaker }.toSet())
        assertEquals(2, OpusRecording.frames(completed.first { it.speaker == "A-1" }.audio).size)
        assertEquals(1, OpusRecording.frames(completed.first { it.speaker == "B-1" }.audio).size)
        assertTrue(completed.all { it.durationSeconds > 0 })
    }

    private fun packet(sequence: Int, callsign: String) = NrlPacket(
        NrlPacketType.OPUS, sequence, callsign, 1, byteArrayOf(sequence.toByte()),
    )
}

private class FakeOpus : OpusCodec {
    override fun encode(pcm: ShortArray): ByteArray = error("not used")
    override fun decode(packet: ByteArray): ShortArray = if (packet.isEmpty()) ShortArray(320) else ShortArray(320) { packet[0].toShort() }
    override fun close() = Unit
}
