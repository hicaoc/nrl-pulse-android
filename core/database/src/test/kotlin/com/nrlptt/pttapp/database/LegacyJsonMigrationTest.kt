package com.nrlptt.pttapp.database

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyJsonMigrationTest {
    @Test fun migratesHistoryAndPreservesOptionalCorruptFields() {
        val input = """
            [{"id":"one","callsign":"N0CALL","ssid":1,"startedAt":123,"duration":2.5,
              "codec":"G.711","network":"NRL","server":"server","groupId":7,
              "audioFile":"audio.alaw","isSelf":false,"transcript":"hello"},
             {"id":"two","callsign":"N1CALL","startedAt":456,"network":"UNKNOWN"}]
        """.trimIndent()
        val records = LegacyJsonMigration.callRecords(input)
        assertEquals(2, records.size)
        assertEquals("N0CALL", records[0].callsign)
        assertEquals("hello", records[0].transcript)
        assertEquals("NRL", records[1].network)
        assertEquals(1, records[1].ssid)
    }

    @Test fun corruptJsonFailsWithoutReturningPartialRecords() {
        val result = runCatching { LegacyJsonMigration.callRecords("[{\"id\":\"partial\"},") }
        assertTrue(result.isFailure)
    }

    @Test fun mapsEveryExistingPreferenceWithoutDroppingUnknownMetadata() {
        val legacy = mapOf<String, Any?>(
            "callsign" to "N0CALL", "ssid" to 7, "speech" to true,
            "speech_language" to "en-US", "dmr_id" to 460001,
            "unknown_future_setting" to "keep",
        )
        val values = LegacyJsonMigration.preferences(legacy)
        assertEquals("N0CALL", values.getValue("callsign").value)
        assertEquals("7", values.getValue("ssid").value)
        assertEquals("true", values.getValue("speech").value)
        assertEquals("en-US", values.getValue("speech_language").value)
        assertEquals("keep", values.getValue("unknown_future_setting").value)
    }
}
