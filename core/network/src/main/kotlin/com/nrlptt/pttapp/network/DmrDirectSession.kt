package com.nrlptt.pttapp.network

import com.nrlptt.pttapp.codec.AmbePlusCodec
import com.nrlptt.pttapp.codec.NativeAmbePlusCodec
import com.nrlptt.pttapp.protocol.DmrDFrame
import com.nrlptt.pttapp.protocol.DmrFrameCodec
import com.nrlptt.pttapp.protocol.DmrFrameParameters
import kotlin.random.Random
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DmrDirectSession(
    private val client: HomebrewClient,
    private val vocoderFactory: () -> AmbePlusCodec = ::NativeAmbePlusCodec,
    private val streamIdGenerator: () -> Long = { Random.nextLong() and 0xffffffffL },
    private val rxTimeoutMs: Long = 2000,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }),
) : AutoCloseable {
    private val lock = Any()
    private var hasConfiguration = false
    private var sourceId = 0L
    private var selectedTalkgroup = 0L
    private var slot1Talkgroup = 0L
    private var slot2Talkgroup = 0L
    private var dualSlotMonitor = false
    private var repeaterId = 0L
    private var slot = 2
    private var colorCode = 1

    private class SlotRxState {
        var vocoder: AmbePlusCodec? = null
        var streamId: Long? = null
        var sourceId: Long = 0L
        var watchdog: Job? = null
    }

    private var txVocoder: AmbePlusCodec? = null
    private val slotRx = mapOf(1 to SlotRxState(), 2 to SlotRxState())
    private var txParameters: DmrFrameParameters? = null
    private var txPcm = ShortArray(0)
    private var txAmbe = ByteArray(0)
    private var tailAmbeFrames = emptyList<ByteArray>()
    private var sequence = 0
    private var burst = 0
    private var txActive = false
    private var txGeneration = 0L
    private var txTailJob: Job? = null

    @Volatile var onPcm: ((ShortArray) -> Unit)? = null
    @Volatile var onSlotPcm: ((slot: Int, samples: ShortArray) -> Unit)? = null
    @Volatile var onRxStart: ((sourceId: Long, slot: Int, talkgroup: Long) -> Unit)? = null
    @Volatile var onRxEnd: (() -> Unit)? = null
    @Volatile var onSlotRxEnd: ((slot: Int) -> Unit)? = null
    val isTransmitting: Boolean get() = synchronized(lock) { txActive }
    val state: HomebrewConnectionState get() = client.state.value

    init {
        scope.launch {
            client.frames.collect { frame ->
                synchronized(lock) { receive(frame) }
            }
        }
        scope.launch {
            client.state.collect { status ->
                if (status != HomebrewConnectionState.CONNECTED) {
                    synchronized(lock) {
                        resetTx()
                        resetRx()
                    }
                }
            }
        }
    }

    fun connect(
        configuration: HomebrewServerConfiguration,
        sourceId: Long,
        destinationId: Long,
        slot: Int,
        colorCode: Int,
    ) {
        synchronized(lock) {
            this.sourceId = sourceId
            selectedTalkgroup = destinationId
            if (slot == 1) slot1Talkgroup = destinationId else slot2Talkgroup = destinationId
            repeaterId = configuration.essid
            this.slot = if (slot == 1) 1 else 2
            this.colorCode = colorCode
            hasConfiguration = true
            resetTx()
            resetRx()
        }
        client.connect(configuration)
    }

    fun disconnect() {
        synchronized(lock) {
            hasConfiguration = false
            resetTx()
            resetRx()
        }
        client.disconnect()
    }

    fun selectTalkgroup(talkgroup: Long) {
        synchronized(lock) {
            selectedTalkgroup = talkgroup
            if (slot == 1) slot1Talkgroup = talkgroup else slot2Talkgroup = talkgroup
        }
    }

    fun configureSlots(activeSlot: Int, slot1TG: Long, slot2TG: Long, dualSlotMonitor: Boolean) {
        synchronized(lock) {
            slot = if (activeSlot == 1) 1 else 2
            slot1Talkgroup = slot1TG
            slot2Talkgroup = slot2TG
            selectedTalkgroup = if (slot == 1) slot1TG else slot2TG
            this.dualSlotMonitor = dualSlotMonitor
            if (!dualSlotMonitor) {
                resetRxSlot(if (slot == 1) 2 else 1)
            }
        }
    }

    fun startPtt(engineRunning: Boolean, playbackOnly: Boolean): Boolean {
        if (!DmrPttGuard.canStart(engineRunning, playbackOnly, client.state.value, isTransmitting)) return false
        return startPtt()
    }

    fun startPtt(): Boolean = synchronized(lock) {
        if (!hasConfiguration || client.state.value != HomebrewConnectionState.CONNECTED || txActive) return@synchronized false
        val vocoder = try { vocoderFactory() } catch (_: Throwable) { return@synchronized false }
        val parameters = DmrFrameParameters(
            sourceId = sourceId,
            destinationId = selectedTalkgroup,
            repeaterId = repeaterId,
            streamId = streamIdGenerator() and 0xffffffffL,
            slot = slot,
            colorCode = colorCode,
        )
        val header = try { DmrFrameCodec.voiceLcHeader(parameters) } catch (_: Throwable) {
            vocoder.close()
            return@synchronized false
        }
        resetRx()
        txVocoder = vocoder
        txParameters = parameters
        txPcm = ShortArray(0)
        txAmbe = ByteArray(0)
        sequence = 0
        burst = 0
        txActive = true
        client.sendFrame(header)
        true
    }

    fun setTailToneFrames(frames: List<ByteArray>) {
        synchronized(lock) { tailAmbeFrames = frames.filter { it.size == 9 }.map(ByteArray::copyOf) }
    }

    fun appendPcm(pcm: ShortArray) {
        synchronized(lock) {
            val vocoder = txVocoder
            if (!txActive || vocoder == null || pcm.isEmpty()) return
            txPcm += pcm
            encodeBufferedPcm(vocoder)
        }
    }

    fun stopPtt() {
        synchronized(lock) {
            val vocoder = txVocoder
            val parameters = txParameters
            if (!txActive || vocoder == null || parameters == null) return
            if (txPcm.isNotEmpty()) {
                val sampleCount = (txPcm.size + 159) / 160 * 160
                txPcm += ShortArray(sampleCount - txPcm.size)
                encodeBufferedPcm(vocoder)
            }
            val tailFrames = tailAmbeFrames
            tailAmbeFrames = emptyList()
            if (tailFrames.isNotEmpty()) {
                tailFrames.forEach { frame -> txAmbe += frame }
                while (txAmbe.isNotEmpty() && txAmbe.size % 27 != 0) txAmbe += SILENCE_AMBE
                val bursts = mutableListOf<ByteArray>()
                while (txAmbe.isNotEmpty()) {
                    bursts += txAmbe.copyOfRange(0, 27)
                    txAmbe = txAmbe.copyOfRange(27, txAmbe.size)
                }
                val packets = bursts.mapIndexed { index, ambe ->
                    DmrFrameCodec.voiceBurst(
                        ambe = ambe,
                        burst = (burst + index) % 6,
                        sequence = (sequence + index + 1) and 0xff,
                        parameters = parameters,
                    )
                }
                val expectedGeneration = txGeneration
                burst = (burst + bursts.size) % 6
                sequence = (sequence + bursts.size) and 0xff
                txTailJob = scope.launch {
                    packets.forEachIndexed { index, packet ->
                        if (index > 0) delay(60)
                        synchronized(lock) {
                            if (txGeneration == expectedGeneration) client.sendFrame(packet)
                        }
                    }
                    delay(60)
                    synchronized(lock) {
                        if (txGeneration == expectedGeneration) {
                            client.sendFrame(DmrFrameCodec.terminator(nextSequence(), parameters))
                            resetTx()
                        }
                    }
                }
                return
            }
            repeat(2) {
                runCatching { vocoder.encode(ShortArray(160)) }.getOrNull()?.let(::appendAmbe)
            }
            while (txAmbe.isNotEmpty()) appendAmbe(SILENCE_AMBE)
            client.sendFrame(DmrFrameCodec.terminator(nextSequence(), parameters))
            client.flushPendingFrames()
            resetTx()
        }
    }

    private fun encodeBufferedPcm(vocoder: AmbePlusCodec) {
        while (txPcm.size >= 160) {
            val input = txPcm.copyOfRange(0, 160)
            txPcm = txPcm.copyOfRange(160, txPcm.size)
            val ambe = runCatching { vocoder.encode(input) }.getOrNull() ?: continue
            if (ambe.size == 9) appendAmbe(ambe)
        }
    }

    private fun appendAmbe(ambe: ByteArray) {
        if (ambe.size != 9) return
        txAmbe += ambe
        sendVoiceIfReady()
    }

    private fun sendVoiceIfReady() {
        val parameters = txParameters ?: return
        if (txAmbe.size < 27) return
        val frames = txAmbe.copyOfRange(0, 27)
        txAmbe = txAmbe.copyOfRange(27, txAmbe.size)
        client.sendFrame(DmrFrameCodec.voiceBurst(frames, burst, nextSequence(), parameters))
        burst = (burst + 1) % 6
    }

    private fun nextSequence(): Int {
        sequence = (sequence + 1) and 0xff
        return sequence
    }

    private fun receive(packet: ByteArray) {
        if (!hasConfiguration || txActive) return
        val frame = try { DmrDFrame.parse(packet) } catch (_: Throwable) { return }
        if (!isCurrentCall(frame)) return
        val rxSlot = frame.slot
        val state = slotRx[rxSlot] ?: return
        if (frame.isEndOfTransmission) {
            if (state.streamId == frame.streamId && state.sourceId == frame.sourceId) resetRxSlot(rxSlot)
            return
        }
        if (!frame.isHeader && !frame.isVoice) return
        val activeStream = state.streamId
        if (activeStream != null && (activeStream != frame.streamId || state.sourceId != frame.sourceId)) return
        if (activeStream != frame.streamId || state.sourceId != frame.sourceId || state.vocoder == null) {
            resetRxSlot(rxSlot)
            val vocoder = try { vocoderFactory() } catch (_: Throwable) { return }
            state.vocoder = vocoder
            state.streamId = frame.streamId
            state.sourceId = frame.sourceId
            onRxStart?.let { cb -> runCatching { cb(frame.sourceId, rxSlot, frame.destinationId) } }
        }
        restartRxWatchdog(rxSlot, frame.streamId)
        if (!frame.isVoice) return
        val vocoder = state.vocoder ?: return
        frame.ambeFrames.forEach { ambe ->
            runCatching { vocoder.decode(ambe) }.getOrNull()?.let { samples ->
                onSlotPcm?.let { cb -> runCatching { cb(rxSlot, samples) } }
                onPcm?.let { cb -> runCatching { cb(samples) } }
            }
        }
    }

    private fun isCurrentCall(frame: DmrDFrame): Boolean {
        if (dualSlotMonitor) {
            if (frame.slot !in 1..2) return false
        } else if (frame.slot != slot) return false
        return if (frame.isGroupCall) frame.destinationId > 0 else frame.destinationId == sourceId
    }

    private fun restartRxWatchdog(rxSlot: Int, streamId: Long) {
        val state = slotRx[rxSlot] ?: return
        state.watchdog?.cancel()
        state.watchdog = scope.launch {
            delay(rxTimeoutMs)
            synchronized(lock) {
                if (state.streamId == streamId) resetRxSlot(rxSlot)
            }
        }
    }

    private fun resetTx() {
        txGeneration++
        txTailJob?.cancel()
        txTailJob = null
        txActive = false
        txVocoder?.close()
        txVocoder = null
        txParameters = null
        txPcm = ShortArray(0)
        txAmbe = ByteArray(0)
        tailAmbeFrames = emptyList()
        sequence = 0
        burst = 0
    }

    private fun resetRx() {
        resetRxSlot(1)
        resetRxSlot(2)
    }

    private fun resetRxSlot(rxSlot: Int) {
        val state = slotRx[rxSlot] ?: return
        state.watchdog?.cancel()
        state.watchdog = null
        val hadStream = state.streamId != null
        state.streamId = null
        state.sourceId = 0
        state.vocoder?.close()
        state.vocoder = null
        if (hadStream) {
            onSlotRxEnd?.let { cb -> runCatching { cb(rxSlot) } }
            onRxEnd?.let { cb -> runCatching { cb() } }
        }
    }

    override fun close() {
        disconnect()
        scope.cancel()
    }

    companion object {
        val SILENCE_AMBE = byteArrayOf(0xb9.toByte(), 0xe8.toByte(), 0x81.toByte(), 0x52, 0x61, 0x73, 0, 0x2a, 0x6b)
    }
}
