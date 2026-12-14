package com.nrlptt.pttapp.audio

enum class AudioSource { NRL, DMR, FMO, RECORD }

interface AudioEngine : AutoCloseable {
    val isTransmitting: Boolean
    val isRunning: Boolean get() = false
    fun start() {}
    fun startTransmission(onPcm: (ByteArray) -> Unit)
    fun stopTransmission()
    fun play(pcm: ByteArray, sampleRate: Int, source: AudioSource) {
        play(pcm.toPcm16(), sampleRate, source)
    }
    fun play(samples: ShortArray, sampleRate: Int, source: AudioSource, onFinish: (() -> Unit)? = null) {
        play(samples.toPcm16(), sampleRate, source)
    }
    fun playChannel(
        samples: ShortArray,
        sampleRate: Int,
        source: AudioSource,
        channelKey: String,
        onFinish: (() -> Unit)? = null,
    ) {
        play(samples, sampleRate, source, onFinish)
    }
    fun stop(source: AudioSource)
    fun stopChannel(channelKey: String) {}
    fun hasActiveLiveAudio(): Boolean = false
    fun setMuted(source: AudioSource, muted: Boolean) {}
    fun isMuted(source: AudioSource): Boolean = false
    fun stop() {}
    override fun close()
}

fun ByteArray.toPcm16(): ShortArray = ShortArray(size / 2) { index ->
    val offset = index * 2
    ((this[offset].toInt() and 0xff) or (this[offset + 1].toInt() shl 8)).toShort()
}

fun ShortArray.toPcm16(): ByteArray = ByteArray(size * 2) { index ->
    val sample = this[index / 2].toInt()
    if (index % 2 == 0) (sample and 0xff).toByte() else ((sample ushr 8) and 0xff).toByte()
}
