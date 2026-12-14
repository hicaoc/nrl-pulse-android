package com.nrlptt.pttapp.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class OidcTokenValidatorTest {
    @Test fun rsaIdTokenRequiresValidSignatureClaimsAndNonce() {
        val generator = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val pair = generator.generateKeyPair()
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("{\"alg\":\"RS256\",\"kid\":\"key-1\"}".toByteArray())
        val payload = encoder.encodeToString("{\"iss\":\"https://id.example\",\"aud\":\"nrl\",\"nonce\":\"nonce-1\",\"exp\":4102444800}".toByteArray())
        val signed = "$header.$payload"
        val signature = Signature.getInstance("SHA256withRSA").apply { initSign(pair.private); update(signed.toByteArray()) }.sign()
        val jwt = "$signed.${encoder.encodeToString(signature)}"
        val jwks = org.json.JSONObject().put("keys", org.json.JSONArray().put(org.json.JSONObject()
            .put("kid", "key-1").put("kty", "RSA").put("alg", "RS256")
            .put("n", encoder.encodeToString(unsigned((pair.public as java.security.interfaces.RSAPublicKey).modulus.toByteArray())))
            .put("e", encoder.encodeToString(unsigned((pair.public as java.security.interfaces.RSAPublicKey).publicExponent.toByteArray())))))
        val validator = OidcTokenValidator("https://id.example", "nrl")
        assertEquals("nonce-1", validator.validate(jwt, jwks, "nonce-1").nonce)
        assertTrue(runCatching { validator.validate(jwt, jwks, "wrong") }.isFailure)
        assertTrue(runCatching { validator.validate("$jwt.x", jwks, "nonce-1") }.isFailure)
    }

    private fun unsigned(bytes: ByteArray): ByteArray = bytes.dropWhile { it == 0.toByte() }.toByteArray()
}
