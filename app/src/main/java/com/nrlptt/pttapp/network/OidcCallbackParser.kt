package com.nrlptt.pttapp.network

import java.net.URI
import java.net.URLDecoder

sealed interface OidcCallbackResult {
    data class Token(val token: String) : OidcCallbackResult
    data class Error(val message: String) : OidcCallbackResult
    data object Ignore : OidcCallbackResult
}

object OidcCallbackParser {
    fun matchesExpectedOrigin(targetUrl: String, expectedOrigin: String): Boolean {
        val expected = runCatching { URI(expectedOrigin.trim()) }.getOrNull() ?: return false
        val actual = runCatching { URI(targetUrl.trim()) }.getOrNull() ?: return false
        val expectedScheme = expected.scheme?.lowercase() ?: return false
        val actualScheme = actual.scheme?.lowercase() ?: return false
        val expectedHost = expected.host?.lowercase() ?: return false
        val actualHost = actual.host?.lowercase() ?: return false
        if (expectedScheme != actualScheme || expectedHost != actualHost) return false
        return normalizedPort(expectedScheme, expected.port) == normalizedPort(actualScheme, actual.port)
    }

    fun inspect(targetUrl: String?, expectedOrigin: String): OidcCallbackResult {
        if (targetUrl.isNullOrBlank()) return OidcCallbackResult.Ignore
        if (!matchesExpectedOrigin(targetUrl, expectedOrigin)) return OidcCallbackResult.Ignore
        val uri = runCatching { URI(targetUrl.trim()) }.getOrNull() ?: return OidcCallbackResult.Ignore
        val fragment = uri.rawFragment.orEmpty()
        val rawQuery = uri.rawQuery.orEmpty()

        val errorMsg = queryValue("oidc_error", fragment, rawQuery)
        if (!errorMsg.isNullOrBlank()) {
            return OidcCallbackResult.Error("OIDC 登录失败：$errorMsg")
        }

        val isCallbackRoute = fragment.contains("oidc-callback") || uri.rawPath.orEmpty().contains("oidc-callback")
        if (isCallbackRoute) {
            val token = queryValue("token", fragment, rawQuery)
            if (!token.isNullOrBlank()) {
                return OidcCallbackResult.Token(token)
            }
        }
        return OidcCallbackResult.Ignore
    }

    private fun normalizedPort(scheme: String, port: Int): Int = when {
        port > 0 -> port
        scheme == "https" -> 443
        scheme == "http" -> 80
        else -> -1
    }

    private fun queryValue(name: String, rawFragment: String, rawQuery: String): String? {
        val candidates = buildList {
            val qIdx = rawFragment.indexOf('?')
            if (qIdx >= 0 && qIdx + 1 < rawFragment.length) {
                add(rawFragment.substring(qIdx + 1))
            }
            if (rawQuery.isNotEmpty()) {
                add(rawQuery)
            }
        }
        for (query in candidates) {
            for (pair in query.split('&')) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val key = decodePercent(pair.substring(0, eq))
                if (key == name) {
                    return decodePercent(pair.substring(eq + 1))
                }
            }
        }
        return null
    }

    private fun decodePercent(raw: String): String =
        runCatching { URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") }.getOrDefault(raw)
}
