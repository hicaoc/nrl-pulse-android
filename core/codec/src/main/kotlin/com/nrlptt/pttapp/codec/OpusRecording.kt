package com.nrlptt.pttapp.codec

import java.io.ByteArrayOutputStream

object OpusRecording {
    private val HEADER = byteArrayOf('N'.code.toByte(), 'R'.code.toByte(), 'O'.code.toByte(), 'P'.code.toByte(), 1)
    private const val MAX_PACKET_BYTES = 1500

    @Synchronized
    fun appendFrame(output: ByteArrayOutputStream, frame: ByteArray) {
        require(frame.size in 1..MAX_PACKET_BYTES)
        if (output.size() == 0) output.write(HEADER)
        require(output.size() >= HEADER.size)
        output.write(frame.size ushr 8)
        output.write(frame.size and 0xff)
        output.write(frame)
    }

    fun frames(data: ByteArray): List<ByteArray> {
        require(data.size >= HEADER.size && data.copyOf(HEADER.size).contentEquals(HEADER))
        val result = mutableListOf<ByteArray>()
        var offset = HEADER.size
        while (offset < data.size) {
            require(offset + 2 <= data.size)
            val length = ((data[offset].toInt() and 0xff) shl 8) or (data[offset + 1].toInt() and 0xff)
            require(length in 1..MAX_PACKET_BYTES && offset + 2 + length <= data.size)
            result += data.copyOfRange(offset + 2, offset + 2 + length)
            offset += 2 + length
        }
        return result
    }

    fun decodePcm(data: ByteArray, codec: OpusCodec): ShortArray {
        val packets = if (isContainer(data)) frames(data) else listOf(data)
        val output = arrayListOf<Short>()
        packets.forEach { packet -> codec.decode(packet).forEach(output::add) }
        return output.toShortArray()
    }

    fun isContainer(data: ByteArray): Boolean = data.size >= HEADER.size && data.copyOf(HEADER.size).contentEquals(HEADER)
}
