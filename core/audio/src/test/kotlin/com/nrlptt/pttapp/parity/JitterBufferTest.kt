package com.nrlptt.pttapp.parity

import com.nrlptt.pttapp.audio.JitterBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JitterBufferTest {
    @Test fun waitsForTargetThenPlaysOutOfOrderPacketsInSequence() {
        val buffer = JitterBuffer(initialTargetPackets = 2)
        buffer.push(10, byteArrayOf(10))
        buffer.push(12, byteArrayOf(12))
        assertNull(buffer.next())
        buffer.push(11, byteArrayOf(11))
        assertEquals(10, buffer.next()?.sequence)
        assertEquals(11, buffer.next()?.sequence)
        assertEquals(12, buffer.next()?.sequence)
        assertEquals(0, buffer.stats.lostPackets)
    }

    @Test fun skipsMissingSequenceAndCountsLateOrDuplicatePackets() {
        val buffer = JitterBuffer(initialTargetPackets = 1)
        buffer.push(5, byteArrayOf(5))
        buffer.push(7, byteArrayOf(7))
        assertEquals(5, buffer.next()?.sequence)
        assertEquals(7, buffer.next()?.sequence)
        assertEquals(1, buffer.stats.lostPackets)
        buffer.push(5, byteArrayOf(5))
        buffer.push(8, byteArrayOf(8))
        buffer.push(8, byteArrayOf(8))
        assertEquals(1, buffer.stats.latePackets)
        assertEquals(1, buffer.stats.duplicatePackets)
        assertArrayEquals(byteArrayOf(8), buffer.next()?.payload)
    }

    @Test fun sequenceWrapIsHandledAndPayloadsAreCopied() {
        val buffer = JitterBuffer(initialTargetPackets = 1)
        val payload = byteArrayOf(1, 2)
        buffer.push(65535, payload)
        payload[0] = 9
        assertArrayEquals(byteArrayOf(1, 2), buffer.next()?.payload)
        buffer.push(0, byteArrayOf(3))
        assertEquals(0, buffer.next()?.sequence)
    }

    @Test fun repeatedUnderrunsIncreaseTargetWithinBounds() {
        val buffer = JitterBuffer(initialTargetPackets = 2, maxTargetPackets = 3)
        buffer.push(1, byteArrayOf(1))
        buffer.push(2, byteArrayOf(2))
        buffer.next()
        buffer.next()
        repeat(3) { assertNull(buffer.next()) }
        assertEquals(3, buffer.stats.targetPackets)
        assertEquals(3, buffer.stats.underruns)
    }

    @Test fun overflowDropsFarthestFuturePacketsAndResetClearsOwnership() {
        val buffer = JitterBuffer(initialTargetPackets = 1, maxBufferedPackets = 5)
        repeat(20) { buffer.push(it, byteArrayOf(it.toByte())) }
        repeat(5) { assertEquals(it, buffer.next()?.sequence) }
        assertEquals(15, buffer.stats.droppedPackets)
        buffer.reset()
        assertEquals(0, buffer.stats.receivedPackets)
        assertNull(buffer.next())
    }

    @Test fun missingStartupPacketBreaksDeadlockInsteadOfStallingForever() {
        val buffer = JitterBuffer(initialTargetPackets = 2, maxTargetPackets = 6)
        buffer.push(1, byteArrayOf(1))
        buffer.push(3, byteArrayOf(3))
        buffer.push(4, byteArrayOf(4))
        // Initially waits briefly for out-of-order packet 2
        assertNull(buffer.next())
        assertNull(buffer.next())
        assertNull(buffer.next())
        // Breaks deadlock and delivers 1, 3, 4
        assertEquals(1, buffer.next()?.sequence)
        assertEquals(3, buffer.next()?.sequence)
        assertEquals(4, buffer.next()?.sequence)
    }

    @Test fun nonContiguousSteppedSequencesStillPlay() {
        val buffer = JitterBuffer(initialTargetPackets = 2, maxTargetPackets = 4)
        buffer.push(256, byteArrayOf(1))
        buffer.push(512, byteArrayOf(2))
        buffer.push(768, byteArrayOf(3))
        buffer.push(1024, byteArrayOf(4))
        // Reaches maxTargetPackets buffered -> immediately starts playback
        assertEquals(256, buffer.next()?.sequence)
        assertEquals(512, buffer.next()?.sequence)
        assertEquals(768, buffer.next()?.sequence)
        assertEquals(1024, buffer.next()?.sequence)
    }

    @Test fun briefSinglePacketReorderDuringActivePlaybackDoesNotDropLatePacket() {
        val buffer = JitterBuffer(initialTargetPackets = 2, maxTargetPackets = 4)
        buffer.push(10, byteArrayOf(10))
        buffer.push(11, byteArrayOf(11))
        assertEquals(10, buffer.next()?.sequence)
        assertEquals(11, buffer.next()?.sequence)
        // Packet 13 arrives before packet 12 during active playback
        buffer.push(13, byteArrayOf(13))
        // Waits 1 tick for packet 12 instead of immediately skipping & marking 12 lost
        assertNull(buffer.next())
        buffer.push(12, byteArrayOf(12))
        assertEquals(12, buffer.next()?.sequence)
        assertEquals(13, buffer.next()?.sequence)
        assertEquals(0, buffer.stats.lostPackets)
        assertEquals(0, buffer.stats.latePackets)
    }

    @Test fun targetDowngradesAfterSustainedStablePlayback() {
        val buffer = JitterBuffer(
            initialTargetPackets = 2,
            maxTargetPackets = 4,
            stablePacketsForDowngrade = 5,
        )
        buffer.push(1, byteArrayOf(1))
        buffer.push(2, byteArrayOf(2))
        assertEquals(1, buffer.next()?.sequence)
        assertEquals(2, buffer.next()?.sequence)
        repeat(3) { assertNull(buffer.next()) }
        assertEquals(3, buffer.stats.targetPackets)
        // Sustain 5 clean contiguous packets -> target downgrades back to 2
        for (seq in 3..7) buffer.push(seq, byteArrayOf(seq.toByte()))
        for (seq in 3..7) assertEquals(seq, buffer.next()?.sequence)
        assertEquals(2, buffer.stats.targetPackets)
    }
}
