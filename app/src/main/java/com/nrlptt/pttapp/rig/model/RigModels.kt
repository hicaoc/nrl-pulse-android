package com.nrlptt.pttapp.rig.model

enum class RigBrand(val displayName: String) {
    ICOM("Icom"),
    YAESU("Yaesu"),
    KENWOOD("Kenwood"),
    XIEGU("Xiegu"),
}

enum class RigProtocolFamily {
    ICOM_CIV,
    YAESU_JSON_GATEWAY,
}

enum class RigTransportKind(val label: String) {
    NRL_COM("NRL 串口透传 (Type=12)"),
    NRL_JSON("NRL JSON 网关 (Type=5)"),
}

enum class RigPttPolicy(val label: String) {
    HARDWARE_ONLY("仅 NRL 硬件 PTT"),
    CIV_AND_NRL("NRL + CI-V 软 PTT"),
}

enum class RigUiSkin(val displayName: String, val subtitle: String) {
    REALISTIC_PANEL("仿真仪表", "拟真电台前面板 · 指针S表 · 物理VFO旋钮"),
    MODERN_CARD("现代卡片", "简洁信息卡片 · 高密度参数一览"),
}

enum class RigConnectionState(val label: String) {
    DETACHED("未启动"),
    CONNECTING("连接中"),
    CONNECTED("已连接"),
    ERROR("异常"),
}

enum class RigMeterKind(val label: String) {
    S_METER("S"),
    POWER("PWR"),
    SWR("SWR"),
    ALC("ALC"),
    COMP("COMP"),
    VD("VD"),
    ID("ID"),
}

enum class RigToggleKind(val label: String) {
    PREAMP("PRE"),
    ATT("ATT"),
    AGC("AGC"),
    NB("NB"),
    NR("NR"),
    ANF("ANF"),
    COMP("COMP"),
    VOX("VOX"),
    BK_IN("BK-IN"),
    DATA("DATA"),
    SPLIT("SPLIT"),
    TUNER("ATU"),
}

enum class RigSliderKind(val label: String, val unit: String = "%") {
    RF_POWER("功率", "%"),
    AF_GAIN("音量", "%"),
    RF_GAIN("RF增益", "%"),
    SQL("静噪", "%"),
    MIC_GAIN("话筒", "%"),
    NR_LEVEL("NR强度", "%"),
}

data class RigOption(
    val label: String,
    val code: Int,
)

data class RigModeSpec(
    val name: String,
    val civCode: Int = -1,
)

data class RigBandPreset(
    val label: String,
    val frequencyHz: Long,
    val defaultMode: String,
)

data class RigCapabilities(
    val supportsSoftPtt: Boolean = false,
    val supportsTuner: Boolean = false,
    val supportsPowerControl: Boolean = false,
    val supportsDualVfoRead: Boolean = false,
    val supportsVfoControl: Boolean = true,
    val supportsSplit: Boolean = true,
    val supportsDataMode: Boolean = false,
    val supportsFilterSelect: Boolean = false,
    val supportsSqlStatus: Boolean = true,
    val meters: List<RigMeterKind> = listOf(RigMeterKind.S_METER),
    val toggles: List<RigToggleKind> = emptyList(),
    val sliders: List<RigSliderKind> = emptyList(),
    val preampOptions: List<RigOption> = listOf(
        RigOption("OFF", 0x00),
        RigOption("PRE", 0x01),
    ),
    val attOptions: List<RigOption> = listOf(
        RigOption("OFF", 0x00),
        RigOption("20dB", 0x20),
    ),
    val agcOptions: List<RigOption> = listOf(
        RigOption("FAST", 0x01),
        RigOption("MID", 0x02),
        RigOption("SLOW", 0x03),
    ),
)

data class RigProfile(
    val id: String,
    val brand: RigBrand,
    val modelName: String,
    val subtitle: String,
    val protocol: RigProtocolFamily,
    val defaultTransport: RigTransportKind,
    val defaultCivAddress: Int = 0x5E,
    val defaultBaudRate: Int = 19200,
    val maxPowerWatts: Int = 100,
    val frequencyRange: LongRange = 30_000L..29_999_999L,
    val modes: List<RigModeSpec> = emptyList(),
    val bands: List<RigBandPreset> = emptyList(),
    val defaultPttPolicy: RigPttPolicy = RigPttPolicy.HARDWARE_ONLY,
    val sMeterS9Raw: Int = 120,
    val capabilities: RigCapabilities = RigCapabilities(),
)

data class RigUserConfig(
    val selectedProfileId: String = "icom_ic718",
    val civAddress: Int = 0x5E,
    val controllerAddress: Int = 0xE0,
    val baudRate: Int = 19200,
    val pttPolicy: RigPttPolicy = RigPttPolicy.HARDWARE_ONLY,
    val pollIntervalMs: Long = 1000L,
    val filterEcho: Boolean = true,
    val uiSkin: RigUiSkin = RigUiSkin.REALISTIC_PANEL,
    val demoMode: Boolean = false,
) {
    val civAddressHex: String get() = civAddress.and(0xFF).toString(16).uppercase().padStart(2, '0')
    val controllerAddressHex: String get() = controllerAddress.and(0xFF).toString(16).uppercase().padStart(2, '0')
}

data class RigSerialLogEntry(
    val timestampMs: Long,
    val direction: String, // "TX" | "RX" | "SYS"
    val text: String,
)

data class RigState(
    val profileId: String = RigCatalog.defaultProfile.id,
    val brand: RigBrand = RigCatalog.defaultProfile.brand,
    val modelName: String = RigCatalog.defaultProfile.modelName,
    val protocol: RigProtocolFamily = RigCatalog.defaultProfile.protocol,
    val transport: RigTransportKind = RigCatalog.defaultProfile.defaultTransport,
    val connection: RigConnectionState = RigConnectionState.DETACHED,
    val capabilities: RigCapabilities = RigCatalog.defaultProfile.capabilities,
    val modes: List<String> = RigCatalog.defaultProfile.modes.map { it.name },
    val bands: List<RigBandPreset> = RigCatalog.defaultProfile.bands,
    val frequencyRange: LongRange = RigCatalog.defaultProfile.frequencyRange,
    val maxPowerWatts: Int = RigCatalog.defaultProfile.maxPowerWatts,
    val sMeterS9Raw: Int = RigCatalog.defaultProfile.sMeterS9Raw,
    val activeVfo: String = "A",
    val frequencyHz: Long = 14_270_000L,
    val vfoBHz: Long = 7_050_000L,
    val mode: String = "USB",
    val vfoBMode: String = "LSB",
    val filterIndex: Int = 1, // 1=FIL1, 2=FIL2, 3=FIL3
    val dataMode: Boolean = false,
    val splitOn: Boolean = false,
    val isTransmitting: Boolean = false,
    val isVoiceTransmitting: Boolean = false,
    val rigPowerOn: Boolean? = null,
    val sMeterRaw: Int = 0,
    val sMeterLabel: String = "S0",
    val sqlOpen: Boolean = false,
    val powerPct: Int = 50,
    val swr: Double = 1.0,
    val alcPct: Int = 0,
    val compPct: Int = 0,
    val vdRaw: Int = 0,
    val idRaw: Int = 0,
    val rfPowerPct: Int = 50,
    val afGainPct: Int = 35,
    val rfGainPct: Int = 100,
    val sqlPct: Int = 0,
    val micGainPct: Int = 50,
    val nrLevelPct: Int = 40,
    val preampCode: Int = 0x00,
    val attCode: Int = 0x00,
    val agcCode: Int = 0x01,
    val nbOn: Boolean = false,
    val nrOn: Boolean = false,
    val anfOn: Boolean = false,
    val compOn: Boolean = false,
    val voxOn: Boolean = false,
    val bkInOn: Boolean = false,
    val tunerOn: Boolean = false,
    val tuningActive: Boolean = false,
    val detectedRigId: Int? = null,
    val lastError: String? = null,
    val lastEvent: String = "",
    val serialLogs: List<RigSerialLogEntry> = emptyList(),
    val txBytesTotal: Long = 0L,
    val rxBytesTotal: Long = 0L,
) {
    companion object {
        fun forProfile(profile: RigProfile): RigState = RigState(
            profileId = profile.id,
            brand = profile.brand,
            modelName = profile.modelName,
            protocol = profile.protocol,
            transport = profile.defaultTransport,
            connection = RigConnectionState.DETACHED,
            capabilities = profile.capabilities,
            modes = profile.modes.map { it.name },
            bands = profile.bands,
            frequencyRange = profile.frequencyRange,
            maxPowerWatts = profile.maxPowerWatts,
            sMeterS9Raw = profile.sMeterS9Raw,
            frequencyHz = profile.bands.firstOrNull { it.label == "20m" }?.frequencyHz
                ?: profile.bands.firstOrNull()?.frequencyHz
                ?: 14_270_000L,
            mode = profile.bands.firstOrNull { it.label == "20m" }?.defaultMode
                ?: profile.modes.firstOrNull()?.name
                ?: "USB",
            preampCode = profile.capabilities.preampOptions.firstOrNull()?.code ?: 0x00,
            attCode = profile.capabilities.attOptions.firstOrNull()?.code ?: 0x00,
            agcCode = profile.capabilities.agcOptions.firstOrNull()?.code ?: 0x01,
        )
    }
}

object RigMeterMath {
    fun normalizeSwr(swr: Double): Double =
        if (swr.isNaN() || swr < 1.0) 1.0 else swr

    /**
     * Converts Icom CI-V meter command (0x15 0x12) raw value (0..255) into SWR in [1.0, +Inf].
     * Uses reflection coefficient mapping gamma = raw / 241.0:
     *   0   -> 1.0
     *   48  -> 1.5
     *   80  -> 2.0
     *   120 -> 3.0
     *   241+ -> Infinity
     */
    fun civRawToSwr(raw: Int): Double {
        if (raw <= 0) return 1.0
        if (raw >= 241) return Double.POSITIVE_INFINITY
        val gamma = raw / 241.0
        return (1.0 + gamma) / (1.0 - gamma)
    }

    /**
     * Non-linear SWR progress based on reflection coefficient |Γ| = (SWR - 1) / (SWR + 1) in [0, 1].
     *   1.0 -> 0.00
     *   1.5 -> 0.20
     *   2.0 -> 0.33
     *   3.0 -> 0.50
     *   5.0 -> 0.67
     *   ∞   -> 1.00
     */
    fun swrProgress(swr: Double): Float {
        val s = normalizeSwr(swr)
        if (!s.isFinite()) return 1f
        return ((s - 1.0) / (s + 1.0)).toFloat().coerceIn(0f, 1f)
    }

    fun formatSwr(swr: Double): String {
        val s = normalizeSwr(swr)
        if (!s.isFinite() || s >= 10.0) return "∞"
        return String.format(java.util.Locale.US, "%.1f", s)
    }
}
