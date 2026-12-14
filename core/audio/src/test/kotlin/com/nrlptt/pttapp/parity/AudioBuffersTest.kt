package com.nrlptt.pttapp.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioBuffersTest {
    @Test
    fun pcmBufferDropsOldestSamplesOnOverflow() {
        val buffer = AudioRingBuffer(capacityMs = 4, sampleRate = 1000)
        assertEquals(3, buffer.write(shortArrayOf(1, 2, 3)))
        assertEquals(3, buffer.write(shortArrayOf(4, 5, 6)))
        assertArrayEquals(shortArrayOf(3, 4, 5, 6), buffer.read(4))
        assertEquals(1, buffer.stats.overrunCount)
        assertEquals(0, buffer.stats.underrunCount)
    }

    @Test
    fun floatBufferWaitsForInitialBufferAndRejectsOversizedWrites() {
        val buffer = AudioFloatRingBuffer(capacityMs = 10, sampleRate = 1000, initialBufferMs = 4)
        assertArrayEquals(FloatArray(2), buffer.read(2))
        buffer.write(floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f))
        assertArrayEquals(floatArrayOf(0.1f, 0.2f), buffer.read(2))
        val before = buffer.stats.samplesWritten
        assertEquals(0, buffer.write(FloatArray(20) { 0.5f }))
        assertEquals(before, buffer.stats.samplesWritten)
        assertEquals(1, buffer.stats.overrunCount)
    }

    @Test
    fun clearTakesEffectBeforeTheNextRead() {
        val buffer = AudioFloatRingBuffer(capacityMs = 10, sampleRate = 1000, initialBufferMs = 1)
        buffer.write(floatArrayOf(0.25f))
        buffer.clear()
        assertArrayEquals(FloatArray(2), buffer.read(2))
    }

    @Test
    fun repeatedUnderrunsIncreaseInitialBufferWithinConfiguredBounds() {
        val buffer = AudioFloatRingBuffer(
            capacityMs = 100, sampleRate = 1000, initialPacketCount = 2,
            samplesPerPacket = 10,
        )
        buffer.write(FloatArray(20))
        repeat(3) {
            buffer.read(30)
            buffer.write(FloatArray(20))
        }
        assertEquals(30, buffer.initialBufferSamples)
        buffer.updateInitialBuffer(packetCount = 100, samplesPerPacket = 10)
        assertEquals(99, buffer.initialBufferSamples)
    }

    @Test
    fun emptyWritesDoNotChangeLevels() {
        val buffer = AudioRingBuffer(capacityMs = 10, sampleRate = 1000)
        buffer.write(shortArrayOf(1000, -1000))
        buffer.write(ShortArray(0))
        assertTrue(buffer.stats.peakLevel > 0)
        assertTrue(buffer.stats.rmsLevel > 0)
        buffer.resetStats()
        assertEquals(0, buffer.stats.samplesWritten)
    }
}


private fun assertArrayEquals(expected: FloatArray, actual: FloatArray) =
    org.junit.Assert.assertArrayEquals(expected, actual, 0f)
