package com.nrlptt.pttapp.security.fmo

import com.nrlptt.pttapp.protocol.FmoBase64Url
import com.nrlptt.pttapp.protocol.FmoEd25519
import com.nrlptt.pttapp.protocol.FmoProtocol
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

enum class FmoCertificateSlot(val fileName: String?) {
    USER("cert_user.json"), DEVICE_KEY(null), INTERMEDIATE("cert_int.json"), ROOT("cert_root.json")
}

enum class FmoCertErrorKind {
    INVALID_JSON, MISSING_FIELD, INVALID_CERTIFICATE, MISSING_SLOT, EXPIRED,
    DEVICE_KEY_MISMATCH, SET_MISMATCH, PRIVATE_KEY_MATERIAL, STORAGE,
}

class FmoCertificateStoreException(
    val kind: FmoCertErrorKind,
    val slot: FmoCertificateSlot? = null,
    val field: String? = null,
    message: String,
) : java.io.IOException(message)

class FmoCertificateStore(
    private val directory: File,
    private val secretStorage: FmoSecretStorage,
    private val fileStorage: FmoCertificateFileStorage = FmoDefaultFileStorage(),
) {
    var fullValidationCount = 0
        private set

    @Synchronized fun importSet(user: ByteArray, intermediate: ByteArray, root: ByteArray, deviceKey: ByteArray, nowSeconds: Long) {
        val parsed = validateSet(user, intermediate, root, deviceKey, nowSeconds)
        writeSetTransactionally(user, intermediate, root, parsed.second)
        saveValidationCache(parsed.first, user, intermediate, root)
    }

    @Synchronized fun importCertificate(slot: FmoCertificateSlot, data: ByteArray, nowSeconds: Long) {
        validateStandalone(slot, data, nowSeconds)
        clearValidationCache()
        if (slot == FmoCertificateSlot.DEVICE_KEY) {
            val seed = deviceSeed(data)
            loadIfPresent(FmoCertificateSlot.USER)?.let { user ->
                if (!userPublicKey(objectOf(user, FmoCertificateSlot.USER)).contentEquals(FmoEd25519.publicKey(seed))) {
                    fail(FmoCertErrorKind.DEVICE_KEY_MISMATCH, slot, message = "cert_devicekey 私钥与 cert_user 公钥不匹配")
                }
                checkDevicePublicKey(data, seed)
            }
            val user = loadIfPresent(FmoCertificateSlot.USER)
            val intermediate = loadIfPresent(FmoCertificateSlot.INTERMEDIATE)
            val root = loadIfPresent(FmoCertificateSlot.ROOT)
            if (user != null && intermediate != null && root != null) {
                val identity = validateSet(user, intermediate, root, data, nowSeconds).first
                prepareDirectory()
                secretStorage.save(seed)
                saveValidationCache(identity, user, intermediate, root)
                return
            }
            prepareDirectory()
            secretStorage.save(seed)
            return
        }
        val user = if (slot == FmoCertificateSlot.USER) data else loadIfPresent(FmoCertificateSlot.USER)
        val intermediate = if (slot == FmoCertificateSlot.INTERMEDIATE) data else loadIfPresent(FmoCertificateSlot.INTERMEDIATE)
        val root = if (slot == FmoCertificateSlot.ROOT) data else loadIfPresent(FmoCertificateSlot.ROOT)
        val seed = loadIfPresent(FmoCertificateSlot.DEVICE_KEY)
        if (user != null && intermediate != null && root != null && seed != null) {
            val deviceKey = JSONObject().put("seed", FmoBase64Url.encode(seed)).toString().toByteArray()
            val identity = validateSet(user, intermediate, root, deviceKey, nowSeconds).first
            writeCertificate(data, slot)
            saveValidationCache(identity, user, intermediate, root)
            return
        }
        writeCertificate(data, slot)
    }

    fun saveGeneratedDeviceSeed(seed: ByteArray) {
        require(seed.size == 32) { "invalid Ed25519 seed" }
        prepareDirectory()
        secretStorage.save(seed)
        clearValidationCache()
    }

    @Synchronized fun validateIdentity(nowSeconds: Long): FmoIdentity {
        val user = load(FmoCertificateSlot.USER)
        val intermediate = load(FmoCertificateSlot.INTERMEDIATE)
        val root = load(FmoCertificateSlot.ROOT)
        val seed = load(FmoCertificateSlot.DEVICE_KEY)
        val fingerprint = validationFingerprint(user, intermediate, root, seed)
        loadValidationCache()?.let { cached ->
            if (cached.fingerprint == fingerprint && cached.expiresAt.toLong() > nowSeconds) {
                return FmoIdentity(cached.callsign, cached.uid)
            }
        }
        val deviceKey = JSONObject().put("seed", FmoBase64Url.encode(seed)).toString().toByteArray()
        val identity = validateSet(user, intermediate, root, deviceKey, nowSeconds).first
        saveValidationCache(identity, user, intermediate, root)
        return identity
    }

    fun load(slot: FmoCertificateSlot): ByteArray {
        if (slot == FmoCertificateSlot.DEVICE_KEY) {
            val seed = try { secretStorage.load() } catch (error: Throwable) {
                fail(FmoCertErrorKind.STORAGE, slot, message = "无法读取 ${slot.name}：${error.message}")
            }
            return seed ?: fail(FmoCertErrorKind.MISSING_SLOT, slot, message = "缺少 ${slot.name}")
        }
        val file = directory.resolve(slot.fileName!!)
        if (!fileStorage.exists(file)) fail(FmoCertErrorKind.MISSING_SLOT, slot, message = "缺少 ${slot.name}")
        return try { fileStorage.read(file) } catch (error: Throwable) {
            fail(FmoCertErrorKind.STORAGE, slot, message = "无法读取 ${file.name}：${error.message}")
        }
    }

    @Synchronized fun delete(slot: FmoCertificateSlot) {
        clearValidationCache()
        if (slot == FmoCertificateSlot.DEVICE_KEY) { secretStorage.delete(); return }
        fileStorage.remove(directory.resolve(slot.fileName!!))
    }

    @Synchronized fun deleteAll() { FmoCertificateSlot.entries.forEach(::delete) }

    private fun loadIfPresent(slot: FmoCertificateSlot): ByteArray? = try { load(slot) } catch (error: FmoCertificateStoreException) {
        if (error.kind == FmoCertErrorKind.MISSING_SLOT) null else throw error
    }

    private fun prepareDirectory() = fileStorage.createDirectory(directory)

    private fun writeCertificate(data: ByteArray, slot: FmoCertificateSlot) {
        prepareDirectory()
        fileStorage.write(data, directory.resolve(slot.fileName!!))
    }

    private fun writeSetTransactionally(user: ByteArray, intermediate: ByteArray, root: ByteArray, seed: ByteArray) {
        val inputs = listOf(
            FmoCertificateSlot.USER to user,
            FmoCertificateSlot.INTERMEDIATE to intermediate,
            FmoCertificateSlot.ROOT to root,
        )
        val staging = directory.resolve(".staging-${UUID.randomUUID()}")
        val backups = mutableMapOf<FmoCertificateSlot, File>()
        val installed = mutableSetOf<FmoCertificateSlot>()
        var previousSeed: ByteArray? = null
        var secretSaveAttempted = false
        try {
            prepareDirectory()
            fileStorage.createDirectory(staging)
            inputs.forEach { (slot, data) -> fileStorage.write(data, staging.resolve(slot.fileName!!)) }
            previousSeed = secretStorage.load()
            inputs.forEach { (slot, _) ->
                val final = directory.resolve(slot.fileName!!)
                val backup = staging.resolve("backup-${slot.fileName}")
                if (fileStorage.exists(final)) {
                    fileStorage.move(final, backup)
                    backups[slot] = backup
                }
                fileStorage.move(staging.resolve(slot.fileName!!), final)
                installed += slot
            }
            secretSaveAttempted = true
            secretStorage.save(seed)
        } catch (error: Throwable) {
            val rollbackErrors = mutableListOf<String>()
            inputs.forEach { (slot, _) ->
                val final = directory.resolve(slot.fileName!!)
                if (slot in installed) runCatching { fileStorage.remove(final) }.onFailure { rollbackErrors += it.message.orEmpty() }
                backups[slot]?.let { backup ->
                    runCatching {
                        if (fileStorage.exists(final)) fileStorage.remove(final)
                        fileStorage.move(backup, final)
                    }.onFailure { rollbackErrors += it.message.orEmpty() }
                }
            }
            if (secretSaveAttempted) runCatching {
                if (previousSeed == null) secretStorage.delete() else secretStorage.save(previousSeed)
            }.onFailure { rollbackErrors += it.message.orEmpty() }
            if (rollbackErrors.isNotEmpty()) {
                fail(FmoCertErrorKind.STORAGE, message = "整套导入失败：${error.message}；回滚未完成：${rollbackErrors.joinToString()}；恢复现场在 ${staging.path}")
            }
            runCatching { fileStorage.remove(staging) }
            if (error is FmoCertificateStoreException) throw error
            fail(FmoCertErrorKind.STORAGE, message = "整套导入失败，已恢复旧证书套件：${error.message}")
        }
        try { fileStorage.remove(staging) } catch (error: Throwable) {
            fail(FmoCertErrorKind.STORAGE, message = "新证书套件已保存，但清理 staging 失败：${error.message}；路径为 ${staging.path}")
        }
    }

    private fun validateSet(user: ByteArray, intermediate: ByteArray, root: ByteArray, deviceKey: ByteArray, nowSeconds: Long): Pair<FmoIdentity, ByteArray> {
        fullValidationCount++
        validateStandalone(FmoCertificateSlot.USER, user, nowSeconds)
        validateStandalone(FmoCertificateSlot.INTERMEDIATE, intermediate, nowSeconds)
        validateStandalone(FmoCertificateSlot.ROOT, root, nowSeconds)
        validateStandalone(FmoCertificateSlot.DEVICE_KEY, deviceKey, nowSeconds)
        val userObject = objectOf(user, FmoCertificateSlot.USER)
        val intermediateObject = objectOf(intermediate, FmoCertificateSlot.INTERMEDIATE)
        val rootObject = objectOf(root, FmoCertificateSlot.ROOT)
        if (unsigned(userObject, "issuerSn", FmoCertificateSlot.USER) != unsigned(intermediateObject, "sn", FmoCertificateSlot.INTERMEDIATE)) {
            fail(FmoCertErrorKind.SET_MISMATCH, message = "cert_user.issuerSn 与 cert_int.sn 不一致")
        }
        val issuer = dictionary(intermediateObject, "issuer", FmoCertificateSlot.INTERMEDIATE, "issuer")
        if (unsigned(issuer, "sn", FmoCertificateSlot.INTERMEDIATE, "issuer.sn") != unsigned(rootObject, "sn", FmoCertificateSlot.ROOT)) {
            fail(FmoCertErrorKind.SET_MISMATCH, message = "cert_int.issuer.sn 与 cert_root.sn 不一致")
        }
        val rootKey = publicKey(dictionary(rootObject, "subject", FmoCertificateSlot.ROOT, "subject"), "publicKey", FmoCertificateSlot.ROOT, "subject.publicKey")
        val issuerKey = publicKey(issuer, "publicKey", FmoCertificateSlot.INTERMEDIATE, "issuer.publicKey")
        if (!rootKey.contentEquals(issuerKey)) fail(FmoCertErrorKind.SET_MISMATCH, message = "cert_int 的签发者公钥与 cert_root 公钥不一致")
        val seed = deviceSeed(deviceKey)
        if (!userPublicKey(userObject).contentEquals(FmoEd25519.publicKey(seed))) {
            fail(FmoCertErrorKind.DEVICE_KEY_MISMATCH, FmoCertificateSlot.DEVICE_KEY, message = "cert_devicekey 私钥与 cert_user 公钥不匹配")
        }
        checkDevicePublicKey(deviceKey, seed)
        val subject = dictionary(userObject, "subject", FmoCertificateSlot.USER, "subject")
        val callsign = string(subject, "callsign", FmoCertificateSlot.USER, "subject.callsign")
        if (callsign.isBlank()) fail(FmoCertErrorKind.INVALID_CERTIFICATE, FmoCertificateSlot.USER, message = "subject.callsign 不能为空")
        return FmoIdentity(callsign, unsigned(subject, "uid", FmoCertificateSlot.USER, "subject.uid")) to seed
    }

    private fun validateStandalone(slot: FmoCertificateSlot, data: ByteArray, nowSeconds: Long): JSONObject {
        val value = objectOf(data, slot)
        if (slot != FmoCertificateSlot.DEVICE_KEY) {
            rejectPrivateKeyMaterial(value, slot, "")
            val expires = unsigned(value, "exp", slot)
            if (expires.toLong() <= nowSeconds) fail(FmoCertErrorKind.EXPIRED, slot, "exp", "${slot.name} 已过期（exp=$expires）")
        }
        when (slot) {
            FmoCertificateSlot.USER -> {
                unsigned(value, "issuerSn", slot); unsigned(value, "iat", slot)
                val subject = dictionary(value, "subject", slot, "subject")
                string(subject, "callsign", slot, "subject.callsign")
                unsigned(subject, "uid", slot, "subject.uid")
                publicKey(subject, "publicKey", slot, "subject.publicKey")
            }
            FmoCertificateSlot.INTERMEDIATE -> {
                if (string(value, "type", slot) != "intermediateCA") fail(FmoCertErrorKind.INVALID_CERTIFICATE, slot, message = "type must be intermediateCA")
                unsigned(value, "sn", slot)
                publicKey(dictionary(value, "subject", slot, "subject"), "publicKey", slot, "subject.publicKey")
                val issuer = dictionary(value, "issuer", slot, "issuer")
                unsigned(issuer, "sn", slot, "issuer.sn")
                publicKey(issuer, "publicKey", slot, "issuer.publicKey")
            }
            FmoCertificateSlot.ROOT -> {
                if (string(value, "type", slot) != "rootCA") fail(FmoCertErrorKind.INVALID_CERTIFICATE, slot, message = "type must be rootCA")
                unsigned(value, "sn", slot)
                publicKey(dictionary(value, "subject", slot, "subject"), "publicKey", slot, "subject.publicKey")
            }
            FmoCertificateSlot.DEVICE_KEY -> {
                value.optString("type")?.takeIf(String::isNotEmpty)?.let {
                    if (it != "deviceKey") fail(FmoCertErrorKind.INVALID_CERTIFICATE, slot, message = "type must be deviceKey")
                }
                deviceSeed(data)
            }
        }
        return value
    }

    private fun objectOf(data: ByteArray, slot: FmoCertificateSlot): JSONObject = try { FmoProtocol.jsonObject(data) } catch (_: Throwable) {
        fail(FmoCertErrorKind.INVALID_JSON, slot, message = "${slot.name} 不是有效的 JSON 对象")
    }

    private fun dictionary(value: JSONObject, key: String, slot: FmoCertificateSlot, field: String = key): JSONObject {
        if (!value.has(key)) fail(FmoCertErrorKind.MISSING_FIELD, slot, field, "缺少 $field")
        return value.optJSONObject(key) ?: fail(FmoCertErrorKind.INVALID_CERTIFICATE, slot, field, "$field must be an object")
    }
    private fun string(value: JSONObject, key: String, slot: FmoCertificateSlot, field: String = key): String {
        if (!value.has(key)) fail(FmoCertErrorKind.MISSING_FIELD, slot, field, "缺少 $field")
        val item = value.opt(key)
        if (item !is String) fail(FmoCertErrorKind.INVALID_CERTIFICATE, slot, field, "$field must be a string")
        return item
    }
    private fun unsigned(value: JSONObject, key: String, slot: FmoCertificateSlot, field: String = key): ULong {
        if (!value.has(key)) fail(FmoCertErrorKind.MISSING_FIELD, slot, field, "缺少 $field")
        return try { FmoProtocol.unsigned(value, key) } catch (_: Throwable) {
            fail(FmoCertErrorKind.INVALID_CERTIFICATE, slot, field, "$field must be an unsigned integer")
        }
    }
    private fun publicKey(value: JSONObject, key: String, slot: FmoCertificateSlot, field: String = key): ByteArray {
        val text = string(value, key, slot, field)
        val data = runCatching { FmoProtocol.decodeKey(text) }.getOrNull()
        if (data == null || data.size != 32) fail(FmoCertErrorKind.INVALID_CERTIFICATE, slot, field, "$field must be a 32-byte key")
        return data
    }
    private fun userPublicKey(user: JSONObject): ByteArray =
        publicKey(dictionary(user, "subject", FmoCertificateSlot.USER, "subject"), "publicKey", FmoCertificateSlot.USER, "subject.publicKey")

    private fun deviceSeed(data: ByteArray): ByteArray {
        val value = objectOf(data, FmoCertificateSlot.DEVICE_KEY)
        val text = string(value, "seed", FmoCertificateSlot.DEVICE_KEY)
        val seed = runCatching { FmoProtocol.decodeKey(text) }.getOrNull()
        if (seed == null || seed.size != 32) fail(FmoCertErrorKind.INVALID_CERTIFICATE, FmoCertificateSlot.DEVICE_KEY, "seed", "seed must be a 32-byte Ed25519 private key")
        return seed
    }

    private fun checkDevicePublicKey(data: ByteArray, seed: ByteArray) {
        val value = objectOf(data, FmoCertificateSlot.DEVICE_KEY)
        if (!value.has("pubKey")) return
        val declared = publicKey(value, "pubKey", FmoCertificateSlot.DEVICE_KEY)
        if (!declared.contentEquals(FmoEd25519.publicKey(seed))) {
            fail(FmoCertErrorKind.DEVICE_KEY_MISMATCH, FmoCertificateSlot.DEVICE_KEY, message = "device pubKey mismatch")
        }
    }

    private fun rejectPrivateKeyMaterial(value: Any, slot: FmoCertificateSlot, path: String) {
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val childPath = if (path.isEmpty()) key else "$path.$key"
                    val normalized = key.lowercase().filter { it.code <= 127 && it.isLetterOrDigit() }
                    if ("privatekey" in normalized || "secretkey" in normalized || "seed" in normalized ||
                        normalized.startsWith("devicekey") || normalized == "secret" || normalized == "signingkey") {
                        fail(FmoCertErrorKind.PRIVATE_KEY_MATERIAL, slot, childPath, "${slot.name} 含有禁止的私钥字段 $childPath")
                    }
                    rejectPrivateKeyMaterial(value.get(key), slot, childPath)
                }
            }
            is JSONArray -> for (index in 0 until value.length()) rejectPrivateKeyMaterial(value.get(index), slot, "$path[$index]")
        }
    }

    private data class ValidationCache(val fingerprint: String, val callsign: String, val uid: ULong, val expiresAt: ULong)
    private val cacheKey = directory.absolutePath
    private fun validationFingerprint(user: ByteArray, intermediate: ByteArray, root: ByteArray, seed: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        listOf(user, intermediate, root, seed).forEach { data ->
            digest.update(java.nio.ByteBuffer.allocate(8).putLong(data.size.toLong()).array())
            digest.update(data)
        }
        return FmoBase64Url.encode(digest.digest())
    }
    private fun loadValidationCache(): ValidationCache? = runCatching {
        val json = JSONObject(validationCaches[cacheKey] ?: return null)
        ValidationCache(json.getString("fingerprint"), json.getString("callsign"), json.getLong("uid").toULong(), json.getLong("exp").toULong())
    }.getOrNull()
    private fun saveValidationCache(identity: FmoIdentity, user: ByteArray, intermediate: ByteArray, root: ByteArray) {
        val seed = loadIfPresent(FmoCertificateSlot.DEVICE_KEY) ?: return
        val cache = ValidationCache(
            validationFingerprint(user, intermediate, root, seed), identity.callsign, identity.uid,
            minOf(expiration(user), expiration(intermediate), expiration(root)),
        )
        validationCaches[cacheKey] = JSONObject().put("fingerprint", cache.fingerprint).put("callsign", cache.callsign)
            .put("uid", cache.uid.toLong()).put("exp", cache.expiresAt.toLong()).toString()
    }
    private fun clearValidationCache() { validationCaches.remove(cacheKey) }
    private fun expiration(data: ByteArray): ULong = runCatching { FmoProtocol.jsonObject(data).getLong("exp").toULong() }.getOrDefault(ULong.MAX_VALUE)

    private fun fail(kind: FmoCertErrorKind, slot: FmoCertificateSlot? = null, field: String? = null, message: String): Nothing =
        throw FmoCertificateStoreException(kind, slot, field, message)

    companion object { private val validationCaches = java.util.concurrent.ConcurrentHashMap<String, String>() }
}
