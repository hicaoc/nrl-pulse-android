package com.nrlptt.pttapp.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NrlDatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(), NrlDatabase::class.java,
        emptyList(), FrameworkSQLiteOpenHelperFactory(),
    )

    @Test fun recordMetadataUpgradePreservesExistingRows() {
        helper.createDatabase("record-migration", 1).apply {
            execSQL("INSERT INTO call_records (id, callsign, ssid, startedAt, durationSeconds, codec, network, serverId, groupId, qth, deviceName, audioFile, transcript, self) VALUES ('r', 'N0CALL', 1, 123, 2.0, 'G.711', 'NRL', 'server', 7, '', '', NULL, NULL, 0)")
            close()
        }
        helper.runMigrationsAndValidate("record-migration", 2, true, MIGRATION_1_2).apply {
            query("SELECT callsign, dmrId, deviceModel, latitude, longitude, serverInterconnect FROM call_records WHERE id = 'r'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("N0CALL", cursor.getString(0))
                assertEquals("", cursor.getString(1))
                assertEquals("", cursor.getString(2))
                assertEquals(true, cursor.isNull(3))
                assertEquals(true, cursor.isNull(4))
                assertEquals(0, cursor.getInt(5))
            }
            close()
        }
    }
}
