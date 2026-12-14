package com.nrlptt.pttapp.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class KeystoreAesGcmSecretStore(
    context: Context,
    root: File = File(context.noBackupFilesDir, "secrets"),
    alias: String = "nrl-secret-master-v1",
) : SecretStore by AesGcmSecretStore(FileSecretBackend(root), AndroidSecretKeyProvider(alias)) {
    companion object {
        fun deleteKey(alias: String) {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            store.deleteEntry(alias)
        }
    }
}

class AndroidSecretKeyProvider(private val alias: String) : SecretKeyProvider {
    override val requiresRandomizedEncryption = true
    @Synchronized
    override fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    override fun deleteKey() = KeystoreAesGcmSecretStore.deleteKey(alias)
}

class FileSecretBackend(private val root: File) : SecretBackend {
    @Synchronized
    override fun read(namespace: String, name: String): ByteArray? = file(namespace, name).takeIf(File::isFile)?.readBytes()

    @Synchronized
    override fun write(namespace: String, name: String, value: ByteArray) {
        val file = file(namespace, name)
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, "${file.name}.tmp")
        temporary.writeBytes(value)
        if (!temporary.renameTo(file)) {
            temporary.copyTo(file, overwrite = true)
            temporary.delete()
        }
    }

    @Synchronized
    override fun delete(namespace: String, name: String) { file(namespace, name).delete() }
    @Synchronized
    override fun clear(namespace: String) { File(root, digest(namespace)).deleteRecursively() }
    private fun file(namespace: String, name: String) = File(File(root, digest(namespace)), "${digest(name)}.bin")
    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }
}
