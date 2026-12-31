package com.nrlptt.pttapp

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nrlptt.pttapp.audio.Mdc1200Encoder
import com.nrlptt.pttapp.audio.MultipartyMixer
import com.nrlptt.pttapp.audio.RecordPlayer
import com.nrlptt.pttapp.audio.PlaybackStopHandle
import com.nrlptt.pttapp.audio.BackgroundKeepAlive
import com.nrlptt.pttapp.audio.AudioIdleReleaseController
import com.nrlptt.pttapp.nrl.NrlBackgroundCoordinator
import com.nrlptt.pttapp.conference.ConferenceAudioState
import com.nrlptt.pttapp.conference.SfuAudioReceiver
import com.nrlptt.pttapp.conference.SfuRecordTracker
import com.nrlptt.pttapp.audio.PttAudioEngine
import com.nrlptt.pttapp.platform.push.PttSessionService
import com.nrlptt.pttapp.platform.push.PttKeyBindingStore
import com.nrlptt.pttapp.platform.push.PttKeyBindingBus
import com.nrlptt.pttapp.platform.push.PttSessionStore
import com.nrlptt.pttapp.platform.push.ShortcutKeyStore
import com.nrlptt.pttapp.platform.push.ChannelStateController
import com.nrlptt.pttapp.platform.push.BluetoothPttController
import com.nrlptt.pttapp.platform.push.BluetoothPttDiagLog
import com.nrlptt.pttapp.platform.push.HyteraPdcController
import com.nrlptt.pttapp.platform.push.ChannelDescriptor
import com.nrlptt.pttapp.platform.push.ChannelIds
import com.nrlptt.pttapp.platform.push.SystemChannelBus
import com.nrlptt.pttapp.platform.push.SystemPttBus
import com.nrlptt.pttapp.platform.push.SystemShortcutBus
import com.nrlptt.pttapp.platform.push.FcmTokenBus
import com.nrlptt.pttapp.platform.push.FcmTokenStore
import com.nrlptt.pttapp.platform.push.PushRegistration
import com.nrlptt.pttapp.platform.push.PushRegistrationCoordinator
import com.nrlptt.pttapp.platform.push.SharedPreferencesPushRegistrationStore
import com.nrlptt.pttapp.platform.push.HttpPushTokenRepository
import com.nrlptt.pttapp.audio.ToneGenerator
import com.nrlptt.pttapp.audio.WavDecoder
import com.nrlptt.pttapp.audio.speech.LiveTranscriptionSession
import com.nrlptt.pttapp.audio.speech.SpeechLanguage
import com.nrlptt.pttapp.audio.toPcm16
import com.nrlptt.pttapp.codec.G711Codec
import com.nrlptt.pttapp.codec.NativeAmbePlusCodec
import com.nrlptt.pttapp.codec.NativeOpusCodec
import com.nrlptt.pttapp.codec.FmoOpusCodec
import com.nrlptt.pttapp.codec.OpusRecording
import com.nrlptt.pttapp.data.AppRepositories
import com.nrlptt.pttapp.data.FmoServerDirectoryStore
import com.nrlptt.pttapp.location.AprsPacket
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppTab
import com.nrlptt.pttapp.model.AppStateReducer
import com.nrlptt.pttapp.model.ChannelSwitchPolicy
import com.nrlptt.pttapp.model.ChannelSwitchTarget
import com.nrlptt.pttapp.model.ShortcutAction
import com.nrlptt.pttapp.model.ShortcutTrigger
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.AudioCodec
import com.nrlptt.pttapp.model.CallRecord
import com.nrlptt.pttapp.model.ChatMessage
import com.nrlptt.pttapp.model.ConnectionStatus
import com.nrlptt.pttapp.model.DmrActiveCall
import com.nrlptt.pttapp.model.FmoAutoConnectPolicy
import com.nrlptt.pttapp.model.FmoServerProbeStatus
import com.nrlptt.pttapp.update.ApkInstaller
import com.nrlptt.pttapp.update.AppVersionComparator
import com.nrlptt.pttapp.update.GitHubReleaseUpdater
import com.nrlptt.pttapp.update.InstallLaunchResult
import com.nrlptt.pttapp.model.FmoUser
import com.nrlptt.pttapp.model.LocationPeer
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.model.displayName
import com.nrlptt.pttapp.model.PttDevice
import com.nrlptt.pttapp.model.PttGroup
import com.nrlptt.pttapp.model.SpeakerLevel
import com.nrlptt.pttapp.model.TailToneClip
import com.nrlptt.pttapp.model.TailToneKind
import com.nrlptt.pttapp.network.CallsMonitorState
import com.nrlptt.pttapp.network.DmrAudioLifecycleState
import com.nrlptt.pttapp.network.DmrDirectSession
import com.nrlptt.pttapp.network.DmrForegroundAction
import com.nrlptt.pttapp.network.DmrRecordTracker
import com.nrlptt.pttapp.network.DmrRecordedTransmission
import com.nrlptt.pttapp.network.aprs.AprsClient
import com.nrlptt.pttapp.network.aprs.AprsClientConfiguration
import com.nrlptt.pttapp.network.aprs.AprsConnectionState
import com.nrlptt.pttapp.network.aprs.AprsCoordinate
import com.nrlptt.pttapp.network.aprs.AprsDistanceFilter
import com.nrlptt.pttapp.network.aprs.AprsSnapshot
import com.nrlptt.pttapp.network.aprs.NrlAprsBeaconClient
import com.nrlptt.pttapp.location.TrackSample
import com.nrlptt.pttapp.yaesu.YaesuController
import com.nrlptt.pttapp.yaesu.YaesuFavoriteStore
import com.nrlptt.pttapp.rig.RigManager
import com.nrlptt.pttapp.rig.RigStore
import com.nrlptt.pttapp.model.CompanionSnapshot
import com.nrlptt.pttapp.model.CompanionNetwork
import com.nrlptt.pttapp.model.CompanionConnection
import com.nrlptt.pttapp.model.CompanionAction
import com.nrlptt.pttapp.model.CompanionUpdateGate
import com.nrlptt.pttapp.widget.SnapshotStore
import com.nrlptt.pttapp.widget.CompanionActionBus
import com.nrlptt.pttapp.widget.NrlWidgetReceiver
import com.nrlptt.pttapp.auto.CarRepository
import com.nrlptt.pttapp.auto.CarRoom
import com.nrlptt.pttapp.companion.WearAudioBus
import com.nrlptt.pttapp.companion.WearBridge
import com.nrlptt.pttapp.network.fmo.FmoQsoConfirmationStore
import com.nrlptt.pttapp.network.fmo.FmoBeaconSender
import com.nrlptt.pttapp.network.fmo.FmoCertificateBeaconCredentials
import com.nrlptt.pttapp.network.fmo.FmoDiscoveredServer
import com.nrlptt.pttapp.network.fmo.FmoDiscoveredUser
import com.nrlptt.pttapp.network.fmo.FmoProbeState
import com.nrlptt.pttapp.network.fmo.FmoServerDirectory
import com.nrlptt.pttapp.network.fmo.FmoUserDirectory
import com.nrlptt.pttapp.network.fmo.FmoServerProbeCoordinator
import com.nrlptt.pttapp.network.fmo.FmoVoiceMode
import com.nrlptt.pttapp.network.fmo.FmoVoiceSession
import com.nrlptt.pttapp.network.mqtt.MqttClient
import com.nrlptt.pttapp.network.mqtt.MqttConfiguration
import com.nrlptt.pttapp.network.mqtt.MqttConnectionState
import com.nrlptt.pttapp.network.mqtt.MqttCredentials
import com.nrlptt.pttapp.network.HomebrewClient
import com.nrlptt.pttapp.network.HomebrewConnectionState
import com.nrlptt.pttapp.network.HomebrewNetworkMonitor
import com.nrlptt.pttapp.network.SessionNetworkMonitor
import com.nrlptt.pttapp.network.HomebrewServerConfiguration
import com.nrlptt.pttapp.network.MonitorRoomTracker
import com.nrlptt.pttapp.network.NrlAccessToken
import com.nrlptt.pttapp.network.NrlApi
import com.nrlptt.pttapp.network.NrlApiException
import com.nrlptt.pttapp.network.NrlRestorePolicy
import com.nrlptt.pttapp.network.NrlUdpClient
import com.nrlptt.pttapp.network.NrlSession
import com.nrlptt.pttapp.network.NrlTxToken
import com.nrlptt.pttapp.nrl.NrlAudioReceiver
import com.nrlptt.pttapp.codec.TailToneEncoder
import com.nrlptt.pttapp.network.api.NrlApiClient as CoreNrlApiClient
import com.nrlptt.pttapp.network.api.NrlOperation
import com.nrlptt.pttapp.network.api.NrlManagementRepository
import com.nrlptt.pttapp.network.api.ApiError
import com.nrlptt.pttapp.network.local.NrlLocalDiscovery
import com.nrlptt.pttapp.network.local.NrlLocalDevice
import com.nrlptt.pttapp.network.local.NrlLocalHttpClient
import com.nrlptt.pttapp.network.local.NrlLocalUdpClient
import com.nrlptt.pttapp.network.local.NrlLocalTransport
import com.nrlptt.pttapp.protocol.at.AtReplyParser
import com.nrlptt.pttapp.protocol.at.AtCatalog
import com.nrlptt.pttapp.network.radioid.DmrIdentityResolver
import com.nrlptt.pttapp.network.toConnectionStatus
import com.nrlptt.pttapp.auth.OidcConfiguration
import com.nrlptt.pttapp.auth.OidcServerConfiguration
import com.nrlptt.pttapp.protocol.HomebrewProtocol
import com.nrlptt.pttapp.protocol.FmoBase64Url
import com.nrlptt.pttapp.protocol.FmoProtocol
import com.nrlptt.pttapp.protocol.FmoServerIdentity
import com.nrlptt.pttapp.protocol.HomebrewConfiguration
import com.nrlptt.pttapp.protocol.NrlPacket
import com.nrlptt.pttapp.protocol.NrlPacketType
import com.nrlptt.pttapp.security.fmo.FmoCertificateSlot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.UUID

class MainViewModel(application: Application) : AndroidViewModel(application) {
    @Volatile
    var isShutdown: Boolean = false
        private set

    private val repositories = AppRepositories(application)
    private val api = NrlApi()
    private val udp = NrlUdpClient()
    private val nrlSession = NrlSession(udp)
    private val monitorDelegate = lazy { (application as NrlApplication).callsMonitor }
    private val monitor by monitorDelegate
    private val monitorTracker = MonitorRoomTracker()
    private val homebrew = HomebrewClient()
    private val homebrewNetworkMonitor = HomebrewNetworkMonitor(application, homebrew)
    private var sessionNetworkMonitor: SessionNetworkMonitor? = null
    private var networkReconnectJob: Job? = null
    private val dmrSession = DmrDirectSession(homebrew)
    private val dmrRecords = DmrRecordTracker()
    private val dmrSlot1RxRecords = DmrRecordTracker()
    private val dmrSlot2RxRecords = DmrRecordTracker()
    private val dmrActiveCalls = java.util.concurrent.ConcurrentHashMap<Int, DmrActiveCall>()
    private val dmrLifecycle = DmrAudioLifecycleState()
    @Volatile private var fmoAprs: AprsClient? = null
    @Volatile private var fmoMqtt: MqttClient? = null
    @Volatile private var fmoVoice: FmoVoiceSession? = null
    private val fmoMqttLock = Any()
    private var fmoConnectJob: Job? = null
    @Volatile private var fmoManualDisconnect = false
    private val fmoRecords = DmrRecordTracker()
    private val fmoQso = FmoQsoConfirmationStore()
    @Volatile private var fmoRecordSpeaker = ""
    @Volatile private var fmoRxFrames = 0uL
    private var fmoRxTimeout: Job? = null
    @Volatile private var fmoBeaconSender: FmoBeaconSender? = null
    private var fmoServerSwitchJob: Job? = null
    private var nrlKnobSwitchJob: Job? = null
    private var nrlKnobRollbackGroup: PttGroup? = null
    private var lastAprsPersistMs = 0L
    private val fmoServerDirectory = FmoServerDirectory()
    private val fmoDirectoryStore = FmoServerDirectoryStore(application, viewModelScope)
    private val fmoUserDirectory = FmoUserDirectory()
    private val peerPersistLock = Any()
    private val lastPersistedPeerSeen = HashMap<String, Long>()
    private val pendingDirtyPeers = LinkedHashMap<String, LocationPeer>()
    private val pendingDirtyFmoUsers = LinkedHashMap<String, FmoDiscoveredUser>()
    @Volatile private var lastDistanceFilterOrigin: AprsCoordinate? = null
    private val fmoProbeCoordinator = FmoServerProbeCoordinator(
        identityProvider = { (application as NrlApplication).fmoCertificateStore.validateIdentity(System.currentTimeMillis() / 1000) },
        certificateFingerprintProvider = { runCatching { (application as NrlApplication).fmoCertificateStore.load(FmoCertificateSlot.USER) }.getOrDefault(ByteArray(0)) },
        configurationFactory = { server, identity ->
            val store = (application as NrlApplication).fmoCertificateStore
            val serverIdentity = FmoServerIdentity(
                server.callsign,
                server.uid ?: 0u,
                server.host,
                server.port.toULong(),
                server.fingerprint ?: ByteArray(0),
            )
            MqttConfiguration(
                host = server.host,
                port = server.port,
                identity = identity,
                serverCallsign = server.callsign,
                credentials = { role ->
                    val password = FmoProtocol.mqttPassword(
                        store.load(FmoCertificateSlot.USER),
                        store.load(FmoCertificateSlot.INTERMEDIATE),
                        FmoBase64Url.encode(store.load(FmoCertificateSlot.DEVICE_KEY)),
                        serverIdentity,
                        role,
                        (System.currentTimeMillis() / 1000).toULong(),
                    )
                    MqttCredentials(identity.callsign, password)
                },
            )
        },
    )
    private val nrlAprs = NrlAprsBeaconClient()
    private var nrlAprsAutoJob: Job? = null
    private val localDiscovery = NrlLocalDiscovery(application)
    private val yaesu = YaesuController(sendRadioText = { text -> nrlSession.sendText(text) })
    private val yaesuFavoriteStore = YaesuFavoriteStore(application)
    private var yaesuSavedCodec: AudioCodec? = null
    private val rigStore = RigStore(application)
    private val rigManager = RigManager(
        initialConfig = rigStore.load(),
        sendCom = { payload -> nrlSession.sendCom(payload) },
        yaesu = yaesu,
        onPersistConfig = { cfg -> rigStore.save(cfg) },
    )
    private val wearBridge = WearBridge(application)
    private var wearTxJob: Job? = null
    private val audio = PttAudioEngine(
        application,
        (application as NrlApplication).audioEngine,
        closeEngineOnClose = false,
        useMediaFocus = { (application as NrlApplication).audioRoutes.shouldUseMediaFocus() },
    ).apply {
        onTransmissionStateChanged = { transmitting ->
            runCatching { (application as NrlApplication).audioRoutes.setTransmitting(transmitting) }
            runCatching { bluetoothPtt.setAppTransmitting(transmitting) }
            if (_state.value.selectedNetwork == NetworkMode.NRL && _state.value.rigModeActive) {
                runCatching { rigManager.onVoiceTransmittingChanged(transmitting) }
            }
        }
        onPlaybackActivity = {
            runCatching { (application as NrlApplication).audioRoutes.notifyPlaybackActivity() }
        }
        onPlaybackStopped = {
            runCatching { (application as NrlApplication).audioRoutes.clearPlaybackActivity() }
        }
    }
    private val receiver = NrlAudioReceiver(
        sink = { samples, rate ->
            WearAudioBus.playback?.invoke(samples)
            idleRelease?.cancel()
            val current = _state.value
            val speaker = synchronized(nrlRxLock) { receiveSpeaker.ifEmpty { current.activeSpeaker.orEmpty() } }.ifEmpty { null }
            val generation = synchronized(nrlRxLock) { receiveGeneration }
            val nowMs = System.currentTimeMillis()
            if (current.currentGroup?.isConference == true && speaker != null) {
                conferenceAudio.onAudio(speaker, samples, nowMs)
            }
            if (speaker == null || current.speakerLevels.none { it.id == speaker && it.muted }) {
                audio.playNrl(samples, rate)
            }
            if (speaker != null && current.speechRecognition) {
                feedTranscription(samples, speaker, generation, rate)
            }
            if (nowMs - lastRxLevelUpdateMs >= 60L) {
                lastRxLevelUpdateMs = nowMs
                val level = pcmLevel(samples)
                update {
                    if (it.activeSpeaker == speaker && !it.isTransmitting) it.copy(audioLevel = level)
                    else it
                }
            }
        },
        onError = { error -> showError(error.message ?: "音频解码失败") },
    )
    private val recordPlayer = RecordPlayer(
        engine = (application as NrlApplication).audioEngine,
        onPreparePlayback = { audio.preparePlaybackFocus() },
    )
    private var recordStopHandle: PlaybackStopHandle? = null
    private var recordPlayJob: Job? = null
    private var backgroundKeepAlive: BackgroundKeepAlive? = null
    private var idleRelease: AudioIdleReleaseController? = null
    private var isAppInBackground = false
    private val backgroundCoordinator = NrlBackgroundCoordinator(viewModelScope, onTimeout = { stopAllConnections() })
    private val conferenceAudio = ConferenceAudioState()
    private val sfuMixer = MultipartyMixer(output = { samples, rate, _ -> runCatching { audio.playNrl(samples, rate) } })
    private val sfuReceiver = SfuAudioReceiver(sink = { speaker, samples -> sfuMixer.write(speaker, samples) })
    private val sfuRecords = SfuRecordTracker()
    private val g711 = G711Codec()
    private var oidcConfiguration: OidcConfiguration? = null
    private var oidcConfigurationHost = ""
    private val companionStore = SnapshotStore(application)
    private val companionSaveExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "companion-snapshot-io").apply { isDaemon = true }
    }
    private val companionGate = CompanionUpdateGate()
    private val companionToken = UUID.randomUUID().toString()
    private var companionGeneration = 0L
    private var systemPttJob: Job? = null
    private var systemPttGeneration = 0L
    private var isChannelSyncing = false
    private var channelSyncQueued = false
    private var lastPushKey = ""
    private val pushStore = SharedPreferencesPushRegistrationStore(application)
    private val sessionStore = PttSessionStore(application)
    private val pttKeyStore = PttKeyBindingStore(application)
    private val shortcutKeyStore = ShortcutKeyStore(application)
    @Volatile private var lastShortcutTriggerAtMs = 0L
    private val hyteraPdc = HyteraPdcController.getInstance(application).apply {
        onAudioRouteRefreshRequested = { restorePlaybackAfterTransmission() }
    }
    private val bluetoothPtt = BluetoothPttController.getInstance(application)
    @Volatile private var activeTxAutoRelease: com.nrlptt.pttapp.audio.BluetoothTxSilenceDetector? = null
    private val channelController = ChannelStateController(object : ChannelStateController.Delegate {
        override suspend fun stopTransmission() {
            if (_state.value.isTransmitting) finishTransmission()
        }
        override suspend fun leave(channel: ChannelDescriptor) { sessionStore.save(null) }
        override suspend fun join(channel: ChannelDescriptor) { sessionStore.save(channel) }
    }, viewModelScope)

    private val _state = MutableStateFlow(repositories.settings.loadFast().copy(
        isRestoring = true,
        pttKeyBinding = pttKeyStore.load(),
        shortcutKeyMap = shortcutKeyStore.load(),
        softwarePttEnabled = pttKeyStore.isSoftwarePttEnabled(),
    ))
    val state = _state.asStateFlow()
    private val nrlRxLock = Any()
    @Volatile private var lastRxLevelUpdateMs = 0L
    @Volatile private var nrlPacerActive = true
    private var speakerTimeout: Job? = null
    private var receiveStartedAt: Long? = null
    private var receiveSpeaker = ""
    private var receiveCodec = "G.711"
    private var receivePacket: NrlPacket? = null
    private var receiveAudio = ByteArrayOutputStream()
    private var transmitStartedAt = 0L
    private var transmitCodec = "G.711"
    private var transmitAudio = ByteArrayOutputStream()
    private var transmitFrameCount = 0
    private val transcriptionMutex = Mutex()
    private val playbackRestoreMutex = Mutex()
    private var liveTranscription: LiveTranscriptionSession? = null
    private var receiveRecordId = ""
    private var receiveGeneration = 0L
    private val nrlPacerThread = Thread({
        runCatching {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
        }
        val frameNs = 20_000_000L
        var nextTickNs = System.nanoTime()
        var lastDowngradeCheckMs = System.currentTimeMillis()
        while (nrlPacerActive && !isShutdown) {
            val nowNs = System.nanoTime()
            val waitNs = nextTickNs - nowNs
            if (waitNs > 1_000_000L) {
                java.util.concurrent.locks.LockSupport.parkNanos(waitNs)
                continue
            }
            if (nowNs - nextTickNs > 120_000_000L) {
                nextTickNs = nowNs + frameNs
            } else {
                nextTickNs += frameNs
            }
            val isSfu = _state.value.currentGroup?.isSfu == true
            runCatching {
                if (isSfu) {
                    sfuReceiver.tick(System.currentTimeMillis())
                    finishSfuRecords()
                } else {
                    val bufferedBefore = audio.bufferedMs(com.nrlptt.pttapp.audio.AudioSource.NRL)
                    if (bufferedBefore <= 220) {
                        val produced = receiver.tick()
                        if (produced != null) {
                            var extraPulls = 0
                            while (
                                extraPulls < 2 &&
                                audio.bufferedMs(com.nrlptt.pttapp.audio.AudioSource.NRL) < 35 &&
                                receiver.bufferedPackets() > 0
                            ) {
                                if (receiver.tick() == null) break
                                extraPulls++
                            }
                        }
                    }
                }
            }.onFailure { android.util.Log.e("NRL", "Audio receiver tick failed", it) }

            val nowMs = System.currentTimeMillis()
            if (nowMs - lastDowngradeCheckMs >= 1_000L) {
                lastDowngradeCheckMs = nowMs
                audio.checkAdaptiveDowngrade(nowMs)
            }
            if (!isSfu && _state.value.activeSpeaker == null && receiver.bufferedPackets() == 0) {
                java.util.concurrent.locks.LockSupport.parkNanos(40_000_000L)
                nextTickNs = System.nanoTime()
            }
        }
    }, "nrl-audio-pacer").apply {
        isDaemon = true
        priority = Thread.MAX_PRIORITY
    }
    @Volatile private var pttToken: NrlTxToken? = null
    @Volatile private var suppressMonitorAudioUntilMs = 0L
    private var pttRequestGeneration = 0L
    private var tailJob: Job? = null
    private var connectionJob: Job? = null
    private var roomSyncJob: Job? = null
    private var roomSyncGeneration = 0L
    private val releaseUpdater = GitHubReleaseUpdater()
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private val connectionMutex = Mutex()
    private var receiveTranscriptFinal = ""

    init {
        viewModelScope.launch(Dispatchers.IO) {
            fmoProbeCoordinator.states.collect { states ->
                val mapped = states.mapValues { (_, probe) ->
                    when (probe) {
                        FmoProbeState.Unknown -> FmoServerProbeStatus("unknown")
                        FmoProbeState.Probing -> FmoServerProbeStatus("probing")
                        FmoProbeState.Connectable -> FmoServerProbeStatus("connectable")
                        is FmoProbeState.Untrusted -> FmoServerProbeStatus("untrusted", probe.reason)
                        is FmoProbeState.Unavailable -> FmoServerProbeStatus("unavailable", probe.reason)
                    }
                }
                update { it.copy(fmoServerProbeStates = mapped) }
                attemptFmoAutoConnect(probeStatesOverride = mapped)
            }
        }
        dmrSession.onSlotPcm = { slot, samples ->
            runCatching {
                WearAudioBus.playback?.invoke(samples)
                audio.playDmr(samples, slot)
                (if (slot == 1) dmrSlot1RxRecords else dmrSlot2RxRecords).append(samples)
                val level = pcmLevel(samples)
                if (level > 0f) update { it.copy(audioLevel = level) }
            }.onFailure { android.util.Log.w("NRL", "DMR onSlotPcm failed", it) }
        }
        dmrSession.onRxStart = { source, slot, talkgroup ->
            runCatching {
                val tracker = if (slot == 1) dmrSlot1RxRecords else dmrSlot2RxRecords
                saveDmrRecord(
                    tracker.start(
                        source,
                        slot,
                        talkgroup,
                        isSelf = false,
                        recordAudio = _state.value.isRecordingEnabled(NetworkMode.DMR),
                    ),
                )
                val radioId = (getApplication<Application>() as NrlApplication).radioIds.record(source.toInt())
                val resolved = DmrIdentityResolver.resolve("", radioId).callsign
                val speaker = if (resolved.isNotBlank()) "$resolved ($source)" else "DMR $source"
                dmrActiveCalls[slot] = DmrActiveCall(
                    slot = slot,
                    talkgroupId = talkgroup.toInt().coerceAtLeast(0),
                    speaker = speaker,
                )
                val callsSnapshot = dmrActiveCalls.toMap()
                val label = formatDmrActiveSpeaker(callsSnapshot)
                update {
                    val syncedConnected = it.selectedNetwork == NetworkMode.DMR &&
                        homebrew.state.value == HomebrewConnectionState.CONNECTED
                    it.copy(
                        activeSpeaker = label,
                        dmrActiveCalls = callsSnapshot,
                        audioLevel = 0.2f,
                        connectionStatus = if (syncedConnected) ConnectionStatus.CONNECTED else it.connectionStatus,
                        statusMessage = if (syncedConnected || it.connectionStatus == ConnectionStatus.CONNECTED) "" else it.statusMessage,
                    )
                }
            }.onFailure { android.util.Log.w("NRL", "DMR onRxStart failed", it) }
        }
        dmrSession.onSlotRxEnd = { slot ->
            runCatching {
                val tracker = if (slot == 1) dmrSlot1RxRecords else dmrSlot2RxRecords
                saveDmrRecord(tracker.finish())
                dmrActiveCalls.remove(slot)
                val callsSnapshot = dmrActiveCalls.toMap()
                val remaining = formatDmrActiveSpeaker(callsSnapshot)
                update {
                    it.copy(
                        activeSpeaker = remaining,
                        dmrActiveCalls = callsSnapshot,
                        audioLevel = if (remaining == null) 0f else it.audioLevel,
                    )
                }
            }
        }
        val initial = _state.value
        audio.microphoneGain = initial.microphoneVolume
        viewModelScope.launch {
            yaesu.state.collect { radio -> update { it.copy(yaesu = radio) } }
        }
        viewModelScope.launch {
            rigManager.state.collect { rigState -> update { it.copy(rig = rigState) } }
        }
        viewModelScope.launch {
            rigManager.config.collect { cfg -> update { it.copy(rigConfig = cfg) } }
        }
        viewModelScope.launch {
            WearAudioBus.commands.collect { start ->
                runCatching {
                    if (start) startWearTransmission() else {
                        wearTxJob?.cancel()
                        if (_state.value.isTransmitting) finishTransmission()
                    }
                }.onFailure { android.util.Log.w("NRL", "Wear command handling failed", it) }
            }
        }
        viewModelScope.launch {
            CompanionActionBus.actions.collect { action ->
                runCatching {
                    when (action) {
                        CompanionAction.Talk -> dispatch(AppAction.PttDown)
                        CompanionAction.Stop -> dispatch(AppAction.PttUp)
                        is CompanionAction.Join -> _state.value.groups.firstOrNull { it.id.toString() == action.destination || it.name == action.destination }?.let { dispatch(AppAction.JoinGroup(it)) }
                    }
                }.onFailure { android.util.Log.w("NRL", "Companion action failed", it) }
            }
        }
        viewModelScope.launch {
            PttKeyBindingBus.bindings.collect { binding ->
                runCatching { dispatch(AppAction.CapturePttKey(binding)) }
            }
        }
        viewModelScope.launch {
            SystemPttBus.actions.collect { action ->
                runCatching { handleSystemPttRequest(action) }
                    .onFailure { android.util.Log.w("NRL", "System PTT request failed", it) }
            }
        }
        viewModelScope.launch {
            SystemChannelBus.steps.collect { delta ->
                runCatching { handleSystemChannelStep(delta) }
                    .onFailure { android.util.Log.w("NRL", "System channel step failed", it) }
            }
        }
        viewModelScope.launch {
            SystemShortcutBus.triggers.collect { trigger ->
                runCatching { handleSystemShortcutTrigger(trigger) }
                    .onFailure { android.util.Log.w("NRL", "System shortcut trigger failed", it) }
            }
        }
        viewModelScope.launch {
            FcmTokenBus.tokens.collect { token -> syncPushRegistration(token) }
        }
        viewModelScope.launch {
            localDiscovery.discovered.collect { devices -> update { it.copy(localDevices = devices) } }
        }
        viewModelScope.launch {
            udp.connected.collect { connected ->
                if (_state.value.selectedNetwork == NetworkMode.NRL) {
                    update {
                        when {
                            connected -> it.copy(connectionStatus = ConnectionStatus.CONNECTED, statusMessage = "")
                            it.connectionStatus == ConnectionStatus.CONNECTED -> it.copy(connectionStatus = ConnectionStatus.CONNECTING, statusMessage = "重连中")
                            else -> it
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            homebrew.state.collect { status ->
                val mapped = status.toConnectionStatus()
                if (_state.value.selectedNetwork == NetworkMode.DMR) {
                    if (status != HomebrewConnectionState.CONNECTED) {
                        dmrLifecycle.stopPtt()
                        audio.stopTransmission()
                        saveDmrRecord(dmrRecords.finish())
                        dmrActiveCalls.clear()
                        update { it.copy(isTransmitting = false, activeSpeaker = null, dmrActiveCalls = emptyMap(), audioLevel = 0f) }
                    }
                    val statusText = when (status) {
                        HomebrewConnectionState.RECONNECTING -> "重连中"
                        else -> ""
                    }
                    update {
                        it.copy(
                            connectionStatus = mapped,
                            statusMessage = statusText,
                            errorMessage = if (status == HomebrewConnectionState.ERROR) homebrew.lastError.value else it.errorMessage,
                        )
                    }
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            udp.packets.collect { packet ->
                runCatching { handlePacket(packet) }
                    .onFailure { android.util.Log.e("NRL", "handlePacket failed", it) }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(1000)
                if (monitorDelegate.isInitialized()) {
                    monitorTracker.update(monitor.state.value.rooms.values.toList(), System.currentTimeMillis())
                }
                conferenceAudio.prune(System.currentTimeMillis())
                val activeIds = monitorTracker.slots().map { it.roomId }
                if (_state.value.activeRoomIds != activeIds) update { it.copy(activeRoomIds = activeIds) }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(50)
                if (_state.value.currentGroup?.isConference == true) {
                    val speakers = conferenceAudio.speakers().map { SpeakerLevel(it.id, it.level, it.speaking, it.muted) }
                    update { it.copy(speakerLevels = speakers) }
                } else if (_state.value.currentGroup?.isSfu == true) {
                    val speakers = sfuReceiver.speakers(System.currentTimeMillis()).map { SpeakerLevel(it.id, it.level, it.speaking, it.muted) }
                    update { it.copy(speakerLevels = speakers) }
                }
            }
        }
        nrlPacerThread.start()
        // Hydrate Room, Keystore secrets, audio routing, OkHttp monitors, and FMO identity off the main thread
        // so the first Compose UI frame renders immediately without a blank white screen.
        viewModelScope.launch(Dispatchers.IO) {
            val app = application as NrlApplication
            val secrets = runCatching { repositories.settings.loadSecrets(initial.selectedServer.udpHost) }.getOrNull()
            val storedToken = secrets?.token
            val validToken = storedToken?.takeUnless(NrlAccessToken::isExpired)
            if (storedToken != null && validToken == null) {
                repositories.settings.saveToken(initial.selectedServer.udpHost, null)
            }
            val records = repositories.history.loadRecords()
            val messages = repositories.history.loadMessages()
            val tailTones = repositories.tones.load()
            val customServers = repositories.customServers.load()
            val hasAcceptedLegal = runCatching { repositories.authStorage.isConsentAccepted() }.getOrDefault(false)
            val locSettings = runCatching { repositories.locationSettings.load() }.getOrDefault(initial.locationSettings)
            val aprsSettings = runCatching { repositories.locationSettings.loadNrlAprs() }.getOrDefault(initial.nrlAprsSettings)
            val yaesuFavorites = runCatching { yaesuFavoriteStore.load() }.getOrDefault(emptyList())
            val persistedFmoServers = runCatching { fmoServerDirectory.load(fmoDirectoryStore.load()) }.getOrDefault(emptyList())
            val uiPersistedFmo = persistedFmoServers.map { it.toUiModel() }
            val lastConnectedFmoServerId = repositories.settings.lastConnectedFmoServerId()
            fmoUserDirectory.updateMaxCount(locSettings.maxDevicesPerType)

            val stillSameStartupServer = _state.value.selectedServer.id == initial.selectedServer.id && !_state.value.isLoggingIn
            if (stillSameStartupServer && validToken != null) {
                api.restoreToken(validToken)
            }
            update { state ->
                val sameServer = state.selectedServer.id == initial.selectedServer.id && !state.isLoggingIn
                val mergedDmr = if (secrets != null && state.dmr.password == "mmdvm") {
                    state.dmr.copy(password = secrets.dmrPassword)
                } else state.dmr
                val mergedSavedPassword = if (sameServer && state.savedPassword.isEmpty() && secrets != null) {
                    secrets.savedPassword
                } else state.savedPassword
                val mergedLoggedIn = if (sameServer && validToken != null && !state.isGuestMode) true else state.isLoggedIn
                val selectedFmo = FmoAutoConnectPolicy.selectDisplayServer(
                    servers = uiPersistedFmo,
                    current = state.fmoServer,
                    lastConnectedServerId = lastConnectedFmoServerId,
                    probeStates = state.fmoServerProbeStates,
                    preferCurrentOverLastConnected = false,
                )
                state.copy(
                    records = (records + state.records).distinctBy { it.id },
                    messages = (messages + state.messages).distinctBy { it.id },
                    tailTones = if (state.tailTones.isEmpty()) tailTones else state.tailTones,
                    servers = (state.servers + customServers).distinctBy { it.id },
                    hasAcceptedLegal = state.hasAcceptedLegal || hasAcceptedLegal,
                    dmr = mergedDmr,
                    savedPassword = mergedSavedPassword,
                    isLoggedIn = mergedLoggedIn,
                    locationSettings = locSettings,
                    locationSharing = locSettings.sharingEnabled,
                    nrlAprsSettings = aprsSettings,
                    yaesuFavorites = yaesuFavorites,
                    fmoServers = if (uiPersistedFmo.isNotEmpty()) uiPersistedFmo else state.fmoServers,
                    fmoServer = selectedFmo,
                    isRestoring = false,
                )
            }

            if (isShutdown) return@launch
            runCatching {
                val savedBinding = pttKeyStore.load()
                syncAvrcpStandbyMode(binding = savedBinding, learning = false)
                app.audioRoutes.ensureApplied()
                hyteraPdc.start()
                bluetoothPtt.start()
                bluetoothPtt.onBindingChanged(savedBinding)
            }
            val fcmToken = runCatching { FcmTokenStore(application).token }.getOrDefault("")
            if (fcmToken.isNotBlank()) syncPushRegistration(fcmToken)

            val callsMonitor = monitor
            viewModelScope.launch {
                callsMonitor.audio.collect { samples ->
                    val current = _state.value
                    if (current.selectedNetwork != NetworkMode.NRL) return@collect
                    if (current.selectedTab != AppTab.CONNECTIONS) return@collect
                    if (current.isTransmitting || pttToken != null || audio.isTransmitting) return@collect
                    if (System.currentTimeMillis() < suppressMonitorAudioUntilMs) return@collect
                    if (current.activeSpeaker != null) return@collect
                    val monitorState = callsMonitor.state.value
                    val selfSpeakingInMonitor = monitorState.rooms.values.any { room ->
                        room.roomKey in monitorState.subscriptions &&
                            room.active &&
                            (
                                (room.callsign.equals(current.callsign, true) && room.ssid == current.ssid) ||
                                    room.speakers.any { it.callsign.equals(current.callsign, true) && it.ssid == current.ssid }
                            )
                    }
                    if (selfSpeakingInMonitor) return@collect
                    runCatching { audio.playNrl(samples, 8000) }
                }
            }
            viewModelScope.launch {
                callsMonitor.state.collect { monitorState ->
                    val current = _state.value
                    if (current.selectedNetwork == NetworkMode.NRL && current.selectedTab != AppTab.CONNECTIONS && monitorState.subscriptions.isNotEmpty()) {
                        // Never keep monitor audio subscriptions outside the Connections tab.
                        callsMonitor.setSubscriptions(emptyList())
                    }
                    monitorTracker.update(monitorState.rooms.values.toList(), System.currentTimeMillis())
                    update { state -> mergeMonitorState(state, monitorState) }
                }
            }

            val radioIds = app.radioIds
            update { it.copy(radioIdSourceUrl = radioIds.sourceURLString) }
            viewModelScope.launch {
                radioIds.status.collect { status ->
                    update {
                        it.copy(
                            radioIdLastUpdated = status.lastUpdated,
                            radioIdRecordCount = status.recordCount,
                            isUpdatingRadioId = status.isUpdating,
                            radioIdLastError = status.lastError,
                            radioIdSourceUrl = radioIds.sourceURLString,
                        )
                    }
                }
            }

            refreshServers()
            refreshOidcConfiguration()
            val mac = runCatching { app.fmoActivationClient.deviceMacHex() }.getOrDefault("")
            if (mac.isNotEmpty()) {
                update { if (it.deviceMac == mac) it else it.copy(deviceMac = mac) }
            }

            if (_state.value.isLoggedIn) {
                val startupServer = _state.value.selectedServer
                viewModelScope.launch {
                    runCatching { api.userInfo(startupServer) }
                        .onSuccess { user ->
                            if (_state.value.selectedServer.id == startupServer.id && _state.value.isLoggedIn) {
                                val prevCallsign = _state.value.callsign
                                val resolvedCallsign = user.optString("callsign").ifBlank { prevCallsign }
                                update {
                                    it.copy(
                                        isAdmin = isAdminUser(user),
                                        callsign = resolvedCallsign,
                                        dmrIdentity = user.optString("dmrid").ifBlank { it.dmrIdentity },
                                        mdcIdentity = user.optString("mdcid").ifBlank { it.mdcIdentity },
                                    )
                                }
                                repositories.settings.save(_state.value)
                                syncCurrentDeviceRoom()
                                if (!resolvedCallsign.equals(prevCallsign, ignoreCase = true) && _state.value.selectedNetwork == NetworkMode.NRL) {
                                    connectCurrentNetwork()
                                }
                            }
                        }
                        .onFailure { err ->
                            if (err is NrlApiException && err.authenticationFailed && _state.value.selectedServer.id == startupServer.id) {
                                api.clearToken()
                                repositories.settings.saveToken(startupServer.udpHost, null)
                                update {
                                    it.copy(
                                        isLoggedIn = false,
                                        isAdmin = false,
                                        savedLoginHosts = it.savedLoginHosts - startupServer.udpHost.trim().lowercase(),
                                    )
                                }
                            }
                        }
                }
                refreshGroups()
                loadMyDevices()
            } else if (_state.value.isGuestMode && _state.value.selectedNetwork == NetworkMode.NRL) {
                syncCurrentDeviceRoom()
            }

            if (_state.value.selectedNetwork == NetworkMode.NRL &&
                (validToken != null || NrlRestorePolicy.shouldRestore(repositories.settings.shouldRestoreConnection(), _state.value.isGuestMode, false))
            ) {
                connectCurrentNetwork()
            } else if (_state.value.selectedNetwork == NetworkMode.FMO) {
                connectFmo()
            }

            runCatching { syncFmoState() }
            runCatching { refreshFmoIdentity() }
            if (persistedFmoServers.isNotEmpty()) {
                runCatching { fmoProbeCoordinator.reconcile(persistedFmoServers) }
            }
            runCatching {
                val nowMs = System.currentTimeMillis()
                val maxPerType = locSettings.maxDevicesPerType
                repositories.location.pruneExpired(nowMs, maxPerNetwork = maxPerType)
                val unified = repositories.location.loadUnified()
                val hydratedFmoUsers = fmoUserDirectory.load(unified.fmoUsers, nowMs)
                val tracks = repositories.location.loadTracks()
                synchronized(peerPersistLock) {
                    unified.mapPeers.forEach { lastPersistedPeerSeen[it.id] = it.lastSeen }
                    hydratedFmoUsers.forEach { lastPersistedPeerSeen["FMO:${it.key}"] = maxOf(lastPersistedPeerSeen["FMO:${it.key}"] ?: 0L, it.lastSeen) }
                }
                val mapPeers = applyPerNetworkPeerCap(unified.mapPeers, maxPerType)
                update { state ->
                    val mergedById = LinkedHashMap<String, LocationPeer>(mapPeers.size + state.peers.size)
                    mapPeers.forEach { mergedById[it.id] = it }
                    state.peers.forEach { mergedById[it.id] = it }
                    state.copy(
                        peers = mergedById.values.toList(),
                        tracks = tracks,
                        fmoUsers = if (hydratedFmoUsers.isNotEmpty()) hydratedFmoUsers.map { it.toUiModel() } else state.fmoUsers,
                    )
                }
            }.onFailure { android.util.Log.w("NRL", "Failed to load persisted unified APRS/FMO peers", it) }

            if (!isShutdown) {
                sessionNetworkMonitor = SessionNetworkMonitor(application, ::onSessionNetworkChange)
                scheduleAutoUpdateCheck()
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(60_000)
                runCatching {
                    val nowMs = System.currentTimeMillis()
                    val maxPerType = _state.value.locationSettings.maxDevicesPerType
                    if (fmoServerDirectory.pruneExpired(nowMs)) {
                        val remaining = fmoServerDirectory.snapshot()
                        fmoDirectoryStore.saveNow(remaining)
                        syncFmoServerDirectory()
                        fmoProbeCoordinator.reconcile(remaining)
                    }
                    if (fmoUserDirectory.pruneExpired(nowMs)) {
                        val remainingUsers = fmoUserDirectory.snapshot()
                        update { state -> state.copy(fmoUsers = remainingUsers.map { it.toUiModel() }) }
                    }
                    repositories.location.pruneExpired(nowMs, maxPerNetwork = maxPerType)
                    val peerCutoff = nowMs - com.nrlptt.pttapp.location.LocationRepository.DEFAULT_PEER_TTL_MS
                    val fmoCutoff = nowMs - FmoUserDirectory.DEFAULT_RETENTION_MS
                    val currentPeers = _state.value.peers
                    val hasExpired = currentPeers.any { peer ->
                        !peer.favorite && peer.id != "self" && peer.lastSeen > 0L &&
                            peer.lastSeen < (if (peer.networkLabel.equals("FMO", true)) fmoCutoff else peerCutoff)
                    }
                    if (hasExpired) {
                        update { state ->
                            val kept = state.peers.filter { peer ->
                                peer.favorite || peer.id == "self" || peer.lastSeen == 0L ||
                                    peer.lastSeen >= (if (peer.networkLabel.equals("FMO", true)) fmoCutoff else peerCutoff)
                            }
                            state.copy(peers = applyPerNetworkPeerCap(kept, maxPerType))
                        }
                    }
                }.onFailure { android.util.Log.w("NRL", "Periodic prune loop failed", it) }
            }
        }
    }

    private fun onSessionNetworkChange(available: Boolean) {
        viewModelScope.launch {
            if (isShutdown) return@launch
            val current = _state.value
            if (current.selectedNetwork == NetworkMode.DMR || current.connectionStatus == ConnectionStatus.DISCONNECTED) return@launch
            companionGeneration++
            if (current.isTransmitting) finishTransmission()
            update { it.copy(connectionStatus = if (available) ConnectionStatus.CONNECTING else ConnectionStatus.ERROR,
                statusMessage = if (available) "网络已切换，正在恢复" else "网络连接已断开，等待恢复") }
            networkReconnectJob?.cancel()
            if (!available) return@launch
            networkReconnectJob = viewModelScope.launch {
                delay(400)
                when (_state.value.selectedNetwork) {
                    NetworkMode.NRL -> {
                        nrlSession.disconnect()
                        monitor.disconnect()
                        connectCurrentNetwork()
                    }
                    NetworkMode.FMO -> {
                        val activeMqtt = fmoMqtt
                        if (activeMqtt != null) {
                            activeMqtt.onNetworkChanged()
                        } else {
                            attemptFmoAutoConnect()
                        }
                        fmoAprs?.connect()
                    }
                    NetworkMode.DMR -> Unit
                }
            }
        }
    }

    fun dispatch(action: AppAction) {
        if (action is AppAction.SelectNetwork &&
            action.network == NetworkMode.NRL &&
            _state.value.selectedNetwork == NetworkMode.NRL &&
            _state.value.rigModeActive
        ) {
            update { it.copy(rigModeActive = false) }
            rigManager.detach()
            return
        }
        if (action is AppAction.SetRigMode && action.active && _state.value.selectedNetwork != NetworkMode.NRL) {
            fmoManualDisconnect = false
            stopAllConnections(clearRestoreFlag = false)
            _state.update { current ->
                AppStateReducer.selectNetwork(current, NetworkMode.NRL).copy(
                    rigModeActive = true,
                    selectedTab = AppTab.VOICE,
                )
            }
            repositories.settings.save(_state.value)
            connectCurrentNetwork()
            rigManager.attach()
            return
        }
        var previous = _state.value
        val reduced = _state.updateAndGet { current ->
            previous = current
            AppStateReducer.reduce(current, action)
        }
        if (sessionIdentity(previous) != sessionIdentity(reduced)) companionGeneration++
        repositories.settings.save(reduced)
        audio.microphoneGain = reduced.microphoneVolume
        when (action) {
            AppAction.StartPttKeyLearning -> {
                shortcutKeyStore.setLearningAction(null)
                pttKeyStore.setLearning(true)
                syncAvrcpStandbyMode(binding = reduced.pttKeyBinding, learning = true)
                bluetoothPtt.setLearning(true, ignoreMediaKeys = false)
            }
            AppAction.StartBluetoothDirectPttLearning -> {
                shortcutKeyStore.setLearningAction(null)
                pttKeyStore.setLearning(true)
                syncAvrcpStandbyMode(binding = reduced.pttKeyBinding, learning = false)
                bluetoothPtt.setLearning(true, ignoreMediaKeys = true)
            }
            AppAction.CancelPttKeyLearning -> {
                pttKeyStore.setLearning(false)
                syncAvrcpStandbyMode(binding = reduced.pttKeyBinding, learning = false)
                bluetoothPtt.setLearning(false)
            }
            is AppAction.CapturePttKey -> {
                pttKeyStore.save(action.binding)
                syncAvrcpStandbyMode(binding = action.binding, learning = false)
                bluetoothPtt.setLearning(false)
                bluetoothPtt.onBindingChanged(action.binding)
            }
            AppAction.ClearPttKeyBinding -> {
                pttKeyStore.clearBinding()
                val empty = com.nrlptt.pttapp.model.PttKeyBinding()
                syncAvrcpStandbyMode(binding = empty, learning = false)
                bluetoothPtt.setLearning(false)
                bluetoothPtt.onBindingChanged(empty)
            }
            is AppAction.StartShortcutKeyLearning -> {
                pttKeyStore.setLearning(false)
                syncAvrcpStandbyMode(binding = reduced.pttKeyBinding, learning = false)
                bluetoothPtt.setLearning(false)
                shortcutKeyStore.setLearningAction(action.action)
            }
            AppAction.CancelShortcutKeyLearning -> {
                shortcutKeyStore.setLearningAction(null)
            }
            is AppAction.BindShortcutKey -> {
                shortcutKeyStore.save(reduced.shortcutKeyMap)
            }
            is AppAction.ClearShortcutKey -> {
                shortcutKeyStore.save(reduced.shortcutKeyMap)
            }
            AppAction.ClearAllShortcutKeys -> {
                shortcutKeyStore.clearAll()
            }
            is AppAction.SetPlaybackMuted -> {
                audio.playbackMuted = action.muted
            }
            is AppAction.SetSoftwarePttEnabled -> pttKeyStore.setSoftwarePttEnabled(action.enabled)
            is AppAction.SelectTab -> {
                if (action.tab == AppTab.CONNECTIONS) {
                    if (reduced.selectedNetwork == NetworkMode.NRL &&
                        (reduced.isLoggedIn || reduced.isGuestMode) &&
                        monitor.state.value.connection == com.nrlptt.pttapp.network.CallsMonitorConnection.DISCONNECTED
                    ) {
                        monitor.connect(reduced.selectedServer.apiUrl, if (reduced.isGuestMode) null else api.token)
                    }
                } else if (monitorDelegate.isInitialized()) {
                    // Leaving Connections tab (e.g. entering Voice/Call tab): clear all room subscriptions.
                    monitor.setSubscriptions(emptyList())
                }
                if (action.tab == AppTab.LOCATION && fmoAprs == null) {
                    connectFmoAprsOnly()
                }
            }
            is AppAction.SelectNetwork -> {
                if (previous.rigModeActive) rigManager.detach()
                fmoManualDisconnect = false
                stopAllConnections(clearRestoreFlag = false)
                connectCurrentNetwork()
            }
            is AppAction.SelectServer -> selectServer()
            AppAction.Connect -> {
                if (reduced.selectedNetwork == NetworkMode.FMO) fmoManualDisconnect = false
                connectCurrentNetwork()
            }
            AppAction.Disconnect -> {
                if (reduced.selectedNetwork == NetworkMode.FMO) fmoManualDisconnect = true
                stopAllConnections()
            }
            is AppAction.GuestLogin -> {
                if (!reduced.hasAcceptedLegal) showError("请先同意用户协议和隐私政策")
                else {
                    api.restoreToken(null)
                    connectCurrentNetwork()
                    syncCurrentDeviceRoom()
                }
            }
            is AppAction.Login -> login(action.username, action.password, action.remember)
            is AppAction.LoginWithOidcCredentials -> loginWithOidcCredentials(action.username, action.password)
            is AppAction.LoginWithLongToken -> loginWithLongToken(action.token)
            is AppAction.LoginWithDeviceMac -> loginWithDeviceMac(action.hamIdUsername, action.hamIdPassword)
            AppAction.Logout -> {
                stopAllConnections()
                repositories.settings.clearCredentials(reduced.selectedServer.udpHost)
                api.clearToken()
                update { it.copy(savedPassword = "", savedLoginHosts = it.savedLoginHosts - reduced.selectedServer.udpHost.lowercase()) }
            }
            is AppAction.LogoutServer -> {
                val hostKey = action.server.udpHost.lowercase()
                repositories.settings.clearCredentials(action.server.udpHost)
                if (previous.selectedServer.id == action.server.id) {
                    stopAllConnections()
                    api.clearToken()
                    update { it.copy(savedPassword = "", savedLoginHosts = it.savedLoginHosts - hostKey) }
                } else {
                    update { it.copy(savedLoginHosts = it.savedLoginHosts - hostKey) }
                }
            }
            is AppAction.SetLegalConsent -> {
                getApplication<Application>().getSharedPreferences("auth", android.content.Context.MODE_PRIVATE)
                    .edit().putBoolean("consent", action.accepted).apply()
            }
            is AppAction.AddServer -> repositories.customServers.save(action.server)
            is AppAction.UpdateServer -> {
                if (action.originalId != action.server.id) repositories.customServers.delete(action.originalId)
                repositories.customServers.save(action.server)
                if (previous.selectedServer.id == action.originalId) selectServer()
            }
            is AppAction.DeleteServer -> {
                repositories.customServers.delete(action.id)
                if (previous.selectedServer.id == action.id) {
                    stopAllConnections()
                    api.clearToken()
                    refreshOidcConfiguration()
                }
            }
            AppAction.RefreshServers -> refreshServers()
            AppAction.RefreshGroups -> refreshGroups()
            AppAction.SendText -> {
                val message = reduced.messages.lastOrNull()
                if (message != null && previous.messages.size != reduced.messages.size && reduced.selectedNetwork == NetworkMode.NRL) {
                    backgroundCoordinator.activity()
                    idleRelease?.cancel()
                    nrlSession.sendText(message.text)
                }
                persistHistory()
            }
            AppAction.PttDown -> startTransmission()
            AppAction.PttUp -> finishTransmission()
            is AppAction.JoinGroup -> {
                nrlKnobSwitchJob?.cancel()
                nrlKnobSwitchJob = null
                nrlKnobRollbackGroup = null
                commitNrlGroupSwitch(
                    group = action.group,
                    isLoggedIn = reduced.isLoggedIn,
                    callsign = reduced.callsign,
                    ssid = reduced.ssid,
                    rollbackGroup = previous.currentGroup,
                )
                publishCompanionSnapshot()
            }
            AppAction.LeaveRoom -> stopAllConnections()
            is AppAction.ToggleSpeakerMute -> {
                val muted = reduced.speakerLevels.firstOrNull { it.id == action.speaker }?.muted ?: false
                conferenceAudio.setMuted(action.speaker, muted)
                sfuReceiver.setMuted(action.speaker, muted)
            }
            is AppAction.CreateGroup -> if (reduced.isAdmin) createGroup(action.name, action.type, action.note) else showError("需要管理员权限")
            is AppAction.UpdateGroup -> updateGroup(action.group, action.name, action.type, action.note)
            is AppAction.DeleteGroup -> deleteGroup(action.group)
            is AppAction.SetDeviceMute -> setDeviceMute(action.device, action.groupId, action.receive, action.muted)
            is AppAction.SendDeviceAt -> sendDeviceAt(action.device, action.command)
            is AppAction.UpdateDevice -> updateDevice(action)
            is AppAction.DeleteDevice -> deleteDevice(action.device)
            AppAction.RefreshLocalDevices -> localDiscovery.start()
            AppAction.RefreshMyDevices -> refreshMyDevices()
            AppAction.RefreshAllDevices -> refreshAllDevices()
            is AppAction.AddLocalDevice -> {
                runCatching { NrlLocalDevice(host = action.host, port = action.port, isManual = true) }.onSuccess { device ->
                    update { it.copy(localDevices = it.localDevices.filterNot { old -> old.id == device.id } + device) }
                }.onFailure { showError(it.message ?: "设备地址无效") }
            }
            is AppAction.SendLocalAt -> sendLocalAt(action.device, action.command)
            AppAction.RefreshAdmin -> refreshAdmin()
            is AppAction.AdminMutate -> adminMutate(action)
            is AppAction.UpdateProfile -> updateProfile(action)
            is AppAction.ChangeProfilePassword -> changeProfilePassword(action.oldPassword, action.newPassword)
            is AppAction.LoadGroupDetail -> loadGroupDevices(action.group.id)
            is AppAction.JoinDeviceToGroup -> changeDeviceGroup(action.device.callsign, action.device.ssid, action.group.id)
            is AppAction.ToggleMonitorRoom -> toggleMonitorRoom(action.group)
            is AppAction.SetDmrConfiguration -> {
                if (reduced.selectedNetwork == NetworkMode.DMR) {
                    val needsReconnect = previous.dmr.requiresReconnect(reduced.dmr)
                    if (reduced.dmr.isConfigured && (needsReconnect || previous.connectionStatus != ConnectionStatus.CONNECTED)) {
                        connectDmr(reduced.dmr)
                    } else {
                        dmrSession.configureSlots(
                            reduced.dmr.slot, reduced.dmr.slot1Talkgroup.toLong(), reduced.dmr.slot2Talkgroup.toLong(), reduced.dmr.dualSlotMonitor,
                        )
                    }
                }
            }
            is AppAction.SetDmrSlot, AppAction.ToggleDmrDualSlot, is AppAction.SetDmrTalkgroup, is AppAction.SetDmrFavorites -> {
                dmrSession.configureSlots(
                    reduced.dmr.slot, reduced.dmr.slot1Talkgroup.toLong(), reduced.dmr.slot2Talkgroup.toLong(), reduced.dmr.dualSlotMonitor,
                )
                publishCompanionSnapshot()
            }
            AppAction.UpdateRadioId -> viewModelScope.launch {
                (getApplication<Application>() as NrlApplication).radioIds.updateNow()
            }
            is AppAction.SetRadioIdSource -> {
                try {
                    val database = (getApplication<Application>() as NrlApplication).radioIds
                    database.setSourceURL(action.url)
                    update { it.copy(radioIdSourceUrl = database.sourceURLString) }
                } catch (error: Exception) { showError(error.message ?: "RadioID 地址无效") }
            }
            AppAction.ResetRadioIdSource -> {
                val database = (getApplication<Application>() as NrlApplication).radioIds
                database.resetSourceURL()
                update { it.copy(radioIdSourceUrl = database.sourceURLString) }
            }
            is AppAction.ImportRadioId -> importRadioId(action.uri)
            is AppAction.SelectFmoServer -> if (reduced.selectedNetwork == NetworkMode.FMO) {
                fmoManualDisconnect = false
                fmoServerSwitchJob?.cancel()
                fmoServerSwitchJob = viewModelScope.launch(Dispatchers.IO) {
                    delay(400)
                    if (_state.value.fmoServer.id == action.server.id) switchFmoMqtt(action.server)
                }
                publishCompanionSnapshot()
            }
            is AppAction.RetryFmoServerProbe -> viewModelScope.launch(Dispatchers.IO) {
                fmoServerDirectory.snapshot().firstOrNull { it.id == action.server.id }?.let {
                    fmoProbeCoordinator.retry(it)
                }
            }
            is AppAction.ToggleFmoFavorite -> {
                fmoServerDirectory.toggleFavorite(action.server.id)
                syncFmoServerDirectory()
                fmoDirectoryStore.saveNow(fmoServerDirectory.snapshot())
        flushDirtyPeersThrottled(force = true)
            }
            is AppAction.DeleteFmoServer -> viewModelScope.launch(Dispatchers.IO) {
                if (repositories.settings.lastConnectedFmoServerId() == action.server.id) {
                    repositories.settings.setLastConnectedFmoServerId("")
                }
                fmoServerDirectory.delete(action.server.id)
                syncFmoServerDirectory()
                val snapshot = fmoServerDirectory.snapshot()
                fmoDirectoryStore.saveNow(snapshot)
                fmoProbeCoordinator.reconcile(snapshot)
            }
            AppAction.RefreshFmoAprs -> connectFmo()
            AppAction.ToggleFmoMqtt -> viewModelScope.launch(Dispatchers.IO) {
                if (fmoMqtt != null) {
                    fmoManualDisconnect = true
                    disconnectFmoMqtt()
                } else {
                    fmoManualDisconnect = false
                    switchFmoMqtt(_state.value.fmoServer)
                }
            }
            is AppAction.FmoLogin -> viewModelScope.launch {
                val app = getApplication<Application>() as NrlApplication
                app.fmoActivationFlow.login(action.username, action.password)
                syncFmoState()
                refreshFmoIdentity()
            }
            AppAction.FmoLogout -> {
                (getApplication<Application>() as NrlApplication).fmoActivationFlow.logout()
                syncFmoState()
            }
            AppAction.FmoRequestCertificate -> viewModelScope.launch {
                val app = getApplication<Application>() as NrlApplication
                app.fmoActivationFlow.requestCertificate()
                syncFmoState()
                refreshFmoIdentity()
            }
            AppAction.FmoPresentLogin -> {
                (getApplication<Application>() as NrlApplication).fmoActivationFlow.presentLogin()
                syncFmoState()
            }
            AppAction.FmoDismissLogin -> {
                (getApplication<Application>() as NrlApplication).fmoActivationFlow.dismissLogin()
                syncFmoState()
            }
            is AppAction.ImportFmoCertificate -> importFmoCertificate(action.slot, action.uri)
            AppAction.DeleteFmoCertificates -> {
                runCatching { (getApplication<Application>() as NrlApplication).fmoCertificateStore.deleteAll() }
                    .onFailure { showError(it.message ?: "证书删除失败") }
                disconnectFmoMqtt()
                update { it.copy(fmoCallsign = "", fmoHasValidCertificate = false) }
                fmoProbeCoordinator.reconcile(fmoServerDirectory.snapshot())
            }
            is AppAction.SendFmoQso -> sendFmoQso(action)
            is AppAction.SendFmoBeacon -> sendFmoBeacon(action.configuration)
            is AppAction.AddTailTone -> repositories.tones.save(reduced.tailTones)
            is AppAction.DeleteTailTone -> {
                repositories.tones.save(reduced.tailTones)
                repositories.tones.deleteAudio(previous.tailTones.firstOrNull { it.id == action.clipId })
            }
            is AppAction.ImportTailTone -> importTailTone(action.uri)
            is AppAction.SaveRecordedTailTone -> saveRecordedTailTone(action.samples, action.name)
            is AppAction.PlayTailTone -> playTailTone(action.clip)
            is AppAction.ShareTailTone -> shareTailTone(action.clip)
            is AppAction.SendTailTone -> sendQuickTailTone(action.clip)
            is AppAction.PlayRecord -> playRecord(action.record)
            AppAction.StopRecordPlayback -> stopRecordPlayback()
            is AppAction.TranscribeRecord -> transcribeRecord(action.record)
            is AppAction.ReportRecord -> reportRecord(action.record, action.reason, action.details)
            is AppAction.SetSpeechRecognition -> if (!action.enabled) cancelLiveTranscription()
            AppAction.StartOidc -> startOidcLogin()
            is AppAction.CompleteOidcToken -> completeOidcToken(action.token)
            is AppAction.OidcError -> showError(action.message)
            is AppAction.DeleteRecord -> {
                if (previous.playingRecordId == action.id) stopRecordPlayback()
                persistHistory()
            }
            is AppAction.DeleteRecords -> {
                if (previous.playingRecordId in action.ids) stopRecordPlayback()
                persistHistory()
            }
            is AppAction.ClearHistory -> {
                if (previous.playingRecordId != null) stopRecordPlayback()
                persistHistory()
            }
            is AppAction.ToggleFavorite -> _state.value.peers.firstOrNull { it.id == action.peerId }?.let { peer ->
                viewModelScope.launch(Dispatchers.IO) { runCatching { repositories.location.savePeer(peer, fmoUserDirectory::resolve) } }
            }
            AppAction.OpenYaesu -> {
                yaesuSavedCodec = reduced.txCodec.takeIf { it != AudioCodec.OPUS }
                update { it.copy(txCodec = AudioCodec.OPUS) }
                yaesu.attach()
            }
            AppAction.CloseYaesu -> closeYaesu()
            is AppAction.YaesuCommand -> handleYaesuCommand(action)
            is AppAction.SetRigMode -> {
                if (action.active) rigManager.attach() else rigManager.detach()
            }
            is AppAction.SelectRigProfile -> rigManager.selectProfile(action.profileId)
            is AppAction.SelectRigSkin -> rigManager.selectSkin(action.skin)
            is AppAction.SetRigDemoMode -> rigManager.setDemoMode(action.enabled)
            is AppAction.UpdateRigConfig -> rigManager.updateConfig(action.config)
            is AppAction.RigCommand -> rigManager.dispatchCommand(action.operation, action.value, action.secondaryValue)
            AppAction.ClearRigSerialLog -> rigManager.clearSerialLog()
            AppAction.AddYaesuFavorite -> update {
                val freq = if (it.rigModeActive) it.rig.frequencyHz else it.yaesu.frequencyHz
                val mode = if (it.rigModeActive) it.rig.mode else it.yaesu.mode
                it.copy(yaesuFavorites = yaesuFavoriteStore.add(it.yaesuFavorites, freq, mode))
            }
            is AppAction.DeleteYaesuFavorite -> update { it.copy(yaesuFavorites = yaesuFavoriteStore.delete(it.yaesuFavorites, action.id)) }
            is AppAction.SelectYaesuFavorite -> {
                if (reduced.rigModeActive) {
                    rigManager.dispatchCommand("frequency", action.favorite.frequencyHz.toString())
                    rigManager.dispatchCommand("mode", action.favorite.mode)
                } else {
                    yaesu.setFrequency(action.favorite.frequencyHz)
                    yaesu.setMode(action.favorite.mode)
                }
            }
            is AppAction.SetLocationSettings -> {
                repositories.locationSettings.save(action.settings)
                applyLocationLimits(action.settings)
            }
            is AppAction.ClearTrack -> viewModelScope.launch(Dispatchers.IO) { runCatching { repositories.location.clearTrack(action.peerId) } }
            is AppAction.SetNrlAprsSettings -> {
                repositories.locationSettings.saveNrlAprs(action.settings)
                nrlAprsAutoJob?.cancel()
                if (action.settings.enabled) {
                    runCatching { nrlAprs.connect(action.settings) }.onFailure { showError(it.message ?: "APRS 配置无效") }
                    nrlAprsAutoJob = viewModelScope.launch(Dispatchers.IO) {
                        while (isActive) {
                            delay(15_000)
                            val current = _state.value.nrlAprsSettings
                            val elapsed = nrlAprs.lastSentAt?.let { System.currentTimeMillis() / 1000 - it } ?: Long.MAX_VALUE
                            if (current.enabled && elapsed >= maxOf(60, current.intervalSeconds)) {
                                runCatching { nrlAprs.sendNow() }.onSuccess { update { it.copy(nrlAprsLastSent = System.currentTimeMillis() / 1000) } }
                            }
                        }
                    }
                } else nrlAprs.disconnect()
            }
            AppAction.SendNrlAprsBeacon -> viewModelScope.launch(Dispatchers.IO) {
                runCatching { nrlAprs.sendNow() }.onSuccess { update { it.copy(nrlAprsLastSent = System.currentTimeMillis() / 1000) } }
                    .onFailure { showError(it.message ?: "APRS 信标发送失败") }
            }
            is AppAction.ToggleTrack -> Unit
            is AppAction.SetLocationSharing -> updateLocationSharing(reduced.locationSharing)
            is AppAction.CheckForUpdates -> checkForUpdates(manual = action.manual)
            is AppAction.SetAutoCheckUpdates -> {
                if (action.enabled && _state.value.appUpdate.availableRelease == null) {
                    scheduleAutoUpdateCheck(respectCooldown = false)
                }
            }
            AppAction.SkipAvailableUpdate -> {
                previous.appUpdate.availableRelease?.versionName?.takeIf { it.isNotBlank() }?.let { version ->
                    repositories.settings.setSkippedUpdateVersion(version)
                }
                cancelUpdateDownload()
            }
            AppAction.StartUpdateDownload -> startUpdateDownload()
            AppAction.CancelUpdateDownload -> cancelUpdateDownload()
            AppAction.InstallDownloadedUpdate -> installDownloadedUpdate()
            AppAction.OpenReleasePageInBrowser -> openReleasePageInBrowser()
            else -> Unit
        }
    }

    private fun currentAppVersionName(): String {
        val app = getApplication<Application>()
        return runCatching {
            app.packageManager.getPackageInfo(app.packageName, 0)?.versionName?.takeIf(String::isNotBlank)
        }.getOrNull() ?: "1.0.0"
    }

    private fun scheduleAutoUpdateCheck(respectCooldown: Boolean = true) {
        if (!_state.value.appUpdate.autoCheckEnabled) return
        val now = System.currentTimeMillis()
        if (respectCooldown) {
            val lastChecked = repositories.settings.lastUpdateCheckMs()
            if (lastChecked > 0L && now - lastChecked < AUTO_UPDATE_COOLDOWN_MS) return
        }
        viewModelScope.launch(Dispatchers.IO) {
            delay(2_500L)
            if (isShutdown || !_state.value.appUpdate.autoCheckEnabled) return@launch
            checkForUpdates(manual = false)
        }
    }

    private fun checkForUpdates(manual: Boolean) {
        if (_state.value.appUpdate.isChecking) return
        if (_state.value.appUpdate.isDownloading) {
            if (manual) update { it.copy(appUpdate = it.appUpdate.copy(showDialog = true)) }
            return
        }
        updateCheckJob?.cancel()
        update {
            it.copy(
                appUpdate = it.appUpdate.copy(
                    isChecking = true,
                    errorMessage = null,
                    statusMessage = if (manual) "正在检查 GitHub 新版本..." else it.appUpdate.statusMessage,
                ),
            )
        }
        updateCheckJob = viewModelScope.launch(Dispatchers.IO) {
            val currentVersion = currentAppVersionName()
            runCatching { releaseUpdater.fetchLatestRelease() }
                .onSuccess { release ->
                    repositories.settings.setLastUpdateCheckMs(System.currentTimeMillis())
                    if (release == null || !AppVersionComparator.isNewer(release.versionName, currentVersion)) {
                        update {
                            it.copy(
                                appUpdate = it.appUpdate.copy(
                                    isChecking = false,
                                    availableRelease = null,
                                    showDialog = false,
                                    downloadedApkPath = null,
                                    needsInstallPermission = false,
                                    errorMessage = null,
                                    statusMessage = if (manual) "当前已是最新版本 (v$currentVersion)" else null,
                                ),
                            )
                        }
                        return@onSuccess
                    }

                    val skipped = repositories.settings.skippedUpdateVersion()
                    if (!manual && skipped.equals(release.versionName, ignoreCase = true)) {
                        update { it.copy(appUpdate = it.appUpdate.copy(isChecking = false)) }
                        return@onSuccess
                    }
                    if (manual && skipped.equals(release.versionName, ignoreCase = true)) {
                        repositories.settings.setSkippedUpdateVersion("")
                    }

                    val previousPath = _state.value.appUpdate.downloadedApkPath
                        ?.takeIf { _state.value.appUpdate.availableRelease?.versionName == release.versionName }
                        ?.takeIf { java.io.File(it).isFile }

                    update {
                        it.copy(
                            appUpdate = it.appUpdate.copy(
                                isChecking = false,
                                availableRelease = release,
                                showDialog = true,
                                downloadedApkPath = previousPath,
                                needsInstallPermission = false,
                                errorMessage = null,
                                statusMessage = "发现新版本 v${release.versionName}",
                            ),
                        )
                    }
                }
                .onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    android.util.Log.w("NRL", "GitHub update check failed", error)
                    val message = error.message?.takeIf(String::isNotBlank) ?: "检查更新失败，请检查网络后重试"
                    update {
                        it.copy(
                            appUpdate = it.appUpdate.copy(
                                isChecking = false,
                                statusMessage = if (manual) message else it.appUpdate.statusMessage,
                                errorMessage = if (manual) message else null,
                            ),
                        )
                    }
                    if (manual) showError(message)
                }
        }
    }

    private fun startUpdateDownload() {
        val currentUpdate = _state.value.appUpdate
        val release = currentUpdate.availableRelease ?: return
        if (currentUpdate.isDownloading) return

        val cachedApk = currentUpdate.downloadedApkPath?.let { java.io.File(it) }?.takeIf { it.isFile && it.length() > 0L }
        if (cachedApk != null) {
            installDownloadedUpdate()
            return
        }

        if (release.apkDownloadUrl.isNullOrBlank()) {
            openReleasePageInBrowser()
            return
        }

        updateDownloadJob?.cancel()
        update {
            it.copy(
                appUpdate = it.appUpdate.copy(
                    isDownloading = true,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes,
                    errorMessage = null,
                    needsInstallPermission = false,
                    statusMessage = "正在下载安装包...",
                ),
            )
        }
        updateDownloadJob = viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                releaseUpdater.downloadApk(getApplication(), release) { downloaded, total ->
                    val progress = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    update {
                        it.copy(
                            appUpdate = it.appUpdate.copy(
                                isDownloading = true,
                                downloadProgress = progress,
                                downloadedBytes = downloaded,
                                totalBytes = total,
                            ),
                        )
                    }
                }
            }.onSuccess { apkFile ->
                update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            isDownloading = false,
                            downloadProgress = 1f,
                            downloadedApkPath = apkFile.absolutePath,
                            errorMessage = null,
                            statusMessage = "安装包已下载完成",
                        ),
                    )
                }
                installDownloadedUpdate()
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) {
                    update {
                        it.copy(
                            appUpdate = it.appUpdate.copy(
                                isDownloading = false,
                                downloadProgress = 0f,
                                downloadedBytes = 0L,
                                statusMessage = "已取消下载",
                            ),
                        )
                    }
                    return@onFailure
                }
                android.util.Log.w("NRL", "APK download failed", error)
                val message = error.message?.takeIf(String::isNotBlank) ?: "安装包下载失败，可点击浏览器手动下载"
                update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            isDownloading = false,
                            downloadProgress = 0f,
                            errorMessage = message,
                            statusMessage = message,
                        ),
                    )
                }
            }
        }
    }

    private fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        update {
            it.copy(
                appUpdate = it.appUpdate.copy(
                    isDownloading = false,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                ),
            )
        }
    }

    private fun installDownloadedUpdate() {
        val path = _state.value.appUpdate.downloadedApkPath ?: return
        val result = ApkInstaller.install(getApplication(), java.io.File(path))
        when (result) {
            InstallLaunchResult.LAUNCHED -> update {
                it.copy(
                    appUpdate = it.appUpdate.copy(
                        needsInstallPermission = false,
                        errorMessage = null,
                        statusMessage = "已打开系统安装器，请按提示完成更新",
                    ),
                )
            }
            InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION -> update {
                it.copy(
                    appUpdate = it.appUpdate.copy(
                        showDialog = true,
                        needsInstallPermission = true,
                        errorMessage = null,
                        statusMessage = "请先在系统设置中允许安装未知应用，返回后再点击「立即安装」",
                    ),
                )
            }
            InstallLaunchResult.FILE_MISSING -> update {
                it.copy(
                    appUpdate = it.appUpdate.copy(
                        downloadedApkPath = null,
                        needsInstallPermission = false,
                        errorMessage = "安装包已失效，请重新下载",
                    ),
                )
            }
            InstallLaunchResult.FAILED -> update {
                it.copy(
                    appUpdate = it.appUpdate.copy(
                        needsInstallPermission = false,
                        errorMessage = "无法拉起系统安装器，请点击浏览器手动下载安装",
                    ),
                )
            }
        }
    }

    private fun openReleasePageInBrowser() {
        val url = _state.value.appUpdate.availableRelease?.htmlUrl ?: GitHubReleaseUpdater.DEFAULT_RELEASES_URL
        if (!ApkInstaller.openUrl(getApplication(), url)) {
            showError("无法打开浏览器，请手动访问 GitHub Releases")
        }
    }

    private fun closeYaesu() {
        if (_state.value.yaesu.isTransmitting) yaesu.setManualPtt(false)
        yaesu.detach()
        yaesuSavedCodec?.let { codec -> update { it.copy(txCodec = codec) } }
        yaesuSavedCodec = null
    }

    private fun handleYaesuCommand(action: AppAction.YaesuCommand) {
        when (action.operation) {
            "frequency" -> yaesu.setFrequency(action.value.toLongOrNull() ?: return)
            "mode" -> yaesu.setMode(action.value)
            "param" -> yaesu.setParam(action.value, action.secondaryValue.toIntOrNull() ?: action.secondaryValue.toBooleanStrictOrNull() ?: action.secondaryValue)
            "getParam" -> yaesu.getParam(action.value)
            "ptt" -> {
                val on = action.value.toBoolean()
                yaesu.setManualPtt(on)
                if (on) startTransmission() else finishTransmission()
            }
            "cat" -> yaesu.sendRawCat(action.value)
            "tune" -> {
                val range = _state.value.yaesu.frequencyRange.let { if (it.first > 0 && it.first <= it.last) it else 30_000L..56_000_000L }
                val frequency = com.nrlptt.pttapp.yaesu.YaesuTuner.tune(_state.value.yaesu.frequencyHz, action.value, action.secondaryValue.toIntOrNull() ?: 0, range)
                yaesu.setFrequency(frequency)
            }
        }
    }

    private fun startOidcLogin() {
        if (!_state.value.hasAcceptedLegal) {
            update { it.copy(isLoggingIn = false) }
            showError("请先同意用户协议和隐私政策")
            return
        }
        update { it.copy(isLoggingIn = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val server = _state.value.selectedServer
                val configuration = oidcConfiguration?.takeIf { oidcConfigurationHost == server.apiUrl }
                    ?: queryOidcConfiguration(server).first
                if (configuration == null) {
                    update { it.copy(oidcEnabled = false, isLoggingIn = false) }
                    showError("当前服务器未启用 OIDC")
                    return@launch
                }
                (getApplication<Application>() as NrlApplication).oidc.begin(configuration, serverOrigin = server.apiUrl)
                update { it.copy(isLoggingIn = false) }
            } catch (error: Exception) {
                update { it.copy(isLoggingIn = false) }
                showError(error.message?.ifBlank { null } ?: "OIDC 登录失败")
            }
        }
    }

    private fun refreshOidcConfiguration() {
        val server = _state.value.selectedServer
        oidcConfiguration = null
        oidcConfigurationHost = server.apiUrl
        update {
            it.copy(
                oidcEnabled = false,
                oidcButtonName = "",
                oidcTokenLoginEnabled = false,
                oidcIssuer = "",
            )
        }
        viewModelScope.launch {
            val presentation = runCatching { queryOidcPresentation(server) }.getOrNull() ?: return@launch
            if (_state.value.selectedServer.apiUrl != server.apiUrl) return@launch
            oidcConfiguration = presentation.configuration
            oidcConfigurationHost = server.apiUrl
            update {
                it.copy(
                    oidcEnabled = presentation.enabled,
                    oidcButtonName = presentation.buttonName,
                    oidcTokenLoginEnabled = presentation.tokenLoginEnabled,
                    oidcIssuer = presentation.issuer,
                )
            }
        }
    }

    private suspend fun queryOidcPresentation(server: com.nrlptt.pttapp.model.ServerProfile): com.nrlptt.pttapp.auth.OidcServerPresentation {
        val response = CoreNrlApiClient(server.apiUrl).call(NrlOperation.OIDC_CONFIG)
        return OidcServerConfiguration.parse(response.json, server.apiUrl)
    }

    private suspend fun queryOidcConfiguration(server: com.nrlptt.pttapp.model.ServerProfile): Pair<OidcConfiguration?, String> {
        val presentation = queryOidcPresentation(server)
        return presentation.configuration to presentation.buttonName
    }

    private fun completeOidcToken(accessToken: String, loginLabel: String = "OIDC") {
        val trimmedToken = accessToken.trim()
        val server = _state.value.selectedServer
        if (!server.apiUrl.startsWith("http://") && !server.apiUrl.startsWith("https://")) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("服务器地址无效")
            return
        }
        if (trimmedToken.isEmpty()) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("$loginLabel 登录失败：未获取到访问令牌")
            return
        }
        update { it.copy(isLoggingIn = true, connectionStatus = ConnectionStatus.CONNECTING, errorMessage = null) }
        loginJob?.cancel()
        loginJob = viewModelScope.launch {
            try {
                authenticateAndApplyToken(server, trimmedToken)
            } catch (error: kotlinx.coroutines.CancellationException) {
                if (error is kotlinx.coroutines.TimeoutCancellationException) {
                    api.clearToken()
                    update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "") }
                    showError("$loginLabel 登录超时，请检查网络连接")
                } else {
                    update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
                    throw error
                }
            } catch (error: Exception) {
                api.clearToken()
                update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "") }
                showError(error.message?.ifBlank { null } ?: "$loginLabel 登录失败")
            }
        }
    }

    private suspend fun authenticateAndApplyToken(
        server: com.nrlptt.pttapp.model.ServerProfile,
        trimmedToken: String,
        expectedCallsign: String = "",
    ) {
        val host = server.udpHost
        val (user, groups, currentDevice) = kotlinx.coroutines.withTimeout(15_000L) {
            api.restoreToken(trimmedToken)
            val info = api.userInfo(server)
            val resolvedCallsign = info.optString("callsign").trim()
            if (expectedCallsign.isNotBlank() && resolvedCallsign.isNotBlank() &&
                !resolvedCallsign.equals(expectedCallsign, ignoreCase = true)
            ) {
                throw com.nrlptt.pttapp.network.NrlApiException(
                    "设备令牌所属呼号（$resolvedCallsign）与当前登录呼号（$expectedCallsign）不一致",
                    authenticationFailed = true,
                )
            }
            val list = runCatching { api.groups(server) }.getOrDefault(emptyList())
            val callsign = resolvedCallsign.ifBlank { _state.value.callsign }
            val dev = runCatching { api.device(server, callsign, com.nrlptt.pttapp.protocol.Nrl21Protocol.DEFAULT_SSID) }.getOrNull()
            Triple(info, list, dev)
        }
        repositories.settings.saveToken(host, trimmedToken)
        val resolvedUsername = user.optString("username").ifBlank { user.optString("callsign") }
        val savedGroup = _state.value.currentGroup
        val deviceGroup = currentDevice?.let { resolveGroupForId(server, it.groupId, groups) }
        update {
            it.copy(
                isLoggedIn = true,
                isGuestMode = false,
                isLoggingIn = false,
                username = resolvedUsername.ifBlank { it.username },
                isAdmin = isAdminUser(user),
                callsign = user.optString("callsign").ifBlank { it.callsign },
                ssid = com.nrlptt.pttapp.protocol.Nrl21Protocol.DEFAULT_SSID,
                dmrIdentity = user.optString("dmrid").ifBlank { it.dmrIdentity },
                mdcIdentity = user.optString("mdcid").ifBlank { it.mdcIdentity },
                groups = groups.ifEmpty { it.groups },
                currentGroup = deviceGroup ?: groups.firstOrNull { g -> g.id == savedGroup?.id } ?: groups.firstOrNull() ?: it.currentGroup,
                savedLoginHosts = it.savedLoginHosts + host.trim().lowercase(),
                connectionStatus = ConnectionStatus.DISCONNECTED,
                errorMessage = null,
            )
        }
        repositories.settings.save(_state.value)
        loadMyDevices()
        connectCurrentNetwork()
    }

    private val oidcDirectLoginClient by lazy { com.nrlptt.pttapp.auth.OidcDirectLoginClient() }

    private fun loginWithOidcCredentials(username: String, password: String) {
        if (!_state.value.hasAcceptedLegal) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("请先同意用户协议和隐私政策")
            return
        }
        val trimmedUser = username.trim()
        if (trimmedUser.isEmpty() || password.isEmpty()) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("请输入 HAM ID 呼号/手机号和密码")
            return
        }
        val server = _state.value.selectedServer
        if (!server.apiUrl.startsWith("http://") && !server.apiUrl.startsWith("https://")) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("服务器地址无效")
            return
        }
        update { it.copy(isLoggingIn = true, connectionStatus = ConnectionStatus.CONNECTING, errorMessage = null) }
        loginJob?.cancel()
        loginJob = viewModelScope.launch {
            try {
                val nrlToken = kotlinx.coroutines.withTimeout(30_000L) {
                    oidcDirectLoginClient.login(server.apiUrl, trimmedUser, password)
                }
                authenticateAndApplyToken(server, nrlToken)
            } catch (error: kotlinx.coroutines.CancellationException) {
                if (error is kotlinx.coroutines.TimeoutCancellationException) {
                    api.clearToken()
                    update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "") }
                    showError("OIDC 登录超时，请检查网络连接")
                } else {
                    update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
                    throw error
                }
            } catch (error: com.nrlptt.pttapp.auth.OidcDirectLoginException) {
                api.clearToken()
                update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "") }
                val message = when (error.kind) {
                    com.nrlptt.pttapp.auth.OidcDirectLoginErrorKind.INVALID_SERVER -> "服务器地址无效"
                    com.nrlptt.pttapp.auth.OidcDirectLoginErrorKind.EMPTY_CREDENTIALS -> "请输入 HAM ID 呼号/手机号和密码"
                    com.nrlptt.pttapp.auth.OidcDirectLoginErrorKind.OIDC_NOT_ENABLED -> error.detail.ifBlank { "当前服务器未启用 OIDC 登录" }
                    com.nrlptt.pttapp.auth.OidcDirectLoginErrorKind.UNSUPPORTED_PROVIDER -> "当前服务器的认证平台不支持直接接口登录"
                    com.nrlptt.pttapp.auth.OidcDirectLoginErrorKind.INVALID_CREDENTIALS -> error.detail.ifBlank { "HAM ID 呼号/手机号或密码错误" }
                    com.nrlptt.pttapp.auth.OidcDirectLoginErrorKind.AUTHORIZE_FAILED -> error.detail.ifBlank { "OIDC 授权失败" }
                    com.nrlptt.pttapp.auth.OidcDirectLoginErrorKind.CALLBACK_ERROR ->
                        if (error.detail.isNotBlank()) "OIDC 登录失败：${error.detail}" else "OIDC 回调校验失败"
                    com.nrlptt.pttapp.auth.OidcDirectLoginErrorKind.INVALID_RESPONSE -> error.detail.ifBlank { "OIDC 登录响应异常" }
                }
                showError(message)
            } catch (error: Exception) {
                api.clearToken()
                update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "") }
                showError(error.message?.ifBlank { null } ?: "OIDC 登录失败")
            }
        }
    }

    private fun loginWithLongToken(rawToken: String) {
        if (!_state.value.hasAcceptedLegal) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("请先同意用户协议和隐私政策")
            return
        }
        if (!_state.value.oidcTokenLoginEnabled) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("当前服务器不支持长期令牌登录")
            return
        }
        val trimmed = rawToken.trim()
        val prefix = com.nrlptt.pttapp.network.fmo.FmoActivation.LONG_TOKEN_PREFIX
        if (!trimmed.startsWith(prefix) || trimmed.length <= prefix.length) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("请输入以 $prefix 开头的 HAM ID 长期令牌")
            return
        }
        completeOidcToken(trimmed, loginLabel = "长期令牌")
    }

    private fun loginWithDeviceMac(hamIdUsername: String, hamIdPassword: String) {
        if (!_state.value.hasAcceptedLegal) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("请先同意用户协议和隐私政策")
            return
        }
        if (!_state.value.oidcTokenLoginEnabled) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("当前服务器不支持 MAC 设备绑定登录")
            return
        }
        val server = _state.value.selectedServer
        if (!server.apiUrl.startsWith("http://") && !server.apiUrl.startsWith("https://")) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("服务器地址无效")
            return
        }
        val trimmedUser = hamIdUsername.trim()
        if (trimmedUser.isNotEmpty() && hamIdPassword.isEmpty()) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("请输入 HAM ID 密码")
            return
        }
        if (trimmedUser.isEmpty() && hamIdPassword.isNotEmpty()) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("请输入 HAM ID 呼号或手机号")
            return
        }
        val withCredentials = trimmedUser.isNotEmpty() && hamIdPassword.isNotEmpty()
        val issuer = _state.value.oidcIssuer.trim().trimEnd('/')
            .ifBlank { com.nrlptt.pttapp.network.fmo.FmoActivation.DEFAULT_BASE_URL }

        update { it.copy(isLoggingIn = true, connectionStatus = ConnectionStatus.CONNECTING, errorMessage = null) }
        loginJob?.cancel()
        loginJob = viewModelScope.launch {
            val app = getApplication<Application>() as NrlApplication
            try {
                val mac = kotlinx.coroutines.withContext(Dispatchers.IO) { app.fmoActivationClient.deviceMacHex() }
                update { if (it.deviceMac == mac) it else it.copy(deviceMac = mac) }

                var bindToken: String? = null
                var expectedCallsign = ""
                if (withCredentials) {
                    val hamIdLogin = kotlinx.coroutines.withTimeout(15_000L) {
                        kotlinx.coroutines.withContext(Dispatchers.IO) {
                            app.fmoActivationClient.loginHamId(trimmedUser, hamIdPassword, issuer)
                        }
                    }
                    bindToken = hamIdLogin.token
                    expectedCallsign = hamIdLogin.callsign
                }

                val cachedToken = kotlinx.coroutines.withContext(Dispatchers.IO) { app.loadHamIdDeviceToken(issuer) }
                if (!cachedToken.isNullOrBlank()) {
                    try {
                        authenticateAndApplyToken(server, cachedToken, expectedCallsign = expectedCallsign)
                        return@launch
                    } catch (authError: com.nrlptt.pttapp.network.NrlApiException) {
                        if (!authError.authenticationFailed) throw authError
                        api.clearToken()
                        kotlinx.coroutines.withContext(Dispatchers.IO) { app.clearHamIdDeviceToken(issuer) }
                    }
                }

                val versionName = runCatching {
                    app.packageManager.getPackageInfo(app.packageName, 0).versionName
                }.getOrNull().orEmpty().ifBlank { "0.0.0" }
                val activation = kotlinx.coroutines.withTimeout(15_000L) {
                    kotlinx.coroutines.withContext(Dispatchers.IO) {
                        app.fmoActivationClient.activateDeviceForApiToken(
                            nowSeconds = System.currentTimeMillis() / 1000,
                            baseUrl = issuer,
                            bindToken = bindToken,
                            firmwareVersion = versionName,
                        )
                    }
                }
                val issuedToken = activation.apiToken
                if (issuedToken.isNullOrBlank()) {
                    api.clearToken()
                    update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "") }
                    showError("设备（${activation.mac}）已签发过长期令牌，平台仅首次激活返回明文。请前往 $issuer 「API 令牌」吊销该设备旧令牌后重试，或改用手动长期令牌登录。")
                    return@launch
                }
                kotlinx.coroutines.withContext(Dispatchers.IO) { app.saveHamIdDeviceToken(issuer, issuedToken) }
                authenticateAndApplyToken(server, issuedToken, expectedCallsign = expectedCallsign)
            } catch (error: kotlinx.coroutines.CancellationException) {
                if (error is kotlinx.coroutines.TimeoutCancellationException) {
                    api.clearToken()
                    update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "") }
                    showError("MAC 设备登录超时，请检查网络连接")
                } else {
                    update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
                    throw error
                }
            } catch (error: Exception) {
                api.clearToken()
                update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "") }
                showError(error.message?.ifBlank { null } ?: "MAC 设备登录失败")
            }
        }
    }

    fun completeOidcCallback(callback: Uri) {
        update { it.copy(isLoggingIn = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val tokens = (getApplication<Application>() as NrlApplication).oidc.complete(callback)
                require(tokens.serverOrigin == _state.value.selectedServer.apiUrl) { "OIDC 服务器已切换，请重新登录" }
                completeOidcToken(tokens.accessToken)
            } catch (error: Exception) {
                update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
                showError(error.message?.ifBlank { null } ?: "OIDC 登录失败")
            }
        }
    }

    private var loginJob: Job? = null

    private fun login(username: String, password: String, remember: Boolean) {
        if (!_state.value.hasAcceptedLegal) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("请先同意用户协议和隐私政策")
            return
        }
        if (username.isBlank() || password.isBlank()) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("请输入用户名和密码")
            return
        }
        val server = _state.value.selectedServer
        if (!server.apiUrl.startsWith("http://") && !server.apiUrl.startsWith("https://")) {
            update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
            showError("服务器地址无效")
            return
        }
        update { it.copy(isLoggingIn = true, connectionStatus = ConnectionStatus.CONNECTING, errorMessage = null) }
        loginJob?.cancel()
        loginJob = viewModelScope.launch {
            try {
                val (token, user, groups, currentDevice) = kotlinx.coroutines.withTimeout(15_000L) {
                    val tok = api.login(server, username.trim(), password)
                    val info = api.userInfo(server)
                    val list = runCatching { api.groups(server) }.getOrDefault(emptyList())
                    val callsign = info.optString("callsign").ifBlank { _state.value.callsign }
                    val dev = runCatching { api.device(server, callsign, com.nrlptt.pttapp.protocol.Nrl21Protocol.DEFAULT_SSID) }.getOrNull()
                    LoginBundle(tok, info, list, dev)
                }
                repositories.settings.saveToken(server.udpHost, token)
                repositories.settings.saveCredentials(server.udpHost, username.trim(), password, remember)
                val savedGroup = _state.value.currentGroup
                val deviceGroup = currentDevice?.let { resolveGroupForId(server, it.groupId, groups) }
                update {
                    it.copy(
                        isLoggedIn = true, isGuestMode = false, isLoggingIn = false, username = username.trim(),
                        isAdmin = isAdminUser(user),
                        savedPassword = if (remember) password else "",
                        savedLoginHosts = it.savedLoginHosts + server.udpHost.trim().lowercase(),
                        callsign = user.optString("callsign").ifBlank { it.callsign }, ssid = com.nrlptt.pttapp.protocol.Nrl21Protocol.DEFAULT_SSID,
                        dmrIdentity = user.optString("dmrid").ifBlank { it.dmrIdentity }, mdcIdentity = user.optString("mdcid").ifBlank { it.mdcIdentity }, groups = groups,
                        currentGroup = deviceGroup ?: groups.firstOrNull { group -> group.id == savedGroup?.id } ?: groups.firstOrNull(),
                        connectionStatus = ConnectionStatus.DISCONNECTED,
                        errorMessage = null,
                    )
                }
                repositories.settings.save(_state.value)
                loadMyDevices()
                connectCurrentNetwork()
            } catch (error: kotlinx.coroutines.CancellationException) {
                if (error is kotlinx.coroutines.TimeoutCancellationException) {
                    api.clearToken()
                    update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "") }
                    showError("登录超时，请检查网络或服务器地址")
                } else {
                    update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED) }
                    throw error
                }
            } catch (error: Exception) {
                api.clearToken()
                update { it.copy(isLoggingIn = false, connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "") }
                showError(error.message?.ifBlank { null } ?: "登录失败")
            }
        }
    }

    fun handleSystemPttRequest(start: Boolean) {
        if (start && _state.value.isTransmitting) return
        val request = ++systemPttGeneration
        systemPttJob?.cancel()
        if (!start) {
            if (_state.value.isTransmitting) dispatch(AppAction.PttUp)
            return
        }
        if (_state.value.connectionStatus == ConnectionStatus.CONNECTED) {
            dispatch(AppAction.PttDown)
            return
        }
        repositories.settings.setRestoreConnection(true)
        connectCurrentNetwork()
        systemPttJob = viewModelScope.launch {
            val connected = withTimeoutOrNull(15_000) {
                state.filter { it.connectionStatus == ConnectionStatus.CONNECTED }.first()
            }
            if (connected != null && request == systemPttGeneration) dispatch(AppAction.PttDown)
        }
    }

    private fun sessionIdentity(state: AppUiState): List<Any?> = listOf(
        state.selectedNetwork, state.selectedServer.apiUrl, state.currentGroup?.id,
        state.dmr.serverAddress, state.dmr.currentTalkgroup, state.fmoServer.host,
    )

    private fun syncSystemChannel() {
        if (isChannelSyncing) { channelSyncQueued = true; return }
        val current = _state.value
        val channel = if (current.connectionStatus != ConnectionStatus.CONNECTED) null else when (current.selectedNetwork) {
            NetworkMode.NRL -> current.currentGroup?.let { ChannelDescriptor(ChannelIds.nrl(current.selectedServer.apiUrl, it.id), it.name) }
            NetworkMode.DMR -> ChannelDescriptor(ChannelIds.dmr(current.dmr.serverAddress, current.dmr.currentTalkgroup.toLong()), "DMR · TG${current.dmr.currentTalkgroup}")
            NetworkMode.FMO -> ChannelDescriptor(ChannelIds.fmo(current.fmoServer.host), "FMO · ${current.fmoServer.name.ifBlank { current.fmoServer.host }}")
        }
        if (channel == channelController.state.value.active) return
        isChannelSyncing = true
        viewModelScope.launch {
            try {
                if (channel == null) channelController.deactivate() else channelController.activate(channel)
            } catch (error: Exception) {
                android.util.Log.w("PTT", "系统频道切换失败", error)
            } finally {
                isChannelSyncing = false
                if (channelSyncQueued) { channelSyncQueued = false; syncSystemChannel() }
            }
        }
    }

    private fun syncPushRegistration(fcmToken: String = FcmTokenStore(getApplication<Application>()).token) {
        val current = _state.value
        val accessToken = api.token
        val group = current.currentGroup
        val eligible = current.selectedNetwork == NetworkMode.NRL && current.connectionStatus == ConnectionStatus.CONNECTED &&
            current.isLoggedIn && !current.isGuestMode && group != null && fcmToken.isNotBlank() && !accessToken.isNullOrBlank()
        if (!eligible) {
            if (pushStore.load() != null && !accessToken.isNullOrBlank()) {
                lastPushKey = ""
                viewModelScope.launch(Dispatchers.IO) {
                    val url = pushServiceUrl(current.selectedServer.apiUrl)
                    runCatching { PushRegistrationCoordinator(pushStore, HttpPushTokenRepository(url)).deactivated(accessToken) }
                }
            }
            return
        }
        val key = listOf(current.selectedServer.apiUrl, group!!.id, fcmToken, companionGeneration).joinToString(":")
        if (key == lastPushKey) return
        lastPushKey = key
        val registration = PushRegistration(fcmToken, current.selectedServer.apiUrl,
            ChannelIds.nrl(current.selectedServer.apiUrl, group.id), group.id.toString(), companionGeneration,
            current.callsign, current.dmrIdentity)
        viewModelScope.launch(Dispatchers.IO) {
            val url = pushServiceUrl(current.selectedServer.apiUrl)
            runCatching { PushRegistrationCoordinator(pushStore, HttpPushTokenRepository(url)).activated(registration, accessToken!!) }
                .onFailure { android.util.Log.w("Push", "注册失败: ${it.message}") }
        }
    }

    private fun pushServiceUrl(serverUrl: String): String = getApplication<Application>()
        .getSharedPreferences("push_service", android.content.Context.MODE_PRIVATE)
        .getString("url", serverUrl)!!.trimEnd('/')

    private fun selectServer() {
        roomSyncGeneration++
        roomSyncJob?.cancel()
        stopAllConnections(clearRestoreFlag = false)
        val current = _state.value
        val host = current.selectedServer.udpHost
        val hostKey = host.trim().lowercase()
        val token = repositories.settings.token(host)
            ?.takeUnless(NrlAccessToken::isExpired)
        api.restoreToken(token)
        if (token == null) repositories.settings.saveToken(host, null)
        update {
            it.copy(
                isLoggedIn = token != null,
                isGuestMode = if (token != null) false else it.isGuestMode,
                isAdmin = false,
                username = repositories.settings.username(host),
                savedPassword = repositories.settings.password(host),
                savedLoginHosts = if (token != null) it.savedLoginHosts + hostKey else it.savedLoginHosts - hostKey,
                oidcEnabled = false,
                oidcButtonName = "",
                groups = emptyList(),
                currentGroup = null,
                playingRecordId = null,
            )
        }
        repositories.settings.save(_state.value)
        if (token != null) {
            val targetServer = current.selectedServer
            viewModelScope.launch {
                runCatching { api.userInfo(targetServer) }.onSuccess { user ->
                    if (_state.value.selectedServer.id == targetServer.id) {
                        val prevCallsign = _state.value.callsign
                        val resolvedCallsign = user.optString("callsign").ifBlank { prevCallsign }
                        update {
                            it.copy(
                                isAdmin = isAdminUser(user),
                                callsign = resolvedCallsign,
                                dmrIdentity = user.optString("dmrid").ifBlank { it.dmrIdentity },
                                mdcIdentity = user.optString("mdcid").ifBlank { it.mdcIdentity },
                            )
                        }
                        repositories.settings.save(_state.value)
                        if (!resolvedCallsign.equals(prevCallsign, ignoreCase = true) && _state.value.selectedNetwork == NetworkMode.NRL) {
                            connectCurrentNetwork()
                        }
                    }
                }
            }
            refreshGroups()
            loadMyDevices()
        } else if (_state.value.isGuestMode && _state.value.selectedNetwork == NetworkMode.NRL) {
            syncCurrentDeviceRoom()
        }
        refreshOidcConfiguration()
        if (_state.value.selectedNetwork == NetworkMode.NRL && (current.isGuestMode || token != null)) {
            connectCurrentNetwork()
            syncCurrentDeviceRoom()
        }
    }

    private fun refreshServers() {
        update { it.copy(isLoadingServers = true) }
        viewModelScope.launch {
            runCatching { api.platformServers() }
                .onSuccess { servers ->
                    update {
                        it.copy(
                            servers = (servers + it.servers.filter { server -> server.isCustom }).distinctBy { server -> server.id },
                            isLoadingServers = false,
                        )
                    }
                }
                .onFailure { error ->
                    update { it.copy(isLoadingServers = false) }
                    if (_state.value.servers.isEmpty()) update { it.copy(errorMessage = "服务器列表加载失败：${error.message}") }
                }
        }
    }

    private fun mergeMonitorState(state: com.nrlptt.pttapp.model.AppUiState, monitorState: CallsMonitorState): com.nrlptt.pttapp.model.AppUiState {
        val activeIds = monitorTracker.slots().map { it.roomId }
        val base = if (state.isGuestMode) {
            monitorState.rooms.values.map { room ->
                state.groups.firstOrNull { it.id == room.roomId } ?: PttGroup(room.roomId, room.roomName, room.roomType)
            }.distinctBy { it.id }
        } else state.groups.distinctBy { it.id }
        return state.copy(
            groups = base.map { group ->
                val room = monitorState.rooms.values.firstOrNull { it.roomId == group.id }
                if (room == null) group else group.copy(
                    name = room.roomName.ifBlank { group.name }, type = room.roomType,
                    onlineCount = room.onlineDevNumber, deviceCount = room.totalDevNumber,
                    isActive = group.id in activeIds, lastSpeaker = room.speakerText,
                )
            },
            activeRoomIds = activeIds,
            liveSpeakingRoomIds = monitorState.rooms.values.filter { it.active }.map { it.roomId }.toSet(),
            monitorConnected = monitorState.connection == com.nrlptt.pttapp.network.CallsMonitorConnection.CONNECTED,
            monitorableRoomIds = monitorState.rooms.values.map { it.roomId }.toSet(),
            monitorSubscriptions = monitorState.subscriptions,
            monitoredRoomIds = monitorState.rooms.values.filter { it.roomKey in monitorState.subscriptions }.map { it.roomId }.toSet(),
        )
    }

    private fun toggleMonitorRoom(group: PttGroup) {
        if (_state.value.selectedTab != AppTab.CONNECTIONS) return
        val roomKey = monitor.state.value.rooms.values.firstOrNull { it.roomId == group.id }?.roomKey ?: return
        if (roomKey in monitor.state.value.subscriptions) {
            monitor.unsubscribe(listOf(roomKey))
        } else {
            monitor.subscribe(listOf(roomKey))
        }
    }

    private fun refreshGroups() {
        val current = _state.value
        if (current.isGuestMode) {
            monitor.connect(current.selectedServer.apiUrl, null)
            update { it.copy(isLoadingGroups = false) }
            return
        }
        if (!current.isLoggedIn) {
            update { it.copy(isLoadingGroups = false) }
            return
        }
        update { it.copy(isLoadingGroups = true) }
        viewModelScope.launch {
            try {
                val groups = api.groups(_state.value.selectedServer)
                update { state ->
                    state.copy(groups = groups, isLoadingGroups = false, currentGroup = groups.firstOrNull { it.id == state.currentGroup?.id } ?: state.currentGroup ?: groups.firstOrNull())
                }
                syncCurrentDeviceRoom(groups)
            } catch (error: Exception) {
                update { it.copy(isLoadingGroups = false) }
                handleApiError(error)
            }
        }
    }

    private fun updateGroup(group: PttGroup, name: String, type: Int, note: String) {
        if (!_state.value.isAdmin || name.isBlank()) return
        viewModelScope.launch {
            val repository = NrlManagementRepository(CoreNrlApiClient(_state.value.selectedServer.apiUrl).apply { token = api.token })
            try {
                val response = repository.group(org.json.JSONObject().put("group_id", group.id.toString()))
                val raw = response.json.optJSONObject("data")
                    ?: com.nrlptt.pttapp.network.api.ApiModels.items(response.json).firstOrNull()
                    ?: throw ApiError("Group not found")
                raw.put("id", group.id).put("name", name.trim()).put("type", type).put("note", note.trim())
                repository.updateGroup(raw)
                refreshGroups()
            } catch (error: Exception) {
                handleApiError(error)
            } finally { repository.close() }
        }
    }

    private fun deleteGroup(group: PttGroup) {
        if (!_state.value.isAdmin) return
        if (_state.value.currentGroup?.id == group.id) stopAllConnections()
        viewModelScope.launch {
            val repository = NrlManagementRepository(CoreNrlApiClient(_state.value.selectedServer.apiUrl).apply { token = api.token })
            try {
                repository.deleteGroup(org.json.JSONObject().put("id", group.id))
                refreshGroups()
            } catch (error: Exception) {
                handleApiError(error)
            } finally { repository.close() }
        }
    }

    private fun setDeviceMute(device: PttDevice, groupId: Int, receive: Boolean, muted: Boolean) {
        val current = _state.value
        if (!current.isAdmin && current.myDevices.none { it.callsign == device.callsign && it.ssid == device.ssid }) return
        viewModelScope.launch {
            val repository = NrlManagementRepository(CoreNrlApiClient(current.selectedServer.apiUrl).apply { token = api.token })
            try {
                repository.mutateDevice(org.json.JSONObject().put("callsign", device.callsign).put("ssid", device.ssid)) { raw ->
                    val bit = if (receive) 1 else 2
                    val status = raw.optInt("status")
                    raw.put("status", if (muted) status or bit else status and bit.inv())
                }
                loadGroupDevices(groupId, reportError = false)
            } catch (error: Exception) {
                handleApiError(error)
            } finally { repository.close() }
        }
    }

    private fun sendDeviceAt(device: PttDevice, command: String) {
        val current = _state.value
        if (command.isBlank() || (!current.isAdmin && current.myDevices.none { it.callsign == device.callsign && it.ssid == device.ssid })) return
        viewModelScope.launch {
            val repository = NrlManagementRepository(CoreNrlApiClient(current.selectedServer.apiUrl).apply { token = api.token })
            try {
                val trimmed = command.trim()
                val full = if (trimmed.uppercase().startsWith("AT+")) trimmed else "AT+$trimmed"
                val eq = full.indexOf('=')
                val atCmd = (if (eq >= 0) full.substring(0, eq) else full).uppercase()
                val atData = if (eq >= 0) full.substring(eq + 1) else ""
                val atType = if (atData == "?" || atCmd == "AT+READ") 1 else 2
                val query = org.json.JSONObject().put("callsign", device.callsign).put("ssid", device.ssid)
                val beforeAt = runCatching {
                    repository.devices(NrlOperation.DEVICE_GET, query).firstOrNull()?.raw?.optJSONObject("last_atcommand")?.toString()
                }.getOrNull()
                val response = repository.sendAt(org.json.JSONObject()
                    .put("callsign", device.callsign).put("ssid", device.ssid)
                    .put("atcommand", atCmd).put("data", atData)
                    .put("type", atType))
                val data = response.json.optJSONObject("data")
                var reply = data?.optString("response")?.ifBlank { null }
                    ?: data?.optString("message")?.ifBlank { null }
                if (reply == null) {
                    repeat(10) {
                        delay(600)
                        val latest = runCatching {
                            repository.devices(NrlOperation.DEVICE_GET, query).firstOrNull()?.raw?.optJSONObject("last_atcommand")
                        }.getOrNull()
                        if (latest != null && latest.toString() != beforeAt) {
                            val atmap = latest.optJSONObject("atmap")
                            reply = if (atmap != null && atmap.length() > 0) {
                                buildList {
                                    for (key in atmap.keys()) add("$key=${atmap.optString(key)}")
                                }.sorted().joinToString("\n")
                            } else latest.toString()
                            return@repeat
                        }
                    }
                }
                val finalReply = reply ?: response.json.optString("message").ifBlank { "OK" }
                val safeReply = AtReplyParser.redact(finalReply)
                val identity = "${device.callsign}-${device.ssid}"
                update {
                    it.copy(
                        deviceAtReplies = it.deviceAtReplies + (identity to safeReply),
                        deviceAtHistories = it.deviceAtHistories + (identity to (it.deviceAtHistories[identity].orEmpty() + AtReplyParser.redact(command)).takeLast(100)),
                    )
                }
            } catch (error: Exception) {
                handleApiError(error)
            } finally { repository.close() }
        }
    }

    private fun updateDevice(action: AppAction.UpdateDevice) {
        if (action.priority !in 0..255) return showError("优先级必须为 0–255")
        viewModelScope.launch {
            val repository = NrlManagementRepository(CoreNrlApiClient(_state.value.selectedServer.apiUrl).apply { token = api.token })
            try {
                repository.mutateDevice(org.json.JSONObject().put("callsign", action.device.callsign).put("ssid", action.device.ssid)) {
                    it.put("name", action.name)
                        .put("qth", action.qth)
                        .put("dmrid", action.dmrId.trim().toIntOrNull() ?: 0)
                        .put("priority", action.priority)
                }
                loadMyDevices(reportError = false)
                _state.value.currentGroup?.let { loadGroupDevices(it.id, reportError = false) }
            } catch (error: Exception) { handleApiError(error) } finally { repository.close() }
        }
    }

    private fun deleteDevice(device: PttDevice) {
        viewModelScope.launch {
            val repository = NrlManagementRepository(CoreNrlApiClient(_state.value.selectedServer.apiUrl).apply { token = api.token })
            try {
                val query = org.json.JSONObject().put("callsign", device.callsign).put("ssid", device.ssid)
                val resolvedId = if (device.id > 0) device.id else runCatching {
                    repository.devices(NrlOperation.DEVICE_QUERY, query).firstOrNull()?.raw?.optInt("id") ?: 0
                }.getOrDefault(0)
                repository.deleteDevice(org.json.JSONObject()
                    .put("id", resolvedId)
                    .put("callsign", device.callsign)
                    .put("ssid", device.ssid)
                    .put("name", device.name)
                    .put("status", device.status))
                loadMyDevices(reportError = false)
                _state.value.currentGroup?.let { loadGroupDevices(it.id, reportError = false) }
            } catch (error: Exception) { handleApiError(error) } finally { repository.close() }
        }
    }

    private fun sendLocalAt(device: NrlLocalDevice, command: String) {
        val ownDevice = device.callsign.isBlank() || _state.value.myDevices.any { it.callsign == device.callsign && it.ssid == device.ssid }
        if (!ownDevice && AtCatalog.isSensitive(command)) return showError("不能查看其他设备的 Wi-Fi 凭据")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val reply = if (device.transport == NrlLocalTransport.UDP) NrlLocalUdpClient().sendAt(device.host, 60050, command)
                else NrlLocalHttpClient().sendAt(device.host, device.port, device.atPath, command)
                update { it.copy(localAtReplies = it.localAtReplies + (device.id to AtReplyParser.redact(reply))) }
            } catch (error: Exception) { showError(error.message ?: "局域网 AT 发送失败") }
        }
    }

    private fun refreshMyDevices() {
        val current = _state.value
        if (!current.isLoggedIn) return
        update { it.copy(isLoadingDevices = true) }
        viewModelScope.launch {
            try {
                val list = api.myDevices(current.selectedServer)
                update { it.copy(myDevices = list, isLoadingDevices = false) }
            } catch (error: Exception) {
                update { it.copy(isLoadingDevices = false) }
                handleApiError(error)
            }
        }
    }

    private fun refreshAllDevices() {
        val current = _state.value
        if (!current.isLoggedIn || !current.isAdmin) return
        update { it.copy(isLoadingDevices = true) }
        viewModelScope.launch {
            try {
                val list = api.allDevices(current.selectedServer)
                update { it.copy(allDevices = list, isLoadingDevices = false) }
            } catch (error: Exception) {
                update { it.copy(isLoadingDevices = false) }
                handleApiError(error)
            }
        }
    }

    private fun refreshAdmin() {
        if (!_state.value.isAdmin) return
        update { it.copy(isLoadingAdmin = true) }
        viewModelScope.launch {
            val repository = NrlManagementRepository(CoreNrlApiClient(_state.value.selectedServer.apiUrl).apply { token = api.token })
            try {
                val users = runCatching { repository.users() }.getOrElse { _state.value.adminUsers }
                val registrations = runCatching { repository.registrations() }.getOrElse { _state.value.adminRegistrations }
                val nodes = runCatching { repository.nodes() }.getOrElse { _state.value.adminNodes }
                update { it.copy(adminUsers = users, adminRegistrations = registrations, adminNodes = nodes, isLoadingAdmin = false) }
            } catch (error: Exception) {
                update { it.copy(isLoadingAdmin = false) }
                handleApiError(error)
            } finally { repository.close() }
        }
    }

    private fun adminMutate(action: AppAction.AdminMutate) {
        if (!_state.value.isAdmin) return
        viewModelScope.launch {
            val repository = NrlManagementRepository(CoreNrlApiClient(_state.value.selectedServer.apiUrl).apply { token = api.token })
            try {
                val existing = when {
                    action.operation.startsWith("user_update") -> _state.value.adminUsers.firstOrNull { it.id == action.id }?.raw
                    action.operation.startsWith("node_update") -> _state.value.adminNodes.firstOrNull { it.id == action.id }?.raw
                    action.operation.startsWith("registration_add") -> _state.value.adminRegistrations.firstOrNull { it.id == action.id }?.raw
                    else -> null
                }
                val body = existing?.let { org.json.JSONObject(it.toString()) } ?: org.json.JSONObject()
                if (action.id > 0) body.put("id", action.id)
                val stringOnlyKeys = setOf("password", "phone", "username", "callsign", "name", "note", "dns_name", "ip_addr", "udp_port", "Address", "Mail", "license_path", "op_cert_path")
                action.fields.forEach { (key, value) ->
                    when {
                        key == "roles" -> {
                            val arr = org.json.JSONArray()
                            value.removePrefix("[").removeSuffix("]").split(",")
                                .map { it.trim().trim('"') }
                                .filter { it.isNotBlank() }
                                .forEach(arr::put)
                            body.put(key, arr)
                        }
                        key in stringOnlyKeys -> body.put(key, value)
                        else -> body.put(key, value.toIntOrNull() ?: value)
                    }
                }
                when (action.operation) {
                    "user_create" -> repository.createUser(body)
                    "user_update" -> repository.updateUser(body)
                    "user_delete" -> repository.deleteUser(body)
                    "registration_add" -> repository.addRegistration(body)
                    "registration_delete" -> repository.deleteRegistration(body)
                    "node_create" -> repository.createNode(body)
                    "node_update" -> repository.updateNode(body)
                    "node_delete" -> repository.deleteNode(body)
                    else -> throw IllegalArgumentException("未知管理操作")
                }
                refreshAdmin()
            } catch (error: Exception) { handleApiError(error) } finally { repository.close() }
        }
    }

    private fun updateProfile(action: AppAction.UpdateProfile) {
        if (action.callsign.isBlank() || action.dmrId.toIntOrNull()?.let { it !in 0..0xffffff } == true) return showError("个人资料格式无效")
        viewModelScope.launch {
            val repository = NrlManagementRepository(CoreNrlApiClient(_state.value.selectedServer.apiUrl).apply { token = api.token })
            try {
                val current = repository.userInfo() ?: org.json.JSONObject()
                current.put("callsign", action.callsign).put("ssid", action.ssid).put("dmrid", action.dmrId).put("mdcid", action.mdcId)
                repository.updateUser(current)
            } catch (error: Exception) { handleApiError(error) } finally { repository.close() }
        }
    }

    private fun changeProfilePassword(oldPassword: String, newPassword: String) {
        if (oldPassword.isBlank() || newPassword.length < 6) return showError("新密码至少 6 位")
        viewModelScope.launch {
            val repository = NrlManagementRepository(CoreNrlApiClient(_state.value.selectedServer.apiUrl).apply { token = api.token })
            try {
                val user = repository.userInfo() ?: throw IllegalStateException("无法获取用户信息")
                val userId = user.optInt("id")
                require(userId > 0) { "无效用户 ID" }
                repository.changePassword(org.json.JSONObject().put("id", userId).put("password", newPassword))
                repositories.settings.saveCredentials(_state.value.selectedServer.udpHost, _state.value.username, newPassword, true)
                update { it.copy(savedPassword = newPassword) }
            } catch (error: Exception) { handleApiError(error) } finally { repository.close() }
        }
    }

    private fun createGroup(name: String, type: Int, note: String) {
        if (name.isBlank()) { showError("请输入群组名称"); return }
        viewModelScope.launch {
            try {
                api.createGroup(_state.value.selectedServer, name.trim(), type, note.trim())
                refreshGroups()
            } catch (error: Exception) { handleApiError(error) }
        }
    }

    private fun isAdminUser(user: org.json.JSONObject): Boolean {
        val roles = user.optJSONArray("roles")
        if (roles != null) {
            for (index in 0 until roles.length()) {
                if (roles.optString(index).lowercase() in setOf("admin", "super")) return true
            }
        }
        return user.optString("role").lowercase() in setOf("admin", "super") ||
            user.optInt("is_admin", user.optInt("admin")) == 1 ||
            user.optInt("role") == 1
    }

    private data class LoginBundle(
        val token: String,
        val user: org.json.JSONObject,
        val groups: List<PttGroup>,
        val currentDevice: PttDevice?,
    )

    private suspend fun resolveGroupForId(
        server: com.nrlptt.pttapp.model.ServerProfile,
        groupId: Int,
        knownGroups: List<PttGroup>,
    ): PttGroup {
        knownGroups.firstOrNull { it.id == groupId }?.let { return it }
        _state.value.groups.firstOrNull { it.id == groupId }?.let { return it }
        runCatching { api.groupInfo(server, groupId) }.getOrNull()?.let { return it }
        val fallbackName = when {
            groupId == 0 -> "公共大厅"
            groupId in 1..3 -> "个人房间$groupId"
            else -> "房间 $groupId"
        }
        return PttGroup(id = groupId, name = fallbackName)
    }

    private fun syncCurrentDeviceRoom(knownGroups: List<PttGroup> = emptyList()) {
        val snapshot = _state.value
        if (snapshot.selectedNetwork != NetworkMode.NRL) return
        val callsign = snapshot.callsign.trim()
        if (callsign.isBlank() || callsign.equals("N0CALL", ignoreCase = true)) return
        val server = snapshot.selectedServer
        if (!server.apiUrl.startsWith("http://") && !server.apiUrl.startsWith("https://")) return
        val ssid = snapshot.ssid
        val requestGen = roomSyncGeneration
        roomSyncJob?.cancel()
        roomSyncJob = viewModelScope.launch {
            val device = runCatching { api.device(server, callsign, ssid) }.getOrNull()
                ?: _state.value.myDevices.firstOrNull {
                    it.callsign.equals(callsign, ignoreCase = true) && it.ssid == ssid
                }
                ?: return@launch
            val resolved = resolveGroupForId(server, device.groupId, knownGroups)
            val latest = _state.value
            if (requestGen != roomSyncGeneration ||
                latest.selectedNetwork != NetworkMode.NRL ||
                latest.selectedServer.id != server.id
            ) return@launch
            if (latest.currentGroup?.id != resolved.id || latest.currentGroup?.name != resolved.name) {
                if (resolved.isSfu) sfuMixer.start() else sfuMixer.teardown()
                update { state ->
                    val mergedGroups = if (state.groups.any { it.id == resolved.id }) {
                        state.groups.map { if (it.id == resolved.id && it.name.isBlank()) resolved else it }
                    } else {
                        state.groups
                    }
                    state.copy(groups = mergedGroups, currentGroup = resolved)
                }
                repositories.settings.save(_state.value)
                android.util.Log.i("NRL", "Synced device $callsign-$ssid room -> ${resolved.id}:${resolved.name}")
            }
        }
    }

    private fun loadMyDevices(reportError: Boolean = true) {
        viewModelScope.launch {
            runCatching {
                val server = _state.value.selectedServer
                api.userInfo(server) to api.myDevices(server)
            }.onSuccess { (user, devices) ->
                update {
                    it.copy(
                        myDevices = devices,
                        isAdmin = isAdminUser(user),
                        callsign = user.optString("callsign", it.callsign),
                        ssid = com.nrlptt.pttapp.protocol.Nrl21Protocol.DEFAULT_SSID,
                        dmrIdentity = user.optString("dmrid", it.dmrIdentity),
                        mdcIdentity = user.optString("mdcid", it.mdcIdentity),
                    )
                }
                syncCurrentDeviceRoom()
            }.onFailure { error ->
                if (reportError) handleApiError(error)
                else android.util.Log.w("NRL", "Background loadMyDevices failed: ${error.message}")
            }
        }
    }

    private fun changeDeviceGroup(
        callsign: String,
        ssid: Int,
        groupId: Int,
        rollbackGroup: PttGroup? = null,
        requestGen: Long? = null,
    ) {
        val server = _state.value.selectedServer
        val normalizedCallsign = callsign.trim().uppercase()
        viewModelScope.launch {
            val repository = NrlManagementRepository(CoreNrlApiClient(server.apiUrl).apply { token = api.token })
            try {
                repository.mutateDevice(org.json.JSONObject().put("callsign", normalizedCallsign).put("ssid", ssid)) {
                    it.put("group_id", groupId)
                }
                if (requestGen != null && requestGen != roomSyncGeneration) return@launch
                loadGroupDevices(groupId, reportError = false)
                loadMyDevices(reportError = false)
            } catch (error: Exception) {
                if (requestGen != null && requestGen != roomSyncGeneration) return@launch
                if (requestGen != null && _state.value.currentGroup?.id == groupId && rollbackGroup?.id != groupId) {
                    if (rollbackGroup?.isSfu == true) sfuMixer.start() else sfuMixer.teardown()
                    update { it.copy(currentGroup = rollbackGroup) }
                }
                handleApiError(error)
            } finally {
                repository.close()
            }
        }
    }

    private fun loadGroupDevices(groupId: Int, reportError: Boolean = true) {
        val server = _state.value.selectedServer
        viewModelScope.launch {
            runCatching {
                val client = CoreNrlApiClient(server.apiUrl).apply { token = api.token }
                NrlManagementRepository(client).use { repository ->
                    repository.devices(NrlOperation.GROUP_GET, org.json.JSONObject().put("group_id", groupId.toString()))
                        .map {
                            PttDevice(
                                callsign = it.callsign, ssid = it.ssid, name = it.name, dmrId = it.dmrId,
                                qth = it.qth, model = it.model, isOnline = it.online,
                                status = it.raw.optInt("status"), groupId = it.raw.optInt("group_id"),
                            )
                        }
                }
            }
                .onSuccess { devices ->
                    if (_state.value.selectedServer.id == server.id) {
                        update { it.copy(devices = devices) }
                    }
                }
                .onFailure { error ->
                    if (reportError) {
                        handleApiError(error)
                    } else {
                        android.util.Log.w("NRL", "Background loadGroupDevices($groupId) failed: ${error.message}")
                        if (_state.value.selectedServer.id == server.id && _state.value.currentGroup?.id == groupId) {
                            update { it.copy(devices = emptyList()) }
                        }
                    }
                }
        }
    }

    private fun com.nrlptt.pttapp.model.DmrConfiguration.toHomebrewConfiguration(): HomebrewServerConfiguration {
        val safeId = dmrId.toLong().coerceIn(0L, 0xffffffffL)
        val safeEssid = essid.coerceIn(0, 100)
        val mappedEssid = runCatching { HomebrewProtocol.essid(safeId, safeEssid) }.getOrDefault(safeId)
        val safePort = if (port in 1..65535) port else networkType.defaultPort
        val safeColorCode = colorCode.coerceIn(0, 15)
        val safeCallsign = callsign.trim().uppercase()
        return HomebrewServerConfiguration(
            host = server.trim(), port = safePort, essid = mappedEssid, password = password, callsign = safeCallsign,
            colorCode = safeColorCode, options = bmOptions,
            protocol = HomebrewConfiguration(
                essid = mappedEssid,
                callsign = safeCallsign,
                colorCode = safeColorCode,
            ),
        )
    }

    private fun connectDmr(configuration: com.nrlptt.pttapp.model.DmrConfiguration) {
        try {
            dmrLifecycle.activate()
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { (getApplication<Application>() as NrlApplication).radioIds.updateIfStale() }
            }
            dmrSession.connect(
                configuration.toHomebrewConfiguration(), configuration.dmrId.toLong(), configuration.currentTalkgroup.toLong(),
                configuration.slot, configuration.colorCode.coerceIn(0, 15),
            )
            dmrSession.configureSlots(
                configuration.slot, configuration.slot1Talkgroup.toLong(), configuration.slot2Talkgroup.toLong(), configuration.dualSlotMonitor,
            )
            startSessionForegroundService()
        } catch (error: Throwable) {
            android.util.Log.e("NRL", "DMR connect failed", error)
            update { it.copy(connectionStatus = ConnectionStatus.ERROR, statusMessage = "") }
            showError("DMR 连接失败：${error.message ?: error.javaClass.simpleName}")
        }
    }

    private fun connectCurrentNetwork() {
        val current = _state.value
        when (current.selectedNetwork) {
            NetworkMode.NRL -> {
                if (!current.isGuestMode && !current.isLoggedIn) {
                    if (current.connectionStatus == ConnectionStatus.CONNECTING) {
                        update { it.copy(connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "") }
                    }
                    return
                }
                if (current.isLoggedIn && api.token?.let(NrlAccessToken::isExpired) == true) {
                    handleApiError(NrlApiException("登录已过期，请重新登录", true))
                    return
                }
                val targetHost = current.selectedServer.udpHost
                val targetPort = current.selectedServer.udpPort
                val targetCallsign = current.callsign
                val targetSsid = current.ssid
                val reuseSocket = nrlSession.isConnectedTo(targetHost, targetPort, targetCallsign, targetSsid)
                if (!reuseSocket) {
                    update { it.copy(connectionStatus = ConnectionStatus.CONNECTING, statusMessage = "连接中") }
                }
                connectionJob?.cancel()
                connectionJob = viewModelScope.launch(Dispatchers.IO) {
                    connectionMutex.withLock {
                        try {
                            if (!nrlSession.isConnectedTo(targetHost, targetPort, targetCallsign, targetSsid)) {
                                nrlSession.connect(targetHost, targetPort, targetCallsign, targetSsid)
                            }
                            ensureActive()
                            backgroundCoordinator.activity()
                            repositories.settings.setRestoreConnection(true)
                            monitor.connect(current.selectedServer.apiUrl, if (current.isGuestMode) null else api.token)
                            monitor.setSubscriptions(emptyList())
                            if (current.currentGroup?.isSfu == true) sfuMixer.start()
                            startSessionForegroundService()
                        } catch (error: kotlinx.coroutines.CancellationException) {
                            if (!reuseSocket) nrlSession.disconnect()
                            throw error
                        } catch (error: Exception) {
                            android.util.Log.e("NRL", "Connection failed", error)
                            showError("NRL 连接失败：${error.message ?: error.javaClass.simpleName}")
                        }
                    }
                }
            }
            NetworkMode.DMR -> {
                if (current.dmr.isConfigured) connectDmr(current.dmr)
                else update { it.copy(connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "") }
            }
            NetworkMode.FMO -> connectFmo()
        }
    }

    fun captureShortcutTrigger(action: ShortcutAction, trigger: ShortcutTrigger) {
        val current = _state.value
        if (trigger.conflictsWithPtt(current.pttKeyBinding)) {
            dispatch(AppAction.CancelShortcutKeyLearning)
            showError("该按键已绑定为 PTT 键，请先清除 PTT 绑定或换用其他按键")
            return
        }
        BluetoothPttDiagLog.record("KEY", "bindShortcut(${action.name}) -> ${trigger.displaySummary()}")
        dispatch(AppAction.BindShortcutKey(action, trigger))
        showShortcutToast("已绑定「${action.label}」：${trigger.displaySummary()}")
    }

    private fun handleSystemShortcutTrigger(trigger: ShortcutTrigger) {
        val learning = _state.value.learningShortcutAction
        if (learning != null) {
            captureShortcutTrigger(learning, trigger)
            return
        }
        val action = _state.value.shortcutKeyMap.actionForTrigger(trigger) ?: return
        triggerShortcutAction(action, source = trigger.displaySummary())
    }

    fun triggerShortcutAction(action: ShortcutAction, source: String) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (action != ShortcutAction.CHANNEL_NEXT && action != ShortcutAction.CHANNEL_PREV &&
            now - lastShortcutTriggerAtMs < 200L
        ) {
            return
        }
        lastShortcutTriggerAtMs = now
        val current = _state.value
        BluetoothPttDiagLog.record("KEY", "shortcut(${action.name}) src=$source net=${current.selectedNetwork} tx=${current.isTransmitting}")
        when (action) {
            ShortcutAction.CHANNEL_NEXT -> handleSystemChannelStep(+1)
            ShortcutAction.CHANNEL_PREV -> handleSystemChannelStep(-1)
            ShortcutAction.REPLAY_LAST_VOICE -> {
                if (current.playingRecordId != null) {
                    dispatch(AppAction.StopRecordPlayback)
                    showShortcutToast("已停止语音回放")
                } else {
                    val playable = current.records.filter { !it.audioFile.isNullOrBlank() }
                    val target = playable.lastOrNull { it.network == current.selectedNetwork && !it.isSelf }
                        ?: playable.lastOrNull { it.network == current.selectedNetwork }
                        ?: playable.lastOrNull { !it.isSelf }
                        ?: playable.lastOrNull()
                    if (target != null) {
                        dispatch(AppAction.PlayRecord(target))
                        showShortcutToast("重放：${target.callsign}")
                    } else {
                        showShortcutToast("暂无可回放的语音录音")
                    }
                }
            }
            ShortcutAction.SWITCH_NETWORK -> {
                if (current.isTransmitting) return
                val modes = NetworkMode.entries
                val next = modes[(modes.indexOf(current.selectedNetwork) + 1) % modes.size]
                dispatch(AppAction.SelectNetwork(next))
                publishCompanionSnapshot()
                showShortcutToast("已切换模式：${next.name}")
            }
            ShortcutAction.DMR_TOGGLE_SLOT -> {
                if (current.isTransmitting || current.selectedNetwork != NetworkMode.DMR) return
                val nextSlot = if (current.dmr.slot == 1) 2 else 1
                dispatch(AppAction.SetDmrSlot(nextSlot))
                val tg = current.dmr.talkgroupInfo(nextSlot).displayName
                showShortcutToast("DMR 时隙：TS$nextSlot ($tg)")
            }
            ShortcutAction.AUDIO_CYCLE_ROUTE -> {
                if (current.isTransmitting) return
                val app = getApplication<Application>() as NrlApplication
                val routes = app.audioRoutes.availableRoutes()
                if (routes.size < 2) return
                val currentType = app.audioRoutes.selectedMode
                val idx = routes.indexOfFirst { it.type == currentType }
                    .takeIf { it >= 0 }
                    ?: routes.indexOfFirst { it.type == app.audioRoutes.activeRoute.type }
                val next = routes[if (idx < 0) 0 else (idx + 1) % routes.size]
                app.audioRoutes.select(next.type, next.deviceId)
                showShortcutToast("音频输出：${next.name}")
            }
            ShortcutAction.TOGGLE_MUTE -> {
                val nextMuted = !current.playbackMuted
                dispatch(AppAction.SetPlaybackMuted(nextMuted))
                showShortcutToast(if (nextMuted) "已静音守听" else "已恢复守听声音")
            }
            ShortcutAction.SEND_BEACON -> {
                when (current.selectedNetwork) {
                    NetworkMode.NRL -> {
                        dispatch(AppAction.SendNrlAprsBeacon)
                        showShortcutToast("正在发送 NRL APRS 信标")
                    }
                    NetworkMode.FMO -> {
                        dispatch(AppAction.SendFmoBeacon(current.fmoBeacon))
                        showShortcutToast("正在发送 FMO 信标")
                    }
                    NetworkMode.DMR -> showShortcutToast("DMR 模式暂不支持信标发送")
                }
            }
            ShortcutAction.TOGGLE_CONNECTION -> {
                if (current.isTransmitting) return
                if (current.connectionStatus == ConnectionStatus.CONNECTED ||
                    current.connectionStatus == ConnectionStatus.CONNECTING
                ) {
                    dispatch(AppAction.Disconnect)
                    showShortcutToast("已断开宽带连接")
                } else {
                    dispatch(AppAction.Connect)
                    showShortcutToast("正在连接...")
                }
            }
        }
    }

    private fun showShortcutToast(message: String) {
        if (isShutdown || isAppInBackground) return
        viewModelScope.launch(Dispatchers.Main.immediate) {
            runCatching {
                android.widget.Toast.makeText(getApplication(), message, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun commitNrlGroupSwitch(
        group: PttGroup,
        isLoggedIn: Boolean,
        callsign: String,
        ssid: Int,
        rollbackGroup: PttGroup?,
    ) {
        roomSyncGeneration++
        val requestGen = roomSyncGeneration
        roomSyncJob?.cancel()
        backgroundCoordinator.activity()
        stopRecordPlayback()
        pttToken?.let(nrlSession::stopPtt)
        pttToken = null
        finishReceiving()
        receiver.reset()
        sfuReceiver.reset()
        sfuRecords.reset()
        if (group.isSfu) sfuMixer.start() else sfuMixer.teardown()
        connectCurrentNetwork()
        if (isLoggedIn) {
            changeDeviceGroup(
                callsign = callsign,
                ssid = ssid,
                groupId = group.id,
                rollbackGroup = rollbackGroup,
                requestGen = requestGen,
            )
        }
    }

    private fun handleSystemChannelStep(delta: Int) {
        val current = _state.value
        val target = ChannelSwitchPolicy.nextTarget(current, delta)
        if (target == null) {
            BluetoothPttDiagLog.record(
                "PDC",
                "channelStep($delta) ignored net=${current.selectedNetwork} conn=${current.connectionStatus} tx=${current.isTransmitting}",
            )
            return
        }
        when (target) {
            is ChannelSwitchTarget.NrlGroupTarget -> {
                BluetoothPttDiagLog.record("PDC", "channelStep($delta) -> NRL #${target.group.id} ${target.group.name}")
                switchNrlGroupByKnob(target.group)
            }
            is ChannelSwitchTarget.DmrTalkgroupTarget -> {
                BluetoothPttDiagLog.record("PDC", "channelStep($delta) -> DMR TS${target.slot} TG${target.talkgroup.id}")
                dispatch(AppAction.SetDmrTalkgroup(slot = target.slot, id = target.talkgroup.id, name = target.talkgroup.name))
            }
            is ChannelSwitchTarget.FmoServerTarget -> {
                BluetoothPttDiagLog.record("PDC", "channelStep($delta) -> FMO ${target.server.name} (${target.server.host})")
                dispatch(AppAction.SelectFmoServer(target.server))
            }
        }
    }

    private fun switchNrlGroupByKnob(group: PttGroup) {
        if (nrlKnobSwitchJob == null) {
            nrlKnobRollbackGroup = _state.value.currentGroup
        }
        var previous = _state.value
        val reduced = _state.updateAndGet { state ->
            previous = state
            AppStateReducer.reduce(state, AppAction.JoinGroup(group))
        }
        if (sessionIdentity(previous) != sessionIdentity(reduced)) companionGeneration++
        repositories.settings.save(reduced)
        stopRecordPlayback()
        finishReceiving()
        receiver.reset()
        sfuReceiver.reset()
        sfuRecords.reset()
        publishCompanionSnapshot()

        val rollback = nrlKnobRollbackGroup
        nrlKnobSwitchJob?.cancel()
        nrlKnobSwitchJob = viewModelScope.launch {
            delay(350)
            nrlKnobSwitchJob = null
            nrlKnobRollbackGroup = null
            val latest = _state.value
            if (latest.selectedNetwork == NetworkMode.NRL &&
                latest.connectionStatus == ConnectionStatus.CONNECTED &&
                latest.currentGroup?.id == group.id
            ) {
                commitNrlGroupSwitch(
                    group = group,
                    isLoggedIn = latest.isLoggedIn,
                    callsign = latest.callsign,
                    ssid = latest.ssid,
                    rollbackGroup = rollback,
                )
            }
        }
    }

    private fun stopAllConnections(clearRestoreFlag: Boolean = true) {
        nrlKnobSwitchJob?.cancel()
        nrlKnobSwitchJob = null
        nrlKnobRollbackGroup = null
        companionGeneration++
        connectionJob?.cancel()
        connectionJob = null
        networkReconnectJob?.cancel()
        if (clearRestoreFlag) repositories.settings.setRestoreConnection(false)
        backgroundCoordinator.foreground()
        stopRecordPlayback()
        idleRelease?.close()
        idleRelease = null
        backgroundKeepAlive?.close()
        backgroundKeepAlive = null
        runCatching { (getApplication<Application>() as NrlApplication).audioEngine.silentKeepAliveDither = false }
        pttRequestGeneration++
        wearTxJob?.cancel()
        wearBridge.sendStop()
        activeTxAutoRelease = null
        tailJob?.cancel()
        pttToken = null
        receiver.reset()
        sfuReceiver.reset()
        sfuRecords.reset()
        sfuMixer.teardown()
        conferenceAudio.reset()
        speakerTimeout?.cancel()
        audio.stopTransmission()
        audio.stopPlayback()
        audio.resetOpusDecoder()
        cancelLiveTranscription()
        if (_state.value.showYaesu) {
            closeYaesu()
            update { it.copy(showYaesu = false) }
        }
        if (_state.value.rigModeActive) {
            rigManager.detach()
            update { it.copy(rigModeActive = false) }
        }
        nrlSession.disconnect()
        monitor.disconnect()
        saveDmrRecord(dmrRecords.finish())
        saveDmrRecord(dmrSlot1RxRecords.finish())
        saveDmrRecord(dmrSlot2RxRecords.finish())
        dmrActiveCalls.clear()
        dmrLifecycle.deactivate()
        dmrSession.disconnect()
        closeFmoRuntime()
        runCatching { getApplication<Application>().stopService(Intent(getApplication(), PttSessionService::class.java)) }
        update { it.copy(isTransmitting = false, activeSpeaker = null, dmrActiveCalls = emptyMap(), audioLevel = 0f, connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "", roomJoinedAt = null, speakerLevels = emptyList()) }
    }

    private fun aprsStateLabel(state: AprsConnectionState): String = when (state) {
        AprsConnectionState.DISCONNECTED -> "未连接"
        AprsConnectionState.CONNECTING -> "连接中"
        AprsConnectionState.CONNECTED -> "已连接"
        AprsConnectionState.LISTEN_ONLY -> "只读监听"
        AprsConnectionState.VERIFIED -> "已验证"
        AprsConnectionState.RECONNECTING -> "重连中"
    }

    private fun FmoDiscoveredServer.toUiModel() = com.nrlptt.pttapp.model.FmoServer(
        id = id,
        name = name.ifBlank { callsign },
        callsign = callsign,
        host = host,
        port = port,
        online = online,
        total = total,
        uid = uid?.toLong() ?: 0L,
        fingerprint = fingerprint?.let(FmoBase64Url::encode).orEmpty(),
        lastSeen = lastSeen,
        favorite = favorite,
    )

    private fun FmoDiscoveredUser.toUiModel() = FmoUser(
        callsign = callsign,
        uid = uid?.toLong(),
        name = name,
        country = country,
        subtype = subtype,
        rig = rig,
        antenna = antenna,
        frequencyMHz = frequencyMHz,
        height = height,
        latitude = latitude,
        longitude = longitude,
        statusText = statusText,
        comment = comment,
        lastSeen = lastSeen,
    )

    private fun syncFmoServerDirectory() {
        val list = fmoServerDirectory.snapshot().map { it.toUiModel() }
        if (list.isEmpty()) return
        val current = _state.value.fmoServer
        val selected = list.firstOrNull { it.id == current.id } ?: list.first()
        update { it.copy(fmoServers = list, fmoServer = selected) }
    }

    private fun switchFmoMqtt(server: com.nrlptt.pttapp.model.FmoServer) {
        disconnectFmoMqtt()
        val app = getApplication<Application>() as NrlApplication
        val identity = runCatching { app.fmoCertificateStore.validateIdentity(System.currentTimeMillis() / 1000) }.getOrNull()
        if (identity == null) {
            showError("请先在 FMO 设置中导入并校验完整四证")
            return
        }
        if (server.uid <= 0 || server.fingerprint.isBlank()) {
            showError("所选服务器缺少 UID 或证书指纹，请选择带证书广播的服务器")
            return
        }
        startFmoMqtt(server, identity)
    }

    private fun disconnectFmoMqtt() {
        fmoRxTimeout?.cancel()
        fmoRxTimeout = null
        saveFmoRecord(fmoRecords.finish(), fmoRecordSpeaker)
        fmoRecordSpeaker = ""
        fmoRxFrames = 0u
        val oldVoice: FmoVoiceSession?
        val oldMqtt: MqttClient?
        synchronized(fmoMqttLock) {
            oldVoice = fmoVoice
            fmoVoice = null
            oldMqtt = fmoMqtt
            fmoMqtt = null
        }
        oldVoice?.close()
        oldMqtt?.close()
        update {
            it.copy(
                connectionStatus = if (it.selectedNetwork == NetworkMode.FMO) ConnectionStatus.DISCONNECTED else it.connectionStatus,
                fmoMqttState = "未连接",
                fmoMqttDetail = "",
                activeSpeaker = if (it.selectedNetwork == NetworkMode.FMO) null else it.activeSpeaker,
                fmoActiveSpeakerUser = null,
                fmoActiveSpeakerUid = null,
                fmoActiveSpeakerCodec = "",
            )
        }
    }

    private fun currentAprsDistanceFilter(originOverride: AprsCoordinate? = null): AprsDistanceFilter {
        val origin = originOverride ?: _state.value.peers.firstOrNull { it.id == "self" }
            ?.takeIf { it.latitude.isFinite() && it.longitude.isFinite() }
            ?.let { AprsCoordinate(it.latitude, it.longitude) }
        return AprsDistanceFilter(origin = origin, maximumDistanceKm = _state.value.locationSettings.maximumDistanceKm)
    }

    private fun applyLocationLimits(settings: com.nrlptt.pttapp.location.LocationDisplaySettings) {
        val maxPerType = settings.maxDevicesPerType
        val distanceFilter = currentAprsDistanceFilter()
        fmoAprs?.updateMaxDevicesPerType(maxPerType)
        fmoAprs?.updateDistanceFilter(distanceFilter)
        val usersPruned = fmoUserDirectory.updateMaxCount(maxPerType)
        update { state ->
            val filtered = state.peers.filter { peer ->
                peer.id == "self" || peer.favorite || distanceFilter.allows(peer.latitude, peer.longitude)
            }
            val capped = applyPerNetworkPeerCap(filtered, maxPerType)
            state.copy(
                peers = capped,
                fmoUsers = if (usersPruned) fmoUserDirectory.snapshot().map { it.toUiModel() } else state.fmoUsers,
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repositories.location.pruneExpired(maxPerNetwork = maxPerType) }
        }
    }

    private fun applyPerNetworkPeerCap(peers: List<LocationPeer>, maxPerNetwork: Int): List<LocationPeer> {
        val cap = maxPerNetwork.coerceIn(
            com.nrlptt.pttapp.location.LocationDisplaySettings.MIN_DEVICES_PER_TYPE,
            com.nrlptt.pttapp.location.LocationDisplaySettings.MAX_DEVICES_PER_TYPE,
        )
        val counts = HashMap<String, Int>(4)
        val result = ArrayList<LocationPeer>(peers.size.coerceAtMost(cap * 3 + 64))
        // Keep self & favorites unconditionally, then most-recent peers up to cap per network.
        val sorted = peers.sortedWith(
            compareByDescending<LocationPeer> { it.id == "self" }
                .thenByDescending { it.favorite }
                .thenByDescending { it.lastSeen },
        )
        for (peer in sorted) {
            if (peer.id == "self" || peer.favorite) {
                result += peer
                continue
            }
            val key = peer.networkLabel.ifBlank { peer.network.name }.uppercase()
            val count = counts[key] ?: 0
            if (count < cap) {
                counts[key] = count + 1
                result += peer
            }
        }
        return result
    }

    private fun ingestAprsSnapshot(snapshot: AprsSnapshot, reconcileServersWithProbe: Boolean) {
        val nowMs = System.currentTimeMillis()
        val settings = _state.value.locationSettings
        val maxPerType = settings.maxDevicesPerType
        val distanceFilter = currentAprsDistanceFilter()

        val dirtyPeersLocal = ArrayList<LocationPeer>()
        val dirtyFmoLocal = ArrayList<FmoDiscoveredUser>()

        // 1. Reconcile FMO user directory (shared device metadata for QSO peer lookup).
        val directoryUsers = if (snapshot.clients.isNotEmpty()) {
            fmoUserDirectory.reconcile(snapshot.clients, nowMs)
        } else {
            emptyList()
        }
        if (directoryUsers.isNotEmpty()) {
            synchronized(peerPersistLock) {
                for (user in directoryUsers) {
                    val key = "FMO:${user.key}"
                    val prevSeen = lastPersistedPeerSeen[key] ?: -1L
                    if (user.lastSeen > prevSeen) {
                        pendingDirtyFmoUsers[user.key] = user
                        dirtyFmoLocal += user
                    }
                }
            }
        }

        // 2. Reconcile FMO server directory.
        val directoryServers = if (snapshot.servers.isNotEmpty()) {
            fmoServerDirectory.reconcile(snapshot.servers, nowMs)
        } else {
            emptyList()
        }
        val uiServers = directoryServers.map { it.toUiModel() }

        // 3. O(N) incremental merge of map peers & O(1) track updates ONLY for self/favorite/visibleTrackIds.
        val incomingDevices = snapshot.devices
        update { state ->
            val visibleTracks = state.visibleTrackIds
            val mergedPeers = LinkedHashMap<String, LocationPeer>(state.peers.size + 64)
            state.peers.forEach { mergedPeers[it.id] = it }

            var mutableTracks: MutableMap<String, List<TrackSample>>? = null
            for (device in incomingDevices) {
                if (!device.latitude.isFinite() || !device.longitude.isFinite() ||
                    device.latitude !in -90.0..90.0 || device.longitude !in -180.0..180.0
                ) continue
                val existing = mergedPeers[device.id]
                val isFavorite = existing?.favorite == true
                if (!isFavorite && !distanceFilter.allows(device.latitude, device.longitude)) continue
                if (existing != null && existing.lastSeen >= device.lastSeen) continue

                val network = if (device.network.name == "FMO") NetworkMode.FMO else NetworkMode.NRL
                val peer = LocationPeer(
                    id = device.id,
                    callsign = device.callsign,
                    latitude = device.latitude,
                    longitude = device.longitude,
                    network = network,
                    lastSeen = device.lastSeen,
                    comment = device.detail.orEmpty().ifBlank { existing?.comment.orEmpty() },
                    favorite = isFavorite,
                    networkLabel = device.network.name,
                    deviceKind = device.deviceKind.name,
                    rawPacket = device.rawPacket.orEmpty().ifBlank { existing?.rawPacket.orEmpty() },
                    symbol = device.symbol.orEmpty().ifBlank { existing?.symbol.orEmpty() },
                )
                mergedPeers[peer.id] = peer
                dirtyPeersLocal += peer

                // Only record track history for peers the user is actively tracking or favorited (eliminates O(N^2) map copies!).
                if (isFavorite || peer.id in visibleTracks) {
                    val tracksMap = mutableTracks ?: state.tracks.toMutableMap().also { mutableTracks = it }
                    val prevList = tracksMap[peer.id].orEmpty()
                    val lastPoint = prevList.lastOrNull()
                    if (lastPoint == null || lastPoint.timestamp != peer.lastSeen) {
                        val nextList = if (prevList.size >= 500) prevList.drop(prevList.size - 499) + TrackSample(peer.latitude, peer.longitude, peer.lastSeen)
                        else prevList + TrackSample(peer.latitude, peer.longitude, peer.lastSeen)
                        tracksMap[peer.id] = nextList
                    }
                }
            }

            val nextPeers = if (dirtyPeersLocal.isNotEmpty()) {
                applyPerNetworkPeerCap(mergedPeers.values.toList(), maxPerType)
            } else {
                state.peers
            }
            val selectedServer = FmoAutoConnectPolicy.selectDisplayServer(
                servers = uiServers,
                current = state.fmoServer,
                lastConnectedServerId = repositories.settings.lastConnectedFmoServerId(),
                probeStates = state.fmoServerProbeStates,
                preferCurrentOverLastConnected = true,
            )

            val refreshedSpeaker = state.activeSpeaker
                ?.takeIf { state.selectedNetwork == NetworkMode.FMO && directoryUsers.isNotEmpty() }
                ?.let { speaker ->
                    fmoUserDirectory.resolve(speaker, state.fmoActiveSpeakerUid?.takeIf { it > 0L }?.toULong())?.toUiModel()
                } ?: state.fmoActiveSpeakerUser

            state.copy(
                peers = nextPeers,
                tracks = mutableTracks ?: state.tracks,
                fmoUsers = if (directoryUsers.isNotEmpty()) directoryUsers.map { it.toUiModel() } else state.fmoUsers,
                fmoServers = if (uiServers.isNotEmpty()) uiServers else state.fmoServers,
                fmoServer = selectedServer,
                fmoActiveSpeakerUser = refreshedSpeaker,
            )
        }

        if (dirtyPeersLocal.isNotEmpty()) {
            synchronized(peerPersistLock) {
                for (peer in dirtyPeersLocal) {
                    pendingDirtyPeers[peer.id] = peer
                }
            }
        }
        if (dirtyPeersLocal.isNotEmpty() || dirtyFmoLocal.isNotEmpty()) {
            flushDirtyPeersThrottled()
        }
        if (directoryServers.isNotEmpty()) {
            fmoDirectoryStore.scheduleSave(directoryServers)
            if (reconcileServersWithProbe) {
                fmoProbeCoordinator.reconcile(directoryServers)
                attemptFmoAutoConnect()
            }
        }
    }

    private fun connectFmoAprsOnly() {
        if (fmoAprs != null) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (fmoAprs != null) return@launch
                val aprsCallsign = _state.value.fmoCallsign.ifBlank { _state.value.callsign.ifBlank { "N0CALL" } }
                val aprs = AprsClient(
                    configuration = AprsClientConfiguration("rotate.aprs2.net", com.nrlptt.pttapp.security.fmo.FmoIdentity(aprsCallsign, 0u), _state.value.fmoSsid.coerceIn(0, 15)),
                    maxDevicesPerType = _state.value.locationSettings.maxDevicesPerType,
                    initialDistanceFilter = currentAprsDistanceFilter(),
                    snapshotThrottleMs = 800L,
                )
                fmoAprs = aprs
                viewModelScope.launch(Dispatchers.IO) {
                    aprs.snapshot.collect { snapshot ->
                        if (fmoAprs !== aprs) return@collect
                        ingestAprsSnapshot(snapshot, reconcileServersWithProbe = false)
                    }
                }
                aprs.connect(readOnly = true)
            }.onFailure { android.util.Log.w("NRL", "connectFmoAprsOnly failed", it) }
        }
    }

    private fun flushDirtyPeersThrottled(force: Boolean = false) {
        val nowMs = System.currentTimeMillis()
        if (!force && nowMs - lastAprsPersistMs < 5_000L) return
        val (peersBatch, fmoBatch) = synchronized(peerPersistLock) {
            if (pendingDirtyPeers.isEmpty() && pendingDirtyFmoUsers.isEmpty()) return
            lastAprsPersistMs = nowMs
            val peers = pendingDirtyPeers.values.toList()
            val fmo = pendingDirtyFmoUsers.values.toList()
            peers.forEach { lastPersistedPeerSeen[it.id] = it.lastSeen }
            fmo.forEach { lastPersistedPeerSeen["FMO:${it.key}"] = maxOf(lastPersistedPeerSeen["FMO:${it.key}"] ?: 0L, it.lastSeen) }
            pendingDirtyPeers.clear()
            pendingDirtyFmoUsers.clear()
            peers to fmo
        }
        val favIds = _state.value.peers.asSequence().filter { it.favorite }.map(LocationPeer::id).toSet()
        val maxPerType = _state.value.locationSettings.maxDevicesPerType
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (peersBatch.isNotEmpty()) repositories.location.savePeers(peersBatch, fmoUserDirectory::resolve)
                if (fmoBatch.isNotEmpty()) repositories.location.saveFmoUsers(fmoBatch, favIds)
                repositories.location.pruneExpired(nowMs, maxPerNetwork = maxPerType)
            }.onFailure { android.util.Log.w("NRL", "Failed to persist dirty APRS/FMO peers", it) }
        }
    }

    private fun connectFmo() {
        fmoManualDisconnect = false
        closeFmoRuntime()
        update { it.copy(errorMessage = null, fmoAprsReaderState = "连接中", fmoMqttState = "未连接", fmoMqttDetail = "") }
        fmoConnectJob = viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val app = getApplication<Application>() as NrlApplication
                val validIdentity = runCatching { app.fmoCertificateStore.validateIdentity(System.currentTimeMillis() / 1000) }.getOrNull()
                val hasCert = validIdentity != null
                val aprsIdentity = validIdentity ?: com.nrlptt.pttapp.security.fmo.FmoIdentity("N0CALL", 0u)
                if (_state.value.selectedNetwork != NetworkMode.FMO) return@launch
                update {
                    it.copy(
                        fmoHasValidCertificate = hasCert,
                        fmoCallsign = validIdentity?.callsign ?: it.fmoCallsign,
                        fmoAprsUplinkState = if (hasCert) "连接中" else "只读模式",
                    )
                }
                val aprs = AprsClient(
                    configuration = AprsClientConfiguration("rotate.aprs2.net", aprsIdentity, _state.value.fmoSsid.coerceIn(0, 15)),
                    maxDevicesPerType = _state.value.locationSettings.maxDevicesPerType,
                    initialDistanceFilter = currentAprsDistanceFilter(),
                    snapshotThrottleMs = 800L,
                )
                fmoAprs = aprs
                fmoBeaconSender = FmoBeaconSender(aprs)
                viewModelScope.launch {
                    aprs.state.collect { aprsState ->
                        if (fmoAprs !== aprs) return@collect
                        update {
                            it.copy(
                                fmoAprsReaderState = aprsStateLabel(aprsState.reader),
                                fmoAprsUplinkState = if (it.fmoHasValidCertificate) aprsStateLabel(aprsState.uplink) else "只读模式",
                                fmoAprsReaderError = aprsState.readerError,
                                fmoAprsUplinkError = aprsState.uplinkError,
                            )
                        }
                    }
                }
                viewModelScope.launch(Dispatchers.IO) {
                    aprs.snapshot.collect { snapshot ->
                        if (fmoAprs !== aprs) return@collect
                        ingestAprsSnapshot(snapshot, reconcileServersWithProbe = true)
                    }
                }
                aprs.connect(readOnly = !hasCert)
                if (validIdentity != null && fmoAprs === aprs) {
                    attemptFmoAutoConnect(identityOverride = validIdentity)
                    viewModelScope.launch {
                        while (isActive && fmoAprs === aprs) {
                            delay(15_000)
                            val config = _state.value.fmoBeacon
                            val sender = fmoBeaconSender
                            val last = sender?.lastSentAt
                            val elapsed = last?.let { System.currentTimeMillis() / 1000 - it } ?: Long.MAX_VALUE
                            if (config.enabled && sender != null && elapsed >= maxOf(60, config.intervalSeconds)) {
                                runCatching { sender.sendNow(config, validIdentity, _state.value.fmoSsid.coerceIn(0, 15), FmoCertificateBeaconCredentials(app.fmoCertificateStore)) }
                            }
                        }
                    }
                }
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                android.util.Log.e("NRL", "connectFmo failed", error)
                update { it.copy(fmoAprsReaderState = "连接失败", fmoAprsReaderError = error.message) }
            }
        }
    }

    private fun attemptFmoAutoConnect(
        identityOverride: com.nrlptt.pttapp.security.fmo.FmoIdentity? = null,
        probeStatesOverride: Map<String, FmoServerProbeStatus>? = null,
    ) {
        if (isShutdown || fmoManualDisconnect) return
        val currentState = _state.value
        if (currentState.selectedNetwork != NetworkMode.FMO || fmoMqtt != null) return
        val probeStates = probeStatesOverride ?: currentState.fmoServerProbeStates
        val target = FmoAutoConnectPolicy.selectAutoConnectTarget(
            servers = currentState.fmoServers,
            current = currentState.fmoServer,
            lastConnectedServerId = repositories.settings.lastConnectedFmoServerId(),
            probeStates = probeStates,
        ) ?: return
        val identity = identityOverride ?: run {
            val store = (getApplication<Application>() as NrlApplication).fmoCertificateStore
            runCatching { store.validateIdentity(System.currentTimeMillis() / 1000) }.getOrNull()
        } ?: return
        if (_state.value.selectedNetwork != NetworkMode.FMO || fmoManualDisconnect) return
        startFmoMqtt(target, identity)
    }

    private fun startFmoMqtt(server: com.nrlptt.pttapp.model.FmoServer, identity: com.nrlptt.pttapp.security.fmo.FmoIdentity) {
        if (server.uid <= 0 || server.fingerprint.isBlank()) return
        val app = getApplication<Application>() as NrlApplication
        var mqtt: MqttClient? = null
        var voice: FmoVoiceSession? = null
        try {
            val fingerprint = FmoBase64Url.decode(server.fingerprint)
            val serverIdentity = FmoServerIdentity(server.callsign, server.uid.toULong(), server.host, server.port.toULong(), fingerprint)
            val store = app.fmoCertificateStore
            synchronized(fmoMqttLock) {
                if (fmoMqtt != null) return
                val createdMqtt = MqttClient()
                val createdVoice = FmoVoiceSession(createdMqtt, identity)
                fmoMqtt = createdMqtt
                fmoVoice = createdVoice
                mqtt = createdMqtt
                voice = createdVoice
            }
            val activeMqtt = mqtt ?: return
            val activeVoice = voice ?: return
            update { it.copy(fmoServer = server) }
            activeVoice.onPcm = { samples ->
                runCatching {
                    WearAudioBus.playback?.invoke(samples)
                    audio.playFmo(samples)
                    fmoRecords.append(samples)
                    fmoRxTimeout?.cancel()
                    fmoRxTimeout = viewModelScope.launch {
                        delay(2000)
                        saveFmoRecord(fmoRecords.finish(), fmoRecordSpeaker)
                        fmoRecordSpeaker = ""
                        update {
                            it.copy(
                                activeSpeaker = null,
                                audioLevel = 0f,
                                fmoActiveSpeakerUser = null,
                                fmoActiveSpeakerUid = null,
                                fmoActiveSpeakerCodec = "",
                            )
                        }
                    }
                }.onFailure { android.util.Log.w("NRL", "FMO PCM callback failed", it) }
            }
            viewModelScope.launch {
                activeMqtt.state.collect { status ->
                    if (fmoMqtt !== activeMqtt) return@collect
                    if (_state.value.selectedNetwork == NetworkMode.FMO) {
                        val mapped = when (status) {
                            MqttConnectionState.Connected -> ConnectionStatus.CONNECTED
                            MqttConnectionState.Connecting -> ConnectionStatus.CONNECTING
                            MqttConnectionState.Disconnected -> ConnectionStatus.DISCONNECTED
                            is MqttConnectionState.Failed -> ConnectionStatus.ERROR
                        }
                        val mqttLabel = when (status) {
                            MqttConnectionState.Connected -> "已连接"
                            MqttConnectionState.Connecting -> "连接中"
                            MqttConnectionState.Disconnected -> "未连接"
                            is MqttConnectionState.Failed -> "连接失败"
                        }
                        val detail = if (status is MqttConnectionState.Failed) status.reason else "${server.host}:${server.port}"
                        if (status == MqttConnectionState.Connected) {
                            repositories.settings.setLastConnectedFmoServerId(server.id)
                            fmoServerDirectory.snapshot().firstOrNull { it.id == server.id }?.let {
                                fmoProbeCoordinator.markConnectable(it)
                            }
                            startSessionForegroundService()
                        }
                        update {
                            it.copy(
                                connectionStatus = mapped,
                                statusMessage = "",
                                fmoMqttState = mqttLabel,
                                fmoMqttDetail = detail,
                            )
                        }
                    }
                }
            }
            viewModelScope.launch {
                activeVoice.statistics.collect { stats ->
                    if (fmoVoice !== activeVoice) return@collect
                    if (stats.rxFrames > fmoRxFrames) {
                        if (fmoRecordSpeaker != stats.activeSpeaker) {
                            saveFmoRecord(fmoRecords.finish(), fmoRecordSpeaker)
                            saveFmoRecord(
                                fmoRecords.start(
                                    stats.activeUid.toLong(),
                                    0,
                                    0,
                                    false,
                                    recordAudio = _state.value.isRecordingEnabled(NetworkMode.FMO),
                                ),
                                stats.activeSpeaker,
                            )
                            fmoRecordSpeaker = stats.activeSpeaker
                        }
                        fmoRxFrames = stats.rxFrames
                        val resolvedPeer = fmoUserDirectory.resolve(stats.activeSpeaker, stats.activeUid)
                        val resolvedUid = stats.activeUid.toLong().takeIf { it > 0L } ?: resolvedPeer?.uid?.toLong()
                        val codecLabel = stats.rxCodec?.name.orEmpty()
                        val level = audio.outputLevel(com.nrlptt.pttapp.audio.AudioSource.FMO).coerceIn(0.15f, 1f)
                        update {
                            it.copy(
                                activeSpeaker = stats.activeSpeaker,
                                audioLevel = level,
                                fmoActiveSpeakerUser = resolvedPeer?.toUiModel(),
                                fmoActiveSpeakerUid = resolvedUid,
                                fmoActiveSpeakerCodec = codecLabel,
                            )
                        }
                    }
                }
            }
            viewModelScope.launch {
                activeMqtt.incomingPackets.collect { (topic, payload) ->
                    runCatching {
                        if (topic.startsWith("FMO/QSO/UID/")) {
                            fmoQso.ingestIncoming(topic, payload, identity.uid, identity.callsign) { callsign ->
                                fmoUserDirectory.resolve(callsign)?.uid
                                    ?: _state.value.fmoServers.firstOrNull { it.callsign.equals(callsign, true) }?.uid?.toULong()
                            }
                            update { it.copy(fmoQsoRecords = fmoQso.recordsSnapshot(), fmoPendingQso = fmoQso.pendingIncoming) }
                        }
                    }.onFailure { android.util.Log.w("NRL", "FMO QSO ingest failed", it) }
                }
            }
            val configuration = MqttConfiguration(
                host = server.host, port = server.port, identity = identity, serverCallsign = server.callsign,
                credentials = { role ->
                    val password = FmoProtocol.mqttPassword(
                        store.load(com.nrlptt.pttapp.security.fmo.FmoCertificateSlot.USER),
                        store.load(com.nrlptt.pttapp.security.fmo.FmoCertificateSlot.INTERMEDIATE),
                        FmoBase64Url.encode(store.load(com.nrlptt.pttapp.security.fmo.FmoCertificateSlot.DEVICE_KEY)),
                        serverIdentity, role, (System.currentTimeMillis() / 1000).toULong(),
                    )
                    MqttCredentials(identity.callsign, password)
                },
            )
            activeMqtt.connect(configuration)
        } catch (error: Throwable) {
            synchronized(fmoMqttLock) {
                if (fmoVoice === voice) fmoVoice = null
                if (fmoMqtt === mqtt) fmoMqtt = null
            }
            voice?.close()
            mqtt?.close()
            update {
                it.copy(
                    connectionStatus = if (it.selectedNetwork == NetworkMode.FMO) ConnectionStatus.ERROR else it.connectionStatus,
                    statusMessage = if (it.selectedNetwork == NetworkMode.FMO) "" else it.statusMessage,
                    fmoMqttState = "连接失败",
                    fmoMqttDetail = error.message ?: "FMO 配置无效",
                )
            }
        }
    }

    private fun saveFmoRecord(recorded: DmrRecordedTransmission?, speaker: String = fmoRecordSpeaker) {
        if (recorded == null) return
        val current = _state.value
        val callsign = if (recorded.isSelf) current.fmoCallsign else speaker.ifBlank { "UID ${recorded.sourceId}" }
        val resolvedPeer = if (recorded.isSelf) {
            null
        } else {
            fmoUserDirectory.resolve(speaker, recorded.sourceId.takeIf { it > 0L }?.toULong())
        }
        val deviceInfo = resolvedPeer?.deviceSummary?.takeIf { it.isNotBlank() } ?: "FMO UID ${recorded.sourceId}"
        val peerQth = resolvedPeer?.locationSummary.orEmpty()
        val record = CallRecord(
            id = recorded.id, callsign = callsign,
            startedAt = recorded.startedAt, durationSeconds = recorded.durationSeconds, codec = "FMO PCM",
            network = NetworkMode.FMO, server = current.fmoServer.host, dmrId = recorded.sourceId.toString(),
            deviceName = deviceInfo, qth = peerQth, isSelf = recorded.isSelf,
        )
        val path = if (current.isRecordingEnabled(NetworkMode.FMO) && recorded.pcm.isNotEmpty()) {
            repositories.history.savePcm(record.id, recorded.pcm)
        } else null
        val saved = record.copy(audioFile = path)
        update { state ->
            val sameServer = { item: CallRecord -> item.network == NetworkMode.FMO && item.server == saved.server }
            val retained = (state.records.filter(sameServer) + saved).takeLast(30)
            state.copy(records = state.records.filterNot(sameServer) + retained)
        }
        persistHistory()
    }

    private fun closeFmoRuntime() {
        fmoConnectJob?.cancel()
        fmoConnectJob = null
        fmoServerSwitchJob?.cancel()
        fmoServerSwitchJob = null
        fmoRxTimeout?.cancel()
        fmoRxTimeout = null
        saveFmoRecord(fmoRecords.finish(), fmoRecordSpeaker)
        fmoRecordSpeaker = ""
        fmoRxFrames = 0u
        val oldVoice: FmoVoiceSession?
        val oldMqtt: MqttClient?
        synchronized(fmoMqttLock) {
            oldVoice = fmoVoice
            fmoVoice = null
            oldMqtt = fmoMqtt
            fmoMqtt = null
        }
        oldVoice?.close()
        oldMqtt?.close()
        fmoAprs?.close()
        fmoAprs = null
        fmoBeaconSender = null
    }

    private fun startWearTransmission() {
        if (_state.value.isTransmitting) return
        val current = _state.value
        when (current.selectedNetwork) {
            NetworkMode.NRL -> viewModelScope.launch {
                runCatching {
                    val token = nrlSession.requestPtt { true } ?: return@launch
                    pttToken = token
                    transmitStartedAt = System.currentTimeMillis()
                    transmitAudio = ByteArrayOutputStream()
                    transmitFrameCount = 0
                    val opus = current.currentGroup?.isSfu == true
                    transmitCodec = if (opus) AudioCodec.OPUS.label else AudioCodec.G711.label
                    val encoder = if (opus) NativeOpusCodec() else null
                    update { it.copy(isTransmitting = true) }
                    wearTxJob = viewModelScope.launch(Dispatchers.IO) {
                        try {
                            WearAudioBus.pcm.collect { samples ->
                                runCatching {
                                    if (opus) {
                                        val frame = encoder!!.encode(samples)
                                        if (nrlSession.sendOpusFrame(token, frame)) {
                                            transmitFrameCount++
                                            if (_state.value.isRecordingEnabled(NetworkMode.NRL)) OpusRecording.appendFrame(transmitAudio, frame)
                                        }
                                    } else {
                                        val frame = g711.encode(TailToneEncoder.downsampleTo8k(samples))
                                        if (nrlSession.sendVoiceFrame(token, frame)) {
                                            transmitFrameCount++
                                            if (_state.value.isRecordingEnabled(NetworkMode.NRL)) transmitAudio.write(frame)
                                        }
                                    }
                                }
                            }
                        } finally {
                            runCatching { encoder?.close() }
                        }
                    }
                }.onFailure {
                    update { it.copy(isTransmitting = false, audioLevel = 0f) }
                    showError(it.message ?: "手表发射失败")
                }
            }
            NetworkMode.DMR -> {
                if (!dmrSession.startPtt()) return
                saveDmrRecord(
                    dmrRecords.start(
                        current.dmr.dmrId.toLong(),
                        current.dmr.slot,
                        current.dmr.currentTalkgroup.toLong(),
                        true,
                        recordAudio = current.isRecordingEnabled(NetworkMode.DMR),
                    ),
                )
                update { it.copy(isTransmitting = true) }
                wearTxJob = viewModelScope.launch(Dispatchers.IO) {
                    WearAudioBus.pcm.collect { samples ->
                        runCatching {
                            val pcm = TailToneEncoder.downsampleTo8k(samples)
                            dmrSession.appendPcm(pcm)
                            dmrRecords.append(pcm)
                        }
                    }
                }
            }
            NetworkMode.FMO -> {
                val voice = fmoVoice ?: return
                runCatching {
                    voice.startPtt()
                    update { it.copy(isTransmitting = true) }
                    wearTxJob = viewModelScope.launch(Dispatchers.IO) {
                        WearAudioBus.pcm.collect { samples ->
                            runCatching {
                                val pcm = TailToneEncoder.downsampleTo8k(samples)
                                voice.feedPcm(pcm)
                                fmoRecords.append(pcm)
                            }
                        }
                    }
                }.onFailure {
                    update { it.copy(isTransmitting = false, audioLevel = 0f) }
                    showError(it.message ?: "FMO 手表发射失败")
                }
            }
        }
    }

    private fun armBluetoothTxAutoReleaseIfNeeded() {
        val app = getApplication<Application>() as NrlApplication
        val now = android.os.SystemClock.elapsedRealtime()
        val btMediaTriggered = bluetoothPtt.lastBluetoothMediaPttDownAtMs > 0L &&
            (now - bluetoothPtt.lastBluetoothMediaPttDownAtMs) < 1_800L
        val routeType = app.audioRoutes.activeRoute.type
        val selectedType = app.audioRoutes.selectedMode
        val isScoVoiceRoute = routeType == com.nrlptt.pttapp.audio.AudioOutputRoute.BLUETOOTH_HFP ||
            routeType == com.nrlptt.pttapp.audio.AudioOutputRoute.BLUETOOTH_BLE_AUDIO ||
            selectedType == com.nrlptt.pttapp.audio.AudioOutputRoute.BLUETOOTH_HFP ||
            selectedType == com.nrlptt.pttapp.audio.AudioOutputRoute.BLUETOOTH_BLE_AUDIO
        activeTxAutoRelease = if (btMediaTriggered && isScoVoiceRoute && pttKeyStore.isBtHfpAutoReleaseEnabled()) {
            com.nrlptt.pttapp.audio.BluetoothTxSilenceDetector(
                startedAtMs = now,
                silenceHoldMs = pttKeyStore.btHfpSilenceReleaseMs(),
            )
        } else {
            null
        }
    }

    private fun handleTxCaptureLevel(level: Float) {
        update { it.copy(audioLevel = level) }
        val detector = activeTxAutoRelease ?: return
        if (detector.onLevel(level, android.os.SystemClock.elapsedRealtime())) {
            activeTxAutoRelease = null
            viewModelScope.launch(Dispatchers.Main.immediate) {
                if (_state.value.isTransmitting) {
                    dispatch(AppAction.PttUp)
                }
            }
        }
    }

    private fun startTransmission() {
        backgroundCoordinator.activity()
        idleRelease?.cancel()
        val request = ++pttRequestGeneration
        activeTxAutoRelease = null
        tailJob?.cancel()
        pttToken?.let(nrlSession::stopPtt)
        pttToken = null
        val current = _state.value
        if (ContextCompat.checkSelfPermission(getApplication(), Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            update { it.copy(isTransmitting = false, audioLevel = 0f) }
            val networkLabel = when (current.selectedNetwork) {
                NetworkMode.DMR -> "DMR"
                NetworkMode.FMO -> "FMO"
                NetworkMode.NRL -> null
            }
            showError(com.nrlptt.pttapp.audio.MicrophoneErrorFormatter.format(networkLabel = networkLabel, hasRecordPermission = false))
            return
        }
        armBluetoothTxAutoReleaseIfNeeded()
        if (current.selectedNetwork == NetworkMode.DMR) {
            startDmrTransmission(current, request)
            return
        }
        if (current.selectedNetwork == NetworkMode.FMO) {
            startFmoTransmission(current, request)
            return
        }
        if (current.selectedNetwork != NetworkMode.NRL) {
            update { it.copy(isTransmitting = false, audioLevel = 0f) }
            showError("当前协议的语音编码器尚未就绪")
            return
        }
        if (!current.isGuestMode && !current.isLoggedIn) {
            update { it.copy(isTransmitting = false, audioLevel = 0f) }
            showError("请先登录或使用访客呼号")
            return
        }
        val nrlState = nrlSession.state.value.connection
        if (current.connectionStatus == ConnectionStatus.DISCONNECTED ||
            nrlState == com.nrlptt.pttapp.network.NrlConnectionState.DISCONNECTED ||
            nrlState == com.nrlptt.pttapp.network.NrlConnectionState.ERROR
        ) {
            connectCurrentNetwork()
        }
        val effectiveCodec = when {
            current.currentGroup?.isConference == true -> AudioCodec.G711
            current.currentGroup?.isSfu == true -> AudioCodec.OPUS
            else -> current.txCodec
        }
        transmitCodec = effectiveCodec.label
        update { it.copy(txCodec = effectiveCodec) }
        viewModelScope.launch {
            val activeConnect = connectionJob
            if (activeConnect != null && activeConnect.isActive) {
                withTimeoutOrNull(3_000L) { activeConnect.join() }
            }
            if (request != pttRequestGeneration || !_state.value.isTransmitting) return@launch
            val token = nrlSession.requestPtt { true }
            if (token == null || request != pttRequestGeneration || !_state.value.isTransmitting) {
                token?.let(nrlSession::stopPtt)
                val stillHolding = request == pttRequestGeneration && _state.value.isTransmitting
                update { it.copy(isTransmitting = false, audioLevel = 0f) }
                if (stillHolding && token == null) {
                    showError("NRL 未连接，无法发射，请检查网络或服务器连接")
                }
                return@launch
            }
            pttToken = token
            suppressMonitorAudioUntilMs = Long.MAX_VALUE
            transmitStartedAt = System.currentTimeMillis()
            transmitAudio = ByteArrayOutputStream()
            transmitFrameCount = 0
            runCatching {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    (getApplication<Application>() as NrlApplication).audioRoutes.refresh()
                    if (effectiveCodec == AudioCodec.OPUS) {
                        audio.startOpusTransmission(
                            onFrame = { frame ->
                                if (nrlSession.sendOpusFrame(token, frame)) {
                                    transmitFrameCount++
                                    if (_state.value.isRecordingEnabled(NetworkMode.NRL)) OpusRecording.appendFrame(transmitAudio, frame)
                                }
                            },
                            onLevel = { level -> handleTxCaptureLevel(level) },
                        )
                    } else {
                        audio.startTransmission(
                            onFrame = { frame ->
                                if (nrlSession.sendVoiceFrame(token, frame)) {
                                    transmitFrameCount++
                                    if (_state.value.isRecordingEnabled(NetworkMode.NRL)) transmitAudio.write(frame)
                                }
                            },
                            onLevel = { level -> handleTxCaptureLevel(level) },
                        )
                    }
                }
                if (request != pttRequestGeneration || !_state.value.isTransmitting) {
                    audio.stopTransmission()
                    nrlSession.stopPtt(token)
                    if (pttToken == token) pttToken = null
                    suppressMonitorAudioUntilMs = System.currentTimeMillis() + 600L
                    restorePlaybackAfterTransmission()
                    return@launch
                }
                startSessionForegroundService(PttSessionService.ACTION_REFRESH)
            }.onFailure { error ->
                nrlSession.stopPtt(token)
                pttToken = null
                suppressMonitorAudioUntilMs = System.currentTimeMillis() + 600L
                update { it.copy(isTransmitting = false, audioLevel = 0f) }
                val hasMic = ContextCompat.checkSelfPermission(getApplication(), Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                showError(com.nrlptt.pttapp.audio.MicrophoneErrorFormatter.format(error = error, hasRecordPermission = hasMic))
            }
        }
    }

    private fun startDmrTransmission(current: AppUiState, request: Long) {
        if (current.connectionStatus != ConnectionStatus.CONNECTED || !current.dmr.isConfigured) {
            update { it.copy(isTransmitting = false, audioLevel = 0f) }
            showError("请先连接 DMR 服务器")
            return
        }
        if (!audio.canTransmit) runCatching { (getApplication<Application>() as NrlApplication).audioEngine.start() }
        if (!audio.canTransmit) {
            update { it.copy(isTransmitting = false, audioLevel = 0f) }
            showError("当前音频设备无法启动麦克风")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val selection = current.tailToneSelections[NetworkMode.DMR]
                val clip = if (selection?.enabled == true) current.tailTones.firstOrNull { it.id == selection.selectedClipId } else null
                val tailFrames = clip?.let { tone ->
                    val samples = TailToneEncoder.downsampleTo8k(tailToneSamples(tone))
                    NativeAmbePlusCodec().use { codec -> TailToneEncoder.ambeFrames(samples, codec) }
                }.orEmpty()
                if (request != pttRequestGeneration || _state.value.selectedNetwork != NetworkMode.DMR) return@launch
                audio.stopSource(com.nrlptt.pttapp.audio.AudioSource.DMR)
                if (!dmrSession.startPtt()) {
                    update { it.copy(isTransmitting = false, audioLevel = 0f) }
                    showError("无法开始 DMR 发射")
                    return@launch
                }
                dmrSession.setTailToneFrames(tailFrames)
                dmrLifecycle.startPtt()
                saveDmrRecord(
                    dmrRecords.start(
                        current.dmr.dmrId.toLong(),
                        current.dmr.slot,
                        current.dmr.currentTalkgroup.toLong(),
                        isSelf = true,
                        recordAudio = current.isRecordingEnabled(NetworkMode.DMR),
                    ),
                )
                if (request != pttRequestGeneration) {
                    dmrSession.stopPtt()
                    dmrLifecycle.stopPtt()
                    saveDmrRecord(dmrRecords.finish())
                    restorePlaybackAfterTransmission()
                    return@launch
                }
                transmitCodec = "AMBE+"
                audio.startPcmTransmission(
                    onPcm = { samples ->
                        dmrSession.appendPcm(samples)
                        dmrRecords.append(samples)
                    },
                    onLevel = { level -> handleTxCaptureLevel(level) },
                )
                if (request != pttRequestGeneration || !_state.value.isTransmitting) {
                    audio.stopTransmission()
                    dmrSession.stopPtt()
                    dmrLifecycle.stopPtt()
                    saveDmrRecord(dmrRecords.finish())
                    restorePlaybackAfterTransmission()
                    return@launch
                }
                startSessionForegroundService(PttSessionService.ACTION_REFRESH)
            } catch (error: Exception) {
                audio.stopTransmission()
                dmrSession.stopPtt()
                dmrLifecycle.stopPtt()
                saveDmrRecord(dmrRecords.finish())
                update { it.copy(isTransmitting = false, audioLevel = 0f) }
                restorePlaybackAfterTransmission()
                val hasMic = ContextCompat.checkSelfPermission(getApplication(), Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                showError(com.nrlptt.pttapp.audio.MicrophoneErrorFormatter.format(networkLabel = "DMR", error = error, hasRecordPermission = hasMic))
            }
        }
    }

    private fun finishDmrTransmission() {
        activeTxAutoRelease = null
        if (!audio.isTransmitting && !_state.value.isTransmitting && !dmrSession.isTransmitting) return
        audio.stopTransmission()
        saveDmrRecord(dmrRecords.finish())
        dmrSession.stopPtt()
        dmrLifecycle.stopPtt()
        update { it.copy(isTransmitting = false, audioLevel = 0f) }
        restorePlaybackAfterTransmission()
        scheduleBackgroundIdleRelease()
        startSessionForegroundService(PttSessionService.ACTION_REFRESH)
    }

    private fun saveDmrRecord(recorded: DmrRecordedTransmission?) {
        if (recorded == null) return
        val current = _state.value
        val databaseRecord = (getApplication<Application>() as NrlApplication).radioIds.record(recorded.sourceId.toInt())
        val identity = DmrIdentityResolver.resolve(if (recorded.isSelf) current.dmr.callsign else "", databaseRecord)
        val fallbackCallsign = if (recorded.isSelf) current.dmr.callsign else "DMR ${recorded.sourceId}"
        val record = CallRecord(
            id = recorded.id,
            callsign = identity.callsign.ifBlank { fallbackCallsign },
            ssid = recorded.slot,
            startedAt = recorded.startedAt,
            durationSeconds = recorded.durationSeconds,
            codec = "AMBE+",
            network = NetworkMode.DMR,
            server = current.dmr.serverAddress,
            groupId = recorded.talkgroup.toInt(),
            qth = identity.location,
            deviceName = identity.name.ifBlank { "DMR ${recorded.sourceId}" },
            dmrId = recorded.sourceId.toString(),
            isSelf = recorded.isSelf,
        )
        val path = if (current.isRecordingEnabled(NetworkMode.DMR) && recorded.pcm.isNotEmpty()) {
            repositories.history.savePcm(record.id, recorded.pcm)
        } else null
        val saved = record.copy(audioFile = path)
        update { state ->
            val sameServer = { item: CallRecord -> item.network == NetworkMode.DMR && item.server == saved.server }
            val retained = (state.records.filter(sameServer) + saved).takeLast(30)
            state.copy(records = state.records.filterNot(sameServer) + retained)
        }
        persistHistory()
    }

    private fun startFmoTransmission(current: AppUiState, request: Long) {
        val voice = fmoVoice
        if (voice != null && current.connectionStatus == ConnectionStatus.CONNECTED && !audio.canTransmit) {
            runCatching { (getApplication<Application>() as NrlApplication).audioEngine.start() }
        }
        if (voice == null || current.connectionStatus != ConnectionStatus.CONNECTED || !audio.canTransmit) {
            update { it.copy(isTransmitting = false, audioLevel = 0f) }
            showError("请先连接 FMO 服务器并检查麦克风")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val selection = current.tailToneSelections[NetworkMode.FMO]
                val clip = if (selection?.enabled == true) current.tailTones.firstOrNull { it.id == selection.selectedClipId } else null
                val tail = clip?.let {
                    val samples = TailToneEncoder.downsampleTo8k(tailToneSamples(it))
                    FmoOpusCodec().use { codec -> TailToneEncoder.framesOpus(samples, codec) }
                }.orEmpty()
                if (request != pttRequestGeneration) return@launch
                voice.startPtt(FmoVoiceMode.OPUS)
                voice.setTailTonePackets(tail)
                val identity = (getApplication<Application>() as NrlApplication).fmoCertificateStore.validateIdentity(System.currentTimeMillis() / 1000)
                saveFmoRecord(
                    fmoRecords.start(
                        identity.uid.toLong(),
                        0,
                        0,
                        true,
                        recordAudio = current.isRecordingEnabled(NetworkMode.FMO),
                    ),
                    identity.callsign,
                )
                audio.startPcmTransmission(
                    onPcm = { samples -> voice.feedPcm(samples); fmoRecords.append(samples) },
                    onLevel = { level -> handleTxCaptureLevel(level) },
                )
                if (request != pttRequestGeneration || !_state.value.isTransmitting) {
                    audio.stopTransmission()
                    voice.stopPtt()
                    saveFmoRecord(fmoRecords.finish(), current.fmoCallsign)
                    restorePlaybackAfterTransmission()
                    return@launch
                }
                startSessionForegroundService(PttSessionService.ACTION_REFRESH)
            } catch (error: Exception) {
                audio.stopTransmission()
                voice.stopPtt()
                saveFmoRecord(fmoRecords.finish(), current.fmoCallsign)
                update { it.copy(isTransmitting = false, audioLevel = 0f) }
                restorePlaybackAfterTransmission()
                val hasMic = ContextCompat.checkSelfPermission(getApplication(), Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                showError(com.nrlptt.pttapp.audio.MicrophoneErrorFormatter.format(networkLabel = "FMO", error = error, hasRecordPermission = hasMic))
            }
        }
    }

    private fun finishFmoTransmission() {
        activeTxAutoRelease = null
        if (!audio.isTransmitting && !_state.value.isTransmitting) return
        audio.stopTransmission()
        fmoVoice?.stopPtt()
        saveFmoRecord(fmoRecords.finish(), _state.value.fmoCallsign)
        update { it.copy(isTransmitting = false, audioLevel = 0f) }
        restorePlaybackAfterTransmission()
        startSessionForegroundService(PttSessionService.ACTION_REFRESH)
    }

    private fun finishTransmission() {
        backgroundCoordinator.activity()
        pttRequestGeneration++
        activeTxAutoRelease = null
        if (_state.value.selectedNetwork == NetworkMode.DMR) {
            finishDmrTransmission()
            return
        }
        if (_state.value.selectedNetwork == NetworkMode.FMO) {
            finishFmoTransmission()
            return
        }
        if (!audio.isTransmitting && transmitStartedAt == 0L) {
            suppressMonitorAudioUntilMs = System.currentTimeMillis() + 600L
            return
        }
        audio.stopTransmission()
        restorePlaybackAfterTransmission()
        suppressMonitorAudioUntilMs = System.currentTimeMillis() + 600L
        val owner = pttToken
        val codec = if (transmitCodec == AudioCodec.OPUS.label) AudioCodec.OPUS else AudioCodec.G711
        val duration = (System.currentTimeMillis() - transmitStartedAt) / 1000.0
        val bytes = transmitAudio.toByteArray()
        if (transmitStartedAt > 0 && duration >= 0.1 && (bytes.isNotEmpty() || transmitFrameCount > 0)) {
            val current = _state.value
            val record = CallRecord(
                callsign = current.callsign, ssid = current.ssid, startedAt = transmitStartedAt,
                durationSeconds = duration, codec = transmitCodec, network = NetworkMode.NRL,
                server = current.selectedServer.udpHost, groupId = current.currentGroup?.id ?: 0,
                deviceName = "Android", deviceModel = android.os.Build.MODEL, dmrId = current.dmrIdentity, isSelf = true,
            )
            val path = if (current.isRecordingEnabled(NetworkMode.NRL) && bytes.isNotEmpty()) {
                repositories.history.saveAudio(record.id, bytes)
            } else null
            update { it.copy(records = it.records + record.copy(audioFile = path)) }
            persistHistory()
        }
        transmitStartedAt = 0
        transmitFrameCount = 0
        transmitAudio.reset()
        tailJob = viewModelScope.launch {
            try {
                if (owner != null) sendTailTone(owner, codec)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                showError(error.message ?: "无法发送尾音")
            } finally {
                owner?.let(nrlSession::stopPtt)
                if (pttToken == owner) pttToken = null
                suppressMonitorAudioUntilMs = System.currentTimeMillis() + 600L
                scheduleBackgroundIdleRelease()
            }
        }
        startSessionForegroundService()
    }

    private suspend fun sendTailTone(owner: NrlTxToken, codec: AudioCodec) {
        val state = _state.value
        val selection = state.tailToneSelections[NetworkMode.NRL] ?: return
        if (!selection.enabled) return
        val clip = state.tailTones.firstOrNull { it.id == selection.selectedClipId } ?: return
        sendTailTone(owner, codec, clip)
    }

    private suspend fun sendTailTone(owner: NrlTxToken, codec: AudioCodec, clip: TailToneClip) {
        val samples = tailToneSamples(clip)
        withContext(Dispatchers.IO) {
            val frames = if (codec == AudioCodec.OPUS) NativeOpusCodec().use { TailToneEncoder.framesOpus(samples, it) }
            else TailToneEncoder.framesG711(samples, 16_000)
            for (frame in frames) {
                val sent = if (codec == AudioCodec.OPUS) nrlSession.sendOpusFrame(owner, frame)
                else nrlSession.sendVoiceFrame(owner, frame)
                if (!sent) break
                delay(20)
            }
        }
    }

    private fun handlePacket(packet: NrlPacket) {
        val current = _state.value
        when (packet.type) {
            NrlPacketType.VOICE, NrlPacketType.SERVER_VOICE, NrlPacketType.OPUS -> {
                backgroundCoordinator.activity()
                idleRelease?.cancel()
                val isSelfPacket = (packet.callsign.equals(current.callsign, true) && packet.ssid == current.ssid) ||
                    (packet.displayCallsign.equals(current.callsign, true) && packet.displaySsid == current.ssid)
                if (isSelfPacket) return
                if (current.blockedCallsigns.any { it.equals(packet.displayCallsign, ignoreCase = true) }) return
                if (current.currentGroup?.isSfu == true) {
                    handleSfuVoice(packet)
                    return
                }
                val speaker = "${packet.displayCallsign}-${packet.displaySsid}"
                val speakerChanged = synchronized(nrlRxLock) { receiveSpeaker.isNotEmpty() && receiveSpeaker != speaker }
                if (speakerChanged) {
                    finishReceiving()
                    audio.resetOpusDecoder()
                }
                val isNewTransmission = synchronized(nrlRxLock) {
                    val starting = receiveStartedAt == null
                    if (starting) {
                        android.util.Log.i(
                            "NRL",
                            "RX start: speaker=$speaker type=${packet.type} seq=${packet.sequence} payloadBytes=${packet.payload.size}",
                        )
                        receiveStartedAt = System.currentTimeMillis()
                        receiveSpeaker = speaker
                        receiveCodec = if (packet.type == NrlPacketType.OPUS) "Opus" else "G.711"
                        receiveRecordId = UUID.randomUUID().toString()
                        receiveGeneration++
                        receiveTranscriptFinal = ""
                        receiveAudio = ByteArrayOutputStream()
                    }
                    receivePacket = packet
                    if (current.isRecordingEnabled(NetworkMode.NRL)) {
                        if (packet.type != NrlPacketType.OPUS) {
                            receiveAudio.write(packet.payload)
                        } else {
                            OpusRecording.appendFrame(receiveAudio, packet.payload)
                        }
                    }
                    starting
                }
                receiver.accept(packet)
                java.util.concurrent.locks.LockSupport.unpark(nrlPacerThread)
                if (isNewTransmission || current.activeSpeaker != speaker || current.connectionStatus != ConnectionStatus.CONNECTED) {
                    update {
                        it.copy(
                            activeSpeaker = speaker,
                            connectionStatus = ConnectionStatus.CONNECTED,
                            liveTranscript = if (isNewTransmission) "" else it.liveTranscript,
                        )
                    }
                }
                speakerTimeout?.cancel()
                speakerTimeout = viewModelScope.launch(Dispatchers.IO) {
                    delay(700)
                    finishReceiving()
                }
            }
            NrlPacketType.TEXT -> {
                val rawText = String(packet.payload, Charsets.UTF_8).trim('\u0000')
                if (yaesu.handleIncoming(rawText)) return
                backgroundCoordinator.activity()
                val message = NrlTextMessageService.incoming(
                    packet, current.callsign, current.ssid, current.blockedCallsigns,
                    groupId = current.currentGroup?.id ?: 0,
                ) ?: return
                update { it.copy(messages = it.messages + message) }
                persistHistory()
            }
            NrlPacketType.COM -> {
                rigManager.handleIncomingCom(packet.payload)
            }
            NrlPacketType.HEARTBEAT -> {
                val lat = packet.latitude ?: return
                val lon = packet.longitude ?: return
                val id = "${packet.displayCallsign}-${packet.displaySsid}"
                val old = _state.value.peers.firstOrNull { it.id == id }
                val peer = LocationPeer(id, id, lat.toDouble(), lon.toDouble(), favorite = old?.favorite == true)
                val sample = TrackSample(lat.toDouble(), lon.toDouble(), System.currentTimeMillis())
                update { state ->
                    state.copy(
                        peers = state.peers.filterNot { it.id == id } + peer,
                        tracks = state.tracks + (id to (state.tracks[id].orEmpty() + sample).takeLast(5000)),
                    )
                }
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching {
                        repositories.location.savePeer(peer)
                        repositories.location.appendTrack(id, sample, NetworkMode.NRL)
                    }
                }
            }
            else -> Unit
        }
    }

    private fun handleSfuVoice(packet: NrlPacket) {
        if (packet.type != NrlPacketType.OPUS) return
        val now = System.currentTimeMillis()
        val speaker = "${packet.displayCallsign}-${packet.displaySsid}"
        sfuReceiver.accept(packet, now)
        sfuRecords.accept(packet, now, recordAudio = _state.value.isRecordingEnabled(NetworkMode.NRL))
        java.util.concurrent.locks.LockSupport.unpark(nrlPacerThread)
        val current = _state.value
        val shouldUpdateLevel = now - lastRxLevelUpdateMs >= 60L
        if (shouldUpdateLevel || current.activeSpeaker != speaker || current.connectionStatus != ConnectionStatus.CONNECTED) {
            if (shouldUpdateLevel) lastRxLevelUpdateMs = now
            val level = audio.outputLevel(com.nrlptt.pttapp.audio.AudioSource.NRL).coerceIn(0.15f, 1f)
            update { it.copy(activeSpeaker = speaker, audioLevel = level, connectionStatus = ConnectionStatus.CONNECTED) }
        }
        speakerTimeout?.cancel()
        speakerTimeout = viewModelScope.launch(Dispatchers.IO) {
            delay(700)
            update { state ->
                if (state.activeSpeaker == speaker) state.copy(activeSpeaker = null, audioLevel = 0f) else state
            }
        }
    }

    private fun finishSfuRecords() {
        val completed = sfuRecords.finishIdle(System.currentTimeMillis())
        if (completed.isEmpty()) return
        val current = _state.value
        completed.forEach { transmission ->
            val record = NrlRecordService.fromPacket(
                transmission.packet, transmission.id, transmission.startedAt, transmission.durationSeconds,
                NetworkMode.NRL, current.selectedServer.udpHost, current.currentGroup?.id ?: 0, current.devices,
            )
            val path = if (current.isRecordingEnabled(NetworkMode.NRL) && transmission.audio.isNotEmpty()) {
                repositories.history.saveAudio(record.id, transmission.audio)
            } else null
            update { it.copy(records = it.records + record.copy(audioFile = path)) }
        }
        persistHistory()
    }

    private fun feedTranscription(samples: ShortArray, speaker: String, generation: Long, sampleRate: Int = 8000) {
        if (!_state.value.speechRecognition) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val session = transcriptionMutex.withLock {
                    if (generation != receiveGeneration || speaker != receiveSpeaker) return@launch
                    liveTranscription ?: run {
                        val current = _state.value
                        val language = SpeechLanguage.entries.firstOrNull { it.id == current.speechLanguage } ?: SpeechLanguage.ZH_CN
                        val app = getApplication<Application>() as NrlApplication
                        if (!app.speechModels.isReady(language)) throw com.nrlptt.pttapp.audio.speech.SpeechModelMissingException(language)
                        LiveTranscriptionSession(com.nrlptt.pttapp.audio.speech.VoskSpeechTranscriber(app.speechModels.modelDirectory(language)), sampleRate, speaker)
                            .also { liveTranscription = it }
                    }
                }
                val segments = session.append(samples)
                if (segments.isNotEmpty()) update {
                    var text = it.liveTranscript
                    segments.forEach { segment ->
                        text = if (segment.isFinal) {
                            receiveTranscriptFinal = listOf(receiveTranscriptFinal, segment.text).filter(String::isNotBlank).joinToString(" ")
                            receiveTranscriptFinal
                        } else listOf(receiveTranscriptFinal, segment.text).filter(String::isNotBlank).joinToString(" ")
                    }
                    if (generation == receiveGeneration) it.copy(liveTranscript = text) else it
                }
            } catch (error: Exception) {
                if (generation == receiveGeneration) update { it.copy(liveTranscript = "转写不可用：${error.message}") }
            }
        }
    }

    private fun cancelLiveTranscription() {
        val session = liveTranscription
        liveTranscription = null
        if (session != null) viewModelScope.launch(Dispatchers.IO) {
            runCatching { transcriptionMutex.withLock { session.cancel() } }
        }
        update { it.copy(liveTranscript = "") }
    }

    private fun reportRecord(record: CallRecord, reason: String, details: String) {
        val state = _state.value
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${NrlReportContract.SUPPORT_EMAIL}"))
            .putExtra(Intent.EXTRA_SUBJECT, NrlReportContract.subject(record))
            .putExtra(Intent.EXTRA_TEXT, NrlReportContract.content(state, record, reason, details))
        try {
            getApplication<Application>().startActivity(Intent.createChooser(intent, NrlReportContract.subject(record)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (error: Exception) {
            showError("没有可用的邮件客户端：${error.message}")
        }
    }

    private fun transcribeRecord(record: CallRecord) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>() as NrlApplication
            val language = SpeechLanguage.entries.firstOrNull { it.id == _state.value.speechLanguage } ?: SpeechLanguage.ZH_CN
            val audio = repositories.history.readAudio(record.audioFile ?: return@launch showError("这条记录没有本地音频"))
                ?: return@launch showError("录音文件已不存在")
            val pcm = runCatching {
                when {
                    record.codec in setOf("AMBE+", "FMO PCM") -> audio.toPcm16()
                    record.codec.contains("711") -> g711.decode(audio)
                    else -> NativeOpusCodec(decoderOnly = true).use { codec -> OpusRecording.decodePcm(audio, codec) }
                }
            }.getOrElse { showError(it.message ?: "无法解码录音"); return@launch }
            var file: File? = null
            try {
                val safePrefix = "transcribe-${record.id.replace(Regex("[^A-Za-z0-9_-]"), "").take(16)}"
                file = File.createTempFile(safePrefix, ".pcm", app.cacheDir)
                file.writeBytes(pcm.toPcm16())
                app.transcriptions.transcribeRecord(record.id, file, if (record.codec == AudioCodec.OPUS.label) 16000 else 8000, language)
                    .collect { }
                val transcript = app.transcriptions.transcript(record.id).orEmpty()
                update { state -> state.copy(records = state.records.map { if (it.id == record.id) it.copy(transcript = transcript) else it }) }
                persistHistory()
            } catch (error: Exception) {
                showError(error.message ?: "录音转写失败")
            } finally {
                file?.delete()
            }
        }
    }

    private fun finishReceiving() {
        val snapshot = synchronized(nrlRxLock) {
            val started = receiveStartedAt ?: return
            val data = receiveAudio.toByteArray()
            val result = arrayOf<Any?>(
                started,
                receivePacket,
                receiveRecordId,
                receiveSpeaker,
                receiveCodec,
                data,
                receiveGeneration,
                liveTranscription,
            )
            liveTranscription = null
            receiveStartedAt = null
            receivePacket = null
            receiveSpeaker = ""
            receiveTranscriptFinal = ""
            receiveAudio.reset()
            result
        }
        val started = snapshot[0] as Long
        val packet = snapshot[1] as NrlPacket?
        val recordId = snapshot[2] as String
        val speaker = snapshot[3] as String
        val codec = snapshot[4] as String
        val rawAudio = snapshot[5] as ByteArray
        val generation = snapshot[6] as Long
        val transcription = snapshot[7] as LiveTranscriptionSession?

        val current = _state.value
        val record = if (packet == null) CallRecord(
            id = recordId,
            callsign = speaker.substringBeforeLast("-"), ssid = speaker.substringAfterLast("-").toIntOrNull() ?: 1,
            startedAt = started, durationSeconds = (System.currentTimeMillis() - started) / 1000.0,
            codec = codec, network = NetworkMode.NRL, server = current.selectedServer.udpHost,
            groupId = current.currentGroup?.id ?: 0,
        ) else NrlRecordService.fromPacket(
            packet, recordId, started, (System.currentTimeMillis() - started) / 1000.0,
            NetworkMode.NRL, current.selectedServer.udpHost, current.currentGroup?.id ?: 0, current.devices,
        )
        val audioPath = if (current.isRecordingEnabled(NetworkMode.NRL) && rawAudio.isNotEmpty()) {
            repositories.history.saveAudio(record.id, rawAudio)
        } else null
        val stats = receiver.jitterStats()
        android.util.Log.i(
            "NRL",
            "RX finish: speaker=$speaker recv=${stats.receivedPackets} played=${stats.playedPackets} lost=${stats.lostPackets} dup=${stats.duplicatePackets} late=${stats.latePackets} drop=${stats.droppedPackets}",
        )
        receiver.reset()
        conferenceAudio.finish(speaker, System.currentTimeMillis())
        update { it.copy(activeSpeaker = null, audioLevel = 0f, records = it.records + record.copy(audioFile = audioPath)) }
        if (transcription != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val result = runCatching { transcriptionMutex.withLock { transcription.finish() } }.getOrNull()
                if (result != null) {
                    runCatching {
                        (getApplication<Application>() as NrlApplication).transcriptions.saveTranscript(record.id, result.text)
                    }
                    update { state ->
                        state.copy(
                            records = state.records.map { if (it.id == record.id) it.copy(transcript = result.text) else it },
                            liveTranscript = if (receiveGeneration == generation) result.text else state.liveTranscript,
                        )
                    }
                    persistHistory()
                }
            }
        }
        persistHistory()
        scheduleBackgroundIdleRelease()
    }

    private fun sendQuickTailTone(clip: TailToneClip) {
        val current = _state.value
        if (current.selectedNetwork == NetworkMode.FMO) {
            sendQuickFmoTailTone(clip)
            return
        }
        if (current.selectedNetwork == NetworkMode.DMR) {
            sendQuickDmrTailTone(clip)
            return
        }
        if (current.selectedNetwork != NetworkMode.NRL || current.connectionStatus == ConnectionStatus.DISCONNECTED) {
            showError("请先连接 NRL 房间")
            return
        }
        if (pttToken != null || current.isTransmitting) {
            showError("当前发射尚未结束")
            return
        }
        val request = ++pttRequestGeneration
        val codec = when {
            current.currentGroup?.isConference == true -> AudioCodec.G711
            current.currentGroup?.isSfu == true -> AudioCodec.OPUS
            else -> current.txCodec
        }
        tailJob = viewModelScope.launch {
            val owner = nrlSession.requestPtt { true }
            if (owner == null || request != pttRequestGeneration) {
                owner?.let(nrlSession::stopPtt)
                showError("无法开始尾音发射")
                return@launch
            }
            pttToken = owner
            update { it.copy(isTransmitting = true) }
            try {
                sendTailTone(owner, codec, clip)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                showError(error.message ?: "无法发送尾音")
            } finally {
                nrlSession.stopPtt(owner)
                if (pttToken == owner) pttToken = null
                update { it.copy(isTransmitting = false, audioLevel = 0f) }
                scheduleBackgroundIdleRelease()
            }
        }
    }

    private fun playTailTone(clip: TailToneClip) {
        viewModelScope.launch(Dispatchers.IO) {
            val samples = runCatching { tailToneSamples(clip) }
                .getOrElse { showError(it.message ?: "无法播放尾音"); return@launch }
            runCatching { audio.playPreview(samples, 16_000) }
                .onFailure { showError(it.message ?: "无法播放尾音") }
        }
    }

    private fun shareTailTone(clip: TailToneClip) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val samples = tailToneSamples(clip)
                val intent = com.nrlptt.pttapp.codec.TailToneShare.createIntent(
                    getApplication(), samples, "tail-tone-${clip.id}.wav",
                )
                getApplication<Application>().startActivity(Intent.createChooser(intent, clip.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (error: Exception) {
                showError(error.message ?: "无法导出尾音")
            }
        }
    }

    private fun sendQuickFmoTailTone(clip: TailToneClip) {
        val voice = fmoVoice
        if (voice == null || _state.value.connectionStatus != ConnectionStatus.CONNECTED) {
            showError("请先连接 FMO 服务器")
            return
        }
        if (_state.value.isTransmitting || voice.isTransmitting) {
            showError("当前发射尚未结束")
            return
        }
        tailJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val samples = TailToneEncoder.downsampleTo8k(tailToneSamples(clip))
                val frames = FmoOpusCodec().use { codec -> TailToneEncoder.framesOpus(samples, codec) }
                voice.startPtt()
                update { it.copy(isTransmitting = true) }
                voice.setTailTonePackets(frames)
                voice.stopPtt()
                delay((frames.size + 5) / 6 * 120L + 80)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                showError(error.message ?: "无法发送尾音")
            } finally { update { it.copy(isTransmitting = false, audioLevel = 0f) } }
        }
    }

    private fun sendQuickDmrTailTone(clip: TailToneClip) {
        val current = _state.value
        if (current.connectionStatus != ConnectionStatus.CONNECTED) {
            showError("请先连接 DMR 服务器")
            return
        }
        if (current.isTransmitting || dmrSession.isTransmitting) {
            showError("当前发射尚未结束")
            return
        }
        val request = ++pttRequestGeneration
        tailJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val samples = TailToneEncoder.downsampleTo8k(tailToneSamples(clip))
                val frames = NativeAmbePlusCodec().use { codec -> TailToneEncoder.ambeFrames(samples, codec) }
                if (request != pttRequestGeneration || !dmrSession.startPtt()) {
                    showError("无法开始尾音发射")
                    return@launch
                }
                update { it.copy(isTransmitting = true) }
                dmrSession.setTailToneFrames(frames)
                dmrSession.stopPtt()
                while (dmrSession.isTransmitting && request == pttRequestGeneration) delay(20)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                showError(error.message ?: "无法发送尾音")
            } finally {
                if (request == pttRequestGeneration) update { it.copy(isTransmitting = false, audioLevel = 0f) }
            }
        }
    }

    private fun tailToneSamples(clip: TailToneClip): ShortArray = when (clip.kind) {
        TailToneKind.MDC -> Mdc1200Encoder(16_000, unitId = clip.value.trim().toIntOrNull(16) ?: 0x1234).samples()
        TailToneKind.DTMF -> ToneGenerator.dtmf(clip.value)
        TailToneKind.CW -> ToneGenerator.morse(clip.value, clip.wordsPerMinute.coerceIn(5, 30), clip.frequencyHz.coerceIn(400, 1200))
        TailToneKind.AUDIO -> repositories.tones.readPcm(clip) ?: throw IllegalArgumentException("找不到尾音文件")
    }

    private fun sendFmoQso(action: AppAction.SendFmoQso) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val mqtt = fmoMqtt ?: throw IllegalStateException("请先连接 FMO 服务器")
                val identity = (getApplication<Application>() as NrlApplication).fmoCertificateStore.validateIdentity(System.currentTimeMillis() / 1000)
                val outgoing = fmoQso.makeOutgoingConfirmation(
                    action.peer, action.peerUid.coerceAtLeast(0L).toULong(), identity.callsign, action.grid, action.comment,
                    action.frequencyHz.coerceAtLeast(0L).toULong(), _state.value.fmoServer.name, _state.value.fmoServer.callsign,
                )
                if (!mqtt.publish(outgoing.topic, outgoing.payload)) throw IllegalStateException("MQTT 未连接")
                update { it.copy(fmoQsoRecords = fmoQso.recordsSnapshot(), fmoPendingQso = fmoQso.pendingIncoming) }
            } catch (error: Exception) { showError(error.message ?: "QSO 发送失败") }
        }
    }

    private fun sendFmoBeacon(configuration: com.nrlptt.pttapp.network.fmo.FmoBeaconConfiguration) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val sender = fmoBeaconSender ?: throw IllegalStateException("请先连接 APRS")
                val app = getApplication<Application>() as NrlApplication
                val identity = app.fmoCertificateStore.validateIdentity(System.currentTimeMillis() / 1000)
                sender.sendNow(configuration, identity, _state.value.fmoSsid, FmoCertificateBeaconCredentials(app.fmoCertificateStore))
                update { it.copy(fmoBeacon = configuration, fmoActivationMessage = "个人信标已发送") }
            } catch (error: Exception) { showError(error.message ?: "信标发送失败") }
        }
    }

    private fun syncFmoState() {
        val flow = (getApplication<Application>() as NrlApplication).fmoActivationFlow
        update {
            it.copy(
                fmoAuthenticatedCallsign = flow.authenticatedCallsign,
                fmoSavedUsername = flow.savedUsername.orEmpty(),
                fmoIsLoggingIn = flow.isLoggingIn,
                fmoIsRequestingCertificate = flow.isRequestingCertificate,
                fmoLoginPresented = flow.isLoginPresented,
                fmoActivationMessage = flow.activationMessage,
                fmoActivationError = flow.activationError,
                fmoActivationRequiresAuthentication = flow.certificateActivationRequiresAuthentication,
            )
        }
    }

    private fun refreshFmoIdentity() {
        val store = (getApplication<Application>() as NrlApplication).fmoCertificateStore
        val identity = runCatching { store.validateIdentity(System.currentTimeMillis() / 1000) }.getOrNull()
        update {
            it.copy(
                fmoHasValidCertificate = identity != null,
                fmoCallsign = identity?.callsign ?: it.fmoCallsign,
            )
        }
        fmoProbeCoordinator.reconcile(fmoServerDirectory.snapshot())
    }

    private fun importFmoCertificate(slot: String, uri: String) {
        val target = when (slot) {
            "user" -> FmoCertificateSlot.USER
            "intermediate" -> FmoCertificateSlot.INTERMEDIATE
            "root" -> FmoCertificateSlot.ROOT
            "deviceKey" -> FmoCertificateSlot.DEVICE_KEY
            else -> return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val data = getApplication<Application>().contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
                    val bytes = input.readBytes()
                    require(bytes.size <= 1024 * 1024) { "证书文件过大" }
                    bytes
                } ?: throw IllegalArgumentException("无法读取证书")
                (getApplication<Application>() as NrlApplication).fmoCertificateStore.importCertificate(target, data, System.currentTimeMillis() / 1000)
                refreshFmoIdentity()
                update { it.copy(fmoActivationMessage = "证书导入成功：${target.name}") }
            } catch (error: Exception) { showError(error.message ?: "证书导入失败") }
        }
    }

    private fun importRadioId(uri: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val maximum = 64 * 1024 * 1024
                val resolver = getApplication<Application>().contentResolver
                resolver.openAssetFileDescriptor(Uri.parse(uri), "r")?.use { descriptor ->
                    require(descriptor.length < 0 || descriptor.length <= maximum) { "RadioID 数据库超过 64 MB 限制" }
                }
                val data = resolver.openInputStream(Uri.parse(uri))?.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        require(output.size() + count <= maximum) { "RadioID 数据库超过 64 MB 限制" }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                } ?: throw IllegalArgumentException("无法读取 RadioID CSV")
                (getApplication<Application>() as NrlApplication).radioIds.importCsv(data)
            } catch (error: Exception) {
                showError(error.message ?: "RadioID 导入失败")
            }
        }
    }

    private fun importTailTone(uri: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val resolver = getApplication<Application>().contentResolver
                resolver.openAssetFileDescriptor(Uri.parse(uri), "r")?.use { descriptor ->
                    require(descriptor.length < 0 || descriptor.length <= 64 * 1024 * 1024) { "音频文件过大" }
                }
                val bytes = resolver.openInputStream(Uri.parse(uri))?.use { input ->
                    val data = input.readBytes()
                    require(data.size <= 64 * 1024 * 1024) { "音频文件过大" }
                    data
                } ?: throw IllegalArgumentException("无法读取音频")
                val samples = runCatching { WavDecoder.resampleTo16k(WavDecoder.decode(bytes)) }
                    .getOrElse { com.nrlptt.pttapp.codec.MediaAudioImporter.decode(getApplication(), Uri.parse(uri)) }
                require(samples.size in 1600..240_000) { "尾音长度需为 0.1–15 秒" }
                val name = Uri.parse(uri).lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "导入尾音"
                val clip = repositories.tones.savePcm(samples, name)
                update { it.copy(tailTones = it.tailTones + clip) }
                repositories.tones.save(_state.value.tailTones)
            } catch (error: Exception) {
                showError(error.message ?: "尾音导入失败")
            }
        }
    }

    private fun saveRecordedTailTone(samples: ShortArray, name: String) {
        if (samples.size !in 1600..240_000) { showError("尾音长度需为 0.1–15 秒"); return }
        if (_state.value.isTransmitting) { showError("发射期间不能录制尾音"); return }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val clip = repositories.tones.savePcm(samples, name.ifBlank { "录制尾音" })
                update { it.copy(tailTones = (it.tailTones + clip).distinctBy { item -> item.id }) }
                repositories.tones.save(_state.value.tailTones)
            }.onFailure { showError(it.message ?: "保存录制尾音失败") }
        }
    }

    private fun playRecord(record: CallRecord) {
        backgroundCoordinator.activity()
        idleRelease?.cancel()
        stopRecordPlayback()
        val path = record.audioFile
        if (path.isNullOrBlank()) return
        update { it.copy(playingRecordId = record.id) }
        recordPlayJob = viewModelScope.launch(Dispatchers.IO) {
            val bytes = repositories.history.readAudio(path)
            if (bytes == null) {
                if (_state.value.playingRecordId == record.id) update { it.copy(playingRecordId = null) }
                showError("录音文件已不存在")
                return@launch
            }
            runCatching {
                if (record.codec in setOf("AMBE+", "FMO PCM")) {
                    bytes.toPcm16() to 8_000
                } else if (record.codec == AudioCodec.OPUS.label) {
                    val pcm = NativeOpusCodec(decoderOnly = true).use { OpusRecording.decodePcm(bytes, it) }
                    pcm to 16_000
                } else g711.decode(bytes) to 8_000
            }.onSuccess { (samples, rate) ->
                if (!isActive || _state.value.playingRecordId != record.id) return@onSuccess
                runCatching {
                    recordPlayer.play(samples, rate) {
                        if (_state.value.playingRecordId == record.id) update { it.copy(playingRecordId = null) }
                        recordStopHandle = null
                        scheduleBackgroundIdleRelease()
                    }
                    recordStopHandle = recordPlayer.currentStopHandle()
                    idleRelease?.cancel()
                }.onFailure {
                    stopRecordPlayback()
                    showError(it.message ?: "无法播放录音")
                }
            }.onFailure {
                stopRecordPlayback()
                showError(it.message ?: "无法解码录音")
            }
        }
    }

    private fun stopRecordPlayback() {
        recordPlayJob?.cancel()
        recordPlayJob = null
        recordStopHandle?.stop()
        recordStopHandle = null
        recordPlayer.stop()
        if (_state.value.playingRecordId != null) update { it.copy(playingRecordId = null) }
        scheduleBackgroundIdleRelease()
    }

    private fun syncAvrcpStandbyMode(binding: com.nrlptt.pttapp.model.PttKeyBinding, learning: Boolean) {
        val needsAvrcp = learning ||
            binding.btTransport == com.nrlptt.pttapp.model.BluetoothPttTransport.MEDIA_BUTTON ||
            (binding.btTransport == com.nrlptt.pttapp.model.BluetoothPttTransport.NONE && !bluetoothPtt.isNativePttConnected()) ||
            (binding.keyCode != null && BluetoothPttController.isMediaKeyCode(binding.keyCode!!)) ||
            (binding.releaseKeyCode != null && BluetoothPttController.isMediaKeyCode(binding.releaseKeyCode!!))
        runCatching { (getApplication<Application>() as NrlApplication).audioRoutes.setPreferAvrcpStandby(needsAvrcp) }
    }

    private fun startSessionForegroundService(action: String? = null) {
        if (isShutdown) return
        val app = getApplication<Application>() as NrlApplication
        val intent = Intent(app, PttSessionService::class.java).apply {
            if (action != null) this.action = action
            putExtra(PttSessionService.EXTRA_KEEP_ALIVE, app.audioSettings.isKeepAliveEnabled())
        }
        runCatching { ContextCompat.startForegroundService(app, intent) }
    }

    fun onAppBackground() {
        if (isShutdown) return
        isAppInBackground = true
        hyteraPdc.setAppForeground(false)
        val current = _state.value
        dmrLifecycle.enterBackground()
        if (current.selectedNetwork == NetworkMode.DMR && current.isTransmitting) finishDmrTransmission()
        if (current.selectedNetwork == NetworkMode.FMO && current.isTransmitting) finishFmoTransmission()
        val app = getApplication<Application>() as NrlApplication
        if (current.connectionStatus == ConnectionStatus.DISCONNECTED) {
            backgroundCoordinator.foreground()
            app.audioEngine.silentKeepAliveDither = false
            backgroundKeepAlive?.close()
            backgroundKeepAlive = null
            return
        }
        if (app.audioSettings.isKeepAliveEnabled()) {
            // Keep-alive explicitly opted in: do not force-disconnect after 6h of quiet standby.
            backgroundCoordinator.foreground()
            app.audioEngine.silentKeepAliveDither = true
            backgroundKeepAlive?.close()
            backgroundKeepAlive = BackgroundKeepAlive(
                engine = app.audioEngine,
                isPlaybackHealthy = { app.audioEngine.isPlaybackHealthy() },
                onEngineStalled = {
                    android.util.Log.w("NRL", "Background audio playback stalled; recovering AudioTrack and route")
                    runCatching { app.audioRoutes.ensureApplied() }
                    runCatching { app.audioEngine.recoverPlayback() }
                },
            ).also { it.start() }
        } else {
            app.audioEngine.silentKeepAliveDither = false
            if (current.selectedNetwork == NetworkMode.NRL) backgroundCoordinator.background()
            scheduleBackgroundIdleRelease()
        }
    }

    fun onAppForeground() {
        if (isShutdown) return
        isAppInBackground = false
        hyteraPdc.setAppForeground(true)
        bluetoothPtt.refreshMediaSession()
        backgroundCoordinator.foreground()
        idleRelease?.cancel()
        backgroundKeepAlive?.close()
        backgroundKeepAlive = null
        val current = _state.value
        val app = getApplication<Application>() as NrlApplication
        app.audioEngine.silentKeepAliveDither = false
        runCatching { app.audioRoutes.ensureApplied() }
        val dmrForegroundAction = dmrLifecycle.foregroundAction(app.audioEngine.isRunning)
        val isActiveNetwork = current.connectionStatus != ConnectionStatus.DISCONNECTED
        if ((isActiveNetwork || dmrForegroundAction == DmrForegroundAction.RESTART_PLAYBACK)) {
            if (!app.audioEngine.isRunning) {
                runCatching { app.audioEngine.start() }
                    .onFailure { android.util.Log.w("NRL", "AudioEngine restart on foreground failed", it) }
            } else if (!app.audioEngine.isPlaybackHealthy()) {
                runCatching { app.audioEngine.recoverPlayback() }
            }
            startSessionForegroundService(PttSessionService.ACTION_REFRESH)
        }
        if (current.isLoggedIn && !current.isGuestMode) refreshGroups()
        if (current.selectedNetwork == NetworkMode.NRL && (current.isLoggedIn || current.isGuestMode)) {
            syncCurrentDeviceRoom()
        }
    }

    private fun scheduleBackgroundIdleRelease() {
        if (!isAppInBackground) return
        val app = getApplication<Application>() as NrlApplication
        if (app.audioSettings.isKeepAliveEnabled()) return
        if (idleRelease == null) idleRelease = AudioIdleReleaseController(app.audioEngine.sessionState, keepAliveEnabled = { false })
        idleRelease?.schedule(
            shouldRelease = {
                !_state.value.isTransmitting && _state.value.activeSpeaker == null && _state.value.playingRecordId == null
            },
            onReleased = { app.audioEngine.stop() },
        )
    }

    fun updateLocation(latitude: Double, longitude: Double) {
        if (_state.value.locationSharing) nrlSession.updateLocation(latitude, longitude)
        nrlAprs.updateCoordinates(latitude, longitude)
        val sample = TrackSample(latitude, longitude, System.currentTimeMillis())
        if (_state.value.locationSettings.trackingEnabled) {
            update { state ->
                val points = (state.tracks["self"].orEmpty() + sample).takeLast(5000)
                state.copy(tracks = state.tracks + ("self" to points))
            }
            viewModelScope.launch(Dispatchers.IO) { runCatching { repositories.location.appendTrack("self", sample, _state.value.selectedNetwork) } }
        }
        val callsign = _state.value.identity
        val peer = LocationPeer("self", callsign, latitude, longitude, _state.value.selectedNetwork)
        update { it.copy(peers = it.peers.filterNot { existing -> existing.id == "self" } + peer) }
        viewModelScope.launch(Dispatchers.IO) { runCatching { repositories.location.savePeer(peer) } }
        val prevOrigin = lastDistanceFilterOrigin
        val movedFarEnough = prevOrigin == null ||
            kotlin.math.abs(prevOrigin.latitude - latitude) >= 0.1 ||
            kotlin.math.abs(prevOrigin.longitude - longitude) >= 0.1
        if (movedFarEnough) {
            val newOrigin = AprsCoordinate(latitude, longitude)
            lastDistanceFilterOrigin = newOrigin
            val filter = currentAprsDistanceFilter(newOrigin)
            fmoAprs?.updateDistanceFilter(filter)
            if (filter.isActive) {
                val maxPerType = _state.value.locationSettings.maxDevicesPerType
                update { state ->
                    val filtered = state.peers.filter { existing ->
                        existing.id == "self" || existing.favorite || filter.allows(existing.latitude, existing.longitude)
                    }
                    state.copy(peers = applyPerNetworkPeerCap(filtered, maxPerType))
                }
            }
        }
    }

    private fun updateLocationSharing(enabled: Boolean) {
        if (!enabled) nrlSession.updateLocation(null, null)
    }

    private fun persistHistory() {
        val current = _state.value
        viewModelScope.launch(Dispatchers.IO) { runCatching { repositories.history.save(current.records, current.messages) } }
    }

    private fun handleApiError(error: Throwable) {
        if ((error is NrlApiException && error.authenticationFailed) || (error is ApiError && error.authenticationFailed)) {
            repositories.settings.saveToken(_state.value.selectedServer.udpHost, null)
            api.clearToken()
            stopAllConnections()
            update { it.copy(isLoggedIn = false, isAdmin = false, groups = emptyList(), currentGroup = null) }
        }
        showError(error.message ?: "网络请求失败")
    }

    fun onMicrophonePermissionGranted() {
        if (_state.value.connectionStatus != ConnectionStatus.DISCONNECTED) {
            startSessionForegroundService()
        }
    }

    fun onMicrophonePermissionDenied() {
        val networkLabel = when (_state.value.selectedNetwork) {
            NetworkMode.DMR -> "DMR"
            NetworkMode.FMO -> "FMO"
            NetworkMode.NRL -> null
        }
        update { it.copy(isTransmitting = false, audioLevel = 0f) }
        showError(com.nrlptt.pttapp.audio.MicrophoneErrorFormatter.format(networkLabel = networkLabel, hasRecordPermission = false))
    }

    private fun showError(message: String) = update { it.copy(errorMessage = message, isLoggingIn = false, connectionStatus = if (it.connectionStatus == ConnectionStatus.CONNECTING) ConnectionStatus.ERROR else it.connectionStatus) }
    private fun update(transform: (AppUiState) -> AppUiState) {
        _state.update(transform)
        publishCompanionSnapshot()
    }

    private fun restorePlaybackAfterTransmission() {
        if (isShutdown || _state.value.isTransmitting || audio.isTransmitting) return
        viewModelScope.launch(Dispatchers.IO) {
            playbackRestoreMutex.withLock {
                if (isShutdown || _state.value.isTransmitting || audio.isTransmitting) return@withLock
                val app = getApplication<Application>() as NrlApplication
                // Re-assert audio focus, output route, and recreate AudioTrack so half-duplex
                // radio HALs (e.g. Hytera PDC680) immediately re-open the speaker path after
                // VOICE_COMMUNICATION AudioRecord/AEC closes.
                runCatching { audio.refreshPlaybackFocus() }
                runCatching { app.audioRoutes.ensureApplied() }
                runCatching { app.audioEngine.recoverPlayback() }
            }
        }
    }

    private fun publishCompanionSnapshot() {
        if (isShutdown) return
        syncSystemChannel()
        syncPushRegistration()
        val state = _state.value
        val now = System.currentTimeMillis()
        val defaultServerLabel = getApplication<Application>().getString(R.string.s_cbf02cab259fbc00)
        val snapshot = CompanionSnapshot(
            network = CompanionNetwork.valueOf(state.selectedNetwork.name),
            destination = when (state.selectedNetwork) {
                NetworkMode.NRL -> state.currentGroup?.name ?: state.selectedServer.displayName(defaultServerLabel)
                NetworkMode.DMR -> state.dmrCompanionDestination
                NetworkMode.FMO -> state.fmoServer.name.ifBlank { state.fmoServer.host }
            },
            speaker = state.activeSpeaker.orEmpty(),
            connection = CompanionConnection.valueOf(state.connectionStatus.name),
            isTransmitting = state.isTransmitting,
            isReceiving = state.activeSpeaker != null,
            generation = companionGeneration,
            updatedAt = now,
            actionToken = companionToken,
            actionExpiresAt = now + 300_000,
            callsign = state.identity,
            groupLabel = when (state.selectedNetwork) {
                NetworkMode.NRL -> state.selectedServer.displayName(defaultServerLabel)
                NetworkMode.DMR -> state.dmrCompanionGroupLabel
                NetworkMode.FMO -> state.fmoServer.callsign.ifBlank { state.fmoServer.host }
            },
            channelCode = when (state.selectedNetwork) {
                NetworkMode.NRL -> state.currentGroup?.let { "#${it.id}" }.orEmpty()
                NetworkMode.DMR -> state.dmrCompanionChannelCode
                NetworkMode.FMO -> state.fmoServer.callsign.trim().ifBlank { state.fmoServer.host }
            },
            channelName = when (state.selectedNetwork) {
                NetworkMode.NRL -> state.currentGroup?.name?.trim().orEmpty()
                NetworkMode.DMR -> state.dmrCompanionChannelName
                NetworkMode.FMO -> state.fmoServer.name.trim().ifBlank { state.fmoServer.host }
            },
        )
        if (!companionGate.shouldUpdate(snapshot, now)) return
        hyteraPdc.updateSnapshot(snapshot)
        bluetoothPtt.setSessionActive(state.connectionStatus == ConnectionStatus.CONNECTED || state.connectionStatus == ConnectionStatus.CONNECTING)
        runCatching {
            companionSaveExecutor.execute {
                if (isShutdown) return@execute
                runCatching { companionStore.save(snapshot) }
                runCatching {
                    CarRepository(getApplication()).saveRooms(state.groups.map {
                        CarRoom(it.id, it.name, it.onlineCount, it.id in state.activeRoomIds || it.id == state.currentGroup?.id, it.lastSpeaker)
                    })
                }
                runCatching { NrlWidgetReceiver.refresh(getApplication()) }
                runCatching { wearBridge.publish(snapshot) }
                if (state.connectionStatus == ConnectionStatus.CONNECTED) {
                    val app = getApplication<Application>() as NrlApplication
                    runCatching {
                        app.startService(
                            Intent(app, PttSessionService::class.java)
                                .setAction(PttSessionService.ACTION_REFRESH)
                                .putExtra(PttSessionService.EXTRA_KEEP_ALIVE, app.audioSettings.isKeepAliveEnabled()),
                        )
                    }
                }
            }
        }
    }

    fun shutdown() {
        synchronized(this) {
            if (isShutdown) return
            isShutdown = true
        }
        companionGeneration++
        _state.update {
            it.copy(
                connectionStatus = ConnectionStatus.DISCONNECTED,
                isTransmitting = false,
                activeSpeaker = null,
                dmrActiveCalls = emptyMap(),
                audioLevel = 0f,
            )
        }
        companionSaveExecutor.shutdownNow()
        val offlineSnapshot = buildDisconnectedCompanionSnapshot()
        runCatching { companionStore.save(offlineSnapshot) }
        runCatching { NrlWidgetReceiver.refresh(getApplication()) }
        roomSyncJob?.cancel()
        nrlKnobSwitchJob?.cancel()
        nrlKnobSwitchJob = null
        nrlKnobRollbackGroup = null
        systemPttJob?.cancel()
        connectionJob?.cancel()
        updateCheckJob?.cancel()
        updateDownloadJob?.cancel()
        speakerTimeout?.cancel()
        tailJob?.cancel()
        backgroundCoordinator.close()
        stopRecordPlayback()
        idleRelease?.close()
        backgroundKeepAlive?.close()
        backgroundKeepAlive = null
        runCatching { (getApplication<Application>() as NrlApplication).audioEngine.silentKeepAliveDither = false }
        saveDmrRecord(dmrRecords.finish())
        saveDmrRecord(dmrSlot1RxRecords.finish())
        saveDmrRecord(dmrSlot2RxRecords.finish())
        dmrActiveCalls.clear()
        dmrSession.close()
        fmoDirectoryStore.saveNow(fmoServerDirectory.snapshot())
        flushDirtyPeersThrottled(force = true)
        closeFmoRuntime()
        fmoProbeCoordinator.close()
        nrlAprs.close()
        localDiscovery.close()
        wearBridge.close()
        audio.close()
        sfuReceiver.close()
        sfuMixer.close()
        sfuRecords.reset()
        nrlPacerActive = false
        java.util.concurrent.locks.LockSupport.unpark(nrlPacerThread)
        receiver.close()
        rigManager.close()
        yaesu.close()
        nrlSession.close()
        if (monitorDelegate.isInitialized()) monitor.disconnect()
        networkReconnectJob?.cancel()
        sessionNetworkMonitor?.close()
        homebrewNetworkMonitor.close()
        homebrew.close()
        cancelLiveTranscription()
        persistHistory()
        hyteraPdc.onAudioRouteRefreshRequested = null
        hyteraPdc.stop()
        bluetoothPtt.stop()
    }

    private fun buildDisconnectedCompanionSnapshot(): CompanionSnapshot {
        val state = _state.value
        val now = System.currentTimeMillis()
        val defaultServerLabel = getApplication<Application>().getString(R.string.s_cbf02cab259fbc00)
        return CompanionSnapshot(
            network = CompanionNetwork.valueOf(state.selectedNetwork.name),
            destination = when (state.selectedNetwork) {
                NetworkMode.NRL -> state.currentGroup?.name ?: state.selectedServer.displayName(defaultServerLabel)
                NetworkMode.DMR -> state.dmrCompanionDestination
                NetworkMode.FMO -> state.fmoServer.name.ifBlank { state.fmoServer.host }
            },
            speaker = "",
            connection = CompanionConnection.DISCONNECTED,
            isTransmitting = false,
            isReceiving = false,
            generation = companionGeneration,
            updatedAt = now,
            actionToken = companionToken,
            actionExpiresAt = now,
            callsign = state.identity,
            groupLabel = when (state.selectedNetwork) {
                NetworkMode.NRL -> state.selectedServer.displayName(defaultServerLabel)
                NetworkMode.DMR -> state.dmrCompanionGroupLabel
                NetworkMode.FMO -> state.fmoServer.callsign.ifBlank { state.fmoServer.host }
            },
            channelCode = when (state.selectedNetwork) {
                NetworkMode.NRL -> state.currentGroup?.let { "#${it.id}" }.orEmpty()
                NetworkMode.DMR -> state.dmrCompanionChannelCode
                NetworkMode.FMO -> state.fmoServer.callsign.trim().ifBlank { state.fmoServer.host }
            },
            channelName = when (state.selectedNetwork) {
                NetworkMode.NRL -> state.currentGroup?.name?.trim().orEmpty()
                NetworkMode.DMR -> state.dmrCompanionChannelName
                NetworkMode.FMO -> state.fmoServer.name.trim().ifBlank { state.fmoServer.host }
            },
        )
    }

    private fun formatDmrActiveSpeaker(calls: Map<Int, DmrActiveCall>): String? = when {
        calls.isEmpty() -> null
        calls.size == 1 -> calls.values.first().speaker
        else -> calls.entries.sortedBy { it.key }.joinToString(" · ") { (s, call) -> "TS$s ${call.speaker}" }
    }

    override fun onCleared() {
        shutdown()
        (getApplication<Application>() as? NrlApplication)?.onViewModelCleared(this)
        super.onCleared()
    }

    private fun pcmLevel(samples: ShortArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        for (s in samples) {
            val v = s.toDouble() / Short.MAX_VALUE
            sum += v * v
        }
        val rms = kotlin.math.sqrt(sum / samples.size).toFloat()
        return (rms * 3.5f).coerceIn(0f, 1f)
    }

    companion object {
        private const val AUTO_UPDATE_COOLDOWN_MS = 12L * 60L * 60L * 1000L
    }
}
