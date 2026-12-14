package com.nrlptt.pttapp.codec

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object MediaAudioImporter {
    const val sampleRate = 16_000
    const val maximumDurationSeconds = 15

    fun decode(context: Context, uri: Uri): ShortArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IllegalArgumentException("文件没有音轨")
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val inputRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            extractor.selectTrack(track)
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }
            val pcm = decodePcm(extractor, codec)
            val mono = toMono(pcm, channels)
            val decoded = AudioResampler(inputRate, sampleRate).resample(mono)
            require(decoded.size in 1600..(sampleRate * maximumDurationSeconds)) { "尾音长度需为 0.1–15 秒" }
            return decoded
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun decodePcm(extractor: MediaExtractor, codec: MediaCodec): ByteArray {
        val output = ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var inputEnded = false
        var outputEnded = false
        val deadline = SystemClock.elapsedRealtime() + 30_000
        while (!outputEnded) {
            check(SystemClock.elapsedRealtime() < deadline) { "音频解码超时" }
            if (!inputEnded) {
                val index = codec.dequeueInputBuffer(10_000)
                if (index >= 0) {
                    val buffer = codec.getInputBuffer(index)!!
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputEnded = true
                    } else {
                        codec.queueInputBuffer(index, 0, size, extractor.sampleTime, extractor.sampleFlags)
                        extractor.advance()
                    }
                }
            }
            when (val index = codec.dequeueOutputBuffer(info, 10_000)) {
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                else -> if (index >= 0) {
                    if (info.size > 0) {
                        val buffer = codec.getOutputBuffer(index)!!
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val bytes = ByteArray(info.size)
                        buffer.get(bytes)
                        output.write(bytes)
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputEnded = true
                }
            }
        }
        return output.toByteArray()
    }

    private fun toMono(data: ByteArray, channels: Int): ShortArray {
        require(channels in 1..8 && data.size >= channels * 2)
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val frames = data.size / (channels * 2)
        return ShortArray(frames) { frame ->
            var sum = 0
            for (channel in 0 until channels) sum += buffer.getShort((frame * channels + channel) * 2).toInt()
            (sum / channels).toShort()
        }
    }
}
