package com.nrlptt.pttapp.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

enum class OidcDirectLoginErrorKind {
    INVALID_SERVER,
    EMPTY_CREDENTIALS,
    OIDC_NOT_ENABLED,
    UNSUPPORTED_PROVIDER,
    INVALID_CREDENTIALS,
    AUTHORIZE_FAILED,
    CALLBACK_ERROR,
    INVALID_RESPONSE,
}

class OidcDirectLoginException(
    val kind: OidcDirectLoginErrorKind,
    val detail: String = "",
    message: String = detail.ifBlank { kind.name },
) : IOException(message)

class OidcDirectLoginClient(
    private val http: OkHttpClient = defaultHttpClient(),
) {
    suspend fun login(
        serverApiUrl: String,
        username: String,
        password: String,
    ): String = withContext(Dispatchers.IO) {
        val base = serverApiUrl.trim().trimEnd('/')
        if (!base.startsWith("http://") && !base.startsWith("https://")) {
            throw OidcDirectLoginException(OidcDirectLoginErrorKind.INVALID_SERVER, "Invalid server URL")
        }
        val trimmedUser = username.trim()
        if (trimmedUser.isEmpty() || password.isEmpty()) {
            throw OidcDirectLoginException(OidcDirectLoginErrorKind.EMPTY_CREDENTIALS, "Username and password are required")
        }

        val authorizeStep = startNrlOidcLogin(base)
        val hamIdToken = loginHamId(authorizeStep.providerBaseUrl, trimmedUser, password)
        val callbackUrl = approveOAuthAuthorize(authorizeStep, hamIdToken)
        if (!sameHost(callbackUrl, base)) {
            throw OidcDirectLoginException(
                OidcDirectLoginErrorKind.INVALID_RESPONSE,
                "Callback host does not match NRL server",
            )
        }
        completeNrlCallback(callbackUrl, authorizeStep.cookieHeader, base)
    }

    private data class AuthorizeParams(
        val providerBaseUrl: String,
        val clientId: String,
        val redirectUri: String,
        val scope: String,
        val state: String,
        val codeChallenge: String,
        val codeChallengeMethod: String,
        val nonce: String,
        val cookieHeader: String,
    )

    private fun startNrlOidcLogin(serverApiUrl: String): AuthorizeParams {
        var currentUrl = "$serverApiUrl/user/oidc/login"
        val cookies = linkedMapOf<String, String>()
        var location: String? = null

        for (attempt in 0 until MAX_SAME_HOST_REDIRECTS) {
            val request = Request.Builder()
                .url(currentUrl)
                .header("Accept", "text/html,application/json")
                .apply {
                    val header = formatCookieHeader(cookies)
                    if (header.isNotEmpty()) header("Cookie", header)
                }
                .get()
                .build()

            val nextRedirect: String? = http.newCall(request).execute().use { response ->
                collectCookies(response.headers("Set-Cookie"), cookies)
                val rawLocation = response.header("Location")?.trim().orEmpty()
                if (response.code !in REDIRECT_CODES || rawLocation.isEmpty()) {
                    throw OidcDirectLoginException(
                        OidcDirectLoginErrorKind.OIDC_NOT_ENABLED,
                        "HTTP ${response.code}",
                    )
                }
                val resolved = resolveUrl(currentUrl, rawLocation)
                val oidcError = extractError(resolved, serverApiUrl)
                if (oidcError != null) {
                    throw OidcDirectLoginException(OidcDirectLoginErrorKind.OIDC_NOT_ENABLED, oidcError)
                }
                if (sameHost(resolved, serverApiUrl) && !isAuthorizePath(resolved) && attempt + 1 < MAX_SAME_HOST_REDIRECTS) {
                    resolved
                } else {
                    location = resolved
                    null
                }
            }
            if (nextRedirect != null) {
                currentUrl = nextRedirect
                continue
            }
            break
        }

        val authorizeUrl = location
            ?: throw OidcDirectLoginException(OidcDirectLoginErrorKind.OIDC_NOT_ENABLED, "Missing redirect location")
        val uri = runCatching { URI(authorizeUrl) }.getOrNull()
            ?: throw OidcDirectLoginException(OidcDirectLoginErrorKind.UNSUPPORTED_PROVIDER, "Invalid authorize URI")
        val scheme = uri.scheme?.lowercase().orEmpty()
        val authority = uri.rawAuthority.orEmpty()
        val rawPath = uri.rawPath.orEmpty()
        if ((scheme != "http" && scheme != "https") || authority.isEmpty() || !rawPath.endsWith("/oauth/authorize")) {
            throw OidcDirectLoginException(
                OidcDirectLoginErrorKind.UNSUPPORTED_PROVIDER,
                "Unexpected authorize endpoint: $authorizeUrl",
            )
        }
        val pathPrefix = rawPath.removeSuffix("/oauth/authorize").trimEnd('/')
        val providerBaseUrl = "$scheme://$authority$pathPrefix"
        val query = parseQuery(uri.rawQuery.orEmpty())
        val clientId = query["client_id"].orEmpty()
        val redirectUri = query["redirect_uri"].orEmpty()
        val state = query["state"].orEmpty()
        if (clientId.isEmpty() || redirectUri.isEmpty() || state.isEmpty()) {
            throw OidcDirectLoginException(
                OidcDirectLoginErrorKind.UNSUPPORTED_PROVIDER,
                "Missing required OAuth authorize parameters",
            )
        }
        val cookieHeader = formatCookieHeader(cookies)
        if (cookieHeader.isEmpty()) {
            throw OidcDirectLoginException(
                OidcDirectLoginErrorKind.INVALID_RESPONSE,
                "Missing OIDC state cookie",
            )
        }
        return AuthorizeParams(
            providerBaseUrl = providerBaseUrl,
            clientId = clientId,
            redirectUri = redirectUri,
            scope = query["scope"].orEmpty(),
            state = state,
            codeChallenge = query["code_challenge"].orEmpty(),
            codeChallengeMethod = query["code_challenge_method"].orEmpty(),
            nonce = query["nonce"].orEmpty(),
            cookieHeader = cookieHeader,
        )
    }

    private fun loginHamId(providerBaseUrl: String, username: String, password: String): String {
        val payload = JSONObject()
            .put("username", username)
            .put("password", password)
            .toString()
        val request = Request.Builder()
            .url("$providerBaseUrl/api/auth/login")
            .header("Accept", "application/json")
            .post(payload.toRequestBody(JSON_TYPE))
            .build()

        http.newCall(request).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(bodyText) }.getOrNull()
            if (response.code == 404 || response.code == 405) {
                throw OidcDirectLoginException(
                    OidcDirectLoginErrorKind.UNSUPPORTED_PROVIDER,
                    "Provider does not expose HAM ID login API (HTTP ${response.code})",
                )
            }
            if (!response.isSuccessful) {
                val reason = extractServerError(json)
                throw OidcDirectLoginException(
                    OidcDirectLoginErrorKind.INVALID_CREDENTIALS,
                    reason.ifBlank { "HTTP ${response.code}" },
                )
            }
            val token = json?.optString("token")?.trim().orEmpty()
            if (token.isEmpty()) {
                throw OidcDirectLoginException(
                    OidcDirectLoginErrorKind.INVALID_RESPONSE,
                    "Missing HAM ID session token",
                )
            }
            return token
        }
    }

    private fun approveOAuthAuthorize(params: AuthorizeParams, hamIdToken: String): String {
        val payload = JSONObject()
            .put("client_id", params.clientId)
            .put("redirect_uri", params.redirectUri)
            .put("scope", params.scope)
            .put("state", params.state)
            .put("code_challenge", params.codeChallenge)
            .put("code_challenge_method", params.codeChallengeMethod)
            .put("nonce", params.nonce)
            .put("approve", true)
            .toString()
        val request = Request.Builder()
            .url("${params.providerBaseUrl}/oauth/authorize")
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $hamIdToken")
            .post(payload.toRequestBody(JSON_TYPE))
            .build()

        http.newCall(request).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(bodyText) }.getOrNull()
            if (response.code == 404 || response.code == 405) {
                throw OidcDirectLoginException(
                    OidcDirectLoginErrorKind.UNSUPPORTED_PROVIDER,
                    "Provider does not support direct OAuth authorize (HTTP ${response.code})",
                )
            }
            if (!response.isSuccessful) {
                val reason = extractServerError(json)
                throw OidcDirectLoginException(
                    OidcDirectLoginErrorKind.AUTHORIZE_FAILED,
                    reason.ifBlank { "HTTP ${response.code}" },
                )
            }
            val redirect = json?.optString("redirect")?.trim().orEmpty()
            if (!redirect.startsWith("http://") && !redirect.startsWith("https://")) {
                throw OidcDirectLoginException(
                    OidcDirectLoginErrorKind.INVALID_RESPONSE,
                    "Missing OAuth authorize redirect URL",
                )
            }
            return redirect
        }
    }

    private fun completeNrlCallback(callbackUrl: String, cookieHeader: String, serverApiUrl: String): String {
        val request = Request.Builder()
            .url(callbackUrl)
            .header("Accept", "text/html,application/json")
            .header("Cookie", cookieHeader)
            .get()
            .build()

        http.newCall(request).execute().use { response ->
            val rawLocation = response.header("Location")?.trim().orEmpty()
            if (response.code !in REDIRECT_CODES || rawLocation.isEmpty()) {
                throw OidcDirectLoginException(
                    OidcDirectLoginErrorKind.CALLBACK_ERROR,
                    "HTTP ${response.code}",
                )
            }
            val resolved = resolveUrl(callbackUrl, rawLocation)
            val error = extractError(resolved, serverApiUrl)
            if (error != null) {
                throw OidcDirectLoginException(OidcDirectLoginErrorKind.CALLBACK_ERROR, error)
            }
            val token = extractCallbackToken(resolved, serverApiUrl)
            if (token.isNullOrBlank()) {
                throw OidcDirectLoginException(
                    OidcDirectLoginErrorKind.INVALID_RESPONSE,
                    "Missing NRL access token in OIDC callback",
                )
            }
            return token
        }
    }

    private fun isAuthorizePath(url: String): Boolean =
        runCatching { URI(url).rawPath.orEmpty().endsWith("/oauth/authorize") }.getOrDefault(false)

    private fun collectCookies(setCookies: List<String>, target: MutableMap<String, String>) {
        for (raw in setCookies) {
            val pair = raw.substringBefore(';').trim()
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val name = pair.substring(0, eq).trim()
            val value = pair.substring(eq + 1).trim()
            if (name.isNotEmpty()) {
                if (value.isEmpty()) target.remove(name) else target[name] = value
            }
        }
    }

    private fun formatCookieHeader(cookies: Map<String, String>): String =
        cookies.entries.joinToString("; ") { (name, value) -> "$name=$value" }

    private fun resolveUrl(baseUrl: String, location: String): String {
        val trimmed = location.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        val baseUri = URI(baseUrl)
        val origin = "${baseUri.scheme}://${baseUri.rawAuthority}"
        return when {
            trimmed.startsWith("//") -> "${baseUri.scheme}:$trimmed"
            trimmed.startsWith("/#") -> "$origin$trimmed"
            trimmed.startsWith("/") -> "$origin$trimmed"
            else -> baseUri.resolve(trimmed).toString()
        }
    }

    private fun sameHost(targetUrl: String, expectedOrigin: String): Boolean {
        val expected = runCatching { URI(expectedOrigin.trim()) }.getOrNull() ?: return false
        val actual = runCatching { URI(targetUrl.trim()) }.getOrNull() ?: return false
        val expectedHost = expected.host?.lowercase() ?: return false
        val actualHost = actual.host?.lowercase() ?: return false
        return expectedHost == actualHost
    }

    private fun extractError(targetUrl: String, expectedOrigin: String): String? {
        if (!sameHost(targetUrl, expectedOrigin)) return null
        val uri = runCatching { URI(targetUrl) }.getOrNull() ?: return null
        return queryValue("oidc_error", uri.rawFragment.orEmpty(), uri.rawQuery.orEmpty())
            ?.takeIf(String::isNotBlank)
    }

    private fun extractCallbackToken(targetUrl: String, expectedOrigin: String): String? {
        if (!sameHost(targetUrl, expectedOrigin)) return null
        val uri = runCatching { URI(targetUrl) }.getOrNull() ?: return null
        val fragment = uri.rawFragment.orEmpty()
        val rawQuery = uri.rawQuery.orEmpty()
        val isCallbackRoute = fragment.contains("oidc-callback") || uri.rawPath.orEmpty().contains("oidc-callback")
        if (!isCallbackRoute) return null
        return queryValue("token", fragment, rawQuery)?.takeIf(String::isNotBlank)
    }

    private fun queryValue(name: String, rawFragment: String, rawQuery: String): String? {
        val candidates = buildList {
            val qIdx = rawFragment.indexOf('?')
            if (qIdx >= 0 && qIdx + 1 < rawFragment.length) add(rawFragment.substring(qIdx + 1))
            if (rawQuery.isNotEmpty()) add(rawQuery)
        }
        for (query in candidates) {
            val parsed = parseQuery(query)
            parsed[name]?.let { return it }
        }
        return null
    }

    private fun parseQuery(rawQuery: String): Map<String, String> = buildMap {
        if (rawQuery.isEmpty()) return@buildMap
        for (pair in rawQuery.split('&')) {
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val key = decodeForm(pair.substring(0, eq))
            val value = decodeForm(pair.substring(eq + 1))
            put(key, value)
        }
    }

    private fun decodeForm(raw: String): String =
        runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)

    private fun extractServerError(json: JSONObject?): String {
        if (json == null) return ""
        return listOf("error_description", "error", "message", "reason").firstNotNullOfOrNull { key ->
            json.optString(key).trim().takeIf(String::isNotEmpty)
        }.orEmpty()
    }

    companion object {
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private const val MAX_SAME_HOST_REDIRECTS = 3

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
