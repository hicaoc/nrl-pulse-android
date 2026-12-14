package com.nrlptt.pttapp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nrlptt.pttapp.data.HistoryStore
import com.nrlptt.pttapp.data.LegacySnapshotRepository
import com.nrlptt.pttapp.data.SettingsStore
import com.nrlptt.pttapp.data.TailToneStore
import com.nrlptt.pttapp.model.*
import java.io.File
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LegacyMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() = clearData()

    @After
    fun tearDown() = clearData()

    @Test
    fun versionedSnapshotRestoresSettingsHistoryAndToneAudio() {
        val state = AppUiState(
            selectedNetwork = NetworkMode.DMR,
            callsign = "BG4HAM", ssid = 68, isGuestMode = true,
            dmr = DmrConfiguration(callsign = "BG4HAM", dmrId = 4601001, slot1Talkgroup = 4602),
            fmoCallsign = "BG4HAM", fmoSsid = 7,
            blockedCallsigns = setOf("BAD1", "BAD2"),
        )
        SettingsStore(context).save(state)
        val record = CallRecord(callsign = "BG4HAM", startedAt = 123, durationSeconds = 2.5)
        val message = ChatMessage(sender = "N0CALL", text = "CQ", timestamp = 456, isSelf = true)
        HistoryStore(context).save(listOf(record), listOf(message))
        val clip = TailToneStore(context).savePcm(shortArrayOf(1, -2, 300, -400), "Legacy")
        TailToneStore(context).save(listOf(clip))
        val repository = LegacySnapshotRepository(context)

        val snapshot = repository.exportSnapshot()
        assertTrue(snapshot.isDirectory)
        assertEquals(1, JSONObject(File(snapshot, "manifest.json").readText()).getInt("version"))
        clearData(deleteMigrations = false)

        repository.importSnapshot(snapshot)

        val restored = SettingsStore(context).load()
        assertEquals(NetworkMode.DMR, restored.selectedNetwork)
        assertEquals("BG4HAM", restored.callsign)
        assertEquals(68, restored.ssid)
        assertEquals(4602, restored.dmr.slot1Talkgroup)
        assertEquals(setOf("BAD1", "BAD2"), restored.blockedCallsigns)
        assertEquals(record, HistoryStore(context).loadRecords().single())
        assertEquals(message, HistoryStore(context).loadMessages().single())
        val restoredClip = TailToneStore(context).load().first { it.id == clip.id }
        assertTrue(TailToneStore(context).readPcm(restoredClip)?.contentEquals(shortArrayOf(1, -2, 300, -400)) == true)
    }

    @Test
    fun toneLibraryPersistsBuiltInChangesAndUniqueAudioIds() {
        val store = TailToneStore(context)
        val defaults = TailToneClip.builtins()
        val edited = defaults.first().copy(value = "ABCD")
        store.save(listOf(edited) + defaults.drop(1))
        assertEquals("ABCD", TailToneStore(context).load().first { it.id == edited.id }.value)
        store.save(defaults.drop(1))
        assertTrue(TailToneStore(context).load().none { it.id == edited.id })
        val first = store.savePcm(shortArrayOf(1, 2), "One")
        val second = store.savePcm(shortArrayOf(3, 4), "Two")
        assertTrue(first.id != second.id)
        store.save(listOf(first, second))
        store.deleteAudio(first)
        assertTrue(store.readPcm(first) == null)
        assertTrue(store.readPcm(second)?.contentEquals(shortArrayOf(3, 4)) == true)
    }

    @Test
    fun corruptedSnapshotDoesNotOverwriteExistingSettings() {
        SettingsStore(context).save(AppUiState(callsign = "KEEP"))
        val snapshot = LegacySnapshotRepository(context).exportSnapshot()
        File(snapshot, "manifest.json").writeText("{broken")

        val result = runCatching { LegacySnapshotRepository(context).importSnapshot(snapshot) }

        assertTrue(result.isFailure)
        assertEquals("KEEP", SettingsStore(context).load().callsign)
    }

    private fun clearData(deleteMigrations: Boolean = true) {
        context.getSharedPreferences("nrl_settings", Context.MODE_PRIVATE).edit().clear().commit()
        val directories = if (deleteMigrations) listOf("history", "tail-tones", "migrations") else listOf("history", "tail-tones")
        directories.forEach {
            File(context.filesDir, it).deleteRecursively()
        }
    }
}
