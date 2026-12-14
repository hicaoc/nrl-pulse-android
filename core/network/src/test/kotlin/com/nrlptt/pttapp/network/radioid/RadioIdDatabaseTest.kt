package com.nrlptt.pttapp.network.radioid

import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RadioIdDatabaseTest {
    private lateinit var directory: File
    private lateinit var server: MockWebServer
    private var now = 1_000_000_000L
    private val databases = mutableListOf<RadioIdDatabase>()

    @Before fun setUp() {
        directory = Files.createTempDirectory("RadioIdDatabaseTest-${UUID.randomUUID()}").toFile()
        server = MockWebServer()
        server.start()
    }

    @After fun tearDown() {
        databases.forEach { it.close() }
        server.shutdown()
        directory.deleteRecursively()
    }

    @Test fun actualHeaderBuildsIndexedRecordsAndLoadsOfflineCache() = runTest {
        enqueue(200, VALID_CSV)
        val database = makeDatabase()
        database.updateNow()
        val record = database.record(1023007)!!
        assertEquals(1023007, record.id)
        assertEquals("VA3BOC", record.callsign)
        assertEquals("Hans Juergen", record.name)
        assertEquals("Cornwall", record.city)
        assertEquals("Ontario", record.state)
        assertEquals("Canada", record.country)
        assertNull(database.record(9999999))
        assertEquals(1, database.recordCount)
        assertEquals(now, database.lastUpdated)
        assertNull(database.lastError)
        assertFalse(database.isUpdating)
        val cached = makeDatabase()
        cached.updateIfStale()
        assertEquals(record, cached.record(1023007))
        assertEquals(1, cached.recordCount)
        assertEquals(1, server.requestCount)
    }

    @Test fun headerVariantsQuotedCsvUnicodeAndInvalidOrDuplicateIds() = runTest {
        val csv = "dmr id,call_sign,name,city,state,country\r\n" +
            "3100123,\"W1,ABC\",\"Zoë \"\"Trance\"\"\",\"Montréal, QC\",\"Québec\",\"Canada\"\r\n" +
            "bad,IGNORED,Bad,Bad,Bad,Bad\r\n0,IGNORED,Bad,Bad,Bad,Bad\r\n16777216,IGNORED,Bad,Bad,Bad,Bad\r\n" +
            "4600001,OLD,Old Name,Old City,Old State,Old Country\r\n4600001,\"BG7XYZ\",\"李 雷\",深圳,广东,中国\r\n"
        enqueue(200, csv)
        val database = makeDatabase()
        database.updateNow()
        assertEquals(2, database.recordCount)
        assertEquals("W1,ABC", database.record(3100123)?.callsign)
        assertEquals("Zoë \"Trance\"", database.record(3100123)?.name)
        assertEquals("Montréal, QC", database.record(3100123)?.city)
        assertEquals("Québec", database.record(3100123)?.state)
        assertEquals("BG7XYZ", database.record(4600001)?.callsign)
        assertEquals("李 雷", database.record(4600001)?.name)
        assertEquals("中国", database.record(4600001)?.country)
        assertNull(database.record(0))
    }

    @Test fun quotedMultilineAndSeparateNameColumns() = runTest {
        enqueue(200, "RADIOID,CALL,FIRSTNAME,LAST_NAME,CITY,STATE,COUNTRY\n1,K1ABC,Jean Luc,Picard,\"Line 1\nLine 2\",CA,USA\n")
        val database = makeDatabase()
        database.updateNow()
        assertEquals("Jean Luc Picard", database.record(1)?.name)
        assertEquals("Line 1\nLine 2", database.record(1)?.city)
    }

    @Test fun conditionalRequestUsesValidatorsAnd304RefreshesCacheAge() = runTest {
        enqueue(200, VALID_CSV, mapOf("ETag" to "\"v1\"", "Last-Modified" to "Wed, 01 Jan 2025 00:00:00 GMT"))
        val database = makeDatabase()
        database.updateNow()
        val firstUpdate = database.lastUpdated
        now += 8 * 24 * 60 * 60 * 1000
        enqueue(304, "")
        database.updateIfStale()
        val request = server.takeRequest()
        server.takeRequest().let { conditional ->
            assertEquals("\"v1\"", conditional.getHeader("If-None-Match"))
            assertEquals("Wed, 01 Jan 2025 00:00:00 GMT", conditional.getHeader("If-Modified-Since"))
        }
        assertEquals(now, database.lastUpdated)
        assertTrue(database.lastUpdated!! > firstUpdate!!)
        assertEquals("VA3BOC", database.record(1023007)?.callsign)
        assertEquals(1, database.recordCount)
        assertNull(database.lastError)
    }

    @Test fun freshCacheDoesNotDownloadAndStaleCacheDoes() = runTest {
        enqueue(200, VALID_CSV)
        val database = makeDatabase()
        database.updateNow()
        now += 7 * 24 * 60 * 60 * 1000 - 1
        database.updateIfStale()
        assertEquals(1, server.requestCount)
        now += 2
        enqueue(304, "")
        database.updateIfStale()
        assertEquals(2, server.requestCount)
    }

    @Test fun httpParseAndSizeFailuresPreservePreviousSnapshot() = runTest {
        enqueue(200, VALID_CSV)
        val database = makeDatabase(maximumBytes = 128)
        database.updateNow()
        val originalDate = database.lastUpdated
        val originalCsv = currentSnapshotDirectory().resolve("user.csv").readBytes()
        enqueue(503, "unavailable")
        enqueue(200, "not,a,radio,id,header\n1,2,3,4,5\n")
        enqueue(200, "A".repeat(129))
        repeat(3) {
            now++
            database.updateNow()
            assertEquals("VA3BOC", database.record(1023007)?.callsign)
            assertEquals(1, database.recordCount)
            assertEquals(originalDate, database.lastUpdated)
            assertNotNull(database.lastError)
            assertFalse(database.isUpdating)
            assertTrue(currentSnapshotDirectory().resolve("user.csv").readBytes().contentEquals(originalCsv))
        }
    }

    @Test fun offlineStaleSnapshotRemainsUsableAndTemporaryFilesAreCleaned() = runTest {
        enqueue(200, VALID_CSV)
        val database = makeDatabase()
        database.updateNow()
        val originalDate = database.lastUpdated
        directory.resolve("user.csv.tmp-interrupted").writeText("stale temporary data")
        now += 8 * 24 * 60 * 60 * 1000
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        database.updateIfStale()
        assertEquals("VA3BOC", database.record(1023007)?.callsign)
        assertEquals(originalDate, database.lastUpdated)
        assertNotNull(database.lastError)
        val files = directory.list()!!.toList()
        assertTrue("current.json" in files)
        assertTrue("snapshots" in files)
        assertTrue(files.none { ".tmp-" in it })
    }

    @Test fun successfulUpdateSwitchesGenerationAndCleansOldSnapshot() = runTest {
        enqueue(200, VALID_CSV, mapOf("ETag" to "one"))
        val database = makeDatabase()
        database.updateNow()
        val oldGeneration = currentSnapshotDirectory().name
        now += 60000
        enqueue(200, UPDATED_CSV, mapOf("ETag" to "two"))
        database.updateNow()
        assertNull(database.record(1023007))
        assertEquals("BG7XYZ", database.record(4600001)?.callsign)
        assertEquals(listOf("current.json", "snapshots"), directory.list()!!.sorted())
        val snapshot = currentSnapshotDirectory()
        assertNotEquals(oldGeneration, snapshot.name)
        assertTrue(snapshot.resolve("user.csv").isFile)
        assertTrue(snapshot.resolve("metadata.json").isFile)
        assertEquals(listOf(snapshot.name), directory.resolve("snapshots").list()!!.toList())
        val reloaded = makeDatabase()
        reloaded.updateIfStale()
        assertEquals("李 雷", reloaded.record(4600001)?.name)
        assertEquals(1, reloaded.recordCount)
        assertEquals(2, server.requestCount)
    }

    @Test fun metadataFailureAfterCsvWriteKeepsOldGenerationOnReload() = runTest {
        enqueue(200, VALID_CSV)
        val database = makeDatabase()
        database.updateNow()
        val oldGeneration = currentSnapshotDirectory().name
        now += 60000
        enqueue(200, UPDATED_CSV)
        val store = RadioIdFileStore(metadataWriter = { _, metadataFile ->
            assertTrue(metadataFile.parentFile!!.resolve("user.csv").isFile)
            throw java.io.IOException("cannot write")
        })
        val failed = makeDatabase(fileStore = store)
        failed.updateNow()
        assertEquals(oldGeneration, currentSnapshotDirectory().name)
        assertEquals("VA3BOC", failed.record(1023007)?.callsign)
        assertNull(failed.record(4600001))
        val reloaded = makeDatabase()
        reloaded.updateIfStale()
        assertEquals("VA3BOC", reloaded.record(1023007)?.callsign)
        assertNull(reloaded.record(4600001))
    }

    @Test fun manifestFailureAfterSnapshotWriteKeepsOldGenerationOnReload() = runTest {
        enqueue(200, VALID_CSV)
        val database = makeDatabase()
        database.updateNow()
        val oldGeneration = currentSnapshotDirectory().name
        now += 60000
        enqueue(200, UPDATED_CSV)
        val store = RadioIdFileStore(manifestWriter = { data, _ ->
            val generation = JSONObject(String(data)).getString("generation")
            val snapshot = directory.resolve("snapshots/$generation")
            assertTrue(snapshot.resolve("user.csv").isFile)
            assertTrue(snapshot.resolve("metadata.json").isFile)
            throw java.io.IOException("cannot write")
        })
        val failed = makeDatabase(fileStore = store)
        failed.updateNow()
        assertEquals(oldGeneration, currentSnapshotDirectory().name)
        assertEquals("VA3BOC", failed.record(1023007)?.callsign)
        assertNull(failed.record(4600001))
        val reloaded = makeDatabase()
        reloaded.updateIfStale()
        assertEquals("VA3BOC", reloaded.record(1023007)?.callsign)
        assertNull(reloaded.record(4600001))
    }

    @Test fun legacySnapshotLoadsAndMigratesAfterSuccessfulUpdate() = runTest {
        directory.mkdirs()
        directory.resolve("user.csv").writeText(VALID_CSV)
        directory.resolve("metadata.json").writeText("{\"lastUpdated\":$now,\"etag\":\"legacy\"}")
        val legacy = makeDatabase()
        legacy.updateIfStale()
        assertEquals("VA3BOC", legacy.record(1023007)?.callsign)
        assertEquals(0, server.requestCount)
        now += 60000
        enqueue(200, UPDATED_CSV)
        legacy.updateNow()
        assertFalse(directory.resolve("user.csv").exists())
        assertFalse(directory.resolve("metadata.json").exists())
        assertEquals("BG7XYZ", legacy.record(4600001)?.callsign)
        val reloaded = makeDatabase()
        reloaded.updateIfStale()
        assertEquals("BG7XYZ", reloaded.record(4600001)?.callsign)
    }

    @Test fun identityResolutionPreservesNonemptyServerCallsign() {
        val record = RadioIdRecord(1, "DBCALL", "Database Name", "City", "State", "Country")
        val identity = DmrIdentityResolver.resolve(" SERVER ", record)
        assertEquals("SERVER", identity.callsign)
        assertEquals("Database Name", identity.name)
        assertEquals("City, State, Country", identity.location)
    }

    @Test fun identityResolutionFillsBlankServerCallsignAndDirectIdOnly() {
        val record = RadioIdRecord(4600001, "BG7XYZ", "李 雷", "深圳", "广东", "中国")
        assertEquals(DmrIdentityResolver.resolve(" ", record), DmrIdentityResolver.resolve("", record))
        assertEquals("BG7XYZ", DmrIdentityResolver.resolve("", record).callsign)
        assertEquals("李 雷", DmrIdentityResolver.resolve("", record).name)
        assertEquals("深圳, 广东, 中国", DmrIdentityResolver.resolve("", record).location)
    }

    @Test fun identityResolutionWithoutRecordKeepsIdUsable() {
        val identity = DmrIdentityResolver.resolve("", null)
        assertEquals("", identity.callsign)
        assertEquals("", identity.name)
        assertEquals("", identity.location)
    }

    @Test fun customDownloadUrlIsUsedAndPersistsAcrossInstances() = runTest {
        val sourceStore = InMemoryRadioIdSourceStore()
        val database = makeDatabase(sourceStore = sourceStore)
        database.setSourceURL(server.url("/custom-user.csv").toString())
        enqueue(200, VALID_CSV)
        database.updateNow()
        assertEquals("/custom-user.csv", server.takeRequest().path)
        val restored = makeDatabase(sourceStore = sourceStore)
        assertEquals(server.url("/custom-user.csv").toString(), restored.sourceURLString)
        assertTrue(runCatching { restored.setSourceURL("not a URL") }.isFailure)
        restored.resetSourceURL()
        assertEquals(RadioIdDatabase.DEFAULT_SOURCE_URL, restored.sourceURLString)
    }

    @Test fun localCsvImportReplacesCacheAndPreservesSourceFile() = runTest {
        val source = directory.parentFile!!.resolve("RadioId-Local-${UUID.randomUUID()}.csv")
        source.writeText(UPDATED_CSV)
        try {
            val database = makeDatabase()
            database.importCsv(source)
            assertEquals("BG7XYZ", database.record(4600001)?.callsign)
            assertEquals(1, database.recordCount)
            assertEquals(now, database.lastUpdated)
            assertTrue(source.isFile)
            val reloaded = makeDatabase()
            reloaded.updateIfStale()
            assertEquals("李 雷", reloaded.record(4600001)?.name)
            assertEquals(0, server.requestCount)
        } finally { source.delete() }
    }

    @Test fun invalidLocalCsvPreservesExistingDatabase() = runTest {
        enqueue(200, VALID_CSV)
        val database = makeDatabase()
        database.updateNow()
        val originalDate = database.lastUpdated
        val source = File(directory, "invalid.csv").apply { writeText("invalid,headers\n1,2\n") }
        database.importCsv(source)
        assertEquals("VA3BOC", database.record(1023007)?.callsign)
        assertEquals(1, database.recordCount)
        assertEquals(originalDate, database.lastUpdated)
        assertNotNull(database.lastError)
    }

    @Test fun largeImportBuildsCompleteIndex() = runTest {
        val csv = buildString {
            append("RADIO_ID,CALLSIGN,FIRST_NAME,LAST_NAME,CITY,STATE,COUNTRY\n")
            for (id in 1..100000) append("$id,C$id,Name,,City,State,Country\n")
        }
        val source = directory.resolve("large.csv").apply { writeText(csv) }
        val database = makeDatabase()
        database.importCsv(source)
        assertEquals(100000, database.recordCount)
        assertEquals("C100000", database.record(100000)?.callsign)
    }

    private fun makeDatabase(
        maximumBytes: Int = 64 * 1024 * 1024,
        fileStore: RadioIdFileStore = RadioIdFileStore(),
        sourceStore: RadioIdSourceStore = InMemoryRadioIdSourceStore(),
    ) = RadioIdDatabase(
        directory = directory,
        client = OkHttpClient(),
        sourceUrl = server.url("/user.csv").toString(),
        sourceStore = sourceStore,
        now = { now },
        maximumBytes = maximumBytes,
        fileStore = fileStore,
    ).also(databases::add)

    private fun enqueue(status: Int, body: String, headers: Map<String, String> = emptyMap()) {
        val response = MockResponse().setResponseCode(status).setBody(body)
        headers.forEach { (name, value) -> response.setHeader(name, value) }
        server.enqueue(response)
    }

    private fun currentSnapshotDirectory(): File {
        val generation = JSONObject(directory.resolve("current.json").readText()).getString("generation")
        return directory.resolve("snapshots/$generation")
    }

    companion object {
        private const val VALID_CSV = "RADIO_ID,CALLSIGN,FIRST_NAME,LAST_NAME,CITY,STATE,COUNTRY\r\n1023007,VA3BOC,Hans Juergen,,Cornwall,Ontario,Canada\r\n"
        private const val UPDATED_CSV = "RADIO_ID,CALLSIGN,FIRST_NAME,LAST_NAME,CITY,STATE,COUNTRY\n4600001,BG7XYZ,李,雷,深圳,广东,中国\n"
    }
}
