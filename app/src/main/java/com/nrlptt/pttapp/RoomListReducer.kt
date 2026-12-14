package com.nrlptt.pttapp

import com.nrlptt.pttapp.model.GroupSortMode
import com.nrlptt.pttapp.model.PttDevice
import com.nrlptt.pttapp.model.PttGroup

object RoomListReducer {
    fun filter(
        groups: List<PttGroup>,
        activeRoomIds: List<Int>,
        showAll: Boolean,
        query: String,
        sortMode: GroupSortMode,
    ): List<PttGroup> {
        val matches = groups.filter {
            (showAll || it.id in activeRoomIds) &&
                (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) || it.id.toString().contains(query.trim()))
        }
        if (!showAll) return matches.sortedBy { activeRoomIds.indexOf(it.id).let { index -> if (index < 0) Int.MAX_VALUE else index } }
        val activeOrder = activeRoomIds.withIndex().associate { it.value to it.index }
        return when (sortMode) {
            GroupSortMode.BY_ID -> matches.sortedBy { it.id }
            GroupSortMode.RECENT_ACTIVE -> matches.sortedWith(
                compareBy<PttGroup> { activeOrder[it.id] ?: Int.MAX_VALUE }
                    .thenByDescending { if (it.id in activeOrder) it.onlineCount else 0 }
                    .thenBy { it.id },
            )
        }
    }

    fun devices(devices: List<PttDevice>, query: String, onlineOnly: Boolean): List<PttDevice> = devices.filter {
        (!onlineOnly || it.isOnline) &&
            (query.isBlank() || it.callsign.contains(query.trim(), true) || it.name.contains(query.trim(), true))
    }.sortedWith(compareByDescending<PttDevice> { it.isOnline }.thenBy { it.callsign }.thenBy { it.ssid })
}
