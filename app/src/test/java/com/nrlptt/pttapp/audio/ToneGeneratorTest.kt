package com.nrlptt.pttapp.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToneGeneratorTest {
    @Test
    fun dtmfProducesRequestedDurationAtSixteenKilohertz() {
        val samples = ToneGenerator.dtmf("123", digitMs = 100, pauseMs = 40)
        assertEquals(16_000 * 420 / 1_000, samples.size)
        assertTrue(samples.any { it != 0.toShort() })
    }

    @Test
    fun morseTimingUsesStandardDotUnit() {
        val dot = ToneGenerator.morse("E", wordsPerMinute = 20, frequencyHz = 700)
        assertEquals(16_000 * 60 / 1_000, dot.size)
    }

    @Test
    fun invalidDtmfCharactersAreRejected() {
        val result = runCatching { ToneGenerator.dtmf("12Z") }
        assertTrue(result.isFailure)
    }
}
