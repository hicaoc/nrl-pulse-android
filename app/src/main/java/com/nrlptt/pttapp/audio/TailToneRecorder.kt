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
    private val dataLock = Any()
    @Volatile private var active = false
    private var job: Job? = null
    private var recorder: AudioRecord? = null
    private val data = ByteArrayOutputStream()
    val isRecording: Boolean get() = active && job?.isActive == true

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (isRecording) return true
        synchronized(dataLock) { data.reset() }
        val minimum = AudioRecord.getMinBufferSize(16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                16_000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minimum.coerceAtLeast(0), 8192),
            )
        }.getOrNull() ?: return false
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            return false
        }
        val started = runCatching { record.startRecording() }.isSuccess
        if (!started) {
            runCatching { record.release() }
            return false
        }
        recorder = record
        active = true
        job = scope.launch {
            val buffer = ByteArray(3200)
            try {
                while (isActive && active) {
                    val currentSize = synchronized(dataLock) { data.size() }
                    if (currentSize >= 480_000) break
                    val count = runCatching { record.read(buffer, 0, buffer.size) }.getOrDefault(-1)
                    if (count > 0) {
                        synchronized(dataLock) { data.write(buffer, 0, count) }
                    } else if (count < 0) {
                        break
                    }
                }
            } finally {
                active = false
                runCatching { record.stop() }
                runCatching { record.release() }
            }
        }
        return true
    }

    fun stop(): ShortArray {
        active = false
        val runningJob = job
        job = null
        val rec = recorder
        recorder = null
        runCatching { rec?.stop() }
        runningJob?.cancel()
        if (runningJob != null) {
            runCatching { kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(500) { runningJob.join() } } }
        }
        runCatching { rec?.release() }
        val bytes = synchronized(dataLock) { data.toByteArray() }
        val buffer = ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(buffer.remaining()).also(buffer::get)
    }
}
