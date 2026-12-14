package com.nrlptt.pttapp.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("ALTER TABLE call_records ADD COLUMN dmrId TEXT NOT NULL DEFAULT ''")
        database.execSQL("ALTER TABLE call_records ADD COLUMN deviceModel TEXT NOT NULL DEFAULT ''")
        database.execSQL("ALTER TABLE call_records ADD COLUMN latitude REAL")
        database.execSQL("ALTER TABLE call_records ADD COLUMN longitude REAL")
        database.execSQL("ALTER TABLE call_records ADD COLUMN serverInterconnect INTEGER NOT NULL DEFAULT 0")
    }
}

@Database(
    entities = [
        ServerEntity::class, GroupEntity::class, DeviceEntity::class,
        CallRecordEntity::class, TextMessageEntity::class, NetworkVoiceRecordEntity::class,
        TailToneClipEntity::class, PeerEntity::class, TrackPointEntity::class,
        FmoServerEntity::class, QsoRecordEntity::class, RadioIdRecordEntity::class,
        YaesuFavoriteEntity::class, SettingMetadataEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class NrlDatabase : RoomDatabase() {
    abstract fun servers(): ServerDao
    abstract fun groups(): GroupDao
    abstract fun devices(): DeviceDao
    abstract fun callRecords(): CallRecordDao
    abstract fun messages(): TextMessageDao
    abstract fun networkVoiceRecords(): NetworkVoiceRecordDao
    abstract fun tailTones(): TailToneDao
    abstract fun peers(): PeerDao
    abstract fun trackPoints(): TrackPointDao
    abstract fun fmoServers(): FmoServerDao
    abstract fun qsoRecords(): QsoRecordDao
    abstract fun radioIds(): RadioIdDao
    abstract fun yaesuFavorites(): YaesuFavoriteDao
    abstract fun settingsMetadata(): SettingsMetadataDao
}
