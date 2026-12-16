package com.nrlptt.pttapp.location

import android.content.Context
import com.nrlptt.pttapp.database.NrlDatabase
import com.nrlptt.pttapp.database.PeerEntity
import com.nrlptt.pttapp.database.TrackPointEntity
import com.nrlptt.pttapp.model.LocationPeer
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.network.fmo.FmoDiscoveredUser
import com.nrlptt.pttapp.network.fmo.FmoUserDirectory

data class UnifiedPeerSnapshot(
    val mapPeers: List<LocationPeer>,
    val fmoUsers: List<FmoDiscoveredUser>,
)

class LocationRepository(private val database: NrlDatabase) {
    /**
     * Loads all persisted APRS/NRL/FMO devices from the unified Room `peers` table in one pass:
     * - entries with valid coordinates populate the APRS map (`mapPeers`)
     * - entries in the `FMO` network also hydrate `FmoUserDirectory` (`fmoUsers`) for instant QSO peer lookup.
     */
    suspend fun loadUnified(): UnifiedPeerSnapshot {
        val entities = database.peers().all()
        val mapPeers = ArrayList<LocationPeer>(entities.size)
        val fmoUsers = ArrayList<FmoDiscoveredUser>()
        for (entity in entities) {
            if (entity.hasLocation && entity.latitude.isFinite() && entity.longitude.isFinite() &&
                entity.latitude in -90.0..90.0 && entity.longitude in -180.0..180.0
            ) {
                mapPeers += entity.toLocationPeer()
            }
            if (entity.network.equals("FMO", ignoreCase = true) && entity.id != "self" && entity.callsign.isNotBlank()) {
                fmoUsers += entity.toFmoUser()
            }
        }
        return UnifiedPeerSnapshot(mapPeers = mapPeers, fmoUsers = fmoUsers)
    }

    suspend fun loadPeers(): List<LocationPeer> = loadUnified().mapPeers

    suspend fun loadFmoUsers(): List<FmoDiscoveredUser> =
        database.peers().byNetwork("FMO")
            .filter { it.id != "self" && it.callsign.isNotBlank() }
            .map { it.toFmoUser() }

    suspend fun savePeer(peer: LocationPeer, fmoResolver: (String) -> FmoDiscoveredUser? = { null }) =
        database.peers().upsert(peer.toEntity(fmoResolver))

    suspend fun savePeers(peers: List<LocationPeer>, fmoResolver: (String) -> FmoDiscoveredUser? = { null }) {
        if (peers.isEmpty()) return
        database.peers().upsertAll(peers.map { it.toEntity(fmoResolver) })
    }

    /**
     * Saves FMO users into the shared `peers` table using the same `"FMO:<CALLSIGN>"` key
     * as APRS map peers so FMO devices and APRS map devices share a single storage record.
     */
    suspend fun saveFmoUsers(users: List<FmoDiscoveredUser>, favoriteIds: Set<String> = emptySet()) {
        if (users.isEmpty()) return
        val entities = users.mapNotNull { user ->
            val callsign = user.key
            if (callsign.isEmpty()) return@mapNotNull null
            val id = "FMO:$callsign"
            val hasLoc = user.latitude != null && user.longitude != null &&
                user.latitude!!.isFinite() && user.longitude!!.isFinite() &&
                user.latitude!! in -90.0..90.0 && user.longitude!! in -180.0..180.0
            PeerEntity(
                id = id,
                network = "FMO",
                callsign = callsign,
                latitude = if (hasLoc) user.latitude!! else 0.0,
                longitude = if (hasLoc) user.longitude!! else 0.0,
                lastSeen = user.lastSeen,
                comment = user.comment.ifBlank { user.deviceSummary },
                favorite = id in favoriteIds,
                hasLocation = hasLoc,
                uid = user.uid?.toLong() ?: 0L,
                name = user.name,
                country = user.country,
                subtype = user.subtype,
                rig = user.rig,
                antenna = user.antenna,
                frequencyMHz = user.frequencyMHz,
                height = user.height,
                statusText = user.statusText,
                deviceKind = "FMO_CLIENT",
            )
        }
        if (entities.isNotEmpty()) database.peers().upsertAll(entities)
    }

    suspend fun pruneExpired(
        nowMs: Long = System.currentTimeMillis(),
        peerTtlMs: Long = DEFAULT_PEER_TTL_MS,
        fmoTtlMs: Long = FmoUserDirectory.DEFAULT_RETENTION_MS,
        maxPerNetwork: Int = LocationDisplaySettings.DEFAULT_MAX_DEVICES_PER_TYPE,
        trackTtlMs: Long = DEFAULT_TRACK_TTL_MS,
    ) {
        val safeCap = maxPerNetwork.coerceIn(
            LocationDisplaySettings.MIN_DEVICES_PER_TYPE,
            LocationDisplaySettings.MAX_DEVICES_PER_TYPE,
        )
        database.peers().pruneExpiredForNetwork("APRS", nowMs - peerTtlMs)
        database.peers().pruneExpiredForNetwork("NRL", nowMs - peerTtlMs)
        database.peers().pruneExpiredForNetwork("FMO", nowMs - fmoTtlMs)
        database.peers().pruneOverflowForNetwork("APRS", safeCap)
        database.peers().pruneOverflowForNetwork("NRL", safeCap)
        database.peers().pruneOverflowForNetwork("FMO", safeCap)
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

    private fun PeerEntity.toLocationPeer(): LocationPeer {
        val label = network.ifBlank { NetworkMode.NRL.name }
        val mode = runCatching { NetworkMode.valueOf(label) }.getOrDefault(NetworkMode.NRL)
        return LocationPeer(
            id = id,
            callsign = callsign,
            latitude = latitude,
            longitude = longitude,
            network = mode,
            lastSeen = lastSeen,
            comment = comment.ifBlank {
                listOfNotNull(
                    rig.takeIf { it.isNotBlank() },
                    antenna.takeIf { it.isNotBlank() }?.let { "天线 $it" },
                    statusText.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
            },
            favorite = favorite,
            networkLabel = label,
            deviceKind = deviceKind,
            symbol = symbol,
        )
    }

    private fun PeerEntity.toFmoUser() = FmoDiscoveredUser(
        callsign = callsign,
        uid = uid.takeIf { it > 0L }?.toULong(),
        name = name,
        country = country,
        subtype = subtype,
        rig = rig,
        antenna = antenna,
        frequencyMHz = frequencyMHz,
        height = height,
        latitude = if (hasLocation) latitude else null,
        longitude = if (hasLocation) longitude else null,
        statusText = statusText,
        comment = comment,
        lastSeen = lastSeen,
    )

    private fun LocationPeer.toEntity(fmoResolver: (String) -> FmoDiscoveredUser?): PeerEntity {
        val label = networkLabel.ifBlank { network.name }
        val fmo = if (label.equals("FMO", ignoreCase = true) && id != "self") fmoResolver(callsign) else null
        return PeerEntity(
            id = id,
            network = label,
            callsign = callsign,
            latitude = latitude,
            longitude = longitude,
            lastSeen = lastSeen,
            comment = comment.ifBlank { fmo?.comment.orEmpty() },
            favorite = favorite,
            hasLocation = true,
            uid = fmo?.uid?.toLong() ?: 0L,
            name = fmo?.name.orEmpty(),
            country = fmo?.country.orEmpty(),
            subtype = fmo?.subtype.orEmpty(),
            rig = fmo?.rig.orEmpty(),
            antenna = fmo?.antenna.orEmpty(),
            frequencyMHz = fmo?.frequencyMHz,
            height = fmo?.height,
            statusText = fmo?.statusText.orEmpty(),
            deviceKind = deviceKind.ifBlank { if (fmo != null) "FMO_CLIENT" else "" },
            symbol = symbol,
        )
    }

    companion object {
        const val DEFAULT_PEER_TTL_MS: Long = 2L * 60 * 60 * 1000 // 2 hours for non-favorite APRS/NRL entries
        const val DEFAULT_MAX_NON_FAVORITE_PEERS: Int = LocationDisplaySettings.DEFAULT_MAX_DEVICES_PER_TYPE
        const val DEFAULT_TRACK_TTL_MS: Long = 24L * 60 * 60 * 1000 // 24 hours for track points
    }
}

class LocationSettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("location_settings", Context.MODE_PRIVATE)
    fun load(): LocationDisplaySettings {
        val distanceKm = when {
            preferences.getBoolean("distance_unlimited", false) -> null
            preferences.contains("distance") -> preferences.getFloat("distance", LocationDisplaySettings.DEFAULT_MAX_DISTANCE_KM.toFloat())
                .toDouble().takeIf { it > 0.0 }
            else -> LocationDisplaySettings.DEFAULT_MAX_DISTANCE_KM
        }
        val maxPerType = preferences.getInt("max_devices_per_type", LocationDisplaySettings.DEFAULT_MAX_DEVICES_PER_TYPE)
            .coerceIn(LocationDisplaySettings.MIN_DEVICES_PER_TYPE, LocationDisplaySettings.MAX_DEVICES_PER_TYPE)
        return LocationDisplaySettings(
            trackingEnabled = preferences.getBoolean("tracking", true),
            sharingEnabled = preferences.getBoolean("sharing", false),
            displayMinutes = preferences.getInt("displayMinutes", 30),
            maximumDistanceKm = distanceKm,
            maxDevicesPerType = maxPerType,
            heatmapThreshold = preferences.getInt("heatmap", 100),
            mapType = runCatching { LocationMapType.valueOf(preferences.getString("mapType", "STANDARD")!!) }.getOrDefault(LocationMapType.STANDARD),
        )
    }

    fun save(settings: LocationDisplaySettings) {
        val clampedCap = settings.maxDevicesPerType.coerceIn(
            LocationDisplaySettings.MIN_DEVICES_PER_TYPE,
            LocationDisplaySettings.MAX_DEVICES_PER_TYPE,
        )
        preferences.edit()
            .putBoolean("tracking", settings.trackingEnabled)
            .putBoolean("sharing", settings.sharingEnabled)
            .putInt("displayMinutes", settings.displayMinutes)
            .putInt("max_devices_per_type", clampedCap)
            .putInt("heatmap", settings.heatmapThreshold)
            .putString("mapType", settings.mapType.name)
            .apply {
                if (settings.maximumDistanceKm == null || settings.maximumDistanceKm <= 0.0) {
                    putBoolean("distance_unlimited", true)
                    remove("distance")
                } else {
                    putBoolean("distance_unlimited", false)
                    putFloat("distance", settings.maximumDistanceKm.toFloat())
                }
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
