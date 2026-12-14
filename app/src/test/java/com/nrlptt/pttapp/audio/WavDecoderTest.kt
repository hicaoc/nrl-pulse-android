package com.nrlptt.pttapp.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavDecoderTest {
    @Test
    fun readsPcm16DataChunk() {
        val samples = shortArrayOf(1, -2, 300, -400)
        val data = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach(data::putShort)
        val bytes = ByteBuffer.allocate(44 + data.array().size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + data.array().size); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(1); putInt(16000); putInt(32000); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(data.array().size); put(data.array())
        }.array()

        val decoded = WavDecoder.decode(bytes)

        assertArrayEquals(samples, decoded.samples)
        assert(16000 == decoded.sampleRate)
    }
}
