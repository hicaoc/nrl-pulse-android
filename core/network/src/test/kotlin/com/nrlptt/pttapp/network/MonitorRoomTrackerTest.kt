package com.nrlptt.pttapp.network

import org.junit.Assert.assertEquals
import org.junit.Test

class MonitorRoomTrackerTest {
    @Test fun activeSlotsStayStableAndLingerForFifteenSeconds() {
        val tracker = MonitorRoomTracker(slotCount = 2)
        tracker.update(listOf(room("a", true), room("b", true)), 0)
        assertEquals(listOf("a", "b"), tracker.slots().map { it.roomKey })
        tracker.update(listOf(room("b", false), room("a", false), room("c", true)), 1000)
        assertEquals(listOf("a", "b"), tracker.slots().map { it.roomKey })
        tracker.update(listOf(room("a", false), room("b", false), room("c", true)), 14_999)
        assertEquals(listOf("a", "b"), tracker.slots().map { it.roomKey })
        tracker.update(listOf(room("a", false), room("b", false), room("c", true)), 15_001)
        assertEquals(listOf("c"), tracker.slots().map { it.roomKey })
    }

    @Test fun newerActivityUsesFreedSlotWithoutReorderingExistingSlots() {
        val tracker = MonitorRoomTracker(slotCount = 3)
        tracker.update(listOf(room("a", true), room("b", true)), 0)
        tracker.update(listOf(room("a", false), room("b", true), room("c", true)), 100)
        assertEquals(listOf("a", "b", "c"), tracker.slots().map { it.roomKey })
        tracker.update(listOf(room("a", false), room("b", true), room("c", false), room("d", true)), 15_200)
        assertEquals("b", tracker.slots()[1].roomKey)
    }

    private fun room(key: String, active: Boolean) = CallsMonitorRoom(
        roomKey = key, roomId = 1, roomName = key, roomType = 0,
        onlineDevNumber = 0, totalDevNumber = 0, callsign = if (active) key else "", ssid = 1,
        speakers = emptyList(), active = active,
    )
}
