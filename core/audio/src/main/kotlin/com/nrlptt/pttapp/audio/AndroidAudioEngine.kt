package com.nrlptt.pttapp.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import java.util.concurrent.atomic.AtomicReference

data class OutputRoutingTarget(
    val device: AudioDeviceInfo? = null,
    val useMediaStream: Boolean = false,
)

class AndroidAudioEngine private constructor(
    context: Context,
    private val routingTargetRef: AtomicReference<OutputRoutingTarget>,
    private val activePlayerRef: AtomicReference<AndroidPcmPlayer?>,
    mixer: UnifiedAudioMixer,
    closeMixerOnClose: Boolean,
    onError: (Throwable) -> Unit,
) : ManagedAudioEngine(
    recorderFactory = { rate -> AndroidPcmRecorder(context, rate) },
    playerFactory = { rate ->
        AndroidPcmPlayer(rate, routingTargetRef.get()) { player ->
            activePlayerRef.compareAndSet(player, null)
        }.also { activePlayerRef.set(it) }
    },
    mixer = mixer,
    closeMixerOnClose = closeMixerOnClose,
    onError = onError,
) {
    constructor(
        context: Context,
        mixer: UnifiedAudioMixer = UnifiedAudioMixer(SharedPreferencesAudioMixerSettings(context)),
        closeMixerOnClose: Boolean = true,
        onError: (Throwable) -> Unit = {},
    ) : this(
        context = context,
        routingTargetRef = AtomicReference(OutputRoutingTarget()),
        activePlayerRef = AtomicReference(null),
        mixer = mixer,
        closeMixerOnClose = closeMixerOnClose,
        onError = onError,
    )

    fun setPreferredOutputDevice(device: AudioDeviceInfo?, useMediaStream: Boolean = false) {
        val target = OutputRoutingTarget(device = device, useMediaStream = useMediaStream)
        routingTargetRef.set(target)
        activePlayerRef.get()?.updateRoutingTarget(target)
    }
}

@SuppressLint("MissingPermission")
private class AndroidPcmRecorder(context: Context, sampleRate: Int) : PcmRecorder {
    private val effects = mutableListOf<AudioEffect>()
    private val record: AudioRecord
    override val audioSessionId: Int
    override val needsSoftwareAgc: Boolean

    init {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("RECORD_AUDIO permission is required")
        }
        val minimum = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) throw IllegalArgumentException("Unsupported capture rate: $sampleRate")
        val bufferBytes = maxOf(minimum, sampleRate / 50 * 2 * 4)
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val voiceComm = runCatching {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferBytes)
                .build()
        }.getOrNull()
        record = if (voiceComm != null && voiceComm.state == AudioRecord.STATE_INITIALIZED) {
            voiceComm
        } else {
            runCatching { voiceComm?.release() }
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.MIC)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferBytes)
                .build()
        }
        check(record.state == AudioRecord.STATE_INITIALIZED) { "AudioRecord could not be initialized" }
        audioSessionId = record.audioSessionId
        enable(AcousticEchoCanceler.isAvailable()) { AcousticEchoCanceler.create(audioSessionId) }
        enable(NoiseSuppressor.isAvailable()) { NoiseSuppressor.create(audioSessionId) }
        val hardwareAgc = enable(AutomaticGainControl.isAvailable()) { AutomaticGainControl.create(audioSessionId) }
        needsSoftwareAgc = !hardwareAgc
    }

    private fun enable(available: Boolean, factory: () -> AudioEffect?): Boolean {
        if (!available) return false
        val effect = runCatching { factory() }.getOrNull() ?: return false
        val enabled = runCatching { effect.enabled = true; effect.enabled }.getOrDefault(false)
        if (enabled) effects += effect else effect.release()
        return enabled
    }

    override fun start() = record.startRecording()
    override fun read(output: ShortArray): Int = record.read(output, 0, output.size, AudioRecord.READ_BLOCKING)
    override fun stop() = record.stop()
    override fun close() {
        effects.forEach { runCatching { it.release() } }
        effects.clear()
        record.release()
    }
}

private class AndroidPcmPlayer(
    private val sampleRate: Int,
    initialTarget: OutputRoutingTarget,
    private val onClosed: (AndroidPcmPlayer) -> Unit,
) : PcmPlayer {
    private val lock = Any()
    @Volatile
    private var closed = false
    private var playing = false
    private var currentTarget: OutputRoutingTarget = initialTarget
    private var track: AudioTrack = createTrack(initialTarget)

    private fun createTrack(target: OutputRoutingTarget): AudioTrack {
        val minimum = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) throw IllegalArgumentException("Unsupported playback rate: $sampleRate")
        val usage = if (target.useMediaStream) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_VOICE_COMMUNICATION
        val built = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minimum, sampleRate / 50 * 2 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        check(built.state == AudioTrack.STATE_INITIALIZED) { "AudioTrack could not be initialized" }
        if (target.device != null) {
            runCatching { built.preferredDevice = target.device }
        }
        return built
    }

    fun updateRoutingTarget(target: OutputRoutingTarget) {
        synchronized(lock) {
            if (closed) return
            val streamChanged = target.useMediaStream != currentTarget.useMediaStream
            currentTarget = target
            if (!streamChanged) {
                runCatching {
                    if (track.state == AudioTrack.STATE_INITIALIZED) {
                        track.preferredDevice = target.device
                    }
                }
            } else {
                // Switching between A2DP (USAGE_MEDIA) and HFP/BLE/Speaker/Earpiece (USAGE_VOICE_COMMUNICATION)
                // requires recreating AudioTrack with the matching AudioAttributes.
                val old = track
                val replacement = runCatching { createTrack(target) }.getOrNull() ?: return
                if (playing) runCatching { replacement.play() }
                track = replacement
                runCatching {
                    old.pause()
                    old.flush()
                    old.stop()
                    old.release()
                }
            }
        }
    }

    override fun start() {
        synchronized(lock) {
            if (closed) return
            playing = true
            track.play()
        }
    }

    override fun write(samples: ShortArray) {
        var offset = 0
        while (offset < samples.size) {
            val current = synchronized(lock) {
                if (closed) return
                track
            }
            val count = runCatching {
                current.write(samples, offset, samples.size - offset, AudioTrack.WRITE_BLOCKING)
            }.getOrDefault(0)
            if (count < 0) {
                // Track may have been swapped during live route change; retry if not closed
                if (synchronized(lock) { closed || track !== current }) continue
                throw IllegalStateException("AudioTrack write failed: $count")
            }
            if (count == 0) break
            offset += count
        }
    }

    override fun stop() {
        synchronized(lock) {
            playing = false
            runCatching {
                track.pause()
                track.flush()
                track.stop()
            }
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            playing = false
            onClosed(this)
            runCatching { track.release() }
        }
    }
}
