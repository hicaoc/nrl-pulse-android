package com.nrlptt.pttapp.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

interface UpsertDao<T> {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(value: T)
    @Delete suspend fun delete(value: T)
}

@Dao interface ServerDao : UpsertDao<ServerEntity> {
    @Query("SELECT COUNT(*) FROM servers") suspend fun count(): Int
    @Query("SELECT * FROM servers WHERE isCustom=1 ORDER BY name") fun observeCustom(): Flow<List<ServerEntity>>
    @Query("DELETE FROM servers WHERE id=:id AND isCustom=1") suspend fun deleteCustom(id: String)
}
@Dao interface GroupDao : UpsertDao<GroupEntity> { @Query("SELECT COUNT(*) FROM ptt_groups") suspend fun count(): Int }
@Dao interface DeviceDao : UpsertDao<DeviceEntity> { @Query("SELECT COUNT(*) FROM devices") suspend fun count(): Int }
@Dao interface NetworkVoiceRecordDao : UpsertDao<NetworkVoiceRecordEntity> { @Query("SELECT COUNT(*) FROM network_voice_records") suspend fun count(): Int }
@Dao interface TailToneDao : UpsertDao<TailToneClipEntity> {
    @Query("SELECT COUNT(*) FROM tail_tone_clips") suspend fun count(): Int
    @Query("SELECT * FROM tail_tone_clips ORDER BY createdAt") fun observe(): Flow<List<TailToneClipEntity>>
    @Query("DELETE FROM tail_tone_clips WHERE id=:id") suspend fun deleteById(id: String)
}
@Dao interface PeerDao : UpsertDao<PeerEntity> {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(values: List<PeerEntity>)
    @Query("SELECT COUNT(*) FROM peers") suspend fun count(): Int
    @Query("SELECT * FROM peers ORDER BY lastSeen DESC") suspend fun all(): List<PeerEntity>
    @Query("SELECT * FROM peers WHERE network = :network ORDER BY lastSeen DESC") suspend fun byNetwork(network: String): List<PeerEntity>
    @Query("DELETE FROM peers WHERE favorite = 0 AND id != 'self' AND lastSeen < :cutoffMs") suspend fun pruneExpired(cutoffMs: Long)
    @Query("DELETE FROM peers WHERE favorite = 0 AND id != 'self' AND network = :network AND lastSeen < :cutoffMs") suspend fun pruneExpiredForNetwork(network: String, cutoffMs: Long)
    @Query("DELETE FROM peers WHERE favorite = 0 AND id != 'self' AND id NOT IN (SELECT id FROM peers WHERE favorite = 0 AND id != 'self' ORDER BY lastSeen DESC LIMIT :keep)") suspend fun pruneOverflow(keep: Int)
    @Query("DELETE FROM peers WHERE favorite = 0 AND id != 'self' AND network = :network AND id NOT IN (SELECT id FROM peers WHERE favorite = 0 AND id != 'self' AND network = :network ORDER BY lastSeen DESC LIMIT :keep)") suspend fun pruneOverflowForNetwork(network: String, keep: Int)
    @Query("DELETE FROM peers") suspend fun clear()
}
@Dao interface TrackPointDao : UpsertDao<TrackPointEntity> {
    @Query("SELECT COUNT(*) FROM track_points") suspend fun count(): Int
    @Query("SELECT * FROM track_points WHERE peerId=:peerId ORDER BY timestamp") fun observe(peerId: String): Flow<List<TrackPointEntity>>
    @Query("SELECT * FROM track_points ORDER BY timestamp") suspend fun all(): List<TrackPointEntity>
    @Query("DELETE FROM track_points WHERE timestamp < :cutoffMs") suspend fun pruneExpired(cutoffMs: Long)
    @Query("DELETE FROM track_points WHERE peerId=:peerId") suspend fun clear(peerId: String)
    @Query("DELETE FROM track_points") suspend fun clearAll()
}
@Dao interface FmoServerDao : UpsertDao<FmoServerEntity> { @Query("SELECT COUNT(*) FROM fmo_servers") suspend fun count(): Int }
@Dao interface QsoRecordDao : UpsertDao<QsoRecordEntity> { @Query("SELECT COUNT(*) FROM qso_records") suspend fun count(): Int }
@Dao interface RadioIdDao : UpsertDao<RadioIdRecordEntity> {
    @Query("SELECT COUNT(*) FROM radio_id_records") suspend fun count(): Int
    @Query("SELECT * FROM radio_id_records WHERE dmrId=:id") suspend fun find(id: Int): RadioIdRecordEntity?
}
@Dao interface YaesuFavoriteDao : UpsertDao<YaesuFavoriteEntity> { @Query("SELECT COUNT(*) FROM yaesu_favorites") suspend fun count(): Int }
@Dao interface SettingsMetadataDao : UpsertDao<SettingMetadataEntity> {
    @Query("SELECT COUNT(*) FROM settings_metadata") suspend fun count(): Int
    @Query("SELECT * FROM settings_metadata WHERE key=:key") suspend fun get(key: String): SettingMetadataEntity?
}

@Dao
interface CallRecordDao : UpsertDao<CallRecordEntity> {
    @Query("SELECT COUNT(*) FROM call_records") suspend fun count(): Int
    @Query("SELECT * FROM call_records WHERE id=:id") suspend fun get(id: String): CallRecordEntity?
    @Query("SELECT * FROM call_records WHERE (:serverId IS NULL OR serverId=:serverId) AND (:network IS NULL OR network=:network) AND (:groupId IS NULL OR groupId=:groupId) ORDER BY startedAt DESC")
    fun observe(serverId: String?, network: String?, groupId: Int?): Flow<List<CallRecordEntity>>
    @Query("SELECT audioFile FROM call_records WHERE (:serverId IS NULL OR serverId=:serverId) AND (:network IS NULL OR network=:network) AND (:groupId IS NULL OR groupId=:groupId) AND audioFile IS NOT NULL")
    suspend fun scopedAudioFiles(serverId: String?, network: String?, groupId: Int?): List<String>
    @Query("DELETE FROM call_records WHERE (:serverId IS NULL OR serverId=:serverId) AND (:network IS NULL OR network=:network) AND (:groupId IS NULL OR groupId=:groupId)")
    suspend fun clear(serverId: String?, network: String?, groupId: Int?)
    @Query("DELETE FROM call_records WHERE network=:network AND id NOT IN (SELECT id FROM call_records WHERE network=:network ORDER BY startedAt DESC LIMIT :keep)")
    suspend fun prune(network: String, keep: Int)
    @Query("SELECT audioFile FROM call_records WHERE network=:network AND audioFile IS NOT NULL AND id NOT IN (SELECT id FROM call_records WHERE network=:network ORDER BY startedAt DESC LIMIT :keep)")
    suspend fun overflowAudioFiles(network: String, keep: Int): List<String>
}

@Dao
interface TextMessageDao : UpsertDao<TextMessageEntity> {
    @Query("SELECT COUNT(*) FROM text_messages") suspend fun count(): Int
    @Query("SELECT * FROM text_messages WHERE (:serverId IS NULL OR serverId=:serverId) AND (:network IS NULL OR network=:network) AND (:groupId IS NULL OR groupId=:groupId) ORDER BY timestamp")
    fun observe(serverId: String?, network: String?, groupId: Int?): Flow<List<TextMessageEntity>>
    @Query("DELETE FROM text_messages WHERE (:serverId IS NULL OR serverId=:serverId) AND (:network IS NULL OR network=:network) AND (:groupId IS NULL OR groupId=:groupId)")
    suspend fun clear(serverId: String?, network: String?, groupId: Int?)
}
