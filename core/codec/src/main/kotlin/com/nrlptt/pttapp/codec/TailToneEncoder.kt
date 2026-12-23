package com.nrlptt.pttapp.codec

object TailToneEncoder {
    fun framesG711(samples: ShortArray, inputSampleRate: Int): List<ByteArray> {
        val samples8k = if (inputSampleRate == 8000) samples else downsampleTo8k(samples)
        val encoded = G711Codec().encode(samples8k)
        val silence = G711Codec().encode(0)
        return encoded.toList().chunked(160).map { chunk ->
            val frame = chunk.toByteArray()
            if (frame.size < 160) frame + ByteArray(160 - frame.size) { silence } else frame
        }
    }

    fun framesOpus(samples16k: ShortArray, codec: OpusCodec): List<ByteArray> =
        samples16k.toList().chunked(320).map { chunk ->
            val frame = chunk.toShortArray()
            codec.encode(if (frame.size < 320) frame + ShortArray(320 - frame.size) else frame)
        }

    private const val XOMBE_ENCODER_DELAY_FRAMES = 3

    fun ambeFrames(samples8k: ShortArray, codec: AmbePlusCodec): List<ByteArray> {
        val chunks = samples8k.toList().chunked(160)
        if (chunks.isEmpty()) return emptyList()
        val encoded = mutableListOf<ByteArray>()
        chunks.forEach { chunk ->
            val frame = chunk.toShortArray()
            encoded += codec.encode(if (frame.size < 160) frame + ShortArray(160 - frame.size) else frame)
        }
        repeat(XOMBE_ENCODER_DELAY_FRAMES) {
            encoded += codec.encode(ShortArray(160))
        }
        return encoded.drop(XOMBE_ENCODER_DELAY_FRAMES)
    }

    fun downsampleTo8k(samples: ShortArray): ShortArray {
        val result = ShortArray((samples.size + 1) / 2)
        var output = 0
        var offset = 0
        while (offset < samples.size) {
            result[output++] = if (offset + 1 < samples.size) ((samples[offset].toInt() + samples[offset + 1].toInt()) / 2).toShort() else samples[offset]
            offset += 2
        }
        return result
    }
}
