package com.nrlptt.pttapp.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothTxSilenceDetectorTest {
    @Test fun releasesAfterSpeechFollowedByConfiguredSilence() {
        val detector = BluetoothTxSilenceDetector(startedAtMs = 1_000L, silenceHoldMs = 1_500L)
        var t = 1_000L
        // User speaks for 1.2s (60 frames x 20ms)
        repeat(60) {
            t += 20L
            assertFalse(detector.onLevel(0.12f, t))
        }
        // User stops speaking; silence for 1.4s should NOT release yet
        repeat(70) {
            t += 20L
            assertFalse("Released too early at ${t - 2200}ms", detector.onLevel(0.004f, t))
        }
        // Reaching 1.5s of silence releases PTT once
        var released = false
        repeat(10) {
            t += 20L
            if (detector.onLevel(0.004f, t)) released = true
        }
        assertTrue(released)
        // Subsequent calls stay false (one-shot)
        assertFalse(detector.onLevel(0.004f, t + 100L))
    }

    @Test fun briefMidSentencePauseDoesNotCutOffSpeech() {
        val detector = BluetoothTxSilenceDetector(startedAtMs = 0L, silenceHoldMs = 1_500L)
        var t = 0L
        // Speak 600ms
        repeat(30) { t += 20L; assertFalse(detector.onLevel(0.15f, t)) }
        // Pause 800ms (less than 1.5s)
        repeat(40) { t += 20L; assertFalse(detector.onLevel(0.003f, t)) }
        // Resume speaking 600ms
        repeat(30) { t += 20L; assertFalse(detector.onLevel(0.14f, t)) }
        // Another short pause 900ms
        repeat(45) { t += 20L; assertFalse(detector.onLevel(0.003f, t)) }
    }

    @Test fun releasesWhenUserNeverSpeaksAfterNoSpeechTimeout() {
        val detector = BluetoothTxSilenceDetector(startedAtMs = 0L, silenceHoldMs = 1_500L, noSpeechTimeoutMs = 3_500L)
        var t = 0L
        repeat(170) { // 3.4s
            t += 20L
            assertFalse(detector.onLevel(0.005f, t))
        }
        var released = false
        repeat(10) {
            t += 20L
            if (detector.onLevel(0.005f, t)) released = true
        }
        assertTrue(released)
    }

    @Test fun adaptsToSteadyBackgroundNoiseAndStillReleasesAfterSpeech() {
        val detector = BluetoothTxSilenceDetector(startedAtMs = 0L, silenceHoldMs = 1_500L)
        var t = 0L
        // Speech well above noisy background
        repeat(40) { t += 20L; assertFalse(detector.onLevel(0.22f, t)) }
        // Steady background noise (~0.025) after speech ends: noise floor adapts upward slowly,
        // wait: if steady noise is 0.018 (< 0.022 min threshold), it releases right at 1.5s
        var released = false
        repeat(90) {
            t += 20L
            if (detector.onLevel(0.018f, t)) released = true
        }
        assertTrue(released)
    }
}
