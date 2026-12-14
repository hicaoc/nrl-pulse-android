package com.nrlptt.pttapp.audio

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

fun interface AudioTaskHandle { fun cancel() }

interface AudioTaskScheduler : AutoCloseable {
    fun schedule(delayMs: Long, task: () -> Unit): AudioTaskHandle
    override fun close() {}
}

class DefaultAudioTaskScheduler : AudioTaskScheduler {
    private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "audio-mixer-completion").apply { isDaemon = true }
    }
    override fun schedule(delayMs: Long, task: () -> Unit): AudioTaskHandle {
        val future = executor.schedule(task, delayMs, TimeUnit.MILLISECONDS)
        return AudioTaskHandle { future.cancel(false) }
    }
    override fun close() { executor.shutdownNow() }
}

interface AudioMixerSettings {
    fun gain(source: AudioSource): Float?
    fun setGain(source: AudioSource, gain: Float)
}

class UnifiedAudioMixer(
    private val settings: AudioMixerSettings? = null,
    private val scheduler: AudioTaskScheduler = DefaultAudioTaskScheduler(),
) : AutoCloseable {
    private class SourceState(source: AudioSource, gain: Float) {
        val buffer = AudioFloatRingBuffer(
            capacityMs = if (source == AudioSource.RECORD) 60_000 else 2_000,
            sampleRate = 48_000, initialPacketCount = 1, samplesPerPacket = 960, enableAdaptive = false,
        )
        @Volatile var gain = gain.coerceIn(0.1f, 2f)
        @Volatile var duckFactor = 1f
        @Volatile var muted = false
        var generation = 0L
        val scratch = FloatArray(MIX_FRAME_CAPACITY)
    }

    private val states = AudioSource.entries.associateWith { SourceState(it, settings?.gain(it)?.takeIf(Float::isFinite) ?: 1f) }

    @Synchronized
    fun play(samples: ShortArray, sampleRate: Int, source: AudioSource, onFinish: (() -> Unit)? = null) {
        if (samples.isEmpty() || sampleRate <= 0) return
        val state = states.getValue(source)
        synchronized(state) {
            var start = 0
            while (start < samples.size) {
                val end = minOf(start + sampleRate, samples.size)
                state.buffer.write(resampleTo48kHz(samples.copyOfRange(start, end), sampleRate))
                start = end
            }
            state.generation++
            val generation = state.generation
            if (onFinish != null) {
                scheduler.schedule(samples.size * 1000L / sampleRate) {
                    val active = synchronized(state) { state.generation == generation }
                    if (active) onFinish()
                }
            }
        }
    }

    fun stop(source: AudioSource) {
        val state = states.getValue(source)
        synchronized(state) {
            state.generation++
            state.buffer.clear()
        }
    }

    fun stopAll() = AudioSource.entries.forEach(::stop)

    @Synchronized
    fun setGain(gain: Float, source: AudioSource) {
        if (!gain.isFinite()) return
        val value = gain.coerceIn(0.1f, 2f)
        states.getValue(source).gain = value
        settings?.setGain(source, value)
    }

    fun setDuckMultiplier(multiplier: Float, source: AudioSource) {
        if (!multiplier.isFinite()) return
        states.getValue(source).duckFactor = multiplier.coerceIn(0f, 1f)
    }

    fun setMuted(muted: Boolean, source: AudioSource) { states.getValue(source).muted = muted }
    fun isMuted(source: AudioSource): Boolean = states.getValue(source).muted
    fun gain(source: AudioSource): Float = states.getValue(source).gain
    fun level(source: AudioSource): Float = states.getValue(source).buffer.stats.rmsLevel
    fun stats(source: AudioSource): AudioFloatRingBuffer.Stats = states.getValue(source).buffer.stats
    fun capacity(source: AudioSource): Int = states.getValue(source).buffer.capacity

    fun mix(frameCount: Int): FloatArray = FloatArray(frameCount).also { mixInto(it) }

    fun mixInto(output: FloatArray, frameCount: Int = output.size, offset: Int = 0) {
        require(frameCount >= 0 && offset >= 0 && offset + frameCount <= output.size)
        var frameOffset = 0
        while (frameOffset < frameCount) {
            val count = minOf(MIX_FRAME_CAPACITY, frameCount - frameOffset)
            output.fill(0f, offset + frameOffset, offset + frameOffset + count)
            states.values.forEach { state ->
                state.buffer.readInto(state.scratch, count)
                val gain = if (state.muted) 0f else state.gain * state.duckFactor
                for (index in 0 until count) {
                    val target = offset + frameOffset + index
                    output[target] = (output[target] + state.scratch[index] * gain).coerceIn(-1f, 1f)
                }
            }
            frameOffset += count
        }
    }

    override fun close() {
        stopAll()
        scheduler.close()
    }

    companion object {
        private const val MIX_FRAME_CAPACITY = 1024
        fun resampleTo48kHz(samples: ShortArray, sampleRate: Int): FloatArray {
            if (samples.isEmpty() || sampleRate <= 0) return FloatArray(0)
            val ratio = 48_000.0 / sampleRate
            return FloatArray(kotlin.math.round(samples.size * ratio).toInt()) { index ->
                val position = index / ratio
                val lower = minOf(position.toInt(), samples.lastIndex)
                val upper = minOf(lower + 1, samples.lastIndex)
                val fraction = (position - lower).toFloat()
                (samples[lower] * (1f - fraction) + samples[upper] * fraction) / 32768f
            }
        }
    }
}
