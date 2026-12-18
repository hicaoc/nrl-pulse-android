package com.nrlptt.pttapp.data

import android.content.Context
import com.nrlptt.pttapp.model.AppTab
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.AudioCodec
import com.nrlptt.pttapp.model.DmrConfiguration
import com.nrlptt.pttapp.model.DmrConfigurationJson
import com.nrlptt.pttapp.model.DmrNetworkType
import com.nrlptt.pttapp.model.GroupSortMode
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.model.PttEffectType
import com.nrlptt.pttapp.model.SpectrumStyle
import com.nrlptt.pttapp.model.ServerProfile
import com.nrlptt.pttapp.model.TailToneSelectionState
import com.nrlptt.pttapp.model.VoiceStyle
import com.nrlptt.pttapp.security.KeystoreAesGcmSecretStore
import com.nrlptt.pttapp.security.SecretStore
import com.nrlptt.pttapp.security.ServerCredentialStore

data class SettingsSecrets(
    val dmrPassword: String,
    val savedPassword: String,
    val token: String?,
)

class SettingsStore(context: Context, private val secrets: SecretStore = KeystoreAesGcmSecretStore(context)) {
    private val preferences = context.getSharedPreferences("nrl_settings", Context.MODE_PRIVATE)
    private val credentials = ServerCredentialStore(secrets)

    init { migrateLegacySecrets() }

    /**
     * Loads UI-visible preferences purely from SharedPreferences without touching Android Keystore,
     * so cold start can render the first frame immediately without Binder/TEE latency.
     */
    fun loadFast(): AppUiState = loadInternal(includeSecrets = false)

    fun load(): AppUiState {
        migrateLegacySecrets()
        return loadInternal(includeSecrets = true)
    }

    fun loadSecrets(host: String): SettingsSecrets {
        migrateLegacySecrets()
        val dmrPassword = runCatching { secrets.get(DMR_NAMESPACE, "password")?.toString(Charsets.UTF_8) }.getOrNull() ?: "mmdvm"
        val savedPassword = runCatching { credentials.password(host) }.getOrNull().orEmpty()
        val token = runCatching { credentials.token(host) }.getOrNull()
        return SettingsSecrets(dmrPassword = dmrPassword, savedPassword = savedPassword, token = token)
    }

    private fun loadInternal(includeSecrets: Boolean): AppUiState {
        val defaults = AppUiState()
        val host = preferences.getString("host", defaults.selectedServer.udpHost)!!
        val api = preferences.getString("api", defaults.selectedServer.apiUrl)!!
        val port = preferences.getInt("port", defaults.selectedServer.udpPort)
        val server = ServerProfile(
            id = "$host:$port", name = preferences.getString("server_name", defaults.selectedServer.name)!!,
            apiUrl = api, udpHost = host, udpPort = port,
        )
        val network = runCatching { NetworkMode.valueOf(preferences.getString("network", "NRL")!!) }.getOrDefault(NetworkMode.NRL)
        val style = runCatching { VoiceStyle.valueOf(preferences.getString("voice_style", "RADIO")!!) }.getOrDefault(VoiceStyle.RADIO)
        val codec = runCatching { AudioCodec.valueOf(preferences.getString("codec", "G711")!!) }.getOrDefault(AudioCodec.G711)
        val dmrPassword = if (includeSecrets) {
            runCatching { secrets.get(DMR_NAMESPACE, "password")?.toString(Charsets.UTF_8) }.getOrNull() ?: "mmdvm"
        } else {
            "mmdvm"
        }
        val legacyDmr = DmrConfiguration(
            callsign = preferences.getString("dmr_callsign", "N0CALL")!!,
            dmrId = preferences.getInt("dmr_id", 0),
            password = dmrPassword,
            server = preferences.getString("dmr_server", "dmr.nrlptt.com")!!,
            port = preferences.getInt("dmr_port", 62031),
            networkType = DmrNetworkType.fromRaw(preferences.getString("dmr_network_type", "nrl-dmr")!!),
            colorCode = preferences.getInt("dmr_color", 1),
            slot = preferences.getInt("dmr_slot", 2),
            slot1Talkgroup = preferences.getInt("dmr_tg1", 4601),
            slot2Talkgroup = preferences.getInt("dmr_tg2", 46001),
            slot1Name = preferences.getString("dmr_tg1_name", "中国")!!,
            slot2Name = preferences.getString("dmr_tg2_name", "全国中文")!!,
            dualSlotMonitor = preferences.getBoolean("dmr_dual", true),
            essid = preferences.getInt("dmr_essid", 0),
            module = preferences.getString("dmr_module", "")!!,
            bmOptions = preferences.getString("dmr_bm_options", "")!!,
        )
        val dmr = preferences.getString("dmr_config_json", null)?.let { json ->
            runCatching { DmrConfigurationJson.decode(json).copy(password = dmrPassword) }.getOrNull()
        } ?: legacyDmr
        val tones = NetworkMode.entries.associateWith {
            TailToneSelectionState(
                selectedClipId = preferences.getString("tone_${it.name}_id", "builtin-cw")!!,
                enabled = preferences.getBoolean("tone_${it.name}_enabled", false),
            )
        }
        val recordingByNetwork = NetworkMode.entries.associateWith {
            preferences.getBoolean("record_audio_${it.name}", true)
        }
        return defaults.copy(
            selectedNetwork = network,
            selectedTab = runCatching { AppTab.valueOf(preferences.getString("tab", "VOICE")!!) }.getOrDefault(AppTab.VOICE),
            selectedServer = server,
            callsign = preferences.getString("callsign", "N0CALL")!!,
            ssid = preferences.getInt("ssid", 115).let { if (it == 1) 115 else it },
            username = preferences.getString("username", "")!!,
            mdcIdentity = preferences.getString("mdc_identity", "")!!,
            isGuestMode = preferences.getBoolean("guest", false),
            savedLoginHosts = preferences.getStringSet("saved_login_hosts", emptySet()) ?: emptySet(),
            savedPassword = if (includeSecrets) runCatching { credentials.password(host) }.getOrNull().orEmpty() else "",
            draftMessage = preferences.getString("draft_message", "")!!,
            voiceStyle = style,
            pttEffect = PttEffectType.fromRaw(preferences.getString("ptt_effect_type", null)),
            spectrumStyle = SpectrumStyle.fromRaw(preferences.getString("ptt_spectrum_style", null)),
            groupSortMode = runCatching { GroupSortMode.valueOf(preferences.getString("group_sort", "BY_ID")!!) }.getOrDefault(GroupSortMode.BY_ID),
            conferenceTheme = runCatching { com.nrlptt.pttapp.model.ConferenceTheme.valueOf(preferences.getString("conference_theme", "RADIO")!!) }.getOrDefault(com.nrlptt.pttapp.model.ConferenceTheme.RADIO),
            txCodec = codec,
            speakerVolume = preferences.getFloat("speaker_volume", 0.8f),
            microphoneVolume = preferences.getFloat("microphone_volume", 1f),
            speechRecognition = preferences.getBoolean("speech", false),
            recordAudioByNetwork = recordingByNetwork,
            pttExpanded = preferences.getBoolean("ptt_expanded", false),
            appLanguage = preferences.getString("app_language", "system") ?: "system",
            appThemeMode = runCatching { com.nrlptt.pttapp.model.AppThemeMode.valueOf(preferences.getString("app_theme_mode", "SYSTEM")!!) }.getOrDefault(com.nrlptt.pttapp.model.AppThemeMode.SYSTEM),
            speechLanguage = preferences.getString("speech_language", "zh-CN") ?: "zh-CN",
            dmr = dmr,
            fmoCallsign = preferences.getString("fmo_callsign", "")!!,
            fmoSsid = preferences.getInt("fmo_ssid", 0).coerceIn(0, 15),
            locationSharing = preferences.getBoolean("location_sharing", false),
            blockedCallsigns = preferences.getStringSet("blocked", emptySet()) ?: emptySet(),
            tailToneSelections = tones,
            appUpdate = defaults.appUpdate.copy(
                autoCheckEnabled = preferences.getBoolean("auto_check_updates", true),
            ),
        )
    }

    fun save(state: AppUiState) {
        runCatching { secrets.put(DMR_NAMESPACE, "password", state.dmr.password.toByteArray()) }
        preferences.edit()
            .putString("network", state.selectedNetwork.name)
            .putString("tab", state.selectedTab.name)
            .putString("host", state.selectedServer.udpHost)
            .putString("api", state.selectedServer.apiUrl)
            .putInt("port", state.selectedServer.udpPort)
            .putString("server_name", state.selectedServer.name)
            .putString("callsign", state.callsign)
            .putInt("ssid", state.ssid)
            .putString("username", state.username)
            .putString("mdc_identity", state.mdcIdentity)
            .putBoolean("guest", state.isGuestMode)
            .putString("voice_style", state.voiceStyle.name)
            .putString("ptt_effect_type", state.pttEffect.rawValue)
            .putString("ptt_spectrum_style", state.spectrumStyle.rawValue)
            .putString("draft_message", state.draftMessage)
            .putString("group_sort", state.groupSortMode.name)
            .putString("conference_theme", state.conferenceTheme.name)
            .putString("codec", state.txCodec.name)
            .putFloat("speaker_volume", state.speakerVolume)
            .putFloat("microphone_volume", state.microphoneVolume)
            .putBoolean("speech", state.speechRecognition)
            .putBoolean("ptt_expanded", state.pttExpanded)
            .putString("app_language", state.appLanguage)
            .putString("app_theme_mode", state.appThemeMode.name)
            .putString("speech_language", state.speechLanguage)
            .putString("dmr_callsign", state.dmr.callsign)
            .putInt("dmr_id", state.dmr.dmrId)
            .remove("dmr_password")
            .putString("dmr_server", state.dmr.server)
            .putString("dmr_config_json", DmrConfigurationJson.encode(state.dmr.copy(password = "")))
            .putString("dmr_network_type", state.dmr.networkType.rawValue)
            .putInt("dmr_color", state.dmr.colorCode)
            .putInt("dmr_port", state.dmr.port)
            .putInt("dmr_slot", state.dmr.slot)
            .putInt("dmr_tg1", state.dmr.slot1Talkgroup)
            .putInt("dmr_tg2", state.dmr.slot2Talkgroup)
            .putString("dmr_tg1_name", state.dmr.slot1Name)
            .putString("dmr_tg2_name", state.dmr.slot2Name)
            .putInt("dmr_essid", state.dmr.essid)
            .putString("dmr_module", state.dmr.module)
            .putString("dmr_bm_options", state.dmr.bmOptions)
            .putBoolean("dmr_dual", state.dmr.dualSlotMonitor)
            .putString("fmo_callsign", state.fmoCallsign)
            .putInt("fmo_ssid", state.fmoSsid)
            .putBoolean("location_sharing", state.locationSharing)
            .putBoolean("auto_check_updates", state.appUpdate.autoCheckEnabled)
            .putStringSet("blocked", state.blockedCallsigns)
            .apply {
                state.tailToneSelections.forEach { (network, selection) ->
                    putString("tone_${network.name}_id", selection.selectedClipId)
                    putBoolean("tone_${network.name}_enabled", selection.enabled)
                }
                NetworkMode.entries.forEach { network ->
                    putBoolean("record_audio_${network.name}", state.isRecordingEnabled(network))
                }
            }
            .apply()
    }

    fun token(host: String): String? = runCatching { credentials.token(host) }.getOrNull()
    fun shouldRestoreConnection(): Boolean = preferences.getBoolean("restore_connection", false)
    fun setRestoreConnection(enabled: Boolean) {
        preferences.edit().putBoolean("restore_connection", enabled).apply()
    }
    fun lastConnectedFmoServerId(): String = preferences.getString("last_connected_fmo_server_id", "").orEmpty()
    fun setLastConnectedFmoServerId(serverId: String) {
        preferences.edit().putString("last_connected_fmo_server_id", serverId.trim()).apply()
    }
    fun skippedUpdateVersion(): String = preferences.getString("skipped_update_version", "").orEmpty()
    fun setSkippedUpdateVersion(version: String) {
        preferences.edit().putString("skipped_update_version", version).apply()
    }
    fun lastUpdateCheckMs(): Long = preferences.getLong("last_update_check_ms", 0L)
    fun setLastUpdateCheckMs(timestampMs: Long) {
        preferences.edit().putLong("last_update_check_ms", timestampMs).apply()
    }
    fun saveToken(host: String, token: String?) {
        runCatching {
            if (token == null) secrets.delete(credentialsNamespace(host), "token") else credentials.saveToken(host, token)
        }
        updateSavedLoginHosts(host)
    }
    fun password(host: String): String = runCatching { credentials.password(host) }.getOrNull().orEmpty()
    fun username(host: String): String = runCatching { credentials.username(host) }.getOrNull().orEmpty()
    fun saveCredentials(host: String, username: String, password: String, remember: Boolean) {
        runCatching { credentials.saveLogin(host, username, password, remember) }
        updateSavedLoginHosts(host)
        preferences.edit().putString("username", username).apply()
    }

    fun clearCredentials(host: String) {
        runCatching { credentials.clear(host) }
        updateSavedLoginHosts(host)
    }

    private fun updateSavedLoginHosts(host: String) {
        val hosts = preferences.getStringSet("saved_login_hosts", emptySet()).orEmpty().toMutableSet()
        if (runCatching { credentials.token(host) }.getOrNull() != null) {
            hosts += host.trim().lowercase()
        } else hosts -= host.trim().lowercase()
        preferences.edit().putStringSet("saved_login_hosts", hosts).apply()
    }

    private fun migrateLegacySecrets() {
        runCatching {
            val snapshot = preferences.all
            var migrated = false
            val editor = preferences.edit()
            snapshot.forEach { (key, value) ->
                val secret = value as? String ?: return@forEach
                when {
                    key.startsWith("token_") -> {
                        credentials.saveToken(key.removePrefix("token_"), secret)
                        editor.remove(key)
                        migrated = true
                    }
                    key.startsWith("password_") -> {
                        val host = key.removePrefix("password_")
                        credentials.saveLogin(host, preferences.getString("username", "").orEmpty(), secret, secret.isNotEmpty())
                        editor.remove(key)
                        migrated = true
                    }
                    key == "dmr_password" -> {
                        secrets.put(DMR_NAMESPACE, "password", secret.toByteArray())
                        editor.remove(key)
                        migrated = true
                    }
                }
            }
            if (migrated) editor.commit()
        }
    }

    private fun credentialsNamespace(host: String) = "nrl/${host.trim().lowercase()}"

    private companion object { const val DMR_NAMESPACE = "dmr/config" }
}
