package com.nrlptt.pttapp.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TailToneClipTest {
    @Test
    fun mdcRequiresFourHexadecimalDigits() {
        assertTrue(runCatching { TailToneClip.mdc("12AF") }.isSuccess)
        assertTrue(runCatching { TailToneClip.mdc("XYZ") }.isFailure)
        assertTrue(runCatching { TailToneClip.mdc("12345") }.isFailure)
    }

    @Test
    fun customToneNamesFallBackToKindName() {
        assertEquals("DTMF", TailToneClip.dtmf("", "123").name)
        assertEquals("CQ 通联", TailToneClip.cw("CQ 通联", "CQ").name)
    }

    @Test
    fun deletingSelectedClipFallsBackToFirstRemainingClip() {
        val clips = listOf(TailToneClip.mdc("1234"), TailToneClip.dtmf("DTMF", "123"))
        val state = TailToneSelectionState(selectedClipId = clips[1].id, enabled = true)
        val updated = TailToneSelectionState.afterDelete(state, clips[1].id, clips.dropLast(1))
        assertEquals(clips[0].id, updated.selectedClipId)
        assertEquals(true, updated.enabled)
    }
}
