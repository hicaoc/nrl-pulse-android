package com.nrlptt.pttapp.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Mdc1200EncoderTest {
    @Test
    fun generatesReferenceLengthAndAudibleSamples() {
        val samples = Mdc1200Encoder(sampleRate = 16000, preambleRepeat = 10, unitId = 0x1234).samples()
        assertEquals(3841, samples.size)
        assertTrue(samples.any { it != 0.toShort() })
    }
}
