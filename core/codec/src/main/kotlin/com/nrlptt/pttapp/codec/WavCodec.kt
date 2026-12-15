package com.nrlptt.pttapp.codec

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class DecodedWav(val samples: ShortArray, val sampleRate: Int)

object WavExporter {
    fun data(samples: ShortArray, sampleRate: Int = 16_000): ByteArray {
        require(sampleRate > 0)
        val payloadSize = samples.size * 2
        val buffer = ByteBuffer.allocate(44 + payloadSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + payloadSize).put("WAVEfmt ".toByteArray())
        buffer.putInt(16).putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
        buffer.put("data".toByteArray()).putInt(payloadSize)
        samples.forEach(buffer::putShort)
        return buffer.array()
    }
}

object WavDecoder {
    fun decode(bytes: ByteArray): DecodedWav {
        require(bytes.size >= 44 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE")
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        var format = 0
        var channels = 0
        var sampleRate = 0
        var bits = 0
        while (offset + 8 <= bytes.size) {
            val chunk = String(bytes, offset, 4)
            val size = buffer.getInt(offset + 4)
            val dataOffset = offset + 8
            require(size >= 0 && size <= bytes.size - dataOffset)
            if (chunk == "fmt ") {
                require(size >= 16)
                format = buffer.getShort(dataOffset).toInt()
                channels = buffer.getShort(dataOffset + 2).toInt()
                sampleRate = buffer.getInt(dataOffset + 4)
                bits = buffer.getShort(dataOffset + 14).toInt()
            } else if (chunk == "data") {
                require(format == 1 && channels in 1..2 && bits == 16 && sampleRate > 0)
                val frameCount = size / (channels * 2)
                val mono = ShortArray(frameCount)
                for (frame in 0 until frameCount) {
                    val start = dataOffset + frame * channels * 2
                    val first = buffer.getShort(start).toInt()
                    mono[frame] = if (channels == 1) first.toShort() else ((first + buffer.getShort(start + 2).toInt()) / 2).toShort()
                }
                return DecodedWav(mono, sampleRate)
            }
            offset = dataOffset + size + (size and 1)
        }
        throw IllegalArgumentException("WAV file has no data chunk")
    }
}
