package com.nrlptt.pttapp

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nrlptt.pttapp.data.SettingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsSecretMigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("nrl_settings", 0)
    private var backup = emptyMap<String, Any?>()

    @Before fun savePreferences() { backup = preferences.all }
    @After fun restorePreferences() {
        preferences.edit().clear().commit()
        preferences.edit().apply {
            backup.forEach { (key, value) ->
                when (value) {
                    is String -> putString(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
        }.commit()
    }

    @Test fun resumePreferenceRoundTrips() {
        val store = SettingsStore(context)
        assertFalse(store.shouldRestoreConnection())
        store.setRestoreConnection(true)
        assertTrue(SettingsStore(context).shouldRestoreConnection())
        store.setRestoreConnection(false)
        assertFalse(SettingsStore(context).shouldRestoreConnection())
    }

    @Test fun plaintextSecretsMigrateAndAreRemoved() {
        preferences.edit().clear()
            .putString("token_migration.example", "token-value")
            .putString("password_migration.example", "password-value")
            .putString("dmr_password", "dmr-secret")
            .commit()
        val store = SettingsStore(context)
        assertEquals("token-value", store.token("migration.example"))
        assertEquals("password-value", store.password("migration.example"))
        assertEquals("dmr-secret", store.load().dmr.password)
        assertFalse(preferences.contains("token_migration.example"))
        assertFalse(preferences.contains("password_migration.example"))
        assertFalse(preferences.contains("dmr_password"))
        store.saveToken("migration.example", null)
        store.saveCredentials("migration.example", "", "", false)
        store.save(store.load().copy(dmr = store.load().dmr.copy(password = "new-secret")))
        assertEquals("new-secret", SettingsStore(context).load().dmr.password)
    }
}
