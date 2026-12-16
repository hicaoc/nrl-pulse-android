package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.network.aprs.AprsRecord
import java.util.Locale

data class FmoDiscoveredUser(
    val callsign: String,
    val uid: ULong? = null,
    val name: String = "",
    val country: String = "",
    val subtype: String = "",
    val rig: String = "",
    val antenna: String = "",
    val frequencyMHz: Double? = null,
    val height: Int? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val statusText: String = "",
    val comment: String = "",
    val lastSeen: Long = 0L,
) {
    val key: String get() = callsign.trim().uppercase(Locale.ROOT)

    val deviceSummary: String
        get() = buildList {
            rig.trim().takeIf { it.isNotEmpty() }?.let(::add)
            antenna.trim().takeIf { it.isNotEmpty() }?.let { add("天线 $it") }
            frequencyMHz?.takeIf { it > 0.0 }?.let { add(String.format(Locale.US, "%.4f MHz", it)) }
            height?.takeIf { it != 0 }?.let { add("${it}m") }
            val note = comment.trim().ifEmpty { statusText.trim() }
            if (note.isNotEmpty() && note != name.trim()) add(note)
        }.joinToString(" · ")

    val locationSummary: String
        get() = buildList {
            name.trim().takeIf { it.isNotEmpty() }?.let(::add)
            country.trim().takeIf { it.isNotEmpty() }?.let(::add)
            if (latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()) {
                add(String.format(Locale.US, "%.4f, %.4f", latitude, longitude))
            }
        }.joinToString(" · ")

    val fullBroadcastDetail: String
        get() = buildList {
            name.trim().takeIf { it.isNotEmpty() }?.let(::add)
            country.trim().takeIf { it.isNotEmpty() }?.let(::add)
            if (latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()) {
                add(String.format(Locale.US, "%.4f, %.4f", latitude, longitude))
            }
            rig.trim().takeIf { it.isNotEmpty() }?.let(::add)
            antenna.trim().takeIf { it.isNotEmpty() }?.let { add("天线 $it") }
            frequencyMHz?.takeIf { it > 0.0 }?.let { add(String.format(Locale.US, "%.4f MHz", it)) }
            val note = comment.trim().ifEmpty { statusText.trim() }
            if (note.isNotEmpty() && note != name.trim()) add(note)
        }.joinToString(" · ")

    companion object {
        fun from(record: AprsRecord): FmoDiscoveredUser = FmoDiscoveredUser(
            callsign = record.callsign.trim().uppercase(Locale.ROOT),
            uid = record.uid?.takeIf { it > 0uL },
            name = record.name.orEmpty().trim(),
            country = record.country.orEmpty().trim(),
            subtype = record.subtype?.name.orEmpty(),
            rig = record.rig.orEmpty().trim(),
            antenna = record.antenna.orEmpty().trim(),
            frequencyMHz = record.frequencyMHz?.takeIf { it.isFinite() && it > 0.0 },
            height = record.height,
            latitude = record.latitude?.takeIf { it.isFinite() && it in -90.0..90.0 },
            longitude = record.longitude?.takeIf { it.isFinite() && it in -180.0..180.0 },
            statusText = record.statusText.orEmpty().trim(),
            comment = record.comment.orEmpty().trim(),
            lastSeen = record.lastSeen,
        )
    }
}

class FmoUserDirectory(
    private val retentionMs: Long = DEFAULT_RETENTION_MS,
    @Volatile private var maximumCount: Int = DEFAULT_MAX_COUNT,
) {
    private val users = mutableMapOf<String, FmoDiscoveredUser>()

    @Synchronized
    fun updateMaxCount(limit: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        maximumCount = limit.coerceIn(100, 10_000)
        return pruneInternal(nowMs)
    }

    @Synchronized
    fun load(initial: List<FmoDiscoveredUser>, nowMs: Long = System.currentTimeMillis()): List<FmoDiscoveredUser> {
        initial.forEach { user ->
            val key = user.key
            if (key.isNotEmpty()) {
                val existing = users[key]
                users[key] = if (existing == null) user.copy(callsign = key) else merge(existing, user.copy(callsign = key))
            }
        }
        pruneInternal(nowMs)
        return snapshot()
    }

    @Synchronized
    fun reconcile(records: List<AprsRecord>, nowMs: Long = System.currentTimeMillis()): List<FmoDiscoveredUser> {
        records.forEach { record ->
            val incoming = FmoDiscoveredUser.from(record)
            val key = incoming.key
            if (key.isNotEmpty()) {
                val existing = users[key]
                users[key] = if (existing == null) incoming else merge(existing, incoming)
            }
        }
        pruneInternal(nowMs)
        return snapshot()
    }

    @Synchronized
    fun pruneExpired(nowMs: Long = System.currentTimeMillis()): Boolean = pruneInternal(nowMs)

    @Synchronized
    fun resolve(callsign: String, uid: ULong? = null): FmoDiscoveredUser? {
        val normalized = callsign.trim().uppercase(Locale.ROOT)
        if (normalized.isNotEmpty()) {
            users[normalized]?.let { return it }
        }
        if (uid != null && uid > 0uL) {
            users.values
                .filter { it.uid == uid }
                .maxByOrNull { it.lastSeen }
                ?.let { return it }
        }
        if (normalized.isNotEmpty()) {
            val base = normalized.substringBefore('-')
            if (base.isNotEmpty()) {
                return users.values
                    .filter { it.callsign.substringBefore('-') == base }
                    .maxByOrNull { it.lastSeen }
            }
        }
        return null
    }

    @Synchronized
    fun snapshot(): List<FmoDiscoveredUser> =
        users.values.sortedWith(compareByDescending<FmoDiscoveredUser> { it.lastSeen }.thenBy { it.callsign })

    private fun merge(existing: FmoDiscoveredUser, incoming: FmoDiscoveredUser): FmoDiscoveredUser {
        val newer = if (incoming.lastSeen >= existing.lastSeen) incoming else existing
        val older = if (newer === incoming) existing else incoming
        return FmoDiscoveredUser(
            callsign = newer.key,
            uid = newer.uid ?: older.uid,
            name = newer.name.ifBlank { older.name },
            country = newer.country.ifBlank { older.country },
            subtype = newer.subtype.ifBlank { older.subtype },
            rig = newer.rig.ifBlank { older.rig },
            antenna = newer.antenna.ifBlank { older.antenna },
            frequencyMHz = newer.frequencyMHz ?: older.frequencyMHz,
            height = newer.height ?: older.height,
            latitude = newer.latitude ?: older.latitude,
            longitude = newer.longitude ?: older.longitude,
            statusText = newer.statusText.ifBlank { older.statusText },
            comment = newer.comment.ifBlank { older.comment },
            lastSeen = maxOf(existing.lastSeen, incoming.lastSeen),
        )
    }

    private fun pruneInternal(nowMs: Long): Boolean {
        var changed = false
        val iterator = users.entries.iterator()
        while (iterator.hasNext()) {
            val user = iterator.next().value
            if (user.lastSeen > 0L && nowMs - user.lastSeen > retentionMs) {
                iterator.remove()
                changed = true
            }
        }
        while (users.size > maximumCount) {
            val victim = users.values.minByOrNull { it.lastSeen } ?: break
            users.remove(victim.key)
            changed = true
        }
        return changed
    }

    companion object {
        const val DEFAULT_RETENTION_MS: Long = 7L * 24 * 60 * 60 * 1000
        const val DEFAULT_MAX_COUNT: Int = 2000
    }
}
