package com.nrlptt.pttapp.location

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object AprsPacket {
    fun position(callsign: String, latitude: Double, longitude: Double, comment: String = ""): String {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
        val lat = coordinate(latitude, true)
        val lon = coordinate(longitude, false)
        return "$callsign>APNRL,TCPIP*:=$lat/$lon>$comment"
    }

    private fun coordinate(value: Double, latitude: Boolean): String {
        val hemisphere = when {
            latitude && value >= 0 -> "N"
            latitude -> "S"
            value >= 0 -> "E"
            else -> "W"
        }
        val absolute = abs(value)
        var degrees = absolute.toInt()
        var minutes = ((absolute - degrees) * 6000).roundToInt()
        if (minutes >= 6000) { degrees++; minutes = 0 }
        val degreeWidth = if (latitude) 2 else 3
        return String.format(Locale.US, "%0${degreeWidth}d%02d.%02d%s", degrees, minutes / 100, minutes % 100, hemisphere)
    }
}
