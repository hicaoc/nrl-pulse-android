package com.nrlptt.pttapp.auth

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.nrlptt.pttapp.security.SecretStore
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.net.URI

class OidcAuthManager(
    private val context: Context,
    private val secrets: SecretStore,
    private val tokenClient: OidcTokenClient = OidcTokenClient(),
    private val launch: (String) -> Unit = { url -> CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url)) },
) {
    fun begin(
        configuration: OidcConfiguration,
        redirectUri: URI = URI("pttapp://oidc/callback"),
        serverOrigin: String = "",
    ): OidcRequest {
        val request = OidcFlow(configuration, redirectUri).begin()
        val json = JSONObject()
            .put("authorizationUrl", request.authorizationUrl).put("state", request.state)
            .put("nonce", request.nonce).put("verifier", request.verifier).put("redirectUri", request.redirectUri.toString())
            .put("authorizationEndpoint", configuration.authorizationEndpoint).put("tokenEndpoint", configuration.tokenEndpoint)
            .put("issuer", configuration.issuer).put("clientId", configuration.clientId).put("scope", configuration.scope)
            .put("jwksEndpoint", configuration.jwksEndpoint ?: "").put("serverOrigin", serverOrigin)
        secrets.put(NAMESPACE, "request", json.toString().toByteArray())
        launch(request.authorizationUrl)
        return request
    }

    suspend fun complete(callback: Uri): OidcTokens {
        val json = secrets.get(NAMESPACE, "request")?.let { JSONObject(String(it)) } ?: throw OidcException("OIDC request is missing or already used")
        try {
            val configuration = OidcConfiguration(
                json.getString("authorizationEndpoint"), json.getString("tokenEndpoint"), json.getString("issuer"),
                json.getString("clientId"), json.optString("scope", "openid profile"), json.optString("jwksEndpoint").ifBlank { null },
            )
            val request = OidcRequest(json.getString("authorizationUrl"), json.getString("state"), json.getString("nonce"), json.getString("verifier"), URI(json.getString("redirectUri")))
            val code = OidcFlow(configuration, request.redirectUri).validateCallback(request, URI(callback.toString()))
            return tokenClient.exchange(configuration, request, code).copy(serverOrigin = json.optString("serverOrigin"))
        } finally {
            secrets.clearNamespace(NAMESPACE)
        }
    }

    private companion object { const val NAMESPACE = "oidc/pending" }
}
