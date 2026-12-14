package com.nrlptt.pttapp.audio

interface AudioSettingsStorage {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
}

enum class BluetoothAudioMode { AUTO, HFP, A2DP, BLE_AUDIO, HEARING_AID }

class AudioPlaybackSettings(private val storage: AudioSettingsStorage) {
    fun bluetoothMode(): BluetoothAudioMode = when (storage.getString(BLUETOOTH_MODE_KEY)?.lowercase()) {
        "auto" -> BluetoothAudioMode.AUTO
        "hfp" -> BluetoothAudioMode.HFP
        "ble_audio" -> BluetoothAudioMode.BLE_AUDIO
        "hearing_aid" -> BluetoothAudioMode.HEARING_AID
        else -> BluetoothAudioMode.A2DP
    }
    fun setBluetoothMode(mode: BluetoothAudioMode) = storage.putString(BLUETOOTH_MODE_KEY, mode.name.lowercase())
    fun isKeepAliveEnabled() = storage.getBoolean(KEEP_ALIVE_KEY, true)
    fun setKeepAliveEnabled(enabled: Boolean) = storage.putBoolean(KEEP_ALIVE_KEY, enabled)
    fun isLiveActivitySpeakerEnabled() = storage.getBoolean(LIVE_ACTIVITY_SPEAKER_KEY, true)
    fun setLiveActivitySpeakerEnabled(enabled: Boolean) = storage.putBoolean(LIVE_ACTIVITY_SPEAKER_KEY, enabled)

    companion object {
        const val BLUETOOTH_MODE_KEY = "bluetooth_audio_mode"
        const val KEEP_ALIVE_KEY = "background_silent_keep_alive_enabled"
        const val LIVE_ACTIVITY_SPEAKER_KEY = "dynamic_island_speaker_enabled"
        fun allowsHfp(mode: BluetoothAudioMode, conference: Boolean) = mode == BluetoothAudioMode.HFP || mode == BluetoothAudioMode.AUTO || conference
        fun allowsA2dp(mode: BluetoothAudioMode, conference: Boolean) = mode == BluetoothAudioMode.A2DP || mode == BluetoothAudioMode.AUTO || conference
    }
}

class AudioIdleReleaseController(
    private val state: AudioSessionState,
    private val scheduler: AudioTaskScheduler = DefaultAudioTaskScheduler(),
    private val keepAliveEnabled: () -> Boolean = { false },
) : AutoCloseable {
    private var pending: AudioTaskHandle? = null

    @Synchronized
    fun schedule(delayMs: Long = AudioSessionState.DEFAULT_IDLE_RELEASE_DELAY_MS, shouldRelease: () -> Boolean = { true }, onReleased: () -> Unit = {}) {
        cancel()
        if (keepAliveEnabled()) return
        pending = scheduler.schedule(delayMs) {
            synchronized(this) {
                if (!keepAliveEnabled() && shouldRelease()) {
                    state.stop()
                    onReleased()
                }
                pending = null
            }
        }
    }

    @Synchronized
    fun cancel() {
        pending?.cancel()
        pending = null
    }

    override fun close() {
        cancel()
        scheduler.close()
    }
}
