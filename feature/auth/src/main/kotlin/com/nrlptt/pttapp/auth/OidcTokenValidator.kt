package com.nrlptt.pttapp.auth

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.RSAPublicKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class OidcClaims(val nonce: String, val subject: String, val payload: JSONObject)

class OidcTokenValidator(
    private val issuer: String,
    private val clientId: String,
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    fun validate(jwt: String, jwks: JSONObject, expectedNonce: String): OidcClaims {
        val parts = jwt.split('.')
        require(parts.size == 3)
        val header = JSONObject(decode(parts[0]).toString(Charsets.UTF_8))
        require(header.optString("alg") == "RS256")
        val key = selectKey(jwks, header.optString("kid"))
        val publicKey = rsaKey(key)
        val signed = "${parts[0]}.${parts[1]}"
        val verifier = Signature.getInstance("SHA256withRSA").apply { initVerify(publicKey); update(signed.toByteArray(Charsets.US_ASCII)) }
        require(verifier.verify(decode(parts[2])))
        val payload = JSONObject(decode(parts[1]).toString(Charsets.UTF_8))
        require(payload.optString("iss") == issuer)
        val audience = payload.opt("aud")
        require(audience == clientId || (audience as? JSONArray)?.let { array -> (0 until array.length()).any { array.optString(it) == clientId } } == true)
        require(payload.optLong("exp") > nowSeconds())
        val nonce = payload.optString("nonce")
        require(MessageDigest.isEqual(nonce.toByteArray(), expectedNonce.toByteArray()))
        return OidcClaims(nonce, payload.optString("sub"), payload)
    }

    private fun selectKey(jwks: JSONObject, kid: String): JSONObject {
        val keys = jwks.getJSONArray("keys")
        for (index in 0 until keys.length()) {
            val key = keys.getJSONObject(index)
            if (key.optString("kid") == kid && key.optString("kty") == "RSA") return key
        }
        throw OidcException("OIDC signing key is unavailable")
    }

    private fun rsaKey(json: JSONObject): RSAPublicKey {
        val modulus = BigInteger(1, decode(json.getString("n")))
        val exponent = BigInteger(1, decode(json.getString("e")))
        return KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(modulus, exponent)) as RSAPublicKey
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun decode(value: String) =
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(value)
}
