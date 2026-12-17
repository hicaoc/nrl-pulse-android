package com.nrlptt.pttapp.audio

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.sqrt

class AudioFloatRingBuffer {
    data class AdaptiveConfig(
        val minPacketCount: Int = 2,
        val maxPacketCount: Int = 4,
        val samplesPerPacket: Int = 1000,
        val adaptiveWindowSec: Int = 10,
        val underrunThreshold: Int = 3,
        val stableTimeSec: Int = 30,
    )

    data class Stats(
        val samplesWritten: Long = 0,
        val samplesRead: Long = 0,
        val underrunCount: Long = 0,
        val overrunCount: Long = 0,
        val peakLevel: Float = 0f,
        val rmsLevel: Float = 0f,
    )

    val sampleRate: Int
    val capacity: Int
    private val buffer: FloatArray
    private val writeIndex = AtomicInteger()
    private val readIndex = AtomicInteger()
    private val clearTarget = AtomicInteger(-1)
    private val isBuffering = AtomicBoolean(true)
    private val initialSamples: AtomicInteger
    private val underrunFlag = AtomicBoolean()
    private val samplesWritten = AtomicLong()
    private val samplesRead = AtomicLong()
    private val underrunCount = AtomicLong()
    private val overrunCount = AtomicLong()
    @Volatile private var peakLevel = 0f
    @Volatile private var rmsLevel = 0f
    @Volatile private var onUnderrun: (() -> Unit)? = null
    private val adaptiveLock = Any()
    private var adaptiveConfig: AdaptiveConfig? = null
    private var currentPacketCount = 2
    private val underrunTimestamps = mutableListOf<Long>()
    private var stableSince: Long? = null

    constructor(capacityMs: Int = 600, sampleRate: Int = 16000, initialBufferMs: Int = 100) {
        require(capacityMs > 0 && sampleRate > 0 && initialBufferMs >= 0)
        this.sampleRate = sampleRate
        capacity = maxOf(2, (capacityMs.toLong() * sampleRate / 1000).toInt())
        buffer = FloatArray(capacity)
        initialSamples = AtomicInteger((initialBufferMs * sampleRate / 1000).coerceIn(1, capacity - 1))
    }

    constructor(
        capacityMs: Int = 600, sampleRate: Int = 16000,
        initialPacketCount: Int, samplesPerPacket: Int, enableAdaptive: Boolean = true,
    ) {
        require(capacityMs > 0 && sampleRate > 0 && initialPacketCount > 0 && samplesPerPacket > 0)
        this.sampleRate = sampleRate
        capacity = maxOf(2, (capacityMs.toLong() * sampleRate / 1000).toInt())
        buffer = FloatArray(capacity)
        initialSamples = AtomicInteger((initialPacketCount * samplesPerPacket).coerceIn(1, capacity - 1))
        if (enableAdaptive) {
            adaptiveConfig = AdaptiveConfig(
                minPacketCount = initialPacketCount,
                maxPacketCount = initialPacketCount + 4,
                samplesPerPacket = samplesPerPacket,
            )
            currentPacketCount = initialPacketCount
            stableSince = System.currentTimeMillis()
        }
    }

    val stats: Stats get() = Stats(
        samplesWritten.get(), samplesRead.get(), underrunCount.get(), overrunCount.get(), peakLevel, rmsLevel,
    )
    val initialBufferSamples: Int get() = initialSamples.get()

    @Synchronized
    fun write(samples: FloatArray): Int {
        if (samples.isEmpty()) return 0
        val w = writeIndex.get()
        val r = readIndex.get()
        val available = (w - r + capacity) % capacity
        val free = capacity - available - 1
        if (samples.size > free) {
            overrunCount.incrementAndGet()
            return 0
        }
        var next = w
        samples.forEach { sample ->
            buffer[next] = sample
            next = (next + 1) % capacity
        }
        writeIndex.set(next)
        samplesWritten.addAndGet(samples.size.toLong())
        if (isBuffering.get() && availableCount() >= initialSamples.get()) isBuffering.set(false)
        var sumSquares = 0.0
        var peak = 0f
        samples.forEach { sample ->
            sumSquares += sample.toDouble() * sample
            peak = maxOf(peak, abs(sample))
        }
        rmsLevel = sqrt(sumSquares / samples.size).toFloat()
        peakLevel = peak
        if (underrunFlag.compareAndSet(true, false)) processUnderrun()
        return samples.size
    }

    fun read(count: Int): FloatArray {
        val output = FloatArray(count)
        return output.also { readInto(it, count) }
    }

    fun readInto(output: FloatArray, count: Int, offset: Int = 0): Int {
        require(count >= 0 && offset >= 0 && offset + count <= output.size)
        val clear = clearTarget.getAndSet(-1)
        if (clear >= 0) readIndex.set(clear)
        if (isBuffering.get()) {
            output.fill(0f, offset, offset + count)
            return 0
        }
        val r = readIndex.get()
        val w = writeIndex.get()
        val available = (w - r + capacity) % capacity
        val actual = minOf(count, available)
        var next = r
        repeat(actual) { index ->
            output[offset + index] = buffer[next]
            next = (next + 1) % capacity
        }
        output.fill(0f, offset + actual, offset + count)
        readIndex.set(next)
        samplesRead.addAndGet(actual.toLong())
        if (actual < count) {
            // Smoothly ramp the tail to zero on partial underrun to avoid hard click/pop artifacts.
            if (actual >= UNDERRUN_FADE_SAMPLES) {
                val fadeStart = offset + actual - UNDERRUN_FADE_SAMPLES
                for (i in 0 until UNDERRUN_FADE_SAMPLES) {
                    val gain = (UNDERRUN_FADE_SAMPLES - 1 - i).toFloat() / UNDERRUN_FADE_SAMPLES.toFloat()
                    output[fadeStart + i] = output[fadeStart + i] * gain
                }
            }
            underrunCount.incrementAndGet()
            isBuffering.set(true)
            underrunFlag.set(true)
            if (actual == 0) {
                rmsLevel = 0f
                peakLevel = 0f
            }
        }
        return actual
    }

    @Synchronized
    fun flushBuffering() {
        if (availableCount() > 0) isBuffering.set(false)
    }

    private fun availableCount(): Int {
        val w = writeIndex.get()
        val r = readIndex.get()
        return (w - r + capacity) % capacity
    }

    val available: Int get() = availableCount()
    val availableMs: Int get() = available * 1000 / sampleRate
    val freeSpace: Int get() = capacity - available - 1
    val isEmpty: Boolean get() = available == 0

    fun setOnUnderrun(callback: (() -> Unit)?) { onUnderrun = callback }

    @Synchronized
    fun clear() {
        clearTarget.set(writeIndex.get())
        isBuffering.set(true)
        underrunFlag.set(false)
        rmsLevel = 0f
        peakLevel = 0f
    }

    @Synchronized
    fun updateInitialBuffer(packetCount: Int, samplesPerPacket: Int) {
        require(packetCount > 0 && samplesPerPacket > 0)
        initialSamples.set((packetCount * samplesPerPacket).coerceIn(1, capacity - 1))
    }

    fun resetStats() {
        samplesWritten.set(0)
        samplesRead.set(0)
        underrunCount.set(0)
        overrunCount.set(0)
        peakLevel = 0f
        rmsLevel = 0f
    }

    private fun processUnderrun() {
        onUnderrun?.invoke()
        synchronized(adaptiveLock) {
            val config = adaptiveConfig ?: return
            val now = System.currentTimeMillis()
            stableSince = null
            underrunTimestamps += now
            underrunTimestamps.removeAll { it < now - config.adaptiveWindowSec * 1000L }
            if (underrunTimestamps.size >= config.underrunThreshold && currentPacketCount < config.maxPacketCount) {
                currentPacketCount++
                initialSamples.set((currentPacketCount * config.samplesPerPacket).coerceIn(1, capacity - 1))
            }
        }
    }

    fun checkDowngrade(nowMs: Long = System.currentTimeMillis()) {
        synchronized(adaptiveLock) {
            val config = adaptiveConfig ?: return
            if (currentPacketCount <= config.minPacketCount) return
            val stable = stableSince ?: run { stableSince = nowMs; return }
            if (nowMs - stable >= config.stableTimeSec * 1000L) {
                currentPacketCount--
                initialSamples.set((currentPacketCount * config.samplesPerPacket).coerceIn(1, capacity - 1))
                stableSince = nowMs
                underrunTimestamps.clear()
            }
        }
    }

    fun adaptiveStatus(): String? = synchronized(adaptiveLock) {
        val config = adaptiveConfig ?: return@synchronized null
        val milliseconds = initialSamples.get() * 1000 / sampleRate
        val mode = if (currentPacketCount == config.minPacketCount) "低延迟" else "高稳定"
        "$mode: ${currentPacketCount}包 (${milliseconds}ms)"
    }

    private companion object {
        const val UNDERRUN_FADE_SAMPLES = 64
    }
}
