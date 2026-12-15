package com.nrlptt.pttapp.auth

import org.json.JSONObject

data class OidcServerPresentation(
    val configuration: OidcConfiguration?,
    val buttonName: String,
    val enabled: Boolean = configuration != null,
    val tokenLoginEnabled: Boolean = false,
    val issuer: String = "",
)

object OidcServerConfiguration {
    fun parse(json: JSONObject, serverApiUrl: String): OidcServerPresentation {
        val root = json.optJSONObject("data") ?: JSONObject()
        val data = root.optJSONObject("config") ?: root
        fun value(vararg keys: String): String = keys.firstOrNull { data.optString(it).isNotBlank() }?.let(data::optString).orEmpty()
        val buttonName = value("button_name", "buttonName")
        val enabled = data.optBoolean("enabled", false)
        val tokenLoginEnabled = data.optBoolean("token_login", data.optBoolean("tokenLogin", false))
        val rawIssuer = value("issuer").trim().trimEnd('/')
        val normalizedIssuer = if (rawIssuer.startsWith("http://") || rawIssuer.startsWith("https://")) rawIssuer else ""
        if (!enabled) {
            return OidcServerPresentation(
                configuration = null,
                buttonName = buttonName,
                enabled = false,
                tokenLoginEnabled = tokenLoginEnabled,
                issuer = normalizedIssuer,
            )
        }
        val configuration = OidcConfiguration(
            authorizationEndpoint = value("authorization_endpoint", "authorization_url", "authorize"),
            tokenEndpoint = value("token_endpoint", "token_url", "token"),
            issuer = rawIssuer.ifBlank { serverApiUrl },
            clientId = value("client_id", "clientId"),
            jwksEndpoint = value("jwks_uri", "jwks_endpoint").ifBlank { null },
        )
        val valid = configuration.authorizationEndpoint.startsWith("http") &&
            configuration.tokenEndpoint.startsWith("http") && configuration.clientId.isNotBlank()
        return OidcServerPresentation(
            configuration = if (valid) configuration else null,
            buttonName = buttonName,
            enabled = true,
            tokenLoginEnabled = tokenLoginEnabled,
            issuer = normalizedIssuer,
        )
    }
}
