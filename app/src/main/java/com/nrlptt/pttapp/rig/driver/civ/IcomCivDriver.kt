package com.nrlptt.pttapp.rig.driver.civ

import com.nrlptt.pttapp.rig.driver.RigProtocolDriver
import com.nrlptt.pttapp.rig.model.RigConnectionState
import com.nrlptt.pttapp.rig.model.RigMeterMath
import com.nrlptt.pttapp.rig.model.RigMeterKind
import com.nrlptt.pttapp.rig.model.RigProfile
import com.nrlptt.pttapp.rig.model.RigPttPolicy
import com.nrlptt.pttapp.rig.model.RigSerialLogEntry
import com.nrlptt.pttapp.rig.model.RigSliderKind
import com.nrlptt.pttapp.rig.model.RigState
import com.nrlptt.pttapp.rig.model.RigToggleKind
import com.nrlptt.pttapp.rig.model.RigUserConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.ArrayDeque

class IcomCivDriver(
    private val profile: RigProfile,
    private val config: RigUserConfig,
    private val sendBytes: (ByteArray) -> Boolean,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val pacingMs: Long = 45L,
    private val responseTimeoutMs: Long = 450L,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : RigProtocolDriver {

    private data class QueuedCommand(
        val bytes: ByteArray,
        val cmd: Int,
        val subCmd: Int?,
        val retries: Int,
        val isPoll: Boolean,
        val label: String = "",
    )

    private data class PendingWait(
        val cmd: Int,
        val subCmd: Int?,
        val deferred: CompletableDeferred<CivFrame?>,
    )

    private val lock = Any()
    private val parser = CivFrameParser()
    private val recentTxBodies = ArrayDeque<ByteArray>()
    private val commandQueue = Channel<QueuedCommand>(capacity = 64)
    private val mutableState = MutableStateFlow(RigState.forProfile(profile))
    override val state = mutableState.asStateFlow()

    @Volatile private var attached = false
    @Volatile private var pendingWait: PendingWait? = null
    @Volatile private var voiceTxActive = false
    @Volatile private var latestDesiredFreqHz: Long? = null
    @Volatile private var pendingFreqQueued = false
    @Volatile private var lastUserFreqSetAtMs = 0L
    private var workerJob: Job? = null
    private var pollJob: Job? = null

    private val rigAddr: Int get() = config.civAddress and 0xFF
    private val ctrlAddr: Int get() = config.controllerAddress and 0xFF
    private val hasTxMeters: Boolean
        get() = profile.capabilities.meters.any {
            it == RigMeterKind.POWER || it == RigMeterKind.SWR || it == RigMeterKind.ALC
        }

    override fun attach() {
        if (attached) return
        attached = true
        parser.reset()
        synchronized(lock) { recentTxBodies.clear() }
        mutableState.value = mutableState.value.copy(
            connection = RigConnectionState.CONNECTING,
            lastError = null,
        )
        appendLog("SYS", "启动 ${profile.modelName} CI-V (地址 ${config.civAddressHex} / 控制器 ${config.controllerAddressHex})")
        startWorker()
        startPolling()
        syncNow()
    }

    override fun detach() {
        if (!attached) return
        attached = false
        if (mutableState.value.isTransmitting && canUseSoftPtt()) {
            sendImmediate(CivCodec.encodeFrame(rigAddr, ctrlAddr, 0x1C, byteArrayOf(0x00, 0x00)))
        }
        workerJob?.cancel()
        workerJob = null
        pollJob?.cancel()
        pollJob = null
        pendingWait?.deferred?.cancel()
        pendingWait = null
        while (commandQueue.tryReceive().isSuccess) {
            // drain queued commands
        }
        mutableState.value = mutableState.value.copy(
            connection = RigConnectionState.DETACHED,
            isTransmitting = false,
            tuningActive = false,
        )
    }

    override fun close() {
        detach()
        scope.cancel()
    }

    override fun syncNow() {
        if (!attached) return
        enqueue(cmd = 0x19, data = byteArrayOf(0x00), label = "读取ID")
        enqueue(cmd = 0x03, label = "读取频率")
        enqueue(cmd = 0x04, label = "读取模式")
        enqueue(cmd = 0x15, data = byteArrayOf(0x02), label = "读取S表")
        if (profile.capabilities.supportsSqlStatus) {
            enqueue(cmd = 0x15, data = byteArrayOf(0x01), label = "读取静噪")
        }
        if (profile.capabilities.supportsDualVfoRead) {
            enqueue(cmd = 0x25, data = byteArrayOf(0x00), label = "读取VFO A")
            enqueue(cmd = 0x25, data = byteArrayOf(0x01), label = "读取VFO B")
        }
        if (RigToggleKind.ATT in profile.capabilities.toggles) {
            enqueue(cmd = 0x11, label = "读取ATT")
        }
        if (RigToggleKind.PREAMP in profile.capabilities.toggles) {
            enqueue(cmd = 0x16, data = byteArrayOf(0x02), label = "读取PRE")
        }
        if (RigToggleKind.AGC in profile.capabilities.toggles) {
            enqueue(cmd = 0x16, data = byteArrayOf(0x12), label = "读取AGC")
        }
        if (RigToggleKind.NB in profile.capabilities.toggles) {
            enqueue(cmd = 0x16, data = byteArrayOf(0x22), label = "读取NB")
        }
        if (RigToggleKind.NR in profile.capabilities.toggles) {
            enqueue(cmd = 0x16, data = byteArrayOf(0x40), label = "读取NR")
        }
        if (RigToggleKind.ANF in profile.capabilities.toggles) {
            enqueue(cmd = 0x16, data = byteArrayOf(0x41), label = "读取ANF")
        }
        if (RigToggleKind.COMP in profile.capabilities.toggles) {
            enqueue(cmd = 0x16, data = byteArrayOf(0x44), label = "读取COMP")
        }
        if (RigToggleKind.VOX in profile.capabilities.toggles) {
            enqueue(cmd = 0x16, data = byteArrayOf(0x46), label = "读取VOX")
        }
        if (RigToggleKind.BK_IN in profile.capabilities.toggles) {
            enqueue(cmd = 0x16, data = byteArrayOf(0x47), label = "读取BK-IN")
        }
        if (profile.capabilities.supportsDataMode) {
            enqueue(cmd = 0x1A, data = byteArrayOf(0x06), label = "读取DATA")
        }
        if (profile.capabilities.supportsTuner) {
            enqueue(cmd = 0x1C, data = byteArrayOf(0x01), label = "读取ATU")
        }
        profile.capabilities.sliders.forEach { slider ->
            val sub = sliderSubCmd(slider) ?: return@forEach
            enqueue(cmd = 0x14, data = byteArrayOf(sub.toByte()), label = "读取${slider.label}")
        }
    }

    override fun setFrequency(hz: Long) {
        val clamped = hz.coerceIn(profile.frequencyRange)
        mutableState.value = mutableState.value.copy(frequencyHz = clamped)
        val shouldEnqueue = synchronized(lock) {
            latestDesiredFreqHz = clamped
            lastUserFreqSetAtMs = nowMs()
            if (!pendingFreqQueued) {
                pendingFreqQueued = true
                true
            } else {
                false
            }
        }
        if (shouldEnqueue) {
            enqueue(
                cmd = 0x05,
                data = CivCodec.encodeFrequencyBcd(clamped, bytes = 5),
                retries = 1,
                label = "设频率 $clamped",
            )
        }
    }

    override fun setMode(mode: String, filterIndex: Int?) {
        val spec = profile.modes.firstOrNull { it.name.equals(mode, ignoreCase = true) } ?: return
        if (spec.civCode < 0) return
        val fil = (filterIndex ?: mutableState.value.filterIndex).coerceIn(1, 3)
        mutableState.value = mutableState.value.copy(mode = spec.name, filterIndex = fil)
        val payload = if (profile.capabilities.supportsFilterSelect) {
            byteArrayOf(spec.civCode.toByte(), fil.toByte())
        } else {
            byteArrayOf(spec.civCode.toByte())
        }
        enqueue(cmd = 0x06, data = payload, retries = 1, label = "设模式 ${spec.name}")
    }

    override fun selectVfo(vfo: String) {
        if (!profile.capabilities.supportsVfoControl) return
        val sub = if (vfo.equals("B", ignoreCase = true)) 0x01 else 0x00
        mutableState.value = mutableState.value.copy(activeVfo = if (sub == 1) "B" else "A")
        enqueue(cmd = 0x07, data = byteArrayOf(sub.toByte()), retries = 1, label = "VFO ${if (sub == 1) "B" else "A"}")
        enqueue(cmd = 0x03)
        enqueue(cmd = 0x04)
    }

    override fun swapVfo() {
        if (!profile.capabilities.supportsVfoControl) return
        val prev = mutableState.value
        mutableState.value = prev.copy(
            frequencyHz = prev.vfoBHz,
            vfoBHz = prev.frequencyHz,
            mode = prev.vfoBMode,
            vfoBMode = prev.mode,
        )
        enqueue(cmd = 0x07, data = byteArrayOf(0xB0.toByte()), retries = 1, label = "A/B 切换")
        enqueue(cmd = 0x03)
        enqueue(cmd = 0x04)
    }

    override fun equalizeVfo() {
        if (!profile.capabilities.supportsVfoControl) return
        val prev = mutableState.value
        mutableState.value = prev.copy(vfoBHz = prev.frequencyHz, vfoBMode = prev.mode)
        enqueue(cmd = 0x07, data = byteArrayOf(0xA0.toByte()), retries = 1, label = "A=B")
    }

    override fun setSplit(on: Boolean) {
        if (!profile.capabilities.supportsSplit) return
        mutableState.value = mutableState.value.copy(splitOn = on)
        enqueue(cmd = 0x0F, data = byteArrayOf(if (on) 0x01 else 0x00), retries = 1, label = "SPLIT ${if (on) "ON" else "OFF"}")
    }

    override fun setToggle(kind: RigToggleKind, value: Int) {
        if (kind !in profile.capabilities.toggles) return
        val v = value and 0xFF
        when (kind) {
            RigToggleKind.PREAMP -> {
                mutableState.value = mutableState.value.copy(preampCode = v)
                enqueue(0x16, byteArrayOf(0x02, v.toByte()), retries = 1, label = "PRE=$v")
            }
            RigToggleKind.ATT -> {
                mutableState.value = mutableState.value.copy(attCode = v)
                enqueue(0x11, byteArrayOf(v.toByte()), retries = 1, label = "ATT=$v")
            }
            RigToggleKind.AGC -> {
                mutableState.value = mutableState.value.copy(agcCode = v)
                enqueue(0x16, byteArrayOf(0x12, v.toByte()), retries = 1, label = "AGC=$v")
            }
            RigToggleKind.NB -> {
                val on = v != 0
                mutableState.value = mutableState.value.copy(nbOn = on)
                enqueue(0x16, byteArrayOf(0x22, if (on) 0x01 else 0x00), retries = 1, label = "NB")
            }
            RigToggleKind.NR -> {
                val on = v != 0
                mutableState.value = mutableState.value.copy(nrOn = on)
                enqueue(0x16, byteArrayOf(0x40, if (on) 0x01 else 0x00), retries = 1, label = "NR")
            }
            RigToggleKind.ANF -> {
                val on = v != 0
                mutableState.value = mutableState.value.copy(anfOn = on)
                enqueue(0x16, byteArrayOf(0x41, if (on) 0x01 else 0x00), retries = 1, label = "ANF")
            }
            RigToggleKind.COMP -> {
                val on = v != 0
                mutableState.value = mutableState.value.copy(compOn = on)
                enqueue(0x16, byteArrayOf(0x44, if (on) 0x01 else 0x00), retries = 1, label = "COMP")
            }
            RigToggleKind.VOX -> {
                val on = v != 0
                mutableState.value = mutableState.value.copy(voxOn = on)
                enqueue(0x16, byteArrayOf(0x46, if (on) 0x01 else 0x00), retries = 1, label = "VOX")
            }
            RigToggleKind.BK_IN -> {
                val on = v != 0
                mutableState.value = mutableState.value.copy(bkInOn = on)
                enqueue(0x16, byteArrayOf(0x47, if (on) 0x01 else 0x00), retries = 1, label = "BK-IN")
            }
            RigToggleKind.DATA -> {
                if (!profile.capabilities.supportsDataMode) return
                val on = v != 0
                mutableState.value = mutableState.value.copy(dataMode = on)
                val fil = mutableState.value.filterIndex.coerceIn(1, 3)
                enqueue(0x1A, byteArrayOf(0x06, if (on) 0x01 else 0x00, if (on) fil.toByte() else 0x00), retries = 1, label = "DATA")
            }
            RigToggleKind.SPLIT -> setSplit(v != 0)
            RigToggleKind.TUNER -> {
                if (!profile.capabilities.supportsTuner) return
                when (v) {
                    2 -> {
                        mutableState.value = mutableState.value.copy(tunerOn = true, tuningActive = true)
                        enqueue(0x1C, byteArrayOf(0x01, 0x02), retries = 0, label = "天调 TUNE")
                    }
                    1 -> {
                        mutableState.value = mutableState.value.copy(tunerOn = true)
                        enqueue(0x1C, byteArrayOf(0x01, 0x01), retries = 1, label = "ATU ON")
                    }
                    else -> {
                        mutableState.value = mutableState.value.copy(tunerOn = false, tuningActive = false)
                        enqueue(0x1C, byteArrayOf(0x01, 0x00), retries = 1, label = "ATU OFF")
                    }
                }
            }
        }
    }

    override fun setSlider(kind: RigSliderKind, percent: Int) {
        if (kind !in profile.capabilities.sliders) return
        val pct = percent.coerceIn(0, 100)
        val sub = sliderSubCmd(kind) ?: return
        val bcd = CivCodec.encodeLevelBcd(CivCodec.percentToCivLevel(pct))
        mutableState.value = when (kind) {
            RigSliderKind.RF_POWER -> mutableState.value.copy(rfPowerPct = pct)
            RigSliderKind.AF_GAIN -> mutableState.value.copy(afGainPct = pct)
            RigSliderKind.RF_GAIN -> mutableState.value.copy(rfGainPct = pct)
            RigSliderKind.SQL -> mutableState.value.copy(sqlPct = pct)
            RigSliderKind.MIC_GAIN -> mutableState.value.copy(micGainPct = pct)
            RigSliderKind.NR_LEVEL -> mutableState.value.copy(nrLevelPct = pct)
        }
        enqueue(cmd = 0x14, data = byteArrayOf(sub.toByte(), bcd[0], bcd[1]), retries = 1, label = "${kind.label}=$pct%")
    }

    override fun setSoftPtt(on: Boolean) {
        if (!canUseSoftPtt()) {
            if (on) {
                val reason = if (!profile.capabilities.supportsSoftPtt) {
                    "${profile.modelName} 不支持 CI-V 软 PTT，请走 NRL 硬件 PTT"
                } else {
                    "当前设置为「仅 NRL 硬件 PTT」"
                }
                appendLog("SYS", reason)
            }
            return
        }
        mutableState.value = mutableState.value.copy(isTransmitting = on)
        enqueue(cmd = 0x1C, data = byteArrayOf(0x00, if (on) 0x01 else 0x00), retries = 0, label = if (on) "CI-V TX" else "CI-V RX")
    }

    override fun setRigPower(on: Boolean) {
        if (!profile.capabilities.supportsPowerControl) {
            appendLog("SYS", "${profile.modelName} 不支持 CI-V 远程开关机")
            return
        }
        mutableState.value = mutableState.value.copy(rigPowerOn = on)
        val preambles = if (on) (config.baudRate / 600).coerceIn(20, 150) else 2
        val bytes = CivCodec.encodeFrame(
            toAddr = rigAddr,
            fromAddr = ctrlAddr,
            cmd = 0x18,
            data = byteArrayOf(if (on) 0x01 else 0x00),
            preambleCount = preambles,
        )
        commandQueue.trySend(
            QueuedCommand(
                bytes = bytes,
                cmd = 0x18,
                subCmd = if (on) 0x01 else 0x00,
                retries = 0,
                isPoll = false,
                label = if (on) "远程开机" else "远程关机",
            ),
        )
    }

    override fun setVoiceTransmitting(tx: Boolean) {
        voiceTxActive = tx
        mutableState.value = mutableState.value.copy(isVoiceTransmitting = tx)
        if (canUseSoftPtt()) {
            setSoftPtt(tx)
        }
    }

    override fun sendRaw(input: String) {
        val parsed = CivCodec.parseHexBytes(input)
        if (parsed == null || parsed.isEmpty()) {
            appendLog("SYS", "HEX 格式无效: $input")
            return
        }
        val frameBytes = if (parsed.size >= 6 &&
            parsed[0] == CivCodec.PREAMBLE &&
            parsed[1] == CivCodec.PREAMBLE &&
            parsed.last() == CivCodec.TERMINATOR
        ) {
            parsed
        } else {
            val cmd = parsed[0].toInt() and 0xFF
            val data = if (parsed.size > 1) parsed.copyOfRange(1, parsed.size) else ByteArray(0)
            CivCodec.encodeFrame(rigAddr, ctrlAddr, cmd, data)
        }
        val bodyCmd = if (frameBytes.size >= 6) {
            val firstNonFe = frameBytes.indexOfFirst { it != CivCodec.PREAMBLE }
            if (firstNonFe >= 0 && firstNonFe + 2 < frameBytes.size) frameBytes[firstNonFe + 2].toInt() and 0xFF else 0
        } else 0
        commandQueue.trySend(
            QueuedCommand(
                bytes = frameBytes,
                cmd = bodyCmd,
                subCmd = null,
                retries = 0,
                isPoll = false,
                label = "手动HEX",
            ),
        )
    }

    override fun onIncomingBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        mutableState.update { it.copy(rxBytesTotal = it.rxBytesTotal + bytes.size) }
        val frames = parser.feed(bytes)
        for (frame in frames) {
            if (isEcho(frame)) continue
            appendLog("RX", CivCodec.toHexString(CivCodec.encodeFrame(frame.toAddr, frame.fromAddr, frame.cmd, frame.data)))
            handleFrame(frame)
        }
    }

    override fun clearSerialLog() {
        mutableState.value = mutableState.value.copy(serialLogs = emptyList(), txBytesTotal = 0L, rxBytesTotal = 0L)
    }

    private fun canUseSoftPtt(): Boolean =
        profile.capabilities.supportsSoftPtt && config.pttPolicy == RigPttPolicy.CIV_AND_NRL

    private fun enqueue(
        cmd: Int,
        data: ByteArray = ByteArray(0),
        retries: Int = 0,
        isPoll: Boolean = false,
        label: String = "",
    ) {
        val bytes = CivCodec.encodeFrame(rigAddr, ctrlAddr, cmd, data)
        val subCmd = if (data.isNotEmpty()) data[0].toInt() and 0xFF else null
        commandQueue.trySend(QueuedCommand(bytes, cmd, subCmd, retries, isPoll, label))
    }

    private fun startWorker() {
        workerJob?.cancel()
        workerJob = scope.launch {
            for (item in commandQueue) {
                if (!isActive || !attached) break
                val effective = if (item.cmd == 0x05) {
                    val targetHz = synchronized(lock) {
                        val hz = latestDesiredFreqHz
                        pendingFreqQueued = false
                        hz
                    }
                    if (targetHz != null) {
                        item.copy(
                            bytes = CivCodec.encodeFrequencyBcd(targetHz, bytes = 5).let {
                                CivCodec.encodeFrame(rigAddr, ctrlAddr, 0x05, it)
                            },
                            label = "设频率 $targetHz",
                        )
                    } else {
                        item
                    }
                } else {
                    item
                }
                executeCommand(effective)
                if (pacingMs > 0L) delay(pacingMs)
            }
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        val interval = config.pollIntervalMs
        if (interval <= 0L) return
        pollJob = scope.launch {
            delay(interval)
            while (isActive && attached) {
                if (voiceTxActive || mutableState.value.isTransmitting) {
                    if (hasTxMeters) {
                        if (RigMeterKind.POWER in profile.capabilities.meters) enqueue(0x15, byteArrayOf(0x11), isPoll = true)
                        if (RigMeterKind.SWR in profile.capabilities.meters) enqueue(0x15, byteArrayOf(0x12), isPoll = true)
                        if (RigMeterKind.ALC in profile.capabilities.meters) enqueue(0x15, byteArrayOf(0x13), isPoll = true)
                    }
                    // On rigs without TX meters (e.g. IC-718), stay completely silent during TX to avoid half-duplex collisions.
                } else {
                    enqueue(0x15, byteArrayOf(0x02), isPoll = true)
                    if (profile.capabilities.supportsSqlStatus) {
                        enqueue(0x15, byteArrayOf(0x01), isPoll = true)
                    }
                }
                delay(interval)
            }
        }
    }

    private suspend fun executeCommand(item: QueuedCommand) {
        var attempt = 0
        while (attempt <= item.retries && attached) {
            val deferred = CompletableDeferred<CivFrame?>()
            pendingWait = PendingWait(item.cmd, item.subCmd, deferred)
            val ok = sendImmediate(item.bytes)
            if (!ok) {
                pendingWait = null
                if (mutableState.value.connection == RigConnectionState.CONNECTED) {
                    mutableState.value = mutableState.value.copy(lastError = "串口透传发送失败")
                } else if (!item.isPoll) {
                    appendLog("SYS", "NRL 未连接，当前为本地预览")
                }
                return
            }
            val reply = withTimeoutOrNull(responseTimeoutMs) { deferred.await() }
            pendingWait = null
            if (reply != null && reply.cmd != CivCodec.CMD_NAK) {
                return
            }
            attempt++
            if (reply?.cmd == CivCodec.CMD_NAK && !item.isPoll) {
                appendLog("SYS", "电台返回 NAK (${item.label.ifBlank { "%02X".format(item.cmd) }})")
            }
        }
    }

    private fun sendImmediate(bytes: ByteArray): Boolean {
        val body = stripPreamblesAndTerminator(bytes)
        if (config.filterEcho && body != null) {
            synchronized(lock) {
                recentTxBodies.addLast(body)
                while (recentTxBodies.size > MAX_RECENT_TX) recentTxBodies.removeFirst()
            }
        }
        appendLog("TX", CivCodec.toHexString(bytes))
        mutableState.update { it.copy(txBytesTotal = it.txBytesTotal + bytes.size) }
        return sendBytes(bytes)
    }

    private fun stripPreamblesAndTerminator(frame: ByteArray): ByteArray? {
        val start = frame.indexOfFirst { it != CivCodec.PREAMBLE }
        if (start < 0) return null
        val end = if (frame.last() == CivCodec.TERMINATOR) frame.size - 1 else frame.size
        if (end - start < 3) return null
        return frame.copyOfRange(start, end)
    }

    private fun isEcho(frame: CivFrame): Boolean {
        if (!config.filterEcho) return false
        if (frame.toAddr != rigAddr || frame.fromAddr != ctrlAddr) return false
        val body = ByteArray(3 + frame.data.size)
        body[0] = frame.toAddr.toByte()
        body[1] = frame.fromAddr.toByte()
        body[2] = frame.cmd.toByte()
        if (frame.data.isNotEmpty()) frame.data.copyInto(body, 3)
        synchronized(lock) {
            val iter = recentTxBodies.iterator()
            while (iter.hasNext()) {
                if (iter.next().contentEquals(body)) {
                    iter.remove()
                    return true
                }
            }
        }
        return false
    }

    private fun handleFrame(frame: CivFrame) {
        // Ignore frames not addressed to our controller or broadcast (0x00).
        if (frame.toAddr != ctrlAddr && frame.toAddr != 0x00) return
        if (frame.fromAddr != rigAddr && rigAddr != 0x00) return

        val currentWait = pendingWait
        val isAckOrNak = frame.cmd == CivCodec.CMD_ACK || frame.cmd == CivCodec.CMD_NAK
        if (currentWait != null && (isAckOrNak || frame.cmd == currentWait.cmd)) {
            if (isAckOrNak || currentWait.subCmd == null || frame.data.isEmpty() || (frame.data[0].toInt() and 0xFF) == currentWait.subCmd) {
                currentWait.deferred.complete(frame)
            }
        }

        if (mutableState.value.connection != RigConnectionState.CONNECTED) {
            mutableState.value = mutableState.value.copy(
                connection = RigConnectionState.CONNECTED,
                lastError = null,
            )
        }

        when (frame.cmd) {
            0x00, 0x03 -> {
                CivCodec.decodeFrequencyBcd(frame.data)?.let { hz ->
                    val desired = latestDesiredFreqHz
                    val ignoreStale = desired != null &&
                        hz != desired &&
                        (nowMs() - lastUserFreqSetAtMs) < 450L
                    if (!ignoreStale) {
                        mutableState.value = mutableState.value.copy(frequencyHz = hz)
                    }
                }
            }
            0x01, 0x04 -> {
                if (frame.data.isNotEmpty()) {
                    val code = frame.data[0].toInt() and 0xFF
                    val modeName = profile.modes.firstOrNull { it.civCode == code }?.name
                    val fil = if (frame.data.size >= 2) (frame.data[1].toInt() and 0xFF).coerceIn(1, 3) else mutableState.value.filterIndex
                    if (modeName != null) {
                        mutableState.value = mutableState.value.copy(mode = modeName, filterIndex = fil)
                    }
                }
            }
            0x0F -> {
                if (frame.data.isNotEmpty()) {
                    mutableState.value = mutableState.value.copy(splitOn = (frame.data[0].toInt() and 0xFF) != 0)
                }
            }
            0x11 -> {
                if (frame.data.isNotEmpty()) {
                    mutableState.value = mutableState.value.copy(attCode = frame.data[0].toInt() and 0xFF)
                }
            }
            0x14 -> handleLevelFrame(frame.data)
            0x15 -> handleMeterFrame(frame.data)
            0x16 -> handleToggleFrame(frame.data)
            0x19 -> {
                if (frame.data.size >= 2 && (frame.data[0].toInt() and 0xFF) == 0x00) {
                    val id = frame.data[1].toInt() and 0xFF
                    mutableState.value = mutableState.value.copy(
                        detectedRigId = id,
                        lastEvent = "ID 0x${id.toString(16).uppercase().padStart(2, '0')}",
                    )
                }
            }
            0x1A -> {
                if (frame.data.size >= 2 && (frame.data[0].toInt() and 0xFF) == 0x06) {
                    mutableState.value = mutableState.value.copy(dataMode = (frame.data[1].toInt() and 0xFF) != 0)
                }
            }
            0x1C -> {
                if (frame.data.size >= 2) {
                    val sub = frame.data[0].toInt() and 0xFF
                    val v = frame.data[1].toInt() and 0xFF
                    when (sub) {
                        0x00 -> mutableState.value = mutableState.value.copy(isTransmitting = v != 0)
                        0x01 -> mutableState.value = mutableState.value.copy(
                            tunerOn = v != 0,
                            tuningActive = v == 2,
                        )
                    }
                }
            }
            0x25 -> {
                if (frame.data.size >= 6) {
                    val sel = frame.data[0].toInt() and 0xFF
                    val hz = CivCodec.decodeFrequencyBcd(frame.data.copyOfRange(1, 6))
                    if (hz != null) {
                        mutableState.value = if (sel == 0x01) {
                            mutableState.value.copy(vfoBHz = hz)
                        } else {
                            mutableState.value.copy(frequencyHz = hz)
                        }
                    }
                }
            }
            0x26 -> {
                if (frame.data.size >= 2) {
                    val sel = frame.data[0].toInt() and 0xFF
                    val code = frame.data[1].toInt() and 0xFF
                    val modeName = profile.modes.firstOrNull { it.civCode == code }?.name
                    if (modeName != null) {
                        mutableState.value = if (sel == 0x01) {
                            mutableState.value.copy(vfoBMode = modeName)
                        } else {
                            mutableState.value.copy(mode = modeName)
                        }
                    }
                }
            }
            CivCodec.CMD_ACK -> Unit
            CivCodec.CMD_NAK -> {
                mutableState.value = mutableState.value.copy(lastEvent = "NAK")
            }
        }
    }

    private fun handleLevelFrame(data: ByteArray) {
        if (data.size < 3) return
        val sub = data[0].toInt() and 0xFF
        val raw = CivCodec.decodeLevelBcd(data, 1) ?: return
        val pct = CivCodec.civLevelToPercent(raw)
        mutableState.value = when (sub) {
            0x01 -> mutableState.value.copy(afGainPct = pct)
            0x02 -> mutableState.value.copy(rfGainPct = pct)
            0x03 -> mutableState.value.copy(sqlPct = pct)
            0x06 -> mutableState.value.copy(nrLevelPct = pct)
            0x0A -> mutableState.value.copy(rfPowerPct = pct)
            0x0B -> mutableState.value.copy(micGainPct = pct)
            else -> mutableState.value
        }
    }

    private fun handleMeterFrame(data: ByteArray) {
        if (data.size < 2) return
        val sub = data[0].toInt() and 0xFF
        if (sub == 0x01) {
            mutableState.value = mutableState.value.copy(sqlOpen = (data[1].toInt() and 0xFF) != 0)
            return
        }
        val raw = CivCodec.decodeLevelBcd(data, 1) ?: return
        mutableState.value = when (sub) {
            0x02 -> mutableState.value.copy(
                sMeterRaw = raw.coerceIn(0, 255),
                sMeterLabel = CivCodec.formatSMeter(raw, profile.sMeterS9Raw),
            )
            0x11 -> mutableState.value.copy(powerPct = CivCodec.civLevelToPercent(raw))
            0x12 -> mutableState.value.copy(swr = RigMeterMath.civRawToSwr(raw))
            0x13 -> mutableState.value.copy(alcPct = ((raw.coerceIn(0, 120) * 100f) / 120f).toInt().coerceIn(0, 100))
            0x14 -> mutableState.value.copy(compPct = CivCodec.civLevelToPercent(raw))
            0x15 -> mutableState.value.copy(vdRaw = raw)
            0x16 -> mutableState.value.copy(idRaw = raw)
            else -> mutableState.value
        }
    }

    private fun handleToggleFrame(data: ByteArray) {
        if (data.size < 2) return
        val sub = data[0].toInt() and 0xFF
        val value = data[1].toInt() and 0xFF
        mutableState.value = when (sub) {
            0x02 -> mutableState.value.copy(preampCode = value)
            0x12 -> mutableState.value.copy(agcCode = value)
            0x22 -> mutableState.value.copy(nbOn = value != 0)
            0x40 -> mutableState.value.copy(nrOn = value != 0)
            0x41 -> mutableState.value.copy(anfOn = value != 0)
            0x44 -> mutableState.value.copy(compOn = value != 0)
            0x46 -> mutableState.value.copy(voxOn = value != 0)
            0x47 -> mutableState.value.copy(bkInOn = value != 0)
            else -> mutableState.value
        }
    }

    private fun sliderSubCmd(kind: RigSliderKind): Int? = when (kind) {
        RigSliderKind.AF_GAIN -> 0x01
        RigSliderKind.RF_GAIN -> 0x02
        RigSliderKind.SQL -> 0x03
        RigSliderKind.NR_LEVEL -> 0x06
        RigSliderKind.RF_POWER -> 0x0A
        RigSliderKind.MIC_GAIN -> 0x0B
    }

    private fun appendLog(direction: String, text: String) {
        val entry = RigSerialLogEntry(nowMs(), direction, text)
        mutableState.update { it.copy(serialLogs = (it.serialLogs + entry).takeLast(MAX_SERIAL_LOGS)) }
    }

    private companion object {
        const val MAX_SERIAL_LOGS = 80
        const val MAX_RECENT_TX = 16
    }
}
