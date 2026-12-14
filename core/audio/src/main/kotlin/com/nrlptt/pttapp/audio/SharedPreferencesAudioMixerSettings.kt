package com.nrlptt.pttapp.audio

import android.content.Context

class SharedPreferencesAudioMixerSettings(context: Context) : AudioMixerSettings, AudioSettingsStorage {
    private val preferences = context.getSharedPreferences("audio_settings", Context.MODE_PRIVATE)

    override fun gain(source: AudioSource): Float? =
        if (preferences.contains(gainKey(source))) preferences.getFloat(gainKey(source), 1f) else null

    override fun setGain(source: AudioSource, gain: Float) {
        preferences.edit().putFloat(gainKey(source), gain).apply()
    }

    override fun getString(key: String): String? = preferences.getString(key, null)
    override fun putString(key: String, value: String) { preferences.edit().putString(key, value).apply() }
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean = preferences.getBoolean(key, defaultValue)
    override fun putBoolean(key: String, value: Boolean) { preferences.edit().putBoolean(key, value).apply() }

    private fun gainKey(source: AudioSource) = "unified-mixer.gain.${source.name.lowercase()}"
}
