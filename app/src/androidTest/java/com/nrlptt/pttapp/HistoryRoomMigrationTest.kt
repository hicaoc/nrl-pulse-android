package com.nrlptt.pttapp

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nrlptt.pttapp.data.HistoryStore
import com.nrlptt.pttapp.database.NrlDatabase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class HistoryRoomMigrationTest {
    @Test fun legacyJsonImportsAndSubsequentWritesUseRoom() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.filesDir, "history").apply { mkdirs() }
        val recordsFile = File(directory, "records.json")
        val messagesFile = File(directory, "messages.json")
        val oldRecords = if (recordsFile.exists()) recordsFile.readBytes() else null
        val oldMessages = if (messagesFile.exists()) messagesFile.readBytes() else null
        val database = Room.inMemoryDatabaseBuilder(context, NrlDatabase::class.java).build()
        try {
            recordsFile.writeText("[{\"id\":\"legacy\",\"callsign\":\"N0CALL\",\"startedAt\":123,\"duration\":2.0,\"transcript\":\"old\"}]")
            messagesFile.writeText("[{\"id\":\"message\",\"sender\":\"N0CALL\",\"text\":\"hello\",\"timestamp\":124}]")
            val store = HistoryStore(context, database)
            val records = store.loadRecords()
            assertEquals(1, records.size)
            assertEquals("old", records.single().transcript)
            assertEquals(1, store.loadMessages().size)
            store.save(records.map { it.copy(transcript = "new") }, store.loadMessages())
            assertEquals("new", HistoryStore(context, database).loadRecords().single().transcript)
            assertEquals(1, database.callRecords().count())
            assertEquals(1, database.messages().count())
            assertEquals(true, recordsFile.exists())
        } finally {
            database.close()
            if (oldRecords == null) recordsFile.delete() else recordsFile.writeBytes(oldRecords)
            if (oldMessages == null) messagesFile.delete() else messagesFile.writeBytes(oldMessages)
        }
    }
}
