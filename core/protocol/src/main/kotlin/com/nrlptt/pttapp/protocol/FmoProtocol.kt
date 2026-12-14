package com.nrlptt.pttapp.protocol

import java.security.MessageDigest
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.json.JSONArray
import org.json.JSONObject

object FmoEd25519 {
    fun publicKey(seed: ByteArray): ByteArray {
        require(seed.size == 32) { "Invalid Ed25519 seed" }
        return Ed25519PrivateKeyParameters(seed, 0).generatePublicKey().encoded
    }
    fun sign(seed: ByteArray, data: ByteArray): ByteArray {
        require(seed.size == 32) { "Invalid Ed25519 seed" }
        val signer = Ed25519Signer()
        signer.init(true, Ed25519PrivateKeyParameters(seed, 0))
        signer.update(data, 0, data.size)
        return signer.generateSignature()
    }
    fun verify(publicKey: ByteArray, data: ByteArray, signature: ByteArray): Boolean = runCatching {
        require(publicKey.size == 32 && signature.size == 64)
        val signer = Ed25519Signer()
        signer.init(false, Ed25519PublicKeyParameters(publicKey, 0))
        signer.update(data, 0, data.size)
        signer.verifySignature(signature)
    }.getOrDefault(false)
}

data class FmoCertificate(
    val magic: String,
    val version: ULong,
    val certificateType: String,
    val algorithm: ULong,
    val callsign: String,
    val uid: ULong,
    val publicKey: ByteArray,
    val issuedAt: ULong,
    val expiresAt: ULong,
    val caSignature: ByteArray,
    val raw: ByteArray,
) {
    val fingerprint: ByteArray get() = MessageDigest.getInstance("SHA-256").digest(tbs().encode())
    fun verifyCa(rootPublicKey: ByteArray = FmoBase64Url.decode("DCeeVS320f36ToVP2eOADVN-Q0LzpMYmiVkmNYzuysY")): Boolean {
        if (FmoEd25519.verify(rootPublicKey, tbs().encode(), caSignature)) return true
        return raw.size > 66 && FmoEd25519.verify(rootPublicKey, raw.copyOf(raw.size - 66), caSignature)
    }

    internal fun tbs() = FmoCborValue.FmoArray(listOf(
        FmoCborValue.Text("FMO"), FmoCborValue.Unsigned(4u), FmoCborValue.Text("userCert"),
        FmoCborValue.Unsigned(algorithm), FmoCborValue.Text(callsign), FmoCborValue.Unsigned(uid),
        FmoCborValue.Bytes(publicKey), FmoCborValue.Unsigned(issuedAt), FmoCborValue.Unsigned(expiresAt),
    ))

    companion object {
        fun decode(base64Url: String): FmoCertificate {
            val raw = FmoBase64Url.decode(base64Url)
            val fields = FmoCborValue.decode(raw) as? FmoCborValue.FmoArray
                ?: throw IllegalArgumentException("Invalid FMO certificate")
            require(fields.values.size == 10) { "Invalid FMO certificate fields" }
            val magic = fields.values[0] as? FmoCborValue.Text
            val version = fields.values[1] as? FmoCborValue.Unsigned
            val type = fields.values[2] as? FmoCborValue.Text
            val algorithm = fields.values[3] as? FmoCborValue.Unsigned
            val callsign = fields.values[4] as? FmoCborValue.Text
            val uid = fields.values[5] as? FmoCborValue.Unsigned
            val publicKey = fields.values[6] as? FmoCborValue.Bytes
            val issued = fields.values[7] as? FmoCborValue.Unsigned
            val expires = fields.values[8] as? FmoCborValue.Unsigned
            val signature = fields.values[9] as? FmoCborValue.Bytes
            require(magic?.value == "FMO" && version?.value == 4uL && type?.value == "userCert" &&
                algorithm != null && callsign != null && uid != null && publicKey != null && publicKey.value.size == 32 &&
                issued != null && expires != null && signature != null && signature.value.size == 64) { "Invalid FMO certificate" }
            return FmoCertificate(
                magic.value, version.value, type.value, algorithm.value, callsign.value, uid.value,
                publicKey.value, issued.value, expires.value, signature.value, raw,
            )
        }
    }
}

class FmoServerIdentity(
    callsign: String,
    val uid: ULong,
    val host: String,
    val port: ULong,
    val fingerprint: ByteArray,
) {
    val callsign = callsign.substringBefore('-').trim().uppercase()
    fun copy(callsign: String = this.callsign, uid: ULong = this.uid, host: String = this.host, port: ULong = this.port, fingerprint: ByteArray = this.fingerprint) =
        FmoServerIdentity(callsign, uid, host, port, fingerprint)
}

object FmoProtocol {
    fun aprsPasscode(callsign: String): String {
        var code = 0x73e2
        callsign.substringBefore('-').uppercase().toByteArray().forEachIndexed { position, byte ->
            code = code xor ((byte.toInt() and 0xff) shl if (position % 2 == 0) 8 else 0)
        }
        return (code and 0x7fff).toString()
    }

    fun certificateBlob(userCertJSON: ByteArray): ByteArray = certificateArray(jsonObject(userCertJSON), true).encode()
    fun certificateFingerprint(userCertJSON: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(userCertificateTbs(jsonObject(userCertJSON)).encode())

    fun mqttProofCbor(userCertJSON: ByteArray, server: FmoServerIdentity, role: String, timestamp: ULong): ByteArray =
        FmoCborValue.FmoArray(listOf(
            FmoCborValue.Text("FMO"), FmoCborValue.Unsigned(4u), FmoCborValue.Text("serverAuthorizerReqHttp"),
            FmoCborValue.Unsigned(server.uid), FmoCborValue.Text(server.callsign.uppercase()), FmoCborValue.Unsigned(server.uid),
            FmoCborValue.Text(role), FmoCborValue.Text(server.host), FmoCborValue.Unsigned(server.port),
            FmoCborValue.Bytes(server.fingerprint), FmoCborValue.Unsigned(timestamp), FmoCborValue.Bytes(certificateFingerprint(userCertJSON)),
        )).encode()

    fun mqttPassword(
        userCertJSON: ByteArray,
        intermediateCertJSON: ByteArray,
        seed: String,
        server: FmoServerIdentity,
        role: String,
        timestamp: ULong,
    ): String {
        require(server.fingerprint.size == 32) { "Invalid server fingerprint" }
        val userCert = jsonObject(userCertJSON)
        val intermediate = jsonObject(intermediateCertJSON)
        val certificateKey = decodeKey(string(userCert.getJSONObject("subject"), "publicKey"))
        val seedData = decodeKey(seed)
        require(seedData.size == 32) { "Invalid device seed" }
        require(certificateKey.contentEquals(FmoEd25519.publicKey(seedData))) { "Device key mismatch" }
        val signature = FmoEd25519.sign(seedData, mqttProofCbor(userCertJSON, server, role, timestamp))
        val payload = JSONObject()
            .put("certPackage", JSONObject().put("intermediateCert", intermediate).put("userCert", userCert))
            .put("targetCallsign", server.callsign)
            .put("targetUID", server.uid.toLong())
            .put("role", role)
            .put("targetUrl", server.host)
            .put("targetPort", server.port.toLong())
            .put("serverFingerprint", FmoBase64Url.encode(server.fingerprint))
            .put("timestamp", timestamp.toLong())
            .put("proof", JSONObject().put("signature", FmoBase64Url.encode(signature)))
        return FmoBase64Url.encode(canonicalJson(payload).toByteArray())
    }

    private fun certificateArray(certificate: JSONObject, includeSignature: Boolean): FmoCborValue.FmoArray {
        val fields = userCertificateTbs(certificate).values.toMutableList()
        if (includeSignature) fields += FmoCborValue.Bytes(decodeKey(string(certificate, "signature")))
        return FmoCborValue.FmoArray(fields)
    }

    private fun userCertificateTbs(certificate: JSONObject): FmoCborValue.FmoArray {
        val subject = dictionary(certificate, "subject")
        return FmoCborValue.FmoArray(listOf(
            FmoCborValue.Text("FMO"), FmoCborValue.Unsigned(4u), FmoCborValue.Text("userCert"),
            FmoCborValue.Unsigned(unsigned(certificate, "issuerSn")), FmoCborValue.Text(string(subject, "callsign")),
            FmoCborValue.Unsigned(unsigned(subject, "uid")), FmoCborValue.Bytes(decodeKey(string(subject, "publicKey"))),
            FmoCborValue.Unsigned(unsigned(certificate, "iat")), FmoCborValue.Unsigned(unsigned(certificate, "exp")),
        ))
    }

    fun jsonObject(data: ByteArray): JSONObject {
        val text = String(data, Charsets.UTF_8)
        require(text.isNotBlank()) { "Invalid JSON" }
        return try { JSONObject(text) } catch (error: Throwable) { throw IllegalArgumentException("Invalid JSON", error) }
    }
    fun dictionary(value: JSONObject, key: String): JSONObject = value.optJSONObject(key)
        ?: throw IllegalArgumentException("$key must be an object")
    fun string(value: JSONObject, key: String): String = value.optString(key, null)
        ?: throw IllegalArgumentException("$key must be a string")
    fun unsigned(value: JSONObject, key: String): ULong {
        val item = value.opt(key) ?: throw IllegalArgumentException("$key must be an unsigned integer")
        require(item is Number) { "$key must be an unsigned integer" }
        return item.toString().toULongOrNull() ?: throw IllegalArgumentException("$key must be an unsigned integer")
    }

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    fun decodeKey(input: String): ByteArray {
        val value = input.trim()
        require(value.isNotEmpty()) { "Invalid key" }
        if (value.length % 2 == 0 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        }
        runCatching {
            kotlin.io.encoding.Base64.Default
                .withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT_OPTIONAL)
                .decode(value)
        }.getOrNull()?.let { return it }
        return FmoBase64Url.decode(value)
    }

    private fun canonicalJson(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> buildList { value.keys().forEachRemaining(::add) }.sorted().joinToString(",", "{", "}") { key ->
            "${JSONObject.quote(key)}:${canonicalJson(value.get(key))}"
        }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonicalJson(value.get(it)) }
        is String -> JSONObject.quote(value)
        is Number, is Boolean -> value.toString()
        else -> throw IllegalArgumentException("Unsupported JSON value")
    }
}
