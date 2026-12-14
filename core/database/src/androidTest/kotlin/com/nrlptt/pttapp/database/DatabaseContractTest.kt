package com.nrlptt.pttapp.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DatabaseContractTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: NrlDatabase
    private lateinit var audioDirectory: File

    @Before fun open() {
        database = Room.inMemoryDatabaseBuilder(context, NrlDatabase::class.java).allowMainThreadQueries().build()
        audioDirectory = File(context.cacheDir, "test-audio-${System.nanoTime()}").apply { mkdirs() }
    }

    @After fun close() {
        runCatching { database.close() }
        audioDirectory.deleteRecursively()
    }

    @Test fun everyProductionEntityPersists() = runTest {
        database.servers().upsert(ServerEntity("s", "Server", "https://example", "udp.example", 60050))
        database.groups().upsert(GroupEntity("s", "NRL", 7, "Group"))
        database.devices().upsert(DeviceEntity("s", "NRL", "N0CALL"))
        database.callRecords().upsert(CallRecordEntity("r", "N0CALL", startedAt = 1))
        database.messages().upsert(TextMessageEntity("m", "N0CALL", "hello", 1))
        database.networkVoiceRecords().upsert(NetworkVoiceRecordEntity("v", "NRL", "N0CALL", 1))
        database.tailTones().upsert(TailToneClipEntity("t", "Tone", "CW", "CQ"))
        database.peers().upsert(PeerEntity("p", "NRL", "N0CALL", 1.0, 2.0))
        database.trackPoints().upsert(TrackPointEntity(peerId = "p", timestamp = 1, latitude = 1.0, longitude = 2.0))
        database.fmoServers().upsert(FmoServerEntity("f", "FMO", "mqtt.example", 1883))
        database.qsoRecords().upsert(QsoRecordEntity("q", "f", "N0CALL", "N1CALL", 1))
        database.radioIds().upsert(RadioIdRecordEntity(460001, "N0CALL"))
        database.yaesuFavorites().upsert(YaesuFavoriteEntity("y", "20m", 14_074_000))
        database.settingsMetadata().upsert(SettingMetadataEntity("setting", "value"))
        assertEquals(1, database.servers().count())
        assertEquals(1, database.groups().count())
        assertEquals(1, database.devices().count())
        assertEquals(1, database.callRecords().count())
        assertEquals(1, database.messages().count())
        assertEquals(1, database.networkVoiceRecords().count())
        assertEquals(1, database.tailTones().count())
        assertEquals(1, database.peers().count())
        assertEquals(1, database.trackPoints().count())
        assertEquals(1, database.fmoServers().count())
        assertEquals(1, database.qsoRecords().count())
        assertEquals(1, database.radioIds().count())
        assertEquals(1, database.yaesuFavorites().count())
        assertEquals(1, database.settingsMetadata().count())
    }

    @Test fun dmrAndFmoHistoriesKeepOnlyThirtyNewestRecords() = runTest {
        val repository = HistoryRepository(database, audioDirectory)
        repeat(35) { index ->
            repository.save(CallRecordEntity("dmr-$index", "N0CALL", startedAt = index.toLong(), network = "DMR"))
            repository.save(CallRecordEntity("fmo-$index", "N0CALL", startedAt = index.toLong(), network = "FMO"))
            repository.save(CallRecordEntity("nrl-$index", "N0CALL", startedAt = index.toLong(), network = "NRL"))
        }
        assertEquals(30, repository.records(network = "DMR").first().size)
        assertEquals(30, repository.records(network = "FMO").first().size)
        assertEquals(35, repository.records(network = "NRL").first().size)
        assertEquals("dmr-34", repository.records(network = "DMR").first().first().id)
    }

    @Test fun scopedClearDeletesAudioOnlyAfterDatabaseCommit() = runTest {
        val repository = HistoryRepository(database, audioDirectory)
        val target = CallRecordEntity("target", "N0CALL", startedAt = 1, serverId = "s", groupId = 7)
        val other = CallRecordEntity("other", "N0CALL", startedAt = 2, serverId = "s", groupId = 8)
        repository.save(target, byteArrayOf(1, 2, 3))
        repository.save(other, byteArrayOf(4))
        val targetFile = repository.records(serverId = "s", groupId = 7).first().single().audioFile!!.let(::File)
        val otherFile = repository.records(serverId = "s", groupId = 8).first().single().audioFile!!.let(::File)
        repository.clear(serverId = "s", network = "NRL", groupId = 7)
        assertFalse(targetFile.exists())
        assertTrue(otherFile.exists())
        assertEquals(listOf("other"), repository.records(serverId = "s").first().map { it.id })
        database.close()
        runCatching { repository.clear(serverId = "s", network = "NRL", groupId = 8) }
        assertTrue("Failed database work must leave audio untouched", otherFile.exists())
    }

    @Test fun duplicateIdsReplaceWithoutDuplicatingHistory() = runTest {
        val repository = HistoryRepository(database, audioDirectory)
        repository.save(CallRecordEntity("same", "FIRST", startedAt = 1))
        repository.save(CallRecordEntity("same", "SECOND", startedAt = 2))
        assertEquals(1, repository.records().first().size)
        assertEquals("SECOND", repository.records().first().single().callsign)
        assertTrue(repository.cacheSizeBytes() > 0)
    }
}
