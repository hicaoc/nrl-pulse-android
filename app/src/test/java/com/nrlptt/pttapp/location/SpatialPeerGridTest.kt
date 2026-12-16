package com.nrlptt.pttapp.location

import com.nrlptt.pttapp.model.LocationPeer
import com.nrlptt.pttapp.model.NetworkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialPeerGridTest {
    @Test fun queryReturnsOnlyPeersInsideViewportOutOfThousands() {
        val peers = buildList {
            // 3000 peers spread across Europe/US outside Nanjing viewport
            repeat(3000) { idx ->
                add(
                    LocationPeer(
                        id = "APRS:FAR$idx",
                        callsign = "FAR$idx",
                        latitude = 40.0 + (idx % 100) * 0.1,
                        longitude = -100.0 + (idx / 100) * 0.5,
                        network = NetworkMode.NRL,
                        networkLabel = "APRS",
                    ),
                )
            }
            // 5 peers inside Nanjing viewport (31.5..32.5, 118.2..119.2)
            repeat(5) { idx ->
                add(
                    LocationPeer(
                        id = "FMO:BG4NJ$idx",
                        callsign = "BG4NJ$idx",
                        latitude = 32.0 + idx * 0.05,
                        longitude = 118.7 + idx * 0.05,
                        network = NetworkMode.FMO,
                        networkLabel = "FMO",
                    ),
                )
            }
        }

        val grid = SpatialPeerGrid(peers)
        val nanjing = GeoViewport(north = 32.5, south = 31.5, east = 119.2, west = 118.2)
        val visible = grid.query(nanjing)

        assertEquals(5, visible.size)
        assertTrue(visible.all { it.callsign.startsWith("BG4NJ") })
    }

    @Test fun clusterInViewportAggregatesOnlyVisiblePeers() {
        val peers = listOf(
            LocationPeer("self", "SELF", 32.06, 118.79, NetworkMode.NRL),
            LocationPeer("FMO:A1", "A1", 32.05, 118.75, NetworkMode.FMO, networkLabel = "FMO"),
            LocationPeer("FMO:A2", "A2", 32.07, 118.77, NetworkMode.FMO, networkLabel = "FMO"),
            LocationPeer("APRS:B1", "B1", 32.06, 118.76, NetworkMode.NRL, networkLabel = "APRS"),
            LocationPeer("APRS:OUTSIDE", "OUTSIDE", 51.5, -0.12, NetworkMode.NRL, networkLabel = "APRS"),
        )
        val grid = SpatialPeerGrid(peers)
        val nanjing = GeoViewport(north = 33.0, south = 31.0, east = 120.0, west = 117.0)
        val clusters = grid.clusterInViewport(nanjing, clusterCellDegrees = 1.0)

        assertEquals(1, clusters.size)
        assertEquals(3, clusters.single().count)
    }

    @Test fun antimeridianWrapViewportMatchesBothSides() {
        val peers = listOf(
            LocationPeer("APRS:EAST", "EAST", 10.0, 179.5, NetworkMode.NRL, networkLabel = "APRS"),
            LocationPeer("APRS:WEST", "WEST", 10.0, -179.5, NetworkMode.NRL, networkLabel = "APRS"),
            LocationPeer("APRS:MID", "MID", 10.0, 0.0, NetworkMode.NRL, networkLabel = "APRS"),
        )
        val grid = SpatialPeerGrid(peers)
        val acrossDateLine = GeoViewport(north = 15.0, south = 5.0, east = -178.0, west = 178.0)
        val visible = grid.query(acrossDateLine).map { it.callsign }.toSet()

        assertEquals(setOf("EAST", "WEST"), visible)
    }
}
