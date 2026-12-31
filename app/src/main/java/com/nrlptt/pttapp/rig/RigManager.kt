package com.nrlptt.pttapp.rig

import com.nrlptt.pttapp.rig.driver.DemoRigDriver
import com.nrlptt.pttapp.rig.driver.RigProtocolDriver
import com.nrlptt.pttapp.rig.driver.civ.IcomCivDriver
import com.nrlptt.pttapp.rig.model.RigCatalog
import com.nrlptt.pttapp.rig.model.RigConnectionState
import com.nrlptt.pttapp.rig.model.RigProtocolFamily
import com.nrlptt.pttapp.rig.model.RigPttPolicy
import com.nrlptt.pttapp.rig.model.RigSliderKind
import com.nrlptt.pttapp.rig.model.RigState
import com.nrlptt.pttapp.rig.model.RigToggleKind
import com.nrlptt.pttapp.rig.model.RigUiSkin
import com.nrlptt.pttapp.rig.model.RigUserConfig
import com.nrlptt.pttapp.yaesu.YaesuConnection
import com.nrlptt.pttapp.yaesu.YaesuController
import com.nrlptt.pttapp.yaesu.YaesuState
import com.nrlptt.pttapp.yaesu.YaesuTuner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class RigManager(
    initialConfig: RigUserConfig,
    private val sendCom: (ByteArray) -> Boolean,
    private val yaesu: YaesuController,
    private val onPersistConfig: (RigUserConfig) -> Unit = {},
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : AutoCloseable {
    private val _config = MutableStateFlow(initialConfig)
    val config = _config.asStateFlow()

    private val _state = MutableStateFlow(RigState.forProfile(RigCatalog.byId(initialConfig.selectedProfileId)))
    val state = _state.asStateFlow()

    private var activeDriver: RigProtocolDriver? = null
    private var driverStateJob: Job? = null
    private var yaesuStateJob: Job? = null
    @Volatile private var attached = false

    val activeProfile get() = RigCatalog.byId(_config.value.selectedProfileId)

    init {
        yaesuStateJob = scope.launch {
            yaesu.state.collect { yaesuState ->
                if (activeProfile.protocol == RigProtocolFamily.YAESU_JSON_GATEWAY) {
                    _state.value = mapYaesuState(yaesuState, _state.value)
                }
            }
        }
        rebuildDriver(reattach = false)
    }

    fun attach() {
        attached = true
        if (_config.value.demoMode || activeProfile.protocol == RigProtocolFamily.ICOM_CIV) {
            activeDriver?.attach()
        } else {
            yaesu.attach()
        }
    }

    fun detach() {
        attached = false
        activeDriver?.detach()
        if (!_config.value.demoMode && activeProfile.protocol == RigProtocolFamily.YAESU_JSON_GATEWAY) {
            yaesu.detach()
        }
    }

    fun selectProfile(profileId: String) {
        val nextProfile = RigCatalog.byId(profileId)
        val wasAttached = attached
        val prevConfig = _config.value
        val nextConfig = prevConfig.copy(
            selectedProfileId = nextProfile.id,
            civAddress = nextProfile.defaultCivAddress,
            baudRate = nextProfile.defaultBaudRate,
            pttPolicy = if (nextProfile.capabilities.supportsSoftPtt) {
                if (prevConfig.selectedProfileId == nextProfile.id) prevConfig.pttPolicy else nextProfile.defaultPttPolicy
            } else {
                RigPttPolicy.HARDWARE_ONLY
            },
        )
        applyConfigChange(nextConfig, wasAttached)
    }

    fun selectSkin(skin: RigUiSkin) {
        val current = _config.value
        if (current.uiSkin == skin) return
        val next = current.copy(uiSkin = skin)
        _config.value = next
        onPersistConfig(next)
    }

    fun setDemoMode(enabled: Boolean) {
        val current = _config.value
        if (current.demoMode == enabled) return
        val next = current.copy(demoMode = enabled)
        applyConfigChange(next, attached)
    }

    fun updateConfig(config: RigUserConfig) {
        val prev = _config.value
        val profile = RigCatalog.byId(config.selectedProfileId)
        val sanitized = config.copy(
            civAddress = config.civAddress.and(0xFF),
            controllerAddress = config.controllerAddress.and(0xFF),
            pttPolicy = if (profile.capabilities.supportsSoftPtt) config.pttPolicy else RigPttPolicy.HARDWARE_ONLY,
            pollIntervalMs = config.pollIntervalMs.coerceAtLeast(0L),
        )
        if (sanitized.copy(uiSkin = prev.uiSkin) == prev) {
            if (sanitized.uiSkin != prev.uiSkin) selectSkin(sanitized.uiSkin)
            return
        }
        applyConfigChange(sanitized, attached)
    }

    fun handleIncomingCom(bytes: ByteArray) {
        if (!_config.value.demoMode && activeProfile.protocol == RigProtocolFamily.ICOM_CIV) {
            activeDriver?.onIncomingBytes(bytes)
        }
    }

    fun onVoiceTransmittingChanged(tx: Boolean) {
        if (_config.value.demoMode || activeProfile.protocol == RigProtocolFamily.ICOM_CIV) {
            activeDriver?.setVoiceTransmitting(tx)
        } else {
            _state.value = _state.value.copy(isVoiceTransmitting = tx)
            yaesu.setManualPtt(tx)
        }
    }

    fun clearSerialLog() {
        activeDriver?.clearSerialLog()
    }

    fun dispatchCommand(operation: String, value: String = "", secondaryValue: String = "") {
        val profile = activeProfile
        if (!_config.value.demoMode && profile.protocol == RigProtocolFamily.YAESU_JSON_GATEWAY) {
            dispatchYaesuCommand(operation, value, secondaryValue)
            return
        }
        val driver = activeDriver ?: return
        when (operation) {
            "sync" -> driver.syncNow()
            "frequency" -> value.toLongOrNull()?.let(driver::setFrequency)
            "tune" -> {
                val range = _state.value.frequencyRange.let { if (it.first > 0 && it.first <= it.last) it else 30_000L..30_000_000L }
                val nextHz = YaesuTuner.tune(_state.value.frequencyHz, value, secondaryValue.toIntOrNull() ?: 0, range)
                driver.setFrequency(nextHz)
            }
            "mode" -> driver.setMode(value, secondaryValue.toIntOrNull())
            "vfo" -> when (value.uppercase()) {
                "A" -> driver.selectVfo("A")
                "B" -> driver.selectVfo("B")
                "SWAP" -> driver.swapVfo()
                "EQ" -> driver.equalizeVfo()
            }
            "split" -> driver.setSplit(value.toBooleanStrictOrNull() ?: (value != "0"))
            "toggle" -> {
                val kind = runCatching { RigToggleKind.valueOf(value) }.getOrNull() ?: return
                val code = secondaryValue.toIntOrNull() ?: if (secondaryValue.toBooleanStrictOrNull() == true) 1 else 0
                driver.setToggle(kind, code)
            }
            "slider" -> {
                val kind = runCatching { RigSliderKind.valueOf(value) }.getOrNull() ?: return
                val pct = secondaryValue.toIntOrNull() ?: return
                driver.setSlider(kind, pct)
            }
            "power" -> driver.setRigPower(value.toBooleanStrictOrNull() ?: (value == "1"))
            "raw" -> driver.sendRaw(value)
            "softPtt" -> driver.setSoftPtt(value.toBooleanStrictOrNull() ?: false)
        }
    }

    private fun dispatchYaesuCommand(operation: String, value: String, secondaryValue: String) {
        when (operation) {
            "frequency" -> value.toLongOrNull()?.let(yaesu::setFrequency)
            "tune" -> {
                val range = yaesu.state.value.frequencyRange.let { if (it.first > 0 && it.first <= it.last) it else 30_000L..56_000_000L }
                val nextHz = YaesuTuner.tune(yaesu.state.value.frequencyHz, value, secondaryValue.toIntOrNull() ?: 0, range)
                yaesu.setFrequency(nextHz)
            }
            "mode" -> yaesu.setMode(value)
            "toggle" -> {
                val kind = runCatching { RigToggleKind.valueOf(value) }.getOrNull() ?: return
                when (kind) {
                    RigToggleKind.NB -> yaesu.setParam("nb", secondaryValue != "0")
                    RigToggleKind.NR -> yaesu.setParam("dnr", secondaryValue != "0")
                    RigToggleKind.COMP -> yaesu.setParam("comp", secondaryValue != "0")
                    RigToggleKind.AGC -> {
                        val label = when (secondaryValue.toIntOrNull()) {
                            1 -> "FAST"
                            2 -> "MID"
                            else -> "SLOW"
                        }
                        yaesu.setParam("agc", label)
                    }
                    RigToggleKind.PREAMP -> {
                        val label = when (secondaryValue.toIntOrNull()) {
                            0 -> "IPO"
                            1 -> "AMP1"
                            else -> "AMP2"
                        }
                        yaesu.setParam("preamp", label)
                    }
                    else -> Unit
                }
            }
            "slider" -> {
                val kind = runCatching { RigSliderKind.valueOf(value) }.getOrNull() ?: return
                val pct = secondaryValue.toIntOrNull() ?: return
                when (kind) {
                    RigSliderKind.RF_POWER -> yaesu.setParam("power", pct)
                    RigSliderKind.NR_LEVEL -> yaesu.setParam("dnr_level", ((pct / 100f) * 15f).toInt().coerceIn(1, 15))
                    else -> Unit
                }
            }
            "raw" -> yaesu.sendRawCat(value)
            "softPtt" -> yaesu.setManualPtt(value.toBooleanStrictOrNull() ?: false)
            "sync" -> {
                listOf("power", "agc", "dnr", "dnr_level", "nb", "preamp", "comp", "comp_level").forEach(yaesu::getParam)
            }
        }
    }

    private fun applyConfigChange(nextConfig: RigUserConfig, reattach: Boolean) {
        val oldProtocol = activeProfile.protocol
        _config.value = nextConfig
        onPersistConfig(nextConfig)
        if (oldProtocol == RigProtocolFamily.YAESU_JSON_GATEWAY && activeProfile.protocol != RigProtocolFamily.YAESU_JSON_GATEWAY) {
            yaesu.detach()
        }
        rebuildDriver(reattach = reattach)
    }

    private fun rebuildDriver(reattach: Boolean) {
        driverStateJob?.cancel()
        driverStateJob = null
        activeDriver?.close()
        activeDriver = null

        val profile = activeProfile
        if (_config.value.demoMode) {
            yaesu.detach()
            val driver = DemoRigDriver(
                profile = profile,
                config = _config.value,
            )
            activeDriver = driver
            _state.value = RigState.forProfile(profile)
            driverStateJob = scope.launch {
                driver.state.collect { _state.value = it }
            }
            if (reattach) driver.attach()
        } else if (profile.protocol == RigProtocolFamily.ICOM_CIV) {
            val driver = IcomCivDriver(
                profile = profile,
                config = _config.value,
                sendBytes = sendCom,
            )
            activeDriver = driver
            _state.value = RigState.forProfile(profile)
            driverStateJob = scope.launch {
                driver.state.collect { _state.value = it }
            }
            if (reattach) driver.attach()
        } else {
            _state.value = mapYaesuState(yaesu.state.value, RigState.forProfile(profile))
            if (reattach) yaesu.attach()
        }
    }

    private fun mapYaesuState(y: YaesuState, base: RigState): RigState {
        val profile = RigCatalog.yaesuJson
        val conn = when (y.connection) {
            YaesuConnection.DETACHED -> RigConnectionState.DETACHED
            YaesuConnection.WAITING_HELLO -> RigConnectionState.CONNECTING
            YaesuConnection.CONNECTED -> RigConnectionState.CONNECTED
        }
        val modes = if (y.modes.isNotEmpty()) y.modes else profile.modes.map { it.name }
        val range = if (y.frequencyRange.first > 0 && y.frequencyRange.first <= y.frequencyRange.last) y.frequencyRange else profile.frequencyRange
        val agcCode = when (y.agcMode.uppercase()) {
            "FAST" -> 1
            "MID" -> 2
            else -> 3
        }
        val preCode = when (y.preamp.uppercase()) {
            "IPO", "OFF" -> 0
            "AMP1" -> 1
            else -> 2
        }
        return base.copy(
            profileId = profile.id,
            brand = profile.brand,
            modelName = y.radioModel.takeIf { it.isNotBlank() && it != "—" } ?: profile.modelName,
            protocol = profile.protocol,
            transport = profile.defaultTransport,
            connection = conn,
            capabilities = profile.capabilities,
            modes = modes,
            bands = profile.bands,
            frequencyRange = range,
            frequencyHz = y.frequencyHz,
            vfoBHz = y.vfoBHz,
            mode = y.mode,
            vfoBMode = y.vfoBMode,
            isTransmitting = y.isTransmitting,
            sMeterRaw = y.sMeter,
            sMeterLabel = "S${y.sMeter.coerceIn(0, 9)}",
            powerPct = y.powerWatt,
            rfPowerPct = y.powerWatt,
            swr = y.swr,
            alcPct = y.alcPercent,
            nrOn = y.dnrOn,
            nrLevelPct = ((y.dnrLevel.coerceIn(1, 15) / 15f) * 100f).toInt(),
            nbOn = y.nbOn,
            agcCode = agcCode,
            preampCode = preCode,
            compOn = y.compOn,
            lastError = y.lastError,
            lastEvent = y.lastEvent,
        )
    }

    override fun close() {
        driverStateJob?.cancel()
        yaesuStateJob?.cancel()
        activeDriver?.close()
        activeDriver = null
        scope.cancel()
    }
}
