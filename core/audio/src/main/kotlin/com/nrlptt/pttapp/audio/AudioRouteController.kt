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
) {
    private val manager = context.getSystemService(AudioManager::class.java)
    var selectedRoute: AudioRoute = AudioRoute(AudioOutputRoute.AUTOMATIC, "自动")
        private set

    fun availableRoutes(): List<AudioRoute> = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapNotNull { device ->
        val type = when (device.type) {
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> AudioOutputRoute.RECEIVER
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioOutputRoute.SPEAKER
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET -> AudioOutputRoute.WIRED_HEADSET
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> AudioOutputRoute.BLUETOOTH_HFP
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> AudioOutputRoute.BLUETOOTH_A2DP
            else -> null
        }
        type?.let { AudioRoute(it, device.productName.toString(), device.id) }
    }.distinctBy { it.deviceId }

    fun currentProtocol(): String = when (selectedRoute.type) {
        AudioOutputRoute.BLUETOOTH_HFP -> "HFP"
        AudioOutputRoute.BLUETOOTH_A2DP -> "A2DP"
        else -> if (settings.bluetoothMode() == BluetoothAudioMode.HFP) "HFP" else "A2DP"
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun select(route: AudioOutputRoute): Boolean {
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        val devices = availableRoutes()
        val target = devices.firstOrNull { it.type == route }
        if (route !in listOf(AudioOutputRoute.AUTOMATIC, AudioOutputRoute.RECEIVER, AudioOutputRoute.SPEAKER) && target == null) return false
        if (Build.VERSION.SDK_INT >= 31) {
            if (route == AudioOutputRoute.AUTOMATIC) manager.clearCommunicationDevice()
            else {
                val device = target?.deviceId?.let { id -> manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == id } }
                    ?: manager.availableCommunicationDevices.firstOrNull {
                        (route == AudioOutputRoute.RECEIVER && it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) ||
                            (route == AudioOutputRoute.SPEAKER && it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
                    }
                if (device != null && !manager.setCommunicationDevice(device)) return false
            }
        }
        manager.isSpeakerphoneOn = route == AudioOutputRoute.SPEAKER
        if (route == AudioOutputRoute.BLUETOOTH_HFP) {
            manager.startBluetoothSco()
            manager.isBluetoothScoOn = true
        } else {
            manager.stopBluetoothSco()
            manager.isBluetoothScoOn = false
        }
        selectedRoute = target ?: AudioRoute(route, route.name)
        onChanged(selectedRoute)
        return true
    }

    fun refresh() {
        val previous = selectedRoute
        val current = availableRoutes().firstOrNull { it.deviceId == previous.deviceId }
        if (previous.type != AudioOutputRoute.AUTOMATIC && previous.type !in listOf(AudioOutputRoute.RECEIVER, AudioOutputRoute.SPEAKER) && current == null) {
            select(AudioOutputRoute.AUTOMATIC)
        } else if (current != null && current != previous) {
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
    var volume: Int
        get() = manager.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
        set(value) {
            manager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, value.coerceIn(0, maxVolume), 0)
        }
    val maxVolume: Int get() = manager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
    val fraction: Float get() = if (maxVolume == 0) 0f else volume.toFloat() / maxVolume
}
