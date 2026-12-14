package com.nrlptt.pttapp.auth

import com.nrlptt.pttapp.security.AesGcmSecretStore
import com.nrlptt.pttapp.security.SecretBackend
import com.nrlptt.pttapp.security.SecretKeyProvider
import com.nrlptt.pttapp.security.ServerCredentialStore
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator

class AuthRepositoryTest {
    private val backend = MemoryBackend()
    private val secrets = AesGcmSecretStore(backend, object : SecretKeyProvider {
        private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        override fun key() = key
        override fun deleteKey() {}
    })
    private val storage = MemoryAuthStorage()
    private var password = "password"
    private val repository = AuthRepository({ host ->
        com.nrlptt.pttapp.network.api.NrlManagementRepository({ operation, body ->
            assertEquals(com.nrlptt.pttapp.network.api.NrlOperation.USER_LOGIN, operation)
            assertEquals(password, body.getString("password"))
            com.nrlptt.pttapp.network.api.ApiResponse(20000, JSONObject().put("data", JSONObject().put("token", "token-$host")))
        })
    }, ServerCredentialStore(secrets), storage)

    @Test fun loginRequiresConsentAndRestoresRememberedSession() = runTest {
        assertTrue(runCatching { repository.login("a.example", "alice", password, true) }.isFailure)
        storage.consent = true
        repository.login("a.example", "alice", password, true)
        assertEquals("token-a.example", repository.session.value?.token)
        val restored = AuthRepository(repository.clients, repository.credentials, storage)
        restored.restore("a.example")
        assertEquals("alice", restored.session.value?.username)
        assertEquals("password", repository.credentials.password("a.example"))
    }

    @Test fun logoutClearsOnlySelectedServerAndGuestRestores() = runTest {
        storage.consent = true
        repository.login("a.example", "alice", password, true)
        repository.login("b.example", "bob", password, true)
        repository.logout("a.example")
        assertNull(repository.credentials.token("a.example"))
        assertEquals("token-b.example", repository.credentials.token("b.example"))
        repository.guest("b.example", "N0CALL", 7)
        val restored = AuthRepository(repository.clients, repository.credentials, storage)
        restored.restore("b.example")
        assertEquals(true, restored.session.value?.guest)
        assertEquals("N0CALL", restored.session.value?.username)
        assertEquals(7, restored.session.value?.ssid)
    }

    @Test fun tokenExpiryKeepsRememberedLoginButRequiresAuthentication() = runTest {
        storage.consent = true
        repository.login("a.example", "alice", password, true)
        repository.expire("a.example")
        assertNull(repository.session.value)
        assertNull(repository.credentials.token("a.example"))
        assertEquals("password", repository.credentials.password("a.example"))
    }
}

private class MemoryBackend : SecretBackend {
    private val values = mutableMapOf<String, ByteArray>()
    override fun read(namespace: String, name: String) = values["$namespace/$name"]?.copyOf()
    override fun write(namespace: String, name: String, value: ByteArray) { values["$namespace/$name"] = value.copyOf() }
    override fun delete(namespace: String, name: String) { values.remove("$namespace/$name") }
    override fun clear(namespace: String) { values.keys.removeAll { it.startsWith("$namespace/") } }
}

private class MemoryAuthStorage : AuthStorage {
    var consent = false
    private var guest: AuthSession? = null
    override fun isConsentAccepted() = consent
    override fun acceptConsent() { consent = true }
    override fun guest() = guest
    override fun saveGuest(session: AuthSession) { guest = session }
    override fun clearGuest() { guest = null }
}
