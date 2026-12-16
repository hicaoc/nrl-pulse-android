package com.nrlptt.pttapp.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "servers")
data class ServerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val apiUrl: String,
    val udpHost: String,
    val udpPort: Int,
    val online: Int = 0,
    val total: Int = 0,
    val isCustom: Boolean = false,
    val favorite: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "ptt_groups", primaryKeys = ["serverId", "network", "groupId"], indices = [Index("serverId"), Index("network")])
data class GroupEntity(
    val serverId: String,
    val network: String,
    val groupId: Int,
    val name: String,
    val type: Int = 0,
    val onlineCount: Int = 0,
    val deviceCount: Int = 0,
    val note: String = "",
    val active: Boolean = false,
    val lastSpeaker: String = "",
)

@Entity(tableName = "devices", primaryKeys = ["serverId", "network", "callsign", "ssid"], indices = [Index("serverId"), Index("network")])
data class DeviceEntity(
    val serverId: String,
    val network: String,
    val callsign: String,
    val ssid: Int = 1,
    val name: String = "",
    val dmrId: String = "",
    val qth: String = "",
    val model: String = "",
    val online: Boolean = false,
    val groupId: Int = 0,
    val muted: Boolean = false,
)

@Entity(tableName = "call_records", indices = [Index("serverId"), Index("network"), Index("groupId"), Index("startedAt")])
data class CallRecordEntity(
    @PrimaryKey val id: String,
    val callsign: String,
    val ssid: Int = 1,
    val startedAt: Long,
    val durationSeconds: Double = 0.0,
    val codec: String = "Opus",
    val network: String = "NRL",
    val serverId: String = "",
    val groupId: Int = 0,
    val qth: String = "",
    val deviceName: String = "",
    val audioFile: String? = null,
    val transcript: String? = null,
    val self: Boolean = false,
    val dmrId: String = "",
    val deviceModel: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val serverInterconnect: Boolean = false,
)

@Entity(tableName = "text_messages", indices = [Index("serverId"), Index("network"), Index("groupId"), Index("timestamp")])
data class TextMessageEntity(
    @PrimaryKey val id: String,
    val sender: String,
    val text: String,
    val timestamp: Long,
    val self: Boolean = false,
    val network: String = "NRL",
    val serverId: String = "",
    val groupId: Int = 0,
)

@Entity(tableName = "network_voice_records", indices = [Index("network"), Index("startedAt")])
data class NetworkVoiceRecordEntity(
    @PrimaryKey val id: String,
    val network: String,
    val callsign: String,
    val startedAt: Long,
    val durationSeconds: Double = 0.0,
    val codec: String = "Opus",
    val audioFile: String? = null,
    val transcript: String? = null,
)

@Entity(tableName = "tail_tone_clips")
data class TailToneClipEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: String,
    val value: String,
    val sampleCount: Int = 0,
    val wordsPerMinute: Int = 20,
    val frequencyHz: Int = 700,
    val filePath: String? = null,
    val revision: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "peers",
    primaryKeys = ["id", "network"],
    indices = [Index("network"), Index("network", "lastSeen"), Index("callsign")],
)
data class PeerEntity(
    val id: String,
    val network: String,
    val callsign: String,
    val latitude: Double,
    val longitude: Double,
    val lastSeen: Long = System.currentTimeMillis(),
    val comment: String = "",
    val favorite: Boolean = false,
    val hasLocation: Boolean = true,
    val uid: Long = 0L,
    val name: String = "",
    val country: String = "",
    val subtype: String = "",
    val rig: String = "",
    val antenna: String = "",
    val frequencyMHz: Double? = null,
    val height: Int? = null,
    val statusText: String = "",
    val deviceKind: String = "",
    val symbol: String = "",
)

@Entity(tableName = "track_points", indices = [Index("peerId"), Index("timestamp")])
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val peerId: String,
    val timestamp: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float = 0f,
    val network: String = "NRL",
)

@Entity(tableName = "fmo_servers")
data class FmoServerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val callsign: String = "",
    val online: Int = 0,
    val favorite: Boolean = false,
    val lastConnectedAt: Long? = null,
)

@Entity(tableName = "qso_records", indices = [Index("serverId"), Index("startedAt")])
data class QsoRecordEntity(
    @PrimaryKey val id: String,
    val serverId: String,
    val localCallsign: String,
    val remoteCallsign: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val frequencyHz: Long? = null,
    val mode: String = "FM",
    val note: String = "",
    val audioFile: String? = null,
)

@Entity(tableName = "radio_id_records", indices = [Index("callsign")])
data class RadioIdRecordEntity(
    @PrimaryKey val dmrId: Int,
    val callsign: String,
    val name: String = "",
    val city: String = "",
    val state: String = "",
    val country: String = "",
)

@Entity(tableName = "yaesu_favorites")
data class YaesuFavoriteEntity(
    @PrimaryKey val id: String,
    val name: String,
    val frequencyHz: Long,
    val mode: String = "USB",
    val bandwidthHz: Int = 3000,
    val notes: String = "",
)

@Entity(tableName = "settings_metadata")
data class SettingMetadataEntity(
    @PrimaryKey val key: String,
    val value: String,
    val updatedAt: Long = System.currentTimeMillis(),
)
