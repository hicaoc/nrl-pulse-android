package com.nrlptt.pttapp.protocol

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FmoProtocolTest {
    private val realCertificate = "imNGTU8EaHVzZXJDZXJ0GQPpZkJENkpEVRkCaFggIFRhZW0zYdC3wOanssyDfaxSdSYTX_V_tARfaz1zKN4aajEeqBpsElIoWED2Z-y8Lfwu8M0LaDtr9xR55ODnyZ5jtBnwyG4IAXdbCTH4NkOXvYlvOUTr8ANQte1t4ApL247Ducx2b1HBPRMK"

    @Test fun base64UrlReferenceVectorAndMalformedInputs() {
        assertEquals("-_8", FmoBase64Url.encode(byteArrayOf(0xfb.toByte(), 0xff.toByte())))
        assertArrayEquals(byteArrayOf(0xfb.toByte(), 0xff.toByte()), FmoBase64Url.decode("-_8"))
        assertEquals("hello world", String(FmoBase64Url.decode("aGVsbG8gd29ybGQ=")))
        listOf("a", "a+", "a/", "a=bb", "YWJj=", "a b", "AB").forEach {
            assertTrue(it, runCatching { FmoBase64Url.decode(it) }.isFailure)
        }
    }

    @Test fun cborTbsMatchesReferenceVector() {
        val value = FmoCborValue.FmoArray(listOf(
            FmoCborValue.Text("FMO"), FmoCborValue.Unsigned(4u), FmoCborValue.Text("userCert"), FmoCborValue.Unsigned(1001u),
            FmoCborValue.Text("BG9JYT"), FmoCborValue.Unsigned(447u), FmoCborValue.Bytes(ByteArray(32) { it.toByte() }),
            FmoCborValue.Unsigned(1000u), FmoCborValue.Unsigned(31537000u),
        ))
        assertEquals("8963464d4f046875736572436572741903e9664247394a59541901bf5820000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f1903e81a01e13768", value.encode().hex())
        assertEquals(value, FmoCborValue.decode(value.encode()))
    }

    @Test fun cborRoundTripsSupportedValuesAndTextBytes() {
        val value = FmoCborValue.FmoArray(listOf(
            FmoCborValue.Unsigned(ULong.MAX_VALUE), FmoCborValue.Negative(Long.MIN_VALUE), FmoCborValue.Negative(-1),
            FmoCborValue.Bytes(byteArrayOf(0, 1, -1)), FmoCborValue.Text("FMO"), FmoCborValue.FmoArray(emptyList()),
        ))
        assertEquals(value, FmoCborValue.decode(value.encode()))
        assertArrayEquals(byteArrayOf(0x61, 0xff.toByte()), FmoCborValue.TextBytes(byteArrayOf(0xff.toByte())).encode())
    }

    @Test fun cborRejectsTruncationTrailingBytesAndExcessiveNesting() {
        val inputs = listOf(
            byteArrayOf(0x18), byteArrayOf(0x5a, 0, 0, 0, 2, 0), byteArrayOf(0x82.toByte(), 1),
            byteArrayOf(1, 0), byteArrayOf(0x7f, 0xff.toByte()), byteArrayOf(0x63, 0xff.toByte(), 0xff.toByte(), 0xff.toByte()),
            byteArrayOf(0x3b, -1, -1, -1, -1, -1, -1, -1, -1),
        )
        inputs.forEach { assertTrue(runCatching { FmoCborValue.decode(it) }.isFailure) }
        assertTrue(runCatching { FmoCborValue.decode(ByteArray(65) { 0x81.toByte() } + 0) }.isFailure)
    }

    @Test fun aprsReferenceVectors() {
        assertEquals("25988", FmoProtocol.aprsPasscode("W1AW"))
        assertEquals("13023", FmoProtocol.aprsPasscode("N0CALL"))
        assertEquals("20923", FmoProtocol.aprsPasscode("BG9JYT"))
        assertEquals("20923", FmoProtocol.aprsPasscode("bg9jyt-7"))
    }

    @Test fun decodesRealCertificateAndRejectsItsCaSignature() {
        val certificate = FmoCertificate.decode(realCertificate)
        assertEquals("FMO", certificate.magic)
        assertEquals(4uL, certificate.version)
        assertEquals("userCert", certificate.certificateType)
        assertEquals(1001uL, certificate.algorithm)
        assertEquals("BD6JDU", certificate.callsign)
        assertEquals(0x0268uL, certificate.uid)
        assertEquals(32, certificate.publicKey.size)
        assertEquals(64, certificate.caSignature.size)
        assertEquals(32, certificate.fingerprint.size)
        assertFalse(certificate.verifyCa())
    }

    @Test fun certificateRejectsMalformedAndTampering() {
        assertTrue(runCatching { FmoCertificate.decode("AA") }.isFailure)
        val certificate = FmoCertificate.decode(realCertificate)
        val fields = (FmoCborValue.decode(certificate.raw) as FmoCborValue.FmoArray).values.toMutableList()
        fields[5] = FmoCborValue.Unsigned(certificate.uid + 1u)
        val tampered = FmoCertificate.decode(FmoBase64Url.encode(FmoCborValue.FmoArray(fields).encode()))
        assertFalse(tampered.verifyCa())
    }

    @Test fun certificateFingerprintMatchesReferenceSha256() {
        val json = JSONObject()
            .put("issuerSn", 1001).put("iat", 1000).put("exp", 31537000)
            .put("subject", JSONObject().put("callsign", "BG9JYT").put("uid", 447).put("publicKey", "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"))
            .toString().toByteArray()
        assertEquals("e0a59789d33f4632759419418fe8fb600eb7bda4e73a634a229708a22b74644f", FmoProtocol.certificateFingerprint(json).hex())
    }

    @Test fun mqttPasswordRejectsMismatchedDeviceKey() {
        val userCert = userCertificate(FmoEd25519.publicKey(ByteArray(32) { it.toByte() }))
        assertTrue(runCatching {
            FmoProtocol.mqttPassword(userCert, JSONObject().put("sn", 1001).toString().toByteArray(), FmoBase64Url.encode(ByteArray(32) { 0xff.toByte() }), server(), "user", 1786323504u)
        }.isFailure)
    }

    @Test fun mqttPasswordRejectsInvalidCertificateAndFingerprint() {
        assertTrue(runCatching {
            FmoProtocol.mqttPassword(ByteArray(0), ByteArray(0), FmoBase64Url.encode(ByteArray(32)), server().copy(fingerprint = ByteArray(0)), "user", 1u)
        }.isFailure)
    }

    @Test fun serverIdentityUsesBaseCallsignForMqttProofAndPassword() {
        val seed = ByteArray(32) { it.toByte() }
        val userCert = userCertificate(FmoEd25519.publicKey(seed))
        val server = server().copy(callsign = "BG7RXQ-7", uid = 2872u, host = "fmo.hm780.top", port = 1883u)
        assertEquals("BG7RXQ", server.callsign)
        val proof = FmoProtocol.mqttProofCbor(userCert, server, "user", 1786323504u)
        val fields = FmoCborValue.decode(proof) as FmoCborValue.FmoArray
        assertEquals(12, fields.values.size)
        assertEquals(FmoCborValue.Text("BG7RXQ"), fields.values[4])
        val password = FmoProtocol.mqttPassword(userCert, JSONObject().put("sn", 1001).toString().toByteArray(), FmoBase64Url.encode(seed), server, "user", 1786323504u)
        val payload = JSONObject(String(FmoBase64Url.decode(password)))
        assertEquals("BG7RXQ", payload.getString("targetCallsign"))
        assertEquals(64, FmoBase64Url.decode(payload.getJSONObject("proof").getString("signature")).size)
    }

    private fun server() = FmoServerIdentity("BI1THT", 1286u, "fmo.example", 64001u, ByteArray(32) { 0x5a })
    private fun userCertificate(publicKey: ByteArray) = JSONObject()
        .put("issuerSn", 1001).put("iat", 1784899214L).put("exp", 1816435214L)
        .put("subject", JSONObject().put("callsign", "BD4XGT").put("uid", 796).put("publicKey", FmoBase64Url.encode(publicKey)))
        .toString().toByteArray()
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}
