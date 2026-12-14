package com.nrlptt.pttapp.codec

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class ImaAdpcmCodecTest {
    @Test fun testIMAADPCMZeroVector() {
        val encodeState = ImaAdpcmState()
        val encoded = ImaAdpcmCodec.encode(ShortArray(640), encodeState)
        assertArrayEquals(ByteArray(320), encoded)
        val decodeState = ImaAdpcmState()
        assertArrayEquals(ShortArray(640), ImaAdpcmCodec.decode(encoded, decodeState))
        assertEquals(encodeState, decodeState)
    }

    @Test fun testIMAADPCMDecodeReferenceNibbleOrder() {
        val payload = ByteArray(320)
        payload[0] = 0x77
        val decoded = ImaAdpcmCodec.decode(payload, ImaAdpcmState())
        assertArrayEquals(shortArrayOf(11, 41), decoded.copyOfRange(0, 2))
    }

    @Test fun testIMAADPCMEncodeReferencePrefix() {
        val state = ImaAdpcmState()
        val encoded = ImaAdpcmCodec.encode(ShortArray(640) { 1000 }, state)
        assertEquals(0x77, encoded[0].toInt() and 0xff)
        val decodeState = ImaAdpcmState()
        val decoded = ImaAdpcmCodec.decode(encoded, decodeState)
        assertArrayEquals(shortArrayOf(11, 41), decoded.copyOfRange(0, 2))
        assertEquals(state, decodeState)
    }

    @Test fun testIMAADPCMSineRoundTrip() {
        val samples = ShortArray(640) { (sin(it * 0.1) * 8000).toInt().toShort() }
        val encodeState = ImaAdpcmState()
        val encoded = ImaAdpcmCodec.encode(samples, encodeState)
        val decodeState = ImaAdpcmState()
        val decoded = ImaAdpcmCodec.decode(encoded, decodeState)
        assertEquals(640, decoded.size)
        assertEquals(encodeState, decodeState)
        assertTrue(abs(decoded[0] - samples[0]) < 64)
    }

    @Test fun testIMAADPCMRejectsMalformedInputAndState() {
        assertTrue(runCatching { ImaAdpcmCodec.encode(ShortArray(639), ImaAdpcmState()) }.isFailure)
        assertTrue(runCatching { ImaAdpcmCodec.encode(ShortArray(641), ImaAdpcmState()) }.isFailure)
        assertTrue(runCatching { ImaAdpcmCodec.decode(ByteArray(319), ImaAdpcmState()) }.isFailure)
        assertTrue(runCatching { ImaAdpcmCodec.decode(ByteArray(320), ImaAdpcmState(index = 89)) }.isFailure)
    }
}
