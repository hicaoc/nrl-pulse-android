package com.nrlptt.pttapp.parity

import com.nrlptt.pttapp.audio.AudioFocusChange
import com.nrlptt.pttapp.audio.AudioFocusController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFocusControllerTest {
    @Test fun transientLossPausesAndRestoresPreviousTransmission() {
        val controller = AudioFocusController()
        controller.markTransmitting(true)
        assertTrue(controller.onFocusChange(AudioFocusChange.LOSS_TRANSIENT))
        assertTrue(controller.suspended)
        assertTrue(controller.onFocusChange(AudioFocusChange.GAIN))
        assertFalse(controller.suspended)
        assertTrue(controller.shouldRestoreTransmission)
    }

    @Test fun permanentLossDoesNotRestoreTransmission() {
        val controller = AudioFocusController()
        controller.markTransmitting(true)
        controller.onFocusChange(AudioFocusChange.LOSS)
        assertTrue(controller.onFocusChange(AudioFocusChange.GAIN))
        assertFalse(controller.shouldRestoreTransmission)
    }

    @Test fun duckingDoesNotInterruptTransmission() {
        val controller = AudioFocusController()
        controller.markTransmitting(true)
        assertFalse(controller.onFocusChange(AudioFocusChange.LOSS_TRANSIENT_CAN_DUCK))
        assertTrue(controller.ducked)
        assertFalse(controller.suspended)
    }
}
