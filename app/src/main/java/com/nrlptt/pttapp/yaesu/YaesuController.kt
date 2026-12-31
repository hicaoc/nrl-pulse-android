package com.nrlptt.pttapp.yaesu

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

enum class YaesuConnection { DETACHED, WAITING_HELLO, CONNECTED }
data class YaesuState(
    val connection: YaesuConnection = YaesuConnection.DETACHED,
    val radioModel: String = "—",
    val modes: List<String> = emptyList(),
    val frequencyRange: LongRange = 0L..0L,
    val frequencyHz: Long = 14270000,
    val vfoBHz: Long = 7080000,
    val mode: String = "USB",
    val vfoBMode: String = "LSB",
    val bandwidthHz: Int = 2400,
    val isTransmitting: Boolean = false,
    val sMeter: Int = 0,
    val powerWatt: Int = 50,
    val swr: Double = 1.0,
    val alcPercent: Int = 0,
    val dnrOn: Boolean = false,
    val dnrLevel: Int = 1,
    val nbOn: Boolean = false,
    val agcMode: String = "FAST",
    val preamp: String = "AMP1",
    val compOn: Boolean = false,
    val compLevel: Int = 50,
    val lastError: String? = null,
    val lastEvent: String = "",
)

class YaesuController(
    private val sendRadioText: (String) -> Unit,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : AutoCloseable {
    private var heartbeat: Job? = null
    private var reqCounter = 0
    private var generation = 0L
    private val pendingParams = mutableMapOf<String, String>()
    private val mutableState = MutableStateFlow(YaesuState())
    val state = mutableState.asStateFlow()

    fun attach() {
        if (state.value.connection != YaesuConnection.DETACHED) return
        val owner = ++generation
        mutableState.value = state.value.copy(connection = YaesuConnection.WAITING_HELLO, lastError = null)
        send("app_active", expectAck = false)
        heartbeat = scope.launch {
            while (generation == owner) {
                delay(2000)
                if (generation == owner) send("app_active", expectAck = false)
            }
        }
        scope.launch {
            delay(1000)
            if (generation == owner) listOf("power", "agc", "dnr", "dnr_level", "nb", "preamp", "comp", "comp_level").forEach(::getParam)
        }
    }

    fun detach() {
        if (state.value.connection != YaesuConnection.DETACHED) send("app_inactive", expectAck = false)
        generation++
        heartbeat?.cancel()
        heartbeat = null
        synchronized(pendingParams) { pendingParams.clear() }
        mutableState.value = state.value.copy(connection = YaesuConnection.DETACHED, isTransmitting = false)
    }

    fun setFrequency(hz: Long) {
        val range = state.value.frequencyRange
        val value = if (range.first > 0 && range.first <= range.last) hz.coerceIn(range) else hz.coerceAtLeast(0)
        mutableState.value = state.value.copy(frequencyHz = value)
        send("set_freq", extra = mapOf("hz" to value))
    }
    fun setMode(mode: String) { mutableState.value = state.value.copy(mode = mode); send("set_mode", mapOf("mode" to mode)) }
    fun setParam(name: String, value: Any) {
        applyParam(name, value.toString())
        send("set_param", mapOf("param" to name, "value" to value))
    }
    fun setManualPtt(on: Boolean) {
        mutableState.value = state.value.copy(isTransmitting = on)
        send("ptt", mapOf("tx" to on))
    }
    fun sendRawCat(command: String) = send("cat", mapOf("cmd" to command))
    fun getParam(name: String) {
        val req = nextReq()
        synchronized(pendingParams) { pendingParams[req] = name }
        send("get_param", mapOf("param" to name), req = req)
    }

    fun handleIncoming(content: String): Boolean {
        if (!content.startsWith("[json]")) return false
        val json = runCatching { JSONObject(content.removePrefix("[json]")) }.getOrNull() ?: return false
        if (json.optString("kind") != "radio") return false
        when (json.optString("op")) {
            "hello" -> hello(json)
            "state" -> radioState(json)
            "ack" -> ack(json)
            "event" -> event(json)
        }
        return true
    }

    private fun hello(json: JSONObject) {
        val caps = json.optJSONObject("radio_caps")
        val modes = caps?.optJSONArray("modes")?.let { array -> List(array.length()) { array.optString(it) } }.orEmpty()
        val range = caps?.optJSONArray("freq_range_hz")
        val frequencyRange = if (range != null && range.length() == 2) {
            val lo = range.optLong(0, 0L)
            val hi = range.optLong(1, 0L)
            if (lo > 0 && lo <= hi) lo..hi else state.value.frequencyRange
        } else state.value.frequencyRange
        mutableState.value = state.value.copy(connection = YaesuConnection.CONNECTED,
            radioModel = json.optString("radio_model", state.value.radioModel), modes = modes, frequencyRange = frequencyRange)
    }
    private fun radioState(json: JSONObject) {
        mutableState.value = state.value.copy(connection = YaesuConnection.CONNECTED,
            frequencyHz = json.optLong("hz", state.value.frequencyHz), mode = json.optString("mode", state.value.mode),
            bandwidthHz = json.optInt("bw", state.value.bandwidthHz), isTransmitting = json.optBoolean("tx", state.value.isTransmitting),
            sMeter = json.optInt("smeter", state.value.sMeter), powerWatt = json.optInt("power_pct", state.value.powerWatt),
            swr = com.nrlptt.pttapp.rig.model.RigMeterMath.normalizeSwr(json.optDouble("swr", state.value.swr)),
            alcPercent = json.optInt("alc", state.value.alcPercent))
    }
    private fun ack(json: JSONObject) {
        val req = json.optString("req")
        val param = synchronized(pendingParams) { pendingParams.remove(req) }
        if (!json.optBoolean("ok")) {
            if (param == null) mutableState.value = state.value.copy(lastError = json.optString("err"))
            return
        }
        if (param != null && json.has("data")) applyParam(param, json.optString("data"))
    }
    private fun applyParam(name: String, raw: String) {
        mutableState.value = when (name) {
            "power" -> state.value.copy(powerWatt = raw.toIntOrNull() ?: state.value.powerWatt)
            "agc" -> state.value.copy(agcMode = raw.uppercase())
            "dnr" -> state.value.copy(dnrOn = raw == "true")
            "dnr_level" -> state.value.copy(dnrLevel = raw.toIntOrNull() ?: state.value.dnrLevel)
            "nb" -> state.value.copy(nbOn = raw == "true")
            "preamp" -> state.value.copy(preamp = raw.uppercase())
            "comp" -> state.value.copy(compOn = raw == "true")
            "comp_level" -> state.value.copy(compLevel = raw.toIntOrNull() ?: state.value.compLevel)
            else -> state.value
        }
    }
    private fun event(json: JSONObject) {
        val name = json.optString("name")
        mutableState.value = state.value.copy(lastEvent = name,
            lastError = if (name in listOf("tx_inhibited", "cat_timeout", "device_disconnected")) "事件: $name" else state.value.lastError)
    }
    private fun send(op: String, extra: Map<String, Any> = emptyMap(), expectAck: Boolean = true, req: String? = null) {
        if (state.value.connection == YaesuConnection.DETACHED && op != "app_active") return
        val json = JSONObject().put("kind", "radio").put("op", op)
        val request = req ?: if (expectAck) nextReq() else null
        if (request != null) json.put("req", request)
        extra.forEach { (key, value) -> json.put(key, value) }
        sendRadioText("[json]$json")
    }
    private fun nextReq() = "y${++reqCounter}"
    override fun close() { detach(); scope.cancel() }
}

object YaesuTuner {
    fun tune(startHz: Long, segment: String, steps: Int, range: LongRange): Long {
        val step = when (segment.uppercase()) { "MHZ" -> 1_000_000L; "KHZ" -> 1_000L; else -> 1L }
        val next = startHz + step * steps
        return if (range.first <= range.last) next.coerceIn(range) else next.coerceAtLeast(0L)
    }
    fun acceleration(distancePx: Float): Int = when {
        kotlin.math.abs(distancePx) >= 180 -> 100
        kotlin.math.abs(distancePx) >= 80 -> 10
        else -> 1
    }
    fun parts(hz: Long) = Triple(hz / 1_000_000, (hz % 1_000_000) / 1000, hz % 1000)
}

class YaesuFrequencyKeypad(private val range: LongRange) {
    var digits = ""; private set
    fun input(value: Char) { if (value.isDigit() && digits.length < 9) digits += value }
    fun backspace() { if (digits.isNotEmpty()) digits = digits.dropLast(1) }
    fun clear() { digits = "" }
    fun confirm(): Long? = digits.toLongOrNull()?.takeIf { it in range }
}
