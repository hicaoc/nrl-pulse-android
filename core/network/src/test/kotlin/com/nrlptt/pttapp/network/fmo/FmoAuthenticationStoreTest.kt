package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.security.fmo.FmoIdentity
import com.nrlptt.pttapp.security.fmo.MemoryFmoSecretStorage
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FmoAuthenticationStoreTest {
    @Test fun loginUsesExactRequestAndPersistsTokenIndependently() = runTest {
        val secrets = MemoryFmoSecretStorage()
        val preferences = MemoryFmoAuthPreferences()
        val transport = AuthTransport().apply { data = JSONObject().put("token", "fmo-token").put("user", JSONObject().put("callsign", "BD4XGT")).toString().toByteArray() }
        val store = FmoAuthenticationStore(secrets, preferences, transport)
        store.login("bd4xgt", "correct horse battery staple")
        val request = transport.requests.single()
        assertEquals("https://www.hamptt.com/api/auth/login", request.url)
        assertEquals("POST", request.method)
        assertNull(request.headers["Authorization"])
        assertEquals("bd4xgt", JSONObject(String(request.body!!)).getString("username"))
        assertEquals("fmo-token", store.loadToken())
        assertEquals("BD4XGT", store.authenticatedCallsign)
        assertEquals("fmo-token", FmoAuthenticationStore(secrets, preferences).loadToken())
    }

    @Test fun unauthorizedClearsOnlyFmoToken() = runTest {
        listOf(401, 403).forEach { status ->
            val secrets = MemoryFmoSecretStorage().apply { save("expired-fmo".toByteArray()) }
            val nrl = MemoryFmoSecretStorage().apply { save("nrl-token".toByteArray()) }
            val transport = AuthTransport().apply { this.status = status; data = JSONObject().put("message", "登录失效").toString().toByteArray() }
            val store = FmoAuthenticationStore(secrets, transport = transport)
            val error = runCatching { store.login("BD4XGT", "bad") }.exceptionOrNull() as FmoAuthenticationException
            assertEquals(status, error.status)
            assertTrue(error.requiresAuthentication)
            assertNull(store.loadToken())
            assertEquals("nrl-token", String(nrl.savedData!!))
        }
    }

    @Test fun networkAndMalformedResponsePreserveOldToken() = runTest {
        val networkSecrets = MemoryFmoSecretStorage()
        val networkTransport = AuthTransport().apply { failure = java.io.IOException("offline") }
        assertTrue(runCatching { FmoAuthenticationStore(networkSecrets, transport = networkTransport).login("user", "network-password") }.exceptionOrNull()!!.message!!.contains("网络"))
        assertNull(networkSecrets.savedData)
        val secrets = MemoryFmoSecretStorage().apply { save("existing-token".toByteArray()) }
        val malformed = AuthTransport().apply { data = "not-json".toByteArray() }
        assertTrue(runCatching { FmoAuthenticationStore(secrets, transport = malformed).login("user", "password") }.isFailure)
        assertEquals("existing-token", FmoAuthenticationStore(secrets).loadToken())
    }

    @Test fun activationWithoutTokenPresentsLoginWithoutActivate() = runTest {
        val store = FmoAuthenticationStore(MemoryFmoSecretStorage(), transport = AuthTransport())
        var calls = 0
        val flow = FmoActivationFlow(store) { calls++; FmoIdentity("BD4XGT", 796u) }
        assertNull(flow.requestCertificate())
        assertTrue(flow.isLoginPresented)
        assertEquals(0, calls)
        assertTrue(flow.activationError!!.contains("www.hamptt.com"))
    }

    @Test fun activationUnauthorizedClearsTokenAndPresentsLogin() = runTest {
        val secrets = MemoryFmoSecretStorage().apply { save("expired".toByteArray()) }
        val store = FmoAuthenticationStore(secrets, transport = AuthTransport())
        val flow = FmoActivationFlow(store) { throw FmoActivationException(FmoActivationErrorKind.HTTP, 401, message = "expired") }
        assertNull(flow.requestCertificate())
        assertNull(store.loadToken())
        assertTrue(flow.isLoginPresented)
        assertTrue(flow.certificateActivationRequiresAuthentication)
    }

    @Test fun successfulLoginContinuesCertificateActivation() = runTest {
        val transport = AuthTransport().apply { data = JSONObject().put("token", "new-fmo-token").put("user", JSONObject().put("callsign", "BD4XGT")).toString().toByteArray() }
        val store = FmoAuthenticationStore(MemoryFmoSecretStorage(), transport = transport)
        val tokens = mutableListOf<String?>()
        val flow = FmoActivationFlow(store) { token -> tokens += token; FmoIdentity("BD4XGT", 796u) }
        flow.requestCertificate()
        val identity = flow.login("BD4XGT", "password")
        assertEquals("BD4XGT", identity?.callsign)
        assertEquals(listOf("new-fmo-token"), tokens)
        assertFalse(flow.isLoginPresented)
        assertFalse(flow.isLoggingIn)
        assertNull(flow.activationError)
        assertEquals("证书申请成功：BD4XGT / UID 796", flow.activationMessage)
    }

    @Test fun logoutClearsOnlyFmoToken() {
        val fmo = MemoryFmoSecretStorage().apply { save("fmo".toByteArray()) }
        val nrl = MemoryFmoSecretStorage().apply { save("nrl".toByteArray()) }
        val store = FmoAuthenticationStore(fmo, transport = AuthTransport())
        val flow = FmoActivationFlow(store) { error("must not activate") }
        flow.logout()
        assertNull(store.loadToken())
        assertNull(flow.authenticatedCallsign)
        assertEquals("nrl", String(nrl.savedData!!))
    }
}

private class AuthTransport : FmoHttpTransport {
    val requests = mutableListOf<FmoHttpRequest>()
    var data = ByteArray(0)
    var status = 200
    var failure: Throwable? = null
    override suspend fun execute(request: FmoHttpRequest): FmoHttpResponse {
        requests += request
        failure?.let { throw it }
        return FmoHttpResponse(status, data)
    }
}
