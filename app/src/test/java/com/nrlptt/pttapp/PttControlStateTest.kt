package com.nrlptt.pttapp

import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppStateReducer
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.AudioCodec
import com.nrlptt.pttapp.model.PttGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PttControlStateTest {
    @Test fun transmissionAndRoomTypesLockCodec() {
        val transmitting = AppUiState(isTransmitting = true)
        assertEquals(transmitting, AppStateReducer.reduce(transmitting, AppAction.SetCodec(AudioCodec.OPUS)))
        val conference = AppStateReducer.reduce(AppUiState(txCodec = AudioCodec.OPUS), AppAction.JoinGroup(PttGroup(7, "Conference", type = 7)))
        assertEquals(AudioCodec.G711, conference.txCodec)
        assertEquals(conference, AppStateReducer.reduce(conference, AppAction.SetCodec(AudioCodec.OPUS)))
        val sfu = AppStateReducer.reduce(AppUiState(txCodec = AudioCodec.G711), AppAction.JoinGroup(PttGroup(10, "SFU", type = 10)))
        assertEquals(AudioCodec.OPUS, sfu.txCodec)
    }

    @Test fun expandedPttStateToggles() {
        val state = AppStateReducer.reduce(AppUiState(), AppAction.TogglePttExpanded)
        assertTrue(state.pttExpanded)
        assertEquals(false, AppStateReducer.reduce(state, AppAction.TogglePttExpanded).pttExpanded)
    }
}
