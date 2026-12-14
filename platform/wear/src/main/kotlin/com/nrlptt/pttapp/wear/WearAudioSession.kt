package com.nrlptt.pttapp.wear

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import com.nrlptt.pttapp.model.BoundedWearAudioBuffer
import com.nrlptt.pttapp.model.WearAudioPacket
import java.util.concurrent.Executors

class WearAudioSession(context: Context, private val channel: ChannelClient.Channel) : AutoCloseable {
    private val appContext = context.applicationContext
    private val executor = Executors.newCachedThreadPool()
    private val outgoing = BoundedWearAudioBuffer(8)
    @Volatile private var running = true
    private var recorder: AudioRecord? = null
    private var player: AudioTrack? = null
    private var sequence = 0

    @SuppressLint("MissingPermission")
    fun start() {
        executor.execute {
            runCatching {
                val client = Wearable.getChannelClient(appContext)
                val input = Tasks.await(client.getInputStream(channel))
                val output = Tasks.await(client.getOutputStream(channel))
                val record = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT))
                val track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(16000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(4096).setTransferMode(AudioTrack.MODE_STREAM).build()
                recorder = record; player = track
                record.startRecording(); track.play()
                executor.execute { capture(record, output) }
                executor.execute { playback(track, input) }
                executor.execute { writePackets(output) }
            }.onFailure { close() }
        }
    }

    private fun capture(record: AudioRecord, output: java.io.OutputStream) {
        val samples = ShortArray(320)
        while (running) {
            val count = record.read(samples, 0, samples.size)
            if (count <= 0) continue
            val data = ByteArray(count * 2) { index ->
                val value = samples[index / 2].toInt()
                if (index % 2 == 0) value.toByte() else (value ushr 8).toByte()
            }
            outgoing.offer(WearAudioPacket(++sequence, data))
        }
    }
    private fun playback(track: AudioTrack, input: java.io.InputStream) {
        var lastSequence = -1
        val header = ByteArray(6)
        while (running && readFully(input, header)) {
            val size = java.nio.ByteBuffer.wrap(header, 4, 2).short.toInt() and 0xffff
            val data = ByteArray(size)
            if (!readFully(input, data)) break
            val packet = runCatching { WearAudioPacket.decode(header + data) }.getOrNull() ?: continue
            if (packet.sequence <= lastSequence) continue
            lastSequence = packet.sequence
            val samples = ShortArray(size / 2) { index ->
                val offset = index * 2
                ((data[offset].toInt() and 0xff) or (data[offset + 1].toInt() shl 8)).toShort()
            }
            track.write(samples, 0, samples.size)
        }
    }
    private fun writePackets(output: java.io.OutputStream) {
        while (running) {
            val packet = outgoing.poll()
            if (packet == null) { Thread.sleep(10); continue }
            output.write(packet.encode()); output.flush()
        }
    }
    private fun readFully(input: java.io.InputStream, data: ByteArray): Boolean {
        var offset = 0
        while (offset < data.size) {
            val count = input.read(data, offset, data.size - offset)
            if (count < 0) return false
            offset += count
        }
        return true
    }
    override fun close() {
        if (!running) return
        running = false
        runCatching { recorder?.stop() }; runCatching { player?.stop() }
        recorder?.release(); player?.release()
        runCatching { Wearable.getChannelClient(appContext).close(channel) }
        outgoing.clear()
        executor.shutdown()
    }
}
