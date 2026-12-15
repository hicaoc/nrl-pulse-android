package com.nrlptt.pttapp.data

import android.content.Context
import androidx.room.withTransaction
import com.nrlptt.pttapp.database.CallRecordEntity
import com.nrlptt.pttapp.database.NrlDatabase
import com.nrlptt.pttapp.database.SettingMetadataEntity
import com.nrlptt.pttapp.database.TextMessageEntity
import com.nrlptt.pttapp.model.CallRecord
import com.nrlptt.pttapp.model.ChatMessage
import com.nrlptt.pttapp.model.NetworkMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class HistoryStore(context: Context, private val database: NrlDatabase? = null) {
    private val directory = File(context.filesDir, "history").apply { mkdirs() }
    private val recordsFile = File(directory, "records.json")
    private val messagesFile = File(directory, "messages.json")

    private val writeLock = Any()

    fun loadRecords(): List<CallRecord> = runCatching {
        if (database == null) return@runCatching legacyRecords()
        runBlocking(Dispatchers.IO) {
            migrateLegacy(database)
            database.callRecords().observe(null, null, null).first().map { entity -> entity.toModel() }.sortedBy { it.startedAt }
        }
    }.getOrDefault(emptyList())

    fun loadMessages(): List<ChatMessage> = runCatching {
        if (database == null) return@runCatching legacyMessages()
        runBlocking(Dispatchers.IO) {
            migrateLegacy(database)
            database.messages().observe(null, null, null).first().map { entity -> entity.toModel() }
        }
    }.getOrDefault(emptyList())

    fun save(records: List<CallRecord>, messages: List<ChatMessage>) {
        synchronized(writeLock) {
            runCatching {
                if (database == null) {
                    saveLegacy(records, messages)
                    return
                }
                runBlocking(Dispatchers.IO) {
                    val previousPaths = database.callRecords().scopedAudioFiles(null, null, null)
                    database.withTransaction {
                        database.callRecords().clear(null, null, null)
                        database.messages().clear(null, null, null)
                        records.takeLast(2000).forEach { database.callRecords().upsert(it.toEntity()) }
                        messages.takeLast(2000).forEach { database.messages().upsert(it.toEntity()) }
                        database.settingsMetadata().upsert(SettingMetadataEntity(MIGRATION_KEY, "1"))
                    }
                    val retained = records.mapNotNull(CallRecord::audioFile).toSet()
                    previousPaths.filterNot { it in retained }.forEach(::deleteOwnedAudio)
                }
            }
        }
    }

    fun saveAudio(id: String, data: ByteArray): String? = runCatching {
        directory.mkdirs()
        File(directory, "$id.alaw").apply { writeBytes(data) }.absolutePath
    }.getOrNull()
    fun savePcm(id: String, data: ByteArray): String? = runCatching {
        directory.mkdirs()
        File(directory, "$id.pcm").apply { writeBytes(data) }.absolutePath
    }.getOrNull()
    fun readAudio(path: String): ByteArray? = runCatching { File(path).takeIf { it.exists() }?.readBytes() }.getOrNull()
    fun deleteAudio(path: String?) { path?.let(::deleteOwnedAudio) }

    private suspend fun migrateLegacy(database: NrlDatabase) {
        if (database.settingsMetadata().get(MIGRATION_KEY)?.value == "1") return
        val records = legacyRecords()
        val messages = legacyMessages()
        database.withTransaction {
            records.forEach { database.callRecords().upsert(it.toEntity()) }
            messages.forEach { database.messages().upsert(it.toEntity()) }
            database.settingsMetadata().upsert(SettingMetadataEntity(MIGRATION_KEY, "1"))
        }
    }

    private fun legacyRecords(): List<CallRecord> = read(recordsFile).let { array ->
        buildList {
            for (index in 0 until array.length()) {
                runCatching {
                    val item = array.getJSONObject(index)
                    add(CallRecord(
                        id = item.getString("id"), callsign = item.getString("callsign"), ssid = item.optInt("ssid", 1),
                        startedAt = item.getLong("startedAt"), durationSeconds = item.optDouble("duration", 0.0),
                        codec = item.optString("codec", "Opus"), network = network(item.optString("network")),
                        server = item.optString("server"), groupId = item.optInt("groupId"), qth = item.optString("qth"),
                        deviceName = item.optString("deviceName"), audioFile = item.optString("audioFile").ifBlank { null },
                        transcript = item.optString("transcript").ifBlank { null }, isSelf = item.optBoolean("isSelf"),
                        dmrId = item.optString("dmrId"), deviceModel = item.optString("deviceModel"),
                        latitude = if (item.has("latitude") && !item.isNull("latitude")) item.optDouble("latitude").takeIf(Double::isFinite) else null,
                        longitude = if (item.has("longitude") && !item.isNull("longitude")) item.optDouble("longitude").takeIf(Double::isFinite) else null,
                        isServerInterconnect = item.optBoolean("serverInterconnect"),
                    ))
                }
            }
        }
    }

    private fun legacyMessages(): List<ChatMessage> = read(messagesFile).let { array ->
        buildList {
            for (index in 0 until array.length()) {
                runCatching {
                    val item = array.getJSONObject(index)
                    add(ChatMessage(
                        id = item.getString("id"), sender = item.getString("sender"), text = item.getString("text"),
                        timestamp = item.getLong("timestamp"), isSelf = item.optBoolean("isSelf"),
                        network = network(item.optString("network")), groupId = item.optInt("groupId"),
                    ))
                }
            }
        }
    }

    private fun saveLegacy(records: List<CallRecord>, messages: List<ChatMessage>) {
        val recordArray = JSONArray()
        records.takeLast(2000).forEach { record ->
            recordArray.put(JSONObject()
                .put("id", record.id).put("callsign", record.callsign).put("ssid", record.ssid)
                .put("startedAt", record.startedAt).put("duration", record.durationSeconds).put("codec", record.codec)
                .put("network", record.network.name).put("server", record.server).put("groupId", record.groupId)
                .put("qth", record.qth).put("deviceName", record.deviceName).put("audioFile", record.audioFile ?: "")
                .put("isSelf", record.isSelf).put("transcript", record.transcript ?: "")
                .put("dmrId", record.dmrId).put("deviceModel", record.deviceModel)
                .put("latitude", record.latitude ?: JSONObject.NULL).put("longitude", record.longitude ?: JSONObject.NULL)
                .put("serverInterconnect", record.isServerInterconnect))
        }
        val messageArray = JSONArray()
        messages.takeLast(2000).forEach { message ->
            messageArray.put(JSONObject().put("id", message.id).put("sender", message.sender).put("text", message.text)
                .put("timestamp", message.timestamp).put("isSelf", message.isSelf).put("network", message.network.name)
                .put("groupId", message.groupId))
        }
        recordsFile.writeText(recordArray.toString())
        messagesFile.writeText(messageArray.toString())
    }

    private fun deleteOwnedAudio(path: String) {
        runCatching {
            val file = File(path)
            if (file.canonicalFile.parentFile == directory.canonicalFile) file.delete()
        }
    }

    private fun read(file: File): JSONArray = runCatching { if (file.exists()) JSONArray(file.readText()) else JSONArray() }.getOrDefault(JSONArray())
    private fun network(value: String) = runCatching { NetworkMode.valueOf(value) }.getOrDefault(NetworkMode.NRL)

    private fun CallRecord.toEntity() = CallRecordEntity(
        id = id, callsign = callsign, ssid = ssid, startedAt = startedAt, durationSeconds = durationSeconds,
        codec = codec, network = network.name, serverId = server, groupId = groupId, qth = qth,
        deviceName = deviceName, audioFile = audioFile, transcript = transcript, self = isSelf,
        dmrId = dmrId, deviceModel = deviceModel, latitude = latitude, longitude = longitude,
        serverInterconnect = isServerInterconnect,
    )
    private fun CallRecordEntity.toModel() = CallRecord(
        id = id, callsign = callsign, ssid = ssid, startedAt = startedAt, durationSeconds = durationSeconds,
        codec = codec, network = runCatching { NetworkMode.valueOf(network) }.getOrDefault(NetworkMode.NRL),
        server = serverId, groupId = groupId, qth = qth, deviceName = deviceName, audioFile = audioFile,
        transcript = transcript, isSelf = self, dmrId = dmrId, deviceModel = deviceModel,
        latitude = latitude, longitude = longitude, isServerInterconnect = serverInterconnect,
    )
    private fun ChatMessage.toEntity() = TextMessageEntity(id, sender, text, timestamp, isSelf, network.name, serverId = "", groupId = groupId)
    private fun TextMessageEntity.toModel() = ChatMessage(
        id, sender, text, timestamp, self,
        runCatching { NetworkMode.valueOf(network) }.getOrDefault(NetworkMode.NRL), groupId,
    )

    private companion object { const val MIGRATION_KEY = "legacy_history_imported_v1" }
}
