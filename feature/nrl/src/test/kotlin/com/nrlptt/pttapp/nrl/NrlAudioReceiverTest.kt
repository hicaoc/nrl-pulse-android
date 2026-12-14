package com.nrlptt.pttapp.nrl

import com.nrlptt.pttapp.codec.OpusCodec
import com.nrlptt.pttapp.protocol.NrlPacket
import com.nrlptt.pttapp.protocol.NrlPacketType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NrlAudioReceiverTest {
    @Test fun g711WaitsForContiguousJitterAndDecodesPayload() {
        val receiver = NrlAudioReceiver()
        receiver.accept(packet(10, NrlPacketType.VOICE, byteArrayOf(0x55, 0x55)))
        receiver.accept(packet(12, NrlPacketType.VOICE, byteArrayOf(0x55)))
        assertNull(receiver.tick())
        receiver.accept(packet(11, NrlPacketType.VOICE, byteArrayOf(0x55)))
        val output = receiver.tick()
        assertEquals(160, output?.size)
        assertArrayEquals(shortArrayOf(-8, -8), output?.copyOf(2))
        assertTrue(output?.copyOfRange(2, 160)?.all { it == 0.toShort() } == true)
        receiver.close()
    }

    @Test fun opusUsesDecoderAndShortTermPlcOnUnderrun() {
        val codec = FakeOpus()
        val receiver = NrlAudioReceiver(opusFactory = { codec })
        receiver.accept(packet(1, NrlPacketType.OPUS, byteArrayOf(1, 2)))
        receiver.accept(packet(2, NrlPacketType.OPUS, byteArrayOf(3, 4)))
        assertArrayEquals(shortArrayOf(1, 2), receiver.tick())
        assertArrayEquals(shortArrayOf(3, 4), receiver.tick())
        assertEquals(320, receiver.tick()?.size)
        assertEquals(1, codec.plcCalls)
        receiver.close()
    }

    @Test fun speakerChangeAndCloseInvalidateDecoderState() {
        val codec = FakeOpus()
        val receiver = NrlAudioReceiver(opusFactory = { codec })
        receiver.accept(packet(8, NrlPacketType.OPUS, byteArrayOf(1)))
        receiver.accept(packet(9, NrlPacketType.OPUS, byteArrayOf(2)))
        receiver.accept(packet(1, NrlPacketType.OPUS, byteArrayOf(3), callsign = "OTHER"))
        assertNull(receiver.tick())
        receiver.close()
        assertNull(receiver.tick())
        assertTrue(codec.closed)
    }

    @Test fun speakerChangeAfterPlaybackDoesNotEmitPreviousSpeakerPlc() {
        val codec = FakeOpus()
        val receiver = NrlAudioReceiver(opusFactory = { codec })
        receiver.accept(packet(1, NrlPacketType.OPUS, byteArrayOf(1)))
        receiver.accept(packet(2, NrlPacketType.OPUS, byteArrayOf(2)))
        assertArrayEquals(shortArrayOf(1), receiver.tick())
        assertArrayEquals(shortArrayOf(2), receiver.tick())
        receiver.accept(packet(3, NrlPacketType.OPUS, byteArrayOf(3), callsign = "OTHER"))
        assertNull(receiver.tick())
        assertEquals(0, codec.plcCalls)
        receiver.close()
    }

    @Test fun constantZeroSequencePacketsStillDecodeAndPlay() {
        val emitted = mutableListOf<ShortArray>()
        val receiver = NrlAudioReceiver(sink = { samples, _ -> emitted += samples })
        receiver.accept(packet(0, NrlPacketType.VOICE, byteArrayOf(0x55, 0x2a)))
        receiver.accept(packet(0, NrlPacketType.VOICE, byteArrayOf(0x55, 0x2b)))
        receiver.accept(packet(0, NrlPacketType.VOICE, byteArrayOf(0x55, 0x2c)))
        assertEquals(160, receiver.tick()?.size)
        assertEquals(160, receiver.tick()?.size)
        assertEquals(160, receiver.tick()?.size)
        assertEquals(3, emitted.size)
        receiver.close()
    }

    @Test fun sameSpeakerRestartingSequenceAfterIdleGapPlaysCleanly() {
        val emitted = mutableListOf<ShortArray>()
        val receiver = NrlAudioReceiver(sink = { samples, _ -> emitted += samples })
        receiver.accept(packet(100, NrlPacketType.VOICE, byteArrayOf(0x55), callsign = "BH4RPN"))
        receiver.accept(packet(101, NrlPacketType.VOICE, byteArrayOf(0x55), callsign = "BH4RPN"))
        assertEquals(160, receiver.tick()?.size)
        assertEquals(160, receiver.tick()?.size)
        // Simulate 320ms idle gap before speaker keys up again with reset sequence 1, 2
        repeat(16) { assertNull(receiver.tick()) }
        receiver.accept(packet(1, NrlPacketType.VOICE, byteArrayOf(0x55), callsign = "BH4RPN"))
        receiver.accept(packet(2, NrlPacketType.VOICE, byteArrayOf(0x55), callsign = "BH4RPN"))
        assertEquals(160, receiver.tick()?.size)
        assertEquals(160, receiver.tick()?.size)
        assertEquals(4, emitted.size)
        receiver.close()
    }

    private fun packet(sequence: Int, type: NrlPacketType, payload: ByteArray, callsign: String = "N0CALL") =
        NrlPacket(type, sequence, callsign, 1, payload)
}

private class FakeOpus : OpusCodec {
    var plcCalls = 0
    var closed = false
    override fun encode(pcm: ShortArray): ByteArray = error("not used")
    override fun decode(packet: ByteArray): ShortArray {
        if (packet.isEmpty()) { plcCalls++; return ShortArray(320) }
        return ShortArray(packet.size) { packet[it].toShort() }
    }
    override fun close() { closed = true }
}
