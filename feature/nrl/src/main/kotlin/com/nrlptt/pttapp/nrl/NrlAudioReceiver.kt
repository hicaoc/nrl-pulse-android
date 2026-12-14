package com.nrlptt.pttapp.nrl

import com.nrlptt.pttapp.audio.JitterBuffer
import com.nrlptt.pttapp.codec.G711Codec
import com.nrlptt.pttapp.codec.NativeOpusCodec
import com.nrlptt.pttapp.codec.OpusCodec
import com.nrlptt.pttapp.protocol.NrlPacket
import com.nrlptt.pttapp.protocol.NrlPacketType

class NrlAudioReceiver(
    private val sink: (ShortArray, Int) -> Unit = { _, _ -> },
    private val opusFactory: () -> OpusCodec = { NativeOpusCodec(decoderOnly = true) },
    private val onError: (Throwable) -> Unit = {},
) : AutoCloseable {
    private val g711 = G711Codec()
    private var jitter = JitterBuffer()
    private var speaker = ""
    private var packetType: NrlPacketType? = null
    private var opus: OpusCodec? = null
    private var closed = false
    private var idleTicks = 0
    private var hasAudio = false
    private var generation = 0L

    @Synchronized
    fun accept(packet: NrlPacket) {
        if (closed || packet.type !in setOf(NrlPacketType.VOICE, NrlPacketType.OPUS, NrlPacketType.SERVER_VOICE)) return
        val identity = "${packet.displayCallsign}-${packet.displaySsid}"
        if (identity != speaker || packetType != packet.type) {
            clearDecoder()
            jitter = JitterBuffer()
            speaker = identity
            packetType = packet.type
            hasAudio = false
            idleTicks = 0
            if (packet.type == NrlPacketType.OPUS) ensureOpus()
            generation++
        }
        idleTicks = 0
        jitter.push(packet.sequence, packet.payload)
    }

    @Synchronized
    fun tick(): ShortArray? {
        if (closed || speaker.isEmpty()) return null
        val frame = jitter.next()
        val pcm = when {
            frame == null && hasAudio && opus != null && idleTicks < 5 -> runCatching { opus?.decode(ByteArray(0)) }.onFailure(onError).getOrNull()
            frame == null -> null
            opus != null -> runCatching { opus?.decode(frame.payload) }.onFailure(onError).getOrNull()
            else -> {
                val decoded = g711.decode(frame.payload)
                if (decoded.size < 160) decoded + ShortArray(160 - decoded.size) else decoded
            }
        } ?: return null
        idleTicks = if (frame == null) idleTicks + 1 else 0
        if (frame != null) hasAudio = true
        sink(pcm, if (opus != null) 16_000 else 8_000)
        return pcm
    }

    @Synchronized
    fun reset() {
        generation++
        clearDecoder()
        jitter = JitterBuffer()
        speaker = ""
        packetType = null
        idleTicks = 0
        hasAudio = false
    }

    @Synchronized
    override fun close() {
        if (closed) return
        reset()
        closed = true
    }

    private fun clearDecoder() {
        opus?.close()
        opus = null
    }

    private fun ensureOpus() {
        if (opus == null) opus = opusFactory()
    }

    @Synchronized
    fun configureCodec(type: NrlPacketType) {
        if (type == NrlPacketType.OPUS) ensureOpus() else clearDecoder()
    }
}
