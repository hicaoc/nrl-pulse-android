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
    private var lastRawSequence: Int? = null
    private var lastPayloadHash: Int = 0
    private var consecutiveSameRawSequence = 0
    private var syntheticSequenceMode = false
    private var syntheticSequence = 0

    @Synchronized
    fun accept(packet: NrlPacket) {
        if (closed || packet.type !in setOf(NrlPacketType.VOICE, NrlPacketType.OPUS, NrlPacketType.SERVER_VOICE)) return
        val identity = "${packet.displayCallsign}-${packet.displaySsid}"
        val rawSeq = packet.sequence and 0xffff
        val payloadHash = packet.payload.contentHashCode()
        val speakerChanged = identity != speaker || packetType != packet.type
        val resumedWithResetSeq = !speakerChanged && idleTicks >= IDLE_RESET_TICKS && lastRawSequence?.let { prev ->
            val forwardDelta = (rawSeq - prev) and 0xffff
            forwardDelta == 0 || forwardDelta >= 0x8000 || forwardDelta > MAX_RESUME_FORWARD_JUMP
        } == true

        if (speakerChanged || resumedWithResetSeq) {
            clearDecoder()
            jitter = JitterBuffer()
            speaker = identity
            packetType = packet.type
            hasAudio = false
            idleTicks = 0
            lastRawSequence = null
            lastPayloadHash = 0
            consecutiveSameRawSequence = 0
            syntheticSequenceMode = false
            syntheticSequence = 0
            if (packet.type == NrlPacketType.OPUS) ensureOpus()
            generation++
        }

        val effectiveSequence = if (syntheticSequenceMode) {
            if (lastRawSequence != null && rawSeq != lastRawSequence) {
                // Sender resumed real sequence numbers; stay monotonic within current transmission.
                syntheticSequence = (syntheticSequence + 1) and 0xffff
            } else {
                syntheticSequence = (syntheticSequence + 1) and 0xffff
            }
            syntheticSequence
        } else if (lastRawSequence != null && rawSeq == lastRawSequence) {
            consecutiveSameRawSequence++
            val differentPayload = payloadHash != lastPayloadHash
            if (differentPayload || consecutiveSameRawSequence >= CONSTANT_SEQ_THRESHOLD) {
                // Some NRL hardware nodes/gateways keep sequence constant (e.g. 0) across frames.
                syntheticSequenceMode = true
                syntheticSequence = (rawSeq + 1) and 0xffff
                syntheticSequence
            } else {
                rawSeq
            }
        } else {
            consecutiveSameRawSequence = 0
            rawSeq
        }

        lastRawSequence = rawSeq
        lastPayloadHash = payloadHash
        idleTicks = 0
        jitter.push(effectiveSequence, packet.payload)
    }

    @Synchronized
    fun tick(): ShortArray? {
        if (closed || speaker.isEmpty()) return null
        val frame = jitter.next()
        if (frame == null) {
            val plc = if (hasAudio && opus != null && idleTicks < 5) {
                runCatching { opus?.decode(ByteArray(0)) }.onFailure(onError).getOrNull()
            } else {
                null
            }
            idleTicks++
            if (plc != null) runCatching { sink(plc, 16_000) }.onFailure(onError)
            return plc
        }
        val pcm = when {
            opus != null -> runCatching { opus?.decode(frame.payload) }.onFailure(onError).getOrNull()
            else -> {
                val decoded = g711.decode(frame.payload)
                if (decoded.size < 160) decoded + ShortArray(160 - decoded.size) else decoded
            }
        } ?: return null
        idleTicks = 0
        hasAudio = true
        runCatching { sink(pcm, if (opus != null) 16_000 else 8_000) }.onFailure(onError)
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
        lastRawSequence = null
        lastPayloadHash = 0
        consecutiveSameRawSequence = 0
        syntheticSequenceMode = false
        syntheticSequence = 0
    }

    @Synchronized
    fun jitterStats() = jitter.stats

    @Synchronized
    fun bufferedPackets(): Int = jitter.bufferedCount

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
        if (opus == null) opus = runCatching { opusFactory() }.onFailure(onError).getOrNull()
    }

    @Synchronized
    fun configureCodec(type: NrlPacketType) {
        if (type == NrlPacketType.OPUS) ensureOpus() else clearDecoder()
    }

    private companion object {
        const val IDLE_RESET_TICKS = 15
        const val MAX_RESUME_FORWARD_JUMP = 50
        const val CONSTANT_SEQ_THRESHOLD = 2
    }
}
