package com.nrlptt.pttapp

import com.nrlptt.pttapp.model.CallRecord
import com.nrlptt.pttapp.model.ChatMessage
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.model.PttDevice
import com.nrlptt.pttapp.protocol.NrlPacket

object NrlRecordService {
    fun fromPacket(
        packet: NrlPacket,
        id: String,
        startedAt: Long,
        durationSeconds: Double,
        network: NetworkMode,
        server: String,
        groupId: Int,
        devices: List<PttDevice>,
    ): CallRecord {
        val device = devices.firstOrNull {
            it.callsign.equals(packet.displayCallsign, ignoreCase = true) && it.ssid == packet.displaySsid
        }
        return CallRecord(
            id = id,
            callsign = packet.displayCallsign,
            ssid = packet.displaySsid,
            startedAt = startedAt,
            durationSeconds = durationSeconds,
            codec = if (packet.type == com.nrlptt.pttapp.protocol.NrlPacketType.OPUS) "Opus" else "G.711",
            network = network,
            server = server,
            groupId = groupId,
            qth = device?.qth.orEmpty(),
            deviceName = device?.name.orEmpty(),
            dmrId = packet.dmrId ?: device?.dmrId.orEmpty(),
            deviceModel = device?.model.orEmpty(),
            latitude = packet.latitude?.toDouble(),
            longitude = packet.longitude?.toDouble(),
            isServerInterconnect = packet.isServerInterconnect,
        )
    }
}

object NrlTextMessageService {
    fun incoming(
        packet: NrlPacket,
        ownCallsign: String,
        ownSsid: Int,
        blockedCallsigns: Set<String>,
        network: NetworkMode = NetworkMode.NRL,
        groupId: Int = 0,
        nowMs: Long = System.currentTimeMillis(),
    ): ChatMessage? {
        val text = packet.payload.toString(Charsets.UTF_8).trim('\u0000', ' ', '\r', '\n')
        if (text.isBlank() || text.startsWith("LOC")) return null
        if (packet.displayCallsign.equals(ownCallsign, ignoreCase = true) && packet.displaySsid == ownSsid) return null
        if (blockedCallsigns.any { it.equals(packet.displayCallsign, ignoreCase = true) }) return null
        return ChatMessage(
            sender = "${packet.displayCallsign}-${packet.displaySsid}",
            text = text,
            timestamp = nowMs,
            network = network,
            groupId = groupId,
        )
    }
}
