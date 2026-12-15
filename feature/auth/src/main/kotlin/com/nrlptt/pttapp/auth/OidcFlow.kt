package com.nrlptt.pttapp.auth

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

class OidcException(message: String) : SecurityException(message)

data class OidcConfiguration(
    val authorizationEndpoint: String,
    val tokenEndpoint: String,
    val issuer: String,
    val clientId: String,
    val scope: String = "openid profile",
    val jwksEndpoint: String? = null,
)

data class OidcRequest(
    val authorizationUrl: String,
    val state: String,
    val nonce: String,
    val verifier: String,
    val redirectUri: URI,
)

class OidcFlow(
    private val configuration: OidcConfiguration,
    private val redirectUri: URI,
    private val random: SecureRandom = SecureRandom(),
) {
    @OptIn(ExperimentalEncodingApi::class)
    private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    @OptIn(ExperimentalEncodingApi::class)
    fun begin(): OidcRequest {
        val state = randomToken(32)
        val nonce = randomToken(32)
        val verifier = randomToken(48)
        val challenge = base64Url.encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        val query = linkedMapOf(
            "response_type" to "code", "client_id" to configuration.clientId,
            "redirect_uri" to redirectUri.toString(), "scope" to configuration.scope,
            "state" to state, "nonce" to nonce,
            "code_challenge" to challenge, "code_challenge_method" to "S256",
        ).entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }
        return OidcRequest("${configuration.authorizationEndpoint}?$query", state, nonce, verifier, redirectUri)
    }

    fun validateCallback(request: OidcRequest, callback: URI): String {
        val expected = request.redirectUri
        if (callback.scheme != expected.scheme || callback.host != expected.host || callback.port != expected.port || callback.path != expected.path) {
            throw OidcException("Unexpected OIDC callback origin")
        }
        val parameters = callback.rawQuery.orEmpty().split('&').filter(String::isNotBlank).associate {
            decode(it.substringBefore('=')) to decode(it.substringAfter('=', ""))
        }
        val state = parameters["state"] ?: throw OidcException("OIDC state is missing")
        if (!MessageDigest.isEqual(state.toByteArray(), request.state.toByteArray())) throw OidcException("OIDC state mismatch")
        parameters["error"]?.let { throw OidcException("OIDC provider error: $it") }
        return parameters["code"]?.takeIf(String::isNotBlank) ?: throw OidcException("OIDC authorization code is missing")
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun randomToken(bytes: Int): String = base64Url.encode(ByteArray(bytes).also(random::nextBytes))
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun decode(value: String) = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrElse {
        throw OidcException("Malformed OIDC query parameter")
    }
}
