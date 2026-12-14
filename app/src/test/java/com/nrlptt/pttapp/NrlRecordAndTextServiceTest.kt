package com.nrlptt.pttapp

import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppStateReducer
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.CallRecord
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.model.PttDevice
import com.nrlptt.pttapp.model.PttGroup
import com.nrlptt.pttapp.protocol.NrlPacket
import com.nrlptt.pttapp.protocol.NrlPacketType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NrlRecordAndTextServiceTest {
    @Test fun receivedRecordPreservesInterconnectAndDeviceMetadata() {
        val packet = NrlPacket(
            NrlPacketType.SERVER_VOICE, 1, "RELAY", 200, byteArrayOf(1), dmrId = "4601234",
            originalCallsign = "BG4HAM", originalSsid = 7, originalIp = 0x7f000001,
        )
        val record = NrlRecordService.fromPacket(
            packet, "record", 1000, 2.5, NetworkMode.NRL, "server.example", 42,
            listOf(PttDevice("BG4HAM", 7, "Ham", "4601234", "Shanghai", "NRL-Box")),
        )
        assertEquals("BG4HAM", record.callsign)
        assertEquals(7, record.ssid)
        assertEquals("4601234", record.dmrId)
        assertEquals("Ham", record.deviceName)
        assertEquals("NRL-Box", record.deviceModel)
        assertEquals("Shanghai", record.qth)
        assertTrue(record.isServerInterconnect)
        assertEquals("server.example", record.server)
        assertEquals(42, record.groupId)
    }

    @Test fun locationAndCurrentServerGroupAreRecordDimensions() {
        val packet = NrlPacket(NrlPacketType.OPUS, 1, "N0CALL", 1, byteArrayOf(1), latitude = 31.2f, longitude = 121.5f)
        val record = NrlRecordService.fromPacket(packet, "record", 1000, 1.0, NetworkMode.NRL, "server.example", 42, emptyList())
        assertEquals(31.2, record.latitude!!, 0.001)
        assertEquals(121.5, record.longitude!!, 0.001)
        val otherServer = record.copy(id = "other-server", server = "other.example")
        val otherGroup = record.copy(id = "other-group", groupId = 9)
        val state = AppUiState(
            selectedServer = com.nrlptt.pttapp.model.ServerProfile(udpHost = "server.example"),
            currentGroup = PttGroup(42, "Room"),
            records = listOf(record, otherServer, otherGroup),
        )
        assertEquals(listOf(record), state.currentRecords)
        val cleared = AppStateReducer.reduce(state, AppAction.ClearHistory(NetworkMode.NRL, "server.example", 42))
        assertEquals(listOf(otherServer, otherGroup), cleared.records)
        val deleted = AppStateReducer.reduce(state, AppAction.DeleteRecords(setOf("record", "other-group")))
        assertEquals(listOf(otherServer), deleted.records)
    }

    @Test fun reportContractIncludesRecordContextAndOptionalDetails() {
        val record = CallRecord(id = "report", callsign = "BG4HAM", ssid = 7, startedAt = 123, dmrId = "4601234")
        val state = AppUiState(
            selectedServer = com.nrlptt.pttapp.model.ServerProfile(udpHost = "server.example"),
            currentGroup = PttGroup(42, "Room"),
        )
        val content = NrlReportContract.content(state, record, "垃圾信息", "details")
        assertTrue(content.contains("BG4HAM-7"))
        assertTrue(content.contains("server.example"))
        assertTrue(content.contains("Room (42)"))
        assertTrue(content.contains("4601234"))
        assertTrue(content.contains("垃圾信息"))
        assertTrue(content.contains("details"))
    }

    @Test fun textServiceRejectsControlSelfAndBlockedMessages() {
        val base = NrlPacket(NrlPacketType.TEXT, 0, "N0CALL", 1, "CQ".toByteArray())
        assertNull(NrlTextMessageService.incoming(base.copy(payload = "LOC1,2".toByteArray()), "OTHER", 1, emptySet()))
        assertNull(NrlTextMessageService.incoming(base, "N0CALL", 1, emptySet()))
        assertNull(NrlTextMessageService.incoming(base, "OTHER", 1, setOf("N0CALL")))
        val message = NrlTextMessageService.incoming(base, "OTHER", 1, emptySet(), groupId = 42)!!
        assertEquals("N0CALL-1", message.sender)
        assertEquals("CQ", message.text)
        assertEquals(42, message.groupId)
    }
}
