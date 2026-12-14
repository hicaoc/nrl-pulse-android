package com.nrlptt.pttapp.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class DspPrimitivesTest {
    @Test
    fun agcRaisesAudibleSignalWithoutAmplifyingSilence() {
        val agc = AudioAgc(sampleRate = 16000f)
        val speech = FloatArray(320) { sin(it * 0.1f) * 1000f }
        repeat(3) { agc.processed(speech) }
        val output = agc.processed(speech)
        assertTrue(agc.gain > 1)
        assertTrue(output.map { abs(it) }.average() > speech.map { abs(it) }.average())
        val silent = agc.processed(FloatArray(320))
        assertTrue(silent.all { it == 0f })
        assertTrue(agc.gain <= 3f)
    }

    @Test
    fun agcResetMatchesFreshProcessor() {
        val used = AudioAgc()
        val fresh = AudioAgc()
        val samples = FloatArray(320) { if (it % 2 == 0) 8000f else -8000f }
        used.processed(samples)
        used.reset()
        assertArrayEquals(fresh.processed(samples), used.processed(samples))
    }

    @Test
    fun lowPassRemovesHighFrequencyAndHighPassRemovesDc() {
        val low = BiquadFilter().apply { configureLowpass(300f, 0.7071f, 16000f) }
        val high = BiquadFilter().apply { configureHighpass(1000f, 0.7071f, 16000f) }
        val lowOutput = low.processed(FloatArray(800) { sin(2 * Math.PI * 5000 * it / 16000).toFloat() })
        assertTrue(rms(lowOutput.copyOfRange(400, 800)) < 0.1f)
        assertTrue(abs(high.processed(FloatArray(800) { 1f }).last()) < 0.001f)
    }

    @Test
    fun softLimiterReducesExcessivePeak() {
        val limiter = SoftLimiter(threshold = 0.76f, ratio = 8f, kneeWidth = 0.15f, sampleRate = 16000f)
        val result = limiter.processed(FloatArray(320) { 2f })
        assertTrue(result.last() < 2f)
        limiter.reset()
        assertArrayEquals(FloatArray(320) { 0.1f }, limiter.processed(FloatArray(320) { 0.1f }))
    }

    @Test
    fun multibandProcessorIsFiniteAndResetRemovesTransmissionHistory() {
        val processor = MultibandAudioProcessor()
        val input = FloatArray(320) { sin(it * 0.2f) * 0.2f }
        val output = processor.processed(input)
        assertTrue(output.all { it.isFinite() && abs(it) <= 1f })
        assertTrue(output.any { abs(it) > 0.001f })
        processor.reset()
        val fresh = MultibandAudioProcessor()
        assertArrayEquals(fresh.processed(input), processor.processed(input))
    }

    @Test
    fun emptyAudioDoesNotChangeDspState() {
        val processor = MultibandAudioProcessor()
        val reference = MultibandAudioProcessor()
        processor.processed(FloatArray(0))
        val tone = FloatArray(320) { sin(it * 0.1f) * 0.2f }
        assertArrayEquals(reference.processed(tone), processor.processed(tone))
    }

    private fun rms(samples: FloatArray): Float = sqrt(samples.sumOf { it * it.toDouble() }.toFloat() / samples.size)
}


private fun assertArrayEquals(expected: FloatArray, actual: FloatArray) =
    org.junit.Assert.assertArrayEquals(expected, actual, 0f)
