package com.nrlptt.pttapp.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FmoFrameTest {
    @Test fun crc32AndOpusRoundTripPreserveFullUid() {
        assertEquals(0xcbf43926u, crc32("123456789".toByteArray()))
        val packets = listOf(ByteArray(12) { 0x80.toByte() }, ByteArray(20) { 0x81.toByte() })
        val uid = 43671u + 0x10000u
        val frame = FmoFrame.buildOpus("bg9jyt", uid, 1000u, 1010u, packets, 9)
        val encoded = frame.encode()
        val parsed = FmoFrame.parse(encoded)
        assertEquals("BG9JYT", parsed.callsign)
        assertEquals(uid, parsed.uid)
        assertEquals(1000u, parsed.timestamp1)
        assertEquals(1010u, parsed.timestamp2)
        assertEquals(9, parsed.bufferDepth)
        packets.indices.forEach { assertArrayEquals(packets[it], parsed.opusPackets[it]) }
        assertArrayEquals(encoded, parsed.encode())
    }
    @Test fun adpcmRoundTripAndBlockIndexes() {
        val payloads = listOf(ByteArray(328) { 0xaa.toByte() }, ByteArray(328) { 0xbb.toByte() })
        val parsed = FmoFrame.parse(FmoFrame.buildAdpcm("BD4VKI", 7u, 2000u, 2030u, payloads, 0).encode())
        assertEquals(listOf(1, 2), parsed.blocks.map(FmoRawBlock::index))
        payloads.indices.forEach { assertArrayEquals(payloads[it], parsed.adpcmPayloads[it]) }
    }
    @Test fun rejectsShortBadCrcLengthCountAndInnerBlock() {
        assertTrue(runCatching { FmoFrame.parse(ByteArray(63)) }.isFailure)
        val encoded = FmoFrame.buildOpus("TEST", 1u, 0u, 0u, listOf(ByteArray(30)), 9).encode()
        val crc = encoded.copyOf().also { it[36] = (it[36].toInt() xor 0xff).toByte() }
        val total = encoded.copyOf().also { it[30] = (it[30].toInt() xor 1).toByte() }
        val inner = encoded.copyOf().also { it[73] = 0 }
        val count = encoded.copyOf().also { it[34] = 2 }
        listOf(crc, total, inner, count, encoded.dropLast(1).toByteArray(), encoded + 0).forEach {
            assertTrue(runCatching { FmoFrame.parse(it) }.isFailure)
        }
    }
    @Test fun callsignSsidEightBytePaddingAndInvalidLength() {
        assertEquals("B1AB", FmoFrame.parse(FmoFrame.buildOpus("B1AB-7", 1u, 0u, 0u, listOf(ByteArray(30)), 9).encode()).callsign)
        val encoded = FmoFrame.buildOpus("BG7RXQAB", 2872u, 1000u, 1020u, listOf(ByteArray(30)), 9).encode()
        assertArrayEquals("BG7RXQAB".toByteArray(), encoded.copyOfRange(10, 18))
        listOf("BG7RXQABC", "INTERNATIONAL-7", "-7").forEach {
            assertTrue(runCatching { FmoFrame.buildOpus(it, 1u, 0u, 0u, listOf(ByteArray(30)), 9).encode() }.isFailure)
        }
        val paddedFrame = FmoFrame.buildOpus("B1AB", 1u, 0u, 0u, listOf(ByteArray(30)), 9).encode()
        listOf(byteArrayOf(0x20, 0x20), byteArrayOf(0x20, 0), byteArrayOf(0x0d, 0)).forEach { suffix ->
            val packet = paddedFrame.copyOf().also { suffix.copyInto(it, 14) }
            assertEquals("B1AB", FmoFrame.parse(packet).callsign)
        }
    }
    @Test fun invalidPayloadsAndMarkerVariants() {
        assertTrue(runCatching { FmoFrame.buildOpus("TEST", 1u, 0u, 0u, listOf(ByteArray(0)), 0) }.isFailure)
        assertTrue(runCatching { FmoFrame.buildAdpcm("TEST", 1u, 0u, 0u, listOf(ByteArray(327)), 0) }.isFailure)
        val payload = byteArrayOf(0x10) + ByteArray(64) { 0x2a }
        val encoded = FmoFrame.buildOpus("BG7RXQ", 2872u, 1000u, 1020u, listOf(payload), 0).encode()
        assertEquals(145, encoded.size)
        listOf(byteArrayOf(0, 0, 0, 0, 0), byteArrayOf(1, 0, 0, 0, 0)).forEach { marker ->
            val packet = replacingMarker(encoded, marker)
            assertArrayEquals(payload, FmoFrame.parse(packet).opusPackets.single())
        }
        assertTrue(runCatching { FmoFrame.parse(replacingMarker(encoded, byteArrayOf(1, 2, 3, 4, 5))) }.isFailure)
    }
    private fun replacingMarker(encoded: ByteArray, marker: ByteArray): ByteArray = encoded.copyOf().also {
        marker.copyInto(it, 75)
        le32Test(crc32(it.copyOfRange(64, it.size)).toLong()).copyInto(it, 36)
    }
    private fun le32Test(value: Long) = ByteArray(4) { (value shr (it * 8)).toByte() }
}
