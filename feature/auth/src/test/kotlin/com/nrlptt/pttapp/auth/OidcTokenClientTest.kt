package com.nrlptt.pttapp.auth

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.URI
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64

class OidcTokenClientTest {
    @Test fun tokenExchangeUsesPkceAndValidatesSignedIdentityToken() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val encoder = Base64.getUrlEncoder().withoutPadding()
            val issuer = server.url("/").toString().trimEnd('/')
            val header = encoder.encodeToString("{\"alg\":\"RS256\",\"kid\":\"one\"}".toByteArray())
            val payload = encoder.encodeToString("{\"iss\":\"$issuer\",\"aud\":\"nrl\",\"nonce\":\"nonce\",\"sub\":\"user\",\"exp\":4102444800}".toByteArray())
            val signed = "$header.$payload"
            val signature = Signature.getInstance("SHA256withRSA").apply { initSign(pair.private); update(signed.toByteArray()) }.sign()
            val jwt = "$signed.${encoder.encodeToString(signature)}"
            server.enqueue(MockResponse().setBody(JSONObject().put("access_token", "access").put("id_token", jwt).toString()))
            val public = pair.public as RSAPublicKey
            val key = JSONObject().put("kid", "one").put("kty", "RSA")
                .put("n", encoder.encodeToString(public.modulus.toByteArray())).put("e", encoder.encodeToString(public.publicExponent.toByteArray()))
            server.enqueue(MockResponse().setBody(JSONObject().put("keys", JSONArray().put(key)).toString()))
            val config = OidcConfiguration(server.url("/authorize").toString(), server.url("/token").toString(), issuer, "nrl", jwksEndpoint = server.url("/jwks").toString())
            val request = OidcRequest("", "state", "nonce", "verifier", URI("pttapp://oidc/callback"))
            val result = OidcTokenClient().exchange(config, request, "code")
            assertEquals("access", result.accessToken)
            assertEquals("user", result.claims.subject)
            val tokenRequest = server.takeRequest()
            assertEquals("/token", tokenRequest.path)
            val form = tokenRequest.body.readUtf8()
            assertEquals(true, form.contains("code_verifier=verifier") && form.contains("code=code"))
            assertEquals("/jwks", server.takeRequest().path)
        } finally { server.shutdown() }
    }
}
