package com.nrlptt.pttapp.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationModelsTest {
    @Test fun wgs84Gcj02InsideAndOutsideChina() {
        val outside = GeoCoordinate(51.5074, -0.1278)
        assertEquals(outside, CoordinateTransformer.wgs84ToGcj02(outside))
        val beijing = GeoCoordinate(39.9042, 116.4074)
        val transformed = CoordinateTransformer.wgs84ToGcj02(beijing)
        assertTrue(transformed != beijing)
        val restored = CoordinateTransformer.gcj02ToWgs84(transformed)
        assertEquals(beijing.latitude, restored.latitude, 0.00001)
        assertEquals(beijing.longitude, restored.longitude, 0.00001)
    }
    @Test fun distanceBearingAndTrackBufferCapacityFreshness() {
        val a = GeoCoordinate(0.0, 0.0); val b = GeoCoordinate(0.0, 1.0)
        assertEquals(111.195, GeoMath.distanceKm(a, b), 0.01)
        assertEquals(90.0, GeoMath.bearingDegrees(a, b), 0.001)
        val buffer = TrackBuffer(3)
        repeat(5) { buffer.append(TrackSample(0.0, it.toDouble(), it * 60_000L)) }
        assertEquals(listOf(2L, 3L, 4L), buffer.snapshot().map { it.timestamp / 60000 })
        assertEquals(2, buffer.snapshot(1, 240_000).size)
        assertEquals(3, buffer.snapshot(0, 240_000).size)
    }
    @Test fun playbackPlayPauseStopSeekAndSpeed() {
        val samples = (0..10).map { TrackSample(it.toDouble(), 0.0, it * 1000L) }
        val controller = TrackPlaybackController(samples)
        controller.play(); controller.setSpeed(2)
        assertEquals(2.0, controller.tick(1000)!!.latitude, 0.0)
        controller.pause()
        assertEquals(2.0, controller.tick(1000)!!.latitude, 0.0)
        controller.seek(0.5)
        assertEquals(5.0, controller.currentSample()!!.latitude, 0.0)
        controller.stop()
        assertEquals(TrackPlaybackState.STOPPED, controller.state)
        assertEquals(0.0, controller.positionMs, 0.0)
        controller.setSpeed(4)
        assertTrue(runCatching { controller.setSpeed(3) }.isFailure)
    }
    @Test fun annotationsDeduplicateFilterDistanceAndHeatmapThreshold() {
        val items = listOf(
            LocationAnnotation("1", "N0CALL", "NRL", GeoCoordinate(0.0, 0.0), 100, true),
            LocationAnnotation("2", "n0call", "NRL", GeoCoordinate(0.0, 1.0), 200, true),
            LocationAnnotation("3", "FMO1", "FMO", GeoCoordinate(0.0, 2.0), 300),
        )
        val filtered = LocationAnnotationReducer.filter(items, network = "NRL", favoritesOnly = true,
            origin = GeoCoordinate(0.0, 0.0), maximumDistanceKm = 112.0, now = 1000)
        assertEquals(1, filtered.size)
        assertEquals(200, filtered.single().lastSeen)
        assertFalse(LocationAnnotationReducer.shouldUseHeatmap(99, 100))
        assertTrue(LocationAnnotationReducer.shouldUseHeatmap(100, 100))
        assertEquals(188, AprsSymbolCatalog.entries.size)
    }
}
