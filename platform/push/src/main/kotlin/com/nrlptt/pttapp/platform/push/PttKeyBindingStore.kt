package com.nrlptt.pttapp.platform.push

import android.content.Context
import com.nrlptt.pttapp.model.BluetoothPttTransport
import com.nrlptt.pttapp.model.PttKeyBinding
import kotlinx.coroutines.flow.MutableSharedFlow

class PttKeyBindingStore(context: Context) {
    private val preferences = context.getSharedPreferences("ptt_key_binding", Context.MODE_PRIVATE)

    fun load(): PttKeyBinding {
        val transportName = preferences.getString("btTransport", null)
        val transport = runCatching {
            if (transportName.isNullOrBlank()) BluetoothPttTransport.NONE
            else BluetoothPttTransport.valueOf(transportName)
        }.getOrDefault(BluetoothPttTransport.NONE)
        val charUuid = preferences.getString("btCharacteristicUuid", null)
        // Auto-clear bogus HFP battery/telemetry bindings (e.g. +IPHONEACCEV from AIRTWS)
        if (transport == BluetoothPttTransport.HFP_AT &&
            com.nrlptt.pttapp.model.BluetoothPttProtocol.isIgnoredHfpVendorCommand(charUuid)
        ) {
            clearBinding()
            return PttKeyBinding()
        }
        return PttKeyBinding(
            keyCode = preferences.getInt("keyCode", 0).takeIf { it > 0 },
            downAction = preferences.getString("downAction", null),
            upAction = preferences.getString("upAction", null),
            releaseKeyCode = preferences.getInt("releaseKeyCode", 0).takeIf { it > 0 },
            btTransport = transport,
            btDeviceAddress = preferences.getString("btDeviceAddress", null),
            btDeviceName = preferences.getString("btDeviceName", null),
            btCharacteristicUuid = charUuid,
            btDownPayload = preferences.getString("btDownPayload", null),
            btUpPayload = preferences.getString("btUpPayload", null),
        )
    }

    fun save(binding: PttKeyBinding) {
        preferences.edit()
            .putInt("keyCode", binding.keyCode ?: 0)
            .putString("downAction", binding.downAction)
            .putString("upAction", binding.upAction)
            .putInt("releaseKeyCode", binding.releaseKeyCode ?: 0)
            .putString("btTransport", binding.btTransport.name)
            .putString("btDeviceAddress", binding.btDeviceAddress)
            .putString("btDeviceName", binding.btDeviceName)
            .putString("btCharacteristicUuid", binding.btCharacteristicUuid)
            .putString("btDownPayload", binding.btDownPayload)
            .putString("btUpPayload", binding.btUpPayload)
            .putBoolean("learning", false)
            .commit()
    }

    fun clearBinding() {
        preferences.edit()
            .remove("keyCode")
            .remove("downAction")
            .remove("upAction")
            .remove("releaseKeyCode")
            .remove("btTransport")
            .remove("btDeviceAddress")
            .remove("btDeviceName")
            .remove("btCharacteristicUuid")
            .remove("btDownPayload")
            .remove("btUpPayload")
            .putBoolean("learning", false)
            .commit()
    }

    fun setLearning(enabled: Boolean) { preferences.edit().putBoolean("learning", enabled).commit() }
    fun isLearning(): Boolean = preferences.getBoolean("learning", false)
    fun setSoftwarePttEnabled(enabled: Boolean) { preferences.edit().putBoolean("softwareEnabled", enabled).commit() }
    fun isSoftwarePttEnabled(): Boolean = preferences.getBoolean("softwareEnabled", true)
    fun setBtHfpAutoReleaseEnabled(enabled: Boolean) { preferences.edit().putBoolean("btHfpAutoRelease", enabled).commit() }
    fun isBtHfpAutoReleaseEnabled(): Boolean = preferences.getBoolean("btHfpAutoRelease", false)
    fun setBtHfpSilenceReleaseMs(ms: Long) { preferences.edit().putLong("btHfpSilenceReleaseMs", ms.coerceIn(800L, 5_000L)).commit() }
    fun btHfpSilenceReleaseMs(): Long = preferences.getLong("btHfpSilenceReleaseMs", 1_500L).coerceIn(800L, 5_000L)
}

object PttKeyBindingBus {
    val bindings = MutableSharedFlow<PttKeyBinding>(extraBufferCapacity = 2)
}
