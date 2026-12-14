package com.nrlptt.pttapp.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class DecodedWav(val samples: ShortArray, val sampleRate: Int)

object WavDecoder {
    fun decode(bytes: ByteArray): DecodedWav {
        require(bytes.size >= 44 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE") { "不是有效的 WAV 文件" }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        var sampleRate = 0
        var channels = 0
        var bits = 0
        var audioFormat = 0
        while (offset + 8 <= bytes.size) {
            val chunk = String(bytes, offset, 4)
            val size = buffer.getInt(offset + 4)
            val dataOffset = offset + 8
            require(size >= 0 && dataOffset + size <= bytes.size) { "WAV 数据块损坏" }
            if (chunk == "fmt ") {
                audioFormat = buffer.getShort(dataOffset).toInt()
                channels = buffer.getShort(dataOffset + 2).toInt()
                sampleRate = buffer.getInt(dataOffset + 4)
                bits = buffer.getShort(dataOffset + 14).toInt()
            } else if (chunk == "data") {
                require(audioFormat == 1 && channels == 1 && bits == 16 && sampleRate > 0) { "仅支持单声道 16 位 PCM WAV" }
                val pcm = ByteBuffer.wrap(bytes, dataOffset, size).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                return DecodedWav(ShortArray(pcm.remaining()).also(pcm::get), sampleRate)
            }
            offset = dataOffset + size + (size and 1)
        }
        throw IllegalArgumentException("WAV 文件没有音频数据")
    }

    fun resampleTo16k(decoded: DecodedWav): ShortArray {
        if (decoded.sampleRate == 16_000) return decoded.samples
        val outputSize = decoded.samples.size.toLong() * 16_000 / decoded.sampleRate
        return ShortArray(outputSize.toInt()) { index ->
            val source = index.toLong() * decoded.sampleRate / 16_000
            decoded.samples[source.toInt().coerceIn(decoded.samples.indices)]
        }
    }
}
