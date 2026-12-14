package com.nrlptt.pttapp.codec

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioResamplerTest {
    @Test fun testInputSampleRateControlsResamplingRatio() {
        val output = AudioResampler.resampleAndConvertPCM(
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f), 16_000, 8_000,
        )
        assertArrayEquals(shortArrayOf(0, 16383), output)
    }

    @Test fun testMatchingRatesKeepSamples() {
        val output = AudioResampler.resampleAndConvertPCM(floatArrayOf(0.25f, -0.5f), 16_000, 16_000)
        assertArrayEquals(shortArrayOf(8191, -16383), output)
    }

    @Test fun streamingChunksMatchSingleCall() {
        val input = ShortArray(1600) { ((it % 100) * 100 - 5000).toShort() }
        val whole = AudioResampler(16_000, 48_000).resample(input)
        val chunked = AudioResampler(16_000, 48_000)
        val output = mutableListOf<Short>()
        input.toList().chunked(37).forEach { chunk -> output += chunked.resample(chunk.toShortArray()).toList() }
        assertEquals(whole.size, output.size)
        assertArrayEquals(whole, output.toShortArray())
    }

    @Test fun streamingMatchingRateKeepsExactSamples() {
        val input = shortArrayOf(0, 7, -7, 1000, -1000, 32767, -32768)
        assertArrayEquals(input, AudioResampler(16_000, 16_000).resample(input))
    }

    @Test fun invalidRatesAreRejected() {
        assert(runCatching { AudioResampler(0, 16_000) }.isFailure)
        assert(AudioResampler.resampleAndConvertPCM(floatArrayOf(), 16_000, 8_000).isEmpty())
    }
}
