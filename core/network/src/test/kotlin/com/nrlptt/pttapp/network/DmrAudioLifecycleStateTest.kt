package com.nrlptt.pttapp.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DmrAudioLifecycleStateTest {
    @Test fun inactiveAndBackgroundStopTxWithoutDeactivatingDmr() {
        val state = DmrAudioLifecycleState()
        state.activate()
        state.startPtt()
        state.enterInactive()
        assertFalse(state.isTransmitting)
        assertTrue(state.isActive)
        state.startPtt()
        state.enterBackground()
        assertFalse(state.isTransmitting)
        assertTrue(state.isActive)
    }

    @Test fun foregroundRestartsStoppedPlaybackWithoutRestoringTx() {
        val state = DmrAudioLifecycleState()
        state.activate()
        state.startPtt()
        state.enterBackground()
        assertEquals(DmrForegroundAction.RESTART_PLAYBACK, state.foregroundAction(false))
        assertFalse(state.isTransmitting)
        assertEquals(DmrForegroundAction.NONE, state.foregroundAction(true))
        assertFalse(state.isTransmitting)
    }

    @Test fun inactiveDmrDoesNotRestartAudio() {
        assertEquals(DmrForegroundAction.NONE, DmrAudioLifecycleState().foregroundAction(false))
    }
}
