package com.nrlptt.pttapp.network.local

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

enum class NrlLocalTransport { HTTP, UDP }
data class NrlLocalDevice(
    val serviceName: String = "",
    val host: String,
    val port: Int = 80,
    val metadata: Map<String, String> = emptyMap(),
    val transport: NrlLocalTransport = NrlLocalTransport.HTTP,
    val isManual: Boolean = false,
) {
    val callsign = metadata["call"]?.trim()?.uppercase().orEmpty()
    val ssid = metadata["ssid"]?.toIntOrNull() ?: 0
    val id = if (callsign.isEmpty()) "$serviceName@$host" else "$callsign-$ssid"
    val version = metadata["version"].orEmpty()
    val atPath = metadata["at_path"] ?: "/api/at"
    val displayName get() = serviceName.ifEmpty { if (callsign.isNotEmpty()) "$callsign-$ssid" else "NRL $host" }
    val configurationUrl get() = "http://${if (':' in host) "[$host]" else host}:$port/"
    init { require(isValidHost(host) && port in 1..65535) { "Invalid local device" } }
    companion object {
        fun isValidHost(raw: String): Boolean {
            val host = raw.trim()
            if (host.isEmpty() || "://" in host || '/' in host || host.any(Char::isWhitespace)) return false
            if (Regex("\\d{1,3}(\\.\\d{1,3}){3}").matches(host)) return host.split('.').all { (it.toIntOrNull() ?: -1) in 0..255 }
            if (Regex("[0-9a-fA-F:]+").matches(host) && host.count { it == ':' } >= 2) return true
            return host.lowercase().endsWith(".local") && host.all { it.isLetterOrDigit() || it == '.' || it == '-' }
        }
    }
}

data class NrlLocalAtReply(val text: String, val callsign: String, val ssid: Int)
object NrlLocalAtCodec {
    fun buildRequest(command: String, sequence: Int = 1, callsign: String = "NRLAPP", ssid: Int = 115): ByteArray {
        val text = command.trim()
        val commandBytes = text.toByteArray()
        require(text.startsWith("AT+") && commandBytes.size <= 255 && ssid in 0..255) { "Invalid AT command" }
        val packet = ByteArray(49 + commandBytes.size)
        "NRL2".toByteArray().copyInto(packet)
        packet[4] = (packet.size shr 8).toByte(); packet[5] = packet.size.toByte()
        packet[20] = 11; packet[21] = 1; packet[22] = (sequence shr 8).toByte(); packet[23] = sequence.toByte()
        callsign.toByteArray(Charsets.US_ASCII).take(6).forEachIndexed { index, byte -> packet[24 + index] = byte }
        packet[30] = ssid.toByte(); packet[31] = 115; packet[48] = 1
        commandBytes.copyInto(packet, 49)
        return packet
    }
    fun parseResponse(data: ByteArray): NrlLocalAtReply {
        require(data.size >= 50 && String(data, 0, 4) == "NRL2" && data[20].toInt() == 11) { "Invalid local AT response" }
        val declared = ((data[4].toInt() and 0xff) shl 8) or (data[5].toInt() and 0xff)
        val total = if (declared == 48) data.size else declared
        require(total in 50..data.size && data[48].toInt() == 2) { "Invalid local AT marker" }
        return NrlLocalAtReply(String(data, 49, total - 49, Charsets.UTF_8),
            String(data, 24, 6, Charsets.US_ASCII).trim('\u0000', ' '), data[30].toInt() and 0xff)
    }
}

class NrlLocalUdpClient(private val timeoutMs: Int = 12000) {
    suspend fun sendAt(host: String, port: Int = 60050, command: String): String = withContext(Dispatchers.IO) {
        require(NrlLocalDevice.isValidHost(host)) { "Invalid host" }
        val request = NrlLocalAtCodec.buildRequest(command)
        DatagramSocket().use { socket ->
            socket.soTimeout = timeoutMs
            socket.connect(InetAddress.getByName(host), port)
            socket.send(DatagramPacket(request, request.size))
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                val buffer = ByteArray(4096)
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet)
                runCatching { NrlLocalAtCodec.parseResponse(packet.data.copyOf(packet.length)) }.getOrNull()?.let { return@withContext it.text }
            }
            throw java.net.SocketTimeoutException("等待设备回复超时")
        }
    }
}

class NrlLocalHttpClient(private val client: OkHttpClient = OkHttpClient()) {
    suspend fun sendAt(host: String, port: Int = 80, path: String = "/api/at", command: String): String = withContext(Dispatchers.IO) {
        require(NrlLocalDevice.isValidHost(host)) { "Invalid host" }
        val urlHost = if (':' in host) "[$host]" else host
        val encoded = command.toByteArray(Charsets.UTF_8).joinToString("") { byte ->
            val value = byte.toInt() and 0xff
            when (value) {
                in 0x30..0x39, in 0x41..0x5a, in 0x61..0x7a, 0x2d, 0x2e, 0x5f, 0x2a -> value.toChar().toString()
                0x20 -> "+"
                else -> "%%%02X".format(value)
            }
        }
        val body = "command=$encoded".toByteArray(Charsets.UTF_8).toRequestBody("application/x-www-form-urlencoded".toMediaType())
        val request = Request.Builder().url("http://$urlHost:$port$path").post(body).build()
        client.newCall(request).execute().use { response ->
            val json = JSONObject(response.body?.string() ?: throw IllegalArgumentException("Invalid response"))
            val reply = json.optString("reply")
            if (response.code != 200 || !json.optBoolean("ok")) throw IllegalStateException(json.optString("error").ifEmpty { reply })
            reply
        }
    }
}
