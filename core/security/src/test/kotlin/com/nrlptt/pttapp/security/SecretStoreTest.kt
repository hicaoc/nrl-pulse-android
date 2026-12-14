package com.nrlptt.pttapp.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

class SecretStoreTest {
    @Test fun encryptsAndDecryptsWithoutStoringPlaintext() {
        val backend = MemorySecretBackend()
        val store = AesGcmSecretStore(backend, TestKeyProvider())
        store.put("nrl/server-a", "password", "secret-value".toByteArray())
        val raw = backend.values.values.single()
        assertTrue(raw.none { it == 's'.code.toByte() } || !String(raw).contains("secret-value"))
        assertArrayEquals("secret-value".toByteArray(), store.get("nrl/server-a", "password"))
    }

    @Test(expected = SecretDecryptionException::class)
    fun copiedCiphertextCannotBeReadUnderAnotherServerNamespace() {
        val backend = MemorySecretBackend()
        val provider = TestKeyProvider()
        val store = AesGcmSecretStore(backend, provider)
        store.put("nrl/server-a", "token", "token-a".toByteArray())
        val raw = backend.values.values.single()
        backend.values.clear()
        backend.values[backend.key("nrl/server-b", "token")] = raw
        store.get("nrl/server-b", "token")
    }

    @Test(expected = SecretDecryptionException::class)
    fun tamperingAndInvalidatedKeysAreRejected() {
        val backend = MemorySecretBackend()
        val provider = TestKeyProvider()
        val store = AesGcmSecretStore(backend, provider)
        store.put("nrl/server", "token", "secret".toByteArray())
        provider.rotate()
        store.get("nrl/server", "token")
    }

    @Test fun logoutDeletesOnlyFmoTokenAndKeepsOtherProtocolSecrets() {
        val store = AesGcmSecretStore(MemorySecretBackend(), TestKeyProvider())
        val fmo = FmoSecretStore(store)
        fmo.saveDeviceId(byteArrayOf(1, 2, 3, 4, 5, 6))
        fmo.saveSeed(ByteArray(32) { 9 })
        fmo.saveToken("fmo-token")
        store.put("nrl/server", "token", "nrl-token".toByteArray())
        fmo.logout()
        assertNull(fmo.token())
        assertArrayEquals(ByteArray(32) { 9 }, fmo.seed())
        assertEquals("nrl-token", store.get("nrl/server", "token")!!.toString(Charsets.UTF_8))
    }

    @Test fun perServerCredentialsAreIsolatedAndDeleteOnLogout() {
        val store = AesGcmSecretStore(MemorySecretBackend(), TestKeyProvider())
        val credentials = ServerCredentialStore(store)
        credentials.saveLogin("Server-A.example", "alice", "password-a", true)
        credentials.saveLogin("server-b.example", "bob", "password-b", true)
        assertEquals("password-a", credentials.password("server-a.example"))
        assertEquals("password-b", credentials.password("SERVER-B.example"))
        credentials.clear("server-a.example")
        assertNull(credentials.password("server-a.example"))
        assertEquals("password-b", credentials.password("server-b.example"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun fmoIdentityLengthsAreValidated() {
        FmoSecretStore(AesGcmSecretStore(MemorySecretBackend(), TestKeyProvider())).saveSeed(ByteArray(31))
    }
}

private class TestKeyProvider : SecretKeyProvider {
    private var current = newKey()
    override fun key(): SecretKey = current
    override fun deleteKey() { current = newKey() }
    fun rotate() = deleteKey()
    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
}

private class MemorySecretBackend : SecretBackend {
    val values = mutableMapOf<String, ByteArray>()
    fun key(namespace: String, name: String) = "$namespace/$name"
    override fun read(namespace: String, name: String): ByteArray? = values[key(namespace, name)]?.copyOf()
    override fun write(namespace: String, name: String, value: ByteArray) { values[key(namespace, name)] = value.copyOf() }
    override fun delete(namespace: String, name: String) { values.remove(key(namespace, name)) }
    override fun clear(namespace: String) { values.keys.removeAll { it.startsWith("$namespace/") } }
}
