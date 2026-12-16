package com.nrlptt.pttapp.network.aprs

import com.nrlptt.pttapp.protocol.AprsDeviceKind
import com.nrlptt.pttapp.protocol.AprsMessage
import com.nrlptt.pttapp.protocol.AprsMessageKind
import com.nrlptt.pttapp.protocol.AprsNetwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AprsDeviceLocationStoreTest {
    @Test fun keepsOneLatestPositionPerNetworkAndCallsign() {
        val store = AprsDeviceLocationStore()
        store.update(message("ba4rn-10", latitude = "3201.86N"), 100)
        store.update(message("BA4RN-10", latitude = "3202.86N"), 200)
        store.update(message("BA4RN-10", "APFMO4", "3301.86N"), 300)
        assertEquals(2, store.snapshot().size)
        val nrl = store.snapshot().first { it.network == AprsNetwork.NRL }
        assertEquals("BA4RN-10", nrl.callsign)
        assertEquals(100, nrl.firstSeen)
        assertEquals(200, nrl.lastSeen)
        assertEquals(32 + 2.86 / 60, nrl.latitude, 1e-7)
    }
    @Test fun statusUpdatesExistingButNotUnknown() {
        val store = AprsDeviceLocationStore()
        store.update(message("BA4RN-10"), 10)
        store.update(status("BA4RN-10", "在线:267"), 20)
        store.update(status("UNKNOWN", "无位置"), 30)
        assertEquals(1, store.snapshot().size)
        assertEquals("在线:267", store.snapshot().single().detail)
    }
    @Test fun evictsOnlyWhenNewDeviceExceedsCapacityAndProductionKeeps500() {
        val store = AprsDeviceLocationStore(3)
        listOf("A", "B", "C").forEachIndexed { index, call -> store.update(message(call), index + 1L) }
        store.update(message("A"), 10); store.update(message("A"), 11)
        store.update(message("D"), 12)
        assertEquals(setOf("A", "C", "D"), store.snapshot().map { it.callsign }.toSet())
        val production = AprsDeviceLocationStore()
        repeat(500) { production.update(message("CALL$it"), it.toLong()) }
        production.update(message("NEW"), 501)
        assertEquals(500, production.snapshot().size)
        assertNull(production.snapshot().firstOrNull { it.callsign == "CALL0" })
        assertTrue(production.snapshot().any { it.callsign == "CALL1" })
    }
    @Test fun maintenanceRemovesExpiredAndFreshnessThresholds() {
        val store = AprsDeviceLocationStore(10, maximumAgeMs = 600_000)
        store.update(message("A"), 0); store.update(message("B"), 0)
        store.update(message("A"), 600_000)
        store.update(message("C"), 661_000)
        assertEquals(setOf("A", "C"), store.snapshot().map { it.callsign }.toSet())
        assertEquals(AprsFreshness.ONLINE, aprsFreshness(0, 15 * 60_000))
        assertEquals(AprsFreshness.RECENT, aprsFreshness(0, 15 * 60_000 + 1))
        assertEquals(AprsFreshness.OFFLINE, aprsFreshness(0, 30 * 60_000 + 1))
    }
    @Test fun searchNetworkAndOrdinaryAprsIndependentCapacity() {
        val devices = listOf(
            AprsDeviceLocation.from(message("BA4RN-10"), 20),
            AprsDeviceLocation.from(message("BG9FMO-7", "APFMO4"), 10),
            AprsDeviceLocation.from(message("N0CALL-9", "APRS"), 15),
        )
        assertEquals(listOf("BA4RN-10"), AprsDeviceLocation.filtered(devices, " a4rn ", AprsDeviceFilter.ALL).map { it.callsign })
        assertEquals(listOf("BG9FMO-7"), AprsDeviceLocation.filtered(devices, "", AprsDeviceFilter.FMO).map { it.callsign })
        val store = AprsDeviceLocationStore(2, 2)
        store.update(message("BA4RN-10"), 1); store.update(message("BG9FMO-7", "APFMO4"), 2)
        store.update(message("APRS1", "APRS"), 10); store.update(message("APRS2", "APRS"), 20); store.update(message("APRS3", "APRS"), 30)
        assertEquals(setOf("BA4RN-10", "BG9FMO-7", "APRS2", "APRS3"), store.snapshot().map { it.callsign }.toSet())
    }
    @Test fun greatCircleDistanceAndOptionalOrigin() {
        assertFalse(AprsDistanceFilter(AprsCoordinate(0.0, 0.0), 111.0).allows(0.0, 1.0))
        assertTrue(AprsDistanceFilter(AprsCoordinate(0.0, 0.0), 112.0).allows(0.0, 1.0))
        assertTrue(AprsDistanceFilter(null, 1.0).allows(0.0, 180.0))
        assertTrue(AprsDistanceFilter(AprsCoordinate(0.0, 0.0), null).allows(0.0, 180.0))
    }

    @Test fun perNetworkIndependentLimitsPreventOneNetworkFromEvictingAnother() {
        val store = AprsDeviceLocationStore(capacity = 3, aprsCapacity = 3, perNetworkIndependent = true)
        repeat(4) { store.update(message("NRL$it", "NRLSRV"), it.toLong() + 1) }
        repeat(4) { store.update(message("FMO$it", "APFMO4"), it.toLong() + 10) }
        repeat(4) { store.update(message("APRS$it", "APRS"), it.toLong() + 20) }

        val snap = store.snapshot()
        assertEquals(3, snap.count { it.network == AprsNetwork.NRL })
        assertEquals(3, snap.count { it.network == AprsNetwork.FMO })
        assertEquals(3, snap.count { it.network == AprsNetwork.APRS })
        assertEquals(9, snap.size)

        store.updateCapacity(100)
        assertEquals(9, store.snapshot().size)
    }
    private fun message(callsign: String, destination: String = "NRLSRV", latitude: String = "3201.86N") = AprsMessage(
        AprsMessageKind.POSITION, network = if (destination.startsWith("NRL")) AprsNetwork.NRL else if (destination.startsWith("APFMO")) AprsNetwork.FMO else AprsNetwork.APRS,
        deviceKind = if (destination.startsWith("NRL")) AprsDeviceKind.NRL_SERVER else if (destination.startsWith("APFMO")) AprsDeviceKind.FMO_CLIENT else AprsDeviceKind.APRS_STATION,
        callsign = callsign, destination = destination, raw = "raw", latitudeText = latitude, longitudeText = "11830.36E", uid = 447u, comment = "NRL云互联服务器",
    )
    private fun status(callsign: String, text: String) = AprsMessage(AprsMessageKind.STATUS, AprsNetwork.NRL, AprsDeviceKind.NRL_SERVER,
        callsign = callsign, destination = "NRLSRV", raw = "raw", statusText = text)
}
