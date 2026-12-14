package com.nrlptt.pttapp.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DmrDFrameTest {
    @Test fun fixedFrameExtractsMetadataQualityAndAmbe() {
        val frame = DmrDFrame.parse(makeFrame())
        assertEquals(0xa5, frame.sequence)
        assertEquals(0x012345, frame.sourceId)
        assertEquals(0x6789ab, frame.destinationId)
        assertEquals(0x11223344, frame.repeaterId)
        assertEquals(0xefbeadde, frame.streamId)
        assertEquals(1, frame.slot)
        assertTrue(frame.isGroupCall)
        assertFalse(frame.isPrivateCall)
        assertTrue(frame.isVoice)
        assertEquals(0x5a, frame.ber)
        assertEquals(0xc3, frame.rssi)
        assertEquals(33, frame.payload.size)
        assertEquals(3, frame.ambeFrames.size)
        val expected = frame.payload.copyOfRange(0, 13) + byteArrayOf(((frame.payload[13].toInt() and 0xf0) or (frame.payload[19].toInt() and 0x0f)).toByte()) + frame.payload.copyOfRange(20, 33)
        assertArrayEquals(expected, frame.ambeFrames.reduce { a, b -> a + b })
    }

    @Test fun controlBitsAndDataTypesMatchReference() {
        val private = DmrDFrame.parse(makeFrame(0xd1))
        assertEquals(2, private.slot)
        assertTrue(private.isPrivateCall)
        assertEquals(1, private.dataType)
        assertTrue(DmrDFrame.parse(makeFrame(0x21)).isHeader)
        val end = DmrDFrame.parse(makeFrame(0xa2))
        assertTrue(end.isEndOfTransmission)
        assertFalse(end.isVoice)
        assertEquals(2, end.slot)
    }

    @Test fun malformedFramesAreRejected() {
        listOf(ByteArray(0), makeFrame().copyOf(54), makeFrame() + 0, makeFrame().drop(4).toByteArray()).forEach {
            assertTrue(runCatching { DmrDFrame.parse(it) }.isFailure)
        }
        val wrong = makeFrame().also { "XXXX".toByteArray().copyInto(it) }
        assertTrue(runCatching { DmrDFrame.parse(wrong) }.isFailure)
    }
}

internal fun makeFrame(control: Int = 0x10): ByteArray = ByteArray(55).also { packet ->
    "DMRD".toByteArray().copyInto(packet)
    packet[4] = 0xa5.toByte()
    byteArrayOf(0x01, 0x23, 0x45).copyInto(packet, 5)
    byteArrayOf(0x67, 0x89.toByte(), 0xab.toByte()).copyInto(packet, 8)
    byteArrayOf(0x11, 0x22, 0x33, 0x44).copyInto(packet, 11)
    packet[15] = control.toByte()
    byteArrayOf(0xde.toByte(), 0xad.toByte(), 0xbe.toByte(), 0xef.toByte()).copyInto(packet, 16)
    repeat(33) { packet[20 + it] = (it * 37 + 11).toByte() }
    packet[53] = 0x5a
    packet[54] = 0xc3.toByte()
}
