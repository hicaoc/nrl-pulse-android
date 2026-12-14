package com.nrlptt.pttapp.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI
import java.security.MessageDigest

class OidcFlowTest {
    private val config = OidcConfiguration(
        authorizationEndpoint = "https://id.example/authorize", tokenEndpoint = "https://id.example/token",
        issuer = "https://id.example", clientId = "nrl-android",
    )

    @Test fun authorizationRequestUsesPkceStateNonceAndExpectedRedirect() {
        val request = OidcFlow(config, URI("pttapp://oidc/callback")).begin()
        val uri = URI(request.authorizationUrl)
        assertEquals("/authorize", uri.path)
        val query = uri.query.split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
        assertEquals("S256", query["code_challenge_method"])
        assertEquals(request.state, query["state"])
        assertEquals(request.nonce, query["nonce"])
        assertEquals(64, request.verifier.length)
        assertFalse(request.authorizationUrl.contains(request.verifier))
        val challenge = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(request.verifier.toByteArray()))
        assertTrue(request.authorizationUrl.contains(challenge))
    }

    @Test fun callbackRejectsWrongOriginStateAndProviderError() {
        val flow = OidcFlow(config, URI("https://app.example/oidc/callback"))
        val request = flow.begin()
        val code = flow.validateCallback(request, URI("https://app.example/oidc/callback?code=abc&state=${request.state}"))
        assertEquals("abc", code)
        assertTrue(runCatching { flow.validateCallback(request, URI("https://evil.example/oidc/callback?code=abc&state=${request.state}")) }.isFailure)
        assertTrue(runCatching { flow.validateCallback(request, URI("https://app.example/oidc/callback?code=abc&state=wrong")) }.isFailure)
        assertTrue(runCatching { flow.validateCallback(request, URI("https://app.example/oidc/callback?error=access_denied&state=${request.state}")) }.isFailure)
    }
}
