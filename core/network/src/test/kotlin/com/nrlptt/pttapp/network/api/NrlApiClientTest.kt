package com.nrlptt.pttapp.network.api

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NrlApiClientTest {
    private val server = MockWebServer()
    private lateinit var client: NrlApiClient

    @Before fun start() {
        server.start()
        client = NrlApiClient(server.url("/").toString())
        client.token = "secret-token"
    }
    @After fun stop() = server.shutdown()

    @Test fun everyRequiredOperationUsesExactMethodPathAndBody() = runTest {
        assertEquals(28, NrlOperation.entries.size)
        NrlOperation.entries.forEach { operation ->
            server.enqueue(MockResponse().setBody("{\"code\":20000,\"data\":{}}"))
            val body = JSONObject().put("value", 1)
            client.call(operation, body)
            val request = server.takeRequest()
            assertEquals(operation.path, request.path)
            assertEquals(operation.method, request.method)
            if (operation.authenticated || operation.optionalAuthentication) assertEquals("secret-token", request.getHeader("x-token"))
            else assertNull(request.getHeader("x-token"))
            if (operation.method != "GET") assertEquals(1, JSONObject(request.body.readUtf8()).getInt("value"))
        }
    }

    @Test fun publicDeviceAndGroupQueriesAllowAnonymousAccess() = runTest {
        client.token = null
        listOf(NrlOperation.GROUP_GET, NrlOperation.DEVICE_GET).forEach { operation ->
            server.enqueue(MockResponse().setBody("{\"code\":20000,\"data\":{}}"))
            client.call(operation)
            assertNull(server.takeRequest().getHeader("x-token"))
        }
    }

    @Test fun successVariantsAndServerErrorsAreParsed() = runTest {
        server.enqueue(MockResponse().setBody("{\"code\":60204,\"data\":{\"items\":[]}}"))
        assertEquals(60204, client.call(NrlOperation.GROUP_LIST).code)
        server.enqueue(MockResponse().setBody("{\"code\":50000,\"message\":\"server says no\"}"))
        val error = runCatching { client.call(NrlOperation.GROUP_LIST) }.exceptionOrNull() as ApiError
        assertEquals("server says no", error.message)
        assertEquals(50000, error.code)
    }

    @Test fun redirectsAreNotFollowedAndUnauthorizedClearsToken() = runTest {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "https://elsewhere.invalid"))
        assertEquals(302, (runCatching { client.call(NrlOperation.USER_INFO) }.exceptionOrNull() as ApiError).httpStatus)
        assertEquals(0, server.requestCount - 1)
        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
        runCatching { client.call(NrlOperation.USER_INFO) }
        assertNull(client.token)
        server.enqueue(MockResponse().setResponseCode(403).setBody("{}"))
        client.token = "another"
        runCatching { client.call(NrlOperation.USER_INFO) }
        assertNull(client.token)
    }

    @Test fun arrayObjectItemsAndDevmapVariantsAreSupported() {
        val array = JSONObject("{\"data\":{\"items\":[{\"id\":1},{\"id\":2}]}}")
        val objectItems = JSONObject("{\"data\":{\"items\":{\"a\":{\"id\":3},\"b\":{\"id\":4}}}}")
        val devmap = JSONObject("{\"data\":{\"devmap\":{\"a\":{\"callsign\":\"N0CALL\",\"ssid\":7}}}}")
        assertEquals(listOf(1, 2), ApiModels.items(array).map { it.getInt("id") })
        assertEquals(listOf(3, 4), ApiModels.items(objectItems).map { it.getInt("id") })
        assertEquals("N0CALL", ApiModels.devices(devmap).single().callsign)
        assertEquals(7, ApiModels.devices(devmap).single().ssid)
    }

    @Test fun fullFieldDeviceUpdatePreservesUnknownServerFields() {
        val raw = JSONObject("{\"callsign\":\"N0CALL\",\"ssid\":1,\"future_flag\":true,\"nested\":{\"value\":9}}")
        val device = ApiModels.device(raw)
        val updated = device.updateJson().put("muted", 1)
        assertTrue(updated.getBoolean("future_flag"))
        assertEquals(9, updated.getJSONObject("nested").getInt("value"))
        assertEquals(1, updated.getInt("muted"))
        assertFalse(device.raw === updated)
    }

    @Test fun serverErrorExtractsMsgDataAndCodeFallback() = runTest {
        server.enqueue(MockResponse().setBody("{\"code\":20001,\"msg\":\"无权加入该房间\"}"))
        assertEquals("无权加入该房间", (runCatching { client.call(NrlOperation.DEVICE_UPDATE) }.exceptionOrNull() as ApiError).message)

        server.enqueue(MockResponse().setBody("{\"code\":20001,\"message\":\"\",\"data\":\"房间需要白名单\"}"))
        assertEquals("房间需要白名单", (runCatching { client.call(NrlOperation.DEVICE_UPDATE) }.exceptionOrNull() as ApiError).message)

        server.enqueue(MockResponse().setBody("{\"code\":20001,\"message\":null,\"data\":{\"message\":\"私有房间不可见\"}}"))
        assertEquals("私有房间不可见", (runCatching { client.call(NrlOperation.GROUP_GET) }.exceptionOrNull() as ApiError).message)

        server.enqueue(MockResponse().setBody("{\"code\":20001}"))
        assertEquals("服务器请求失败 (20001)", (runCatching { client.call(NrlOperation.GROUP_GET) }.exceptionOrNull() as ApiError).message)
    }

    @Test fun singleDeviceInsideItemsObjectIsNotReplacedByNestedSubObjects() {
        val response = JSONObject(
            """
            {
              "code": 20000,
              "data": {
                "items": {
                  "id": 9,
                  "callsign": "BG4TEST",
                  "ssid": 115,
                  "group_id": 0,
                  "dmrid": "4601001",
                  "chan_name": {"0": "CH1", "2": "CH3"},
                  "device_parm": {"power": 5}
                }
              }
            }
            """.trimIndent(),
        )
        val devices = ApiModels.devices(response)
        assertEquals(1, devices.size)
        val device = devices.single()
        assertEquals("BG4TEST", device.callsign)
        assertEquals(115, device.ssid)

        val updateBody = device.updateJson()
        assertEquals(4601001, updateBody.getInt("dmrid"))
        val chanArray = updateBody.getJSONArray("chan_name")
        assertEquals(3, chanArray.length())
        assertEquals("CH1", chanArray.getString(0))
        assertEquals("", chanArray.getString(1))
        assertEquals("CH3", chanArray.getString(2))
    }
}
