package com.nrlptt.pttapp.network.radioid

import android.content.Context

class SharedPreferencesRadioIdSourceStore(context: Context) : RadioIdSourceStore {
    private val preferences = context.getSharedPreferences("radioid", Context.MODE_PRIVATE)
    override fun load(): String? = preferences.getString(SOURCE_URL, null)
    override fun save(value: String) = preferences.edit().putString(SOURCE_URL, value).apply()
    override fun clear() = preferences.edit().remove(SOURCE_URL).apply()
    private companion object { const val SOURCE_URL = "source_url" }
}
