package com.nrlptt.pttapp.codec

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class FmoOpusCodecTest {
    @Test fun testFMOOpusUses8kHz40msWithoutChangingExistingCodec() {
        assertEquals(8000, FmoOpusCodec.sampleRate)
        assertEquals(320, FmoOpusCodec.frameSize)
        val codec = FmoOpusCodec()
        val samples = ShortArray(320) { (sin(it * 0.1) * 8000).toInt().toShort() }
        val encoded = codec.encode(samples)
        assertTrue(encoded.isNotEmpty())
        assertEquals(320, codec.decode(encoded).size)
        codec.close()
    }

    @Test fun testFMOOpusRejectsInvalidInputSizes() {
        val codec = FmoOpusCodec()
        assertTrue(runCatching { codec.encode(ShortArray(319)) }.isFailure)
        assertTrue(runCatching { codec.encode(ShortArray(321)) }.isFailure)
        assertTrue(runCatching { codec.decode(ByteArray(0)) }.isFailure)
        assertTrue(runCatching { codec.decode(ByteArray(1501)) }.isFailure)
        codec.close()
    }

    @Test fun testFMOOpusDecoderOnlyCannotEncode() {
        val codec = FmoOpusCodec(decoderOnly = true)
        assertTrue(runCatching { codec.encode(ShortArray(320)) }.isFailure)
        codec.close()
    }
}
