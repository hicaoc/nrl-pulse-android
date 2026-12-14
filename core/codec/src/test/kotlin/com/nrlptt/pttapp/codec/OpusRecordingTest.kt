package com.nrlptt.pttapp.codec

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class OpusRecordingTest {
    @Test fun framedRecordingPreservesPacketsAndDecodeOrder() {
        val frames = listOf(byteArrayOf(1, 2), byteArrayOf(3, 4, 5))
        val output = ByteArrayOutputStream()
        frames.forEach { OpusRecording.appendFrame(output, it) }
        val decoded = OpusRecording.frames(output.toByteArray())
        assertEquals(2, decoded.size)
        frames.indices.forEach { assertArrayEquals(frames[it], decoded[it]) }
        val codec = FakeOpus()
        assertArrayEquals(shortArrayOf(1, 2, 3, 4, 5), OpusRecording.decodePcm(output.toByteArray(), codec))
        assertEquals(2, codec.decodeCalls)
    }

    @Test fun legacySinglePacketRemainsReadable() {
        val codec = FakeOpus()
        assertArrayEquals(shortArrayOf(9, 8), OpusRecording.decodePcm(byteArrayOf(9, 8), codec))
        assertEquals(1, codec.decodeCalls)
    }

    @Test fun malformedFramesAreRejectedWithoutPartialDecode() {
        val output = ByteArrayOutputStream()
        OpusRecording.appendFrame(output, byteArrayOf(1, 2, 3))
        val truncated = output.toByteArray().copyOf(output.size() - 1)
        assertTrue(runCatching { OpusRecording.frames(truncated) }.isFailure)
        assertTrue(runCatching { OpusRecording.appendFrame(ByteArrayOutputStream(), ByteArray(0)) }.isFailure)
        assertTrue(runCatching { OpusRecording.appendFrame(ByteArrayOutputStream(), ByteArray(1501)) }.isFailure)
        assertTrue(runCatching { OpusRecording.frames(byteArrayOf(1, 2, 3, 4)) }.isFailure)
    }
}

private class FakeOpus : OpusCodec {
    var decodeCalls = 0
    override fun encode(pcm: ShortArray): ByteArray = error("not used")
    override fun decode(packet: ByteArray): ShortArray {
        decodeCalls++
        return ShortArray(packet.size) { packet[it].toShort() }
    }
    override fun close() {}
}
