package com.nrlptt.pttapp

import com.nrlptt.pttapp.model.GroupSortMode
import com.nrlptt.pttapp.model.PttDevice
import com.nrlptt.pttapp.model.PttGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomListReducerTest {
    private val groups = listOf(
        PttGroup(1, "Alpha", type = 0),
        PttGroup(2, "Bravo", type = 7, isActive = true, lastSpeaker = "N0CALL-1"),
        PttGroup(3, "Charlie", type = 10, isActive = true),
        PttGroup(100, "Delta", type = 100),
    )

    @Test fun activeSlotsKeepTheirStableOrderWhileAllRoomsSortByMode() {
        val active = RoomListReducer.filter(groups, listOf(3, 2), showAll = false, "", GroupSortMode.BY_ID)
        assertEquals(listOf(3, 2), active.map { it.id })
        assertEquals(listOf(1, 2, 3, 100), RoomListReducer.filter(groups, listOf(3, 2), true, "", GroupSortMode.BY_ID).map { it.id })
        assertEquals(listOf(3, 2, 1, 100), RoomListReducer.filter(groups, listOf(3, 2), true, "", GroupSortMode.RECENT_ACTIVE).map { it.id })
    }

    @Test fun searchMatchesNameOrIdWithoutDiscardingRoomTypes() {
        assertEquals(listOf(2), RoomListReducer.filter(groups, listOf(2), true, "brav", GroupSortMode.BY_ID).map { it.id })
        assertEquals(listOf(100), RoomListReducer.filter(groups, listOf(2), true, "100", GroupSortMode.BY_ID).map { it.id })
        assertTrue(RoomListReducer.filter(groups, emptyList(), true, "", GroupSortMode.BY_ID).map { it.type }.containsAll(listOf(0, 7, 10, 100)))
        val allTypes = (0..8).toList() + 10 + 100
        val everyType = allTypes.map { PttGroup(it, "Room $it", type = it) }
        assertEquals(allTypes, RoomListReducer.filter(everyType, emptyList(), true, "", GroupSortMode.BY_ID).map { it.type })
    }

    @Test fun detailDevicesSupportSearchOnlineFilterAndStableOrdering() {
        val devices = listOf(
            PttDevice("N0CALL", name = "Base", isOnline = true),
            PttDevice("N1CALL", name = "Mobile", isOnline = false),
            PttDevice("N2CALL", name = "Base Remote", isOnline = true),
        )
        assertEquals(listOf("N0CALL", "N2CALL"), RoomListReducer.devices(devices, "", true).map { it.callsign })
        assertEquals(listOf("N2CALL"), RoomListReducer.devices(devices, "remote", false).map { it.callsign })
        assertEquals(listOf("N1CALL"), RoomListReducer.devices(devices, "n1", false).map { it.callsign })
    }

    @Test fun groupUpdatesAndDeviceMuteBitsPreserveOtherFields() {
        val original = PttGroup(7, "Room", type = 0, note = "old")
        var state = com.nrlptt.pttapp.model.AppUiState(groups = listOf(original), currentGroup = original)
        state = com.nrlptt.pttapp.model.AppStateReducer.reduce(state, com.nrlptt.pttapp.model.AppAction.UpdateGroup(original, "Updated", 10, "new"))
        assertEquals("Updated", state.currentGroup?.name)
        assertEquals(10, state.groups.single().type)
        state = com.nrlptt.pttapp.model.AppStateReducer.reduce(state, com.nrlptt.pttapp.model.AppAction.DeleteGroup(state.groups.single()))
        assertTrue(state.groups.isEmpty())
        assertEquals(null, state.currentGroup)
        val device = PttDevice("N0CALL", status = 1)
        assertTrue(device.muteReceive)
        assertEquals(false, device.muteTransmit)
        assertEquals(true, device.copy(status = device.status or 2).muteTransmit)
    }
}
