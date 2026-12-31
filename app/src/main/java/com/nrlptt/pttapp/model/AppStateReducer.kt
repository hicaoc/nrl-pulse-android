package com.nrlptt.pttapp.model

import com.nrlptt.pttapp.network.fmo.FmoBeaconConfiguration
import com.nrlptt.pttapp.network.aprs.NrlAprsBeaconSettings
import com.nrlptt.pttapp.location.LocationDisplaySettings
import java.util.UUID

sealed interface AppAction {
    data class SelectNetwork(val network: NetworkMode) : AppAction
    data class SelectTab(val tab: AppTab) : AppAction
    data class DraftChanged(val text: String) : AppAction
    data object SendText : AppAction
    data object PttDown : AppAction
    data object PttUp : AppAction
    data object TogglePttExpanded : AppAction
    data object StartPttKeyLearning : AppAction
    data object StartBluetoothDirectPttLearning : AppAction
    data object CancelPttKeyLearning : AppAction
    data class CapturePttKey(val binding: PttKeyBinding) : AppAction
    data object ClearPttKeyBinding : AppAction
    data class StartShortcutKeyLearning(val action: ShortcutAction) : AppAction
    data object CancelShortcutKeyLearning : AppAction
    data class BindShortcutKey(val action: ShortcutAction, val trigger: ShortcutTrigger) : AppAction
    data class ClearShortcutKey(val action: ShortcutAction) : AppAction
    data object ClearAllShortcutKeys : AppAction
    data class SetPlaybackMuted(val muted: Boolean) : AppAction
    data class SetSoftwarePttEnabled(val enabled: Boolean) : AppAction
    data object ToggleVoiceStyle : AppAction
    data class SetPttEffect(val effect: PttEffectType) : AppAction
    data class SetSpectrumStyle(val style: SpectrumStyle) : AppAction
    data class SetCodec(val codec: AudioCodec) : AppAction
    data class SetSpeechRecognition(val enabled: Boolean) : AppAction
    data class SetNetworkRecording(val network: NetworkMode, val enabled: Boolean) : AppAction
    data class SetAppLanguage(val language: String) : AppAction
    data class SetThemeMode(val mode: AppThemeMode) : AppAction
    data class SetSpeechLanguage(val language: String) : AppAction
    data class TranscribeRecord(val record: CallRecord) : AppAction
    data class ReportRecord(val record: CallRecord, val reason: String, val details: String) : AppAction
    data class SetSpeakerVolume(val value: Float) : AppAction
    data class SetMicrophoneVolume(val value: Float) : AppAction
    data class SelectServer(val server: ServerProfile) : AppAction
    data class AddServer(val server: ServerProfile) : AppAction
    data class UpdateServer(val originalId: String, val server: ServerProfile) : AppAction
    data class DeleteServer(val id: String) : AppAction
    data class SetLegalConsent(val accepted: Boolean) : AppAction
    data class JoinGroup(val group: PttGroup) : AppAction
    data object LeaveRoom : AppAction
    data class ToggleSpeakerMute(val speaker: String) : AppAction
    data class SetConferenceTheme(val theme: ConferenceTheme) : AppAction
    data class CreateGroup(val name: String, val type: Int, val note: String) : AppAction
    data class UpdateGroup(val group: PttGroup, val name: String, val type: Int, val note: String) : AppAction
    data class DeleteGroup(val group: PttGroup) : AppAction
    data class SetDeviceMute(val device: PttDevice, val groupId: Int, val receive: Boolean, val muted: Boolean) : AppAction
    data class SendDeviceAt(val device: PttDevice, val command: String) : AppAction
    data class UpdateDevice(val device: PttDevice, val name: String, val qth: String, val dmrId: String, val priority: Int) : AppAction
    data class DeleteDevice(val device: PttDevice) : AppAction
    data object RefreshLocalDevices : AppAction
    data object RefreshMyDevices : AppAction
    data object RefreshAllDevices : AppAction
    data class AddLocalDevice(val host: String, val port: Int) : AppAction
    data class SendLocalAt(val device: com.nrlptt.pttapp.network.local.NrlLocalDevice, val command: String) : AppAction
    data object RefreshAdmin : AppAction
    data class AdminMutate(val operation: String, val id: Int, val fields: Map<String, String>) : AppAction
    data class UpdateProfile(val callsign: String, val ssid: Int, val dmrId: String, val mdcId: String) : AppAction
    data class ChangeProfilePassword(val oldPassword: String, val newPassword: String) : AppAction
    data class LoadGroupDetail(val group: PttGroup) : AppAction
    data class JoinDeviceToGroup(val device: PttDevice, val group: PttGroup) : AppAction
    data class ToggleMonitorRoom(val group: PttGroup) : AppAction
    data object ToggleGroupSort : AppAction
    data class Login(val username: String, val password: String, val remember: Boolean) : AppAction
    data class LoginWithOidcCredentials(val username: String, val password: String) : AppAction
    data class LoginWithLongToken(val token: String) : AppAction
    data class LoginWithDeviceMac(val hamIdUsername: String = "", val hamIdPassword: String = "") : AppAction
    data class GuestLogin(val callsign: String, val ssid: Int) : AppAction
    data object Logout : AppAction
    data class LogoutServer(val server: ServerProfile) : AppAction
    data object Connect : AppAction
    data object Disconnect : AppAction
    data object RefreshServers : AppAction
    data object RefreshGroups : AppAction
    data class SetDmrConfiguration(val configuration: DmrConfiguration) : AppAction
    data class SetDmrSlot(val slot: Int) : AppAction
    data object ToggleDmrDualSlot : AppAction
    data class SetDmrTalkgroup(val slot: Int, val id: Int, val name: String = "", val saveToFavorites: Boolean = false) : AppAction
    data class SetDmrFavorites(val favorites: List<DmrTalkgroup>, val renamedFrom: Int? = null, val renamedTo: Int? = null) : AppAction
    data object UpdateRadioId : AppAction
    data class SetRadioIdSource(val url: String) : AppAction
    data object ResetRadioIdSource : AppAction
    data class ImportRadioId(val uri: String) : AppAction
    data class SetFmoIdentity(val callsign: String, val ssid: Int) : AppAction
    data class SelectFmoServer(val server: FmoServer) : AppAction
    data class RetryFmoServerProbe(val server: FmoServer) : AppAction
    data class ToggleFmoFavorite(val server: FmoServer) : AppAction
    data class DeleteFmoServer(val server: FmoServer) : AppAction
    data object RefreshFmoAprs : AppAction
    data object ToggleFmoMqtt : AppAction
    data class FmoLogin(val username: String, val password: String) : AppAction
    data object FmoLogout : AppAction
    data object FmoRequestCertificate : AppAction
    data object FmoPresentLogin : AppAction
    data object FmoDismissLogin : AppAction
    data class ImportFmoCertificate(val slot: String, val uri: String) : AppAction
    data object DeleteFmoCertificates : AppAction
    data class SendFmoQso(val peer: String, val peerUid: Long, val grid: String, val comment: String, val frequencyHz: Long) : AppAction
    data class SendFmoBeacon(val configuration: FmoBeaconConfiguration) : AppAction
    data class SetTailToneEnabled(val network: NetworkMode, val enabled: Boolean) : AppAction
    data class SelectTailTone(val network: NetworkMode, val clipId: String) : AppAction
    data class AddTailTone(val clip: TailToneClip) : AppAction
    data class DeleteTailTone(val clipId: String) : AppAction
    data class ImportTailTone(val uri: String) : AppAction
    data class SaveRecordedTailTone(val samples: ShortArray, val name: String) : AppAction
    data class PlayTailTone(val clip: TailToneClip) : AppAction
    data class ShareTailTone(val clip: TailToneClip) : AppAction
    data class SendTailTone(val clip: TailToneClip) : AppAction
    data class SetLocationSharing(val enabled: Boolean) : AppAction
    data class SetLocationSettings(val settings: LocationDisplaySettings) : AppAction
    data class ToggleTrack(val peerId: String) : AppAction
    data class ClearTrack(val peerId: String) : AppAction
    data class SetNrlAprsSettings(val settings: NrlAprsBeaconSettings) : AppAction
    data object SendNrlAprsBeacon : AppAction
    data object OpenYaesu : AppAction
    data object CloseYaesu : AppAction
    data class YaesuCommand(val operation: String, val value: String = "", val secondaryValue: String = "") : AppAction
    data class SetRigMode(val active: Boolean) : AppAction
    data class SelectRigProfile(val profileId: String) : AppAction
    data class SelectRigSkin(val skin: com.nrlptt.pttapp.rig.model.RigUiSkin) : AppAction
    data class SetRigDemoMode(val enabled: Boolean) : AppAction
    data class UpdateRigConfig(val config: com.nrlptt.pttapp.rig.model.RigUserConfig) : AppAction
    data class RigCommand(val operation: String, val value: String = "", val secondaryValue: String = "") : AppAction
    data object ClearRigSerialLog : AppAction
    data object AddYaesuFavorite : AppAction
    data class DeleteYaesuFavorite(val id: String) : AppAction
    data class SelectYaesuFavorite(val favorite: com.nrlptt.pttapp.yaesu.YaesuFavorite) : AppAction
    data class ToggleFavorite(val peerId: String) : AppAction
    data class BlockUser(val callsign: String) : AppAction
    data class UnblockUser(val callsign: String) : AppAction
    data class ClearHistory(val network: NetworkMode? = null, val server: String? = null, val groupId: Int? = null) : AppAction
    data class DeleteRecord(val id: String) : AppAction
    data class DeleteRecords(val ids: Set<String>) : AppAction
    data class PlayRecord(val record: CallRecord) : AppAction
    data object StopRecordPlayback : AppAction
    data object StartOidc : AppAction
    data class CompleteOidcToken(val token: String) : AppAction
    data class OidcError(val message: String) : AppAction
    data class CheckForUpdates(val manual: Boolean = true) : AppAction
    data class SetAutoCheckUpdates(val enabled: Boolean) : AppAction
    data object OpenUpdateDialog : AppAction
    data object DismissUpdateDialog : AppAction
    data object SkipAvailableUpdate : AppAction
    data object StartUpdateDownload : AppAction
    data object CancelUpdateDownload : AppAction
    data object InstallDownloadedUpdate : AppAction
    data object OpenReleasePageInBrowser : AppAction
    data object DismissError : AppAction
}

object AppStateReducer {
    fun selectNetwork(state: AppUiState, network: NetworkMode) =
        state.copy(
            selectedNetwork = network,
            rigModeActive = false,
            isTransmitting = false,
            activeSpeaker = null,
            dmrActiveCalls = emptyMap(),
            fmoActiveSpeakerUser = null,
            fmoActiveSpeakerUid = null,
            fmoActiveSpeakerCodec = "",
            connectionStatus = ConnectionStatus.DISCONNECTED,
            statusMessage = "",
            roomJoinedAt = null,
            speakerLevels = emptyList(),
        )

    fun sendText(state: AppUiState, text: String): AppUiState {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return state
        val message = ChatMessage(
            id = UUID.randomUUID().toString(),
            sender = state.identity,
            text = trimmed,
            timestamp = System.currentTimeMillis(),
            isSelf = true,
            network = state.selectedNetwork,
            groupId = state.currentGroup?.id ?: 0,
        )
        return state.copy(messages = state.messages + message, draftMessage = "")
    }

    fun reduce(state: AppUiState, action: AppAction): AppUiState = when (action) {
        is AppAction.SelectNetwork -> selectNetwork(state, action.network)
        is AppAction.SelectTab -> state.copy(selectedTab = action.tab)
        is AppAction.DraftChanged -> state.copy(draftMessage = action.text)
        AppAction.SendText -> sendText(state, state.draftMessage)
        AppAction.StartPttKeyLearning -> state.copy(isLearningPttKey = true, isLearningBluetoothDirect = false, learningShortcutAction = null)
        AppAction.StartBluetoothDirectPttLearning -> state.copy(isLearningPttKey = true, isLearningBluetoothDirect = true, learningShortcutAction = null)
        AppAction.CancelPttKeyLearning -> state.copy(isLearningPttKey = false, isLearningBluetoothDirect = false)
        is AppAction.CapturePttKey -> state.copy(pttKeyBinding = action.binding, isLearningPttKey = false, isLearningBluetoothDirect = false)
        AppAction.ClearPttKeyBinding -> state.copy(pttKeyBinding = PttKeyBinding())
        is AppAction.StartShortcutKeyLearning -> state.copy(
            learningShortcutAction = action.action,
            isLearningPttKey = false,
            isLearningBluetoothDirect = false,
        )
        AppAction.CancelShortcutKeyLearning -> state.copy(learningShortcutAction = null)
        is AppAction.BindShortcutKey -> state.copy(
            shortcutKeyMap = state.shortcutKeyMap.withBinding(action.action, action.trigger),
            learningShortcutAction = null,
        )
        is AppAction.ClearShortcutKey -> state.copy(
            shortcutKeyMap = state.shortcutKeyMap.withoutBinding(action.action),
        )
        AppAction.ClearAllShortcutKeys -> state.copy(
            shortcutKeyMap = ShortcutKeyMap(),
            learningShortcutAction = null,
        )
        is AppAction.SetPlaybackMuted -> state.copy(playbackMuted = action.muted)
        is AppAction.SetSoftwarePttEnabled -> state.copy(softwarePttEnabled = action.enabled)
        AppAction.PttDown -> state.copy(isTransmitting = true, audioLevel = 0.65f)
        AppAction.PttUp -> state.copy(isTransmitting = false, audioLevel = 0f)
        AppAction.TogglePttExpanded -> state.copy(pttExpanded = !state.pttExpanded)
        AppAction.ToggleVoiceStyle -> state.copy(voiceStyle = if (state.voiceStyle == VoiceStyle.RADIO) VoiceStyle.CLASSIC else VoiceStyle.RADIO)
        is AppAction.SetPttEffect -> state.copy(pttEffect = action.effect)
        is AppAction.SetSpectrumStyle -> state.copy(spectrumStyle = action.style)
        is AppAction.SetCodec -> if (state.isTransmitting || state.currentGroup?.isConference == true || state.currentGroup?.isSfu == true) state else state.copy(txCodec = action.codec)
        is AppAction.SetSpeechRecognition -> state.copy(speechRecognition = action.enabled)
        is AppAction.SetNetworkRecording -> state.copy(
            recordAudioByNetwork = state.recordAudioByNetwork + (action.network to action.enabled),
        )
        is AppAction.SetAppLanguage -> state.copy(appLanguage = action.language)
        is AppAction.SetThemeMode -> state.copy(appThemeMode = action.mode)
        is AppAction.SetSpeechLanguage -> state.copy(speechLanguage = action.language)
        is AppAction.TranscribeRecord, is AppAction.ReportRecord -> state
        is AppAction.SetSpeakerVolume -> state.copy(speakerVolume = action.value.coerceIn(0f, 1f))
        is AppAction.SetMicrophoneVolume -> state.copy(microphoneVolume = action.value.coerceIn(0f, 2f))
        is AppAction.SelectServer -> state.copy(selectedServer = action.server, currentGroup = null, groups = emptyList(), connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "", isTransmitting = false, activeSpeaker = null, playingRecordId = null)
        is AppAction.AddServer -> state.copy(servers = (state.servers.filterNot { it.id == action.server.id } + action.server).sortedBy { it.name })
        is AppAction.UpdateServer -> {
            val selected = state.selectedServer.id == action.originalId
            state.copy(
                servers = (state.servers.filterNot { it.id == action.originalId || it.id == action.server.id } + action.server).sortedBy { it.name },
                selectedServer = if (selected) action.server else state.selectedServer,
                currentGroup = if (selected) null else state.currentGroup,
                groups = if (selected) emptyList() else state.groups,
            )
        }
        is AppAction.DeleteServer -> {
            val selected = state.selectedServer.id == action.id
            state.copy(
                servers = state.servers.filterNot { it.id == action.id },
                selectedServer = if (selected) ServerProfile() else state.selectedServer,
                isLoggedIn = if (selected) false else state.isLoggedIn,
                isAdmin = if (selected) false else state.isAdmin,
                currentGroup = if (selected) null else state.currentGroup,
                groups = if (selected) emptyList() else state.groups,
                connectionStatus = if (selected) ConnectionStatus.DISCONNECTED else state.connectionStatus,
            )
        }
        is AppAction.SetLegalConsent -> state.copy(hasAcceptedLegal = action.accepted)
        is AppAction.JoinGroup -> state.copy(
            currentGroup = action.group, activeSpeaker = null,
            roomJoinedAt = if (state.currentGroup?.id == action.group.id) state.roomJoinedAt else System.currentTimeMillis(),
            txCodec = when {
                action.group.isConference -> AudioCodec.G711
                action.group.isSfu -> AudioCodec.OPUS
                else -> state.txCodec
            },
        )
        AppAction.LeaveRoom -> state.copy(currentGroup = null, roomJoinedAt = null, speakerLevels = emptyList(), activeSpeaker = null, isTransmitting = false)
        is AppAction.ToggleSpeakerMute -> {
            val existing = state.speakerLevels.firstOrNull { it.id == action.speaker }
            if (existing == null) state.copy(speakerLevels = state.speakerLevels + com.nrlptt.pttapp.model.SpeakerLevel(action.speaker, 0f, false, true))
            else state.copy(speakerLevels = state.speakerLevels.map { if (it.id == action.speaker) it.copy(muted = !it.muted) else it })
        }
        is AppAction.SetConferenceTheme -> state.copy(conferenceTheme = action.theme)
        is AppAction.CreateGroup -> state
        is AppAction.UpdateGroup -> {
            val updated = action.group.copy(name = action.name, type = action.type, note = action.note)
            state.copy(
                groups = state.groups.map { if (it.id == updated.id) updated else it },
                currentGroup = state.currentGroup?.takeIf { it.id == updated.id }?.let { updated } ?: state.currentGroup,
            )
        }
        is AppAction.DeleteGroup -> state.copy(
            groups = state.groups.filterNot { it.id == action.group.id },
            currentGroup = state.currentGroup?.takeIf { it.id != action.group.id },
        )
        is AppAction.SetDeviceMute, is AppAction.SendDeviceAt, is AppAction.UpdateDevice, is AppAction.DeleteDevice,
        AppAction.RefreshLocalDevices, AppAction.RefreshMyDevices, AppAction.RefreshAllDevices, is AppAction.AddLocalDevice, is AppAction.SendLocalAt, AppAction.RefreshAdmin,
        is AppAction.AdminMutate, is AppAction.ChangeProfilePassword -> state
        is AppAction.UpdateProfile -> state.copy(callsign = action.callsign.uppercase(), ssid = action.ssid.coerceIn(1, 255), dmrIdentity = action.dmrId, mdcIdentity = action.mdcId)
        is AppAction.GuestLogin -> state.copy(callsign = action.callsign.uppercase(), ssid = action.ssid.coerceIn(1, 255), isGuestMode = true, isLoggedIn = false, isAdmin = false)
        AppAction.Logout -> state.copy(isLoggedIn = false, isAdmin = false, isGuestMode = false, username = "", currentGroup = null, groups = emptyList(), connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "", selectedTab = AppTab.VOICE)
        is AppAction.LogoutServer -> if (state.selectedServer.id == action.server.id) {
            state.copy(isLoggedIn = false, isAdmin = false, isGuestMode = false, username = "", currentGroup = null, groups = emptyList(), connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "")
        } else state
        AppAction.Connect -> state.copy(connectionStatus = ConnectionStatus.CONNECTING, statusMessage = "连接中")
        AppAction.RefreshServers -> state.copy(isLoadingServers = true)
        AppAction.RefreshGroups -> state.copy(isLoadingGroups = true)
        AppAction.ToggleGroupSort -> state.copy(groupSortMode = if (state.groupSortMode == GroupSortMode.BY_ID) GroupSortMode.RECENT_ACTIVE else GroupSortMode.BY_ID)
        is AppAction.LoadGroupDetail, is AppAction.ToggleMonitorRoom, is AppAction.JoinDeviceToGroup -> state
        AppAction.Disconnect -> state.copy(connectionStatus = ConnectionStatus.DISCONNECTED, statusMessage = "", isTransmitting = false, activeSpeaker = null, dmrActiveCalls = emptyMap())
        is AppAction.SetDmrConfiguration -> state.copy(dmr = action.configuration)
        is AppAction.SetDmrSlot -> state.copy(dmr = state.dmr.withSlot(action.slot))
        AppAction.ToggleDmrDualSlot -> state.copy(dmr = state.dmr.copy(dualSlotMonitor = !state.dmr.dualSlotMonitor))
        is AppAction.SetDmrTalkgroup -> {
            val base = if (action.saveToFavorites && action.id in 1..0xffffff) {
                val trimmedName = action.name.trim()
                val existing = state.dmr.favoriteTalkgroups
                val updated = if (existing.any { it.id == action.id }) {
                    existing.map { if (it.id == action.id) DmrTalkgroup(action.id, trimmedName.ifEmpty { it.name }) else it }
                } else {
                    existing + DmrTalkgroup(action.id, trimmedName)
                }
                state.dmr.withUpdatedFavorites(updated)
            } else {
                state.dmr
            }
            state.copy(dmr = base.withTalkgroup(action.slot, action.id, action.name))
        }
        is AppAction.SetDmrFavorites -> state.copy(dmr = state.dmr.withUpdatedFavorites(action.favorites, action.renamedFrom, action.renamedTo))
        AppAction.UpdateRadioId, is AppAction.SetRadioIdSource, AppAction.ResetRadioIdSource, is AppAction.ImportRadioId -> state
        is AppAction.SetFmoIdentity -> state.copy(fmoCallsign = action.callsign.uppercase(), fmoSsid = action.ssid.coerceIn(0, 15))
        is AppAction.SelectFmoServer -> state.copy(fmoServer = action.server)
        is AppAction.RetryFmoServerProbe, is AppAction.ToggleFmoFavorite, is AppAction.DeleteFmoServer,
        AppAction.RefreshFmoAprs, AppAction.ToggleFmoMqtt -> state
        is AppAction.FmoLogin, AppAction.FmoLogout, AppAction.FmoRequestCertificate, AppAction.FmoPresentLogin,
        AppAction.FmoDismissLogin, is AppAction.ImportFmoCertificate, AppAction.DeleteFmoCertificates,
        is AppAction.SendFmoQso, is AppAction.SendFmoBeacon -> state
        is AppAction.SetTailToneEnabled -> state.copy(tailToneSelections = state.tailToneSelections + (action.network to (state.tailToneSelections[action.network] ?: TailToneSelectionState()).copy(enabled = action.enabled)))
        is AppAction.SelectTailTone -> state.copy(tailToneSelections = state.tailToneSelections + (action.network to (state.tailToneSelections[action.network] ?: TailToneSelectionState()).copy(selectedClipId = action.clipId)))
        is AppAction.AddTailTone -> state.copy(tailTones = state.tailTones.filterNot { it.id == action.clip.id } + action.clip)
        is AppAction.DeleteTailTone -> {
            val remaining = state.tailTones.filterNot { it.id == action.clipId }
            state.copy(
                tailTones = remaining,
                tailToneSelections = state.tailToneSelections.mapValues { TailToneSelectionState.afterDelete(it.value, action.clipId, remaining) },
            )
        }
        is AppAction.BlockUser -> state.copy(blockedCallsigns = state.blockedCallsigns + action.callsign.uppercase())
        is AppAction.UnblockUser -> state.copy(blockedCallsigns = state.blockedCallsigns - action.callsign.uppercase())
        is AppAction.ClearHistory -> state.copy(
            records = state.records.filterNot {
                (action.network == null || it.network == action.network) &&
                    (action.server == null || it.server == action.server) &&
                    (action.groupId == null || it.groupId == action.groupId)
            },
            messages = state.messages.filterNot {
                (action.network == null || it.network == action.network) &&
                    (action.groupId == null || it.groupId == action.groupId)
            },
        )
        is AppAction.DeleteRecord -> state.copy(
            records = state.records.filterNot { it.id == action.id },
            messages = state.messages.filterNot { it.id == action.id },
            playingRecordId = if (state.playingRecordId == action.id) null else state.playingRecordId,
        )
        is AppAction.DeleteRecords -> state.copy(
            records = state.records.filterNot { it.id in action.ids },
            messages = state.messages.filterNot { it.id in action.ids },
            playingRecordId = if (state.playingRecordId in action.ids) null else state.playingRecordId,
        )
        is AppAction.ToggleFavorite -> state.copy(peers = state.peers.map { if (it.id == action.peerId) it.copy(favorite = !it.favorite) else it })
        is AppAction.SetLocationSharing -> state.copy(locationSharing = action.enabled, locationSettings = state.locationSettings.copy(sharingEnabled = action.enabled))
        is AppAction.SetLocationSettings -> state.copy(locationSettings = action.settings, locationSharing = action.settings.sharingEnabled)
        is AppAction.ToggleTrack -> state.copy(visibleTrackIds = if (action.peerId in state.visibleTrackIds) state.visibleTrackIds - action.peerId else state.visibleTrackIds + action.peerId)
        is AppAction.ClearTrack -> state.copy(tracks = state.tracks - action.peerId, visibleTrackIds = state.visibleTrackIds - action.peerId)
        is AppAction.SetNrlAprsSettings -> state.copy(nrlAprsSettings = action.settings)
        AppAction.SendNrlAprsBeacon -> state
        AppAction.OpenYaesu -> state.copy(showYaesu = true)
        AppAction.CloseYaesu -> state.copy(showYaesu = false)
        is AppAction.YaesuCommand, is AppAction.SelectYaesuFavorite, is AppAction.DeleteYaesuFavorite -> state
        AppAction.AddYaesuFavorite -> state
        is AppAction.SetRigMode -> state.copy(
            rigModeActive = action.active,
            selectedTab = if (action.active) AppTab.VOICE else state.selectedTab,
        )
        is AppAction.SelectRigProfile, is AppAction.SelectRigSkin, is AppAction.SetRigDemoMode, is AppAction.UpdateRigConfig, is AppAction.RigCommand, AppAction.ClearRigSerialLog -> state
        AppAction.DismissError, AppAction.StartOidc -> if (action is AppAction.DismissError) state.copy(errorMessage = null) else state
        is AppAction.CompleteOidcToken -> state.copy(isLoggingIn = true, errorMessage = null)
        is AppAction.OidcError -> state.copy(isLoggingIn = false, errorMessage = action.message)
        is AppAction.PlayRecord -> state.copy(playingRecordId = action.record.id)
        AppAction.StopRecordPlayback -> state.copy(playingRecordId = null)
        is AppAction.Login -> state.copy(username = action.username, isLoggingIn = true, errorMessage = null)
        is AppAction.LoginWithOidcCredentials, is AppAction.LoginWithLongToken, is AppAction.LoginWithDeviceMac -> state.copy(isLoggingIn = true, errorMessage = null)
        is AppAction.SetAutoCheckUpdates -> state.copy(appUpdate = state.appUpdate.copy(autoCheckEnabled = action.enabled))
        AppAction.OpenUpdateDialog -> state.copy(appUpdate = state.appUpdate.copy(showDialog = state.appUpdate.availableRelease != null, errorMessage = null))
        AppAction.DismissUpdateDialog -> state.copy(appUpdate = state.appUpdate.copy(showDialog = false))
        AppAction.SkipAvailableUpdate -> state.copy(appUpdate = state.appUpdate.copy(showDialog = false, availableRelease = null, downloadedApkPath = null, errorMessage = null, needsInstallPermission = false))
        is AppAction.CheckForUpdates, AppAction.StartUpdateDownload, AppAction.CancelUpdateDownload,
        AppAction.InstallDownloadedUpdate, AppAction.OpenReleasePageInBrowser -> state
        is AppAction.ImportTailTone, is AppAction.SaveRecordedTailTone, is AppAction.PlayTailTone, is AppAction.ShareTailTone, is AppAction.SendTailTone -> state
    }
}
