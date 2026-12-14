package com.nrlptt.pttapp.model

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WearProtocolTest {
    @Test fun packetSequenceOrderAndBoundedBackpressure() {
        val packet = WearAudioPacket(7, ByteArray(640) { it.toByte() })
        val decoded = WearAudioPacket.decode(packet.encode())
        assertEquals(7, decoded.sequence)
        assertArrayEquals(packet.pcm, decoded.pcm)
        val buffer = BoundedWearAudioBuffer(8)
        repeat(12) { buffer.offer(WearAudioPacket(it, ByteArray(640))) }
        assertEquals(8, buffer.size())
        assertEquals(4, buffer.poll()?.sequence)
        buffer.offer(WearAudioPacket(12, ByteArray(640)))
        assertEquals(5, buffer.poll()?.sequence)
        buffer.clear()
        assertEquals(0, buffer.size())
        assertTrue(runCatching { WearAudioPacket(1, ByteArray(641)).encode() }.isFailure)
        assertTrue(runCatching { WearAudioPacket.decode(ByteArray(5)) }.isFailure)
    }
}
