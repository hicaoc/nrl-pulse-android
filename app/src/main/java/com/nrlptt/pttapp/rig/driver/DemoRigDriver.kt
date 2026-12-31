package com.nrlptt.pttapp.rig.driver

import com.nrlptt.pttapp.rig.driver.civ.CivCodec
import com.nrlptt.pttapp.rig.model.RigConnectionState
import com.nrlptt.pttapp.rig.model.RigProtocolFamily
import com.nrlptt.pttapp.rig.model.RigSerialLogEntry
import com.nrlptt.pttapp.rig.model.RigSliderKind
import com.nrlptt.pttapp.rig.model.RigState
import com.nrlptt.pttapp.rig.model.RigToggleKind
import com.nrlptt.pttapp.rig.model.RigUserConfig
import com.nrlptt.pttapp.rig.model.RigProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

class DemoRigDriver(
    private val profile: RigProfile,
    private val config: RigUserConfig,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val nowMs: () -> Long = System::currentTimeMillis,
) : RigProtocolDriver {

    private val mutableState = MutableStateFlow(RigState.forProfile(profile))
    override val state = mutableState.asStateFlow()

    @Volatile private var attached = false
    private var simJob: Job? = null
    private var tuneJob: Job? = null
    private var tickCount = 0L

    private val rigAddr: Int get() = if (config.civAddress > 0) config.civAddress and 0xFF else profile.defaultCivAddress and 0xFF
    private val ctrlAddr: Int get() = config.controllerAddress and 0xFF

    override fun attach() {
        if (attached) return
        attached = true
        tickCount = 0L
        mutableState.update {
            it.copy(
                connection = RigConnectionState.CONNECTED,
                detectedRigId = profile.defaultCivAddress,
                rigPowerOn = true,
                lastEvent = "离线演示",
                lastError = null,
            )
        }
        appendLog("SYS", "启动 ${profile.modelName} 离线演示模式（模拟信号与表头响应）")
        tickSimulation()
        simJob?.cancel()
        simJob = scope.launch {
            while (isActive && attached) {
                delay(SIM_TICK_MS)
                if (attached) tickSimulation()
            }
        }
    }

    override fun detach() {
        if (!attached) return
        attached = false
        simJob?.cancel()
        simJob = null
        tuneJob?.cancel()
        tuneJob = null
        mutableState.update {
            it.copy(
                connection = RigConnectionState.DETACHED,
                isTransmitting = false,
                isVoiceTransmitting = false,
                tuningActive = false,
            )
        }
    }

    override fun close() {
        detach()
        scope.cancel()
    }

    override fun syncNow() {
        logExchange(0x03, label = "SYNC")
        tickSimulation()
    }

    override fun setFrequency(hz: Long) {
        val clamped = hz.coerceIn(profile.frequencyRange)
        mutableState.update { it.copy(frequencyHz = clamped) }
        logExchange(0x05, CivCodec.encodeFrequencyBcd(clamped, 5), label = "FREQ $clamped")
        tickSimulation()
    }

    override fun setMode(mode: String, filterIndex: Int?) {
        val spec = profile.modes.firstOrNull { it.name.equals(mode, ignoreCase = true) } ?: return
        val fil = (filterIndex ?: mutableState.value.filterIndex).coerceIn(1, 3)
        mutableState.update { it.copy(mode = spec.name, filterIndex = fil) }
        val payload = if (spec.civCode >= 0) byteArrayOf(spec.civCode.toByte(), fil.toByte()) else ByteArray(0)
        logExchange(0x06, payload, label = "MODE ${spec.name}")
    }

    override fun selectVfo(vfo: String) {
        val isB = vfo.equals("B", ignoreCase = true)
        mutableState.update { it.copy(activeVfo = if (isB) "B" else "A") }
        logExchange(0x07, byteArrayOf(if (isB) 0x01 else 0x00), label = "VFO ${if (isB) "B" else "A"}")
    }

    override fun swapVfo() {
        mutableState.update { prev ->
            prev.copy(
                frequencyHz = prev.vfoBHz,
                vfoBHz = prev.frequencyHz,
                mode = prev.vfoBMode,
                vfoBMode = prev.mode,
            )
        }
        logExchange(0x07, byteArrayOf(0xB0.toByte()), label = "A/B")
        tickSimulation()
    }

    override fun equalizeVfo() {
        mutableState.update { prev -> prev.copy(vfoBHz = prev.frequencyHz, vfoBMode = prev.mode) }
        logExchange(0x07, byteArrayOf(0xA0.toByte()), label = "A=B")
    }

    override fun setSplit(on: Boolean) {
        mutableState.update { it.copy(splitOn = on) }
        logExchange(0x0F, byteArrayOf(if (on) 0x01 else 0x00), label = "SPLIT ${if (on) "ON" else "OFF"}")
    }

    override fun setToggle(kind: RigToggleKind, value: Int) {
        val v = value and 0xFF
        when (kind) {
            RigToggleKind.PREAMP -> {
                mutableState.update { it.copy(preampCode = v) }
                logExchange(0x16, byteArrayOf(0x02, v.toByte()), label = "PRE=$v")
            }
            RigToggleKind.ATT -> {
                mutableState.update { it.copy(attCode = v) }
                logExchange(0x11, byteArrayOf(v.toByte()), label = "ATT=$v")
            }
            RigToggleKind.AGC -> {
                mutableState.update { it.copy(agcCode = v) }
                logExchange(0x16, byteArrayOf(0x12, v.toByte()), label = "AGC=$v")
            }
            RigToggleKind.NB -> {
                mutableState.update { it.copy(nbOn = v != 0) }
                logExchange(0x16, byteArrayOf(0x22, if (v != 0) 0x01 else 0x00), label = "NB")
            }
            RigToggleKind.NR -> {
                mutableState.update { it.copy(nrOn = v != 0) }
                logExchange(0x16, byteArrayOf(0x40, if (v != 0) 0x01 else 0x00), label = "NR")
            }
            RigToggleKind.ANF -> {
                mutableState.update { it.copy(anfOn = v != 0) }
                logExchange(0x16, byteArrayOf(0x41, if (v != 0) 0x01 else 0x00), label = "ANF")
            }
            RigToggleKind.COMP -> {
                mutableState.update { it.copy(compOn = v != 0) }
                logExchange(0x16, byteArrayOf(0x44, if (v != 0) 0x01 else 0x00), label = "COMP")
            }
            RigToggleKind.VOX -> {
                mutableState.update { it.copy(voxOn = v != 0) }
                logExchange(0x16, byteArrayOf(0x46, if (v != 0) 0x01 else 0x00), label = "VOX")
            }
            RigToggleKind.BK_IN -> {
                mutableState.update { it.copy(bkInOn = v != 0) }
                logExchange(0x16, byteArrayOf(0x47, if (v != 0) 0x01 else 0x00), label = "BK-IN")
            }
            RigToggleKind.DATA -> {
                mutableState.update { it.copy(dataMode = v != 0) }
                logExchange(0x1A, byteArrayOf(0x06, if (v != 0) 0x01 else 0x00), label = "DATA")
            }
            RigToggleKind.SPLIT -> setSplit(v != 0)
            RigToggleKind.TUNER -> {
                if (v == 2) {
                    mutableState.update { it.copy(tunerOn = true, tuningActive = true, lastEvent = "ATU 调谐中...") }
                    logExchange(0x1C, byteArrayOf(0x01, 0x02), label = "TUNE")
                    tuneJob?.cancel()
                    tuneJob = scope.launch {
                        delay(1500L)
                        if (attached) {
                            mutableState.update {
                                it.copy(tuningActive = false, swr = 1.1, lastEvent = "ATU 调谐完成 (SWR 1.1)")
                            }
                            appendLog("SYS", "模拟天调调谐完成，SWR = 1.1")
                        }
                    }
                } else {
                    tuneJob?.cancel()
                    mutableState.update { it.copy(tunerOn = v != 0, tuningActive = false) }
                    logExchange(0x1C, byteArrayOf(0x01, if (v != 0) 0x01 else 0x00), label = "ATU")
                }
            }
        }
        tickSimulation()
    }

    override fun setSlider(kind: RigSliderKind, percent: Int) {
        val pct = percent.coerceIn(0, 100)
        val bcd = CivCodec.encodeLevelBcd(CivCodec.percentToCivLevel(pct))
        val sub = when (kind) {
            RigSliderKind.AF_GAIN -> 0x01
            RigSliderKind.RF_GAIN -> 0x02
            RigSliderKind.SQL -> 0x03
            RigSliderKind.NR_LEVEL -> 0x06
            RigSliderKind.RF_POWER -> 0x0A
            RigSliderKind.MIC_GAIN -> 0x0B
        }
        mutableState.update { state ->
            when (kind) {
                RigSliderKind.RF_POWER -> state.copy(rfPowerPct = pct)
                RigSliderKind.AF_GAIN -> state.copy(afGainPct = pct)
                RigSliderKind.RF_GAIN -> state.copy(rfGainPct = pct)
                RigSliderKind.SQL -> state.copy(sqlPct = pct)
                RigSliderKind.MIC_GAIN -> state.copy(micGainPct = pct)
                RigSliderKind.NR_LEVEL -> state.copy(nrLevelPct = pct)
            }
        }
        logExchange(0x14, byteArrayOf(sub.toByte(), bcd[0], bcd[1]), label = "${kind.label}=$pct%")
        tickSimulation()
    }

    override fun setSoftPtt(on: Boolean) {
        mutableState.update { it.copy(isTransmitting = on, isVoiceTransmitting = on) }
        logExchange(0x1C, byteArrayOf(0x00, if (on) 0x01 else 0x00), label = if (on) "DEMO TX" else "DEMO RX")
        tickSimulation()
    }

    override fun setRigPower(on: Boolean) {
        mutableState.update {
            it.copy(
                rigPowerOn = on,
                isTransmitting = if (on) it.isTransmitting else false,
                sMeterRaw = if (on) it.sMeterRaw else 0,
                sMeterLabel = if (on) it.sMeterLabel else "S0",
                sqlOpen = if (on) it.sqlOpen else false,
            )
        }
        logExchange(0x18, byteArrayOf(if (on) 0x01 else 0x00), label = if (on) "PWR ON" else "PWR OFF")
        tickSimulation()
    }

    override fun setVoiceTransmitting(tx: Boolean) {
        setSoftPtt(tx)
    }

    override fun sendRaw(input: String) {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return
        if (profile.protocol == RigProtocolFamily.YAESU_JSON_GATEWAY) {
            appendLog("TX", trimmed)
            appendLog("RX", "$trimmed OK")
        } else {
            val parsed = CivCodec.parseHexBytes(trimmed)
            if (parsed == null) {
                appendLog("SYS", "HEX 格式无效: $trimmed")
                return
            }
            val txFrame = if (parsed.size >= 6 && parsed[0] == CivCodec.PREAMBLE && parsed.last() == CivCodec.TERMINATOR) {
                parsed
            } else {
                CivCodec.encodeFrame(rigAddr, ctrlAddr, parsed[0].toInt() and 0xFF, parsed.copyOfRange(1, parsed.size))
            }
            val rxFrame = CivCodec.encodeFrame(ctrlAddr, rigAddr, CivCodec.CMD_ACK)
            appendLog("TX", CivCodec.toHexString(txFrame))
            appendLog("RX", CivCodec.toHexString(rxFrame))
            mutableState.update {
                it.copy(
                    txBytesTotal = it.txBytesTotal + txFrame.size,
                    rxBytesTotal = it.rxBytesTotal + rxFrame.size,
                )
            }
        }
    }

    override fun onIncomingBytes(bytes: ByteArray) {
        // Ignored during offline demo mode.
    }

    override fun clearSerialLog() {
        mutableState.update { it.copy(serialLogs = emptyList(), txBytesTotal = 0L, rxBytesTotal = 0L) }
    }

    private fun tickSimulation() {
        tickCount++
        val phase = tickCount * 0.45
        mutableState.update { cur ->
            if (cur.rigPowerOn == false) {
                return@update cur.copy(
                    sMeterRaw = 0,
                    sMeterLabel = "S0",
                    sqlOpen = false,
                    powerPct = 0,
                    alcPct = 0,
                    vdRaw = 0,
                    idRaw = 0,
                )
            }
            if (cur.isTransmitting) {
                val modWave = (sin(phase * 1.9) * 6.0).roundToInt()
                val powerPct = (cur.rfPowerPct + modWave).coerceIn(0, 100)
                val swr = if (cur.tunerOn) {
                    1.1 + abs(sin(phase * 0.5)) * 0.12
                } else {
                    val bandDist = ((cur.frequencyHz % 350_000L).toDouble() / 350_000.0)
                    1.2 + bandDist * 1.35
                }
                val alcBoost = if (cur.compOn) 15 else 0
                val alcPct = (cur.micGainPct * 0.72 + alcBoost + sin(phase * 2.2) * 8.0).roundToInt().coerceIn(0, 100)
                val idRaw = (40 + (powerPct * 1.6)).roundToInt().coerceIn(0, 241)
                cur.copy(
                    sMeterRaw = 0,
                    sMeterLabel = "S0",
                    sqlOpen = false,
                    powerPct = powerPct,
                    swr = (swr * 10.0).roundToInt() / 10.0,
                    alcPct = alcPct,
                    vdRaw = 202,
                    idRaw = idRaw,
                )
            } else {
                val nearestDist = CALLING_STATIONS.minOfOrNull { abs(cur.frequencyHz - it) } ?: Long.MAX_VALUE
                val proximity = max(0.0, 1.0 - (nearestDist.toDouble() / 6_000.0))
                val qsb = sin(phase) * 12.0 + sin(phase * 0.37) * 6.0
                val preGain = cur.preampCode * 26.0
                val attLoss = cur.attCode * 1.5
                val rfScale = 0.25 + 0.75 * (cur.rfGainPct / 100.0)
                val raw241 = ((36.0 + proximity * 155.0 + qsb + preGain - attLoss) * rfScale)
                    .roundToInt()
                    .coerceIn(0, 241)
                val isYaesu = cur.protocol == RigProtocolFamily.YAESU_JSON_GATEWAY
                val sRaw = if (isYaesu) (raw241 * 15 / 241).coerceIn(0, 15) else raw241
                val sLabel = if (isYaesu) "S${sRaw.coerceIn(0, 9)}" else CivCodec.formatSMeter(raw241, profile.sMeterS9Raw)
                val sqlThreshold = (cur.sqlPct * 2.2).roundToInt()
                cur.copy(
                    sMeterRaw = sRaw,
                    sMeterLabel = sLabel,
                    sqlOpen = raw241 >= sqlThreshold,
                    powerPct = 0,
                    swr = 1.0,
                    alcPct = 0,
                    vdRaw = 208,
                    idRaw = 20,
                )
            }
        }
    }

    private fun logExchange(cmd: Int, data: ByteArray = ByteArray(0), label: String) {
        if (profile.protocol == RigProtocolFamily.YAESU_JSON_GATEWAY) {
            val txText = "CAT $label"
            val rxText = "OK"
            appendLog("TX", txText)
            appendLog("RX", rxText)
            mutableState.update {
                it.copy(
                    txBytesTotal = it.txBytesTotal + txText.length,
                    rxBytesTotal = it.rxBytesTotal + rxText.length,
                )
            }
        } else {
            val txFrame = CivCodec.encodeFrame(rigAddr, ctrlAddr, cmd, data)
            val rxFrame = CivCodec.encodeFrame(ctrlAddr, rigAddr, CivCodec.CMD_ACK)
            appendLog("TX", CivCodec.toHexString(txFrame))
            appendLog("RX", CivCodec.toHexString(rxFrame))
            mutableState.update {
                it.copy(
                    txBytesTotal = it.txBytesTotal + txFrame.size,
                    rxBytesTotal = it.rxBytesTotal + rxFrame.size,
                )
            }
        }
    }

    private fun appendLog(direction: String, text: String) {
        val entry = RigSerialLogEntry(nowMs(), direction, text)
        mutableState.update { it.copy(serialLogs = (it.serialLogs + entry).takeLast(MAX_SERIAL_LOGS)) }
    }

    private companion object {
        const val SIM_TICK_MS = 250L
        const val MAX_SERIAL_LOGS = 80
        val CALLING_STATIONS = listOf(
            1_840_000L,
            3_850_000L,
            7_050_000L,
            7_055_000L,
            7_080_000L,
            10_136_000L,
            14_074_000L,
            14_270_000L,
            18_130_000L,
            21_270_000L,
            24_950_000L,
            28_400_000L,
            50_150_000L,
            145_000_000L,
            435_000_000L,
        )
    }
}
