package com.nrlptt.pttapp.conference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConferenceAudioStateTest {
    @Test fun speakerLevelsAreIndependentAndExpireAfterFiveSeconds() {
        val state = ConferenceAudioState()
        state.onAudio("N0CALL-1", ShortArray(320) { 1000 }, 1000)
        state.onAudio("N1CALL-1", ShortArray(320) { 2000 }, 1050)
        assertTrue(state.speakers().first().speaking)
        assertEquals(2, state.speakers().size)
        state.finish("N0CALL-1", 1700)
        assertFalse(state.speakers().first { it.id == "N0CALL-1" }.speaking)
        state.prune(6800)
        assertTrue(state.speakers().isEmpty())
    }

    @Test fun mutingOneSpeakerDoesNotMuteAnotherAndResetClearsAll() {
        val state = ConferenceAudioState()
        state.onAudio("A-1", ShortArray(320) { 100 }, 0)
        state.onAudio("B-1", ShortArray(320) { 100 }, 0)
        state.setMuted("A-1", true)
        assertTrue(state.speakers().first { it.id == "A-1" }.muted)
        assertFalse(state.speakers().first { it.id == "B-1" }.muted)
        state.reset()
        assertTrue(state.speakers().isEmpty())
    }
}
