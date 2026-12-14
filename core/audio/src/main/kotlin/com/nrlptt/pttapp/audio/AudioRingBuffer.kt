package com.nrlptt.pttapp.audio

import kotlin.math.abs
import kotlin.math.sqrt

class AudioRingBuffer(capacityMs: Int = 600, val sampleRate: Int = 8000) {
    data class Stats(
        val samplesWritten: Long = 0,
        val samplesRead: Long = 0,
        val underrunCount: Long = 0,
        val overrunCount: Long = 0,
        val peakLevel: Float = 0f,
        val rmsLevel: Float = 0f,
    )

    val capacity = capacityMs * sampleRate / 1000
    private val buffer: ShortArray
    private var readIndex = 0
    private var writeIndex = 0
    private var availableCount = 0
    var stats = Stats()
        private set

    init {
        require(capacityMs > 0 && sampleRate > 0)
        buffer = ShortArray(capacity)
    }

    @Synchronized
    fun write(samples: ShortArray): Int {
        if (samples.isEmpty()) return 0
        val retained = if (samples.size > capacity) samples.copyOfRange(samples.size - capacity, samples.size) else samples
        val overflow = (availableCount + retained.size - capacity).coerceAtLeast(0)
        if (overflow > 0) {
            readIndex = (readIndex + overflow) % capacity
            availableCount = (availableCount - overflow).coerceAtLeast(0)
            stats = stats.copy(overrunCount = stats.overrunCount + 1)
        }
        retained.forEach { sample ->
            buffer[writeIndex] = sample
            writeIndex = (writeIndex + 1) % capacity
        }
        availableCount += retained.size
        var sumSquares = 0.0
        var peak = 0
        samples.forEach { sample ->
            sumSquares += sample.toDouble() * sample
            peak = maxOf(peak, abs(sample.toInt()))
        }
        stats = stats.copy(
            samplesWritten = stats.samplesWritten + samples.size,
            peakLevel = peak / 32768f,
            rmsLevel = sqrt(sumSquares / samples.size).toFloat() / 32768f,
        )
        return samples.size
    }

    @Synchronized
    fun read(count: Int): ShortArray {
        require(count >= 0)
        val result = ShortArray(count)
        var actual = 0
        while (actual < count && availableCount > 0) {
            result[actual] = buffer[readIndex]
            readIndex = (readIndex + 1) % capacity
            availableCount--
            actual++
        }
        stats = stats.copy(
            samplesRead = stats.samplesRead + actual,
            underrunCount = stats.underrunCount + if (actual < count) 1 else 0,
        )
        return result
    }

    val available: Int @Synchronized get() = availableCount
    val availableMs: Int get() = available * 1000 / sampleRate
    val freeSpace: Int @Synchronized get() = capacity - availableCount
    val isEmpty: Boolean get() = available == 0

    @Synchronized
    fun clear() {
        readIndex = 0
        writeIndex = 0
        availableCount = 0
    }

    @Synchronized
    fun resetStats() { stats = Stats() }
}
