package com.nrlptt.pttapp.network

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import org.json.JSONObject

object NrlAccessToken {
    @OptIn(ExperimentalEncodingApi::class)
    private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

    @OptIn(ExperimentalEncodingApi::class)
    fun isExpired(token: String, nowEpochSeconds: Long = System.currentTimeMillis() / 1000): Boolean {
        val parts = token.split('.')
        if (parts.size != 3) return false
        return runCatching {
            val payload = JSONObject(String(base64Url.decode(parts[1]), Charsets.UTF_8))
            payload.has("exp") && payload.getLong("exp") <= nowEpochSeconds
        }.getOrDefault(false)
    }
}

object NrlRestorePolicy {
    fun shouldRestore(resumeRequested: Boolean, isGuest: Boolean, hasValidToken: Boolean): Boolean =
        resumeRequested && (isGuest || hasValidToken)
}
