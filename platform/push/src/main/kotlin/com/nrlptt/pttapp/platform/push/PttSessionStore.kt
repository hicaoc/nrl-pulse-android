package com.nrlptt.pttapp.platform.push

import android.content.Context

class PttSessionStore(context: Context) {
    private val preferences = context.getSharedPreferences("ptt_session", Context.MODE_PRIVATE)
    fun save(channel: ChannelDescriptor?) {
        preferences.edit().apply {
            if (channel == null) clear() else putString("id", channel.id).putString("name", channel.name)
        }.apply()
    }
    fun load(): ChannelDescriptor? {
        val id = preferences.getString("id", null)?.takeIf(String::isNotBlank) ?: return null
        val name = preferences.getString("name", null)?.takeIf(String::isNotBlank) ?: return null
        return ChannelDescriptor(id, name)
    }
}
