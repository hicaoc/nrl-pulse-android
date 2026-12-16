package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.network.aprs.AprsRecord
import com.nrlptt.pttapp.protocol.AprsMessageKind
import com.nrlptt.pttapp.protocol.AprsSubtype
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FmoUserDirectoryTest {
    private fun sampleRecord(
        callsign: String,
        uid: ULong? = null,
        rig: String? = null,
        antenna: String? = null,
        freq: Double? = null,
        name: String? = null,
        country: String? = null,
        comment: String? = null,
        lastSeen: Long = 10_000L,
    ) = AprsRecord(
        callsign = callsign,
        uid = uid,
        kind = AprsMessageKind.CLIENT_BEACON,
        version = null,
        subtype = AprsSubtype.BEACON,
        host = null,
        port = null,
        name = name,
        country = country,
        online = null,
        total = null,
        coverageKm = null,
        frequencyMHz = freq,
        height = null,
        rig = rig,
        antenna = antenna,
        latitudeText = "3203.60N",
        longitudeText = "11847.80E",
        serverCode = null,
        signature = null,
        statusText = null,
        comment = comment,
        firstSeen = lastSeen,
        lastSeen = lastSeen,
    )

    @Test fun mergePreservesDeviceFieldsWhenNewerPacketOmitsThem() {
        val directory = FmoUserDirectory(retentionMs = 60_000L, maximumCount = 10)
        directory.reconcile(
            listOf(
                sampleRecord(
                    callsign = "bg4test-7",
                    uid = 10086uL,
                    rig = "IC-705",
                    antenna = "GP",
                    freq = 433.2,
                    country = "CN",
                    lastSeen = 10_000L,
                ),
            ),
            nowMs = 10_000L,
        )
        // Later brief packet updates lastSeen & comment without repeating rig/antenna/uid.
        directory.reconcile(
            listOf(
                sampleRecord(
                    callsign = "BG4TEST-7",
                    comment = "Mobile",
                    lastSeen = 20_000L,
                ),
            ),
            nowMs = 20_000L,
        )

        val resolved = directory.resolve("BG4TEST-7")
        assertNotNull(resolved)
        assertEquals(10086uL, resolved!!.uid)
        assertEquals("IC-705", resolved.rig)
        assertEquals("GP", resolved.antenna)
        assertEquals(433.2, resolved.frequencyMHz ?: 0.0, 0.0001)
        assertEquals("Mobile", resolved.comment)
        assertEquals(20_000L, resolved.lastSeen)
        assertTrue(resolved.deviceSummary.contains("IC-705"))
        assertTrue(resolved.deviceSummary.contains("天线 GP"))
    }

    @Test fun resolveMatchesExactCallsignUidAndBaseCallsign() {
        val directory = FmoUserDirectory()
        directory.load(
            listOf(
                FmoDiscoveredUser(callsign = "BH4RPN-9", uid = 42001uL, rig = "FT-5D", lastSeen = 1_000L),
                FmoDiscoveredUser(callsign = "BH4RPN-15", uid = 42002uL, rig = "ID-52", lastSeen = 2_000L),
            ),
            nowMs = 2_000L,
        )

        assertEquals("FT-5D", directory.resolve("bh4rpn-9")?.rig)
        assertEquals("FT-5D", directory.resolve("UNKNOWN", uid = 42001uL)?.rig)
        assertEquals("ID-52", directory.resolve("BH4RPN")?.rig)
        assertEquals("ID-52", directory.resolve("BH4RPN-1")?.rig)
        assertNull(directory.resolve("N0CALL"))
    }

    @Test fun expirationAndCapacityEvictionRemoveOldestUsers() {
        val directory = FmoUserDirectory(retentionMs = 10_000L, maximumCount = 2)
        directory.load(
            listOf(
                FmoDiscoveredUser(callsign = "BG1AAA", lastSeen = 1_000L),
                FmoDiscoveredUser(callsign = "BG2BBB", lastSeen = 5_000L),
                FmoDiscoveredUser(callsign = "BG3CCC", lastSeen = 9_000L),
            ),
            nowMs = 9_000L,
        )
        // Capacity = 2 -> BG1AAA evicted immediately.
        assertEquals(listOf("BG3CCC", "BG2BBB"), directory.snapshot().map { it.callsign })

        // At now = 16_000L, BG2BBB (age 11_000 > 10_000) expires; BG3CCC (age 7_000) stays.
        assertTrue(directory.pruneExpired(nowMs = 16_000L))
        assertEquals(listOf("BG3CCC"), directory.snapshot().map { it.callsign })
        assertFalse(directory.pruneExpired(nowMs = 16_000L))
    }
}
