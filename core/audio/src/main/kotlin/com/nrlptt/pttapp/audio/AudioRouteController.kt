package com.nrlptt.pttapp.audio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

data class AudioRoute(
    val type: AudioOutputRoute,
    val name: String,
    val deviceId: Int? = null,
)

internal data class AudioStreamDecision(
    val playbackRouteType: AudioOutputRoute,
    val useMediaStream: Boolean,
)

internal object AudioRoutePolicy {
    /**
     * Resolves whether playback/audio-mode should use `MODE_NORMAL` + `USAGE_MEDIA` (leaving
     * Bluetooth SCO closed so AVRCP media keys such as Hytera 87/88 remain active) or
     * `MODE_IN_COMMUNICATION` (opening HFP SCO / communication device).
     *
     * For HFP (and BLE Headset) with AVRCP standby enabled:
     * - IDLE (!isTransmitting && !isReceivingAudio): stay in MODE_NORMAL with SCO closed so
     *   AVRCP PTT keys (87/88) always work.
     * - RX or TX (isTransmitting || isReceivingAudio): open HFP SCO / communication device so
     *   incoming voice plays through the Bluetooth speaker-mic and outgoing voice records from
     *   the Bluetooth speaker-mic's microphone.
     */
    fun resolveStreamDecision(
        effectiveType: AudioOutputRoute,
        hasA2dp: Boolean,
        isBleSpeaker: Boolean,
        preferAvrcpStandby: Boolean,
        isTransmitting: Boolean,
        isReceivingAudio: Boolean = false,
    ): AudioStreamDecision {
        if (effectiveType == AudioOutputRoute.BLUETOOTH_A2DP) {
            return AudioStreamDecision(AudioOutputRoute.BLUETOOTH_A2DP, useMediaStream = true)
        }
        if (effectiveType == AudioOutputRoute.BLUETOOTH_BLE_AUDIO && isBleSpeaker) {
            return AudioStreamDecision(AudioOutputRoute.BLUETOOTH_BLE_AUDIO, useMediaStream = true)
        }
        if (preferAvrcpStandby) {
            when (effectiveType) {
                AudioOutputRoute.BLUETOOTH_HFP -> {
                    // Like SmartPTT's BluetoothUtil.needKeepSco = !isBluetoothA2dpOn:
                    // Dual-mode headsets with A2DP (e.g. AIRTWS) keep both IDLE and RX playback
                    // on A2DP (MODE_NORMAL, SCO closed) so AVRCP 87/88 PTT keys stay responsive;
                    // HFP-only headsets without A2DP open SCO on RX as well as TX.
                    if (!isTransmitting && (hasA2dp || !isReceivingAudio)) {
                        val playbackType = if (hasA2dp) AudioOutputRoute.BLUETOOTH_A2DP else AudioOutputRoute.BLUETOOTH_HFP
                        return AudioStreamDecision(playbackType, useMediaStream = true)
                    }
                }
                AudioOutputRoute.BLUETOOTH_BLE_AUDIO -> {
                    if (!isTransmitting && !isReceivingAudio) {
                        return AudioStreamDecision(AudioOutputRoute.BLUETOOTH_BLE_AUDIO, useMediaStream = true)
                    }
                }
                AudioOutputRoute.SPEAKER, AudioOutputRoute.WIRED_HEADSET -> {
                    return AudioStreamDecision(effectiveType, useMediaStream = true)
                }
                else -> Unit
            }
        }
        return AudioStreamDecision(effectiveType, useMediaStream = false)
    }
}

class AudioRouteController(
    private val context: Context,
    private val settings: AudioPlaybackSettings,
    private val onChanged: (AudioRoute) -> Unit = {},
    private val onOutputDeviceChanged: (device: AudioDeviceInfo?, useMediaStream: Boolean) -> Unit = { _, _ -> },
    private val onInputDeviceChanged: (device: AudioDeviceInfo?) -> Unit = {},
    private val onMediaModeEntered: () -> Unit = {},
    private val onScoPlaybackReady: () -> Unit = {},
    private val onDiagLog: (String) -> Unit = {},
) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val prefs = context.getSharedPreferences("nrl_audio_route", Context.MODE_PRIVATE)
    private val routeLock = Any()

    var selectedMode: AudioOutputRoute = loadSavedMode()
        private set

    var activeRoute: AudioRoute = AudioRoute(AudioOutputRoute.SPEAKER, "扬声器")
        private set

    var selectedRoute: AudioRoute = AudioRoute(selectedMode, displayNameFor(selectedMode))
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private var scoStateReceiverRegistered = false

    @Volatile
    private var preferAvrcpStandby: Boolean = false

    @Volatile
    private var isTransmitting: Boolean = false

    @Volatile
    private var isReceivingAudio: Boolean = false

    @Volatile
    private var lastRxActivityAtMs: Long = 0L

    // SmartPTT-style SCO state machine: track ACTION_SCO_AUDIO_STATE_UPDATED and queue pending
    // start/stop requests while SCO is in SCO_AUDIO_STATE_CONNECTING so rapid PTT cycles never race.
    @Volatile
    private var currentScoState: Int = AudioManager.SCO_AUDIO_STATE_DISCONNECTED

    @Volatile
    private var pendingScoOp: Int = PENDING_SCO_NONE

    @Volatile
    private var startScoCount: Int = 0

    @Volatile
    private var needPostTxA2dpWake: Boolean = false

    @Volatile
    private var lastScoTxUsedCommFallback: Boolean = false

    private val scoPlaybackWakeRunnable = Runnable {
        if (!isTransmitting && (activeRoute.type == AudioOutputRoute.BLUETOOTH_HFP || activeRoute.type == AudioOutputRoute.BLUETOOTH_A2DP)) {
            onScoPlaybackReady()
        }
    }

    private val postTxA2dpWakeRunnable = Runnable {
        if (!isTransmitting && needPostTxA2dpWake) {
            needPostTxA2dpWake = false
            @Suppress("DEPRECATION")
            onDiagLog("postTxA2dpWake fired amMode=${audioModeName(manager.mode)} sco=${scoStateName(currentScoState)} a2dpOn=${manager.isBluetoothA2dpOn}")
            onScoPlaybackReady()
        }
    }

    private val scoStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED) return
            val state = intent.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, AudioManager.SCO_AUDIO_STATE_DISCONNECTED)
            val prevState = intent.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_PREVIOUS_STATE, -1)
            currentScoState = state
            @Suppress("DEPRECATION")
            onDiagLog(
                "SCO_STATE ${scoStateName(prevState)}->${scoStateName(state)} " +
                    "tx=$isTransmitting amMode=${audioModeName(manager.mode)} " +
                    "scoOn=${manager.isBluetoothScoOn} a2dpOn=${manager.isBluetoothA2dpOn} " +
                    "pending=$pendingScoOp wake=$needPostTxA2dpWake",
            )
            when (pendingScoOp) {
                PENDING_SCO_START -> {
                    if (state == AudioManager.SCO_AUDIO_STATE_CONNECTED) {
                        pendingScoOp = PENDING_SCO_NONE
                    } else if (state == AudioManager.SCO_AUDIO_STATE_DISCONNECTED) {
                        pendingScoOp = PENDING_SCO_NONE
                        startLegacyScoLocked()
                    }
                }
                PENDING_SCO_STOP -> {
                    if (state == AudioManager.SCO_AUDIO_STATE_DISCONNECTED) {
                        pendingScoOp = PENDING_SCO_NONE
                        stopLegacyScoLocked()
                    } else if (state == AudioManager.SCO_AUDIO_STATE_CONNECTED) {
                        stopLegacyScoLocked()
                    }
                }
            }
            if (state == AudioManager.SCO_AUDIO_STATE_CONNECTED && isTransmitting && preferAvrcpStandby && !lastScoTxUsedCommFallback) {
                // Like SmartPTT MyDynamicBroadcastReceiver on SCO_AUDIO_STATE_CONNECTED:
                // keep AudioManager in MODE_NORMAL so AVRCP 88 release keys stay unblocked.
                runCatching {
                    if (manager.mode != AudioManager.MODE_NORMAL) {
                        manager.mode = AudioManager.MODE_NORMAL
                    }
                }
            }
            if (state == AudioManager.SCO_AUDIO_STATE_CONNECTED && !isTransmitting && activeRoute.type == AudioOutputRoute.BLUETOOTH_HFP) {
                val hasA2dp = availableRoutes().any { it.type == AudioOutputRoute.BLUETOOTH_A2DP }
                if (!hasA2dp) {
                    mainHandler.removeCallbacks(scoPlaybackWakeRunnable)
                    mainHandler.postDelayed(scoPlaybackWakeRunnable, SCO_PLAYBACK_WAKE_DELAY_MS)
                }
            } else if (state == AudioManager.SCO_AUDIO_STATE_DISCONNECTED && !isTransmitting && needPostTxA2dpWake) {
                // Bluetooth SCO just finished tearing down and A2DP is unsuspending:
                // wait 250ms for A2DP sink to resume, then recover AudioTrack & wake speaker amp.
                mainHandler.removeCallbacks(postTxA2dpWakeRunnable)
                mainHandler.postDelayed(postTxA2dpWakeRunnable, A2DP_POST_SCO_WAKE_DELAY_MS)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun startLegacyScoLocked() {
        if (currentScoState == AudioManager.SCO_AUDIO_STATE_CONNECTING) {
            pendingScoOp = PENDING_SCO_START
            return
        }
        if (currentScoState == AudioManager.SCO_AUDIO_STATE_CONNECTED && manager.isBluetoothScoOn) {
            pendingScoOp = PENDING_SCO_NONE
            return
        }
        runCatching {
            manager.isSpeakerphoneOn = false
            manager.isBluetoothScoOn = true
            manager.startBluetoothSco()
            startScoCount++
            pendingScoOp = PENDING_SCO_NONE
            onDiagLog("startBluetoothSco() count=$startScoCount amMode=${audioModeName(manager.mode)} curSco=${scoStateName(currentScoState)}")
        }
    }

    @Suppress("DEPRECATION")
    private fun stopLegacyScoLocked() {
        if (currentScoState == AudioManager.SCO_AUDIO_STATE_CONNECTING) {
            pendingScoOp = PENDING_SCO_STOP
            return
        }
        val scoOn = runCatching { manager.isBluetoothScoOn }.getOrDefault(false)
        if (startScoCount == 0 && currentScoState == AudioManager.SCO_AUDIO_STATE_DISCONNECTED && !scoOn) {
            pendingScoOp = PENDING_SCO_NONE
            return
        }
        runCatching {
            manager.isBluetoothScoOn = false
            val times = maxOf(1, startScoCount)
            repeat(times) { manager.stopBluetoothSco() }
            startScoCount = 0
            pendingScoOp = PENDING_SCO_NONE
            onDiagLog("stopBluetoothSco() x$times amMode=${audioModeName(manager.mode)} curSco=${scoStateName(currentScoState)}")
        }
    }

    init {
        registerScoStateReceiver()
    }

    private fun registerScoStateReceiver() {
        if (scoStateReceiverRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
        runCatching {
            val sticky = if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(scoStateReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(scoStateReceiver, filter)
            }
            if (sticky != null) {
                currentScoState = sticky.getIntExtra(
                    AudioManager.EXTRA_SCO_AUDIO_STATE,
                    AudioManager.SCO_AUDIO_STATE_DISCONNECTED,
                )
            }
            scoStateReceiverRegistered = true
        }
    }

    private val rxIdleCheckRunnable = object : Runnable {
        override fun run() {
            if (!isReceivingAudio) return
            val elapsed = SystemClock.elapsedRealtime() - lastRxActivityAtMs
            val remaining = RX_SCO_HANG_MS - elapsed
            if (remaining > 50L) {
                mainHandler.postDelayed(this, remaining)
                return
            }
            isReceivingAudio = false
            if (preferAvrcpStandby && !isTransmitting) {
                select(selectedMode)
            }
        }
    }

    fun setPreferAvrcpStandby(enabled: Boolean) {
        if (preferAvrcpStandby == enabled) return
        preferAvrcpStandby = enabled
        select(selectedMode)
    }

    fun shouldUseMediaFocus(): Boolean =
        preferAvrcpStandby || activeRoute.type == AudioOutputRoute.BLUETOOTH_A2DP

    fun notifyPlaybackActivity() {
        lastRxActivityAtMs = SystemClock.elapsedRealtime()
        if (isReceivingAudio) return
        isReceivingAudio = true
        mainHandler.removeCallbacks(rxIdleCheckRunnable)
        mainHandler.postDelayed(rxIdleCheckRunnable, RX_SCO_HANG_MS)
        if (preferAvrcpStandby && !isTransmitting) {
            select(selectedMode)
        }
    }

    fun clearPlaybackActivity() {
        mainHandler.removeCallbacks(rxIdleCheckRunnable)
        if (!isReceivingAudio) return
        isReceivingAudio = false
        if (preferAvrcpStandby && !isTransmitting) {
            select(selectedMode)
        }
    }

    fun setTransmitting(transmitting: Boolean) {
        val changed = isTransmitting != transmitting
        isTransmitting = transmitting
        onDiagLog("setTransmitting($transmitting) changed=$changed route=${activeRoute.type} sel=$selectedMode avrcp=$preferAvrcpStandby")
        if (transmitting) {
            needPostTxA2dpWake = false
            lastScoTxUsedCommFallback = false
            mainHandler.removeCallbacks(scoPlaybackWakeRunnable)
            mainHandler.removeCallbacks(postTxA2dpWakeRunnable)
            if (changed && preferAvrcpStandby) {
                select(selectedMode)
            }
            waitForScoIfNeeded()
        } else {
            val hasA2dp = availableRoutes().any { it.type == AudioOutputRoute.BLUETOOTH_A2DP }
            if (changed && activeRoute.type == AudioOutputRoute.BLUETOOTH_HFP && preferAvrcpStandby && hasA2dp) {
                // Like SmartPTT AudioRecordManager$1: dual-mode A2DP+HFP headsets (e.g. AIRTWS)
                // close SCO immediately on TX release, then recover/wake A2DP playback once SCO
                // finishes tearing down so incoming voice never stays silent.
                isReceivingAudio = false
                needPostTxA2dpWake = true
                mainHandler.removeCallbacks(rxIdleCheckRunnable)
                mainHandler.removeCallbacks(scoPlaybackWakeRunnable)
                mainHandler.removeCallbacks(postTxA2dpWakeRunnable)
                select(selectedMode)
                mainHandler.postDelayed(postTxA2dpWakeRunnable, A2DP_POST_SCO_FALLBACK_MS)
                mainHandler.postDelayed(scoPlaybackWakeRunnable, A2DP_POST_SCO_RETRY_MS)
            } else if (changed && activeRoute.type == AudioOutputRoute.BLUETOOTH_HFP) {
                // HFP-only headsets without A2DP keep SCO alive briefly after TX release so
                // incoming replies bind cleanly onto the active Bluetooth SCO speaker path.
                lastRxActivityAtMs = SystemClock.elapsedRealtime()
                isReceivingAudio = true
                mainHandler.removeCallbacks(rxIdleCheckRunnable)
                mainHandler.postDelayed(rxIdleCheckRunnable, TX_SCO_HANG_MS)
                select(selectedMode)
                mainHandler.removeCallbacks(scoPlaybackWakeRunnable)
                mainHandler.postDelayed(scoPlaybackWakeRunnable, SCO_PLAYBACK_WAKE_DELAY_MS)
                mainHandler.postDelayed(scoPlaybackWakeRunnable, SCO_PLAYBACK_WAKE_RETRY_MS)
            } else if (changed && preferAvrcpStandby) {
                select(selectedMode)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun waitForScoIfNeeded() {
        if (Looper.myLooper() == Looper.getMainLooper()) return
        if (activeRoute.type != AudioOutputRoute.BLUETOOTH_HFP) return
        val avrcpNormalScoTx = preferAvrcpStandby && isTransmitting
        val waitMs = if (avrcpNormalScoTx) SCO_NORMAL_CONNECT_WAIT_MS else SCO_CONNECT_WAIT_MS
        val startedAt = SystemClock.elapsedRealtime()
        val deadline = startedAt + waitMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (!isTransmitting) return
            val ready = if (Build.VERSION.SDK_INT >= 31 && !avrcpNormalScoTx) {
                runCatching {
                    manager.communicationDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        currentScoState == AudioManager.SCO_AUDIO_STATE_CONNECTED
                }.getOrDefault(false)
            } else {
                currentScoState == AudioManager.SCO_AUDIO_STATE_CONNECTED
            }
            if (ready) {
                onDiagLog("waitForSco READY in ${SystemClock.elapsedRealtime() - startedAt}ms sco=${scoStateName(currentScoState)} amMode=${audioModeName(manager.mode)} scoOn=${manager.isBluetoothScoOn}")
                return
            }
            try {
                Thread.sleep(25L)
            } catch (_: InterruptedException) {
                return
            }
        }
        onDiagLog("waitForSco timeout(${SystemClock.elapsedRealtime() - startedAt}ms) sco=${scoStateName(currentScoState)} amMode=${audioModeName(manager.mode)} scoOn=${manager.isBluetoothScoOn}")
        if (avrcpNormalScoTx && currentScoState == AudioManager.SCO_AUDIO_STATE_CONNECTING) {
            val extraDeadline = SystemClock.elapsedRealtime() + SCO_CONNECTING_GRACE_MS
            while (SystemClock.elapsedRealtime() < extraDeadline && isTransmitting) {
                if (currentScoState == AudioManager.SCO_AUDIO_STATE_CONNECTED) return
                try {
                    Thread.sleep(25L)
                } catch (_: InterruptedException) {
                    return
                }
            }
        }
        if (avrcpNormalScoTx && Build.VERSION.SDK_INT >= 31 && isTransmitting &&
            currentScoState == AudioManager.SCO_AUDIO_STATE_DISCONNECTED
        ) {
            lastScoTxUsedCommFallback = true
            synchronized(routeLock) {
                if (!isTransmitting) return
                runCatching { manager.mode = AudioManager.MODE_IN_COMMUNICATION }
                val commDevices = runCatching { manager.availableCommunicationDevices }.getOrDefault(emptyList())
                val scoDevice = findCommunicationDevice(commDevices, AudioOutputRoute.BLUETOOTH_HFP, preferredDeviceId = null)
                if (scoDevice != null) {
                    runCatching { manager.setCommunicationDevice(scoDevice) }
                }
            }
            val fallbackDeadline = SystemClock.elapsedRealtime() + SCO_FALLBACK_WAIT_MS
            while (SystemClock.elapsedRealtime() < fallbackDeadline) {
                val ready = runCatching {
                    manager.communicationDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        currentScoState == AudioManager.SCO_AUDIO_STATE_CONNECTED
                }.getOrDefault(false)
                if (ready) return
                try {
                    Thread.sleep(25L)
                } catch (_: InterruptedException) {
                    return
                }
            }
        }
    }

    private fun loadSavedMode(): AudioOutputRoute =
        runCatching { AudioOutputRoute.valueOf(prefs.getString("selected_mode", AudioOutputRoute.AUTOMATIC.name)!!) }
            .getOrDefault(AudioOutputRoute.AUTOMATIC)

    private fun saveMode(mode: AudioOutputRoute) {
        prefs.edit().putString("selected_mode", mode.name).apply()
    }

    fun availableRoutes(): List<AudioRoute> {
        val raw = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return raw.mapNotNull { device ->
            val type = mapDeviceType(device.type) ?: return@mapNotNull null
            val friendlyName = friendlyDeviceName(type, device.productName?.toString().orEmpty(), device.type)
            AudioRoute(type, friendlyName, device.id)
        }.distinctBy { it.type to it.name }
    }

    private fun mapDeviceType(deviceType: Int): AudioOutputRoute? = when {
        deviceType == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> AudioOutputRoute.RECEIVER
        deviceType == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioOutputRoute.SPEAKER
        deviceType == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            deviceType == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            deviceType == AudioDeviceInfo.TYPE_USB_HEADSET ||
            deviceType == AudioDeviceInfo.TYPE_USB_DEVICE -> AudioOutputRoute.WIRED_HEADSET
        deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> AudioOutputRoute.BLUETOOTH_HFP
        deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> AudioOutputRoute.BLUETOOTH_A2DP
        Build.VERSION.SDK_INT >= 31 && (
            deviceType == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                deviceType == AudioDeviceInfo.TYPE_BLE_SPEAKER
            ) -> AudioOutputRoute.BLUETOOTH_BLE_AUDIO
        Build.VERSION.SDK_INT >= 33 && deviceType == AudioDeviceInfo.TYPE_BLE_BROADCAST -> AudioOutputRoute.BLUETOOTH_BLE_AUDIO
        Build.VERSION.SDK_INT >= 28 && deviceType == AudioDeviceInfo.TYPE_HEARING_AID -> AudioOutputRoute.BLUETOOTH_HEARING_AID
        else -> null
    }

    private fun friendlyDeviceName(type: AudioOutputRoute, productName: String, rawType: Int): String {
        val trimmed = productName.trim()
        val label = if (trimmed.isNotEmpty() && !trimmed.equals(Build.MODEL, ignoreCase = true)) trimmed else ""
        return when (type) {
            AudioOutputRoute.RECEIVER -> "听筒"
            AudioOutputRoute.SPEAKER -> "扬声器"
            AudioOutputRoute.WIRED_HEADSET -> if (label.isNotEmpty()) label else "有线 / USB 耳机"
            AudioOutputRoute.BLUETOOTH_HFP -> if (label.isNotEmpty()) "$label (HFP)" else "蓝牙耳机 (HFP)"
            AudioOutputRoute.BLUETOOTH_A2DP -> if (label.isNotEmpty()) "$label (A2DP)" else "蓝牙音频 (A2DP)"
            AudioOutputRoute.BLUETOOTH_BLE_AUDIO -> {
                val suffix = if (Build.VERSION.SDK_INT >= 31 && rawType == AudioDeviceInfo.TYPE_BLE_SPEAKER) "LE 扬声器" else "LE Audio"
                if (label.isNotEmpty()) "$label ($suffix)" else "蓝牙 ($suffix)"
            }
            AudioOutputRoute.BLUETOOTH_HEARING_AID -> if (label.isNotEmpty()) "$label (助听器)" else "蓝牙助听器 (ASHA)"
            AudioOutputRoute.AUTOMATIC -> "自动"
        }
    }

    private fun displayNameFor(route: AudioOutputRoute): String = when (route) {
        AudioOutputRoute.AUTOMATIC -> "自动"
        AudioOutputRoute.RECEIVER -> "听筒"
        AudioOutputRoute.SPEAKER -> "扬声器"
        AudioOutputRoute.WIRED_HEADSET -> "有线耳机"
        AudioOutputRoute.BLUETOOTH_HFP -> "蓝牙 HFP"
        AudioOutputRoute.BLUETOOTH_A2DP -> "蓝牙 A2DP"
        AudioOutputRoute.BLUETOOTH_BLE_AUDIO -> "蓝牙 LE Audio"
        AudioOutputRoute.BLUETOOTH_HEARING_AID -> "蓝牙助听器"
    }

    fun connectedBluetoothModes(): Set<BluetoothAudioMode> {
        val devices = availableRoutes()
        return buildSet {
            if (devices.any { it.type == AudioOutputRoute.BLUETOOTH_HFP }) add(BluetoothAudioMode.HFP)
            if (devices.any { it.type == AudioOutputRoute.BLUETOOTH_A2DP }) add(BluetoothAudioMode.A2DP)
            if (devices.any { it.type == AudioOutputRoute.BLUETOOTH_BLE_AUDIO }) add(BluetoothAudioMode.BLE_AUDIO)
            if (devices.any { it.type == AudioOutputRoute.BLUETOOTH_HEARING_AID }) add(BluetoothAudioMode.HEARING_AID)
        }
    }

    fun hasBluetoothConnected(): Boolean = connectedBluetoothModes().isNotEmpty()

    fun currentProtocol(): String = when (activeRoute.type) {
        AudioOutputRoute.BLUETOOTH_HFP -> when {
            preferAvrcpStandby && isTransmitting && lastScoTxUsedCommFallback -> "HFP (通话SCO)"
            preferAvrcpStandby && isTransmitting -> "HFP (音乐SCO)"
            preferAvrcpStandby && !isTransmitting -> "HFP (A2DP放音·按需SCO)"
            else -> "HFP (SCO)"
        }
        AudioOutputRoute.BLUETOOTH_A2DP -> "A2DP"
        AudioOutputRoute.BLUETOOTH_BLE_AUDIO -> "LE Audio (LC3)"
        AudioOutputRoute.BLUETOOTH_HEARING_AID -> "助听器 (ASHA)"
        else -> if (!hasBluetoothConnected()) "未连接蓝牙" else when (settings.bluetoothMode()) {
            BluetoothAudioMode.AUTO -> "自动"
            BluetoothAudioMode.HFP -> "HFP"
            BluetoothAudioMode.A2DP -> "A2DP"
            BluetoothAudioMode.BLE_AUDIO -> "LE Audio"
            BluetoothAudioMode.HEARING_AID -> "助听器"
        }
    }

    fun activeDisplayName(): String = activeRoute.name

    fun activeBadge(): String = when (selectedMode) {
        AudioOutputRoute.AUTOMATIC -> "自动模式 · ${displayNameFor(activeRoute.type)}"
        AudioOutputRoute.RECEIVER -> "手动固定 · 听筒"
        AudioOutputRoute.SPEAKER -> "手动固定 · 扬声器"
        AudioOutputRoute.WIRED_HEADSET -> "手动选择 · 有线耳机"
        AudioOutputRoute.BLUETOOTH_HFP -> "手动选择 · 蓝牙 HFP"
        AudioOutputRoute.BLUETOOTH_A2DP -> "手动选择 · 蓝牙 A2DP"
        AudioOutputRoute.BLUETOOTH_BLE_AUDIO -> "手动选择 · 蓝牙 LE Audio"
        AudioOutputRoute.BLUETOOTH_HEARING_AID -> "手动选择 · 蓝牙助听器"
    }

    fun registerDeviceCallback(onDevicesChanged: () -> Unit): AutoCloseable {
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = onDevicesChanged()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = onDevicesChanged()
        }
        runCatching { manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper())) }
        return AutoCloseable { runCatching { manager.unregisterAudioDeviceCallback(callback) } }
    }

    fun ensureApplied() {
        select(selectedMode)
    }

    fun applyBluetoothMode(mode: BluetoothAudioMode) {
        settings.setBluetoothMode(mode)
        // If user is currently on a Bluetooth route or in AUTOMATIC mode, switch protocol immediately!
        val isOnBluetoothOrAuto = selectedMode == AudioOutputRoute.AUTOMATIC || selectedMode.isBluetooth()
        if (isOnBluetoothOrAuto) {
            val targetRoute = when (mode) {
                BluetoothAudioMode.AUTO -> AudioOutputRoute.AUTOMATIC
                BluetoothAudioMode.HFP -> if (connectedBluetoothModes().contains(BluetoothAudioMode.HFP)) AudioOutputRoute.BLUETOOTH_HFP else AudioOutputRoute.AUTOMATIC
                BluetoothAudioMode.A2DP -> if (connectedBluetoothModes().contains(BluetoothAudioMode.A2DP)) AudioOutputRoute.BLUETOOTH_A2DP else AudioOutputRoute.AUTOMATIC
                BluetoothAudioMode.BLE_AUDIO -> if (connectedBluetoothModes().contains(BluetoothAudioMode.BLE_AUDIO)) AudioOutputRoute.BLUETOOTH_BLE_AUDIO else AudioOutputRoute.AUTOMATIC
                BluetoothAudioMode.HEARING_AID -> if (connectedBluetoothModes().contains(BluetoothAudioMode.HEARING_AID)) AudioOutputRoute.BLUETOOTH_HEARING_AID else AudioOutputRoute.AUTOMATIC
            }
            if (selectedMode == AudioOutputRoute.AUTOMATIC) {
                select(AudioOutputRoute.AUTOMATIC)
            } else {
                select(targetRoute)
            }
        } else {
            // Even if currently pinned to Speaker/Receiver, keep preference saved and notify UI
            onChanged(activeRoute)
        }
    }

    fun selectDevice(deviceId: Int): Boolean {
        val target = availableRoutes().firstOrNull { it.deviceId == deviceId } ?: return false
        // Sync Bluetooth protocol preference when user taps a specific Bluetooth profile device
        when (target.type) {
            AudioOutputRoute.BLUETOOTH_HFP -> settings.setBluetoothMode(BluetoothAudioMode.HFP)
            AudioOutputRoute.BLUETOOTH_A2DP -> settings.setBluetoothMode(BluetoothAudioMode.A2DP)
            AudioOutputRoute.BLUETOOTH_BLE_AUDIO -> settings.setBluetoothMode(BluetoothAudioMode.BLE_AUDIO)
            AudioOutputRoute.BLUETOOTH_HEARING_AID -> settings.setBluetoothMode(BluetoothAudioMode.HEARING_AID)
            else -> Unit
        }
        return select(target.type, preferredDeviceId = deviceId)
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun select(route: AudioOutputRoute, preferredDeviceId: Int? = null): Boolean = synchronized(routeLock) {
        selectLocked(route, preferredDeviceId)
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun selectLocked(route: AudioOutputRoute, preferredDeviceId: Int? = null): Boolean {
        val devices = availableRoutes()
        val effectiveType = if (route == AudioOutputRoute.AUTOMATIC) {
            resolveAutomaticRoute(devices)
        } else {
            route
        }

        val target = preferredDeviceId?.let { id -> devices.firstOrNull { it.deviceId == id } }
            ?: devices.firstOrNull { it.type == effectiveType }

        if (route !in listOf(AudioOutputRoute.AUTOMATIC, AudioOutputRoute.RECEIVER, AudioOutputRoute.SPEAKER) && target == null) {
            return false
        }

        val rawOutputDeviceInfo = findOutputDevice(effectiveType, preferredDeviceId)
        val isBleSpeaker = effectiveType == AudioOutputRoute.BLUETOOTH_BLE_AUDIO &&
            Build.VERSION.SDK_INT >= 31 &&
            rawOutputDeviceInfo?.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
        val hasA2dp = devices.any { it.type == AudioOutputRoute.BLUETOOTH_A2DP }
        val decision = AudioRoutePolicy.resolveStreamDecision(
            effectiveType = effectiveType,
            hasA2dp = hasA2dp,
            isBleSpeaker = isBleSpeaker,
            preferAvrcpStandby = preferAvrcpStandby,
            isTransmitting = isTransmitting,
            isReceivingAudio = isReceivingAudio,
        )
        val useMediaStream = decision.useMediaStream
        val outputDeviceInfo = if (decision.playbackRouteType == effectiveType) {
            rawOutputDeviceInfo
        } else {
            findOutputDevice(decision.playbackRouteType, preferredDeviceId = null)
        }

        if (useMediaStream) {
            // A2DP, BLE Speaker, and AVRCP-compatible standby routes must keep SCO closed
            // and AudioManager in MODE_NORMAL so Bluetooth AVRCP PTT keys (e.g. 87/88) are not blocked.
            if (Build.VERSION.SDK_INT >= 31) {
                runCatching { manager.clearCommunicationDevice() }
            }
            if (Build.VERSION.SDK_INT < 31 || startScoCount > 0 || runCatching { manager.isBluetoothScoOn }.getOrDefault(false)) {
                stopLegacyScoLocked()
            }
            runCatching {
                manager.isSpeakerphoneOn = false
                manager.mode = AudioManager.MODE_NORMAL
            }
        } else {
            // Like SmartPTT's AndroidUtil.updateAudioMode (which lets AIRTWS 87/88 release keys
            // pass through while recording over HFP SCO): when AVRCP media-key PTT is active on
            // HFP TX, keep AudioManager in MODE_NORMAL and open SCO via startBluetoothSco().
            // If a strict Android 12+ ROM refuses SCO in MODE_NORMAL, waitForScoIfNeeded()
            // automatically promotes to MODE_IN_COMMUNICATION + setCommunicationDevice(SCO).
            val avrcpNormalScoTx = effectiveType == AudioOutputRoute.BLUETOOTH_HFP &&
                isTransmitting &&
                preferAvrcpStandby
            if (avrcpNormalScoTx) {
                runCatching { manager.mode = AudioManager.MODE_NORMAL }
                startLegacyScoLocked()
            } else {
                runCatching { manager.mode = AudioManager.MODE_IN_COMMUNICATION }
                if (Build.VERSION.SDK_INT >= 31) {
                    val commDevices = runCatching { manager.availableCommunicationDevices }.getOrDefault(emptyList())
                    val commDevice = findCommunicationDevice(commDevices, effectiveType, preferredDeviceId)
                    val setOk = commDevice != null && runCatching { manager.setCommunicationDevice(commDevice) }.getOrDefault(false)
                    if (!setOk) {
                        runCatching { manager.clearCommunicationDevice() }
                        if (effectiveType == AudioOutputRoute.BLUETOOTH_HFP) {
                            startLegacyScoLocked()
                        } else {
                            stopLegacyScoLocked()
                            runCatching { manager.isSpeakerphoneOn = (effectiveType == AudioOutputRoute.SPEAKER) }
                        }
                    }
                } else {
                    // Legacy Android 7–11 routing with SmartPTT SCO state machine
                    if (effectiveType == AudioOutputRoute.BLUETOOTH_HFP) {
                        startLegacyScoLocked()
                    } else {
                        stopLegacyScoLocked()
                        runCatching { manager.isSpeakerphoneOn = (effectiveType == AudioOutputRoute.SPEAKER) }
                    }
                }
            }
        }

        // Update AudioTrack.preferredDevice, AudioRecord.preferredDevice & stream usage immediately!
        // For dual-mode A2DP+HFP headsets in AVRCP music-player mode (e.g. AIRTWS): keep AudioTrack
        // on USAGE_MEDIA + A2DP even during half-duplex TX so we never spin up a VoIP playback
        // stream (which triggers call-mode AVRCP suppression) or break A2DP playback after TX.
        val keepA2dpPlaybackTrack = effectiveType == AudioOutputRoute.BLUETOOTH_HFP &&
            preferAvrcpStandby &&
            hasA2dp
        val effectiveOutputDevice = if (keepA2dpPlaybackTrack) {
            findOutputDevice(AudioOutputRoute.BLUETOOTH_A2DP, preferredDeviceId = null) ?: outputDeviceInfo
        } else {
            outputDeviceInfo
        }
        val effectiveOutputUseMedia = if (keepA2dpPlaybackTrack) true else useMediaStream
        val inputDeviceInfo = if (useMediaStream) null else findInputDevice(effectiveType)
        onDiagLog(
            "select($route->$effectiveType) tx=$isTransmitting rx=$isReceivingAudio avrcp=$preferAvrcpStandby " +
                "hasA2dp=$hasA2dp useMedia=$useMediaStream outMedia=$effectiveOutputUseMedia " +
                "outDev=${effectiveOutputDevice?.type} inDev=${inputDeviceInfo?.type} " +
                "amMode=${audioModeName(manager.mode)} scoOn=${manager.isBluetoothScoOn} a2dpOn=${manager.isBluetoothA2dpOn}",
        )
        onInputDeviceChanged(inputDeviceInfo)
        onOutputDeviceChanged(effectiveOutputDevice, effectiveOutputUseMedia)
        if (useMediaStream) {
            mainHandler.removeCallbacks(scoPlaybackWakeRunnable)
            onMediaModeEntered()
        } else if (effectiveType == AudioOutputRoute.BLUETOOTH_HFP && !isTransmitting) {
            mainHandler.removeCallbacks(scoPlaybackWakeRunnable)
            mainHandler.postDelayed(scoPlaybackWakeRunnable, SCO_PLAYBACK_WAKE_RETRY_MS)
        }

        selectedMode = route
        saveMode(route)
        activeRoute = target ?: AudioRoute(effectiveType, displayNameFor(effectiveType))
        selectedRoute = if (route == AudioOutputRoute.AUTOMATIC) {
            AudioRoute(AudioOutputRoute.AUTOMATIC, activeRoute.name, activeRoute.deviceId)
        } else {
            activeRoute
        }
        onChanged(activeRoute)
        return true
    }

    private fun resolveAutomaticRoute(devices: List<AudioRoute>): AudioOutputRoute {
        val hasBle = devices.any { it.type == AudioOutputRoute.BLUETOOTH_BLE_AUDIO }
        val hasHfp = devices.any { it.type == AudioOutputRoute.BLUETOOTH_HFP }
        val hasA2dp = devices.any { it.type == AudioOutputRoute.BLUETOOTH_A2DP }
        val hasHearingAid = devices.any { it.type == AudioOutputRoute.BLUETOOTH_HEARING_AID }
        val hasWired = devices.any { it.type == AudioOutputRoute.WIRED_HEADSET }

        if (hasBle || hasHfp || hasA2dp || hasHearingAid) {
            return when (settings.bluetoothMode()) {
                BluetoothAudioMode.BLE_AUDIO -> when {
                    hasBle -> AudioOutputRoute.BLUETOOTH_BLE_AUDIO
                    hasHfp -> AudioOutputRoute.BLUETOOTH_HFP
                    hasA2dp -> AudioOutputRoute.BLUETOOTH_A2DP
                    else -> AudioOutputRoute.BLUETOOTH_HEARING_AID
                }
                BluetoothAudioMode.HFP -> when {
                    hasHfp -> AudioOutputRoute.BLUETOOTH_HFP
                    hasBle -> AudioOutputRoute.BLUETOOTH_BLE_AUDIO
                    hasA2dp -> AudioOutputRoute.BLUETOOTH_A2DP
                    else -> AudioOutputRoute.BLUETOOTH_HEARING_AID
                }
                BluetoothAudioMode.A2DP -> when {
                    hasA2dp -> AudioOutputRoute.BLUETOOTH_A2DP
                    hasBle -> AudioOutputRoute.BLUETOOTH_BLE_AUDIO
                    hasHfp -> AudioOutputRoute.BLUETOOTH_HFP
                    else -> AudioOutputRoute.BLUETOOTH_HEARING_AID
                }
                BluetoothAudioMode.HEARING_AID -> when {
                    hasHearingAid -> AudioOutputRoute.BLUETOOTH_HEARING_AID
                    hasBle -> AudioOutputRoute.BLUETOOTH_BLE_AUDIO
                    hasHfp -> AudioOutputRoute.BLUETOOTH_HFP
                    else -> AudioOutputRoute.BLUETOOTH_A2DP
                }
                BluetoothAudioMode.AUTO -> when {
                    hasBle -> AudioOutputRoute.BLUETOOTH_BLE_AUDIO
                    hasHfp -> AudioOutputRoute.BLUETOOTH_HFP
                    hasA2dp -> AudioOutputRoute.BLUETOOTH_A2DP
                    else -> AudioOutputRoute.BLUETOOTH_HEARING_AID
                }
            }
        }
        if (hasWired) return AudioOutputRoute.WIRED_HEADSET
        return AudioOutputRoute.SPEAKER
    }

    private fun findOutputDevice(type: AudioOutputRoute, preferredDeviceId: Int?): AudioDeviceInfo? {
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        if (preferredDeviceId != null) {
            outputs.firstOrNull { it.id == preferredDeviceId }?.let { return it }
        }
        return when (type) {
            AudioOutputRoute.SPEAKER -> outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            AudioOutputRoute.RECEIVER -> outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
            AudioOutputRoute.WIRED_HEADSET -> outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE
            }
            AudioOutputRoute.BLUETOOTH_HFP -> outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            AudioOutputRoute.BLUETOOTH_A2DP -> outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            AudioOutputRoute.BLUETOOTH_BLE_AUDIO -> if (Build.VERSION.SDK_INT >= 31) {
                outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
                    ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER }
            } else null
            AudioOutputRoute.BLUETOOTH_HEARING_AID -> if (Build.VERSION.SDK_INT >= 28) {
                outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_HEARING_AID }
            } else null
            AudioOutputRoute.AUTOMATIC -> null
        }
    }

    private fun findInputDevice(type: AudioOutputRoute): AudioDeviceInfo? {
        val inputs = manager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        return when (type) {
            AudioOutputRoute.BLUETOOTH_HFP -> inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            AudioOutputRoute.BLUETOOTH_BLE_AUDIO -> if (Build.VERSION.SDK_INT >= 31) {
                inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
            } else null
            AudioOutputRoute.WIRED_HEADSET -> inputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE
            }
            else -> null
        }
    }

    private fun findCommunicationDevice(
        commDevices: List<AudioDeviceInfo>,
        type: AudioOutputRoute,
        preferredDeviceId: Int?,
    ): AudioDeviceInfo? {
        if (preferredDeviceId != null) {
            commDevices.firstOrNull { it.id == preferredDeviceId }?.let { return it }
        }
        return when (type) {
            AudioOutputRoute.SPEAKER -> commDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            AudioOutputRoute.RECEIVER -> commDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
            AudioOutputRoute.WIRED_HEADSET -> commDevices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE
            }
            AudioOutputRoute.BLUETOOTH_HFP -> commDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            AudioOutputRoute.BLUETOOTH_BLE_AUDIO -> if (Build.VERSION.SDK_INT >= 31) {
                commDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
            } else null
            AudioOutputRoute.BLUETOOTH_HEARING_AID -> if (Build.VERSION.SDK_INT >= 28) {
                commDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_HEARING_AID }
            } else null
            else -> commDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        }
    }

    fun refresh() {
        val devices = availableRoutes()
        if (selectedMode == AudioOutputRoute.AUTOMATIC) {
            val desired = resolveAutomaticRoute(devices)
            if (desired != activeRoute.type || devices.none { it.deviceId == activeRoute.deviceId && activeRoute.deviceId != null }) {
                select(AudioOutputRoute.AUTOMATIC)
            }
            return
        }
        if (selectedMode == AudioOutputRoute.RECEIVER || selectedMode == AudioOutputRoute.SPEAKER) {
            // Re-enforce pinned phone earpiece/speaker so newly connected Bluetooth doesn't hijack it
            val currentCommType = if (Build.VERSION.SDK_INT >= 31) manager.communicationDevice?.type else null
            val expectedType = if (selectedMode == AudioOutputRoute.RECEIVER) AudioDeviceInfo.TYPE_BUILTIN_EARPIECE else AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            if (currentCommType != null && currentCommType != expectedType) {
                select(selectedMode)
            }
            return
        }
        val current = devices.firstOrNull { it.type == selectedMode }
        if (current == null) {
            select(AudioOutputRoute.AUTOMATIC)
        } else if (current != activeRoute) {
            activeRoute = current
            selectedRoute = current
            onChanged(current)
        }
    }

    private fun AudioOutputRoute.isBluetooth(): Boolean =
        this == AudioOutputRoute.BLUETOOTH_HFP ||
            this == AudioOutputRoute.BLUETOOTH_A2DP ||
            this == AudioOutputRoute.BLUETOOTH_BLE_AUDIO ||
            this == AudioOutputRoute.BLUETOOTH_HEARING_AID

    @Suppress("DEPRECATION")
    fun diagnosticSnapshot(): String {
        val commDev = if (Build.VERSION.SDK_INT >= 31) runCatching { manager.communicationDevice?.type }.getOrNull() else null
        return "route=${activeRoute.type}(${activeRoute.name}) sel=$selectedMode btPref=${settings.bluetoothMode()} " +
            "proto=${currentProtocol()} amMode=${audioModeName(manager.mode)} " +
            "sco=${scoStateName(currentScoState)} scoOn=${manager.isBluetoothScoOn} " +
            "a2dpOn=${manager.isBluetoothA2dpOn} spkOn=${manager.isSpeakerphoneOn} " +
            "avrcp=$preferAvrcpStandby tx=$isTransmitting commDev=$commDev"
    }

    private fun scoStateName(state: Int): String = when (state) {
        AudioManager.SCO_AUDIO_STATE_CONNECTED -> "CONNECTED"
        AudioManager.SCO_AUDIO_STATE_CONNECTING -> "CONNECTING"
        AudioManager.SCO_AUDIO_STATE_DISCONNECTED -> "DISCONNECTED"
        AudioManager.SCO_AUDIO_STATE_ERROR -> "ERROR"
        else -> state.toString()
    }

    private fun audioModeName(mode: Int): String = when (mode) {
        AudioManager.MODE_NORMAL -> "NORMAL"
        AudioManager.MODE_RINGTONE -> "RINGTONE"
        AudioManager.MODE_IN_CALL -> "IN_CALL"
        AudioManager.MODE_IN_COMMUNICATION -> "IN_COMM"
        else -> mode.toString()
    }

    companion object {
        private const val RX_SCO_HANG_MS = 1_200L
        private const val TX_SCO_HANG_MS = 1_500L
        private const val SCO_CONNECT_WAIT_MS = 350L
        private const val SCO_NORMAL_CONNECT_WAIT_MS = 850L
        private const val SCO_CONNECTING_GRACE_MS = 400L
        private const val SCO_FALLBACK_WAIT_MS = 250L
        private const val SCO_PLAYBACK_WAKE_DELAY_MS = 120L
        private const val SCO_PLAYBACK_WAKE_RETRY_MS = 420L
        private const val A2DP_POST_SCO_WAKE_DELAY_MS = 250L
        private const val A2DP_POST_SCO_FALLBACK_MS = 650L
        private const val A2DP_POST_SCO_RETRY_MS = 1_200L
        private const val PENDING_SCO_NONE = 0
        private const val PENDING_SCO_START = 1
        private const val PENDING_SCO_STOP = 2
    }
}

class BluetoothAudioController(
    private val context: Context,
    private val onProfilesChanged: () -> Unit,
) : AutoCloseable {
    private val manager: BluetoothManager? = context.getSystemService(BluetoothManager::class.java)
    private var registered = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { onProfilesChanged() }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
            addAction("android.bluetooth.headset.profile.action.CONNECTION_STATE_CHANGED")
            addAction("android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED")
            addAction("android.bluetooth.action.LE_AUDIO_CONNECTION_STATE_CHANGED")
            addAction("android.bluetooth.hearingaid.profile.action.CONNECTION_STATE_CHANGED")
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else context.registerReceiver(receiver, filter)
            registered = true
        }
    }

    @SuppressLint("MissingPermission")
    fun connectedProfiles(): Set<Int> {
        if (Build.VERSION.SDK_INT >= 31 && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return emptySet()
        val adapter = manager?.adapter ?: return emptySet()
        val profiles = buildSet {
            add(BluetoothProfile.HEADSET)
            add(BluetoothProfile.A2DP)
            if (Build.VERSION.SDK_INT >= 29) add(BluetoothProfile.HEARING_AID)
            if (Build.VERSION.SDK_INT >= 33) add(BluetoothProfile.LE_AUDIO)
        }
        return profiles.filterTo(mutableSetOf()) {
            runCatching { adapter.getProfileConnectionState(it) == BluetoothAdapter.STATE_CONNECTED }.getOrDefault(false)
        }
    }

    override fun close() {
        if (registered) runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }
}

class SystemVolumeController(context: Context) {
    private val manager: AudioManager? = context.getSystemService(AudioManager::class.java)
    private fun streamType(): Int =
        if (manager?.mode == AudioManager.MODE_NORMAL) AudioManager.STREAM_MUSIC else AudioManager.STREAM_VOICE_CALL

    var volume: Int
        get() = runCatching { manager?.getStreamVolume(streamType()) ?: 0 }.getOrDefault(0)
        set(value) {
            runCatching { manager?.setStreamVolume(streamType(), value.coerceIn(0, maxVolume), 0) }
        }
    val maxVolume: Int get() = runCatching { manager?.getStreamMaxVolume(streamType()) ?: 0 }.getOrDefault(0)
    val fraction: Float get() = if (maxVolume == 0) 0f else (volume.toFloat() / maxVolume).coerceIn(0f, 1f)
}
