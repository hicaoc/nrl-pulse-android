package com.nrlptt.pttapp.network

import com.nrlptt.pttapp.codec.G711Codec
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject

data class CallsMonitorSpeaker(val callsign: String, val ssid: Int)
data class CallsMonitorRoom(
    val roomKey: String,
    val roomId: Int,
    val roomName: String,
    val roomType: Int,
    val onlineDevNumber: Int,
    val totalDevNumber: Int,
    val callsign: String,
    val ssid: Int,
    val speakers: List<CallsMonitorSpeaker>,
    val active: Boolean,
) {
    val speakerText: String get() = if (speakers.isNotEmpty()) speakers.joinToString(" / ") { "${it.callsign}-${it.ssid}" }
    else if (callsign.isEmpty()) "" else "$callsign-$ssid"
}

enum class CallsMonitorConnection { DISCONNECTED, CONNECTING, CONNECTED }
data class CallsMonitorState(
    val connection: CallsMonitorConnection = CallsMonitorConnection.DISCONNECTED,
    val rooms: Map<String, CallsMonitorRoom> = emptyMap(),
    val subscriptions: Set<String> = emptySet(),
    val tokenInvalid: Boolean = false,
)

class CallsMonitorClient(
    private val http: OkHttpClient = OkHttpClient(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }),
    private val reconnectDelayMs: Long = 2000,
    private val pingIntervalMs: Long = 10_000,
) : AutoCloseable {
    private val lock = Any()
    private val g711 = G711Codec()
    private var webSocket: WebSocket? = null
    private var serverUrl = ""
    private var token: String? = null
    private var shouldReconnect = false
    private var receivedAnyMessage = false
    private var generation = 0L
    private var pingJob: Job? = null
    private var reconnectJob: Job? = null
    private val desiredSubscriptions = linkedSetOf<String>()
    private val mutableState = MutableStateFlow(CallsMonitorState())
    val state = mutableState.asStateFlow()
    private val mutableAudio = MutableSharedFlow<ShortArray>(extraBufferCapacity = 128)
    val audio = mutableAudio.asSharedFlow()
    private val mutableErrors = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val errors = mutableErrors.asSharedFlow()

    fun connect(serverUrl: String, token: String?) {
        val current = synchronized(lock) {
            generation++
            this.serverUrl = serverUrl.trim().trimEnd('/')
            this.token = token?.takeIf(String::isNotBlank)
            shouldReconnect = true
            receivedAnyMessage = false
            webSocket?.cancel()
            webSocket = null
            pingJob?.cancel()
            reconnectJob?.cancel()
            generation
        }
        mutableState.value = CallsMonitorState(connection = CallsMonitorConnection.CONNECTING)
        openSocket(current)
    }

    fun disconnect() {
        synchronized(lock) {
            shouldReconnect = false
            generation++
            pingJob?.cancel()
            reconnectJob?.cancel()
            webSocket?.cancel()
            webSocket = null
        }
        mutableState.update { it.copy(connection = CallsMonitorConnection.DISCONNECTED) }
    }

    fun subscribe(roomKeys: List<String>) {
        synchronized(lock) { desiredSubscriptions += roomKeys }
        sendAction("subscribe", roomKeys)
    }
    fun unsubscribe(roomKeys: List<String>) {
        val removed = roomKeys.toSet()
        synchronized(lock) { roomKeys.forEach(desiredSubscriptions::remove) }
        if (removed.isNotEmpty()) {
            mutableState.update { it.copy(subscriptions = it.subscriptions - removed) }
        }
        sendAction("unsubscribe", roomKeys)
    }
    fun setSubscriptions(roomKeys: List<String>) {
        synchronized(lock) { desiredSubscriptions.clear(); desiredSubscriptions += roomKeys }
        mutableState.update { it.copy(subscriptions = roomKeys.toSet()) }
        sendAction("set_subscriptions", roomKeys)
    }

    private fun openSocket(owner: Long) {
        if (synchronized(lock) { !shouldReconnect || generation != owner }) return
        synchronized(lock) { receivedAnyMessage = false }
        val url = try {
            val base = synchronized(lock) { serverUrl }.toHttpUrl()
            base.newBuilder().addPathSegments("ws/calls").apply {
                synchronized(lock) { token }?.let { addQueryParameter("token", it) }
            }.build()
        } catch (error: Throwable) {
            mutableErrors.tryEmit("Invalid calls monitor URL")
            mutableState.update { it.copy(connection = CallsMonitorConnection.DISCONNECTED) }
            return
        }
        mutableState.update { it.copy(connection = CallsMonitorConnection.CONNECTING) }
        val created = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (!isCurrent(owner)) return
                markConnected(owner)
                synchronized(lock) { receivedAnyMessage = true }
                handleText(text)
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (!isCurrent(owner)) return
                markConnected(owner)
                synchronized(lock) { receivedAnyMessage = true }
                if (bytes.size > 0) mutableAudio.tryEmit(g711.decode(bytes.toByteArray()))
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                val safeCode = if (code in 1000..4999 && code !in setOf(1004, 1005, 1006, 1015)) code else 1000
                runCatching { webSocket.close(safeCode, reason) }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = handleDisconnect(owner, true)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = handleDisconnect(owner, response != null)
        })
        synchronized(lock) {
            if (generation == owner && shouldReconnect) webSocket = created else created.cancel()
        }
    }

    private fun markConnected(owner: Long) {
        if (!isCurrent(owner) || mutableState.value.connection == CallsMonitorConnection.CONNECTED) return
        mutableState.update { it.copy(connection = CallsMonitorConnection.CONNECTED) }
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isCurrent(owner)) {
                delay(pingIntervalMs)
                if (isCurrent(owner)) sendJson(JSONObject().put("action", "ping")) else break
            }
        }
        val desired = synchronized(lock) { desiredSubscriptions.toList() }
        if (desired.isNotEmpty()) sendAction("set_subscriptions", desired)
    }

    private fun handleText(text: String) {
        runCatching {
            val json = JSONObject(text)
            when (json.optString("type")) {
                "snapshot" -> {
                    parseRooms(json)?.let { rooms -> mutableState.update { it.copy(rooms = rooms) } }
                    val subscriptions = parseSubscriptions(json, defaultEmpty = true) ?: emptySet()
                    mutableState.update { it.copy(subscriptions = subscriptions) }
                }
                "rooms" -> parseRooms(json)?.let { rooms -> mutableState.update { it.copy(rooms = rooms) } }
                "room_state" -> json.optJSONObject("room")?.let(::parseRoom)?.let { room ->
                    mutableState.update { it.copy(rooms = it.rooms + (room.roomKey to room)) }
                }
                "subscriptions" -> {
                    val subscriptions = parseSubscriptions(json, defaultEmpty = true) ?: emptySet()
                    mutableState.update { it.copy(subscriptions = subscriptions) }
                }
                "error" -> mutableErrors.tryEmit(json.optString("message", "Unknown monitor error"))
            }
        }
    }

    private fun handleDisconnect(owner: Long, handshakeCompleted: Boolean) {
        var downgraded = false
        val reconnect = synchronized(lock) {
            if (generation != owner) return
            pingJob?.cancel()
            webSocket = null
            if (handshakeCompleted && !receivedAnyMessage && !token.isNullOrEmpty()) {
                token = null
                downgraded = true
            }
            shouldReconnect
        }
        mutableState.update { it.copy(connection = CallsMonitorConnection.DISCONNECTED, tokenInvalid = it.tokenInvalid || downgraded) }
        if (!reconnect) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(reconnectDelayMs)
            if (isCurrent(owner)) openSocket(owner)
        }
    }

    private fun sendAction(action: String, roomKeys: List<String>) =
        sendJson(JSONObject().put("action", action).put("room_keys", org.json.JSONArray(roomKeys)))

    private fun sendJson(json: JSONObject) {
        val socket = synchronized(lock) { if (mutableState.value.connection == CallsMonitorConnection.CONNECTED) webSocket else null }
        socket?.send(json.toString())
    }

    private fun isCurrent(owner: Long) = synchronized(lock) { shouldReconnect && generation == owner }

    override fun close() {
        disconnect()
        scope.cancel()
    }

    private fun parseSubscriptions(json: JSONObject, defaultEmpty: Boolean = false): Set<String>? {
        val array = json.optJSONArray("subscriptions")
        if (array != null) {
            return buildSet {
                for (index in 0 until array.length()) {
                    val value = array.optString(index)
                    if (value.isNotEmpty()) add(value)
                }
            }
        }
        return if (defaultEmpty || json.isNull("subscriptions")) emptySet() else null
    }

    private fun parseRooms(json: JSONObject): Map<String, CallsMonitorRoom>? = json.optJSONArray("rooms")?.let { array ->
        buildMap { for (index in 0 until array.length()) array.optJSONObject(index)?.let(::parseRoom)?.let { put(it.roomKey, it) } }
    }

    private fun parseRoom(json: JSONObject): CallsMonitorRoom? {
        val key = json.optString("room_key")
        if (key.isEmpty()) return null
        val speakers = json.optJSONArray("speakers")?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val callsign = item.optString("callsign")
                    if (callsign.isNotEmpty()) add(CallsMonitorSpeaker(callsign, item.optInt("ssid")))
                }
            }
        }.orEmpty()
        return CallsMonitorRoom(
            key, json.optInt("room_id"), json.optString("room_name"), json.optInt("room_type"),
            json.optInt("online_dev_number"), json.optInt("total_dev_number"), json.optString("callsign"),
            json.optInt("ssid"), speakers, json.optBoolean("active"),
        )
    }
}
