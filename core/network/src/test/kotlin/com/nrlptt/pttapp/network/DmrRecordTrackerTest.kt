package com.nrlptt.pttapp.network

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DmrRecordTrackerTest {
    @Test fun rxRecordContainsPcmMetadataAndFinishesBeforeNextStream() {
        var now = 1000L
        val tracker = DmrRecordTracker(now = { now })
        assertNull(tracker.start(1234, 2, 46001, isSelf = false))
        tracker.append(shortArrayOf(1, -2, 256, -256))
        now += 1500
        val record = tracker.finish()!!
        assertEquals(1234, record.sourceId)
        assertEquals(2, record.slot)
        assertEquals(46001, record.talkgroup)
        assertEquals(1.5, record.durationSeconds, 0.0)
        assertArrayEquals(byteArrayOf(1, 0, -2, -1, 0, 1, 0, -1), record.pcm)
        assertFalse(record.isSelf)
    }

    @Test fun startingNewTransmissionClosesPreviousAndAppendsOnlyWhileActive() {
        val tracker = DmrRecordTracker(now = { 1000 })
        tracker.start(1, 1, 10, true)
        tracker.append(shortArrayOf(10))
        val previous = tracker.start(2, 2, 20, false)
        assertEquals(1L, previous?.sourceId)
        tracker.append(shortArrayOf(20))
        assertEquals(2L, tracker.finish()?.sourceId)
        tracker.append(shortArrayOf(30))
        assertEquals(2, tracker.history().size)
    }

    @Test fun historyRetainsThirtyMostRecentNonEmptyRecords() {
        val tracker = DmrRecordTracker(now = { 1000 })
        repeat(35) { index ->
            tracker.start(index.toLong(), 2, 46001, false)
            if (index > 0) tracker.append(shortArrayOf(index.toShort()))
            tracker.finish()
        }
        val history = tracker.history()
        assertEquals(30, history.size)
        assertEquals(5, history.first().sourceId)
        assertEquals(34, history.last().sourceId)
        assertTrue(history.none { it.sourceId == 0L })
    }

    @Test fun disabledRecordingPreservesMetadataWithoutPcmBytes() {
        var now = 2000L
        val tracker = DmrRecordTracker(now = { now })
        tracker.start(4601234, 1, 46001, isSelf = false, recordAudio = false)
        tracker.append(shortArrayOf(100, -100, 200, -200))
        now += 2500
        val record = tracker.finish()!!
        assertEquals(4601234L, record.sourceId)
        assertEquals(1, record.slot)
        assertEquals(46001L, record.talkgroup)
        assertEquals(2.5, record.durationSeconds, 0.0)
        assertTrue(record.pcm.isEmpty())
    }

    private fun assertFalse(value: Boolean) = org.junit.Assert.assertFalse(value)
}
