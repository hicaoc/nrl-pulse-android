package com.nrlptt.pttapp.network

import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class CallsMonitorClientTest {
    @Test fun snapshotSubscriptionsActionsAudioAndPingUseProtocol() = runTest {
        val server = MockWebServer()
        val received = CopyOnWriteArrayList<String>()
        var socket: WebSocket? = null
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
                socket = webSocket
                webSocket.send("{\"type\":\"snapshot\",\"rooms\":[{\"room_key\":\"public:1\",\"room_id\":1,\"room_name\":\"Public\",\"active\":true,\"callsign\":\"N0CALL\",\"ssid\":2}],\"subscriptions\":[\"public:1\"]}")
            }
            override fun onMessage(webSocket: WebSocket, text: String) { received += text }
        }))
        server.start()
        val client = CallsMonitorClient(reconnectDelayMs = 20, pingIntervalMs = 30)
        try {
            client.connect(server.url("/").toString(), "token value")
            awaitCondition(client, server) {
                client.state.value.connection == CallsMonitorConnection.CONNECTED &&
                    "public:1" in client.state.value.rooms
            }
            assertEquals("/ws/calls?token=token%20value", server.takeRequest().path)
            assertEquals("N0CALL-2", client.state.value.rooms.getValue("public:1").speakerText)
            assertEquals(setOf("public:1"), client.state.value.subscriptions)
            client.subscribe(listOf("public:2"))
            client.unsubscribe(listOf("public:1"))
            client.setSubscriptions(listOf("public:3"))
            awaitCondition(client, server) {
                val actions = received.map { JSONObject(it).optString("action") }.toSet()
                setOf("subscribe", "unsubscribe", "set_subscriptions", "ping").all(actions::contains)
            }
            val audio = async(start = CoroutineStart.UNDISPATCHED) { client.audio.first() }
            socket!!.send(ByteString.of(0x55, 0x55))
            assertEquals(2, audio.await().size)
            socket!!.send("{\"type\":\"room_state\",\"room\":{\"room_key\":\"public:1\",\"active\":false}}")
            awaitCondition(client, server) { !client.state.value.rooms.getValue("public:1").active }
            val error = async(start = CoroutineStart.UNDISPATCHED) { client.errors.first() }
            socket!!.send("{\"type\":\"error\",\"message\":\"problem\"}")
            assertEquals("problem", error.await())
        } finally {
            client.close()
            server.shutdown()
        }
    }

    @Test fun tokenInvalidFallsBackAnonymousAndReconnectRestoresDesiredSubscriptions() = runTest {
        val server = MockWebServer()
        val sockets = CopyOnWriteArrayList<WebSocket>()
        val received = CopyOnWriteArrayList<String>()
        fun listener(sendSnapshot: Boolean) = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
                sockets += webSocket
                if (sendSnapshot) webSocket.send("{\"type\":\"snapshot\",\"rooms\":[],\"subscriptions\":[]}")
                else webSocket.close(1000, "invalid token")
            }
            override fun onMessage(webSocket: WebSocket, text: String) { received += text }
        }
        server.enqueue(MockResponse().withWebSocketUpgrade(listener(false)))
        server.enqueue(MockResponse().withWebSocketUpgrade(listener(true)))
        server.start()
        val client = CallsMonitorClient(reconnectDelayMs = 30, pingIntervalMs = 10000)
        try {
            client.setSubscriptions(listOf("public:7"))
            client.connect(server.url("/").toString(), "bad")
            awaitCondition(client, server) { client.state.value.tokenInvalid }
            awaitCondition(client, server) { client.state.value.connection == CallsMonitorConnection.CONNECTED }
            assertEquals("bad", server.takeRequest().requestUrl!!.queryParameter("token"))
            assertNull(server.takeRequest().requestUrl!!.queryParameter("token"))
            awaitCondition(client, server) { received.any { JSONObject(it).optString("action") == "set_subscriptions" } }
            assertFalse(client.state.value.tokenInvalid && client.state.value.connection != CallsMonitorConnection.CONNECTED)
        } finally {
            client.close()
            server.shutdown()
        }
    }

    @Test fun unsubscribingLastRoomClearsSubscriptionsEvenWhenServerReturnsNullOrOmitted() = runTest {
        val server = MockWebServer()
        var socket: WebSocket? = null
        val received = CopyOnWriteArrayList<String>()
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
                socket = webSocket
                webSocket.send("{\"type\":\"snapshot\",\"rooms\":[{\"room_key\":\"public:1\",\"room_id\":1,\"room_name\":\"Public\",\"active\":false}],\"subscriptions\":[\"public:1\"]}")
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                received += text
                val req = JSONObject(text)
                if (req.optString("action") == "unsubscribe") {
                    // Go backend serializes nil []string slice as null
                    webSocket.send("{\"type\":\"subscriptions\",\"subscriptions\":null}")
                }
            }
        }))
        server.start()
        val client = CallsMonitorClient(reconnectDelayMs = 20, pingIntervalMs = 10000)
        try {
            client.connect(server.url("/").toString(), null)
            awaitCondition(client, server) {
                client.state.value.connection == CallsMonitorConnection.CONNECTED &&
                    client.state.value.subscriptions == setOf("public:1")
            }
            client.unsubscribe(listOf("public:1"))
            awaitCondition(client, server) {
                received.any { JSONObject(it).optString("action") == "unsubscribe" } &&
                    client.state.value.subscriptions.isEmpty()
            }
            // Also verify omitted subscriptions field (omitempty) clears non-empty state
            socket!!.send("{\"type\":\"subscriptions\",\"subscriptions\":[\"public:1\"]}")
            awaitCondition(client, server) { client.state.value.subscriptions == setOf("public:1") }
            socket!!.send("{\"type\":\"subscriptions\"}")
            awaitCondition(client, server) { client.state.value.subscriptions.isEmpty() }
            // And snapshot with null subscriptions
            socket!!.send("{\"type\":\"subscriptions\",\"subscriptions\":[\"public:1\"]}")
            awaitCondition(client, server) { client.state.value.subscriptions == setOf("public:1") }
            socket!!.send("{\"type\":\"snapshot\",\"rooms\":[],\"subscriptions\":null}")
            awaitCondition(client, server) { client.state.value.subscriptions.isEmpty() }
        } finally {
            client.close()
            server.shutdown()
        }
    }

    private fun awaitCondition(client: CallsMonitorClient, server: MockWebServer, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 4000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue("state=${client.state.value}, requests=${server.requestCount}", condition())
    }
}
