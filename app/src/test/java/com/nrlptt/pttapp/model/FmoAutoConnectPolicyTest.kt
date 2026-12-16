package com.nrlptt.pttapp.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FmoAutoConnectPolicyTest {
    private fun server(
        id: String,
        uid: Long = 1001L,
        fingerprint: String = "fp_$id",
    ) = FmoServer(
        id = id,
        name = "Server $id",
        callsign = "BG1$id-5",
        host = "$id.example.com",
        port = 1883,
        uid = uid,
        fingerprint = fingerprint,
    )

    @Test
    fun prefersLastConnectedServerOverFirstConnectable() {
        val first = server("a")
        val last = server("b")
        val probes = mapOf(
            "a" to FmoServerProbeStatus("connectable"),
            "b" to FmoServerProbeStatus("unknown"),
        )

        val chosen = FmoAutoConnectPolicy.selectAutoConnectTarget(
            servers = listOf(first, last),
            current = FmoServer(),
            lastConnectedServerId = "b",
            probeStates = probes,
        )

        assertEquals("b", chosen?.id)
    }

    @Test
    fun reconnectsLastConnectedServerEvenWhenProbeMapAlreadyCachedOrEmpty() {
        val last = server("b")
        val chosen = FmoAutoConnectPolicy.selectAutoConnectTarget(
            servers = listOf(server("a"), last),
            current = server("a"),
            lastConnectedServerId = "b",
            probeStates = emptyMap(),
        )

        assertEquals("b", chosen?.id)
    }

    @Test
    fun skipsUntrustedLastConnectedServerAndFallsBackToConnectable() {
        val first = server("a")
        val last = server("b")
        val probes = mapOf(
            "a" to FmoServerProbeStatus("connectable"),
            "b" to FmoServerProbeStatus("untrusted", "cert mismatch"),
        )

        val chosen = FmoAutoConnectPolicy.selectAutoConnectTarget(
            servers = listOf(first, last),
            current = last,
            lastConnectedServerId = "b",
            probeStates = probes,
        )

        assertEquals("a", chosen?.id)
    }

    @Test
    fun skipsServersMissingUidOrFingerprint() {
        val invalidLast = server("b", uid = 0L, fingerprint = "")
        val validFallback = server("a")
        val probes = mapOf(
            "a" to FmoServerProbeStatus("connectable"),
            "b" to FmoServerProbeStatus("connectable"),
        )

        val chosen = FmoAutoConnectPolicy.selectAutoConnectTarget(
            servers = listOf(invalidLast, validFallback),
            current = invalidLast,
            lastConnectedServerId = "b",
            probeStates = probes,
        )

        assertEquals("a", chosen?.id)
    }

    @Test
    fun returnsNullWhenNoLastConnectedAndNoConnectableServerYet() {
        val probes = mapOf(
            "a" to FmoServerProbeStatus("probing"),
            "b" to FmoServerProbeStatus("unavailable"),
        )

        val chosen = FmoAutoConnectPolicy.selectAutoConnectTarget(
            servers = listOf(server("a"), server("b")),
            current = FmoServer(),
            lastConnectedServerId = "",
            probeStates = probes,
        )

        assertNull(chosen)
    }

    @Test
    fun displaySelectionPrefersLastConnectedOnHydrationAndCurrentDuringLiveSession() {
        val a = server("a")
        val b = server("b")

        val hydrated = FmoAutoConnectPolicy.selectDisplayServer(
            servers = listOf(a, b),
            current = FmoServer(),
            lastConnectedServerId = "b",
            preferCurrentOverLastConnected = false,
        )
        assertEquals("b", hydrated.id)

        val live = FmoAutoConnectPolicy.selectDisplayServer(
            servers = listOf(a, b),
            current = a,
            lastConnectedServerId = "b",
            preferCurrentOverLastConnected = true,
        )
        assertEquals("a", live.id)
    }
}
