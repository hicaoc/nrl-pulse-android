package com.nrlptt.pttapp.auth

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertFalse(presentation.tokenLoginEnabled)
        assertEquals("https://id.example", presentation.issuer)
    }

    @Test fun disabledOrIncompleteConfigurationFallsBackToLocalAuthentication() {
        assertNull(OidcServerConfiguration.parse(JSONObject("""{"data":{"enabled":false}}"""), "https://api.example").configuration)
        assertNull(OidcServerConfiguration.parse(JSONObject("""{"data":{"enabled":true}}"""), "https://api.example").configuration)
        assertTrue(OidcServerConfiguration.parse(JSONObject("""{"data":{}}"""), "https://api.example").buttonName.isEmpty())
        assertFalse(OidcServerConfiguration.parse(JSONObject("""{"data":{"enabled":true,"button_name":"HAM"}}"""), "https://api.example").tokenLoginEnabled)
    }

    @Test fun parsesTokenLoginAndIssuerIndependentlyOfWebOidc() {
        val both = OidcServerConfiguration.parse(JSONObject("""
            {"code":20000,"data":{"enabled":true,"button_name":"HAM ID","token_login":true,"issuer":"https://www.hamptt.com/"}}
        """.trimIndent()), "https://nrl.example")
        assertTrue(both.enabled)
        assertTrue(both.tokenLoginEnabled)
        assertEquals("https://www.hamptt.com", both.issuer)
        assertEquals("HAM ID", both.buttonName)

        val tokenOnly = OidcServerConfiguration.parse(JSONObject("""
            {"code":20000,"data":{"enabled":false,"token_login":true,"issuer":"https://hamid.example/"}}
        """.trimIndent()), "https://nrl.example")
        assertFalse(tokenOnly.enabled)
        assertTrue(tokenOnly.tokenLoginEnabled)
        assertEquals("https://hamid.example", tokenOnly.issuer)
    }
}
