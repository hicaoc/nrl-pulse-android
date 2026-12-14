package com.nrlptt.pttapp.codec

class FmoOpusCodec(decoderOnly: Boolean = false) : OpusCodec {
    private val delegate = NativeOpusCodec(
        sampleRate = sampleRate, frameSize = frameSize, enhanced = false, decoderOnly = decoderOnly,
    )

    @Synchronized override fun encode(pcm: ShortArray): ByteArray {
        require(pcm.size == frameSize) { "FMO Opus input must contain 320 samples" }
        return delegate.encode(pcm)
    }

    @Synchronized override fun decode(packet: ByteArray): ShortArray {
        require(packet.isNotEmpty() && packet.size <= maximumPacketSize) { "Invalid FMO Opus packet size" }
        return delegate.decode(packet)
    }

    override fun close() = delegate.close()

    companion object {
        const val sampleRate = 8_000
        const val frameSize = 320
        const val frameDurationMs = 40
        const val maximumPacketSize = 1500
    }
}
