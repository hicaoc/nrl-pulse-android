package com.nrlptt.pttapp.platform.push

import com.nrlptt.pttapp.model.PttKeyBinding
import com.nrlptt.pttapp.model.PttBroadcastDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PttKeyBindingTest {
    @Test fun hyteraP60KeyCode634IsRecognized() {
        val binding = PttKeyBinding(keyCode = 634)
        assertTrue(binding.matchesKey(634))
        assertFalse(binding.matchesKey(636))
        assertEquals(634, PttKeyBinding.HYTERA_P60_KEY_CODE)
    }

    @Test fun broadcastLearningDerivesReleaseAction() {
        val binding = PttKeyBinding.forBroadcast("android.intent.action.PTT_DOWN")
        assertEquals("android.intent.action.PTT_UP", binding.upAction)
        assertTrue(binding.matchesBroadcast("android.intent.action.PTT_DOWN", true))
        assertTrue(binding.matchesBroadcast("android.intent.action.PTT_UP", false))
        assertFalse(binding.matchesBroadcast("android.intent.action.PTT_UP", true))
    }

    @Test fun lowercaseHyteraBroadcastLearningDerivesReleaseAction() {
        val binding = PttKeyBinding.forBroadcast("com.hytera.ptt.key.down")
        assertEquals("com.hytera.ptt.key.up", binding.upAction)
        assertTrue(binding.matchesBroadcast("com.hytera.ptt.key.down", true))
        assertTrue(binding.matchesBroadcast("com.hytera.ptt.key.up", false))
    }

    @Test fun defaultBroadcastFormsAndStatePayloadAreValidated() {
        assertEquals(true, PttBroadcastDecoder.isDownAction("PTT_DOWN", null))
        assertEquals(false, PttBroadcastDecoder.isDownAction("android.intent.action.PTT_UP", null))
        assertEquals(true, PttBroadcastDecoder.isDownAction("android.intent.action.PTT", true))
        assertEquals(false, PttBroadcastDecoder.isDownAction("android.intent.action.PTT", false))
        assertEquals(null, PttBroadcastDecoder.isDownAction("android.intent.action.OTHER", true))
    }

    @Test fun hyteraBroadcastPairsAreDecodedWithoutLearning() {
        listOf("com.hytera.ptt", "com.hytera.ptt.key", "com.hytera.android.ptt").forEach { prefix ->
            assertEquals(true, PttBroadcastDecoder.isDownAction("$prefix.DOWN", null))
            assertEquals(false, PttBroadcastDecoder.isDownAction("$prefix.UP", null))
        }
        assertEquals(true, PttBroadcastDecoder.isDownAction("com.hytera.ptt.key.down", null))
        assertEquals(false, PttBroadcastDecoder.isDownAction("com.hytera.ptt.key.up", null))
    }

    @Test fun manualKeyCodeInputRejectsOutOfRangeValues() {
        assertEquals(634, PttKeyBinding.fromManualKeyCode("634")?.keyCode)
        assertEquals(null, PttKeyBinding.fromManualKeyCode("0"))
        assertEquals(null, PttKeyBinding.fromManualKeyCode("abc"))
        assertEquals(null, PttKeyBinding.fromManualKeyCode("65536"))
    }
}
