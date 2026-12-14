package com.nrlptt.pttapp

import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nrlptt.pttapp.auth.OidcAuthManager
import com.nrlptt.pttapp.auth.OidcConfiguration
import com.nrlptt.pttapp.data.SettingsStore
import com.nrlptt.pttapp.model.ServerProfile
import com.nrlptt.pttapp.security.KeystoreAesGcmSecretStore
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AuthStatePersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings = SettingsStore(context)
    private val savedState = settings.load()
    private val savedRestore = settings.shouldRestoreConnection()
    private val authPreferences = context.getSharedPreferences("auth", 0)
    private val savedConsent = authPreferences.getBoolean("consent", false)
    private val host = "remember.example"

    @Before fun prepare() {
        settings.setRestoreConnection(false)
        settings.clearCredentials(host)
    }

    @After fun restore() {
        settings.clearCredentials(host)
        settings.save(savedState)
        settings.setRestoreConnection(savedRestore)
        authPreferences.edit().putBoolean("consent", savedConsent).apply()
    }

    @Test fun consentAndRememberedCredentialsSurviveColdActivityInstances() {
        authPreferences.edit().putBoolean("consent", true).commit()
        settings.save(savedState.copy(
            selectedServer = ServerProfile(id = "remember", name = "Remember", apiUrl = "http://127.0.0.1:9", udpHost = host),
            username = "remember-user",
            draftMessage = "restored-draft",
            isGuestMode = false,
        ))
        settings.saveCredentials(host, "remember-user", "remember-password", true)
        repeat(2) {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val state = ViewModelProvider(activity)[MainViewModel::class.java].state.value
                    assertTrue(state.hasAcceptedLegal)
                    assertFalse(state.isRestoring)
                    assertEquals("remember-user", state.username)
                    assertEquals("restored-draft", state.draftMessage)
                    assertEquals("remember-password", state.savedPassword)
                    assertTrue(host in state.savedLoginHosts)
                }
            }
        }
    }

    @Test fun pendingOidcRequestRetainsServerOrigin() {
        val secrets = KeystoreAesGcmSecretStore(context)
        val manager = OidcAuthManager(context, secrets, launch = {})
        manager.begin(OidcConfiguration(
            authorizationEndpoint = "https://id.example/authorize",
            tokenEndpoint = "https://id.example/token",
            issuer = "https://id.example",
            clientId = "ptt",
        ), serverOrigin = "https://api.example")
        val pending = JSONObject(secrets.get("oidc/pending", "request")!!.toString(Charsets.UTF_8))
        assertEquals("https://api.example", pending.getString("serverOrigin"))
        secrets.clearNamespace("oidc/pending")
    }
}
