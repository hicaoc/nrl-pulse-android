package com.nrlptt.pttapp.rig

import com.nrlptt.pttapp.rig.driver.civ.CivCodec
import com.nrlptt.pttapp.rig.driver.civ.CivFrame
import com.nrlptt.pttapp.rig.driver.civ.CivFrameParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CivCodecTest {
    @Test
    fun encodeFrameSupportsStandardAndWakeupPreamble() {
        val standard = CivCodec.encodeFrame(0x5E, 0xE0, 0x03)
        assertArrayEquals(
            byteArrayOf(0xFE.toByte(), 0xFE.toByte(), 0x5E, 0xE0.toByte(), 0x03, 0xFD.toByte()),
            standard,
        )

        val wakeup = CivCodec.encodeFrame(0x94, 0xE0, 0x18, byteArrayOf(0x01), preambleCount = 10)
        assertEquals(15, wakeup.size)
        for (i in 0 until 10) assertEquals(0xFE.toByte(), wakeup[i])
        assertEquals(0x94.toByte(), wakeup[10])
        assertEquals(0xE0.toByte(), wakeup[11])
        assertEquals(0x18.toByte(), wakeup[12])
        assertEquals(0x01.toByte(), wakeup[13])
        assertEquals(0xFD.toByte(), wakeup[14])
    }

    @Test
    fun parserHandlesFragmentedConcatenatedAndNoisyStreams() {
        val parser = CivFrameParser()
        val f1 = CivCodec.encodeFrame(0xE0, 0x5E, 0x03, CivCodec.encodeFrequencyBcd(14_270_000L))
        val f2 = CivCodec.encodeFrame(0xE0, 0x5E, 0x04, byteArrayOf(0x01))
        val noisy = byteArrayOf(0x00, 0x11, 0xFE.toByte()) + f1 + f2

        // Feed in 3-byte chunks to simulate UDP fragmentation.
        val parsed = mutableListOf<CivFrame>()
        var offset = 0
        while (offset < noisy.size) {
            val end = minOf(offset + 3, noisy.size)
            parsed += parser.feed(noisy.copyOfRange(offset, end))
            offset = end
        }
        assertEquals(2, parsed.size)
        assertEquals(0x03, parsed[0].cmd)
        assertEquals(14_270_000L, CivCodec.decodeFrequencyBcd(parsed[0].data))
        assertEquals(0x04, parsed[1].cmd)
        assertArrayEquals(byteArrayOf(0x01), parsed[1].data)
    }

    @Test
    fun frequencyBcdRoundTripsFiveAndFourByteFormats() {
        val samples = listOf(30_000L, 7_050_000L, 14_074_000L, 28_400_125L, 145_000_000L, 435_550_000L)
        samples.forEach { hz ->
            val encoded = CivCodec.encodeFrequencyBcd(hz, bytes = 5)
            assertEquals(5, encoded.size)
            assertEquals(hz, CivCodec.decodeFrequencyBcd(encoded))
        }
        val fourByte = CivCodec.encodeFrequencyBcd(7_050_000L, bytes = 4)
        assertEquals(4, fourByte.size)
        assertEquals(7_050_000L, CivCodec.decodeFrequencyBcd(fourByte))
        assertNull(CivCodec.decodeFrequencyBcd(byteArrayOf(0x0A, 0x00, 0x00, 0x00, 0x00)))
    }

    @Test
    fun levelBcdAndSMeterFormattingWork() {
        listOf(0, 1, 50, 120, 128, 241, 255).forEach { value ->
            val encoded = CivCodec.encodeLevelBcd(value)
            assertEquals(2, encoded.size)
            assertEquals(value, CivCodec.decodeLevelBcd(encoded))
        }
        assertEquals("S0", CivCodec.formatSMeter(0, 120))
        assertEquals("S9", CivCodec.formatSMeter(120, 120))
        assertEquals("S9+60", CivCodec.formatSMeter(241, 120))
    }

    @Test
    fun hexParserAcceptsSpacesPrefixesAndRejectsOddLength() {
        assertArrayEquals(
            byteArrayOf(0xFE.toByte(), 0xFE.toByte(), 0x5E, 0xE0.toByte(), 0x03, 0xFD.toByte()),
            CivCodec.parseHexBytes("FE FE 5E E0 03 FD"),
        )
        assertArrayEquals(
            byteArrayOf(0x19, 0x00),
            CivCodec.parseHexBytes("0x19, 0x00"),
        )
        assertNull(CivCodec.parseHexBytes("ABC"))
    }
}
