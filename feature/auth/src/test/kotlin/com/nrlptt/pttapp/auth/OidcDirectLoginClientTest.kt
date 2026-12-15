package com.nrlptt.pttapp.auth

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder

class OidcDirectLoginClientTest {
    @Test fun completesFullFourStepOidcExchangeWithoutBrowser() = runTest {
        val hamId = MockWebServer()
        val nrl = MockWebServer()
        hamId.start()
        nrl.start()
        try {
            val nrlBase = nrl.url("").toString().trimEnd('/')
            val hamIdBase = hamId.url("").toString().trimEnd('/')
            var authorizeBody: JSONObject? = null
            var authorizeHeader: String? = null
            var callbackCookie: String? = null

            hamId.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                    "/api/auth/login" -> {
                        val body = JSONObject(request.body.readUtf8())
                        assertEquals("BG1ABC", body.getString("username"))
                        assertEquals("secret123", body.getString("password"))
                        MockResponse()
                            .setResponseCode(200)
                            .setBody("""{"token":"hamid-session-jwt","user":{"callsign":"BG1ABC"}}""")
                    }
                    "/oauth/authorize" -> {
                        authorizeHeader = request.getHeader("Authorization")
                        authorizeBody = JSONObject(request.body.readUtf8())
                        val redirect = "$nrlBase/user/oidc/callback?code=auth-code-99&state=state-1"
                        MockResponse()
                            .setResponseCode(200)
                            .setBody(JSONObject().put("redirect", redirect).toString())
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }

            nrl.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when {
                    request.path == "/user/oidc/login" -> {
                        val redirectUri = URLEncoder.encode("$nrlBase/user/oidc/callback", "UTF-8")
                        val location = "$hamIdBase/oauth/authorize?client_id=nrl-client&redirect_uri=$redirectUri&response_type=code&scope=openid+profile+email&state=state-1&nonce=nonce-1&code_challenge=ch-1&code_challenge_method=S256"
                        MockResponse()
                            .setResponseCode(302)
                            .addHeader("Set-Cookie", "oidc_state=state-1|nonce-1|ver-1; Path=/; Max-Age=600; HttpOnly")
                            .addHeader("Location", location)
                    }
                    request.path?.startsWith("/user/oidc/callback?") == true -> {
                        callbackCookie = request.getHeader("Cookie")
                        assertTrue(request.path!!.contains("code=auth-code-99"))
                        assertTrue(request.path!!.contains("state=state-1"))
                        MockResponse()
                            .setResponseCode(302)
                            .addHeader("Location", "/#/oidc-callback?token=nrl-final-jwt")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }

            val token = OidcDirectLoginClient().login(nrlBase, " BG1ABC ", "secret123")
            assertEquals("nrl-final-jwt", token)
            assertEquals("Bearer hamid-session-jwt", authorizeHeader)
            assertEquals("nrl-client", authorizeBody?.getString("client_id"))
            assertEquals("openid profile email", authorizeBody?.getString("scope"))
            assertEquals("S256", authorizeBody?.getString("code_challenge_method"))
            assertEquals(true, authorizeBody?.getBoolean("approve"))
            assertEquals("oidc_state=state-1|nonce-1|ver-1", callbackCookie)
        } finally {
            hamId.shutdown()
            nrl.shutdown()
        }
    }

    @Test fun surfacesServerOidcCallbackErrorMessage() = runTest {
        val hamId = MockWebServer()
        val nrl = MockWebServer()
        hamId.start()
        nrl.start()
        try {
            val nrlBase = nrl.url("").toString().trimEnd('/')
            val hamIdBase = hamId.url("").toString().trimEnd('/')

            hamId.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                    "/api/auth/login" -> MockResponse().setBody("""{"token":"hamid-jwt"}""")
                    "/oauth/authorize" -> MockResponse().setBody(
                        JSONObject().put("redirect", "$nrlBase/user/oidc/callback?code=c1&state=s1").toString(),
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
            nrl.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when {
                    request.path == "/user/oidc/login" -> MockResponse()
                        .setResponseCode(302)
                        .addHeader("Set-Cookie", "oidc_state=s1|n1|v1; Path=/")
                        .addHeader("Location", "$hamIdBase/oauth/authorize?client_id=c&redirect_uri=$nrlBase/user/oidc/callback&state=s1")
                    request.path?.startsWith("/user/oidc/callback?") == true -> MockResponse()
                        .setResponseCode(302)
                        .addHeader("Location", "/#/login?oidc_error=account+disabled")
                    else -> MockResponse().setResponseCode(404)
                }
            }

            val err = runCatching {
                OidcDirectLoginClient().login(nrlBase, "BG1ABC", "pass")
            }.exceptionOrNull() as OidcDirectLoginException
            assertEquals(OidcDirectLoginErrorKind.CALLBACK_ERROR, err.kind)
            assertEquals("account disabled", err.detail)
        } finally {
            hamId.shutdown()
            nrl.shutdown()
        }
    }

    @Test fun rejectsInvalidCredentialsAndForeignCallbackHosts() = runTest {
        val hamId = MockWebServer()
        val nrl = MockWebServer()
        hamId.start()
        nrl.start()
        try {
            val nrlBase = nrl.url("").toString().trimEnd('/')
            val hamIdBase = hamId.url("").toString().trimEnd('/')

            hamId.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                    "/api/auth/login" -> MockResponse().setResponseCode(400).setBody("""{"error":"bad password"}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
            nrl.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = MockResponse()
                    .setResponseCode(302)
                    .addHeader("Set-Cookie", "oidc_state=s1|n1|v1; Path=/")
                    .addHeader("Location", "$hamIdBase/oauth/authorize?client_id=c&redirect_uri=$nrlBase/user/oidc/callback&state=s1")
            }

            val err = runCatching {
                OidcDirectLoginClient().login(nrlBase, "BG1ABC", "wrong")
            }.exceptionOrNull() as OidcDirectLoginException
            assertEquals(OidcDirectLoginErrorKind.INVALID_CREDENTIALS, err.kind)
            assertEquals("bad password", err.detail)
        } finally {
            hamId.shutdown()
            nrl.shutdown()
        }
    }
}
