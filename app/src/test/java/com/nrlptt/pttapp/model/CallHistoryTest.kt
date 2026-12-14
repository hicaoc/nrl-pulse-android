package com.nrlptt.pttapp.model

import org.junit.Assert.assertEquals
import org.junit.Test

class CallHistoryTest {
    @Test
    fun combinesVoiceAndTextInChronologicalOrder() {
        val voice = CallRecord(id = "v", callsign = "BG4HAM", startedAt = 20, durationSeconds = 4.0)
        val text = ChatMessage(id = "t", sender = "N0CALL", text = "CQ", timestamp = 10, isSelf = true)

        val result = CallHistory.combine(listOf(voice), listOf(text))

        assertEquals(listOf("t", "v"), result.map { it.id })
    }

    @Test
    fun filtersRecordsByServerAndGroup() {
        val first = CallRecord(id = "1", callsign = "A", startedAt = 1, server = "one", groupId = 10)
        val second = CallRecord(id = "2", callsign = "B", startedAt = 2, server = "two", groupId = 20)

        val result = CallHistory.filter(listOf(first, second), server = "one", groupId = 10)

        assertEquals(listOf(first), result)
    }
}
