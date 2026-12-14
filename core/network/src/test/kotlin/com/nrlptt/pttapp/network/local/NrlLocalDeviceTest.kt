package com.nrlptt.pttapp.network.local

import java.net.DatagramPacket
import java.net.DatagramSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NrlLocalDeviceTest {
    @Test fun bonjourMetadataCreatesDiscoverableDevice() {
        val device = NrlLocalDevice("NRL-ESP32 bg4test-22", "192.168.1.22", 80,
            mapOf("call" to "BG4TEST", "ssid" to "22", "version" to "0.8.59", "path" to "/"))
        assertEquals("BG4TEST-22", device.id)
        assertEquals("BG4TEST", device.callsign)
        assertEquals(22, device.ssid)
        assertEquals("0.8.59", device.version)
        assertEquals("/api/at", device.atPath)
    }
    @Test fun manualHostValidationAndConfigurationUrls() {
        listOf("192.168.1.100", "bg4test-22.local", "2001:db8::1").forEach { assertTrue(NrlLocalDevice.isValidHost(it)) }
        listOf("http://192.168.1.100", "192.168.1.100/api/at", "bad host", "").forEach { assertFalse(NrlLocalDevice.isValidHost(it)) }
        assertEquals("http://192.168.1.22:8080/", NrlLocalDevice(host = "192.168.1.22", port = 8080).configurationUrl)
        assertEquals("http://[2001:db8::1]:80/", NrlLocalDevice(host = "2001:db8::1").configurationUrl)
    }
    @Test fun udpAtPacketUsesNrlType11AndReplyMarkers() {
        val request = NrlLocalAtCodec.buildRequest("AT+READ=123", 0x1234, "NRLAPP")
        assertEquals(60, request.size)
        assertEquals("NRL2", String(request, 0, 4))
        assertEquals(request.size, ((request[4].toInt() and 0xff) shl 8) or (request[5].toInt() and 0xff))
        assertEquals(11, request[20].toInt())
        assertEquals(0x12, request[22].toInt())
        assertEquals("NRLAPP", String(request, 24, 6))
        assertEquals(115, request[30].toInt())
        assertEquals(115, request[31].toInt())
        assertEquals(1, request[48].toInt())
        assertEquals("AT+READ=123", String(request, 49, request.size - 49))
        val response = request.copyOf().also { it[48] = 2 }
        assertEquals("AT+READ=123", NrlLocalAtCodec.parseResponse(response).text)
        assertTrue(runCatching { NrlLocalAtCodec.parseResponse(response.also { it[20] = 2 }) }.isFailure)
        assertTrue(runCatching { NrlLocalAtCodec.parseResponse(response.also { it[48] = 1 }) }.isFailure)
    }
    @Test fun udpClientSendsAtAndWaitsForDeviceReply() = runTest {
        val server = DatagramSocket(0)
        val worker = thread {
            val buffer = ByteArray(1024)
            val packet = DatagramPacket(buffer, buffer.size)
            server.receive(packet)
            val response = packet.data.copyOf(packet.length).also { it[48] = 2 }
            val text = "NRL-ESP32\r\nAT+VER=0.8.59\r\n".toByteArray()
            val full = response.copyOf(49 + text.size).also { text.copyInto(it, 49) }
            full[4] = (full.size shr 8).toByte(); full[5] = full.size.toByte()
            server.send(DatagramPacket(full, full.size, packet.address, packet.port))
        }
        try {
            val reply = NrlLocalUdpClient().sendAt("127.0.0.1", server.localPort, "AT+VER=?")
            assertEquals("NRL-ESP32\r\nAT+VER=0.8.59\r\n", reply)
        } finally { server.close(); worker.join(1000) }
    }
    @Test fun httpAtUsesDevicePortAndFormEncoding() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("{\"ok\":true,\"reply\":\"AT+VER=0.8.59\\r\\n\"}"))
        server.start()
        try {
            val reply = NrlLocalHttpClient().sendAt("127.0.0.1", server.port, "/api/at", "AT+WIFI_SSID=My Net+1")
            assertEquals("AT+VER=0.8.59\r\n", reply)
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("application/x-www-form-urlencoded", request.getHeader("Content-Type"))
            assertEquals("command=AT%2BWIFI_SSID%3DMy+Net%2B1", request.body.readUtf8())
        } finally { server.shutdown() }
    }
}
