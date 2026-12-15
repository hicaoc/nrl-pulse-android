package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.protocol.FmoBase64Url
import com.nrlptt.pttapp.protocol.FmoEd25519
import com.nrlptt.pttapp.security.fmo.FmoCertificateSlot
import com.nrlptt.pttapp.security.fmo.FmoCertificateStore
import com.nrlptt.pttapp.security.fmo.MemoryFmoSecretStorage
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FmoActivationClientTest {
    @Test fun activateRequestCborAndJsonMatchGoldenVectors() {
        val fields = goldenFields()
        assertEquals(("8A63464D4F046B616374697661746552657146D0CF13510C4C1A6A4ADDFF" +
            "4601020304050665342E302E30582007070707070707070707070707070707070707" +
            "0707070707070707070707070762434E5820ED4928C628D1C2C6EAE903389059" +
            "95612959273A5C63F93636C14614AC8737D1"), fields.cborData().hex(true))
        val body = JSONObject(String(fields.jsonData(ByteArray(64) { 0xab.toByte() })))
        assertEquals("D0CF13510C4C", body.getString("mac"))
        assertEquals(1783291391L, body.getLong("timestamp"))
        assertEquals("010203040506", body.getString("nonce"))
        assertEquals("07".repeat(32), body.getString("firmwareHash"))
        assertEquals("ab".repeat(64), body.getString("signature"))
    }

    @Test fun bindThenActivateUsesExactRequestsAndImportsChain() = runTest {
        val fixture = clientWithKey()
        fixture.transport.activationData = activationResponse(ByteArray(32) { it.toByte() })
        val identity = fixture.client.activate("oidc-server-token", 1500, ByteArray(6) { (it + 1).toByte() }, "3.3.6")
        assertEquals("BD4XGT", identity.callsign)
        assertEquals(796uL, identity.uid)
        assertEquals(listOf("/api/account/devices/bind", "/api/device/activate", "/api/ca/root.json"), fixture.transport.requests.map { it.url.substringAfter("hamptt.com") })
        fixture.transport.requests.take(2).forEach { request ->
            assertEquals("POST", request.method)
            assertEquals("Bearer oidc-server-token", request.headers["Authorization"])
            assertEquals("oidc-server-token", request.headers["x-token"])
            assertEquals("application/json", request.headers["Content-Type"])
        }
        val bind = JSONObject(String(fixture.transport.requests[0].body!!))
        assertEquals("D0CF13510C4C", bind.getString("mac"))
        assertEquals("PTTApp Android", bind.getString("model"))
        val activate = JSONObject(String(fixture.transport.requests[1].body!!))
        assertEquals(1500L, activate.getLong("timestamp"))
        assertEquals("CN", activate.getString("countryCode"))
        assertEquals(FmoActivation.firmwareHash("com.nrlptt.pttapp", "3.3.6").hex(), activate.getString("firmwareHash"))
        val signature = activate.getString("signature").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val fields = FmoActivationRequest(ByteArray(6) { (it + 1).toByte() }, 1500u, ByteArray(6) { (it + 1).toByte() }, "3.3.6", FmoActivation.firmwareHash("com.nrlptt.pttapp", "3.3.6"), "CN", FmoEd25519.publicKey(ByteArray(32) { it.toByte() }))
        fields.deviceId[0] = 0xd0.toByte(); fields.deviceId[1] = 0xcf.toByte(); fields.deviceId[2] = 0x13; fields.deviceId[3] = 0x51; fields.deviceId[4] = 0x0c; fields.deviceId[5] = 0x4c
        assertTrue(FmoEd25519.verify(FmoEd25519.publicKey(ByteArray(32) { it.toByte() }), fields.cborData(), signature))
    }

    @Test fun missingOrBlankTokenNeverCallsTransport() = runTest {
        val fixture = clientWithKey(false)
        listOf(null, "", " \n").forEach { token ->
            val error = runCatching { fixture.client.activate(token, 1500, firmwareVersion = "1") }.exceptionOrNull() as FmoActivationException
            assertEquals(FmoActivationErrorKind.MISSING_TOKEN, error.kind)
        }
        assertTrue(fixture.transport.requests.isEmpty())
    }

    @Test fun bindUnauthorizedConflictAndBusinessFailureBlockActivation() = runTest {
        listOf(401, 409).forEach { status ->
            val fixture = clientWithKey()
            fixture.transport.bindStatus = status
            fixture.transport.bindData = JSONObject().put("error", "bind error").toString().toByteArray()
            val error = runCatching { fixture.client.activate("token", 1500, firmwareVersion = "1") }.exceptionOrNull()
            assertTrue(error!!.message!!.contains("HTTP $status"))
            assertEquals(1, fixture.transport.requests.size)
            assertTrue(runCatching { fixture.store.load(FmoCertificateSlot.USER) }.isFailure)
        }
        val business = clientWithKey()
        business.transport.bindData = JSONObject().put("result", "error").put("code", -1).put("reason", "绑定信息无效").toString().toByteArray()
        assertTrue(runCatching { business.client.activate("token", 1500, firmwareVersion = "1") }.exceptionOrNull()!!.message!!.contains("绑定信息无效"))
        assertEquals(1, business.transport.requests.size)
    }

    @Test fun activationHttpErrorAndPendingDoNotImport() = runTest {
        val http = clientWithKey()
        http.transport.activationStatus = 500
        http.transport.activationData = JSONObject().put("error", "证书签发暂不可用").toString().toByteArray()
        assertTrue(runCatching { http.client.activate("token", 1500, firmwareVersion = "1") }.exceptionOrNull()!!.message!!.contains("HTTP 500"))
        assertTrue(runCatching { http.store.load(FmoCertificateSlot.USER) }.isFailure)
        val pending = clientWithKey()
        pending.transport.activationData = JSONObject().put("result", "pending").put("code", 100).put("reason", "等待审核").toString().toByteArray()
        val error = runCatching { pending.client.activate("token", 1500, firmwareVersion = "1") }.exceptionOrNull() as FmoActivationException
        assertEquals(100, error.code)
        assertEquals("已转人工审核：请审核通过后重试", error.message)
        assertTrue(runCatching { pending.store.load(FmoCertificateSlot.USER) }.isFailure)
    }

    @Test fun serverErrorCodesUseChineseMapping() {
        val expected = mapOf(1 to "本机设备 ID 未绑定用户", 2 to "本机设备 ID 未登记", 3 to "时间戳误差", 4 to "重放", 5 to "请求格式", 6 to "国家码", 7 to "封禁", 8 to "频率限制", 9 to "签名验证", 10 to "平台 CA", 100 to "人工审核")
        expected.forEach { (code, text) -> assertTrue(FmoActivationException.server(code, "detail").message!!.contains(text)) }
        assertEquals("激活失败 code=42：需要补充资料", FmoActivationException.server(42, "需要补充资料").message)
        assertTrue(FmoActivationException(FmoActivationErrorKind.HTTP, 401, message = "").requiresAuthentication)
        assertFalse(FmoActivationException.server(100, "").requiresAuthentication)
    }

    @Test fun rootFailuresMismatchAndPublicGetDoNotPartiallyImport() = runTest {
        listOf(404, 200).forEach { status ->
            val fixture = clientWithKey()
            fixture.transport.activationData = activationResponse(ByteArray(32) { it.toByte() })
            fixture.transport.rootStatus = status
            fixture.transport.rootData = if (status == 404) "{}".toByteArray() else "not-json".toByteArray()
            assertTrue(runCatching { fixture.client.activate("token", 1500, firmwareVersion = "1") }.exceptionOrNull()!!.message!!.contains("获取根证书失败"))
            assertTrue(runCatching { fixture.store.load(FmoCertificateSlot.USER) }.isFailure)
        }
        val mismatch = clientWithKey()
        mismatch.transport.activationData = activationResponse(ByteArray(32) { it.toByte() })
        mismatch.transport.rootData = currentRoot()
        assertTrue(runCatching { mismatch.client.activate("token", 1500, firmwareVersion = "1") }.isFailure)
        assertTrue(runCatching { mismatch.store.load(FmoCertificateSlot.USER) }.isFailure)
        val public = clientWithKey()
        public.transport.activationData = activationResponse(ByteArray(32) { it.toByte() })
        public.client.activate("secret", 1500, ByteArray(6) { (it + 1).toByte() }, "1")
        val root = public.transport.requests.last()
        assertEquals("GET", root.method)
        assertNull(root.body)
        assertNull(root.headers["Authorization"])
        assertNull(root.headers["x-token"])
    }

    @Test fun mismatchedReturnedUserCertificateDoesNotPartiallyImport() = runTest {
        val fixture = clientWithKey()
        fixture.transport.activationData = activationResponse(ByteArray(32) { (it + 1).toByte() })
        assertTrue(runCatching { fixture.client.activate("token", 1500, firmwareVersion = "1") }.isFailure)
        assertArrayEquals(ByteArray(32) { it.toByte() }, fixture.store.load(FmoCertificateSlot.DEVICE_KEY))
        assertTrue(runCatching { fixture.store.load(FmoCertificateSlot.USER) }.isFailure)
    }

    @Test fun deviceIdIsStableAndDeviceKeyGeneratesOnce() {
        val identifiers = MemoryFmoSecretStorage()
        var generated = 0
        val directory = Files.createTempDirectory("fmo-activation-key").toFile()
        val store = FmoCertificateStore(directory, MemoryFmoSecretStorage())
        val firstClient = FmoActivationClient(store, identifiers, randomBytes = { count -> generated++; ByteArray(count) { (it + 10).toByte() } })
        val secondClient = FmoActivationClient(store, identifiers, randomBytes = { error("must reuse") })
        val first = firstClient.ensureDeviceId()
        assertArrayEquals(byteArrayOf(10, 11, 12, 13, 14, 15), first)
        assertArrayEquals(first, secondClient.ensureDeviceId())
        assertEquals(1, generated)
        val key1 = firstClient.ensureDeviceKey()
        val key2 = firstClient.ensureDeviceKey()
        assertArrayEquals(key1.seed, key2.seed)
        assertArrayEquals(FmoEd25519.publicKey(key1.seed), key1.publicKey)
        assertFalse(File(directory, "cert_devicekey.json").exists())
    }

    @Test fun corruptStoredDeviceIdAndSeedAreNotReplaced() {
        val identifiers = MemoryFmoSecretStorage().apply { save(ByteArray(5)) }
        val secrets = MemoryFmoSecretStorage().apply { save(ByteArray(31)) }
        val client = FmoActivationClient(FmoCertificateStore(Files.createTempDirectory("fmo-corrupt").toFile(), secrets), identifiers)
        assertTrue(runCatching { client.ensureDeviceId() }.isFailure)
        assertTrue(runCatching { client.ensureDeviceKey() }.isFailure)
        assertEquals(5, identifiers.savedData!!.size)
        assertEquals(31, secrets.savedData!!.size)
    }

    @Test fun activateDeviceForApiTokenWorksWithoutBindTokenAndPersistsIssuedToken() = runTest {
        val secrets = MemoryFmoSecretStorage().apply { save(ByteArray(32) { it.toByte() }) }
        val identifiers = MemoryFmoSecretStorage().apply { save(byteArrayOf(0xd0.toByte(), 0xcf.toByte(), 0x13, 0x51, 0x0c, 0x4c)) }
        val store = FmoCertificateStore(Files.createTempDirectory("fmo-device-token").toFile(), secrets)
        val transport = FakeTransport()
        val issuedCallbacks = mutableListOf<Pair<String, String>>()
        val client = FmoActivationClient(store, identifiers, transport, onApiTokenIssued = { url, token -> issuedCallbacks += url to token })
        transport.activationData = JSONObject()
            .put("result", "ok")
            .put("code", 0)
            .put("apiTokenIssued", true)
            .put("apiToken", "hamid_pat_device123")
            .put("certPackage", JSONObject().put("userCert", JSONObject().put("subject", JSONObject().put("callsign", "bg1abc"))))
            .toString()
            .toByteArray()

        val result = client.activateDeviceForApiToken(1500, baseUrl = "https://id.example/", firmwareVersion = "3.4.0")
        assertEquals("D0CF13510C4C", result.mac)
        assertEquals("BG1ABC", result.callsign)
        assertTrue(result.apiTokenIssued)
        assertEquals("hamid_pat_device123", result.apiToken)
        assertEquals(listOf("https://id.example/api/device/activate"), transport.requests.map { it.url })
        assertNull(transport.requests.single().headers["Authorization"])
        assertNull(transport.requests.single().headers["x-token"])
        assertEquals(listOf("https://id.example" to "hamid_pat_device123"), issuedCallbacks)
    }

    @Test fun activateDeviceForApiTokenWithBindTokenAndAlreadyIssuedHandling() = runTest {
        val fixture = clientWithKey()
        fixture.transport.activationData = JSONObject()
            .put("result", "ok")
            .put("code", 0)
            .put("apiTokenIssued", false)
            .toString()
            .toByteArray()

        val result = fixture.client.activateDeviceForApiToken(1500, baseUrl = "https://id.example", bindToken = "hamid-jwt", firmwareVersion = "3.4.0")
        assertEquals(listOf("https://id.example/api/account/devices/bind", "https://id.example/api/device/activate"), fixture.transport.requests.map { it.url })
        assertEquals("Bearer hamid-jwt", fixture.transport.requests[0].headers["Authorization"])
        assertFalse(result.apiTokenIssued)
        assertNull(result.apiToken)
    }

    @Test fun loginHamIdReturnsTokenAndUppercaseCallsign() = runTest {
        val fixture = clientWithKey()
        fixture.transport.loginData = JSONObject()
            .put("token", "session-jwt")
            .put("user", JSONObject().put("callsign", "bh4rpn"))
            .toString()
            .toByteArray()

        val login = fixture.client.loginHamId("bh4rpn", "secret123", "https://id.example/")
        assertEquals("session-jwt", login.token)
        assertEquals("BH4RPN", login.callsign)
        assertEquals("https://id.example/api/auth/login", fixture.transport.requests.single().url)
    }

    private data class Fixture(val client: FmoActivationClient, val store: FmoCertificateStore, val transport: FakeTransport)
    private fun clientWithKey(withSeed: Boolean = true): Fixture {
        val secrets = MemoryFmoSecretStorage()
        if (withSeed) secrets.save(ByteArray(32) { it.toByte() })
        val identifiers = MemoryFmoSecretStorage().apply { save(byteArrayOf(0xd0.toByte(), 0xcf.toByte(), 0x13, 0x51, 0x0c, 0x4c)) }
        val store = FmoCertificateStore(Files.createTempDirectory("fmo-activation").toFile(), secrets)
        val transport = FakeTransport()
        return Fixture(FmoActivationClient(store, identifiers, transport), store, transport)
    }
    private fun goldenFields() = FmoActivationRequest(
        byteArrayOf(0xd0.toByte(), 0xcf.toByte(), 0x13, 0x51, 0x0c, 0x4c), 1783291391u,
        ByteArray(6) { (it + 1).toByte() }, "4.0.0", ByteArray(32) { 7 }, "CN",
        "ED4928C628D1C2C6EAE90338905995612959273A5C63F93636C14614AC8737D1".chunked(2).map { it.toInt(16).toByte() }.toByteArray(),
    )
    private fun activationResponse(seed: ByteArray): ByteArray {
        val root = JSONObject(String(FmoActivation.BUILTIN_ROOT_CERTIFICATE)).getJSONObject("subject")
        val user = JSONObject().put("issuerSn", 1001).put("iat", 1000).put("exp", 2000)
            .put("subject", JSONObject().put("callsign", "BD4XGT").put("uid", 796).put("publicKey", FmoBase64Url.encode(FmoEd25519.publicKey(seed))))
        val intermediate = JSONObject().put("sn", 1001).put("type", "intermediateCA").put("iat", 900).put("exp", 3000)
            .put("issuer", JSONObject().put("sn", 1).put("name", root.getString("name")).put("publicKey", root.getString("publicKey")))
            .put("subject", JSONObject().put("name", "BG5ESN").put("publicKey", FmoBase64Url.encode(ByteArray(32) { 0x22 })))
        return JSONObject().put("result", "ok").put("code", 0).put("certPackage", JSONObject().put("userCert", user).put("intermediateCert", intermediate)).toString().toByteArray()
    }
    private fun currentRoot(): ByteArray {
        val root = JSONObject(String(FmoActivation.BUILTIN_ROOT_CERTIFICATE))
        root.getJSONObject("subject").put("name", "BD4RFG").put("publicKey", FmoBase64Url.encode(ByteArray(32) { 0x33 }))
        return root.toString().toByteArray()
    }
}

private class FakeTransport : FmoHttpTransport {
    val requests = mutableListOf<FmoHttpRequest>()
    var loginData = "{}".toByteArray()
    var loginStatus = 200
    var bindData = "{}".toByteArray()
    var bindStatus = 200
    var activationData = ByteArray(0)
    var activationStatus = 200
    var rootData = FmoActivation.BUILTIN_ROOT_CERTIFICATE
    var rootStatus = 200
    override suspend fun execute(request: FmoHttpRequest): FmoHttpResponse {
        requests += request
        return when {
            request.url.endsWith("/api/auth/login") -> FmoHttpResponse(loginStatus, loginData)
            request.url.endsWith("/api/account/devices/bind") -> FmoHttpResponse(bindStatus, bindData)
            request.url.endsWith("/api/device/activate") -> FmoHttpResponse(activationStatus, activationData)
            else -> FmoHttpResponse(rootStatus, rootData)
        }
    }
}
