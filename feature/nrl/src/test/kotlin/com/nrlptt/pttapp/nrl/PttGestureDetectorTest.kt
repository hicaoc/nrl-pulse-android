package com.nrlptt.pttapp.nrl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PttGestureDetectorTest {
    @Test fun shortTapTogglesLockedTransmission() {
        val detector = PttGestureDetector()
        detector.down(100)
        assertEquals(PttGestureAction.START, detector.up(transmitting = false, nowMs = 120))
        detector.down(200)
        assertEquals(PttGestureAction.STOP, detector.up(transmitting = true, nowMs = 220))
    }

    @Test fun holdStartsAtThresholdAndReleaseStops() {
        val detector = PttGestureDetector(longPressMs = 180)
        detector.down(100)
        assertNull(detector.tick(279))
        assertEquals(PttGestureAction.START, detector.tick(280))
        assertEquals(PttGestureAction.STOP, detector.up(transmitting = true, nowMs = 500))
    }

    @Test fun movementAndCancellationCannotLeaveStaleTransmission() {
        val before = PttGestureDetector()
        before.down(0)
        assertNull(before.tick(50, moved = true))
        assertNull(before.up(transmitting = false, nowMs = 200))
        val during = PttGestureDetector()
        during.down(0)
        assertEquals(PttGestureAction.START, during.tick(200))
        assertEquals(PttGestureAction.STOP, during.tick(220, moved = true))
        assertNull(during.up(transmitting = false, nowMs = 230))
        val cancelled = PttGestureDetector()
        cancelled.down(0)
        assertEquals(PttGestureAction.START, cancelled.tick(200))
        assertEquals(PttGestureAction.STOP, cancelled.cancel())
    }
}
