package com.nrlptt.pttapp.network

import java.util.Base64
import org.json.JSONObject

object NrlAccessToken {
    fun isExpired(token: String, nowEpochSeconds: Long = System.currentTimeMillis() / 1000): Boolean {
        val parts = token.split('.')
        if (parts.size != 3) return false
        return runCatching {
            val payload = JSONObject(String(Base64.getUrlDecoder().decode(parts[1]), Charsets.UTF_8))
            payload.has("exp") && payload.getLong("exp") <= nowEpochSeconds
        }.getOrDefault(false)
    }
}

object NrlRestorePolicy {
    fun shouldRestore(resumeRequested: Boolean, isGuest: Boolean, hasValidToken: Boolean): Boolean =
        resumeRequested && (isGuest || hasValidToken)
}
