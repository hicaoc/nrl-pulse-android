package com.nrlptt.pttapp.codec

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeCodecTest {
    private fun referencePcm(frame: Int): ShortArray = ShortArray(160) { index ->
        val t = frame * 160 + index
        var value = ((t * 197 + (t % 17) * 613 + frame * 1237) % 30001) - 15000
        value += ((t % 29) - 14) * 173
        value.coerceIn(-32768, 32767).toShort()
    }

    @Test
    fun ambeJniMatchesAllReferenceFrames() {
        val expected = listOf(
            "b9e881526173002a6b", "b9e881526173002a6b", "b9e881526173002a6b",
            "d8934356b9fd54ed85", "f9914113fcf8529cb1", "f8936071fbbc55e8b2",
        ).map(::hex)
        NativeAmbePlusCodec().use { codec ->
            expected.forEachIndexed { frame, ambe ->
                assertArrayEquals("frame $frame", ambe, codec.encode(referencePcm(frame)))
            }
        }
    }

    @Test
    fun ambeJniRetainsDecoderStateAndValidatesLengths() {
        val codec = NativeAmbePlusCodec()
        val frames = listOf(
            "b9e881526173002a6b", "b9e881526173002a6b", "b9e881526173002a6b",
            "d8934356b9fd54ed85", "f9914113fcf8529cb1", "f8936071fbbc55e8b2",
        ).map(::hex)
        frames.take(5).forEach { codec.decode(it) }
        val continuous = codec.decode(frames[5])
        val reset = NativeAmbePlusCodec().use { it.decode(frames[5]) }
        assertEquals(160, continuous.size)
        assertFalse(continuous.contentEquals(reset))
        listOf(0, 1, 159, 161, 320).forEach { length ->
            assertTrue("PCM samples=$length", runCatching { codec.encode(ShortArray(length)) }.isFailure)
        }
        listOf(0, 1, 8, 10, 27).forEach { length ->
            assertTrue("AMBE bytes=$length", runCatching { codec.decode(ByteArray(length)) }.isFailure)
        }
        codec.close()
        assertTrue(runCatching { codec.decode(frames[0]) }.isFailure)
    }

    @Test
    fun opusJniSupportsRoundTripPlcDecoderOnlyAndClose() {
        val pcm = ShortArray(320) { ((it * 197) % 30001 - 15000).toShort() }
        val codec = NativeOpusCodec()
        val packet = codec.encode(pcm)
        val decoded = codec.decode(packet)
        assertTrue(packet.isNotEmpty())
        assertEquals(320, decoded.size)
        assertTrue(decoded.any { it != 0.toShort() })
        assertEquals(320, codec.decode(ByteArray(0)).size)
        assertTrue(runCatching { codec.encode(ShortArray(319)) }.isFailure)
        codec.close()
        assertTrue(runCatching { codec.decode(packet) }.isFailure)

        val decoderOnly = NativeOpusCodec(decoderOnly = true)
        assertTrue(runCatching { decoderOnly.encode(pcm) }.isFailure)
        decoderOnly.close()
    }

    private fun hex(value: String): ByteArray = ByteArray(value.length / 2) {
        value.substring(it * 2, it * 2 + 2).toInt(16).toByte()
    }
}
