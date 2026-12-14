package com.nrlptt.pttapp

import com.nrlptt.pttapp.model.ChatMessage

object ConferencePresentation {
    const val FLOATING_VISIBLE_MS = 8000L
    fun danmaku(messages: List<ChatMessage>, nowMs: Long, floating: Boolean): List<ChatMessage> = messages
        .filter { !floating || (nowMs - it.timestamp).let { age -> age >= 0 && age < FLOATING_VISIBLE_MS } }
        .sortedBy { it.timestamp }
        .takeLast(if (floating) 6 else 200)
}
