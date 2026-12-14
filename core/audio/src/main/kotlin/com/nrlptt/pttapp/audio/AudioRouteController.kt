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
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

data class AudioRoute(
    val type: AudioOutputRoute,
    val name: String,
    val deviceId: Int? = null,
)

class AudioRouteController(
    private val context: Context,
    private val settings: AudioPlaybackSettings,
    private val onChanged: (AudioRoute) -> Unit = {},
    private val onOutputDeviceChanged: (AudioDeviceInfo?) -> Unit = {},
) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val prefs = context.getSharedPreferences("nrl_audio_route", Context.MODE_PRIVATE)

    var selectedMode: AudioOutputRoute = loadSavedMode()
        private set

    var activeRoute: AudioRoute = AudioRoute(AudioOutputRoute.SPEAKER, "扬声器")
        private set

    var selectedRoute: AudioRoute = AudioRoute(selectedMode, displayNameFor(selectedMode))
        private set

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
            val friendlyName = friendlyDeviceName(type, device.productName?.toString().orEmpty())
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
        Build.VERSION.SDK_INT >= 31 && deviceType == AudioDeviceInfo.TYPE_BLE_HEADSET -> AudioOutputRoute.BLUETOOTH_HFP
        deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> AudioOutputRoute.BLUETOOTH_A2DP
        else -> null
    }

    private fun friendlyDeviceName(type: AudioOutputRoute, productName: String): String {
        val trimmed = productName.trim()
        return when (type) {
            AudioOutputRoute.RECEIVER -> "听筒"
            AudioOutputRoute.SPEAKER -> "扬声器"
            AudioOutputRoute.WIRED_HEADSET -> if (trimmed.isNotEmpty() && !trimmed.equals(Build.MODEL, ignoreCase = true)) trimmed else "有线 / USB 耳机"
            AudioOutputRoute.BLUETOOTH_HFP -> if (trimmed.isNotEmpty()) "$trimmed (HFP)" else "蓝牙耳机 (HFP)"
            AudioOutputRoute.BLUETOOTH_A2DP -> if (trimmed.isNotEmpty()) "$trimmed (A2DP)" else "蓝牙音频 (A2DP)"
            AudioOutputRoute.AUTOMATIC -> "自动"
        }
    }

    private fun displayNameFor(route: AudioOutputRoute): String = when (route) {
        AudioOutputRoute.AUTOMATIC -> "自动"
        AudioOutputRoute.RECEIVER -> "听筒"
        AudioOutputRoute.SPEAKER -> "扬声器"
        AudioOutputRoute.WIRED_HEADSET -> "有线耳机"
        AudioOutputRoute.BLUETOOTH_HFP -> "蓝牙 (HFP)"
        AudioOutputRoute.BLUETOOTH_A2DP -> "蓝牙 (A2DP)"
    }

    fun hasBluetoothConnected(): Boolean =
        availableRoutes().any { it.type == AudioOutputRoute.BLUETOOTH_HFP || it.type == AudioOutputRoute.BLUETOOTH_A2DP }

    fun currentProtocol(): String = when (activeRoute.type) {
        AudioOutputRoute.BLUETOOTH_HFP -> "HFP"
        AudioOutputRoute.BLUETOOTH_A2DP -> "A2DP"
        else -> if (!hasBluetoothConnected()) "未连接蓝牙" else if (settings.bluetoothMode() == BluetoothAudioMode.HFP) "HFP" else "A2DP"
    }

    fun activeDisplayName(): String = activeRoute.name

    fun activeBadge(): String = when (selectedMode) {
        AudioOutputRoute.AUTOMATIC -> "自动模式 · ${displayNameFor(activeRoute.type)}"
        AudioOutputRoute.RECEIVER -> "手动固定 · 听筒"
        AudioOutputRoute.SPEAKER -> "手动固定 · 扬声器"
        AudioOutputRoute.WIRED_HEADSET -> "手动选择 · 有线耳机"
        AudioOutputRoute.BLUETOOTH_HFP -> "手动选择 · 蓝牙 HFP"
        AudioOutputRoute.BLUETOOTH_A2DP -> "手动选择 · 蓝牙 A2DP"
    }

    fun ensureApplied() {
        select(selectedMode)
    }

    fun applyBluetoothMode(mode: BluetoothAudioMode) {
        settings.setBluetoothMode(mode)
        select(selectedMode)
    }

    fun selectDevice(deviceId: Int): Boolean {
        val target = availableRoutes().firstOrNull { it.deviceId == deviceId } ?: return false
        return select(target.type, preferredDeviceId = deviceId)
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun select(route: AudioOutputRoute, preferredDeviceId: Int? = null): Boolean {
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

        val outputDeviceInfo = findOutputDevice(effectiveType, preferredDeviceId)

        if (effectiveType == AudioOutputRoute.BLUETOOTH_A2DP) {
            // A2DP is a media output; MODE_IN_COMMUNICATION silences A2DP on most Android devices.
            if (Build.VERSION.SDK_INT >= 31) {
                runCatching { manager.clearCommunicationDevice() }
            } else {
                runCatching {
                    manager.stopBluetoothSco()
                    manager.isBluetoothScoOn = false
                    manager.isSpeakerphoneOn = false
                }
            }
            manager.mode = AudioManager.MODE_NORMAL
        } else {
            manager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= 31) {
                val commDevices = manager.availableCommunicationDevices
                val commDevice = findCommunicationDevice(commDevices, effectiveType, preferredDeviceId)
                val setOk = commDevice != null && runCatching { manager.setCommunicationDevice(commDevice) }.getOrDefault(false)
                if (!setOk) {
                    // Fallback when OEM/emulator rejects setCommunicationDevice
                    runCatching { manager.clearCommunicationDevice() }
                    runCatching { manager.isSpeakerphoneOn = (effectiveType == AudioOutputRoute.SPEAKER) }
                }
            } else {
                // Legacy Android 8–11 routing
                if (effectiveType == AudioOutputRoute.BLUETOOTH_HFP) {
                    manager.isSpeakerphoneOn = false
                    manager.startBluetoothSco()
                    manager.isBluetoothScoOn = true
                } else {
                    manager.stopBluetoothSco()
                    manager.isBluetoothScoOn = false
                    manager.isSpeakerphoneOn = (effectiveType == AudioOutputRoute.SPEAKER)
                }
            }
        }

        // Also update AudioTrack.preferredDevice directly so active playback switches immediately!
        onOutputDeviceChanged(outputDeviceInfo)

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
            AudioOutputRoute.BLUETOOTH_HFP -> outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
            AudioOutputRoute.BLUETOOTH_A2DP -> outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            AudioOutputRoute.AUTOMATIC -> null
        }
    }

    private fun resolveAutomaticRoute(devices: List<AudioRoute>): AudioOutputRoute {
        val hasHfp = devices.any { it.type == AudioOutputRoute.BLUETOOTH_HFP }
        val hasA2dp = devices.any { it.type == AudioOutputRoute.BLUETOOTH_A2DP }
        val hasWired = devices.any { it.type == AudioOutputRoute.WIRED_HEADSET }
        return when {
            hasHfp || hasA2dp -> when (settings.bluetoothMode()) {
                BluetoothAudioMode.HFP -> if (hasHfp) AudioOutputRoute.BLUETOOTH_HFP else AudioOutputRoute.BLUETOOTH_A2DP
                BluetoothAudioMode.A2DP -> if (hasA2dp) AudioOutputRoute.BLUETOOTH_A2DP else AudioOutputRoute.BLUETOOTH_HFP
            }
            hasWired -> AudioOutputRoute.WIRED_HEADSET
            // Walkie-talkie / PTT default: always default to Speaker when no headset is connected
            else -> AudioOutputRoute.SPEAKER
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
            AudioOutputRoute.BLUETOOTH_HFP -> commDevices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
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
        val current = devices.firstOrNull { it.type == selectedMode }
        if (selectedMode !in listOf(AudioOutputRoute.RECEIVER, AudioOutputRoute.SPEAKER) && current == null) {
            select(AudioOutputRoute.AUTOMATIC)
        } else if (current != null && current != activeRoute) {
            activeRoute = current
            selectedRoute = current
            onChanged(current)
        }
    }
}

class BluetoothAudioController(
    private val context: Context,
    private val onProfilesChanged: () -> Unit,
) : AutoCloseable {
    private val manager = context.getSystemService(BluetoothManager::class.java)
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
        }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else context.registerReceiver(receiver, filter)
        registered = true
    }

    @SuppressLint("MissingPermission")
    fun connectedProfiles(): Set<Int> {
        if (Build.VERSION.SDK_INT >= 31 && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return emptySet()
        val adapter = manager.adapter ?: return emptySet()
        return setOf(BluetoothProfile.HEADSET, BluetoothProfile.A2DP).filterTo(mutableSetOf()) {
            runCatching { adapter.getProfileConnectionState(it) == android.bluetooth.BluetoothAdapter.STATE_CONNECTED }.getOrDefault(false)
        }
    }

    override fun close() {
        if (registered) context.unregisterReceiver(receiver)
        registered = false
    }
}

class SystemVolumeController(context: Context) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private fun streamType(): Int =
        if (manager.mode == AudioManager.MODE_NORMAL) AudioManager.STREAM_MUSIC else AudioManager.STREAM_VOICE_CALL

    var volume: Int
        get() = manager.getStreamVolume(streamType())
        set(value) {
            manager.setStreamVolume(streamType(), value.coerceIn(0, maxVolume), 0)
        }
    val maxVolume: Int get() = manager.getStreamMaxVolume(streamType())
    val fraction: Float get() = if (maxVolume == 0) 0f else volume.toFloat() / maxVolume
}
