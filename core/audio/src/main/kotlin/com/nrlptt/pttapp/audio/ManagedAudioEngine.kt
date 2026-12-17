package com.nrlptt.pttapp.audio

import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import kotlin.math.roundToInt
import kotlin.math.sqrt

interface PcmRecorder : AutoCloseable {
    val audioSessionId: Int
    val needsSoftwareAgc: Boolean get() = false
    fun start()
    fun read(output: ShortArray): Int
    fun stop()
    override fun close()
}

interface PcmPlayer : AutoCloseable {
    val isHealthy: Boolean get() = true
    fun start()
    fun write(samples: ShortArray)
    fun recover() {}
    fun stop()
    override fun close()
}

open class ManagedAudioEngine(
    private val recorderFactory: (Int) -> PcmRecorder,
    private val playerFactory: (Int) -> PcmPlayer,
    val mixer: UnifiedAudioMixer = UnifiedAudioMixer(),
    private val closeMixerOnClose: Boolean = true,
    private val onError: (Throwable) -> Unit = {},
) : AudioEngine {
    val sessionState = AudioSessionState()
    private val lock = Any()
    private val captureExecutor = Executors.newSingleThreadExecutor(namedThread("audio-capture"))
    private val playbackExecutor = Executors.newSingleThreadExecutor(namedThread("audio-playback"))
    private var recorder: PcmRecorder? = null
    private val releasedRecorders = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<PcmRecorder, Boolean>())
    private var player: PcmPlayer? = null
    private var captureGeneration = 0L
    private var captureSampleRate = 16_000
    private var microphoneGain = 1f
    private var captureLevel: ((Float) -> Unit)? = null
    private var softwareAgc: AudioAgc? = null
    @Volatile private var closed = false
    @Volatile var silentKeepAliveDither = false
    @Volatile final override var isTransmitting = false
        private set
    val captureRate: Int get() = captureSampleRate
    override val isRunning: Boolean get() = sessionState.isRunning

    fun isPlaybackHealthy(): Boolean = synchronized(lock) {
        sessionState.isRunning && !closed && (player?.isHealthy == true)
    }

    fun recoverPlayback() {
        val active = synchronized(lock) { if (closed) null else player }
        if (active != null) {
            runCatching { active.recover() }
        } else if (!closed) {
            runCatching { start() }
        }
    }

    fun setCaptureSampleRate(rate: Int) {
        require(rate in listOf(8000, 16000, 48000))
        check(!isTransmitting) { "Stop transmission before changing capture rate" }
        captureSampleRate = rate
    }

    fun setMicrophoneGain(gain: Float) {
        require(gain.isFinite())
        microphoneGain = gain.coerceIn(0.1f, 2f)
    }

    fun setSoftwareAgc(enabled: Boolean) {
        softwareAgc = if (enabled) AudioAgc(sampleRate = captureSampleRate.toFloat()) else null
    }

    fun setCaptureLevelListener(listener: ((Float) -> Unit)?) { captureLevel = listener }

    override fun start() {
        val activePlayer: PcmPlayer
        synchronized(lock) {
            if (closed) throw IllegalStateException("Audio engine is closed")
            if (sessionState.isRunning) return
            sessionState.start()
            val output = try {
                playerFactory(48_000).also {
                    player = it
                    it.start()
                }
            } catch (error: Throwable) {
                player = null
                sessionState.stop()
                throw error
            }
            activePlayer = output
        }
        try {
            playbackExecutor.execute {
                elevateAudioThreadPriority()
                val samples = FloatArray(960)
                val pcm = ShortArray(960)
                var ditherToggle = false
                while (sessionState.isRunning && !closed && synchronized(lock) { player === activePlayer }) {
                    mixer.mixInto(samples)
                    var hasSignal = false
                    for (index in samples.indices) {
                        val value = samples[index]
                        val clamped = if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f
                        val converted = (clamped * 32767f).roundToInt().toShort()
                        if (converted != 0.toShort()) hasSignal = true
                        pcm[index] = converted
                    }
                    if (!hasSignal && silentKeepAliveDither) {
                        // Inaudible +/-1 LSB zero-DC dither (-90.3 dBFS) prevents Android AudioFlinger
                        // from auto-suspending a pure-zero AudioTrack during background keep-alive.
                        ditherToggle = !ditherToggle
                        pcm[0] = if (ditherToggle) 1 else -1
                    }
                    runCatching { activePlayer.write(pcm) }.onFailure {
                        if (sessionState.isRunning && synchronized(lock) { player === activePlayer }) onError(it)
                    }
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // Engine is shutting down; ignore cleanly.
        }
    }

    override fun startTransmission(onPcm: (ByteArray) -> Unit) {
        synchronized(lock) {
            if (isTransmitting) return
            val generation = ++captureGeneration
            val input = recorderFactory(captureSampleRate)
            try {
                start()
                recorder = input
                if (input.needsSoftwareAgc && softwareAgc == null) softwareAgc = AudioAgc(sampleRate = captureSampleRate.toFloat())
                input.start()
            } catch (error: Throwable) {
                recorder = null
                releaseRecorder(input)
                throw error
            }
            isTransmitting = true
            val frameSize = captureSampleRate / 50
            try {
                captureExecutor.execute {
                    elevateAudioThreadPriority()
                    val samples = ShortArray(frameSize)
                    try {
                        while (isTransmitting && captureGeneration == generation) {
                            val count = input.read(samples)
                            if (count <= 0) {
                                if (count < 0) break
                                continue
                            }
                            val frame = samples.copyOf(count)
                            var energy = 0.0
                            for (index in frame.indices) {
                                val amplified = (frame[index] * microphoneGain).roundToInt().coerceIn(-32768, 32767).toShort()
                                frame[index] = amplified
                                energy += amplified.toDouble() * amplified
                            }
                            softwareAgc?.let { agc ->
                                val normalized = FloatArray(frame.size) { frame[it].toFloat() }
                                agc.process(normalized)
                                for (index in frame.indices) {
                                    val v = normalized[index]
                                    frame[index] = if (v.isFinite()) v.roundToInt().coerceIn(-32768, 32767).toShort() else 0
                                }
                            }
                            captureLevel?.invoke((sqrt(energy / count) / 32768.0).toFloat().takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f)
                            if (isTransmitting && captureGeneration == generation) onPcm(frame.toPcm16())
                        }
                    } catch (error: Throwable) {
                        if (isTransmitting && captureGeneration == generation) onError(error)
                    } finally {
                        releaseRecorder(input)
                        synchronized(lock) {
                            if (recorder === input) recorder = null
                            if (captureGeneration == generation) isTransmitting = false
                        }
                    }
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                isTransmitting = false
                recorder = null
                releaseRecorder(input)
            }
        }
    }

    override fun stopTransmission() {
        val input: PcmRecorder?
        synchronized(lock) {
            captureGeneration++
            isTransmitting = false
            input = recorder
            recorder = null
        }
        input?.let(::releaseRecorder)
    }

    private fun releaseRecorder(input: PcmRecorder) {
        val ownsRelease = synchronized(lock) { releasedRecorders.add(input) }
        if (ownsRelease) {
            runCatching { input.stop() }
            runCatching { input.close() }
        }
    }

    override fun play(samples: ShortArray, sampleRate: Int, source: AudioSource, onFinish: (() -> Unit)?) {
        if (closed) return
        start()
        mixer.play(samples, sampleRate, source, onFinish)
    }

    override fun playChannel(
        samples: ShortArray,
        sampleRate: Int,
        source: AudioSource,
        channelKey: String,
        onFinish: (() -> Unit)?,
    ) {
        if (closed) return
        start()
        mixer.playChannel(samples, sampleRate, source, channelKey, onFinish)
    }

    override fun stop(source: AudioSource) = mixer.stop(source)
    override fun stopChannel(channelKey: String) = mixer.stopChannel(channelKey)
    override fun hasActiveLiveAudio(): Boolean = mixer.hasBufferedAudio(AudioSource.NRL, AudioSource.DMR, AudioSource.FMO)
    override fun setMuted(source: AudioSource, muted: Boolean) = mixer.setMuted(muted, source)
    override fun isMuted(source: AudioSource): Boolean = mixer.isMuted(source)

    override fun stop() {
        stopTransmission()
        mixer.stopAll()
        synchronized(lock) {
            sessionState.stop()
            runCatching { player?.stop() }
            runCatching { player?.close() }
            player = null
        }
    }

    override fun close() {
        if (closed) return
        stop()
        closed = true
        captureExecutor.shutdownNow()
        playbackExecutor.shutdownNow()
        if (closeMixerOnClose) mixer.close()
    }

    private fun namedThread(name: String) = ThreadFactory { runnable ->
        Thread(runnable, name).apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY
        }
    }

    private fun elevateAudioThreadPriority() {
        runCatching {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
        }
    }
}
