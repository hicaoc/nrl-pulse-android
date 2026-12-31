package com.nrlptt.pttapp.rig

import android.content.Context
import com.nrlptt.pttapp.rig.model.RigCatalog
import com.nrlptt.pttapp.rig.model.RigPttPolicy
import com.nrlptt.pttapp.rig.model.RigUiSkin
import com.nrlptt.pttapp.rig.model.RigUserConfig

class RigStore(context: Context) {
    private val preferences = context.getSharedPreferences("rig_control", Context.MODE_PRIVATE)

    fun load(): RigUserConfig {
        val profileId = preferences.getString(KEY_PROFILE_ID, RigCatalog.defaultProfile.id)
            ?: RigCatalog.defaultProfile.id
        val profile = RigCatalog.byId(profileId)
        val civAddress = preferences.getInt(KEY_CIV_ADDR, profile.defaultCivAddress).and(0xFF)
        val controllerAddress = preferences.getInt(KEY_CTRL_ADDR, 0xE0).and(0xFF)
        val baudRate = preferences.getInt(KEY_BAUD_RATE, profile.defaultBaudRate)
        val rawPolicy = preferences.getString(KEY_PTT_POLICY, profile.defaultPttPolicy.name)
            ?: profile.defaultPttPolicy.name
        val parsedPolicy = runCatching { RigPttPolicy.valueOf(rawPolicy) }.getOrDefault(profile.defaultPttPolicy)
        val effectivePolicy = if (profile.capabilities.supportsSoftPtt) parsedPolicy else RigPttPolicy.HARDWARE_ONLY
        val pollIntervalMs = preferences.getLong(KEY_POLL_MS, 1000L).coerceAtLeast(0L)
        val filterEcho = preferences.getBoolean(KEY_FILTER_ECHO, true)
        val rawSkin = preferences.getString(KEY_UI_SKIN, RigUiSkin.REALISTIC_PANEL.name)
            ?: RigUiSkin.REALISTIC_PANEL.name
        val uiSkin = runCatching { RigUiSkin.valueOf(rawSkin) }.getOrDefault(RigUiSkin.REALISTIC_PANEL)
        val demoMode = preferences.getBoolean(KEY_DEMO_MODE, false)
        return RigUserConfig(
            selectedProfileId = profile.id,
            civAddress = civAddress,
            controllerAddress = controllerAddress,
            baudRate = baudRate,
            pttPolicy = effectivePolicy,
            pollIntervalMs = pollIntervalMs,
            filterEcho = filterEcho,
            uiSkin = uiSkin,
            demoMode = demoMode,
        )
    }

    fun save(config: RigUserConfig) {
        preferences.edit()
            .putString(KEY_PROFILE_ID, config.selectedProfileId)
            .putInt(KEY_CIV_ADDR, config.civAddress.and(0xFF))
            .putInt(KEY_CTRL_ADDR, config.controllerAddress.and(0xFF))
            .putInt(KEY_BAUD_RATE, config.baudRate)
            .putString(KEY_PTT_POLICY, config.pttPolicy.name)
            .putLong(KEY_POLL_MS, config.pollIntervalMs.coerceAtLeast(0L))
            .putBoolean(KEY_FILTER_ECHO, config.filterEcho)
            .putString(KEY_UI_SKIN, config.uiSkin.name)
            .putBoolean(KEY_DEMO_MODE, config.demoMode)
            .apply()
    }

    private companion object {
        const val KEY_PROFILE_ID = "profile_id"
        const val KEY_CIV_ADDR = "civ_addr"
        const val KEY_CTRL_ADDR = "ctrl_addr"
        const val KEY_BAUD_RATE = "baud_rate"
        const val KEY_PTT_POLICY = "ptt_policy"
        const val KEY_POLL_MS = "poll_ms"
        const val KEY_FILTER_ECHO = "filter_echo"
        const val KEY_UI_SKIN = "ui_skin"
        const val KEY_DEMO_MODE = "demo_mode"
    }
}
