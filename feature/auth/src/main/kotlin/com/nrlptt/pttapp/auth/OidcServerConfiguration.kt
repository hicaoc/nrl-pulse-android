package com.nrlptt.pttapp.auth

import org.json.JSONObject

data class OidcServerPresentation(
    val configuration: OidcConfiguration?,
    val buttonName: String,
    val enabled: Boolean = configuration != null,
)

object OidcServerConfiguration {
    fun parse(json: JSONObject, serverApiUrl: String): OidcServerPresentation {
        val root = json.optJSONObject("data") ?: JSONObject()
        val data = root.optJSONObject("config") ?: root
        fun value(vararg keys: String): String = keys.firstOrNull { data.optString(it).isNotBlank() }?.let(data::optString).orEmpty()
        val buttonName = value("button_name", "buttonName")
        val enabled = data.optBoolean("enabled", false)
        if (!enabled) return OidcServerPresentation(null, buttonName, false)
        val configuration = OidcConfiguration(
            authorizationEndpoint = value("authorization_endpoint", "authorization_url", "authorize"),
            tokenEndpoint = value("token_endpoint", "token_url", "token"),
            issuer = value("issuer").ifBlank { serverApiUrl },
            clientId = value("client_id", "clientId"),
            jwksEndpoint = value("jwks_uri", "jwks_endpoint").ifBlank { null },
        )
        val valid = configuration.authorizationEndpoint.startsWith("http") &&
            configuration.tokenEndpoint.startsWith("http") && configuration.clientId.isNotBlank()
        return OidcServerPresentation(if (valid) configuration else null, buttonName, enabled = true)
    }
}
