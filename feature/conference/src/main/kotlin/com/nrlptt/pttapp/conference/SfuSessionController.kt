package com.nrlptt.pttapp.conference

import com.nrlptt.pttapp.audio.JitterBuffer
import com.nrlptt.pttapp.codec.NativeOpusCodec
import com.nrlptt.pttapp.codec.OpusCodec
import com.nrlptt.pttapp.codec.OpusRecording
import com.nrlptt.pttapp.protocol.NrlPacket
import com.nrlptt.pttapp.protocol.NrlPacketType
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.sqrt

data class SfuSpeakerState(
    val id: String,
    val level: Float,
    val speaking: Boolean,
    val muted: Boolean,
    val lastAudioAt: Long,
)

class SfuAudioReceiver(
    private val sink: (String, ShortArray) -> Unit = { _, _ -> },
    private val opusFactory: () -> OpusCodec = { NativeOpusCodec(decoderOnly = true) },
    private val onError: (Throwable) -> Unit = {},
) : AutoCloseable {
    private class Session(val codec: OpusCodec, val joinedAt: Long) {
        var jitter = JitterBuffer()
        var hasAudio = false
        var idleTicks = 0
        var lastPacketAt = joinedAt
        var lastAudioAt = joinedAt
        var level = 0f
    }

    private val sessions = mutableMapOf<String, Session>()
    private val muted = mutableSetOf<String>()
    private var closed = false

    @Synchronized
    fun accept(packet: NrlPacket, nowMs: Long) {
        if (closed || packet.type != NrlPacketType.OPUS) return
        val id = "${packet.displayCallsign}-${packet.displaySsid}"
        val session = sessions.getOrPut(id) { Session(opusFactory(), nowMs) }
        session.lastPacketAt = nowMs
        session.idleTicks = 0
        session.jitter.push(packet.sequence, packet.payload)
    }

    fun tick(nowMs: Long) {
        val output = mutableListOf<Pair<String, ShortArray>>()
        synchronized(this) {
            if (closed) return
            val stale = sessions.filterValues { nowMs - it.lastPacketAt >= 5000 }
            stale.forEach { (id, session) -> session.codec.close(); sessions.remove(id) }
            sessions.forEach { (id, session) ->
                val frame = session.jitter.next()
                val pcm = when {
                    frame == null && session.hasAudio && session.idleTicks < 5 -> runCatching { session.codec.decode(ByteArray(0)) }.onFailure(onError).getOrNull()
                    frame == null -> null
                    else -> runCatching { session.codec.decode(frame.payload) }.onFailure(onError).getOrNull()
                } ?: return@forEach
                session.idleTicks = if (frame == null) session.idleTicks + 1 else 0
                if (frame != null) session.hasAudio = true
                session.lastAudioAt = nowMs
                val energy = pcm.fold(0.0) { sum, sample -> sum + sample.toDouble() * sample.toDouble() }
                session.level = if (pcm.isNotEmpty()) (sqrt(energy / pcm.size) / 32768.0).toFloat().takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f else 0f
                if (id !in muted) output += id to pcm
            }
        }
        output.forEach { (id, pcm) -> sink(id, pcm) }
    }

    @Synchronized
    fun setMuted(id: String, value: Boolean) {
        if (value) muted += id else muted -= id
    }

    @Synchronized
    fun speakers(nowMs: Long): List<SfuSpeakerState> = sessions.map { (id, session) ->
        SfuSpeakerState(id, session.level, nowMs - session.lastAudioAt < 700, id in muted, session.lastAudioAt)
    }.sortedWith(compareByDescending<SfuSpeakerState> { it.speaking }.thenByDescending { it.lastAudioAt }.thenBy { it.id })

    @Synchronized
    fun reset() {
        sessions.values.forEach { it.codec.close() }
        sessions.clear()
        muted.clear()
    }

    override fun close() {
        synchronized(this) {
            if (closed) return
            reset()
            closed = true
        }
    }
}

data class SfuRecordedTransmission(
    val id: String,
    val speaker: String,
    val packet: NrlPacket,
    val startedAt: Long,
    val durationSeconds: Double,
    val audio: ByteArray,
)

class SfuRecordTracker(
    private val idleMs: Long = 700,
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
) {
    private class Track(
        val id: String,
        val speaker: String,
        val startedAt: Long,
        var packet: NrlPacket,
    ) {
        var lastPacketAt = startedAt
        val audio = ByteArrayOutputStream()
    }

    private val tracks = mutableMapOf<String, Track>()

    @Synchronized
    fun accept(packet: NrlPacket, nowMs: Long, recordAudio: Boolean = true) {
        if (packet.type != NrlPacketType.OPUS) return
        val speaker = "${packet.displayCallsign}-${packet.displaySsid}"
        val track = tracks.getOrPut(speaker) { Track(idFactory(), speaker, nowMs, packet) }
        track.packet = packet
        track.lastPacketAt = nowMs
        if (recordAudio) {
            OpusRecording.appendFrame(track.audio, packet.payload)
        }
    }

    @Synchronized
    fun finishIdle(nowMs: Long): List<SfuRecordedTransmission> {
        val completed = tracks.values.filter { nowMs - it.lastPacketAt >= idleMs }
            .sortedBy { it.startedAt }
            .map {
                SfuRecordedTransmission(
                    it.id, it.speaker, it.packet, it.startedAt,
                    (it.lastPacketAt - it.startedAt + 20) / 1000.0, it.audio.toByteArray(),
                )
            }
        completed.forEach { tracks.remove(it.speaker) }
        return completed
    }

    @Synchronized
    fun reset() = tracks.clear()
}
