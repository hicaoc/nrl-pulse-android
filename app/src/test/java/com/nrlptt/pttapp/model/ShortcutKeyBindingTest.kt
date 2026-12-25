package com.nrlptt.pttapp.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutKeyBindingTest {
    @Test fun serializeAndDeserializeRoundTripsAllTriggerTypes() {
        val original = ShortcutKeyMap()
            .withBinding(ShortcutAction.CHANNEL_NEXT, ShortcutTrigger.forKeyCode(24, "VOLUME_UP"))
            .withBinding(ShortcutAction.CHANNEL_PREV, ShortcutTrigger.forBroadcast("com.vendor.P1\tCUSTOM"))
            .withBinding(ShortcutAction.REPLAY_LAST_VOICE, ShortcutTrigger.hyteraTopShort())
            .withBinding(ShortcutAction.TOGGLE_MUTE, ShortcutTrigger.hyteraTopLong())
            .withBinding(ShortcutAction.DMR_TOGGLE_SLOT, ShortcutTrigger.hyteraExtraTopShort())
            .withBinding(ShortcutAction.SEND_BEACON, ShortcutTrigger.hyteraExtraTopLong())

        val restored = ShortcutKeyMap.deserialize(original.serialize())
        assertEquals(original, restored)
        assertEquals(ShortcutAction.CHANNEL_NEXT, restored.actionForKeyCode(24))
        assertEquals(ShortcutAction.CHANNEL_PREV, restored.actionForBroadcast("com.vendor.P1\tCUSTOM"))
        assertEquals(ShortcutAction.REPLAY_LAST_VOICE, restored.actionForTrigger(ShortcutTrigger.hyteraTopShort()))
        assertEquals(ShortcutAction.TOGGLE_MUTE, restored.actionForTrigger(ShortcutTrigger.hyteraTopLong()))
    }

    @Test fun bindingSameTriggerToAnotherActionDeduplicatesOldAction() {
        val key = ShortcutTrigger.forKeyCode(27, "CAMERA")
        val step1 = ShortcutKeyMap().withBinding(ShortcutAction.REPLAY_LAST_VOICE, key)
        val step2 = step1.withBinding(ShortcutAction.TOGGLE_MUTE, key)

        assertNull(step2[ShortcutAction.REPLAY_LAST_VOICE])
        assertEquals(key, step2[ShortcutAction.TOGGLE_MUTE])
        assertEquals(ShortcutAction.TOGGLE_MUTE, step2.actionForKeyCode(27))
    }

    @Test fun conflictsWithPttDetectsKeyCodeAndBroadcastOverlap() {
        val pttKey = PttKeyBinding(keyCode = 87, releaseKeyCode = 88)
        assertTrue(ShortcutTrigger.forKeyCode(87).conflictsWithPtt(pttKey))
        assertTrue(ShortcutTrigger.forKeyCode(88).conflictsWithPtt(pttKey))
        assertFalse(ShortcutTrigger.forKeyCode(24).conflictsWithPtt(pttKey))
        assertFalse(ShortcutTrigger.hyteraTopShort().conflictsWithPtt(pttKey))

        val pttBroadcast = PttKeyBinding.forBroadcast("com.hytera.ptt.DOWN")
        assertTrue(ShortcutTrigger.forBroadcast("com.hytera.ptt.DOWN").conflictsWithPtt(pttBroadcast))
        assertTrue(ShortcutTrigger.forBroadcast("com.hytera.ptt.UP").conflictsWithPtt(pttBroadcast))
        assertFalse(ShortcutTrigger.forBroadcast("com.hytera.p1.CLICK").conflictsWithPtt(pttBroadcast))
    }

    @Test fun hyteraTopButtonDecoderMapsShortAndLongClickOnly() {
        assertEquals(ShortcutTrigger.hyteraTopShort(), HyteraTopButtonDecoder.decodeTopButton(HyteraTopButtonDecoder.OP_SHORT_CLICK))
        assertEquals(ShortcutTrigger.hyteraTopLong(), HyteraTopButtonDecoder.decodeTopButton(HyteraTopButtonDecoder.OP_LONG_CLICK))
        assertNull(HyteraTopButtonDecoder.decodeTopButton(HyteraTopButtonDecoder.OP_DOWN))
        assertNull(HyteraTopButtonDecoder.decodeTopButton(HyteraTopButtonDecoder.OP_UP))

        assertEquals(
            ShortcutTrigger.hyteraExtraTopShort(),
            HyteraTopButtonDecoder.decodeExtraTopButton(HyteraTopButtonDecoder.OP_SHORT_CLICK, 93),
        )
        assertEquals(
            ShortcutTrigger.hyteraExtraTopLong(),
            HyteraTopButtonDecoder.decodeExtraTopButton(HyteraTopButtonDecoder.OP_LONG_CLICK, 94),
        )
        assertNull(HyteraTopButtonDecoder.decodeExtraTopButton(HyteraTopButtonDecoder.OP_DOWN, 93))
        assertNull(HyteraTopButtonDecoder.decodeExtraTopButton(HyteraTopButtonDecoder.OP_UP, 93))
    }

    @Test fun reducerKeepsPttLearningAndShortcutLearningMutuallyExclusive() {
        var state = AppUiState()
        state = AppStateReducer.reduce(state, AppAction.StartPttKeyLearning)
        assertTrue(state.isLearningPttKey)
        assertNull(state.learningShortcutAction)

        state = AppStateReducer.reduce(state, AppAction.StartShortcutKeyLearning(ShortcutAction.REPLAY_LAST_VOICE))
        assertFalse(state.isLearningPttKey)
        assertEquals(ShortcutAction.REPLAY_LAST_VOICE, state.learningShortcutAction)

        state = AppStateReducer.reduce(
            state,
            AppAction.BindShortcutKey(ShortcutAction.REPLAY_LAST_VOICE, ShortcutTrigger.hyteraTopShort()),
        )
        assertNull(state.learningShortcutAction)
        assertEquals(ShortcutTrigger.hyteraTopShort(), state.shortcutKeyMap[ShortcutAction.REPLAY_LAST_VOICE])

        state = AppStateReducer.reduce(state, AppAction.SetPlaybackMuted(true))
        assertTrue(state.playbackMuted)

        state = AppStateReducer.reduce(state, AppAction.ClearAllShortcutKeys)
        assertTrue(state.shortcutKeyMap.isEmpty)
    }
}
