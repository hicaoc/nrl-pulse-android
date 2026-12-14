package com.nrlptt.pttapp.testing

import com.nrlptt.pttapp.audio.AudioEngine
import com.nrlptt.pttapp.audio.AudioSource

data class RecordedPlayback(val pcm: ByteArray, val sampleRate: Int, val source: AudioSource)

class FakeAudioEngine : AudioEngine {
    private var onPcm: ((ByteArray) -> Unit)? = null
    private val playbackData = mutableListOf<RecordedPlayback>()
    val playbacks: List<RecordedPlayback> get() = playbackData.toList()
    val stopped = mutableListOf<AudioSource>()
    var closed = false
        private set
    override var isTransmitting = false
        private set

    override fun startTransmission(onPcm: (ByteArray) -> Unit) {
        check(!closed) { "Audio engine is closed" }
        this.onPcm = onPcm
        isTransmitting = true
    }

    fun emitCaptured(pcm: ByteArray) {
        check(isTransmitting) { "Transmission is not active" }
        onPcm?.invoke(pcm.copyOf())
    }

    override fun stopTransmission() {
        isTransmitting = false
        onPcm = null
    }

    override fun play(pcm: ByteArray, sampleRate: Int, source: AudioSource) {
        check(!closed) { "Audio engine is closed" }
        require(sampleRate > 0)
        playbackData += RecordedPlayback(pcm.copyOf(), sampleRate, source)
    }

    override fun stop(source: AudioSource) { stopped += source }

    override fun close() {
        stopTransmission()
        closed = true
    }
}
