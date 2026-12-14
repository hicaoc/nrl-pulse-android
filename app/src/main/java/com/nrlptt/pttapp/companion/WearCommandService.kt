package com.nrlptt.pttapp.companion

import android.content.Context
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.nrlptt.pttapp.model.BoundedWearAudioBuffer
import com.nrlptt.pttapp.model.WearAudioPacket
import com.nrlptt.pttapp.model.WearProtocol
import com.nrlptt.pttapp.widget.CompanionActionBus
import com.nrlptt.pttapp.model.CompanionAction
import com.nrlptt.pttapp.model.CompanionSnapshot
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableSharedFlow
import org.json.JSONObject

object WearAudioBus {
    val pcm = MutableSharedFlow<ShortArray>(extraBufferCapacity = 8)
    val commands = MutableSharedFlow<Boolean>(extraBufferCapacity = 4)
    var playback: ((ShortArray) -> Unit)? = null
}

class WearCommandService : WearableListenerService() {
    private val executor = Executors.newCachedThreadPool()
    @Volatile private var channel: ChannelClient.Channel? = null
    private val incoming = BoundedWearAudioBuffer()
    private val outgoing = BoundedWearAudioBuffer()
    @Volatile private var playbackPacket: WearAudioPacket? = null
    private var sequence = 0

    override fun onCreate() {
        super.onCreate()
        WearAudioBus.playback = { samples ->
            val bytes = ByteArray(samples.size * 2) { index ->
                val value = samples[index / 2].toInt()
                if (index % 2 == 0) value.toByte() else (value ushr 8).toByte()
            }
            val packet = WearAudioPacket(++sequence, bytes)
            playbackPacket = packet
            outgoing.offer(packet)
        }
    }

    override fun onMessageReceived(event: com.google.android.gms.wearable.MessageEvent) {
        when (event.path) {
            WearProtocol.START -> {
                WearAudioBus.commands.tryEmit(true)
                openAudio(event.sourceNodeId)
            }
            WearProtocol.STOP -> stopAudio()
        }
    }

    private fun openAudio(node: String) {
        closeChannel()
        executor.execute {
            runCatching {
                val opened = com.google.android.gms.tasks.Tasks.await(Wearable.getChannelClient(this).openChannel(node, WearProtocol.PCM_CHANNEL))
                channel = opened
                val input = com.google.android.gms.tasks.Tasks.await(Wearable.getChannelClient(this).getInputStream(opened))
                val output = com.google.android.gms.tasks.Tasks.await(Wearable.getChannelClient(this).getOutputStream(opened))
                TasksStreams.reader(input) { data ->
                    runCatching { WearAudioPacket.decode(data) }.getOrNull()?.let { packet ->
                        incoming.offer(packet)
                        WearAudioBus.pcm.tryEmit(packet.pcm.toShortAudio())
                    }
                }
                TasksStreams.writer(output, outgoing, { channel === opened })
            }.onFailure { stopAudio() }
        }
    }

    private fun closeChannel() {
        runCatching { channel?.let { Wearable.getChannelClient(this).close(it) } }
        channel = null
        incoming.clear(); outgoing.clear()
    }
    private fun stopAudio() {
        closeChannel()
        WearAudioBus.commands.tryEmit(false)
    }

    override fun onDestroy() { stopAudio(); executor.shutdown(); super.onDestroy() }
    override fun onPeerDisconnected(peer: com.google.android.gms.wearable.Node) { stopAudio() }
}

private object TasksStreams {
    fun reader(input: java.io.InputStream, onPacket: (ByteArray) -> Unit) {
        Thread {
            val header = ByteArray(6)
            while (true) {
                if (!readFully(input, header)) break
                val size = java.nio.ByteBuffer.wrap(header, 4, 2).short.toInt() and 0xffff
                val data = ByteArray(size)
                if (!readFully(input, data)) break
                onPacket(header + data)
            }
        }.apply { isDaemon = true; start() }
    }
    fun writer(output: java.io.OutputStream, buffer: BoundedWearAudioBuffer, isActive: () -> Boolean) {
        Thread {
            try {
                while (isActive() && !Thread.currentThread().isInterrupted) {
                    val packet = buffer.poll()
                    if (packet == null) {
                        Thread.sleep(10)
                        continue
                    }
                    output.write(packet.encode())
                    output.flush()
                }
            } catch (_: Exception) {
            } finally {
                runCatching { output.close() }
            }
        }.apply { isDaemon = true; start() }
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
}

private fun ByteArray.toShortAudio() = ShortArray(size / 2) { index ->
    val offset = index * 2
    ((this[offset].toInt() and 0xff) or (this[offset + 1].toInt() shl 8)).toShort()
}
