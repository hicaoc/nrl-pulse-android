package com.nrlptt.pttapp.network.fmo

import android.content.Context

class SharedPreferencesFmoAuthPreferences(context: Context) : FmoAuthPreferences {
    private val preferences = context.getSharedPreferences("fmo_auth", Context.MODE_PRIVATE)
    override fun load(key: String): String? = preferences.getString(key, null)
    override fun save(key: String, value: String) = preferences.edit().putString(key, value).apply()
}
