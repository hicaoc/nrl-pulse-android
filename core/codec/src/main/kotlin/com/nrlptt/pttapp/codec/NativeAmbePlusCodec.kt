package com.nrlptt.pttapp.codec

class NativeAmbePlusCodec : AmbePlusCodec {
    @Volatile private var handle: Long
    init {
        NativeCodecLoader
        handle = nativeCreate()
    }

    @Synchronized override fun encode(pcm: ShortArray): ByteArray = nativeEncode(validHandle(), pcm)
    @Synchronized override fun decode(ambe: ByteArray): ShortArray = nativeDecode(validHandle(), ambe)
    @Synchronized override fun close() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0
        }
    }

    private fun validHandle(): Long = handle.takeIf { it != 0L }
        ?: throw IllegalStateException("AMBE codec is closed")

    private companion object {
        @JvmStatic private external fun nativeCreate(): Long
        @JvmStatic private external fun nativeEncode(handle: Long, pcm: ShortArray): ByteArray
        @JvmStatic private external fun nativeDecode(handle: Long, ambe: ByteArray): ShortArray
        @JvmStatic private external fun nativeDestroy(handle: Long)
    }
}
