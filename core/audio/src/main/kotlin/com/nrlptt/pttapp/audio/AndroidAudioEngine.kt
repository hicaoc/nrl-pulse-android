package com.nrlptt.pttapp.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import java.util.concurrent.atomic.AtomicReference

class AndroidAudioEngine private constructor(
    context: Context,
    private val preferredDeviceRef: AtomicReference<AudioDeviceInfo?>,
    private val activePlayerRef: AtomicReference<AndroidPcmPlayer?>,
    mixer: UnifiedAudioMixer,
    closeMixerOnClose: Boolean,
    onError: (Throwable) -> Unit,
) : ManagedAudioEngine(
    recorderFactory = { rate -> AndroidPcmRecorder(context, rate) },
    playerFactory = { rate ->
        AndroidPcmPlayer(rate, preferredDeviceRef.get()) { player ->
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
        preferredDeviceRef = AtomicReference(null),
        activePlayerRef = AtomicReference(null),
        mixer = mixer,
        closeMixerOnClose = closeMixerOnClose,
        onError = onError,
    )

    fun setPreferredOutputDevice(device: AudioDeviceInfo?) {
        preferredDeviceRef.set(device)
        activePlayerRef.get()?.setPreferredDevice(device)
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
        record = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build(),
            )
            .setBufferSizeInBytes(maxOf(minimum, sampleRate / 50 * 2 * 4))
            .build()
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
    sampleRate: Int,
    initialPreferredDevice: AudioDeviceInfo?,
    private val onClosed: (AndroidPcmPlayer) -> Unit,
) : PcmPlayer {
    private val track: AudioTrack

    init {
        val minimum = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) throw IllegalArgumentException("Unsupported playback rate: $sampleRate")
        track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setBufferSizeInBytes(maxOf(minimum, sampleRate / 50 * 2 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        check(track.state == AudioTrack.STATE_INITIALIZED) { "AudioTrack could not be initialized" }
        if (initialPreferredDevice != null) {
            runCatching { track.preferredDevice = initialPreferredDevice }
        }
    }

    fun setPreferredDevice(device: AudioDeviceInfo?) {
        runCatching {
            if (track.state == AudioTrack.STATE_INITIALIZED) {
                track.preferredDevice = device
            }
        }
    }

    override fun start() = track.play()
    override fun write(samples: ShortArray) {
        var offset = 0
        while (offset < samples.size) {
            val count = track.write(samples, offset, samples.size - offset, AudioTrack.WRITE_BLOCKING)
            if (count < 0) throw IllegalStateException("AudioTrack write failed: $count")
            offset += count
        }
    }
    override fun stop() {
        track.pause()
        track.flush()
        track.stop()
    }
    override fun close() {
        onClosed(this)
        track.release()
    }
}
