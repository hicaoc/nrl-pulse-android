package com.nrlptt.pttapp.audio

import android.content.Context
import com.nrlptt.pttapp.codec.G711Codec
import com.nrlptt.pttapp.codec.NativeOpusCodec

class PttAudioEngine(
    context: Context,
    private val engine: AndroidAudioEngine = AndroidAudioEngine(context),
    private val closeEngineOnClose: Boolean = true,
    private val useMediaFocus: () -> Boolean = { false },
) {
    private val g711 = G711Codec()
    private val context = context.applicationContext
    private val focus = AudioFocusController()
    private var restartCapture: (() -> Unit)? = null
    private var focusAdapter: AndroidAudioFocusController? = null
    private var hasAudioFocus = false
    private val savedGains = mutableMapOf<AudioSource, Float>()
    private var opusEncoder: NativeOpusCodec? = null
    private var opusDecoder: NativeOpusCodec? = null
    var onTransmissionStateChanged: ((Boolean) -> Unit)? = null
    var onPlaybackActivity: (() -> Unit)? = null
    var onPlaybackStopped: (() -> Unit)? = null
    var microphoneGain: Float = 1f
        set(value) {
            field = value
            engine.setMicrophoneGain(value)
        }
    var playbackMuted: Boolean = false
        set(value) {
            field = value
            AudioSource.entries.filter { it != AudioSource.RECORD }.forEach { source ->
                engine.mixer.setMuted(value, source)
            }
        }

    val isTransmitting: Boolean get() = engine.isTransmitting
    val canTransmit: Boolean get() = engine.isRunning && !engine.sessionState.isPlaybackOnly
    fun outputLevel(source: AudioSource): Float = engine.mixer.level(source)
    fun bufferedMs(source: AudioSource): Int = engine.mixer.bufferedMs(source)
    fun checkAdaptiveDowngrade(nowMs: Long = System.currentTimeMillis()) = engine.mixer.checkAdaptiveDowngrade(nowMs)

    init {
        engine.setCaptureSampleRate(8000)
    }

    fun startTransmission(onFrame: (ByteArray) -> Unit, onLevel: (Float) -> Unit) {
        restartCapture = { startTransmission(onFrame, onLevel) }
        engine.setCaptureSampleRate(8000)
        startCapture(onFrame, onLevel) { g711.encode(it.toPcm16()) }
    }

    fun startOpusTransmission(onFrame: (ByteArray) -> Unit, onLevel: (Float) -> Unit) {
        restartCapture = { startOpusTransmission(onFrame, onLevel) }
        engine.setCaptureSampleRate(16_000)
        opusEncoder?.close()
        val encoder = NativeOpusCodec()
        opusEncoder = encoder
        startCapture(onFrame, onLevel) { encoder.encode(it.toPcm16()) }
    }

    fun startPcmTransmission(onPcm: (ShortArray) -> Unit, onLevel: (Float) -> Unit) {
        restartCapture = { startPcmTransmission(onPcm, onLevel) }
        engine.setCaptureSampleRate(8000)
        startCapture({ bytes -> onPcm(bytes.toPcm16()) }, onLevel) { it }
    }

    private fun startCapture(onFrame: (ByteArray) -> Unit, onLevel: (Float) -> Unit, encode: (ByteArray) -> ByteArray) {
        engine.setCaptureLevelListener(onLevel)
        focus.markTransmitting(true)
        if (!requestAudioFocusIfNeeded(force = true)) {
            focus.markTransmitting(false)
            throw IllegalStateException("无法获取音频焦点")
        }
        onTransmissionStateChanged?.invoke(true)
        try {
            engine.startTransmission { pcm -> onFrame(encode(pcm)) }
        } catch (t: Throwable) {
            onTransmissionStateChanged?.invoke(false)
            throw t
        }
    }

    fun stopTransmission() {
        focus.markTransmitting(false)
        stopCapture()
    }

    private fun stopCapture() {
        engine.stopTransmission()
        opusEncoder?.close()
        opusEncoder = null
        onTransmissionStateChanged?.invoke(false)
    }

    fun playAlaw(data: ByteArray) {
        onPlaybackActivity?.invoke()
        requestAudioFocusIfNeeded()
        engine.play(g711.decode(data), 8000, AudioSource.NRL)
    }

    fun playOpus(data: ByteArray) {
        onPlaybackActivity?.invoke()
        requestAudioFocusIfNeeded()
        val decoder = opusDecoder ?: NativeOpusCodec(decoderOnly = true).also { opusDecoder = it }
        engine.play(decoder.decode(data), 16_000, AudioSource.NRL)
    }

    fun resetOpusDecoder() {
        opusDecoder?.close()
        opusDecoder = null
    }

    fun playFmo(samples: ShortArray) {
        onPlaybackActivity?.invoke()
        requestAudioFocusIfNeeded()
        engine.play(samples, 8000, AudioSource.FMO)
    }

    fun preparePlaybackFocus() {
        requestAudioFocusIfNeeded()
    }

    fun refreshPlaybackFocus() {
        requestAudioFocusIfNeeded(force = true)
    }

    fun stopSource(source: AudioSource) {
        engine.stop(source)
    }

    fun playDmr(samples: ShortArray, slot: Int = 0) {
        onPlaybackActivity?.invoke()
        requestAudioFocusIfNeeded()
        when (slot) {
            1 -> engine.playChannel(samples, 8000, AudioSource.DMR, UnifiedAudioMixer.CHANNEL_DMR_TS1)
            2 -> engine.playChannel(samples, 8000, AudioSource.DMR, UnifiedAudioMixer.CHANNEL_DMR_TS2)
            else -> engine.play(samples, 8000, AudioSource.DMR)
        }
    }

    fun playNrl(samples: ShortArray, sampleRate: Int) {
        onPlaybackActivity?.invoke()
        requestAudioFocusIfNeeded()
        engine.play(samples, sampleRate, AudioSource.NRL, onFinish = null)
    }

    fun playTone(samples: ShortArray, sampleRate: Int = 16_000, onFinished: (() -> Unit)? = null) {
        onPlaybackActivity?.invoke()
        requestAudioFocusIfNeeded()
        engine.play(samples, sampleRate, AudioSource.NRL, onFinished)
    }

    fun playPreview(samples: ShortArray, sampleRate: Int = 16_000, onFinished: () -> Unit = {}) {
        onPlaybackActivity?.invoke()
        requestAudioFocusIfNeeded()
        engine.stopChannel(UnifiedAudioMixer.CHANNEL_PREVIEW)
        engine.playChannel(samples, sampleRate, AudioSource.RECORD, UnifiedAudioMixer.CHANNEL_PREVIEW, onFinished)
    }

    fun stopPlayback() {
        AudioSource.entries.forEach(engine::stop)
        engine.stopChannel(UnifiedAudioMixer.CHANNEL_PREVIEW)
        onPlaybackStopped?.invoke()
    }

    fun close() {
        hasAudioFocus = false
        focusAdapter?.abandon()
        resetOpusDecoder()
        opusEncoder?.close()
        if (closeEngineOnClose) engine.close() else engine.stop()
    }

    private fun requestAudioFocusIfNeeded(force: Boolean = false): Boolean {
        ensureFocus()
        if (!force && hasAudioFocus) return true
        val granted = focusAdapter?.request() != false
        hasAudioFocus = granted
        return granted
    }

    private fun ensureFocus() {
        if (focusAdapter != null) return
        focusAdapter = AndroidAudioFocusController(
            context, focus,
            onInterrupted = {
                hasAudioFocus = false
                stopCapture()
            },
            onRestored = {
                hasAudioFocus = true
                if (focus.shouldRestoreTransmission) restartCapture?.invoke()
            },
            onDuckChanged = { ducked ->
                AudioSource.entries.filter { it != AudioSource.RECORD }.forEach { source ->
                    engine.mixer.setDuckMultiplier(if (ducked) 0.2f else 1f, source)
                }
            },
            useMediaFocus = useMediaFocus,
        )
    }
}
