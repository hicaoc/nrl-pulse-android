package com.nrlptt.pttapp.codec

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class G711CodecTest {
    private val codec = G711Codec()

    @Test fun testEncodeDecodeSingle() {
        for (value in shortArrayOf(0, 100, 1000, 10000, -100, -1000, -10000)) {
            assertTrue(abs(value - codec.decode(codec.encode(value))) < 1000)
        }
        assertEquals(0xd5, codec.encode(32767.toShort()).toInt() and 0xff)
        assertEquals(0x55, codec.encode(Short.MIN_VALUE).toInt() and 0xff)
    }

    @Test fun testEncodeDecodeBuffer() {
        val samples = ShortArray(160) { (sin(2 * Math.PI * 400 * it / 8000.0) * 16000).toInt().toShort() }
        assertEquals(160, codec.encode(samples).size)
        assertEquals(160, codec.decode(codec.encode(samples)).size)
    }

    @Test fun testSilenceEncoding() {
        val encoded = codec.encode(0)
        assertEquals(0xd5, encoded.toInt() and 0xff)
        assertTrue(abs(codec.decode(encoded).toInt()) <= 8)
    }

    @Test fun testDataConversion() {
        val samples = shortArrayOf(100, 200, 300, -100, -200, -300)
        val data = ByteArray(samples.size * 2)
        samples.forEachIndexed { index, sample ->
            data[index * 2] = sample.toByte(); data[index * 2 + 1] = (sample.toInt() shr 8).toByte()
        }
        val encoded = codec.encodeFromData(data)
        assertEquals(samples.size, encoded.size)
        assertEquals(data.size, codec.decodeToData(encoded).size)
    }

    @Test fun testSignPreservation() {
        shortArrayOf(100, 1000, 10000).forEach { assertTrue(codec.decode(codec.encode(it)) > 0) }
        shortArrayOf(-100, -1000, -10000).forEach { assertTrue(codec.decode(codec.encode(it)) < 0) }
    }

    @Test fun testITUReferenceValues() {
        val values = listOf(
            intArrayOf(0, 0xd5, 8), intArrayOf(1, 0xd5, 8), intArrayOf(8, 0xd4, 24),
            intArrayOf(100, 0xd8, 216), intArrayOf(256, 0xcd, 392), intArrayOf(512, 0xf1, 656),
            intArrayOf(1000, 0xe4, 1120), intArrayOf(2000, 0x95, 2112), intArrayOf(4096, 0x85, 4224),
            intArrayOf(8000, 0x8a, 8064), intArrayOf(10000, 0xb6, 9984), intArrayOf(16384, 0xa5, 16896),
            intArrayOf(32767, 0xd5, 8), intArrayOf(-1, 0x55, -8), intArrayOf(-100, 0x58, -216),
            intArrayOf(-1000, 0x64, -1120), intArrayOf(-10000, 0x36, -9984), intArrayOf(-32768, 0x55, -8),
        )
        values.forEach { (pcm, expected, decoded) ->
            assertEquals("pcm=$pcm", expected, codec.encode(pcm.toShort()).toInt() and 0xff)
            assertEquals("pcm=$pcm", decoded, codec.decode(expected.toByte()).toInt())
        }
    }

    @Test fun testBiasEffect() {
        val decoded = codec.decode(codec.encode(100))
        assertTrue(decoded.toInt() != 0)
        assertTrue(abs(decoded - 100) < 200)
    }

    @Test fun testFullRangeSymmetry() {
        shortArrayOf(100, 500, 1000, 5000, 10000, 20000).forEach {
            val positive = codec.encode(it).toInt() and 0xff
            val negative = codec.encode((-it).toShort()).toInt() and 0xff
            assertEquals(0x80, positive xor negative)
        }
    }

    @Test fun exhaustiveByteDecodeHasNoErrors() {
        for (value in 0..255) {
            val decoded = codec.decode(value.toByte()).toInt()
            assertTrue(decoded in Short.MIN_VALUE..Short.MAX_VALUE)
            assertArrayEquals(shortArrayOf(decoded.toShort()), codec.decode(byteArrayOf(value.toByte())))
        }
    }
}
