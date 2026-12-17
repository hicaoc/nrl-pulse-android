package com.nrlptt.pttapp.audio

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.tanh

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
        val future = try {
            executor.schedule({ runCatching(task) }, delayMs, TimeUnit.MILLISECONDS)
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            return AudioTaskHandle {}
        }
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
    private val liveInitialPacketCount: Int = 1,
    private val enableLiveAdaptive: Boolean = false,
) : AutoCloseable {
    private class SourceControl(gain: Float) {
        @Volatile var gain = gain.coerceIn(0.1f, 2f)
        @Volatile var duckFactor = 1f
        @Volatile var muted = false
    }

    private class ChannelState(
        val source: AudioSource,
        capacityMs: Int,
        initialPacketCount: Int,
        enableAdaptive: Boolean,
        val ignoreSourceMute: Boolean = false,
    ) {
        val buffer = AudioFloatRingBuffer(
            capacityMs = capacityMs,
            sampleRate = 48_000,
            initialPacketCount = initialPacketCount,
            samplesPerPacket = 960,
            enableAdaptive = enableAdaptive,
        )
        var generation = 0L
        var completionHandle: AudioTaskHandle? = null
        var lastResampleSample: Float? = null
        var lastResampleRate: Int = 0
        var lastWriteTimeMs: Long = 0L
        val scratch = FloatArray(MIX_FRAME_CAPACITY)
    }

    private val controls = AudioSource.entries.associateWith { source ->
        SourceControl(settings?.gain(source)?.takeIf(Float::isFinite) ?: 1f)
    }

    private val primaryChannels = AudioSource.entries.associateWith { source ->
        val isLive = source != AudioSource.RECORD
        ChannelState(
            source = source,
            capacityMs = if (source == AudioSource.RECORD) 60_000 else 2_000,
            initialPacketCount = if (isLive) liveInitialPacketCount.coerceAtLeast(1) else 1,
            enableAdaptive = isLive && enableLiveAdaptive,
        )
    }

    private val channels = ConcurrentHashMap<String, ChannelState>().apply {
        primaryChannels.forEach { (source, state) -> put(source.name, state) }
    }

    private fun resolveChannel(source: AudioSource, channelKey: String): ChannelState {
        if (channelKey == source.name) return primaryChannels.getValue(source)
        return channels.computeIfAbsent(channelKey) {
            val isPreview = channelKey == CHANNEL_PREVIEW
            val isLive = source != AudioSource.RECORD && !isPreview
            val capacityMs = if (source == AudioSource.RECORD || isPreview) 60_000 else 2_000
            ChannelState(
                source = source,
                capacityMs = capacityMs,
                initialPacketCount = if (isLive) liveInitialPacketCount.coerceAtLeast(1) else 1,
                enableAdaptive = isLive && enableLiveAdaptive,
                ignoreSourceMute = isPreview,
            )
        }
    }

    fun play(samples: ShortArray, sampleRate: Int, source: AudioSource, onFinish: (() -> Unit)? = null) {
        playChannel(samples, sampleRate, source, channelKey = source.name, onFinish = onFinish)
    }

    fun playChannel(
        samples: ShortArray,
        sampleRate: Int,
        source: AudioSource,
        channelKey: String,
        onFinish: (() -> Unit)? = null,
    ) {
        if (samples.isEmpty() || sampleRate <= 0) return
        val state = resolveChannel(source, channelKey)
        val isOneShotClip = source == AudioSource.RECORD || channelKey == CHANNEL_PREVIEW || onFinish != null

        if (isOneShotClip) {
            // Resample outside all channel locks so long recordings/previews never stall live voice channels.
            val chunks = mutableListOf<FloatArray>()
            var start = 0
            while (start < samples.size) {
                val end = minOf(start + sampleRate, samples.size)
                chunks += resampleTo48kHz(samples.copyOfRange(start, end), sampleRate)
                start = end
            }
            val flushShort = source == AudioSource.RECORD || channelKey == CHANNEL_PREVIEW ||
                chunks.sumOf { it.size } < state.buffer.initialBufferSamples

            synchronized(state) {
                state.completionHandle?.cancel()
                state.completionHandle = null
                state.lastResampleSample = null
                state.lastResampleRate = 0
                chunks.forEach { chunk -> state.buffer.write(chunk) }
                if (flushShort) state.buffer.flushBuffering()
                state.generation++
                val generation = state.generation
                if (onFinish != null) {
                    val delayMs = maxOf(1L, samples.size * 1000L / sampleRate)
                    state.completionHandle = scheduler.schedule(delayMs) {
                        val active = synchronized(state) { state.generation == generation }
                        if (active) onFinish()
                    }
                }
            }
            return
        }

        // Live streaming voice path (20ms packets): maintain cross-frame linear interpolation
        // continuity so 8kHz/16kHz -> 48kHz upsampling has zero step glitches at frame boundaries,
        // and never bypass the initial prebuffer cushion.
        val nowMs = System.currentTimeMillis()
        synchronized(state) {
            state.completionHandle?.cancel()
            state.completionHandle = null
            val continuousPrev = if (
                state.lastResampleRate == sampleRate &&
                nowMs - state.lastWriteTimeMs <= RESAMPLE_CONTINUITY_TIMEOUT_MS
            ) {
                state.lastResampleSample
            } else {
                null
            }
            val resampled = resampleTo48kHzContinuous(samples, sampleRate, continuousPrev)
            state.lastResampleSample = samples.last().toFloat()
            state.lastResampleRate = sampleRate
            state.lastWriteTimeMs = nowMs
            state.buffer.write(resampled)
            state.generation++
        }
    }

    fun stop(source: AudioSource) {
        channels.values.forEach { state ->
            if (state.source == source && !state.ignoreSourceMute) {
                synchronized(state) {
                    state.generation++
                    state.completionHandle?.cancel()
                    state.completionHandle = null
                    state.lastResampleSample = null
                    state.lastResampleRate = 0
                    state.buffer.clear()
                }
            }
        }
    }

    fun stopChannel(channelKey: String) {
        val state = channels[channelKey] ?: return
        synchronized(state) {
            state.generation++
            state.completionHandle?.cancel()
            state.completionHandle = null
            state.lastResampleSample = null
            state.lastResampleRate = 0
            state.buffer.clear()
        }
    }

    fun stopAll() {
        channels.values.forEach { state ->
            synchronized(state) {
                state.generation++
                state.completionHandle?.cancel()
                state.completionHandle = null
                state.lastResampleSample = null
                state.lastResampleRate = 0
                state.buffer.clear()
            }
        }
    }

    fun setGain(gain: Float, source: AudioSource) {
        if (!gain.isFinite()) return
        val value = gain.coerceIn(0.1f, 2f)
        controls.getValue(source).gain = value
        settings?.setGain(source, value)
    }

    fun setDuckMultiplier(multiplier: Float, source: AudioSource) {
        if (!multiplier.isFinite()) return
        controls.getValue(source).duckFactor = multiplier.coerceIn(0f, 1f)
    }

    fun setMuted(muted: Boolean, source: AudioSource) { controls.getValue(source).muted = muted }
    fun isMuted(source: AudioSource): Boolean = controls.getValue(source).muted
    fun gain(source: AudioSource): Float = controls.getValue(source).gain

    fun level(source: AudioSource): Float {
        var peak = 0f
        channels.values.forEach { state ->
            if (state.source == source && !state.ignoreSourceMute) {
                peak = maxOf(peak, state.buffer.stats.rmsLevel)
            }
        }
        return peak
    }

    fun stats(source: AudioSource): AudioFloatRingBuffer.Stats = primaryChannels.getValue(source).buffer.stats
    fun capacity(source: AudioSource): Int = primaryChannels.getValue(source).buffer.capacity
    fun bufferedMs(source: AudioSource): Int = primaryChannels.getValue(source).buffer.availableMs
    fun checkAdaptiveDowngrade(nowMs: Long = System.currentTimeMillis()) {
        channels.values.forEach { it.buffer.checkDowngrade(nowMs) }
    }

    fun hasBufferedAudio(vararg sources: AudioSource): Boolean {
        val targets = if (sources.isEmpty()) AudioSource.entries.toSet() else sources.toSet()
        return channels.values.any { state ->
            state.source in targets && !state.ignoreSourceMute && !state.buffer.isEmpty
        }
    }

    fun mix(frameCount: Int): FloatArray = FloatArray(frameCount).also { mixInto(it) }

    fun mixInto(output: FloatArray, frameCount: Int = output.size, offset: Int = 0) {
        require(frameCount >= 0 && offset >= 0 && offset + frameCount <= output.size)
        var frameOffset = 0
        while (frameOffset < frameCount) {
            val count = minOf(MIX_FRAME_CAPACITY, frameCount - frameOffset)
            output.fill(0f, offset + frameOffset, offset + frameOffset + count)
            channels.values.forEach { state ->
                val read = state.buffer.readInto(state.scratch, count)
                if (read <= 0) return@forEach
                val control = controls.getValue(state.source)
                val muted = !state.ignoreSourceMute && control.muted
                val gain = if (muted) 0f else control.gain * control.duckFactor
                if (gain <= 0f) return@forEach
                for (index in 0 until read) {
                    val target = offset + frameOffset + index
                    output[target] = output[target] + state.scratch[index] * gain
                }
            }
            for (index in 0 until count) {
                val target = offset + frameOffset + index
                output[target] = softLimit(output[target])
            }
            frameOffset += count
        }
    }

    override fun close() {
        stopAll()
        scheduler.close()
    }

    companion object {
        const val CHANNEL_DMR_TS1 = "DMR_TS1"
        const val CHANNEL_DMR_TS2 = "DMR_TS2"
        const val CHANNEL_PREVIEW = "PREVIEW"
        private const val MIX_FRAME_CAPACITY = 1024
        private const val SOFT_KNEE = 0.90f
        private const val RESAMPLE_CONTINUITY_TIMEOUT_MS = 250L

        private fun softLimit(sample: Float): Float {
            val magnitude = abs(sample)
            if (magnitude <= SOFT_KNEE) return sample
            val excess = (magnitude - SOFT_KNEE) / (1f - SOFT_KNEE)
            val compressed = SOFT_KNEE + (1f - SOFT_KNEE) * tanh(excess.toDouble()).toFloat()
            return (sign(sample) * compressed).coerceIn(-1f, 1f)
        }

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

        internal fun resampleTo48kHzContinuous(
            samples: ShortArray,
            sampleRate: Int,
            previousSample: Float?,
        ): FloatArray {
            if (samples.isEmpty() || sampleRate <= 0) return FloatArray(0)
            if (sampleRate == 48_000) {
                return FloatArray(samples.size) { samples[it] / 32768f }
            }
            val prev = previousSample ?: samples[0].toFloat()
            val ratio = 48_000.0 / sampleRate
            val outputCount = kotlin.math.round(samples.size * ratio).toInt()
            return FloatArray(outputCount) { index ->
                // Map output index 0..outputCount-1 to continuous input domain (0, samples.size]
                // where 0.0 == prev (last sample of previous frame) and samples.size == samples.last().
                val pos = (index + 1).toDouble() / ratio
                val upperIdx = kotlin.math.ceil(pos).toInt().coerceIn(1, samples.size)
                val lowerIdx = upperIdx - 1
                val fraction = (pos - lowerIdx).toFloat().coerceIn(0f, 1f)
                val lowerVal = if (lowerIdx == 0) prev else samples[lowerIdx - 1].toFloat()
                val upperVal = samples[upperIdx - 1].toFloat()
                (lowerVal * (1f - fraction) + upperVal * fraction) / 32768f
            }
        }
    }
}
