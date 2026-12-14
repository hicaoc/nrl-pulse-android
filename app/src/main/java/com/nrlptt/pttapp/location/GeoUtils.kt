package com.nrlptt.pttapp.location

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoCoordinate(val latitude: Double, val longitude: Double)
object CoordinateTransformer {
    fun wgs84ToGcj02(coordinate: GeoCoordinate): GeoCoordinate {
        if (!insideChina(coordinate)) return coordinate
        val lat = transformLatitude(coordinate.longitude - 105, coordinate.latitude - 35)
        val lon = transformLongitude(coordinate.longitude - 105, coordinate.latitude - 35)
        val radLat = coordinate.latitude / 180 * Math.PI
        var magic = sin(radLat)
        magic = 1 - 0.00669342162296594323 * magic * magic
        val sqrtMagic = sqrt(magic)
        val dLat = lat * 180 / ((6378245.0 * (1 - 0.00669342162296594323)) / (magic * sqrtMagic) * Math.PI)
        val dLon = lon * 180 / (6378245.0 / sqrtMagic * cos(radLat) * Math.PI)
        return GeoCoordinate(coordinate.latitude + dLat, coordinate.longitude + dLon)
    }
    fun gcj02ToWgs84(coordinate: GeoCoordinate): GeoCoordinate {
        val transformed = wgs84ToGcj02(coordinate)
        return GeoCoordinate(coordinate.latitude * 2 - transformed.latitude, coordinate.longitude * 2 - transformed.longitude)
    }
    fun insideChina(coordinate: GeoCoordinate) = coordinate.longitude in 72.004..137.8347 && coordinate.latitude in 0.8293..55.8271
    private fun transformLatitude(x: Double, y: Double): Double {
        var result = -100 + 2 * x + 3 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(kotlin.math.abs(x))
        result += (20 * sin(6 * x * Math.PI) + 20 * sin(2 * x * Math.PI)) * 2 / 3
        result += (20 * sin(y * Math.PI) + 40 * sin(y / 3 * Math.PI)) * 2 / 3
        result += (160 * sin(y / 12 * Math.PI) + 320 * sin(y * Math.PI / 30)) * 2 / 3
        return result
    }
    private fun transformLongitude(x: Double, y: Double): Double {
        var result = 300 + x + 2 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(kotlin.math.abs(x))
        result += (20 * sin(6 * x * Math.PI) + 20 * sin(2 * x * Math.PI)) * 2 / 3
        result += (20 * sin(x * Math.PI) + 40 * sin(x / 3 * Math.PI)) * 2 / 3
        result += (150 * sin(x / 12 * Math.PI) + 300 * sin(x / 30 * Math.PI)) * 2 / 3
        return result
    }
}

object GeoMath {
    fun distanceKm(a: GeoCoordinate, b: GeoCoordinate): Double {
        val p1 = Math.toRadians(a.latitude); val p2 = Math.toRadians(b.latitude)
        val dp = Math.toRadians(b.latitude - a.latitude); val dl = Math.toRadians(b.longitude - a.longitude)
        val value = (sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)).coerceIn(0.0, 1.0)
        return 6371.0088 * 2 * atan2(sqrt(value), sqrt(1 - value))
    }
    fun bearingDegrees(a: GeoCoordinate, b: GeoCoordinate): Double {
        val p1 = Math.toRadians(a.latitude); val p2 = Math.toRadians(b.latitude); val dl = Math.toRadians(b.longitude - a.longitude)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }
}
