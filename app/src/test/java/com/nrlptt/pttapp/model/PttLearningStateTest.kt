package com.nrlptt.pttapp.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PttLearningStateTest {
    @Test fun hiddenSoftwareButtonDoesNotBlockPhysicalPtt() {
        val hidden = AppStateReducer.reduce(AppUiState(), AppAction.SetSoftwarePttEnabled(false))
        assertFalse(hidden.softwarePttEnabled)
        assertTrue(AppStateReducer.reduce(hidden, AppAction.PttDown).isTransmitting)
        assertFalse(AppStateReducer.reduce(hidden.copy(isTransmitting = true), AppAction.PttUp).isTransmitting)
    }

    @Test fun learningCapturesBindingAndFinishesLearning() {
        val learning = AppStateReducer.reduce(AppUiState(), AppAction.StartPttKeyLearning)
        assertTrue(learning.isLearningPttKey)
        val captured = AppStateReducer.reduce(learning, AppAction.CapturePttKey(PttKeyBinding(keyCode = 634)))
        assertEquals(634, captured.pttKeyBinding.keyCode)
        assertFalse(captured.isLearningPttKey)
        val cleared = AppStateReducer.reduce(captured, AppAction.ClearPttKeyBinding)
        assertEquals(null, cleared.pttKeyBinding.keyCode)
    }
}
