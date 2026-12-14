package com.nrlptt.pttapp

import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppStateReducer
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.ChatMessage
import com.nrlptt.pttapp.model.ConferenceTheme
import org.junit.Assert.assertEquals
import org.junit.Test

class ConferencePresentationTest {
    @Test fun floatingMessagesExpireAndKeepChronologicalOrder() {
        val messages = listOf(
            ChatMessage(id = "old", sender = "A", text = "old", timestamp = 1000),
            ChatMessage(id = "new", sender = "B", text = "new", timestamp = 5000),
        )
        assertEquals(listOf("new"), ConferencePresentation.danmaku(messages, 9000, floating = true).map { it.id })
        assertEquals(listOf("old", "new"), ConferencePresentation.danmaku(messages, 9000, floating = false).map { it.id })
        assertEquals(0, ConferencePresentation.danmaku(messages, 20_000, floating = true).size)
    }

    @Test fun everyConferenceThemeIsPersistableState() {
        ConferenceTheme.entries.forEach { theme ->
            assertEquals(theme, AppStateReducer.reduce(AppUiState(), AppAction.SetConferenceTheme(theme)).conferenceTheme)
        }
    }
}
