package com.nrlptt.pttapp.location

data class TrackSample(val latitude: Double, val longitude: Double, val timestamp: Long, val speedMps: Float? = null)
class TrackBuffer(private val capacity: Int = 5000) {
    private val samples = ArrayDeque<TrackSample>()
    @Synchronized fun append(sample: TrackSample) {
        if (samples.lastOrNull() == sample) return
        samples += sample
        while (samples.size > capacity) samples.removeFirst()
    }
    @Synchronized fun clear() { samples.clear() }
    @Synchronized fun snapshot() = samples.toList()
    fun snapshot(displayMinutes: Int, now: Long) = snapshot().filter { displayMinutes == 0 || now - it.timestamp <= displayMinutes * 60_000L }
}

enum class TrackPlaybackState { STOPPED, PLAYING, PAUSED }
class TrackPlaybackController(private val samples: List<TrackSample>) {
    var state = TrackPlaybackState.STOPPED; private set
    var speed = 1; private set
    var positionMs = 0.0; private set
    val durationMs = if (samples.size > 1) (samples.last().timestamp - samples.first().timestamp).coerceAtLeast(0) else 0
    fun play() { if (samples.isNotEmpty()) state = TrackPlaybackState.PLAYING }
    fun pause() { if (state == TrackPlaybackState.PLAYING) state = TrackPlaybackState.PAUSED }
    fun stop() { state = TrackPlaybackState.STOPPED; positionMs = 0.0 }
    fun setSpeed(value: Int) { require(value in listOf(1, 2, 4)); speed = value }
    fun seek(fraction: Double) { positionMs = durationMs * fraction.coerceIn(0.0, 1.0) }
    fun tick(elapsedMs: Long): TrackSample? {
        if (state != TrackPlaybackState.PLAYING) return currentSample()
        positionMs = (positionMs + elapsedMs * speed).coerceAtMost(durationMs.toDouble())
        if (positionMs >= durationMs) state = TrackPlaybackState.PAUSED
        return currentSample()
    }
    fun currentSample(): TrackSample? {
        if (samples.isEmpty()) return null
        if (samples.size == 1 || durationMs == 0L) return samples.last()
        val target = samples.first().timestamp + positionMs.toLong()
        return samples.lastOrNull { it.timestamp <= target } ?: samples.first()
    }
}

data class LocationDisplaySettings(
    val trackingEnabled: Boolean = true,
    val sharingEnabled: Boolean = false,
    val displayMinutes: Int = 30,
    val maximumDistanceKm: Double? = DEFAULT_MAX_DISTANCE_KM,
    val maxDevicesPerType: Int = DEFAULT_MAX_DEVICES_PER_TYPE,
    val heatmapThreshold: Int = 100,
    val mapType: LocationMapType = LocationMapType.STANDARD,
) {
    companion object {
        const val DEFAULT_MAX_DISTANCE_KM: Double = 5000.0
        const val DEFAULT_MAX_DEVICES_PER_TYPE: Int = 2000
        const val MIN_DEVICES_PER_TYPE: Int = 100
        const val MAX_DEVICES_PER_TYPE: Int = 10_000
    }
}
enum class LocationMapType { STANDARD, TERRAIN, SATELLITE }

data class LocationAnnotation(
    val id: String,
    val callsign: String,
    val network: String,
    val coordinate: GeoCoordinate,
    val lastSeen: Long,
    val favorite: Boolean = false,
    val rawPacket: String = "",
    val deviceType: String = "",
    val symbol: String = "",
    val rssi: Double? = null,
    val snr: Double? = null,
)
object LocationAnnotationReducer {
    fun filter(annotations: List<LocationAnnotation>, query: String = "", network: String? = null,
        favoritesOnly: Boolean = false, origin: GeoCoordinate? = null, maximumDistanceKm: Double? = null, now: Long): List<LocationAnnotation> {
        val newest = linkedMapOf<String, LocationAnnotation>()
        annotations.sortedBy { it.lastSeen }.forEach { newest["${it.network}:${it.callsign.uppercase()}"] = it }
        return newest.values.filter {
            (network == null || it.network.equals(network, true)) && (!favoritesOnly || it.favorite) &&
                (query.isBlank() || it.callsign.contains(query.trim(), true)) &&
                (origin == null || maximumDistanceKm == null || GeoMath.distanceKm(origin, it.coordinate) <= maximumDistanceKm) &&
                now - it.lastSeen <= 6 * 60 * 60 * 1000
        }.sortedByDescending(LocationAnnotation::lastSeen)
    }
    fun shouldUseHeatmap(count: Int, threshold: Int) = count >= threshold
}

object AprsSymbolCatalog {
    private val named = mapOf("/>" to "Car", "/-" to "House", "/#" to "Digipeater", "/r" to "Repeater", "/b" to "BBS", "/k" to "School", "/y" to "Yacht", "/[" to "Jogger", "/s" to "Ship", "/a" to "Ambulance", "/u" to "Truck", "/j" to "Jeep", "/x" to "Helicopter", "/^" to "Aircraft")
    fun description(symbol: String): String = named[symbol] ?: if (symbol.length == 2 && symbol[0] in listOf('/', '\\') && symbol[1].code in 33..126) "APRS ${symbol[0]}${symbol[1]}" else "APRS station"
    val entries: List<String> = listOf('/', '\\').flatMap { table -> (33..126).map { table.toString() + it.toChar() } }
}
