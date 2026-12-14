package com.nrlptt.pttapp.network

class MonitorRoomTracker(
    private val slotCount: Int = 4,
    private val lingerMs: Long = 15_000,
) {
    private val rooms = mutableMapOf<String, CallsMonitorRoom>()
    private val lastActive = mutableMapOf<String, Long>()
    private val slots = MutableList<String?>(slotCount) { null }

    @Synchronized
    fun update(update: List<CallsMonitorRoom>, nowMs: Long) {
        update.forEach { room ->
            rooms[room.roomKey] = room
            if (room.active) lastActive[room.roomKey] = nowMs
        }
        for (index in slots.indices) {
            val key = slots[index] ?: continue
            val room = rooms[key]
            val last = lastActive[key]
            if (room == null || last == null || nowMs - last >= lingerMs) slots[index] = null
        }
        val candidates = rooms.values.filter { room ->
            val last = lastActive[room.roomKey]
            room.active || (last != null && nowMs - last < lingerMs)
        }.sortedWith(compareByDescending<CallsMonitorRoom> { lastActive[it.roomKey] ?: Long.MIN_VALUE }.thenBy { it.roomKey })
        candidates.forEach { room ->
            if (slots.contains(room.roomKey)) return@forEach
            val index = slots.indexOfFirst { it == null }
            if (index >= 0) slots[index] = room.roomKey
        }
    }

    @Synchronized
    fun slots(): List<CallsMonitorRoom> = slots.mapNotNull { key -> key?.let(rooms::get) }
}
