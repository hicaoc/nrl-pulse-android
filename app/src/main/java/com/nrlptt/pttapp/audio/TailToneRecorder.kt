package com.nrlptt.pttapp.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TailToneRecorder {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var recorder: AudioRecord? = null
    private val data = ByteArrayOutputStream()
    val isRecording: Boolean get() = job?.isActive == true

    @SuppressLint("MissingPermission")
    fun start() {
        if (isRecording) return
        data.reset()
        val minimum = AudioRecord.getMinBufferSize(16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord(MediaRecorder.AudioSource.MIC, 16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, 8192))
        recorder = record
        record.startRecording()
        job = scope.launch {
            val buffer = ByteArray(3200)
            while (isActive && data.size() < 480_000) {
                val count = record.read(buffer, 0, buffer.size)
                if (count > 0) data.write(buffer, 0, count)
            }
        }
    }

    fun stop(): ShortArray {
        job?.cancel()
        job = null
        runCatching { recorder?.stop() }
        recorder?.release()
        recorder = null
        val bytes = data.toByteArray()
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(buffer.remaining()).also(buffer::get)
    }
}
