package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.protocol.FmoBase64Url
import com.nrlptt.pttapp.protocol.FmoCborValue
import com.nrlptt.pttapp.protocol.FmoEd25519
import com.nrlptt.pttapp.security.fmo.FmoCertificateSlot
import com.nrlptt.pttapp.security.fmo.FmoCertificateStore
import com.nrlptt.pttapp.security.fmo.FmoCertificateStoreException
import com.nrlptt.pttapp.security.fmo.FmoCertErrorKind
import com.nrlptt.pttapp.security.fmo.FmoIdentity
import com.nrlptt.pttapp.security.fmo.FmoSecretStorage
import java.security.MessageDigest
import java.security.SecureRandom
import org.json.JSONObject

enum class FmoActivationErrorKind {
    MISSING_TOKEN, INVALID_REQUEST, INVALID_DEVICE_ID, INVALID_DEVICE_KEY,
    INVALID_RESPONSE, ROOT_FETCH, HTTP, BIND_SERVER, SERVER,
}

class FmoActivationException(
    val kind: FmoActivationErrorKind,
    val status: Int = 0,
    val code: Int = -1,
    message: String,
) : java.io.IOException(message) {
    val requiresAuthentication get() = kind == FmoActivationErrorKind.MISSING_TOKEN ||
        (kind == FmoActivationErrorKind.HTTP && status in listOf(401, 403)) ||
        (kind == FmoActivationErrorKind.BIND_SERVER && code in listOf(401, 403))

    companion object {
        fun server(code: Int, reason: String): FmoActivationException {
            val message = codeMessage(code) ?: if (reason.isEmpty()) "激活失败 code=$code" else "激活失败 code=$code：$reason"
            return FmoActivationException(FmoActivationErrorKind.SERVER, code = code, message = message)
        }
        fun codeMessage(code: Int): String? = when (code) {
            1 -> "本机设备 ID 未绑定用户：请先在 hamptt.com 登记并绑定本机设备 ID"
            2 -> "本机设备 ID 未登记：请先在 hamptt.com 登记并绑定本机设备 ID"
            3 -> "时间戳误差过大：请检查系统时间同步"
            4 -> "请求被判为重放：请稍后重试"
            5 -> "请求格式错误"
            6 -> "国家码受限"
            7 -> "设备或用户已被封禁"
            8 -> "超出申请频率限制（每设备每小时 5 次）：请稍后重试"
            9 -> "设备签名验证失败"
            10 -> "平台 CA 未配置"
            100 -> "已转人工审核：请审核通过后重试"
            else -> null
        }
    }
}

class FmoActivationRequest(
    val deviceId: ByteArray,
    val timestamp: ULong,
    val nonce: ByteArray,
    val firmwareVersion: String,
    val firmwareHash: ByteArray,
    val countryCode: String,
    val devicePublicKey: ByteArray,
) {
    init {
        require(deviceId.size == 6 && nonce.size == 6) { "激活请求无效：device ID 和 nonce 必须为 6 字节" }
        require(firmwareHash.size == 32 && devicePublicKey.size == 32) { "激活请求无效：密钥或哈希长度错误" }
        require(firmwareVersion.isNotEmpty() && countryCode.isNotEmpty()) { "激活请求无效：版本和国家码不能为空" }
    }
    fun cborData() = FmoCborValue.FmoArray(listOf(
        FmoCborValue.Text("FMO"), FmoCborValue.Unsigned(4u), FmoCborValue.Text("activateReq"),
        FmoCborValue.Bytes(deviceId), FmoCborValue.Unsigned(timestamp), FmoCborValue.Bytes(nonce),
        FmoCborValue.Text(firmwareVersion), FmoCborValue.Bytes(firmwareHash), FmoCborValue.Text(countryCode),
        FmoCborValue.Bytes(devicePublicKey),
    )).encode()
    fun jsonData(signature: ByteArray): ByteArray {
        require(signature.size == 64) { "Ed25519 signature 必须为 64 字节" }
        val values = mapOf(
            "version" to "4", "action" to "activate", "mac" to deviceId.hex(true), "timestamp" to timestamp.toString(),
            "firmwareVersion" to firmwareVersion, "firmwareHash" to firmwareHash.hex(), "countryCode" to countryCode,
            "devicePublicKey" to devicePublicKey.hex(), "nonce" to nonce.hex(), "signature" to signature.hex(),
        )
        return values.toSortedMap().entries.joinToString(",", "{", "}") { (key, value) ->
            "${JSONObject.quote(key)}:" + if (key == "timestamp") value else JSONObject.quote(value)
        }.toByteArray()
    }
}

data class FmoActivationDeviceKey(val seed: ByteArray, val publicKey: ByteArray)

data class FmoDeviceTokenActivationResult(
    val mac: String,
    val callsign: String,
    val apiToken: String?,
    val apiTokenIssued: Boolean,
)

data class FmoHamIdLoginResult(
    val token: String,
    val callsign: String,
)

object FmoActivation {
    const val DEFAULT_BASE_URL = "https://www.hamptt.com"
    const val LONG_TOKEN_PREFIX = "hamid_pat_"
    const val DEVICE_MODEL = "PTTApp Android"
    fun firmwareHash(applicationIdentifier: String, firmwareVersion: String) =
        MessageDigest.getInstance("SHA-256").digest("$applicationIdentifier/$firmwareVersion".toByteArray())
    val BUILTIN_ROOT_CERTIFICATE = """
        {"sn":1,"type":"rootCA","issuer":{"name":"BG5ESN","email":"xifengzui@yeah.net"},"subject":{"name":"BG5ESN","publicKey":"DCeeVS320f36ToVP2eOADVN-Q0LzpMYmiVkmNYzuysY"},"extensions":{"isCA":true,"pathLen":1},"iat":1779886213,"exp":2095505415,"signatureAlgorithm":"Ed25519","signature":"9QTm906Da0Hf5z2HMdvT02tuYCHyYOcPTNi3Y1Bi-cqpos-Pms_ok7rScAwt2pUSQN34cuKydkyKwdus0N_6CA"}
    """.trimIndent().toByteArray()
}

class FmoActivationClient(
    val certificateStore: FmoCertificateStore,
    private val deviceIdStorage: FmoSecretStorage,
    private val transport: FmoHttpTransport = OkHttpFmoHttpTransport(),
    private val randomBytes: (Int) -> ByteArray = { count -> ByteArray(count).also(SecureRandom()::nextBytes) },
    private val baseUrl: String = FmoActivation.DEFAULT_BASE_URL,
    private val onApiTokenIssued: ((baseUrl: String, token: String) -> Unit)? = null,
) {
    fun deviceMacHex(): String = ensureDeviceId().hex(true)

    suspend fun loginHamId(
        username: String,
        password: String,
        baseUrl: String = this.baseUrl,
    ): FmoHamIdLoginResult {
        val normalizedUser = username.trim()
        if (normalizedUser.isEmpty() || password.isEmpty()) {
            throw FmoActivationException(FmoActivationErrorKind.INVALID_REQUEST, message = "请输入 HAM ID 呼号/手机号和密码")
        }
        val resolvedBase = resolveBaseUrl(baseUrl)
        val body = JSONObject().put("username", normalizedUser).put("password", password).toString().toByteArray()
        val result = post("$resolvedBase/api/auth/login", null, body, "HAM ID 登录")
            ?: throw FmoActivationException(FmoActivationErrorKind.INVALID_RESPONSE, message = "HAM ID 登录响应无效：缺少 JSON 对象")
        val token = result.optString("token").trim()
        if (token.isEmpty()) {
            throw FmoActivationException(FmoActivationErrorKind.INVALID_RESPONSE, message = "HAM ID 登录响应无效：缺少 token")
        }
        val user = result.opt("user")
        val callsign = when (user) {
            is String -> user.trim()
            is JSONObject -> listOf("callsign", "username", "name").firstNotNullOfOrNull { key ->
                user.optString(key).trim().takeIf(String::isNotEmpty)
            }.orEmpty()
            else -> ""
        }
        return FmoHamIdLoginResult(token = token, callsign = callsign.uppercase())
    }

    suspend fun activateDeviceForApiToken(
        nowSeconds: Long,
        baseUrl: String = this.baseUrl,
        bindToken: String? = null,
        nonce: ByteArray? = null,
        firmwareVersion: String,
        applicationIdentifier: String = "com.nrlptt.pttapp",
    ): FmoDeviceTokenActivationResult {
        val resolvedBase = resolveBaseUrl(baseUrl)
        val deviceKey = ensureDeviceKey()
        val deviceId = ensureDeviceId()
        val trimmedBindToken = bindToken?.trim()?.takeIf(String::isNotEmpty)
        if (trimmedBindToken != null) {
            bind(deviceId, trimmedBindToken, resolvedBase)
        }
        val fields = FmoActivationRequest(
            deviceId, nowSeconds.coerceAtLeast(0).toULong(), nonce ?: randomBytes(6), firmwareVersion,
            FmoActivation.firmwareHash(applicationIdentifier, firmwareVersion), "CN", deviceKey.publicKey,
        )
        val signature = FmoEd25519.sign(deviceKey.seed, fields.cborData())
        val result = post("$resolvedBase/api/device/activate", trimmedBindToken, fields.jsonData(signature), "设备激活")
            ?: throw FmoActivationException(FmoActivationErrorKind.INVALID_RESPONSE, message = "激活响应无效：缺少 JSON 对象")
        val code = responseCode(result)
        val reason = responseReason(result)
        if (result.optString("result") == "pending" || code == 100) throw FmoActivationException.server(100, reason)
        if (result.optString("result") != "ok") throw FmoActivationException.server(code, reason)
        val apiTokenIssued = result.optBoolean("apiTokenIssued", false)
        val apiToken = result.optString("apiToken").trim().takeIf(String::isNotEmpty)
        if (apiToken != null) {
            onApiTokenIssued?.invoke(resolvedBase, apiToken)
        }
        val callsign = result.optJSONObject("certPackage")
            ?.optJSONObject("userCert")
            ?.optJSONObject("subject")
            ?.optString("callsign")
            ?.trim()
            ?.uppercase()
            .orEmpty()
        return FmoDeviceTokenActivationResult(
            mac = deviceId.hex(true),
            callsign = callsign,
            apiToken = apiToken,
            apiTokenIssued = apiTokenIssued && apiToken != null,
        )
    }

    suspend fun activate(
        token: String?,
        nowSeconds: Long,
        nonce: ByteArray? = null,
        firmwareVersion: String,
        applicationIdentifier: String = "com.nrlptt.pttapp",
    ): FmoIdentity {
        if (token.isNullOrBlank()) throw FmoActivationException(FmoActivationErrorKind.MISSING_TOKEN, message = "请先登录 www.hamptt.com 后再申请证书")
        val resolvedBase = resolveBaseUrl(baseUrl)
        val deviceKey = ensureDeviceKey()
        val deviceId = ensureDeviceId()
        bind(deviceId, token, resolvedBase)
        val fields = FmoActivationRequest(
            deviceId, nowSeconds.coerceAtLeast(0).toULong(), nonce ?: randomBytes(6), firmwareVersion,
            FmoActivation.firmwareHash(applicationIdentifier, firmwareVersion), "CN", deviceKey.publicKey,
        )
        val signature = FmoEd25519.sign(deviceKey.seed, fields.cborData())
        val result = post("$resolvedBase/api/device/activate", token, fields.jsonData(signature), "证书申请")
            ?: throw FmoActivationException(FmoActivationErrorKind.INVALID_RESPONSE, message = "激活响应无效：缺少 JSON 对象")
        val code = responseCode(result)
        val reason = responseReason(result)
        if (result.optString("result") == "pending" || code == 100) throw FmoActivationException.server(100, reason)
        if (result.optString("result") != "ok") throw FmoActivationException.server(code, reason)
        val apiToken = result.optString("apiToken").trim().takeIf(String::isNotEmpty)
        if (apiToken != null) {
            onApiTokenIssued?.invoke(resolvedBase, apiToken)
        }
        val certificatePackage = result.optJSONObject("certPackage")
        val user = certificatePackage?.optJSONObject("userCert")
        val intermediate = certificatePackage?.optJSONObject("intermediateCert")
        if (user == null || intermediate == null) throw FmoActivationException(FmoActivationErrorKind.INVALID_RESPONSE, message = "激活响应无效：缺少 certPackage")
        val root = fetchRootCertificate(resolvedBase)
        val deviceKeyJson = JSONObject().put("type", "deviceKey").put("seed", FmoBase64Url.encode(deviceKey.seed))
            .put("pubKey", FmoBase64Url.encode(deviceKey.publicKey)).toString().toByteArray()
        certificateStore.importSet(user.toString().toByteArray(), intermediate.toString().toByteArray(), root, deviceKeyJson, nowSeconds)
        return certificateStore.validateIdentity(nowSeconds)
    }

    private fun resolveBaseUrl(raw: String): String =
        raw.trim().trimEnd('/').ifBlank { baseUrl.trim().trimEnd('/') }

    private suspend fun bind(deviceId: ByteArray, token: String, resolvedBase: String) {
        val body = JSONObject().put("mac", deviceId.hex(true)).put("model", FmoActivation.DEVICE_MODEL).toString().toByteArray()
        val result = post("$resolvedBase/api/account/devices/bind", token, body, "设备绑定")
        val resultText = result?.optString("result")
        if (!resultText.isNullOrEmpty() && resultText !in listOf("ok", "success")) {
            throw FmoActivationException(FmoActivationErrorKind.BIND_SERVER, code = responseCode(result), message = "设备绑定失败 code=${responseCode(result)}：${responseReason(result)}")
        }
        val error = result?.optString("error").orEmpty()
        if (error.isNotEmpty()) throw FmoActivationException(FmoActivationErrorKind.BIND_SERVER, code = responseCode(result), message = "设备绑定失败：$error")
    }

    private suspend fun post(url: String, token: String?, body: ByteArray, action: String): JSONObject? {
        val headers = buildMap {
            put("Content-Type", "application/json")
            put("Accept", "application/json")
            if (!token.isNullOrBlank()) {
                put("Authorization", "Bearer $token")
                put("x-token", token)
            }
        }
        val response = transport.execute(FmoHttpRequest(url, "POST", headers, body))
        val json = if (response.data.isEmpty()) null else runCatching { JSONObject(String(response.data)) }.getOrNull()
        if (response.status !in 200..299) {
            val reason = responseReason(json)
            throw FmoActivationException(FmoActivationErrorKind.HTTP, response.status, message = "$action 失败（HTTP ${response.status}）" + if (reason.isEmpty()) "" else "：$reason")
        }
        if (response.data.isNotEmpty() && json == null) throw FmoActivationException(FmoActivationErrorKind.INVALID_RESPONSE, message = "$action 返回非 JSON 对象")
        return json
    }

    private suspend fun fetchRootCertificate(resolvedBase: String): ByteArray {
        val response = try {
            transport.execute(FmoHttpRequest("$resolvedBase/api/ca/root.json", "GET", mapOf("Accept" to "application/json")))
        } catch (error: Throwable) {
            throw FmoActivationException(FmoActivationErrorKind.ROOT_FETCH, message = "获取根证书失败：${error.message}")
        }
        if (response.status !in 200..299) {
            val detail = if (response.status == 404) "服务端未发布根证书（HTTP 404）" else "HTTP ${response.status}"
            throw FmoActivationException(FmoActivationErrorKind.ROOT_FETCH, message = "获取根证书失败：$detail")
        }
        runCatching { JSONObject(String(response.data)) }.getOrElse {
            throw FmoActivationException(FmoActivationErrorKind.ROOT_FETCH, message = "获取根证书失败：返回非 JSON 对象")
        }
        return response.data
    }

    fun ensureDeviceId(): ByteArray {
        deviceIdStorage.load()?.let {
            if (it.size != 6) throw FmoActivationException(FmoActivationErrorKind.INVALID_DEVICE_ID, message = "设备 ID 已损坏")
            return it
        }
        val generated = randomBytes(6)
        if (generated.size != 6) throw FmoActivationException(FmoActivationErrorKind.INVALID_DEVICE_ID, message = "设备 ID 随机数无效")
        deviceIdStorage.save(generated)
        return generated
    }

    fun ensureDeviceKey(): FmoActivationDeviceKey {
        try {
            val seed = certificateStore.load(FmoCertificateSlot.DEVICE_KEY)
            if (seed.size != 32) throw FmoActivationException(FmoActivationErrorKind.INVALID_DEVICE_KEY, message = "设备密钥已损坏")
            return FmoActivationDeviceKey(seed, FmoEd25519.publicKey(seed))
        } catch (error: FmoCertificateStoreException) {
            if (error.kind != FmoCertErrorKind.MISSING_SLOT) throw error
        }
        val seed = randomBytes(32)
        if (seed.size != 32) throw FmoActivationException(FmoActivationErrorKind.INVALID_DEVICE_KEY, message = "设备密钥随机数无效")
        certificateStore.saveGeneratedDeviceSeed(seed)
        return FmoActivationDeviceKey(seed, FmoEd25519.publicKey(seed))
    }

    private fun responseCode(json: JSONObject?): Int = json?.opt("code")?.toString()?.toIntOrNull() ?: -1
    private fun responseReason(json: JSONObject?): String = listOf("reason", "error", "message").firstNotNullOfOrNull { key ->
        json?.optString(key)?.takeIf(String::isNotEmpty)
    }.orEmpty()
}

fun ByteArray.hex(uppercase: Boolean = false): String = joinToString("") { "%02x".format(it) }.let { if (uppercase) it.uppercase() else it }
