package com.nrlptt.pttapp.ui.components

import com.nrlptt.pttapp.model.CallRecord
import com.nrlptt.pttapp.model.DmrTalkgroup
import com.nrlptt.pttapp.model.NetworkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryRecordPresentationTest {
    @Test
    fun dmrRecordDisplaysCallsignSlotAndTalkgroupBadges() {
        val record = CallRecord(
            id = "dmr-1",
            callsign = "BH4RPN",
            ssid = 2,
            startedAt = 1_700_000_000_000L,
            durationSeconds = 4.2,
            codec = "AMBE+",
            network = NetworkMode.DMR,
            server = "4602.master.brandmeister.network",
            groupId = 46001,
            qth = "Shanghai",
            deviceName = "DMR 4600552",
            dmrId = "4600552",
        )
        val formatted = formatHistoryRecord(
            record = record,
            dmrTalkgroups = listOf(DmrTalkgroup(46001, "中国主群")),
        )
        assertEquals("BH4RPN", formatted.title)
        assertEquals("TS2", formatted.slotBadge)
        assertEquals("TG46001 中国主群", formatted.talkgroupBadge)
        assertEquals("DMR 4600552", formatted.secondaryDevice)
    }

    @Test
    fun dmrRecordOmitsDuplicateDeviceNameAndFormatsUnlistedTalkgroup() {
        val record = CallRecord(
            id = "dmr-2",
            callsign = "DMR 4600552",
            ssid = 1,
            startedAt = 1_700_000_000_000L,
            durationSeconds = 2.0,
            codec = "AMBE+",
            network = NetworkMode.DMR,
            server = "4602.master.brandmeister.network",
            groupId = 91,
            deviceName = "DMR 4600552",
            dmrId = "4600552",
        )
        val formatted = formatHistoryRecord(record)
        assertEquals("DMR 4600552", formatted.title)
        assertEquals("TS1", formatted.slotBadge)
        assertEquals("TG91", formatted.talkgroupBadge)
        assertNull(formatted.secondaryDevice)
    }

    @Test
    fun nrlRecordRetainsCallsignDashSsidFormat() {
        val record = CallRecord(
            id = "nrl-1",
            callsign = "BG4QG",
            ssid = 100,
            startedAt = 1_700_000_000_000L,
            durationSeconds = 3.0,
            codec = "G711",
            network = NetworkMode.NRL,
            server = "nrlptt.com",
            groupId = 1,
            deviceName = "NRL-Mobile",
        )
        val formatted = formatHistoryRecord(record)
        assertEquals("BG4QG-100", formatted.title)
        assertNull(formatted.slotBadge)
        assertNull(formatted.talkgroupBadge)
        assertEquals("NRL-Mobile", formatted.secondaryDevice)
    }
}
