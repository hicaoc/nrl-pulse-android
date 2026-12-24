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
    private val inputDeviceRef: AtomicReference<AudioDeviceInfo?>,
    private val activePlayerRef: AtomicReference<AndroidPcmPlayer?>,
    mixer: UnifiedAudioMixer,
    closeMixerOnClose: Boolean,
    onError: (Throwable) -> Unit,
    onDiagLog: (String) -> Unit = {},
) : ManagedAudioEngine(
    recorderFactory = { rate ->
        AndroidPcmRecorder(
            context = context,
            targetSampleRate = rate,
            preferredInputDevice = inputDeviceRef.get(),
            preferNormalMic = routingTargetRef.get().useMediaStream,
            onDiagLog = onDiagLog,
        )
    },
    playerFactory = { rate ->
        AndroidPcmPlayer(rate, routingTargetRef.get(), onDiagLog) { player ->
            activePlayerRef.compareAndSet(player, null)
        }.also { activePlayerRef.set(it) }
    },
    mixer = mixer,
    closeMixerOnClose = closeMixerOnClose,
    onError = onError,
) {
    constructor(
        context: Context,
        mixer: UnifiedAudioMixer = UnifiedAudioMixer(
            settings = SharedPreferencesAudioMixerSettings(context),
            liveInitialPacketCount = 3,
            enableLiveAdaptive = true,
        ),
        closeMixerOnClose: Boolean = true,
        onError: (Throwable) -> Unit = {},
        onDiagLog: (String) -> Unit = {},
    ) : this(
        context = context,
        routingTargetRef = AtomicReference(OutputRoutingTarget()),
        inputDeviceRef = AtomicReference(null),
        activePlayerRef = AtomicReference(null),
        mixer = mixer,
        closeMixerOnClose = closeMixerOnClose,
        onError = onError,
        onDiagLog = onDiagLog,
    )

    fun setPreferredOutputDevice(device: AudioDeviceInfo?, useMediaStream: Boolean = false) {
        val target = OutputRoutingTarget(device = device, useMediaStream = useMediaStream)
        val previous = routingTargetRef.getAndSet(target)
        val unchanged = previous.useMediaStream == target.useMediaStream &&
            previous.device?.id == target.device?.id
        activePlayerRef.get()?.updateRoutingTarget(target, force = !unchanged)
    }

    fun setPreferredInputDevice(device: AudioDeviceInfo?) {
        inputDeviceRef.set(device)
    }
}

@SuppressLint("MissingPermission")
private class AndroidPcmRecorder(
    private val context: Context,
    private val targetSampleRate: Int,
    private val preferredInputDevice: AudioDeviceInfo?,
    private val preferNormalMic: Boolean = false,
    private val onDiagLog: (String) -> Unit = {},
) : PcmRecorder {
    private data class CaptureCandidate(val audioSource: Int, val sampleRate: Int)

    private val effects = mutableListOf<AudioEffect>()
    private val candidates: List<CaptureCandidate>
    private var activeIndex = -1
    private var captureRate = targetSampleRate
    private var record: AudioRecord
    private var rawScratch = ShortArray(0)
    private var readFrames = 0
    private var peakSample = 0
    override var audioSessionId: Int
        private set
    override var needsSoftwareAgc: Boolean
        private set

    init {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("RECORD_AUDIO permission is required")
        }
        val rates = listOf(targetSampleRate, 16_000, 48_000, 44_100).distinct()
        // Like SmartPTT's AudioRecordManager.getTargetAudioSource(): prefer AudioSource.MIC on
        // Bluetooth HFP SCO links and in MODE_NORMAL/A2DP media mode (e.g. Hytera PDC690 mutes
        // VOICE_COMMUNICATION when AudioManager is in MODE_NORMAL + poc_status=off).
        val isBluetoothScoInput = preferredInputDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        val sources = if (isBluetoothScoInput || preferNormalMic) {
            listOf(
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                MediaRecorder.AudioSource.DEFAULT,
            )
        } else {
            listOf(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.DEFAULT,
            )
        }
        candidates = buildList {
            for (rate in rates) {
                for (source in sources) {
                    add(CaptureCandidate(source, rate))
                }
            }
        }
        val (index, created) = openFirstInitialized(fromIndex = 0)
            ?: throw IllegalStateException("AudioRecord could not be initialized")
        activeIndex = index
        captureRate = candidates[index].sampleRate
        record = created
        audioSessionId = record.audioSessionId
        needsSoftwareAgc = configureEffects(audioSessionId)
    }

    private fun openFirstInitialized(fromIndex: Int): Pair<Int, AudioRecord>? {
        for (i in fromIndex until candidates.size) {
            val candidate = candidates[i]
            val created = buildRecord(candidate.audioSource, candidate.sampleRate)
            if (created != null) return i to created
        }
        return null
    }

    private fun buildRecord(audioSource: Int, sampleRate: Int): AudioRecord? {
        val minimum = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) return null
        val bufferBytes = maxOf(minimum, sampleRate / 50 * 2 * 4)
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val candidate = runCatching {
            AudioRecord.Builder()
                .setAudioSource(audioSource)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferBytes)
                .build()
        }.getOrNull() ?: return null
        if (candidate.state == AudioRecord.STATE_INITIALIZED) {
            // On Android 7–11 (API < 31) with legacy startBluetoothSco(), match SmartPTT 9.7.4:
            // let AudioRecord(MIC) route naturally via startBluetoothSco() without pinning preferredDevice.
            val skipLegacyScoPreferred = android.os.Build.VERSION.SDK_INT < 31 &&
                preferredInputDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            if (preferredInputDevice != null && !skipLegacyScoPreferred) {
                runCatching { candidate.preferredDevice = preferredInputDevice }
            }
            return candidate
        }
        runCatching { candidate.release() }
        return null
    }

    private fun configureEffects(sessionId: Int): Boolean {
        clearEffects()
        enable(AcousticEchoCanceler.isAvailable()) { AcousticEchoCanceler.create(sessionId) }
        enable(NoiseSuppressor.isAvailable()) { NoiseSuppressor.create(sessionId) }
        val hardwareAgc = enable(AutomaticGainControl.isAvailable()) { AutomaticGainControl.create(sessionId) }
        return !hardwareAgc
    }

    private fun clearEffects() {
        effects.forEach { runCatching { it.release() } }
        effects.clear()
    }

    private fun enable(available: Boolean, factory: () -> AudioEffect?): Boolean {
        if (!available) return false
        val effect = runCatching { factory() }.getOrNull() ?: return false
        val enabled = runCatching { effect.enabled = true; effect.enabled }.getOrDefault(false)
        if (enabled) effects += effect else effect.release()
        return enabled
    }

    override fun start() {
        var lastError: Throwable? = null
        while (true) {
            if (record.state == AudioRecord.STATE_INITIALIZED) {
                val err = runCatching { record.startRecording() }.exceptionOrNull()
                if (err == null) {
                    val routed = runCatching { record.routedDevice?.let { "${it.type}:${it.productName}" } }.getOrNull()
                    val cand = candidates[activeIndex]
                    onDiagLog("AudioRecord.start src=${cand.audioSource} rate=${cand.sampleRate} pref=${preferredInputDevice?.type} routed=$routed")
                    return
                }
                lastError = err
            } else {
                lastError = IllegalStateException("AudioRecord could not be initialized")
            }
            // Try remaining (audioSource, sampleRate) fallbacks before failing.
            clearEffects()
            runCatching { record.release() }
            val next = openFirstInitialized(fromIndex = activeIndex + 1)
                ?: throw (lastError ?: IllegalStateException("AudioRecord could not be initialized"))
            activeIndex = next.first
            captureRate = candidates[activeIndex].sampleRate
            record = next.second
            audioSessionId = record.audioSessionId
            needsSoftwareAgc = configureEffects(audioSessionId)
        }
    }

    override fun read(output: ShortArray): Int {
        val count = if (captureRate == targetSampleRate) {
            record.read(output, 0, output.size, AudioRecord.READ_BLOCKING)
        } else {
            val needed = maxOf(1, (output.size.toLong() * captureRate / targetSampleRate).toInt())
            if (rawScratch.size < needed) rawScratch = ShortArray(needed)
            val readCount = record.read(rawScratch, 0, needed, AudioRecord.READ_BLOCKING)
            if (readCount <= 0) return readCount
            val outCount = minOf(output.size, maxOf(1, (readCount.toLong() * targetSampleRate / captureRate).toInt()))
            if (captureRate % targetSampleRate == 0) {
                val ratio = captureRate / targetSampleRate
                for (i in 0 until outCount) {
                    val base = i * ratio
                    var sum = 0
                    val end = minOf(readCount, base + ratio)
                    for (j in base until end) sum += rawScratch[j].toInt()
                    output[i] = (sum / maxOf(1, end - base)).toShort()
                }
            } else {
                val step = readCount.toDouble() / outCount.toDouble()
                for (i in 0 until outCount) {
                    val pos = i * step
                    val i0 = pos.toInt().coerceIn(0, readCount - 1)
                    val i1 = (i0 + 1).coerceAtMost(readCount - 1)
                    val frac = pos - i0
                    val sample = rawScratch[i0] * (1.0 - frac) + rawScratch[i1] * frac
                    output[i] = sample.toInt().coerceIn(-32768, 32767).toShort()
                }
            }
            outCount
        }
        if (count > 0) {
            readFrames++
            for (i in 0 until count) {
                val a = kotlin.math.abs(output[i].toInt())
                if (a > peakSample) peakSample = a
            }
            if (readFrames == 25) {
                val routed = runCatching { record.routedDevice?.let { "${it.type}:${it.productName}" } }.getOrNull()
                onDiagLog("AudioRecord 25frames peak=$peakSample routed=$routed")
            }
        }
        return count
    }

    override fun stop() {
        val routed = runCatching { record.routedDevice?.let { "${it.type}:${it.productName}" } }.getOrNull()
        onDiagLog("AudioRecord.stop frames=$readFrames peak=$peakSample routed=$routed")
        record.stop()
    }
    override fun close() {
        clearEffects()
        runCatching { record.release() }
    }
}

private class AndroidPcmPlayer(
    private val sampleRate: Int,
    initialTarget: OutputRoutingTarget,
    private val onDiagLog: (String) -> Unit = {},
    private val onClosed: (AndroidPcmPlayer) -> Unit,
) : PcmPlayer {
    private val lock = Any()
    private val retiredTracks = ArrayDeque<AudioTrack>()
    @Volatile
    private var closed = false
    private var playing = false
    private var inWrite = false
    private var writeStartedAtMs = 0L
    private var lastWriteCompletedAtMs = 0L
    private var lastHeadPosition = 0
    private var lastHeadAdvanceAtMs = 0L
    private var currentTarget: OutputRoutingTarget = initialTarget
    private var track: AudioTrack = createTrack(initialTarget)

    override val isHealthy: Boolean
        get() = synchronized(lock) {
            if (closed || !playing) return@synchronized true
            if (track.state != AudioTrack.STATE_INITIALIZED || track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                return@synchronized false
            }
            val now = System.currentTimeMillis()
            if (inWrite && writeStartedAtMs > 0L && now - writeStartedAtMs > STALL_TIMEOUT_MS) {
                return@synchronized false
            }
            val head = runCatching { track.playbackHeadPosition }.getOrDefault(lastHeadPosition)
            if (head != lastHeadPosition) {
                lastHeadPosition = head
                lastHeadAdvanceAtMs = now
                return@synchronized true
            }
            if (lastWriteCompletedAtMs > 0L &&
                now - lastWriteCompletedAtMs < 2_000L &&
                lastHeadAdvanceAtMs > 0L &&
                now - lastHeadAdvanceAtMs > STALL_TIMEOUT_MS
            ) {
                return@synchronized false
            }
            true
        }

    override fun recover() {
        synchronized(lock) {
            if (closed || !playing) return
            val now = System.currentTimeMillis()
            lastHeadPosition = 0
            lastHeadAdvanceAtMs = now
            writeStartedAtMs = 0L
            swapTrackLocked(currentTarget)
        }
    }

    private fun createTrack(target: OutputRoutingTarget): AudioTrack {
        val minimum = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) throw IllegalArgumentException("Unsupported playback rate: $sampleRate")
        val usage = if (target.useMediaStream) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_VOICE_COMMUNICATION
        val contentType = if (target.useMediaStream) AudioAttributes.CONTENT_TYPE_MUSIC else AudioAttributes.CONTENT_TYPE_SPEECH
        val builder = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(contentType)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minimum * 2, sampleRate / 50 * 2 * 5))
            .setTransferMode(AudioTrack.MODE_STREAM)
        val built = builder.build()
        check(built.state == AudioTrack.STATE_INITIALIZED) { "AudioTrack could not be initialized" }
        if (target.device != null) {
            runCatching { built.preferredDevice = target.device }
        }
        onDiagLog("AudioTrack.create usage=${if (target.useMediaStream) "MEDIA" else "VOICE"} pref=${target.device?.type}")
        return built
    }

    private fun swapTrackLocked(target: OutputRoutingTarget) {
        val old = track
        val replacement = runCatching { createTrack(target) }.getOrNull() ?: return
        if (playing) runCatching { replacement.play() }
        track = replacement
        // Wake up any blocked write() on `old`, but defer `old.release()` until the playback
        // thread exits `old.write()` so we never release a track concurrently with native write().
        runCatching {
            old.pause()
            old.flush()
            old.stop()
        }
        retiredTracks.addLast(old)
    }

    private fun drainRetiredTracks() {
        while (true) {
            val stale = synchronized(lock) { retiredTracks.removeFirstOrNull() } ?: break
            runCatching { stale.release() }
        }
    }

    fun updateRoutingTarget(target: OutputRoutingTarget, force: Boolean = true) {
        synchronized(lock) {
            if (closed) return
            val streamChanged = target.useMediaStream != currentTarget.useMediaStream
            val deviceChanged = target.device?.id != currentTarget.device?.id
            currentTarget = target
            if (!force && !streamChanged && !deviceChanged && track.state == AudioTrack.STATE_INITIALIZED) {
                return
            }
            if (!streamChanged && track.state == AudioTrack.STATE_INITIALIZED) {
                val applied = runCatching {
                    track.preferredDevice = target.device
                    true
                }.getOrDefault(false)
                if (!applied) swapTrackLocked(target)
            } else {
                // Switching between A2DP (USAGE_MEDIA) and HFP/BLE/Speaker/Earpiece (USAGE_VOICE_COMMUNICATION)
                // or recovering an uninitialized track requires recreating AudioTrack cleanly.
                swapTrackLocked(target)
            }
        }
    }

    override fun start() {
        synchronized(lock) {
            if (closed) return
            playing = true
            val now = System.currentTimeMillis()
            lastHeadPosition = 0
            lastHeadAdvanceAtMs = now
            writeStartedAtMs = 0L
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                swapTrackLocked(currentTarget)
            }
            runCatching { track.play() }.onFailure {
                swapTrackLocked(currentTarget)
            }
        }
    }

    override fun write(samples: ShortArray) {
        var offset = 0
        var consecutiveRecoveries = 0
        while (offset < samples.size) {
            val current = synchronized(lock) {
                if (closed) {
                    return
                }
                if (playing && track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    runCatching { track.play() }
                }
                inWrite = true
                writeStartedAtMs = System.currentTimeMillis()
                track
            }
            val count = try {
                runCatching {
                    current.write(samples, offset, samples.size - offset, AudioTrack.WRITE_BLOCKING)
                }.getOrDefault(AudioTrack.ERROR_DEAD_OBJECT)
            } finally {
                val finishedAt = System.currentTimeMillis()
                synchronized(lock) {
                    inWrite = false
                    writeStartedAtMs = 0L
                    if (isTrackActiveLocked(current)) {
                        lastWriteCompletedAtMs = finishedAt
                        val head = runCatching { current.playbackHeadPosition }.getOrDefault(lastHeadPosition)
                        if (head != lastHeadPosition || lastHeadAdvanceAtMs == 0L) {
                            lastHeadPosition = head
                            lastHeadAdvanceAtMs = finishedAt
                        }
                    }
                }
            }
            // Safe point: playback thread is no longer inside any retired track's write().
            drainRetiredTracks()

            if (count > 0) {
                offset += count
                consecutiveRecoveries = 0
                continue
            }

            // If a route change swapped `track` while we were inside `old.write()`, immediately
            // continue writing the remaining samples to the new `track` without dropping audio.
            val swapped = synchronized(lock) { closed || track !== current }
            if (swapped) {
                if (closed) return
                continue
            }

            // Track became dead/invalidated by HAL during audio device switch: self-heal!
            consecutiveRecoveries++
            val recovered = synchronized(lock) {
                if (closed) return
                // Clear potentially stale AudioDeviceInfo on retry >= 2 so HAL falls back cleanly.
                val retryTarget = if (consecutiveRecoveries >= 2) {
                    currentTarget.copy(device = null)
                } else {
                    currentTarget
                }
                val before = track
                swapTrackLocked(retryTarget)
                track !== before
            }
            drainRetiredTracks()
            if (!recovered || consecutiveRecoveries >= 3) {
                // Back off briefly (frame duration ~15ms) instead of tight-loop draining the mixer.
                try { Thread.sleep(15) } catch (_: InterruptedException) { return }
                if (consecutiveRecoveries >= 3) return
            }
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
        val toRelease = mutableListOf<AudioTrack>()
        synchronized(lock) {
            if (closed) return
            closed = true
            playing = false
            onClosed(this)
            runCatching {
                track.pause()
                track.flush()
                track.stop()
            }
            if (inWrite) {
                // Playback thread is currently inside track.write(); let it drain and release safely upon exit.
                retiredTracks.addLast(track)
            } else {
                toRelease += track
                while (retiredTracks.isNotEmpty()) toRelease += retiredTracks.removeFirst()
            }
        }
        toRelease.forEach { runCatching { it.release() } }
    }

    private fun isTrackActiveLocked(current: AudioTrack): Boolean =
        !closed && track === current && current.state == AudioTrack.STATE_INITIALIZED

    companion object {
        private const val STALL_TIMEOUT_MS = 3_500L
    }
}
