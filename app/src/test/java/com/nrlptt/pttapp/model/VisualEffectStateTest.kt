package com.nrlptt.pttapp.model

import org.junit.Assert.assertEquals
import org.junit.Test

class VisualEffectStateTest {
    @Test fun referenceRawValuesDefaultsAndAllStylesRoundTrip() {
        assertEquals(PttEffectType.RIPPLE, PttEffectType.fromRaw(null))
        assertEquals(SpectrumStyle.SYMMETRIC, SpectrumStyle.fromRaw(null))
        assertEquals(listOf("ripple", "dotMatrix", "spectrum", "particle", "glowPulse"), PttEffectType.entries.map(PttEffectType::rawValue))
        assertEquals(listOf("classic", "standard", "textTop", "symmetric", "wideBar", "compact"), SpectrumStyle.entries.map(SpectrumStyle::rawValue))
        PttEffectType.entries.forEach { assertEquals(it, PttEffectType.fromRaw(it.rawValue)) }
        SpectrumStyle.entries.forEach { assertEquals(it, SpectrumStyle.fromRaw(it.rawValue)) }
    }

    @Test fun fullDuplexHasPriorityAndIdleDoesNotAnimate() {
        assertEquals(PttVisualState.FULL_DUPLEX, pttVisualState(isTransmitting = true, isReceiving = true))
        assertEquals(PttVisualState.TX, pttVisualState(isTransmitting = true, isReceiving = false))
        assertEquals(PttVisualState.RX, pttVisualState(isTransmitting = false, isReceiving = true))
        assertEquals(PttVisualState.IDLE, pttVisualState(isTransmitting = false, isReceiving = false))
        assertEquals(0f, visualPhase(nowMs = 5000, reducedMotion = true))
        assertEquals(0.5f, visualPhase(nowMs = 750, cycleMs = 1500, reducedMotion = false))
    }

    @Test fun actionsPersistVisualSelections() {
        val initial = AppUiState()
        val effect = AppStateReducer.reduce(initial, AppAction.SetPttEffect(PttEffectType.PARTICLE))
        assertEquals(PttEffectType.PARTICLE, effect.pttEffect)
        val spectrum = AppStateReducer.reduce(effect, AppAction.SetSpectrumStyle(SpectrumStyle.WIDE_BAR))
        assertEquals(SpectrumStyle.WIDE_BAR, spectrum.spectrumStyle)
    }
}
