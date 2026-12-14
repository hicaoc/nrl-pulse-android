package com.nrlptt.pttapp.network

import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NrlAccessTokenTest {
    @Test fun expiredJwtCannotRestoreAuthenticatedSession() {
        assertTrue(NrlAccessToken.isExpired(token(99), nowEpochSeconds = 100))
        assertFalse(NrlRestorePolicy.shouldRestore(resumeRequested = true, isGuest = false, hasValidToken = false))
    }

    @Test fun currentJwtAndOpaqueTokenCanRestoreOnlyPreviouslyConnectedSession() {
        assertFalse(NrlAccessToken.isExpired(token(101), nowEpochSeconds = 100))
        assertFalse(NrlAccessToken.isExpired("opaque-token", nowEpochSeconds = 100))
        assertTrue(NrlRestorePolicy.shouldRestore(resumeRequested = true, isGuest = false, hasValidToken = true))
        assertFalse(NrlRestorePolicy.shouldRestore(resumeRequested = false, isGuest = false, hasValidToken = true))
    }

    @Test fun guestRestoreStillRequiresResumeRequest() {
        assertTrue(NrlRestorePolicy.shouldRestore(resumeRequested = true, isGuest = true, hasValidToken = false))
        assertFalse(NrlRestorePolicy.shouldRestore(resumeRequested = false, isGuest = true, hasValidToken = false))
    }

    private fun token(expiresAt: Long): String {
        fun part(value: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray())
        return "${part("{}")}.${part(JSONObject().put("exp", expiresAt).toString())}.signature"
    }
}
