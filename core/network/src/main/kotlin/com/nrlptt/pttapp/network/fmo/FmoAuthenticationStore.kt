package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.security.fmo.FmoSecretStorage
import org.json.JSONObject

enum class FmoAuthErrorKind { EMPTY_CREDENTIALS, INVALID_REQUEST, INVALID_RESPONSE, HTTP, NETWORK, STORAGE }
class FmoAuthenticationException(
    val kind: FmoAuthErrorKind,
    val status: Int = 0,
    message: String,
) : java.io.IOException(message) {
    val requiresAuthentication get() = kind == FmoAuthErrorKind.HTTP && status in listOf(401, 403)
}

interface FmoAuthPreferences {
    fun load(key: String): String?
    fun save(key: String, value: String)
}
class MemoryFmoAuthPreferences : FmoAuthPreferences {
    private val values = mutableMapOf<String, String>()
    @Synchronized override fun load(key: String) = values[key]
    @Synchronized override fun save(key: String, value: String) { values[key] = value }
}

class FmoAuthenticationStore(
    private val secretStorage: FmoSecretStorage,
    private val preferences: FmoAuthPreferences = MemoryFmoAuthPreferences(),
    private val transport: FmoHttpTransport = OkHttpFmoHttpTransport(),
    private val loginEndpoint: String = "https://www.hamptt.com/api/auth/login",
) {
    val savedUsername: String? get() = preferences.load(USERNAME)
    val authenticatedCallsign: String? get() {
        val token = runCatching { loadToken() }.getOrNull()
        return if (token.isNullOrBlank()) null else preferences.load(CALLSIGN) ?: savedUsername
    }

    fun loadToken(): String? = secretStorage.load()?.let { String(it, Charsets.UTF_8) }

    suspend fun login(username: String, password: String) {
        val normalized = username.trim()
        if (normalized.isEmpty() || password.isEmpty()) {
            throw FmoAuthenticationException(FmoAuthErrorKind.EMPTY_CREDENTIALS, message = "请输入 www.hamptt.com 的呼号/手机号和密码")
        }
        val body = JSONObject().put("username", normalized).put("password", password).toString().toByteArray()
        val response = try {
            transport.execute(FmoHttpRequest(
                loginEndpoint, "POST", mapOf("Content-Type" to "application/json", "Accept" to "application/json"), body,
            ))
        } catch (error: Throwable) {
            throw FmoAuthenticationException(FmoAuthErrorKind.NETWORK, message = "www.hamptt.com 网络连接失败：${error.message}")
        }
        val json = runCatching { JSONObject(String(response.data, Charsets.UTF_8)) }.getOrNull()
        if (response.status !in 200..299) {
            val reason = responseReason(json)
            val base = if (response.status in listOf(401, 403)) "www.hamptt.com 登录未授权，请检查呼号/手机号和密码" else "www.hamptt.com 登录失败"
            if (response.status in listOf(401, 403)) secretStorage.delete()
            throw FmoAuthenticationException(
                FmoAuthErrorKind.HTTP, response.status,
                "$base（HTTP ${response.status}）" + if (reason.isEmpty()) "" else "：$reason",
            )
        }
        if (json == null) throw FmoAuthenticationException(FmoAuthErrorKind.INVALID_RESPONSE, message = "www.hamptt.com 登录响应无效：返回非 JSON 对象")
        val token = json.optString("token").trim()
        if (token.isEmpty()) throw FmoAuthenticationException(FmoAuthErrorKind.INVALID_RESPONSE, message = "www.hamptt.com 登录响应无效：缺少 token")
        if (!json.has("user") || json.isNull("user")) throw FmoAuthenticationException(FmoAuthErrorKind.INVALID_RESPONSE, message = "www.hamptt.com 登录响应无效：缺少 user")
        secretStorage.save(token.toByteArray())
        preferences.save(USERNAME, normalized)
        preferences.save(CALLSIGN, displayName(json.get("user")) ?: normalized)
    }

    fun logout() { secretStorage.delete() }

    private fun displayName(user: Any): String? = when (user) {
        is String -> user.trim().takeIf(String::isNotEmpty)
        is JSONObject -> listOf("callsign", "username", "name", "mobile").firstNotNullOfOrNull { key ->
            user.optString(key).trim().takeIf(String::isNotEmpty)
        }
        else -> null
    }
    private fun responseReason(json: JSONObject?): String = listOf("message", "error", "reason").firstNotNullOfOrNull { key ->
        json?.optString(key)?.takeIf(String::isNotEmpty)
    }.orEmpty()

    companion object {
        private const val USERNAME = "fmo_hamptt_username"
        private const val CALLSIGN = "fmo_hamptt_callsign"
    }
}
