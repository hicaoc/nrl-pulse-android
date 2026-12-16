package com.nrlptt.pttapp.location

import com.nrlptt.pttapp.model.LocationPeer
import kotlin.math.floor

data class GeoViewport(
    val north: Double,
    val south: Double,
    val east: Double,
    val west: Double,
) {
    val isValid: Boolean
        get() = north.isFinite() && south.isFinite() && east.isFinite() && west.isFinite() && north >= south

    fun padded(fraction: Double = 0.2): GeoViewport {
        val latSpan = (north - south).coerceAtLeast(0.01)
        val lonSpan = if (east >= west) (east - west).coerceAtLeast(0.01) else (360.0 - (west - east)).coerceAtLeast(0.01)
        val latPad = latSpan * fraction
        val lonPad = lonSpan * fraction
        val pNorth = (north + latPad).coerceAtMost(90.0)
        val pSouth = (south - latPad).coerceAtLeast(-90.0)
        if (lonSpan + lonPad * 2 >= 360.0) {
            return GeoViewport(pNorth, pSouth, 180.0, -180.0)
        }
        val pEast = wrapLongitude(east + lonPad)
        val pWest = wrapLongitude(west - lonPad)
        return GeoViewport(pNorth, pSouth, pEast, pWest)
    }

    fun contains(lat: Double, lon: Double): Boolean {
        if (lat < south || lat > north) return false
        return if (east >= west) {
            lon in west..east
        } else {
            lon >= west || lon <= east
        }
    }

    private fun wrapLongitude(lon: Double): Double {
        var v = lon
        while (v > 180.0) v -= 360.0
        while (v < -180.0) v += 360.0
        return v
    }
}

data class PeerCluster(
    val latitude: Double,
    val longitude: Double,
    val count: Int,
)

/**
 * Lightweight 2D spatial grid index for APRS/FMO/NRL peers so map rendering
 * queries and clusters only the devices intersecting the current viewport.
 */
class SpatialPeerGrid(
    val allPeers: List<LocationPeer>,
    private val cellDegrees: Double = 1.0,
) {
    private val cells = HashMap<Long, MutableList<LocationPeer>>()

    init {
        for (peer in allPeers) {
            if (!peer.latitude.isFinite() || !peer.longitude.isFinite()) continue
            val key = cellKey(peer.latitude, peer.longitude)
            cells.getOrPut(key) { ArrayList(4) }.add(peer)
        }
    }

    fun query(viewport: GeoViewport?): List<LocationPeer> {
        if (viewport == null || !viewport.isValid || allPeers.isEmpty()) return allPeers
        val minLatCell = floor(viewport.south / cellDegrees).toInt()
        val maxLatCell = floor(viewport.north / cellDegrees).toInt()
        val lonRanges = if (viewport.east >= viewport.west) {
            listOf(floor(viewport.west / cellDegrees).toInt()..floor(viewport.east / cellDegrees).toInt())
        } else {
            listOf(
                floor(viewport.west / cellDegrees).toInt()..floor(180.0 / cellDegrees).toInt(),
                floor(-180.0 / cellDegrees).toInt()..floor(viewport.east / cellDegrees).toInt(),
            )
        }
        val totalCells = (maxLatCell - minLatCell + 1L) * lonRanges.sumOf { (it.last - it.first + 1L).coerceAtLeast(0L) }
        // If zoomed out to nearly the whole globe, scanning existing occupied cells is faster than enumerating empty cells.
        if (totalCells > cells.size * 2L && cells.size > 0) {
            val out = ArrayList<LocationPeer>()
            for (bucket in cells.values) {
                for (peer in bucket) {
                    if (viewport.contains(peer.latitude, peer.longitude)) out += peer
                }
            }
            return out
        }

        val out = ArrayList<LocationPeer>()
        for (latCell in minLatCell..maxLatCell) {
            for (range in lonRanges) {
                for (lonCell in range) {
                    val bucket = cells[packKey(latCell, lonCell)] ?: continue
                    for (peer in bucket) {
                        if (viewport.contains(peer.latitude, peer.longitude)) out += peer
                    }
                }
            }
        }
        return out
    }

    fun clusterInViewport(viewport: GeoViewport?, clusterCellDegrees: Double): List<PeerCluster> {
        val candidates = query(viewport)
        if (candidates.isEmpty()) return emptyList()
        val buckets = HashMap<Long, DoubleArray>()
        for (peer in candidates) {
            if (peer.id == "self") continue
            val latCell = floor(peer.latitude / clusterCellDegrees).toInt()
            val lonCell = floor(peer.longitude / clusterCellDegrees).toInt()
            val key = packKey(latCell, lonCell)
            val acc = buckets.getOrPut(key) { DoubleArray(3) }
            acc[0] += peer.latitude
            acc[1] += peer.longitude
            acc[2] += 1.0
        }
        return buckets.values.map { acc ->
            val count = acc[2].toInt()
            PeerCluster(
                latitude = acc[0] / count,
                longitude = acc[1] / count,
                count = count,
            )
        }
    }

    private fun cellKey(lat: Double, lon: Double): Long =
        packKey(floor(lat / cellDegrees).toInt(), floor(lon / cellDegrees).toInt())

    private fun packKey(latCell: Int, lonCell: Int): Long =
        (latCell.toLong() shl 32) or (lonCell.toLong() and 0xffffffffL)
}
