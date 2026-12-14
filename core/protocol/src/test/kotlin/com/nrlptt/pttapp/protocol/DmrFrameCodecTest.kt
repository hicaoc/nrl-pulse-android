package com.nrlptt.pttapp.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DmrFrameCodecTest {
    private val parameters = DmrFrameParameters(0x012345, 0x6789ab, 0x11223344, 0x01020304, 2, 9)
    private val ambe = hex("99caa0700550352a6ba8f8a2720754652a6bddc48253706559e3ef")

    @Test fun headerMatchesDroidStarReference() {
        assertHex("444d5244000123456789ab11223344a1040302010983283a423826189991f043a46d5d7f77fd757159f047384031abe30a8573833f0000", DmrFrameCodec.voiceLcHeader(parameters))
    }

    @Test fun sixBurstSuperframeMatchesDroidStarReference() {
        val expected = listOf(
            "444d5244010123456789ab11223344900403020199caa0700550352a6ba8f8a27207f7d5dd57dfd754652a6bddc48253706559e3ef0000",
            "444d5244020123456789ab11223344810403020199caa0700550352a6ba8f8a2720931b030927de754652a6bddc48253706559e3ef0000",
            "444d5244030123456789ab11223344820403020199caa0700550352a6ba8f8a272097390905333b754652a6bddc48253706559e3ef0000",
            "444d5244040123456789ab11223344830403020199caa0700550352a6ba8f8a2720973022283c3b754652a6bddc48253706559e3ef0000",
            "444d5244050123456789ab11223344840403020199caa0700550352a6ba8f8a2720950327362448754652a6bddc48253706559e3ef0000",
            "444d5244060123456789ab11223344850403020199caa0700550352a6ba8f8a27209100000000ad754652a6bddc48253706559e3ef0000",
        )
        expected.forEachIndexed { burst, value ->
            val frame = DmrFrameCodec.voiceBurst(ambe, burst, burst + 1, parameters)
            assertHex(value, frame)
            val parsed = DmrDFrame.parse(frame)
            assertArrayEquals(ambe, parsed.ambeFrames.reduce { a, b -> a + b })
            assertEquals(parameters.streamId, parsed.streamId)
        }
    }

    @Test fun terminatorAndFecMatchIndependentReferenceVectors() {
        assertHex("444d5244070123456789ab11223344a20403020109ec28ee4288266099e1f0e3a4ad5d7f77fd75760ce444004751a7a302856a830c0000", DmrFrameCodec.terminator(7, parameters))
        assertHex("17b77d", DmrFrameCodec.rs129Parity(hex("0000006789ab012345")))
        assertHex("918560", DmrFrameCodec.golay2087(hex("910000")))
        assertEquals(0x14, DmrFrameCodec.crc5(hex("0000006789ab012345")))
        assertHex("0983283a423826189991f043800000000000000001f047384031abe30a8573833f", DmrFrameCodec.bptcEncode(hex("0000006789ab012345eb2181")))
    }

    @Test fun invalidInputsAreRejected() {
        assertTrue(runCatching { DmrFrameCodec.voiceBurst(ByteArray(26), 0, 1, parameters) }.isFailure)
        assertTrue(runCatching { DmrFrameCodec.voiceBurst(ambe, 6, 1, parameters) }.isFailure)
        assertTrue(runCatching { DmrFrameCodec.voiceLcHeader(parameters.copy(sourceId = 0x1000000)) }.isFailure)
        assertTrue(runCatching { DmrFrameCodec.voiceLcHeader(parameters.copy(slot = 3)) }.isFailure)
        assertTrue(runCatching { DmrFrameCodec.voiceLcHeader(parameters.copy(colorCode = 16)) }.isFailure)
    }

    private fun assertHex(expected: String, actual: ByteArray) = assertArrayEquals(hex(expected), actual)
}

internal fun hex(value: String): ByteArray = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
