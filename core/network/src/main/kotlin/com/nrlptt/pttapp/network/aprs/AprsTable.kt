package com.nrlptt.pttapp.network.aprs

import com.nrlptt.pttapp.protocol.AprsDeviceKind
import com.nrlptt.pttapp.protocol.AprsMessage
import com.nrlptt.pttapp.protocol.AprsMessageKind
import com.nrlptt.pttapp.protocol.AprsNetwork
import com.nrlptt.pttapp.protocol.AprsParser
import com.nrlptt.pttapp.protocol.AprsSubtype
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class AprsRecord(
    val callsign: String,
    val uid: ULong?,
    val kind: AprsMessageKind,
    val version: String?,
    val subtype: AprsSubtype?,
    val host: String?,
    val port: Int?,
    val name: String?,
    val country: String?,
    val online: Int?,
    val total: Int?,
    val coverageKm: Int?,
    val frequencyMHz: Double?,
    val height: Int?,
    val rig: String?,
    val antenna: String?,
    val latitudeText: String?,
    val longitudeText: String?,
    val serverCode: Int?,
    val signature: String?,
    val statusText: String?,
    val comment: String?,
    val firstSeen: Long,
    val lastSeen: Long,
    val certificate: com.nrlptt.pttapp.protocol.FmoCertificate? = null,
) {
    val latitude get() = latitudeText?.let(AprsParser::coordinate)
    val longitude get() = longitudeText?.let(AprsParser::coordinate)
    val speakerBroadcastDetail: String get() = listOfNotNull(
        name, country, latitude?.let { lat -> longitude?.let { lon -> "%.4f, %.4f".format(lat, lon) } },
        rig, antenna?.let { "天线 $it" }, frequencyMHz?.let { "%.4f MHz".format(it) }, comment,
    ).joinToString(" · ")

    companion object {
        fun from(message: AprsMessage, at: Long) = AprsRecord(
            message.callsign, message.uid, message.kind, message.version, message.subtype, message.host, message.port,
            message.name, message.country, message.online, message.total, message.coverageKm, message.frequencyMHz,
            message.height, message.rig, message.antenna, message.latitudeText, message.longitudeText, message.serverCode,
            message.signature, message.statusText, message.comment, at, at, message.certificate,
        )
    }
    fun update(message: AprsMessage, at: Long) = copy(
        callsign = message.callsign, uid = message.uid ?: uid, kind = message.kind, version = message.version ?: version,
        subtype = message.subtype ?: subtype, host = message.host ?: host, port = message.port ?: port, name = message.name ?: name,
        country = message.country ?: country, online = message.online ?: online, total = message.total ?: total,
        coverageKm = message.coverageKm ?: coverageKm, frequencyMHz = message.frequencyMHz ?: frequencyMHz,
        height = message.height ?: height, rig = message.rig ?: rig, antenna = message.antenna ?: antenna,
        latitudeText = message.latitudeText ?: latitudeText, longitudeText = message.longitudeText ?: longitudeText,
        serverCode = message.serverCode ?: serverCode, signature = message.signature ?: signature,
        statusText = message.statusText ?: statusText, comment = message.comment ?: comment,
        certificate = message.certificate ?: certificate, lastSeen = at,
    )
}

data class AprsSnapshot(val servers: List<AprsRecord> = emptyList(), val clients: List<AprsRecord> = emptyList(), val devices: List<AprsDeviceLocation> = emptyList())
class AprsTable {
    private val servers = mutableMapOf<String, AprsRecord>()
    private val clients = mutableMapOf<String, AprsRecord>()
    fun ingest(message: AprsMessage, at: Long): AprsSnapshot { update(message, at); return snapshot() }
    fun update(message: AprsMessage, at: Long = System.currentTimeMillis()) {
        if (message.network != AprsNetwork.FMO) return
        message.host?.takeIf(String::isNotEmpty)?.let { host ->
            val port = message.port ?: 1883
            val key = "${host.lowercase()}:$port"
            servers[key] = servers[key]?.update(message, at)?.copy(port = port) ?: AprsRecord.from(message.copy(port = port), at)
            if (servers.size > 100) servers.remove(servers.minByOrNull { it.value.lastSeen }?.key)
        }
        val position = message.latitudeText != null && message.longitudeText != null
        val clientBroadcast = message.kind == AprsMessageKind.BROADCAST && message.host == null && (message.subtype == AprsSubtype.BEACON || position)
        if (message.kind in listOf(AprsMessageKind.CLIENT_BEACON, AprsMessageKind.POSITION, AprsMessageKind.STATUS) || clientBroadcast) {
            val key = message.callsign.uppercase()
            if (key.isNotEmpty()) clients[key] = clients[key]?.update(message, at) ?: AprsRecord.from(message, at)
            if (clients.size > 500) clients.remove(clients.minByOrNull { it.value.lastSeen }?.key)
        }
        pruneClients(at)
    }
    fun pruneClients(nowMs: Long = System.currentTimeMillis(), maxAgeMs: Long = DEFAULT_USER_RETENTION_MS): Boolean {
        return clients.entries.removeIf { nowMs - it.value.lastSeen > maxAgeMs }
    }
    fun removeServer(host: String, port: Int): Boolean = servers.remove("${host.lowercase()}:$port") != null
    fun contains(network: AprsNetwork, callsign: String) = network == AprsNetwork.FMO &&
        (clients.containsKey(callsign.uppercase()) || servers.values.any { it.callsign.equals(callsign, true) })
    fun retain(filter: AprsDistanceFilter) {
        if (filter.isActive) clients.entries.removeIf { !filter.allows(it.value.latitude, it.value.longitude) }
    }
    fun snapshot(devices: List<AprsDeviceLocation> = emptyList()): AprsSnapshot {
        val serverCallsigns = servers.values.map { it.callsign.uppercase() }.toSet()
        val sort = compareByDescending<AprsRecord> { it.lastSeen }.thenBy { it.callsign }
        return AprsSnapshot(servers.values.sortedWith(sort), clients.values.filter { it.callsign.uppercase() !in serverCallsigns }.sortedWith(sort), devices)
    }
    companion object {
        const val DEFAULT_USER_RETENTION_MS: Long = 30L * 60 * 1000
    }
}

enum class AprsFreshness { ONLINE, RECENT, OFFLINE }
fun aprsFreshness(lastSeen: Long, now: Long) = when {
    now - lastSeen <= 15 * 60_000 -> AprsFreshness.ONLINE
    now - lastSeen <= 30 * 60_000 -> AprsFreshness.RECENT
    else -> AprsFreshness.OFFLINE
}
enum class AprsDeviceFilter { ALL, FMO, NRL, APRS }
data class AprsCoordinate(val latitude: Double, val longitude: Double)
data class AprsDistanceFilter(val origin: AprsCoordinate? = null, val maximumDistanceKm: Double? = null) {
    val isActive get() = origin != null && maximumDistanceKm != null
    fun allows(latitude: Double?, longitude: Double?): Boolean {
        val origin = origin
        val maximum = maximumDistanceKm
        if (origin == null || maximum == null || latitude == null || longitude == null) return true
        val phi1 = Math.toRadians(origin.latitude)
        val phi2 = Math.toRadians(latitude)
        val deltaPhi = Math.toRadians(latitude - origin.latitude)
        val deltaLambda = Math.toRadians(longitude - origin.longitude)
        val a = (sin(deltaPhi / 2) * sin(deltaPhi / 2) + cos(phi1) * cos(phi2) * sin(deltaLambda / 2) * sin(deltaLambda / 2)).coerceIn(0.0, 1.0)
        return 6371.0088 * 2 * atan2(sqrt(a), sqrt(1 - a)) <= maximum
    }
}

data class AprsDeviceLocation(
    val id: String,
    val callsign: String,
    val network: AprsNetwork,
    val deviceKind: AprsDeviceKind,
    val latitude: Double,
    val longitude: Double,
    val uid: ULong?,
    val detail: String?,
    val rawPacket: String?,
    val symbol: String?,
    val firstSeen: Long,
    val lastSeen: Long,
) {
    companion object {
        fun from(message: AprsMessage, at: Long): AprsDeviceLocation {
            val callsign = message.callsign.uppercase()
            return AprsDeviceLocation("${message.network.name}:$callsign", callsign, message.network, message.deviceKind,
                message.latitude ?: 0.0, message.longitude ?: 0.0, message.uid, detail(message), message.raw.trim().take(512).takeIf(String::isNotEmpty), message.symbol, at, at)
        }
        fun filtered(devices: List<AprsDeviceLocation>, query: String, filter: AprsDeviceFilter) = devices.filter { device ->
            (filter == AprsDeviceFilter.ALL || device.network.name == filter.name) && device.callsign.contains(query.trim(), true)
        }
        private fun detail(message: AprsMessage) = (message.name ?: message.rig ?: message.statusText ?: message.comment)?.take(160)?.takeIf(String::isNotEmpty)
    }
    fun update(message: AprsMessage, at: Long) = copy(
        deviceKind = message.deviceKind, latitude = message.latitude ?: latitude, longitude = message.longitude ?: longitude,
        uid = message.uid ?: uid, detail = detail(message) ?: detail, rawPacket = message.raw.trim().take(512).takeIf(String::isNotEmpty) ?: rawPacket,
        symbol = message.symbol ?: symbol, lastSeen = at,
    )
}

class AprsDeviceLocationStore(
    private var capacity: Int = 500,
    private var aprsCapacity: Int = 300,
    private val maximumAgeMs: Long = 6 * 60 * 60 * 1000,
    private val perNetworkIndependent: Boolean = false,
) {
    private val devices = mutableMapOf<String, AprsDeviceLocation>()
    private var fmoCount = 0
    private var nrlCount = 0
    private var aprsCount = 0
    private var lastMaintenance: Long? = null

    fun seed(cached: List<AprsDeviceLocation>, at: Long = System.currentTimeMillis()) {
        cached.filter { at - it.lastSeen <= maximumAgeMs }.forEach { device ->
            val old = devices[device.id]
            if (old == null || old.lastSeen < device.lastSeen) putDevice(device)
        }
        evict()
    }

    fun updateCapacity(perTypeLimit: Int) {
        val safe = perTypeLimit.coerceIn(100, 10_000)
        capacity = safe
        aprsCapacity = safe
        evict()
    }

    fun update(message: AprsMessage, at: Long = System.currentTimeMillis()) {
        if (lastMaintenance?.let { at - it >= 60_000 } != false) {
            val iterator = devices.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (at - entry.value.lastSeen > maximumAgeMs) {
                    iterator.remove()
                    adjustCount(entry.value.network, -1)
                }
            }
            lastMaintenance = at
        }
        val key = "${message.network.name}:${message.callsign.uppercase()}"
        val existing = devices[key]
        if (existing != null) {
            devices[key] = existing.update(message, at)
            return
        }
        if (message.latitude != null && message.longitude != null) {
            putDevice(AprsDeviceLocation.from(message, at))
            evictFor(message.network)
        }
    }

    private fun putDevice(device: AprsDeviceLocation) {
        val previous = devices.put(device.id, device)
        if (previous == null) adjustCount(device.network, +1)
    }

    private fun adjustCount(network: AprsNetwork, delta: Int) {
        when (network) {
            AprsNetwork.FMO -> fmoCount = (fmoCount + delta).coerceAtLeast(0)
            AprsNetwork.NRL -> nrlCount = (nrlCount + delta).coerceAtLeast(0)
            AprsNetwork.APRS -> aprsCount = (aprsCount + delta).coerceAtLeast(0)
        }
    }

    private fun evict() {
        if (perNetworkIndependent) {
            if (fmoCount > capacity) evictOldest(devices.values.filter { it.network == AprsNetwork.FMO }, capacity)
            if (nrlCount > capacity) evictOldest(devices.values.filter { it.network == AprsNetwork.NRL }, capacity)
            if (aprsCount > aprsCapacity) evictOldest(devices.values.filter { it.network == AprsNetwork.APRS }, aprsCapacity)
        } else {
            if (fmoCount + nrlCount > capacity) evictOldest(devices.values.filter { it.network != AprsNetwork.APRS }, capacity)
            if (aprsCount > aprsCapacity) evictOldest(devices.values.filter { it.network == AprsNetwork.APRS }, aprsCapacity)
        }
    }

    private fun evictFor(network: AprsNetwork) {
        if (perNetworkIndependent) {
            when (network) {
                AprsNetwork.FMO -> if (fmoCount > capacity) evictOldest(devices.values.filter { it.network == AprsNetwork.FMO }, capacity)
                AprsNetwork.NRL -> if (nrlCount > capacity) evictOldest(devices.values.filter { it.network == AprsNetwork.NRL }, capacity)
                AprsNetwork.APRS -> if (aprsCount > aprsCapacity) evictOldest(devices.values.filter { it.network == AprsNetwork.APRS }, aprsCapacity)
            }
        } else {
            if (network == AprsNetwork.APRS) {
                if (aprsCount > aprsCapacity) evictOldest(devices.values.filter { it.network == AprsNetwork.APRS }, aprsCapacity)
            } else {
                if (fmoCount + nrlCount > capacity) evictOldest(devices.values.filter { it.network != AprsNetwork.APRS }, capacity)
            }
        }
    }

    private fun evictOldest(values: List<AprsDeviceLocation>, maximum: Int) {
        if (values.size <= maximum) return
        val extraBatch = if (maximum >= 1000) (maximum / 20).coerceIn(50, 200) else 0
        val count = (values.size - maximum + extraBatch).coerceAtMost(values.size)
        values.sortedWith(compareBy<AprsDeviceLocation> { it.lastSeen }.thenBy { it.id }).take(count).forEach { victim ->
            if (devices.remove(victim.id) != null) adjustCount(victim.network, -1)
        }
    }

    fun snapshot() = devices.values.sortedWith(compareByDescending<AprsDeviceLocation> { it.lastSeen }.thenBy { it.id })
    fun contains(network: AprsNetwork, callsign: String) = devices.containsKey("${network.name}:${callsign.uppercase()}")
    fun retain(filter: AprsDistanceFilter) {
        if (!filter.isActive) return
        val iterator = devices.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (!filter.allows(entry.value.latitude, entry.value.longitude)) {
                iterator.remove()
                adjustCount(entry.value.network, -1)
            }
        }
    }
}
