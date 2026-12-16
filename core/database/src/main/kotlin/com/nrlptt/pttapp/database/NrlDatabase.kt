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

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("ALTER TABLE peers ADD COLUMN hasLocation INTEGER NOT NULL DEFAULT 1")
        database.execSQL("ALTER TABLE peers ADD COLUMN uid INTEGER NOT NULL DEFAULT 0")
        database.execSQL("ALTER TABLE peers ADD COLUMN name TEXT NOT NULL DEFAULT ''")
        database.execSQL("ALTER TABLE peers ADD COLUMN country TEXT NOT NULL DEFAULT ''")
        database.execSQL("ALTER TABLE peers ADD COLUMN subtype TEXT NOT NULL DEFAULT ''")
        database.execSQL("ALTER TABLE peers ADD COLUMN rig TEXT NOT NULL DEFAULT ''")
        database.execSQL("ALTER TABLE peers ADD COLUMN antenna TEXT NOT NULL DEFAULT ''")
        database.execSQL("ALTER TABLE peers ADD COLUMN frequencyMHz REAL")
        database.execSQL("ALTER TABLE peers ADD COLUMN height INTEGER")
        database.execSQL("ALTER TABLE peers ADD COLUMN statusText TEXT NOT NULL DEFAULT ''")
        database.execSQL("ALTER TABLE peers ADD COLUMN deviceKind TEXT NOT NULL DEFAULT ''")
        database.execSQL("ALTER TABLE peers ADD COLUMN symbol TEXT NOT NULL DEFAULT ''")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_peers_network_lastSeen ON peers(network, lastSeen)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_peers_callsign ON peers(callsign)")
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
    version = 3,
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
