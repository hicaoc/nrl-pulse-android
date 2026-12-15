package com.nrlptt.pttapp.security

import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SecretStore {
    fun put(namespace: String, name: String, value: ByteArray)
    fun get(namespace: String, name: String): ByteArray?
    fun delete(namespace: String, name: String)
    fun clearNamespace(namespace: String)
}

interface SecretBackend {
    fun read(namespace: String, name: String): ByteArray?
    fun write(namespace: String, name: String, value: ByteArray)
    fun delete(namespace: String, name: String)
    fun clear(namespace: String)
}

interface SecretKeyProvider {
    val requiresRandomizedEncryption: Boolean get() = false
    fun key(): SecretKey
    fun deleteKey()
}

class SecretDecryptionException(cause: Throwable? = null) : SecurityException("Secret cannot be decrypted", cause)

class AesGcmSecretStore(
    private val backend: SecretBackend,
    private val keyProvider: SecretKeyProvider,
    private val random: SecureRandom = SecureRandom(),
) : SecretStore {
    @Synchronized
    override fun put(namespace: String, name: String, value: ByteArray) {
        val iv = if (keyProvider.requiresRandomizedEncryption) null else ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        if (iv == null) cipher.init(Cipher.ENCRYPT_MODE, keyProvider.key())
        else cipher.init(Cipher.ENCRYPT_MODE, keyProvider.key(), GCMParameterSpec(128, iv))
        val actualIv = cipher.iv
        cipher.updateAAD(aad(namespace, name))
        val encrypted = cipher.doFinal(value)
        val packed = ByteBuffer.allocate(MAGIC.size + 4 + actualIv.size + encrypted.size)
            .put(MAGIC).putInt(actualIv.size).put(actualIv).put(encrypted).array()
        backend.write(namespace, name, packed)
    }

    @Synchronized
    override fun get(namespace: String, name: String): ByteArray? {
        val packed = backend.read(namespace, name) ?: return null
        try {
            require(packed.size >= MAGIC.size + 4 + 12 + 16)
            val input = ByteBuffer.wrap(packed)
            val magic = ByteArray(MAGIC.size).also(input::get)
            require(magic.contentEquals(MAGIC))
            val ivLength = input.int
            require(ivLength == 12 && input.remaining() >= ivLength + 16)
            val iv = ByteArray(ivLength)
            input.get(iv)
            val encrypted = ByteArray(input.remaining()).also(input::get)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, keyProvider.key(), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad(namespace, name))
            return cipher.doFinal(encrypted)
        } catch (error: Throwable) {
            if (error is SecretDecryptionException) throw error
            throw SecretDecryptionException(error)
        }
    }

    override fun delete(namespace: String, name: String) = backend.delete(namespace, name)
    override fun clearNamespace(namespace: String) = backend.clear(namespace)
    private fun aad(namespace: String, name: String) = "$namespace\u0000$name".toByteArray(Charsets.UTF_8)

    private companion object {
        val MAGIC = byteArrayOf('N'.code.toByte(), 'R'.code.toByte(), 'L'.code.toByte(), 1)
    }
}

class ServerCredentialStore(private val secrets: SecretStore) {
    fun saveLogin(host: String, username: String, password: String, remember: Boolean) {
        val namespace = namespace(host)
        secrets.put(namespace, "username", username.toByteArray())
        if (remember) secrets.put(namespace, "password", password.toByteArray()) else secrets.delete(namespace, "password")
    }
    fun username(host: String): String? = secrets.get(namespace(host), "username")?.toString(Charsets.UTF_8)
    fun password(host: String): String? = secrets.get(namespace(host), "password")?.toString(Charsets.UTF_8)
    fun saveToken(host: String, token: String) = secrets.put(namespace(host), "token", token.toByteArray())
    fun token(host: String): String? = secrets.get(namespace(host), "token")?.toString(Charsets.UTF_8)
    fun clearToken(host: String) = secrets.delete(namespace(host), "token")
    fun clear(host: String) = secrets.clearNamespace(namespace(host))
    private fun namespace(host: String) = "nrl/${host.trim().lowercase(Locale.ROOT)}"
}

class FmoSecretStore(private val secrets: SecretStore) {
    private val namespace = "fmo/identity"
    fun saveDeviceId(value: ByteArray) {
        require(value.size == 6)
        secrets.put(namespace, "device-id", value)
    }
    fun deviceId(): ByteArray? = secrets.get(namespace, "device-id")
    fun saveSeed(value: ByteArray) {
        require(value.size == 32)
        secrets.put(namespace, "device-seed", value)
    }
    fun seed(): ByteArray? = secrets.get(namespace, "device-seed")
    fun saveToken(value: String) = secrets.put(namespace, "token", value.toByteArray())
    fun token(): String? = secrets.get(namespace, "token")?.toString(Charsets.UTF_8)
    fun saveCertificatePrivateKey(value: ByteArray) = secrets.put(namespace, "certificate-private-key", value)
    fun certificatePrivateKey(): ByteArray? = secrets.get(namespace, "certificate-private-key")
    fun logout() = secrets.delete(namespace, "token")
    fun deleteIdentity() = secrets.clearNamespace(namespace)
}
