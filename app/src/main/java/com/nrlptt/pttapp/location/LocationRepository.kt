package com.nrlptt.pttapp.location

import android.content.Context
import com.nrlptt.pttapp.database.NrlDatabase
import com.nrlptt.pttapp.database.PeerEntity
import com.nrlptt.pttapp.database.TrackPointEntity
import com.nrlptt.pttapp.model.LocationPeer
import com.nrlptt.pttapp.model.NetworkMode

class LocationRepository(private val database: NrlDatabase) {
    suspend fun loadPeers(): List<LocationPeer> = database.peers().all().map {
        val label = it.network.ifBlank { NetworkMode.NRL.name }
        val mode = runCatching { NetworkMode.valueOf(label) }.getOrDefault(NetworkMode.NRL)
        LocationPeer(
            id = it.id,
            callsign = it.callsign,
            latitude = it.latitude,
            longitude = it.longitude,
            network = mode,
            lastSeen = it.lastSeen,
            comment = it.comment,
            favorite = it.favorite,
            networkLabel = label,
        )
    }

    suspend fun savePeer(peer: LocationPeer) = database.peers().upsert(peer.toEntity())

    suspend fun savePeers(peers: List<LocationPeer>) {
        if (peers.isEmpty()) return
        database.peers().upsertAll(peers.map { it.toEntity() })
    }

    suspend fun pruneExpired(
        nowMs: Long = System.currentTimeMillis(),
        peerTtlMs: Long = DEFAULT_PEER_TTL_MS,
        maxNonFavoritePeers: Int = DEFAULT_MAX_NON_FAVORITE_PEERS,
        trackTtlMs: Long = DEFAULT_TRACK_TTL_MS,
    ) {
        database.peers().pruneExpired(nowMs - peerTtlMs)
        database.peers().pruneOverflow(maxNonFavoritePeers)
        database.trackPoints().pruneExpired(nowMs - trackTtlMs)
    }

    suspend fun loadTracks(): Map<String, List<TrackSample>> = database.trackPoints().all().groupBy(TrackPointEntity::peerId).mapValues { (_, points) ->
        points.sortedBy(TrackPointEntity::timestamp).map { TrackSample(it.latitude, it.longitude, it.timestamp) }
    }
    suspend fun appendTrack(peerId: String, sample: TrackSample, network: NetworkMode) = database.trackPoints().upsert(
        TrackPointEntity(peerId = peerId, timestamp = sample.timestamp, latitude = sample.latitude, longitude = sample.longitude, network = network.name),
    )
    suspend fun clearTrack(peerId: String) = database.trackPoints().clear(peerId)
    suspend fun clearAll() { database.trackPoints().clearAll(); database.peers().clear() }

    private fun LocationPeer.toEntity() = PeerEntity(
        id = id,
        network = networkLabel.ifBlank { network.name },
        callsign = callsign,
        latitude = latitude,
        longitude = longitude,
        lastSeen = lastSeen,
        comment = comment,
        favorite = favorite,
    )

    companion object {
        const val DEFAULT_PEER_TTL_MS: Long = 2L * 60 * 60 * 1000 // 2 hours for non-favorite APRS/peer entries
        const val DEFAULT_MAX_NON_FAVORITE_PEERS: Int = 500
        const val DEFAULT_TRACK_TTL_MS: Long = 24L * 60 * 60 * 1000 // 24 hours for track points
    }
}

class LocationSettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("location_settings", Context.MODE_PRIVATE)
    fun load() = LocationDisplaySettings(
        trackingEnabled = preferences.getBoolean("tracking", true), sharingEnabled = preferences.getBoolean("sharing", false),
        displayMinutes = preferences.getInt("displayMinutes", 30),
        maximumDistanceKm = if (preferences.contains("distance")) preferences.getFloat("distance", 0f).toDouble() else null,
        heatmapThreshold = preferences.getInt("heatmap", 100),
        mapType = runCatching { LocationMapType.valueOf(preferences.getString("mapType", "STANDARD")!!) }.getOrDefault(LocationMapType.STANDARD),
    )
    fun save(settings: LocationDisplaySettings) {
        preferences.edit().putBoolean("tracking", settings.trackingEnabled).putBoolean("sharing", settings.sharingEnabled)
            .putInt("displayMinutes", settings.displayMinutes).putInt("heatmap", settings.heatmapThreshold)
            .putString("mapType", settings.mapType.name).apply {
                if (settings.maximumDistanceKm == null) remove("distance") else putFloat("distance", settings.maximumDistanceKm.toFloat())
            }.apply()
    }

    fun loadNrlAprs() = com.nrlptt.pttapp.network.aprs.NrlAprsBeaconSettings(
        enabled = preferences.getBoolean("nrl_aprs_enabled", false), callsign = preferences.getString("nrl_aprs_callsign", "N0CALL")!!,
        ssid = preferences.getInt("nrl_aprs_ssid", 0), host = preferences.getString("nrl_aprs_host", "rotate.aprs2.net")!!,
        port = preferences.getInt("nrl_aprs_port", 14580), passcode = preferences.getString("nrl_aprs_passcode", "-1")!!,
        symbol = preferences.getString("nrl_aprs_symbol", "/>")!!, comment = preferences.getString("nrl_aprs_comment", "")!!,
        intervalSeconds = preferences.getInt("nrl_aprs_interval", 600),
        latitude = if (preferences.contains("nrl_aprs_lat")) preferences.getFloat("nrl_aprs_lat", 0f).toDouble() else null,
        longitude = if (preferences.contains("nrl_aprs_lon")) preferences.getFloat("nrl_aprs_lon", 0f).toDouble() else null,
    )
    fun saveNrlAprs(settings: com.nrlptt.pttapp.network.aprs.NrlAprsBeaconSettings) {
        preferences.edit().putBoolean("nrl_aprs_enabled", settings.enabled).putString("nrl_aprs_callsign", settings.callsign)
            .putInt("nrl_aprs_ssid", settings.ssid).putString("nrl_aprs_host", settings.host).putInt("nrl_aprs_port", settings.port)
            .putString("nrl_aprs_passcode", settings.passcode).putString("nrl_aprs_symbol", settings.symbol)
            .putString("nrl_aprs_comment", settings.comment).putInt("nrl_aprs_interval", settings.intervalSeconds).apply {
                if (settings.latitude == null) remove("nrl_aprs_lat") else putFloat("nrl_aprs_lat", settings.latitude!!.toFloat())
                if (settings.longitude == null) remove("nrl_aprs_lon") else putFloat("nrl_aprs_lon", settings.longitude!!.toFloat())
            }.apply()
    }
}
