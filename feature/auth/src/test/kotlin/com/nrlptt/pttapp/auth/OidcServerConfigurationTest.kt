package com.nrlptt.pttapp.auth

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OidcServerConfigurationTest {
    @Test fun nestedConfigurationUsesEnabledButtonAndEndpoints() {
        val presentation = OidcServerConfiguration.parse(JSONObject("""
            {"data":{"config":{"enabled":true,"button_name":"NRL SSO","authorization_endpoint":"https://id.example/authorize","token_endpoint":"https://id.example/token","issuer":"https://id.example","client_id":"ptt","jwks_uri":"https://id.example/jwks"}}}
        """.trimIndent()), "https://api.example")
        assertEquals("NRL SSO", presentation.buttonName)
        assertEquals("ptt", presentation.configuration?.clientId)
        assertEquals("https://id.example/jwks", presentation.configuration?.jwksEndpoint)
    }

    @Test fun disabledOrIncompleteConfigurationFallsBackToLocalAuthentication() {
        assertNull(OidcServerConfiguration.parse(JSONObject("""{"data":{"enabled":false}}"""), "https://api.example").configuration)
        assertNull(OidcServerConfiguration.parse(JSONObject("""{"data":{"enabled":true}}"""), "https://api.example").configuration)
        assertTrue(OidcServerConfiguration.parse(JSONObject("""{"data":{}}"""), "https://api.example").buttonName.isEmpty())
    }
}
