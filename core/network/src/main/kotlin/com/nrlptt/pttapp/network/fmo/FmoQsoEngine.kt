package com.nrlptt.pttapp.network.fmo

import java.util.UUID
import kotlin.math.abs
import org.json.JSONObject

data class FmoQsoPayload(
    val logId: UInt,
    val timestamp: ULong,
    val freqHz: ULong,
    val fromCallsign: String,
    val fromGrid: String,
    val toCallsign: String,
    val toGrid: String,
    val toComment: String,
    val mode: String,
    val relayName: String,
    val relayAdmin: String,
) {
    fun encode(): ByteArray = JSONObject().put("logId", logId.toLong()).put("timestamp", timestamp.toLong())
        .put("freqHz", freqHz.toLong()).put("fromCallsign", fromCallsign).put("fromGrid", fromGrid)
        .put("toCallsign", toCallsign).put("toGrid", toGrid).put("toComment", toComment).put("mode", mode)
        .put("relayName", relayName).put("relayAdmin", relayAdmin).toString().toByteArray()
    companion object {
        fun decode(data: ByteArray): FmoQsoPayload? = runCatching {
            val json = JSONObject(String(data, Charsets.UTF_8).trim())
            FmoQsoPayload(json.getInt("logId").toUInt(), json.getLong("timestamp").toULong(), json.getLong("freqHz").toULong(),
                json.getString("fromCallsign"), json.getString("fromGrid"), json.getString("toCallsign"), json.getString("toGrid"),
                json.getString("toComment"), json.getString("mode"), json.getString("relayName"), json.getString("relayAdmin"))
        }.getOrNull()?.takeIf { it.fromCallsign.isNotBlank() }
    }
}

enum class FmoQsoStatus { PENDING_CONFIRMATION, RECEIVED_PENDING_REPLY, CONFIRMED }
data class FmoQsoRecord(
    val id: String = UUID.randomUUID().toString(),
    val logId: UInt,
    val timestamp: Long,
    val outgoing: Boolean,
    val peer: String,
    val peerUid: ULong,
    val fromGrid: String,
    val toGrid: String,
    val comment: String,
    val relayName: String,
    val relayAdmin: String,
    val freqHz: ULong,
    var status: FmoQsoStatus,
)
data class FmoQsoOutgoing(val topic: String, val payload: ByteArray, val record: FmoQsoRecord)

object FmoQsoProtocol {
    const val TOPIC_PREFIX = "FMO/QSO/UID/"
    fun baseCallsign(callsign: String) = callsign.substringBefore('-').trim().uppercase()
    fun topic(uid: ULong) = "$TOPIC_PREFIX$uid"
    fun targetUid(topic: String): ULong? {
        if (!topic.startsWith(TOPIC_PREFIX)) return null
        val suffix = topic.removePrefix(TOPIC_PREFIX)
        if (suffix.isEmpty() || '/' in suffix) return null
        return suffix.toULongOrNull()
    }
    fun maidenheadGrid(latitude: Double, longitude: Double): String {
        if (!latitude.isFinite() || !longitude.isFinite()) return ""
        val normalized = (((longitude + 180) % 360) + 360) % 360
        val lo = minOf(normalized, 359.999999)
        val la = (latitude.coerceIn(-90.0, 90.0) + 90).coerceAtMost(179.999999)
        val chars = charArrayOf(
            ('A'.code + (lo / 20).toInt()).toChar(), ('A'.code + (la / 10).toInt()).toChar(),
            ('0'.code + ((lo % 20) / 2).toInt()).toChar(), ('0'.code + ((la % 10)).toInt()).toChar(),
            ('a'.code + (((lo % 2) / 2) * 24).toInt()).toChar(), ('a'.code + ((la % 1) * 24).toInt()).toChar(),
        )
        return String(chars)
    }
}

class FmoQsoConfirmationStore(private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 }) {
    val records = mutableListOf<FmoQsoRecord>()
    var pendingIncoming: FmoQsoRecord? = null; private set
    var defaultComment = "73 通联愉快"

    @Synchronized
    fun recordsSnapshot(): List<FmoQsoRecord> = records.toList()

    @Synchronized
    fun makeOutgoingConfirmation(to: String, peerUid: ULong, myCallsign: String, myGrid: String,
        comment: String, freqHz: ULong, relayName: String, relayAdmin: String): FmoQsoOutgoing {
        val peer = to.trim().uppercase()
        require(peer.isNotEmpty()) { "请输入对方呼号" }
        require(FmoQsoProtocol.baseCallsign(peer) != FmoQsoProtocol.baseCallsign(myCallsign)) { "不能向自己发送 QSO 确认" }
        require(peerUid > 0u) { "未知 $peer 的 UID，请从在线用户选择或手动输入" }
        val now = nowSeconds()
        val logId = (records.size + 1).toUInt()
        val payload = FmoQsoPayload(logId, now.coerceAtLeast(0).toULong(), freqHz, myCallsign.uppercase(), myGrid,
            peer, "", comment.trim(), "FMO", relayName, relayAdmin)
        val peerBase = FmoQsoProtocol.baseCallsign(peer)
        var matched = false
        records.filter { !it.outgoing && FmoQsoProtocol.baseCallsign(it.peer) == peerBase &&
            (it.status == FmoQsoStatus.RECEIVED_PENDING_REPLY || abs(now - it.timestamp) <= MUTUAL_WINDOW_SECONDS) }
            .forEach { it.status = FmoQsoStatus.CONFIRMED; matched = true }
        if (pendingIncoming?.let { FmoQsoProtocol.baseCallsign(it.peer) == peerBase } == true) pendingIncoming = null
        val record = FmoQsoRecord(logId = logId, timestamp = now, outgoing = true, peer = peer, peerUid = peerUid,
            fromGrid = myGrid, toGrid = "", comment = comment.trim(), relayName = relayName, relayAdmin = relayAdmin,
            freqHz = freqHz, status = if (matched) FmoQsoStatus.CONFIRMED else FmoQsoStatus.PENDING_CONFIRMATION)
        insert(record)
        return FmoQsoOutgoing(FmoQsoProtocol.topic(peerUid), payload.encode(), record)
    }

    @Synchronized
    fun ingestIncoming(topic: String, payload: ByteArray, myUid: ULong, myCallsign: String, lookupPeerUid: (String) -> ULong?): FmoQsoRecord? {
        if (myUid == 0uL || FmoQsoProtocol.targetUid(topic) != myUid) return null
        val decoded = FmoQsoPayload.decode(payload) ?: return null
        val from = decoded.fromCallsign.trim().uppercase()
        if (from.isEmpty() || FmoQsoProtocol.baseCallsign(from) == FmoQsoProtocol.baseCallsign(myCallsign)) return null
        val date = if (decoded.timestamp > 0u) decoded.timestamp.toLong() else nowSeconds()
        val peerBase = FmoQsoProtocol.baseCallsign(from)
        if (records.any { !it.outgoing && FmoQsoProtocol.baseCallsign(it.peer) == peerBase && it.logId == decoded.logId && it.timestamp == date }) return null
        val now = nowSeconds()
        var matched = false
        records.filter { it.outgoing && FmoQsoProtocol.baseCallsign(it.peer) == peerBase && abs(now - it.timestamp) <= MUTUAL_WINDOW_SECONDS }
            .forEach { it.status = FmoQsoStatus.CONFIRMED; matched = true }
        val record = FmoQsoRecord(logId = decoded.logId, timestamp = date, outgoing = false, peer = from,
            peerUid = lookupPeerUid(from) ?: 0u, fromGrid = decoded.fromGrid, toGrid = decoded.toGrid, comment = decoded.toComment,
            relayName = decoded.relayName, relayAdmin = decoded.relayAdmin, freqHz = decoded.freqHz,
            status = if (matched) FmoQsoStatus.CONFIRMED else FmoQsoStatus.RECEIVED_PENDING_REPLY)
        insert(record)
        if (!matched) pendingIncoming = record
        return record
    }

    @Synchronized
    fun dismissPendingIncoming() { pendingIncoming = null }
    private fun insert(record: FmoQsoRecord) { records.add(0, record); while (records.size > 200) records.removeAt(records.lastIndex) }
    companion object { const val MUTUAL_WINDOW_SECONDS = 1800L }
}
