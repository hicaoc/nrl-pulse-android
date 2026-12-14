package com.nrlptt.pttapp.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class OidcTokens(val accessToken: String, val idToken: String, val claims: OidcClaims, val serverOrigin: String = "")

class OidcTokenClient(private val http: OkHttpClient = OkHttpClient.Builder().followRedirects(false).build()) {
    suspend fun exchange(configuration: OidcConfiguration, request: OidcRequest, code: String): OidcTokens = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code").add("code", code)
            .add("client_id", configuration.clientId).add("redirect_uri", request.redirectUri.toString())
            .add("code_verifier", request.verifier).build()
        val tokenResponse = execute(Request.Builder().url(configuration.tokenEndpoint).post(form).build())
        val json = JSONObject(tokenResponse)
        val accessToken = json.optString("access_token", json.optString("token"))
        val idToken = json.optString("id_token")
        if (accessToken.isBlank() || idToken.isBlank()) throw OidcException("OIDC token response is incomplete")
        val jwksUrl = configuration.jwksEndpoint ?: discoverJwks(configuration.issuer)
        val jwks = JSONObject(execute(Request.Builder().url(jwksUrl).get().build()))
        val claims = OidcTokenValidator(configuration.issuer, configuration.clientId).validate(idToken, jwks, request.nonce)
        OidcTokens(accessToken, idToken, claims)
    }

    private fun discoverJwks(issuer: String): String {
        val discovery = JSONObject(execute(Request.Builder().url(issuer.trimEnd('/') + "/.well-known/openid-configuration").get().build()))
        return discovery.getString("jwks_uri")
    }

    private fun execute(request: Request): String = http.newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw OidcException("OIDC HTTP ${response.code}")
        response.body?.string().orEmpty()
    }
}
