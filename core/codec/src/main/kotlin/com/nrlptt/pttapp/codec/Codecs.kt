package com.nrlptt.pttapp.codec

interface OpusCodec : AutoCloseable {
    fun encode(pcm: ShortArray): ByteArray
    fun decode(packet: ByteArray): ShortArray
}

interface AmbePlusCodec : AutoCloseable {
    fun encode(pcm: ShortArray): ByteArray
    fun decode(ambe: ByteArray): ShortArray
}

internal object NativeCodecLoader {
    init { System.loadLibrary("nrl_codec") }
}
