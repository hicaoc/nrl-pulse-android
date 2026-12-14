package com.nrlptt.pttapp.codec

class NativeOpusCodec(
    sampleRate: Int = 16_000,
    frameSize: Int = 320,
    enhanced: Boolean = true,
    decoderOnly: Boolean = false,
) : OpusCodec {
    @Volatile private var handle: Long
    init {
        NativeCodecLoader
        handle = nativeCreate(sampleRate, frameSize, enhanced, decoderOnly)
    }

    @Synchronized override fun encode(pcm: ShortArray): ByteArray = nativeEncode(validHandle(), pcm)
    @Synchronized override fun decode(packet: ByteArray): ShortArray = nativeDecode(validHandle(), packet)
    @Synchronized override fun close() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0
        }
    }

    private fun validHandle(): Long = handle.takeIf { it != 0L }
        ?: throw IllegalStateException("Opus codec is closed")

    private companion object {
        @JvmStatic private external fun nativeCreate(sampleRate: Int, frameSize: Int, enhanced: Boolean, decoderOnly: Boolean): Long
        @JvmStatic private external fun nativeEncode(handle: Long, pcm: ShortArray): ByteArray
        @JvmStatic private external fun nativeDecode(handle: Long, packet: ByteArray): ShortArray
        @JvmStatic private external fun nativeDestroy(handle: Long)
    }
}
