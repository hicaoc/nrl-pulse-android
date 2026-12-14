package com.nrlptt.pttapp.database

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.UUID

class HistoryRepository(private val database: NrlDatabase, private val audioDirectory: File) {
    init { audioDirectory.mkdirs() }

    fun records(serverId: String? = null, network: String? = null, groupId: Int? = null): Flow<List<CallRecordEntity>> =
        database.callRecords().observe(serverId, network, groupId)

    fun messages(serverId: String? = null, network: String? = null, groupId: Int? = null): Flow<List<TextMessageEntity>> =
        database.messages().observe(serverId, network, groupId)

    suspend fun save(record: CallRecordEntity, audio: ByteArray? = null) {
        val previous = database.callRecords().get(record.id)
        val newFile = audio?.let { bytes ->
            File(audioDirectory, "${record.id}-${UUID.randomUUID()}.audio").also { file ->
                val temporary = File(audioDirectory, ".${file.name}.tmp")
                temporary.writeBytes(bytes)
                if (!temporary.renameTo(file)) {
                    temporary.copyTo(file, overwrite = true)
                    temporary.delete()
                }
            }
        }
        val keep = if (record.network in setOf("DMR", "FMO")) 30 else 2000
        val removedPaths = mutableListOf<String>()
        try {
            database.withTransaction {
                removedPaths += database.callRecords().overflowAudioFiles(record.network, keep)
                database.callRecords().upsert(record.copy(audioFile = newFile?.absolutePath ?: previous?.audioFile))
                database.callRecords().prune(record.network, keep)
            }
        } catch (error: Throwable) {
            newFile?.delete()
            throw error
        }
        (removedPaths + listOfNotNull(previous?.audioFile)).distinct()
            .filter { it != newFile?.absolutePath }
            .forEach { File(it).delete() }
    }

    suspend fun clear(serverId: String? = null, network: String? = null, groupId: Int? = null) {
        val paths = database.callRecords().scopedAudioFiles(serverId, network, groupId)
        database.withTransaction {
            database.callRecords().clear(serverId, network, groupId)
            database.messages().clear(serverId, network, groupId)
        }
        paths.forEach { File(it).delete() }
    }

    fun cacheSizeBytes(): Long {
        val audio = audioDirectory.walkTopDown().filter(File::isFile).sumOf(File::length)
        val connection = database.openHelper.readableDatabase
        val pages = connection.query("PRAGMA page_count").use { if (it.moveToFirst()) it.getLong(0) else 0L }
        val pageSize = connection.query("PRAGMA page_size").use { if (it.moveToFirst()) it.getLong(0) else 0L }
        return audio + pages * pageSize
    }
}

class TailToneRepository(private val database: NrlDatabase) {
    fun clips(): Flow<List<TailToneClipEntity>> = database.tailTones().observe()
    suspend fun save(clip: TailToneClipEntity) = database.tailTones().upsert(clip)
    suspend fun delete(clipId: String, network: String) = database.withTransaction {
        database.tailTones().deleteById(clipId)
        val key = "tone_${network}_id"
        if (database.settingsMetadata().get(key)?.value == clipId) database.settingsMetadata().upsert(SettingMetadataEntity(key, ""))
    }
    suspend fun select(network: String, clipId: String) = database.withTransaction {
        require(database.tailTones().observeFirstIds().contains(clipId))
        database.settingsMetadata().upsert(SettingMetadataEntity("tone_${network}_id", clipId))
    }
}

private suspend fun TailToneDao.observeFirstIds(): List<String> {
    return observe().first().map(TailToneClipEntity::id)
}
