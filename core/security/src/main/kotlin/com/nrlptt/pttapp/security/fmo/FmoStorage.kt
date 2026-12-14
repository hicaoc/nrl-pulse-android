package com.nrlptt.pttapp.security.fmo

import com.nrlptt.pttapp.protocol.FmoProtocol
import com.nrlptt.pttapp.security.SecretStore
import java.io.File

interface FmoSecretStorage {
    fun load(): ByteArray?
    fun save(data: ByteArray)
    fun delete()
}

class MemoryFmoSecretStorage : FmoSecretStorage {
    var savedData: ByteArray? = null
    var writeCount = 0
    var failNextSaveAfterWrite = false
    override fun load() = savedData
    override fun save(data: ByteArray) {
        savedData = data
        writeCount++
        if (failNextSaveAfterWrite) {
            failNextSaveAfterWrite = false
            throw java.io.IOException("Injected secret failure")
        }
    }
    override fun delete() { savedData = null }
}

class KeystoreFmoSecretStorage(
    private val store: SecretStore,
    private val namespace: String = "fmo/deviceKey",
    private val key: String = "seed",
) : FmoSecretStorage {
    override fun load(): ByteArray? = store.get(namespace, key)
    override fun save(data: ByteArray) = store.put(namespace, key, data)
    override fun delete() = store.delete(namespace, key)
}

interface FmoCertificateFileStorage {
    fun exists(file: File): Boolean
    fun createDirectory(file: File)
    fun setPermissions(permissions: Int, file: File)
    fun read(file: File): ByteArray
    fun write(data: ByteArray, file: File)
    fun move(source: File, destination: File)
    fun remove(file: File)
}

class FmoDefaultFileStorage : FmoCertificateFileStorage {
    override fun exists(file: File) = file.exists()
    override fun createDirectory(file: File) {
        if (!file.mkdirs() && !file.isDirectory) throw java.io.IOException("Cannot create ${file.path}")
        setPermissions(448, file)
    }
    override fun setPermissions(permissions: Int, file: File) {
        runCatching {
            file.setReadable(false, false)
            file.setWritable(false, false)
            file.setExecutable(false, false)
            file.setReadable(true, true)
            file.setWritable(true, true)
            if (permissions == 448) file.setExecutable(true, true)
        }
    }
    override fun read(file: File): ByteArray = file.readBytes()
    override fun write(data: ByteArray, file: File) {
        file.parentFile?.let(::createDirectory)
        val temporary = File(file.parentFile, ".tmp-${file.name}")
        temporary.writeBytes(data)
        setPermissions(384, temporary)
        move(temporary, file)
    }
    override fun move(source: File, destination: File) {
        try {
            if (!source.renameTo(destination)) {
                source.copyTo(destination, overwrite = true)
                source.delete()
            }
        } catch (error: Throwable) { throw java.io.IOException("Cannot move ${source.path}", error) }
    }
    override fun remove(file: File) {
        if (file.exists() && !file.deleteRecursively()) throw java.io.IOException("Cannot remove ${file.path}")
    }
}

class FmoIdentity(callsign: String, val uid: ULong) {
    val callsign = callsign.trim().uppercase()
    fun aprsCallsign(ssid: Int? = null): String {
        if (ssid == null || ssid == 0) return callsign
        require(ssid in 0..15) { "APRS SSID 必须在 0...15，当前为 $ssid" }
        return "$callsign-$ssid"
    }
    override fun equals(other: Any?) = other is FmoIdentity && callsign == other.callsign && uid == other.uid
    override fun hashCode() = 31 * callsign.hashCode() + uid.hashCode()
}

class FmoAprsConfiguration(host: String, certificateStore: FmoCertificateStore, ssid: Int?, nowSeconds: Long) {
    val identity = certificateStore.validateIdentity(nowSeconds)
    val callsign = identity.aprsCallsign(ssid)
    val passcode = FmoProtocol.aprsPasscode(callsign)
    val server = host
}
