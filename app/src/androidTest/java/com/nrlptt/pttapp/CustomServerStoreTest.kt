package com.nrlptt.pttapp

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nrlptt.pttapp.data.CustomServerStore
import com.nrlptt.pttapp.database.NrlDatabase
import com.nrlptt.pttapp.database.ServerEntity
import com.nrlptt.pttapp.model.customServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CustomServerStoreTest {
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, NrlDatabase::class.java,
    ).allowMainThreadQueries().build()
    private val store = CustomServerStore(database)

    @After fun close() = database.close()

    @Test fun customServersSurviveReloadEditAndDelete() {
        val original = customServer(null, "One", "one.example", "60050", "https://one.example")!!
        val edited = customServer(original.id, "Edited", "two.example", "60051", "http://two.example:8080")!!
        store.save(original)
        runBlocking { database.servers().upsert(ServerEntity("online", "Online", "https://online.example", "online.example", 60050)) }
        assertEquals(listOf(original), CustomServerStore(database).load())
        store.save(edited)
        assertEquals(listOf(edited), CustomServerStore(database).load())
        store.delete(edited.id)
        assertTrue(CustomServerStore(database).load().isEmpty())
        assertEquals(1, runBlocking { database.servers().count() })
    }
}
