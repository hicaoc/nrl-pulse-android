package com.nrlptt.pttapp.network.aprs

import com.nrlptt.pttapp.protocol.AprsLineDecoder

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class NrlAprsBeaconSettings(
    val enabled: Boolean = false,
    val callsign: String = "N0CALL",
    val ssid: Int = 0,
    val host: String = "rotate.aprs2.net",
    val port: Int = 14580,
    val passcode: String = "-1",
    val symbol: String = "/>",
    val comment: String = "",
    val intervalSeconds: Int = 600,
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    val fullCallsign get() = callsign.trim().uppercase().let { if (ssid == 0) it else "$it-$ssid" }
    val effectivePasscode get() = passcode.trim().takeIf { it.isNotEmpty() && it != "-1" } ?: com.nrlptt.pttapp.protocol.FmoProtocol.aprsPasscode(callsign)
    fun validateConnection() {
        require(callsign.isNotBlank() && ssid in 0..15 && host.isNotBlank() && port in 1..65535)
        require(symbol.length == 2 && symbol[0] in listOf('/', '\\') && symbol[1].code in 33..126)
        require(intervalSeconds in 60..86400)
    }
    fun validate() {
        validateConnection()
        require(latitude != null && longitude != null && latitude in -90.0..90.0 && longitude in -180.0..180.0) { "有效经纬度必填" }
    }
}

object NrlAprsPacket {
    fun position(settings: NrlAprsBeaconSettings): String {
        settings.validate()
        return "${settings.fullCallsign}>NRLAND,TCPIP*:=${coordinate(settings.latitude!!, true)}${settings.symbol[0]}${coordinate(settings.longitude!!, false)}${settings.symbol[1]}${settings.comment}"
    }
    private fun coordinate(value: Double, latitude: Boolean): String {
        val total = (abs(value) * 6000).roundToInt()
        val degrees = total / 6000
        val minutes = total % 6000
        val hemisphere = if (latitude) if (value >= 0) "N" else "S" else if (value >= 0) "E" else "W"
        return String.format(Locale.US, if (latitude) "%02d%02d.%02d%s" else "%03d%02d.%02d%s", degrees, minutes / 100, minutes % 100, hemisphere)
    }
}

class NrlAprsBeaconClient(
    private val factory: AprsTransportFactory = AprsTransportFactory(::TcpAprsTransport),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }),
) : AutoCloseable {
    private val commands = Channel<() -> Unit>(Channel.UNLIMITED)
    private var transport: AprsTransport? = null
    private var settings: NrlAprsBeaconSettings? = null
    private var generation = 0L
    private val mutableVerified = MutableStateFlow(false)
    val verified = mutableVerified.asStateFlow()
    var lastSentAt: Long? = null; private set
    init { scope.launch { for (command in commands) runCatching { command() } } }
    fun connect(value: NrlAprsBeaconSettings) {
        disconnect()
        value.validateConnection()
        settings = value
        val owner = ++generation
        val created = factory.create(value.host, value.port)
        val decoder = AprsLineDecoder()
        transport = created
        created.start { event -> commands.trySend {
            if (owner != generation) return@trySend
            when (event) {
                AprsTransportEvent.Ready -> created.send("user ${value.fullCallsign} pass ${value.effectivePasscode} vers PTTApp Android 1.0\r\n".toByteArray())
                is AprsTransportEvent.Received -> {
                    runCatching { decoder.append(event.data) }.getOrDefault(emptyList()).forEach { line ->
                        val text = String(line).lowercase()
                        if (text.startsWith("# logresp")) mutableVerified.value = "verified" in text && "unverified" !in text
                    }
                }
                AprsTransportEvent.Closed -> mutableVerified.value = false
                is AprsTransportEvent.Failed -> mutableVerified.value = false
            }
        } }
    }
    @Synchronized fun updateCoordinates(latitude: Double, longitude: Double) {
        settings = settings?.copy(latitude = latitude, longitude = longitude)
    }
    fun sendNow(nowSeconds: Long = System.currentTimeMillis() / 1000): String {
        val value = settings ?: throw IllegalStateException("APRS 未配置")
        require(value.enabled) { "NRL APRS 信标未启用" }
        require(verified.value) { "APRS-IS 尚未验证" }
        lastSentAt?.let { require(nowSeconds - it >= 60) { "距上次信标不足 60 秒" } }
        val packet = NrlAprsPacket.position(value)
        require(transport?.send((packet + "\r\n").toByteArray()) == true) { "APRS-IS 发送失败" }
        lastSentAt = nowSeconds
        return packet
    }
    fun disconnect() {
        generation++
        transport?.cancel()
        transport = null
        settings = null
        mutableVerified.value = false
    }
    override fun close() { disconnect(); commands.close(); scope.cancel() }
}
