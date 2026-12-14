package com.nrlptt.pttapp.codec

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TonePrimitivesTest {
    @Test fun testMDCEncoderMatchesReferencePCMVectors() {
        val samples8k = Mdc1200Encoder(8000, unitId = 0x1234).samples()
        assertEquals(1921, samples8k.size)
        assertEquals("174c21cbda958e00058d7d41d6e080eee404fddae1fef70fbb576629e14923f5", hash(samples8k))
        val samples16k = Mdc1200Encoder(16000, unitId = 0x1234).samples()
        assertEquals(3841, samples16k.size)
        assertEquals("1a1aa5ba5a423f0a67126e4840bcfd0cce5b10935d0cbd22fd1eaaba78948dbb", hash(samples16k))
        val frames = TailToneEncoder.framesG711(samples8k, 8000)
        val combined = frames.fold(ByteArray(0)) { result, frame -> result + frame }
        assertArrayEquals(G711Codec().encode(samples8k), combined.copyOfRange(0, samples8k.size))
    }

    @Test fun testDTMFContentCanBeEditedAndGeneratesDualTonePCM() {
        assertEquals("1A#2", DtmfGenerator.normalize("1a#-x2"))
        val samples = DtmfGenerator.samples("1A#2")
        assertEquals(4 * 3520, samples.size)
        assertTrue(samples.any { it != 0.toShort() })
    }

    @Test fun testCWGenerationNormalizationSpeedFrequencyAndSmoothBoundaries() {
        assertEquals("CQDE BH4RPN", CwMorseGenerator.normalize("cq中#de bh4rpn"))
        assertEquals(".-", CwMorseGenerator.pattern('a'))
        assertEquals("-----", CwMorseGenerator.pattern('0'))
        assertEquals(60, CwMorseGenerator.normalize("A".repeat(65)).length)
        val slow = CwMorseGenerator.samples("CQ DE BH4RPN", frequency = 500.0, wordsPerMinute = 10)
        val fast = CwMorseGenerator.samples("CQ DE BH4RPN", wordsPerMinute = 20)
        assertTrue(slow.size > fast.size)
        val dot = CwMorseGenerator.samples("E")
        assertEquals(0, dot.first().toInt())
        assertEquals(0, dot.last().toInt())
        assertTrue(abs(dot.average()) < 0.1)
        assertTrue(maxOf(abs(dot[1] - dot[0]), abs(dot.last() - dot[dot.lastIndex - 1])) < 100)
        assertTrue(dot.copyOfRange(200, 760).any { abs(it.toInt()) > 14000 })
    }

    @Test fun testPreparedCacheReusesFramesAndRejectsStalePreparation() {
        val cache = TailTonePreparedCache()
        val key = TailTonePreparedKey(ToneNetwork.DMR, TailToneEncoding.AMBE, "clip")
        val initial = cache.currentGeneration
        cache.store(listOf(byteArrayOf(1, 2, 3)), key, initial)
        assertArrayEquals(byteArrayOf(1, 2, 3), cache.frames(key)?.single())
        val next = cache.beginPreparation()
        assertNull(cache.frames(key))
        cache.store(listOf(byteArrayOf(4)), key, initial)
        assertNull(cache.frames(key))
        cache.store(listOf(byteArrayOf(4, 5)), key, next)
        assertArrayEquals(byteArrayOf(4, 5), cache.frames(key)?.single())
    }

    @Test fun testWAVExportRoundTripsThroughAudioImporter() {
        val samples = shortArrayOf(0, 1, -1, 32767, -32768, 12345)
        val data = WavExporter.data(samples)
        assertArrayEquals(samples, WavDecoder.decode(data).samples)
        assertEquals(16000, WavDecoder.decode(data).sampleRate)
    }

    @Test fun customAudioG711FramesArePadded() {
        val samples = ShortArray(1601) { (it * 17).toShort() }
        val frames = TailToneEncoder.framesG711(samples, 16000)
        assertEquals(kotlin.math.ceil(samples.size / 320.0).toInt(), frames.size)
        assertTrue(frames.all { it.size == 160 })
    }

    private fun hash(samples: ShortArray): String {
        val buffer = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach(buffer::putShort)
        return MessageDigest.getInstance("SHA-256").digest(buffer.array()).joinToString("") { "%02x".format(it) }
    }
}
