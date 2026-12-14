package com.nrlptt.pttapp.location

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nrlptt.pttapp.database.NrlDatabase
import com.nrlptt.pttapp.model.LocationPeer
import com.nrlptt.pttapp.model.NetworkMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocationRepositoryTest {
    @Test fun peersAndTracksSurviveRepositoryRecreationAndClearScopedTrack() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, NrlDatabase::class.java).build()
        try {
            val repository = LocationRepository(database)
            val peer = LocationPeer("p1", "N0CALL-1", 32.0, 118.0, NetworkMode.NRL, favorite = true)
            repository.savePeer(peer)
            repository.appendTrack("p1", TrackSample(32.0, 118.0, 1000), NetworkMode.NRL)
            repository.appendTrack("p1", TrackSample(32.1, 118.1, 2000), NetworkMode.NRL)
            repository.appendTrack("p2", TrackSample(33.0, 119.0, 3000), NetworkMode.NRL)
            val restored = LocationRepository(database)
            assertEquals("N0CALL-1", restored.loadPeers().single().callsign)
            assertEquals(2, restored.loadTracks().getValue("p1").size)
            restored.clearTrack("p1")
            assertEquals(setOf("p2"), restored.loadTracks().keys)
        } finally { database.close() }
    }
}
