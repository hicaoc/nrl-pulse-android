package com.nrlptt.pttapp.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class G711CodecTest {
    @Test
    fun alawSilenceUsesStandardEncodedValue() {
        assertEquals(0xd5, G711Codec.encodeALaw(0).toInt() and 0xff)
        assertEquals(-8, G711Codec.decodeALaw(0x55.toByte()).toInt())
    }

    @Test
    fun alawRoundTripRemainsCloseToOriginalAmplitude() {
        for (sample in shortArrayOf(-30000, -8000, -1000, 1000, 8000, 30000)) {
            val decoded = G711Codec.decodeALaw(G711Codec.encodeALaw(sample))
            assertTrue("sample=$sample decoded=$decoded", kotlin.math.abs(sample - decoded) < 1200)
        }
    }

    @Test
    fun pcmBufferEncodesOneBytePerSample() {
        val encoded = G711Codec.encodeALaw(ShortArray(160) { (it * 100).toShort() })
        assertEquals(160, encoded.size)
        assertEquals(160, G711Codec.decodeALaw(encoded).size)
    }
}
