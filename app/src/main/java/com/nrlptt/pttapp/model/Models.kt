package com.nrlptt.pttapp.model

import com.nrlptt.pttapp.R
import com.nrlptt.pttapp.network.fmo.FmoBeaconConfiguration
import com.nrlptt.pttapp.network.fmo.FmoQsoRecord
import com.nrlptt.pttapp.network.aprs.NrlAprsBeaconSettings
import com.nrlptt.pttapp.location.LocationDisplaySettings
import com.nrlptt.pttapp.location.TrackSample
import com.nrlptt.pttapp.network.local.NrlLocalDevice
import com.nrlptt.pttapp.network.api.PttUser
import com.nrlptt.pttapp.network.api.PttRegistration
import com.nrlptt.pttapp.network.api.PttServerNode
import com.nrlptt.pttapp.yaesu.YaesuState
import com.nrlptt.pttapp.yaesu.YaesuFavorite
import com.nrlptt.pttapp.rig.model.RigCatalog
import com.nrlptt.pttapp.rig.model.RigState
import com.nrlptt.pttapp.rig.model.RigUserConfig
import java.util.UUID

enum class NetworkMode(val label: String) { NRL("NRL"), DMR("DMR"), FMO("FMO") }
enum class AppTab(val labelRes: Int) {
    VOICE(R.string.s_b7f6aa9a1df29478), CONNECTIONS(R.string.s_a5574109f0208e89),
    LOCATION(R.string.s_1fb4d574da92f1c1), SETTINGS(R.string.s_df3d58c7d84b85f2),
}
enum class VoiceStyle { RADIO, CLASSIC }
enum class AppThemeMode { SYSTEM, LIGHT, DARK }
enum class GroupSortMode { BY_ID, RECENT_ACTIVE }
enum class ConferenceTheme { RADIO, MODERN, MILITARY, RETRO }
enum class AudioCodec(val label: String) { G711("G.711"), OPUS("Opus") }
enum class ConnectionStatus { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

data class ServerProfile(
    val id: String = "default",
    val name: String = "选择服务器",
    val apiUrl: String = "https://nrl.xzfer.com",
    val udpHost: String = "nrl.xzfer.com",
    val udpPort: Int = 60050,
    val online: Int = 0,
    val total: Int = 0,
    val isCustom: Boolean = false,
)

fun ServerProfile.displayName(defaultLabel: String): String =
    if (!isCustom && (name == "选择服务器" || name == "Select Server")) defaultLabel else name

fun ServerProfile.hasSelectedServer(): Boolean =
    udpHost.isNotBlank() &&
        (isCustom || (id != "default" && name.isNotBlank() && name != "选择服务器" && name != "Select Server"))

fun AppUiState.shouldShowTopLoginButton(): Boolean {
    if (selectedNetwork != NetworkMode.NRL) return false
    if (!selectedServer.hasSelectedServer()) return false
    if (isLoggedIn) return false
    val hostKey = selectedServer.udpHost.trim().lowercase()
    return hostKey !in savedLoginHosts
}

fun customServer(id: String?, name: String, host: String, port: String, apiUrl: String): ServerProfile? {
    val normalizedHost = host.trim()
    val udpPort = port.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
    val normalizedApi = apiUrl.trim().trimEnd('/')
    val uri = runCatching { java.net.URI(normalizedApi) }.getOrNull()
    if (normalizedHost.isBlank() || uri?.scheme !in setOf("http", "https") || uri?.host.isNullOrBlank()) return null
    return ServerProfile(
        id = id ?: "custom-${normalizedHost.lowercase()}:$udpPort",
        name = name.trim().ifBlank { normalizedHost },
        apiUrl = normalizedApi,
        udpHost = normalizedHost,
        udpPort = udpPort,
        isCustom = true,
    )
}

data class PttGroup(
    val id: Int,
    val name: String,
    val type: Int = 0,
    val onlineCount: Int = 0,
    val deviceCount: Int = 0,
    val note: String = "",
    val isActive: Boolean = false,
    val lastSpeaker: String = "",
) {
    val isConference: Boolean get() = type == 7
    val isSfu: Boolean get() = type == 10
}

data class PttDevice(
    val callsign: String,
    val ssid: Int = 1,
    val name: String = "",
    val dmrId: String = "",
    val qth: String = "",
    val model: String = "",
    val isOnline: Boolean = false,
    val status: Int = 0,
    val groupId: Int = 0,
    val id: Int = 0,
    val priority: Int = 100,
) {
    val muteReceive: Boolean get() = status and 1 != 0
    val muteTransmit: Boolean get() = status and 2 != 0
}

data class CallRecord(
    val id: String = UUID.randomUUID().toString(),
    val callsign: String,
    val ssid: Int = 1,
    val startedAt: Long,
    val durationSeconds: Double = 0.0,
    val codec: String = "Opus",
    val network: NetworkMode = NetworkMode.NRL,
    val server: String = "",
    val groupId: Int = 0,
    val qth: String = "",
    val deviceName: String = "",
    val audioFile: String? = null,
    val transcript: String? = null,
    val isSelf: Boolean = false,
    val dmrId: String = "",
    val deviceModel: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val isServerInterconnect: Boolean = false,
) {
    val hasAudio: Boolean get() = !audioFile.isNullOrBlank()
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val sender: String,
    val text: String,
    val timestamp: Long,
    val isSelf: Boolean = false,
    val network: NetworkMode = NetworkMode.NRL,
    val groupId: Int = 0,
)

data class HistoryItem(
    val id: String,
    val timestamp: Long,
    val voice: CallRecord? = null,
    val message: ChatMessage? = null,
)

object CallHistory {
    fun combine(records: List<CallRecord>, messages: List<ChatMessage>): List<HistoryItem> =
        (records.map { HistoryItem(it.id, it.startedAt, voice = it) } +
            messages.map { HistoryItem(it.id, it.timestamp, message = it) }).sortedBy { it.timestamp }

    fun filter(records: List<CallRecord>, network: NetworkMode? = null, server: String? = null, groupId: Int? = null) =
        records.filter { (network == null || it.network == network) && (server == null || it.server == server) && (groupId == null || it.groupId == groupId) }
}

data class DmrTalkgroup(val id: Int, val name: String = "") {
    val displayName: String get() = name.trim().let { if (it.isEmpty()) "TG$id" else "$it（TG$id）" }
}

data class DmrActiveCall(
    val slot: Int,
    val talkgroupId: Int,
    val speaker: String,
)

enum class DmrNetworkType(
    val rawValue: String,
    val displayName: String,
    val defaultServer: String,
    val defaultPort: Int,
    val hint: String,
) {
    NRL_DMR("nrl-dmr", "NRL-DMR", "dmr.nrlptt.com", 62031, "NRL DMR 爱好者网络"),
    BRANDMEISTER("brandmeister", "BrandMeister", "4602.master.brandmeister.network", 62031, "全球最大 DMR 网络（需在 selfcare.brandmeister.network 注册）"),
    FREEDMR("freedmr", "FreeDMR", "freedmr.cn", 62031, "BrandMeister 中国镜像，协议兼容"),
    TGIF("tgif", "TGIF", "tgif.network", 62031, "TGIF 北美爱好者网络"),
    HBLINK("hblink", "HBLink (自建)", "", 62031, "自建 HBLink 服务器，端口/密码自行约定"),
    DMR8601("8601", "8601 国服", "", 62035, "国内 8601 私网，DMRD 帧需附加 BER+RSSI（55 字节）"),
    XLX("xlx", "XLX 反射器", "", 62030, "XLX 反射器，需要选择模块字母（A-Z）");

    val presetServers: List<String> get() = when (this) {
        BRANDMEISTER -> listOf(defaultServer, "dmr.nrlptt.com")
        else -> if (defaultServer.isEmpty()) emptyList() else listOf(defaultServer)
    }

    companion object {
        fun fromRaw(value: String): DmrNetworkType = entries.firstOrNull { it.rawValue == value } ?: NRL_DMR
    }
}

data class DmrConfiguration(
    val callsign: String = "N0CALL",
    val dmrId: Int = 0,
    val password: String = "mmdvm",
    val server: String = "dmr.nrlptt.com",
    val port: Int = 62031,
    val networkName: String = "NRL-DMR",
    val networkType: DmrNetworkType = DmrNetworkType.NRL_DMR,
    val colorCode: Int = 1,
    val slot: Int = 2,
    val slot1Talkgroup: Int = 4601,
    val slot2Talkgroup: Int = 46001,
    val slot1Name: String = "",
    val slot2Name: String = "",
    val dualSlotMonitor: Boolean = true,
    val essid: Int = 0,
    val module: String = "",
    val bmOptions: String = "",
    val favoriteTalkgroups: List<DmrTalkgroup> = listOf(DmrTalkgroup(46001), DmrTalkgroup(4601), DmrTalkgroup(46025)),
) {
    val currentTalkgroup: Int get() = talkgroup(slot)
    val currentTalkgroupInfo: DmrTalkgroup get() = talkgroupInfo(slot)
    val currentTalkgroupName: String get() = currentTalkgroupInfo.name
    val serverAddress: String get() = "$server:$port"
    val isConfigured: Boolean get() = callsign.isNotBlank() && dmrId in 1..0xffffff && server.isNotBlank() && currentTalkgroup in 1..0xffffff
    val systemPttChannelUuid: UUID get() = UUID.nameUUIDFromBytes("DMR|$serverAddress|$currentTalkgroup".toByteArray())
    val talkgroupChoices: List<DmrTalkgroup> get() = talkgroupChoicesForSlot(slot)

    fun talkgroup(forSlot: Int): Int = if (forSlot == 1) slot1Talkgroup else slot2Talkgroup

    fun talkgroupInfo(forSlot: Int): DmrTalkgroup {
        val tgId = talkgroup(forSlot)
        favoriteTalkgroups.firstOrNull { it.id == tgId }?.let { return it }
        val legacyName = (if (forSlot == 1) slot1Name else slot2Name).trim()
        return DmrTalkgroup(tgId, legacyName)
    }

    fun talkgroupInfoById(tgId: Int): DmrTalkgroup {
        favoriteTalkgroups.firstOrNull { it.id == tgId }?.let { return it }
        if (tgId == slot1Talkgroup && slot1Name.isNotBlank()) return DmrTalkgroup(tgId, slot1Name.trim())
        if (tgId == slot2Talkgroup && slot2Name.isNotBlank()) return DmrTalkgroup(tgId, slot2Name.trim())
        return DmrTalkgroup(tgId)
    }

    fun talkgroupChoicesForSlot(targetSlot: Int): List<DmrTalkgroup> = buildList {
        (favoriteTalkgroups + talkgroupInfo(targetSlot)).forEach { value ->
            if (value.id in 1..0xffffff && none { it.id == value.id }) add(value)
        }
    }

    fun withSlot(value: Int): DmrConfiguration = copy(slot = if (value == 1) 1 else 2)
    fun withTalkgroup(slot: Int, id: Int, name: String = ""): DmrConfiguration {
        val resolvedName = name.trim().ifEmpty {
            favoriteTalkgroups.firstOrNull { it.id == id }?.name.orEmpty()
        }
        return if (slot == 1) copy(slot1Talkgroup = id, slot1Name = resolvedName)
        else copy(slot2Talkgroup = id, slot2Name = resolvedName)
    }

    fun withUpdatedFavorites(
        favorites: List<DmrTalkgroup>,
        renamedFrom: Int? = null,
        renamedTo: Int? = null,
    ): DmrConfiguration {
        val cleaned = buildList<DmrTalkgroup> {
            favorites.forEach { tg ->
                if (tg.id in 1..0xffffff && none { existing -> existing.id == tg.id }) {
                    add(DmrTalkgroup(tg.id, tg.name.trim()))
                }
            }
        }
        val newSlot1 = if (renamedFrom != null && renamedTo != null && renamedTo in 1..0xffffff && slot1Talkgroup == renamedFrom) renamedTo else slot1Talkgroup
        val newSlot2 = if (renamedFrom != null && renamedTo != null && renamedTo in 1..0xffffff && slot2Talkgroup == renamedFrom) renamedTo else slot2Talkgroup
        val newSlot1Name = cleaned.firstOrNull { it.id == newSlot1 }?.name ?: if (newSlot1 == slot1Talkgroup) slot1Name else ""
        val newSlot2Name = cleaned.firstOrNull { it.id == newSlot2 }?.name ?: if (newSlot2 == slot2Talkgroup) slot2Name else ""
        return copy(
            favoriteTalkgroups = cleaned,
            slot1Talkgroup = newSlot1,
            slot2Talkgroup = newSlot2,
            slot1Name = newSlot1Name,
            slot2Name = newSlot2Name,
        )
    }

    fun withNetworkType(type: DmrNetworkType): DmrConfiguration = copy(
        networkType = type,
        networkName = type.displayName,
        server = if (server.isBlank() || server in networkType.presetServers) type.defaultServer else server,
        port = if (port in DmrNetworkType.entries.map(DmrNetworkType::defaultPort)) type.defaultPort else port,
        module = if (type == DmrNetworkType.XLX) module else "",
    )

    fun requiresReconnect(newConfig: DmrConfiguration): Boolean =
        callsign != newConfig.callsign || dmrId != newConfig.dmrId || password != newConfig.password ||
            networkType != newConfig.networkType || server != newConfig.server || port != newConfig.port ||
            colorCode != newConfig.colorCode || essid != newConfig.essid || module != newConfig.module || bmOptions != newConfig.bmOptions
}

data class FmoServer(
    val id: String = "default",
    val name: String = "洛凯网络集群",
    val callsign: String = "BH6BPE-5",
    val host: String = "hanc.tylk.cc",
    val port: Int = 1883,
    val online: Int = 0,
    val total: Int = 0,
    val uid: Long = 0,
    val fingerprint: String = "",
    val lastSeen: Long = 0,
    val favorite: Boolean = false,
)

data class FmoUser(
    val callsign: String,
    val uid: Long? = null,
    val name: String = "",
    val country: String = "",
    val subtype: String = "",
    val rig: String = "",
    val antenna: String = "",
    val frequencyMHz: Double? = null,
    val height: Int? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val statusText: String = "",
    val comment: String = "",
    val lastSeen: Long = 0,
) {
    val deviceSummary: String
        get() = buildList {
            rig.trim().takeIf { it.isNotEmpty() }?.let(::add)
            antenna.trim().takeIf { it.isNotEmpty() }?.let { add("天线 $it") }
            frequencyMHz?.takeIf { it > 0.0 }?.let { add(String.format(java.util.Locale.US, "%.4f MHz", it)) }
            height?.takeIf { it != 0 }?.let { add("${it}m") }
            val note = comment.trim().ifEmpty { statusText.trim() }
            if (note.isNotEmpty() && note != name.trim()) add(note)
        }.joinToString(" · ")

    val locationSummary: String
        get() = buildList {
            name.trim().takeIf { it.isNotEmpty() }?.let(::add)
            country.trim().takeIf { it.isNotEmpty() }?.let(::add)
            if (latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()) {
                add(String.format(java.util.Locale.US, "%.4f, %.4f", latitude, longitude))
            }
        }.joinToString(" · ")

    val fullDetail: String
        get() = buildList {
            locationSummary.takeIf { it.isNotEmpty() }?.let(::add)
            deviceSummary.takeIf { it.isNotEmpty() }?.let(::add)
        }.joinToString(" · ")
}

data class FmoServerProbeStatus(
    val kind: String = "unknown", // unknown, probing, connectable, untrusted, unavailable
    val reason: String = "",
)

data class SpeakerLevel(val id: String, val level: Float, val speaking: Boolean, val muted: Boolean)

data class LocationPeer(
    val id: String,
    val callsign: String,
    val latitude: Double,
    val longitude: Double,
    val network: NetworkMode = NetworkMode.NRL,
    val lastSeen: Long = System.currentTimeMillis(),
    val comment: String = "",
    val favorite: Boolean = false,
    val networkLabel: String = network.name,
    val deviceKind: String = "",
    val rawPacket: String = "",
    val symbol: String = "",
    val rssi: Double? = null,
    val snr: Double? = null,
)

enum class TailToneKind { MDC, DTMF, CW, AUDIO }

data class TailToneClip(
    val id: String,
    val name: String,
    val kind: TailToneKind,
    val value: String = "",
    val sampleCount: Int = 0,
    val wordsPerMinute: Int = 20,
    val frequencyHz: Int = 700,
    val filePath: String? = null,
) {
    val durationSeconds: Double get() = sampleCount / 16_000.0

    companion object {
        fun mdc(value: String, name: String = "MDC1200"): TailToneClip {
            require(value.matches(Regex("[0-9A-Fa-f]{4}"))) { "请输入4位十六进制 MDC ID" }
            return TailToneClip("mdc-${value.uppercase()}", name.ifBlank { "MDC1200" }, TailToneKind.MDC, value.uppercase(), 3841)
        }

        fun dtmf(name: String, value: String): TailToneClip {
            require(value.isNotBlank() && value.all { it.uppercaseChar() in "0123456789ABCD*#" }) { "无效的 DTMF" }
            return TailToneClip("dtmf-${UUID.randomUUID()}", name.ifBlank { "DTMF" }, TailToneKind.DTMF, value, 16_000 * 180 * value.length / 1000)
        }

        fun cw(name: String, value: String, wordsPerMinute: Int = 20, frequencyHz: Int = 700): TailToneClip {
            require(value.isNotBlank()) { "请输入 CW 内容" }
            return TailToneClip("cw-${UUID.randomUUID()}", name.ifBlank { "CW" }, TailToneKind.CW, value, 16_000 * 1620 / 1000, wordsPerMinute, frequencyHz)
        }

        fun builtins() = listOf(
            mdc("1234"), dtmf("DTMF", "123"), TailToneClip("builtin-cw", "CW", TailToneKind.CW, "CQ", 25_920),
        )
    }
}

data class TailToneSelectionState(val selectedClipId: String = "builtin-cw", val enabled: Boolean = false) {
    companion object {
        fun afterDelete(state: TailToneSelectionState, deletedId: String, remaining: List<TailToneClip>) =
            if (state.selectedClipId == deletedId) state.copy(selectedClipId = remaining.firstOrNull()?.id ?: "") else state
    }
}

data class AppUpdateState(
    val autoCheckEnabled: Boolean = true,
    val isChecking: Boolean = false,
    val availableRelease: com.nrlptt.pttapp.update.ReleaseUpdateInfo? = null,
    val showDialog: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadedApkPath: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val needsInstallPermission: Boolean = false,
) {
    val hasUpdate: Boolean get() = availableRelease != null
}

data class AppUiState(
    val selectedNetwork: NetworkMode = NetworkMode.NRL,
    val selectedTab: AppTab = AppTab.VOICE,
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val statusMessage: String = "",
    val callsign: String = "N0CALL",
    val ssid: Int = 115,
    val dmrIdentity: String = "",
    val mdcIdentity: String = "",
    val isLoggedIn: Boolean = false,
    val isAdmin: Boolean = false,
    val isGuestMode: Boolean = false,
    val isLoggingIn: Boolean = false,
    val isRestoring: Boolean = false,
    val isLoadingServers: Boolean = false,
    val hasAcceptedLegal: Boolean = false,
    val oidcEnabled: Boolean = false,
    val oidcButtonName: String = "",
    val oidcTokenLoginEnabled: Boolean = false,
    val oidcIssuer: String = "",
    val deviceMac: String = "",
    val savedLoginHosts: Set<String> = emptySet(),
    val savedPassword: String = "",
    val username: String = "",
    val isTransmitting: Boolean = false,
    val pttExpanded: Boolean = false,
    val activeSpeaker: String? = null,
    val dmrActiveCalls: Map<Int, DmrActiveCall> = emptyMap(),
    val audioLevel: Float = 0f,
    val latencyMs: Int? = null,
    val selectedServer: ServerProfile = ServerProfile(),
    val servers: List<ServerProfile> = emptyList(),
    val groups: List<PttGroup> = emptyList(),
    val activeRoomIds: List<Int> = emptyList(),
    val liveSpeakingRoomIds: Set<Int> = emptySet(),
    val monitorConnected: Boolean = false,
    val monitorableRoomIds: Set<Int> = emptySet(),
    val monitorSubscriptions: Set<String> = emptySet(),
    val monitoredRoomIds: Set<Int> = emptySet(),
    val groupSortMode: GroupSortMode = GroupSortMode.BY_ID,
    val isLoadingGroups: Boolean = false,
    val currentGroup: PttGroup? = null,
    val roomJoinedAt: Long? = null,
    val speakerLevels: List<SpeakerLevel> = emptyList(),
    val conferenceTheme: ConferenceTheme = ConferenceTheme.RADIO,
    val devices: List<PttDevice> = emptyList(),
    val myDevices: List<PttDevice> = emptyList(),
    val allDevices: List<PttDevice> = emptyList(),
    val isLoadingDevices: Boolean = false,
    val isLoadingAdmin: Boolean = false,
    val deviceAtReplies: Map<String, String> = emptyMap(),
    val deviceAtHistories: Map<String, List<String>> = emptyMap(),
    val localDevices: List<NrlLocalDevice> = emptyList(),
    val localAtReplies: Map<String, String> = emptyMap(),
    val adminUsers: List<PttUser> = emptyList(),
    val adminRegistrations: List<PttRegistration> = emptyList(),
    val adminNodes: List<PttServerNode> = emptyList(),
    val records: List<CallRecord> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val draftMessage: String = "",
    val voiceStyle: VoiceStyle = VoiceStyle.RADIO,
    val appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val pttEffect: PttEffectType = PttEffectType.RIPPLE,
    val spectrumStyle: SpectrumStyle = SpectrumStyle.SYMMETRIC,
    val txCodec: AudioCodec = AudioCodec.G711,
    val speakerVolume: Float = 0.8f,
    val microphoneVolume: Float = 1f,
    val speechRecognition: Boolean = false,
    val recordAudioByNetwork: Map<NetworkMode, Boolean> = NetworkMode.entries.associateWith { true },
    val appLanguage: String = "system",
    val speechLanguage: String = "zh-CN",
    val liveTranscript: String = "",
    val playingRecordId: String? = null,
    val dmr: DmrConfiguration = DmrConfiguration(),
    val radioIdLastUpdated: Long? = null,
    val radioIdRecordCount: Int = 0,
    val isUpdatingRadioId: Boolean = false,
    val radioIdLastError: String? = null,
    val radioIdSourceUrl: String = "https://radioid.net/static/user.csv",
    val fmoServer: FmoServer = FmoServer(),
    val fmoServers: List<FmoServer> = listOf(FmoServer()),
    val fmoUsers: List<FmoUser> = emptyList(),
    val fmoActiveSpeakerUser: FmoUser? = null,
    val fmoActiveSpeakerUid: Long? = null,
    val fmoActiveSpeakerCodec: String = "",
    val fmoServerProbeStates: Map<String, FmoServerProbeStatus> = emptyMap(),
    val fmoHasValidCertificate: Boolean = false,
    val fmoAprsReaderState: String = "未连接",
    val fmoAprsUplinkState: String = "未连接",
    val fmoAprsReaderError: String? = null,
    val fmoAprsUplinkError: String? = null,
    val fmoMqttState: String = "未连接",
    val fmoMqttDetail: String = "",
    val fmoCallsign: String = "",
    val fmoSsid: Int = 0,
    val fmoAuthenticatedCallsign: String? = null,
    val fmoSavedUsername: String = "",
    val fmoIsLoggingIn: Boolean = false,
    val fmoIsRequestingCertificate: Boolean = false,
    val fmoLoginPresented: Boolean = false,
    val fmoActivationMessage: String? = null,
    val fmoActivationError: String? = null,
    val fmoActivationRequiresAuthentication: Boolean = false,
    val fmoQsoRecords: List<FmoQsoRecord> = emptyList(),
    val fmoPendingQso: FmoQsoRecord? = null,
    val fmoBeacon: FmoBeaconConfiguration = FmoBeaconConfiguration(),
    val peers: List<LocationPeer> = emptyList(),
    val locationSharing: Boolean = false,
    val tracks: Map<String, List<TrackSample>> = emptyMap(),
    val visibleTrackIds: Set<String> = emptySet(),
    val locationSettings: LocationDisplaySettings = LocationDisplaySettings(),
    val nrlAprsSettings: NrlAprsBeaconSettings = NrlAprsBeaconSettings(),
    val nrlAprsLastSent: Long? = null,
    val showYaesu: Boolean = false,
    val yaesu: YaesuState = YaesuState(),
    val yaesuFavorites: List<YaesuFavorite> = emptyList(),
    val rigModeActive: Boolean = false,
    val rig: RigState = RigState.forProfile(RigCatalog.defaultProfile),
    val rigConfig: RigUserConfig = RigUserConfig(),
    val blockedCallsigns: Set<String> = emptySet(),
    val tailTones: List<TailToneClip> = TailToneClip.builtins(),
    val tailToneSelections: Map<NetworkMode, TailToneSelectionState> = NetworkMode.entries.associateWith { TailToneSelectionState() },
    val errorMessage: String? = null,
    val pttKeyBinding: PttKeyBinding = PttKeyBinding(),
    val isLearningPttKey: Boolean = false,
    val isLearningBluetoothDirect: Boolean = false,
    val shortcutKeyMap: ShortcutKeyMap = ShortcutKeyMap(),
    val learningShortcutAction: ShortcutAction? = null,
    val playbackMuted: Boolean = false,
    val softwarePttEnabled: Boolean = true,
    val appUpdate: AppUpdateState = AppUpdateState(),
) {
    fun isRecordingEnabled(network: NetworkMode): Boolean = recordAudioByNetwork[network] ?: true
    fun dmrActiveTalkgroupInfo(call: DmrActiveCall): DmrTalkgroup =
        if (call.talkgroupId > 0) dmr.talkgroupInfoById(call.talkgroupId) else dmr.talkgroupInfo(call.slot)

    val dmrLiveStatusPrimary: String
        get() {
            if (!isTransmitting && dmrActiveCalls.isNotEmpty()) {
                val ordered = dmrActiveCalls.values.sortedBy { it.slot }
                if (ordered.size == 1) {
                    val call = ordered.first()
                    return "TS${call.slot} · ${dmrActiveTalkgroupInfo(call).displayName} · CC ${dmr.colorCode}"
                }
                return ordered.joinToString(" · ") { call ->
                    "TS${call.slot} ${dmrActiveTalkgroupInfo(call).displayName}"
                }
            }
            return "TS${dmr.slot} · ${dmr.currentTalkgroupInfo.displayName} · CC ${dmr.colorCode}"
        }

    val dmrLiveStatusSecondary: String
        get() {
            val otherSlot = if (dmr.slot == 1) 2 else 1
            if (!isTransmitting && dmrActiveCalls.isNotEmpty()) {
                val ordered = dmrActiveCalls.values.sortedBy { it.slot }
                val single = ordered.singleOrNull()
                val matchesStandby = single != null &&
                    single.slot == dmr.slot &&
                    (single.talkgroupId <= 0 || single.talkgroupId == dmr.currentTalkgroup)
                if (!matchesStandby) {
                    return "守候：TS${dmr.slot} ${dmr.currentTalkgroupInfo.displayName}"
                }
            }
            return if (dmr.dualSlotMonitor) {
                "双时隙守听：TS$otherSlot ${dmr.talkgroupInfo(otherSlot).displayName}"
            } else {
                ""
            }
        }

    val dmrLiveConsoleSummary: String
        get() {
            if (!isTransmitting && dmrActiveCalls.isNotEmpty()) {
                val ordered = dmrActiveCalls.values.sortedBy { it.slot }
                if (ordered.size == 1) {
                    val call = ordered.first()
                    return "TS${call.slot} · ${dmrActiveTalkgroupInfo(call).displayName}"
                }
                return ordered.joinToString(" · ") { call ->
                    "TS${call.slot} ${dmrActiveTalkgroupInfo(call).displayName}"
                }
            }
            return "TS${dmr.slot} · ${dmr.currentTalkgroupInfo.displayName}"
        }

    val dmrCompanionDestination: String
        get() {
            if (isTransmitting) {
                return "TS${dmr.slot} ${dmr.currentTalkgroupInfo.displayName}"
            }
            if (dmrActiveCalls.isNotEmpty()) {
                val ordered = dmrActiveCalls.values.sortedBy { it.slot }
                if (ordered.size == 1) {
                    val call = ordered.first()
                    return "TS${call.slot} ${dmrActiveTalkgroupInfo(call).displayName}"
                }
                return ordered.joinToString("/") { call ->
                    val tgId = if (call.talkgroupId > 0) call.talkgroupId else dmr.talkgroup(call.slot)
                    "TS${call.slot} TG$tgId"
                }
            }
            return "TS${dmr.slot} ${dmr.currentTalkgroupInfo.displayName}"
        }

    val dmrCompanionGroupLabel: String
        get() {
            val activeSlot = if (!isTransmitting && dmrActiveCalls.size == 1) {
                dmrActiveCalls.values.first().slot
            } else {
                dmr.slot
            }
            return "${dmr.networkName.ifBlank { "DMR" }} · TS$activeSlot"
        }

    val dmrCompanionChannelCode: String
        get() {
            if (isTransmitting) {
                return "TS${dmr.slot} TG${dmr.currentTalkgroup}"
            }
            if (dmrActiveCalls.isNotEmpty()) {
                val ordered = dmrActiveCalls.values.sortedBy { it.slot }
                if (ordered.size == 1) {
                    val call = ordered.first()
                    val tgId = if (call.talkgroupId > 0) call.talkgroupId else dmr.talkgroup(call.slot)
                    return "TS${call.slot} TG$tgId"
                }
                return ordered.joinToString(" / ") { call ->
                    val tgId = if (call.talkgroupId > 0) call.talkgroupId else dmr.talkgroup(call.slot)
                    "TS${call.slot} TG$tgId"
                }
            }
            return "TS${dmr.slot} TG${dmr.currentTalkgroup}"
        }

    val dmrCompanionChannelName: String
        get() {
            if (isTransmitting) {
                return dmr.currentTalkgroupInfo.name.trim()
            }
            if (dmrActiveCalls.isNotEmpty()) {
                val ordered = dmrActiveCalls.values.sortedBy { it.slot }
                if (ordered.size == 1) {
                    return dmrActiveTalkgroupInfo(ordered.first()).name.trim()
                }
                return ""
            }
            return dmr.currentTalkgroupInfo.name.trim()
        }
    val currentRecords: List<CallRecord> get() = records.filter {
        val activeServer = when (selectedNetwork) {
            NetworkMode.NRL -> selectedServer.udpHost
            NetworkMode.DMR -> dmr.serverAddress
            NetworkMode.FMO -> fmoServer.host
        }
        it.network == selectedNetwork &&
            (it.server.isBlank() || it.server == activeServer) &&
            (selectedNetwork != NetworkMode.NRL || currentGroup == null || it.groupId == currentGroup.id)
    }
    val currentMessages: List<ChatMessage> get() = messages.filter {
        it.network == selectedNetwork && (currentGroup == null || it.groupId == currentGroup.id)
    }
    val identity: String get() = when (selectedNetwork) {
        NetworkMode.NRL -> "$callsign-$ssid"
        NetworkMode.DMR -> dmr.callsign + if (dmr.essid > 0) "-${dmr.essid}" else ""
        NetworkMode.FMO -> fmoCallsign.ifBlank { "未配置" } + if (fmoSsid > 0) "-$fmoSsid" else ""
    }
}
