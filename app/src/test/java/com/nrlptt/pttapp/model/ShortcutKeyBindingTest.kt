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

    @Test fun pdcThirdPartyDefineAndSideKeyDecodersMapAllPdc680And690PhysicalKeys() {
        assertEquals(
            ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.P1, ShortcutPressType.SHORT),
            HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 224, rawOperation = 0),
        )
        assertEquals(
            ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.P2, ShortcutPressType.LONG),
            HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 225, rawOperation = 2),
        )
        assertEquals(
            ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.P3, ShortcutPressType.DOUBLE),
            HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 226, rawOperation = 5),
        )
        assertEquals(
            ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.SK2, ShortcutPressType.SHORT),
            HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 11, rawOperation = 0),
        )
        assertEquals(
            ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.SK3, ShortcutPressType.LONG),
            HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 12, rawOperation = 2),
        )
        assertEquals(
            ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.FRONT_P1, ShortcutPressType.SHORT),
            HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 2, rawOperation = 0),
        )
        assertEquals(
            ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.FRONT_P2, ShortcutPressType.DOUBLE),
            HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 3, rawOperation = 5),
        )
        assertEquals(
            ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.VOICE_UP, ShortcutPressType.SHORT),
            HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 22, rawOperation = 0),
        )
        assertEquals(
            ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.VOICE_DOWN, ShortcutPressType.LONG),
            HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 23, rawOperation = 2),
        )

        // PTT / call-manager reserved keys must not be double-emitted from thirdpartyDefine or dsp_service
        assertNull(HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 90, rawOperation = 0))
        assertNull(HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 93, rawOperation = 0))
        assertNull(HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 125, rawOperation = 0))
        assertNull(HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey = 16, rawOperation = 0))

        // Unified com.dream.side.key.action codes & operator mapping (2=short, 4=long, 3=double)
        assertEquals(
            ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.P1, ShortcutPressType.SHORT),
            HyteraPdcSideKeyDecoder.decodeSideKeyAction(keyCode = 1007, operator = 2),
        )
        assertEquals(
            ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.FRONT_P2, ShortcutPressType.LONG),
            HyteraPdcSideKeyDecoder.decodeSideKeyAction(keyCode = 1018, operator = 4),
        )
        assertEquals(
            ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.SK2, ShortcutPressType.DOUBLE),
            HyteraPdcSideKeyDecoder.decodeSideKeyAction(keyCode = 1004, operator = 3),
        )
        assertNull(HyteraPdcSideKeyDecoder.decodeSideKeyAction(keyCode = 1001, operator = 2))
    }

    @Test fun pdcPhysicalKeysDistinguishShortLongDoubleAndRoundTripSerialize() {
        val p1Short = HyteraPdcKey.P1.triggerFor(ShortcutPressType.SHORT)
        val p1Long = HyteraPdcKey.P1.triggerFor(ShortcutPressType.LONG)
        val p1Double = HyteraPdcKey.P1.triggerFor(ShortcutPressType.DOUBLE)

        val map = ShortcutKeyMap()
            .withBinding(ShortcutAction.CHANNEL_NEXT, p1Short)
            .withBinding(ShortcutAction.SWITCH_NETWORK, p1Long)
            .withBinding(ShortcutAction.REPLAY_LAST_VOICE, p1Double)

        val restored = ShortcutKeyMap.deserialize(map.serialize())
        assertEquals(map, restored)
        assertEquals(ShortcutAction.CHANNEL_NEXT, restored.actionForTrigger(p1Short))
        assertEquals(ShortcutAction.SWITCH_NETWORK, restored.actionForTrigger(p1Long))
        assertEquals(ShortcutAction.REPLAY_LAST_VOICE, restored.actionForTrigger(p1Double))
        assertEquals("PDC 可编程键 P1（双击）", p1Double.displaySummary())

        // Backwards compatibility with 5-column legacy lines (without pressType column)
        val legacyLine = "CHANNEL_NEXT\tKEY_EVENT\t24\t\tVOLUME_UP"
        val fromLegacy = ShortcutKeyMap.deserialize(legacyLine)
        assertEquals(ShortcutAction.CHANNEL_NEXT, fromLegacy.actionForKeyCode(24))
    }
}
