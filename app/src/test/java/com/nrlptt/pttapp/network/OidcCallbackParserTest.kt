package com.nrlptt.pttapp.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OidcCallbackParserTest {
    private val origin = "https://nrl.example.com"

    @Test
    fun extractsTokenFromHashRouteCallback() {
        val result = OidcCallbackParser.inspect(
            "https://nrl.example.com/#/oidc-callback?token=jwt.abc.123&extra=1",
            origin,
        )
        assertEquals(OidcCallbackResult.Token("jwt.abc.123"), result)
    }

    @Test
    fun extractsTokenFromStandardPortVariant() {
        val result = OidcCallbackParser.inspect(
            "https://nrl.example.com:443/#/oidc-callback?token=tok_443",
            origin,
        )
        assertEquals(OidcCallbackResult.Token("tok_443"), result)
    }

    @Test
    fun extractsDecodedOidcError() {
        val result = OidcCallbackParser.inspect(
            "https://nrl.example.com/#/login?oidc_error=%E8%AE%A4%E8%AF%81%E5%A4%B1%E8%B4%A5",
            origin,
        )
        assertEquals(OidcCallbackResult.Error("OIDC 登录失败：认证失败"), result)
    }

    @Test
    fun rejectsCrossOriginSchemeDowngradeAndPortMismatch() {
        assertFalse(OidcCallbackParser.matchesExpectedOrigin("https://evil.com/#/oidc-callback?token=x", origin))
        assertFalse(OidcCallbackParser.matchesExpectedOrigin("http://nrl.example.com/#/oidc-callback?token=x", origin))
        assertFalse(OidcCallbackParser.matchesExpectedOrigin("https://nrl.example.com:8443/#/oidc-callback?token=x", origin))
        assertEquals(
            OidcCallbackResult.Ignore,
            OidcCallbackParser.inspect("https://evil.com/#/oidc-callback?token=spoofed", origin),
        )
    }

    @Test
    fun ignoresNonCallbackSameOriginPages() {
        assertTrue(OidcCallbackParser.matchesExpectedOrigin("https://nrl.example.com/user/oidc/login", origin))
        assertEquals(
            OidcCallbackResult.Ignore,
            OidcCallbackParser.inspect("https://nrl.example.com/user/oidc/login", origin),
        )
        assertEquals(
            OidcCallbackResult.Ignore,
            OidcCallbackParser.inspect("https://nrl.example.com/#/login?token=ignored", origin),
        )
    }
}
