package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.codec.FmoOpusCodec
import com.nrlptt.pttapp.codec.ImaAdpcmCodec
import com.nrlptt.pttapp.codec.ImaAdpcmState
import com.nrlptt.pttapp.codec.OpusCodec
import com.nrlptt.pttapp.network.mqtt.MqttClient
import com.nrlptt.pttapp.network.mqtt.MqttConnectionState
import com.nrlptt.pttapp.protocol.FmoFrame
import com.nrlptt.pttapp.security.fmo.FmoIdentity
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class FmoVoiceMode { OPUS, ADPCM }
enum class FmoVoiceCodec { OPUS, ADPCM }
data class FmoVoiceStatistics(
    val activeSpeaker: String = "",
    val activeUid: ULong = 0u,
    val rxFrames: ULong = 0u,
    val attemptedTxFrames: ULong = 0u,
    val rxPackets: ULong = 0u,
    val attemptedTxPackets: ULong = 0u,
    val rxCodec: FmoVoiceCodec? = null,
    val txCodec: FmoVoiceCodec? = null,
)

class FmoVoiceSession(
    private val mqtt: MqttClient,
    private val identity: FmoIdentity,
    private val codec: OpusCodec = FmoOpusCodec(),
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }),
) : AutoCloseable {
    private data class TxState(
        val mode: FmoVoiceMode,
        val owner: Long,
        val timestamp1: UInt,
        var pcm: ShortArray = ShortArray(0),
        var pendingOpus: List<ByteArray> = emptyList(),
        var tailOpus: List<ByteArray> = emptyList(),
        var pendingAdpcm: List<ByteArray> = emptyList(),
        var packetsSent: ULong = 0u,
        var framesSent: Long = 0,
        var adpcmState: ImaAdpcmState = ImaAdpcmState(),
        var adpcmSequence: Int = 0,
    )
    private val txLock = Any()
    private val rxLock = Any()
    private var tx: TxState? = null
    private var tailGeneration = 0L
    private var tailJob: Job? = null
    private var closed = false
    @Volatile var onPcm: ((ShortArray) -> Unit)? = null
    private val mutableStatistics = MutableStateFlow(FmoVoiceStatistics())
    val statistics = mutableStatistics.asStateFlow()
    val isTransmitting: Boolean get() = synchronized(txLock) {
        tx?.owner == mqtt.connectionGeneration && mqtt.state.value == MqttConnectionState.Connected
    }

    init {
        scope.launch { mqtt.rawPayloads.collect { payload -> receiveRaw(payload) } }
        scope.launch {
            mqtt.state.collect { status ->
                if (status != MqttConnectionState.Connected) synchronized(txLock) { resetTx() }
            }
        }
    }

    fun startPtt(mode: FmoVoiceMode = FmoVoiceMode.OPUS) {
        check(mqtt.state.value == MqttConnectionState.Connected) { "MQTT 未连接" }
        synchronized(txLock) {
            check(!closed && tailJob == null) { "FMO 发射尚未结束" }
            if (tx?.owner != mqtt.connectionGeneration) tx = null
            check(tx == null) { "FMO 已在发射" }
            tx = TxState(mode, mqtt.connectionGeneration, nowMillis().coerceAtLeast(0).toUInt())
            mutableStatistics.value = statistics.value.copy(txCodec = FmoVoiceCodec.valueOf(mode.name))
        }
    }

    fun setTailTonePackets(packets: List<ByteArray>) {
        synchronized(txLock) { if (!closed) tx?.tailOpus = packets.filter(ByteArray::isNotEmpty) }
    }

    fun feedPcm(pcm: ShortArray) {
        synchronized(txLock) {
            val current = tx ?: throw IllegalStateException("FMO 尚未开始发射")
            if (current.owner != mqtt.connectionGeneration) { tx = null; throw IllegalStateException("FMO 连接已更换") }
            if (mqtt.state.value != MqttConnectionState.Connected) { tx = null; throw IllegalStateException("MQTT 未连接") }
            current.pcm += pcm
            when (current.mode) {
                FmoVoiceMode.OPUS -> encodeOpus(current)
                FmoVoiceMode.ADPCM -> encodeAdpcm(current)
            }
        }
    }

    fun stopPtt() {
        val current = synchronized(txLock) {
            val active = tx ?: return
            tx = null
            if (active.owner != mqtt.connectionGeneration || mqtt.state.value != MqttConnectionState.Connected) return
            when (active.mode) {
                FmoVoiceMode.OPUS -> runCatching { flushOpus(active) }
                FmoVoiceMode.ADPCM -> runCatching { flushAdpcm(active) }
            }
            active
        }
        if (current.mode == FmoVoiceMode.OPUS) {
            scheduleTail(current)
        }
    }

    private fun encodeOpus(state: TxState) {
        while (state.pcm.size >= 320) {
            val samples = state.pcm.copyOfRange(0, 320)
            state.pcm = state.pcm.copyOfRange(320, state.pcm.size)
            state.pendingOpus += codec.encode(samples)
            if (state.pendingOpus.size == 6) sendOpus(state)
        }
    }
    private fun flushOpus(state: TxState) {
        if (state.pcm.isNotEmpty()) {
            state.pendingOpus += codec.encode(padded(state.pcm, 320))
            state.pcm = ShortArray(0)
        }
        if (state.pendingOpus.isNotEmpty()) sendOpus(state)
    }
    private fun sendOpus(state: TxState) {
        val packets = state.pendingOpus
        state.pendingOpus = emptyList()
        val frame = FmoFrame.buildOpus(identity.callsign, identity.uid.toUInt(), state.timestamp1,
            (state.timestamp1 + (state.packetsSent * 40u).toUInt()).toUInt(), packets, if (state.framesSent < 3) 0 else 9)
        state.packetsSent += packets.size.toULong()
        state.framesSent++
        publish(state.owner, frame.encode(), packets.size)
    }

    private fun encodeAdpcm(state: TxState) {
        while (state.pcm.size >= 640) {
            val samples = state.pcm.copyOfRange(0, 640)
            state.pcm = state.pcm.copyOfRange(640, state.pcm.size)
            state.pendingAdpcm += encodeAdpcmBlock(samples, state)
            if (state.pendingAdpcm.size == 3) sendAdpcm(state)
        }
    }
    private fun flushAdpcm(state: TxState) {
        if (state.pcm.size >= 2) state.pendingAdpcm += encodeAdpcmBlock(padded(state.pcm, 640), state)
        state.pcm = ShortArray(0)
        if (state.pendingAdpcm.isNotEmpty()) sendAdpcm(state)
    }
    private fun encodeAdpcmBlock(samples: ShortArray, state: TxState): ByteArray {
        val previous = state.adpcmState.previousSample.toInt()
        val header = byteArrayOf(state.adpcmSequence.toByte(), 0, previous.toByte(), (previous ushr 8).toByte(),
            state.adpcmState.index.toByte(), 0, 0x40, 0xaa.toByte())
        state.adpcmSequence = (state.adpcmSequence + 1) and 0xff
        return header + ImaAdpcmCodec.encode(samples, state.adpcmState)
    }
    private fun sendAdpcm(state: TxState) {
        val payloads = state.pendingAdpcm
        state.pendingAdpcm = emptyList()
        val frame = FmoFrame.buildAdpcm(identity.callsign, identity.uid.toUInt(), state.timestamp1,
            (state.timestamp1 + (state.packetsSent * 80u).toUInt()).toUInt(), payloads, if (state.framesSent < 3) 0 else 9)
        state.packetsSent += payloads.size.toULong()
        state.framesSent++
        publish(state.owner, frame.encode(), payloads.size)
    }

    private fun scheduleTail(state: TxState) {
        if (state.tailOpus.isEmpty()) return
        val chunks = state.tailOpus.chunked(6)
        val generation = ++tailGeneration
        tailJob = scope.launch {
            try {
                chunks.forEachIndexed { index, packets ->
                    if (index > 0) delay(120)
                    val frame = FmoFrame.buildOpus(identity.callsign, identity.uid.toUInt(), state.timestamp1,
                        (state.timestamp1 + ((state.packetsSent + (index * 6).toULong()) * 40u).toUInt()).toUInt(), packets, 0)
                    val current = synchronized(txLock) { generation == tailGeneration && !closed }
                    if (current) runCatching { publish(state.owner, frame.encode(), packets.size) }
                }
            } finally {
                synchronized(txLock) { if (generation == tailGeneration) tailJob = null }
            }
        }
    }

    private fun publish(owner: Long, payload: ByteArray, packetCount: Int) {
        if (owner != mqtt.connectionGeneration || mqtt.state.value != MqttConnectionState.Connected) return
        if (mqtt.publish("FMO/RAW", payload)) {
            mutableStatistics.value = statistics.value.copy(
                attemptedTxFrames = statistics.value.attemptedTxFrames + 1u,
                attemptedTxPackets = statistics.value.attemptedTxPackets + packetCount.toULong(),
            )
        }
    }

    private fun receiveRaw(payload: ByteArray) {
        synchronized(rxLock) {
            if (closed || mqtt.state.value != MqttConnectionState.Connected) return
            val frame = runCatching { FmoFrame.parse(payload) }.getOrNull() ?: return
            val adpcm = frame.adpcmPayloads.isNotEmpty()
            val packets = if (adpcm) frame.adpcmPayloads else frame.opusPackets
            if (packets.isEmpty()) return
            mutableStatistics.value = statistics.value.copy(activeSpeaker = frame.callsign, activeUid = frame.uid.toULong(),
                rxFrames = statistics.value.rxFrames + 1u, rxCodec = if (adpcm) FmoVoiceCodec.ADPCM else FmoVoiceCodec.OPUS)
            val decoded = mutableListOf<ShortArray>()
            try {
                if (adpcm) packets.forEach { data ->
                    val previous = ((data[2].toInt() and 0xff) or ((data[3].toInt() and 0xff) shl 8)).toShort()
                    val state = ImaAdpcmState(previous, data[4].toInt() and 0xff)
                    decoded += ImaAdpcmCodec.decode(data.copyOfRange(8, data.size), state)
                } else packets.forEach { decoded += codec.decode(it) }
            } catch (_: Throwable) { return }
            if (mqtt.state.value != MqttConnectionState.Connected) return
            mutableStatistics.value = statistics.value.copy(rxPackets = statistics.value.rxPackets + decoded.size.toULong())
            decoded.forEach { samples -> if (mqtt.state.value == MqttConnectionState.Connected) runCatching { onPcm?.invoke(samples) } }
        }
    }

    private fun padded(input: ShortArray, size: Int): ShortArray {
        val result = ShortArray(size)
        input.copyInto(result)
        if (input.isNotEmpty()) for (index in input.size until size) result[index] = input.last()
        return result
    }
    private fun resetTx() {
        tx = null
        tailGeneration++
        tailJob?.cancel()
        tailJob = null
    }
    override fun close() {
        synchronized(txLock) { closed = true; resetTx() }
        onPcm = null
        scope.cancel()
        codec.close()
    }
}
