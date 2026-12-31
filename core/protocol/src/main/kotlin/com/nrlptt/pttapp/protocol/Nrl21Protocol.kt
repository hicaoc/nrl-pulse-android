package com.nrlptt.pttapp.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val HEADER_SIZE = 48

enum class NrlPacketType(val code: Int) {
    VOICE(1), HEARTBEAT(2), TEXT(5), OPUS(8), SERVER_VOICE(9), COM(12), UNKNOWN(255);

    companion object {
        fun from(code: Int) = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

data class NrlPacket(
    val type: NrlPacketType,
    val sequence: Int,
    val callsign: String,
    val ssid: Int,
    val payload: ByteArray,
    val dmrId: String? = null,
    val originalCallsign: String? = null,
    val originalSsid: Int? = null,
    val originalIp: Long? = null,
    val latitude: Float? = null,
    val longitude: Float? = null,
) {
    val displayCallsign: String
        get() = if (ssid == 200 && !originalCallsign.isNullOrBlank()) originalCallsign else callsign
    val displaySsid: Int
        get() = if (ssid == 200) originalSsid ?: ssid else ssid
    val isServerInterconnect: Boolean get() = ssid == 200 && type == NrlPacketType.SERVER_VOICE
    val displayString: String
        get() = if (ssid == 200) {
            when {
                !originalCallsign.isNullOrBlank() -> originalCallsign + (originalSsid?.takeIf { it > 0 }?.let { "-$it" } ?: "")
                !dmrId.isNullOrBlank() -> "DMR:$dmrId"
                else -> "$callsign-$ssid"
            }
        } else "$callsign-$ssid"
}

object Nrl21Protocol {
    const val DEFAULT_SSID = 115
    const val DEV_MODEL = 115

    data class ParseStats(val shortPackets: Long = 0, val invalidVersion: Long = 0, val invalidLength: Long = 0, val totalParsed: Long = 0)
    @Volatile var stats = ParseStats()
        private set
    @Synchronized fun resetStats() { stats = ParseStats() }
    @Synchronized private fun updateStats(update: (ParseStats) -> ParseStats) { stats = update(stats) }

    fun parse(data: ByteArray): NrlPacket? {
        updateStats { it.copy(totalParsed = it.totalParsed + 1) }
        if (data.size < HEADER_SIZE) {
            updateStats { it.copy(shortPackets = it.shortPackets + 1) }
            return null
        }
        if (data[0] != 0x4e.toByte() || data[1] != 0x52.toByte() ||
            data[2] != 0x4c.toByte() || data[3] != 0x32.toByte()
        ) {
            updateStats { it.copy(invalidVersion = it.invalidVersion + 1) }
            return null
        }
        val declaredLen = (data[4].uInt() shl 8) or data[5].uInt()
        if (declaredLen != HEADER_SIZE && declaredLen != data.size) updateStats { it.copy(invalidLength = it.invalidLength + 1) }

        val type = NrlPacketType.from(data[20].toInt() and 0xff)
        val dmrValue = (data[6].uInt() shl 16) or (data[7].uInt() shl 8) or data[8].uInt()
        val hasDmr = type == NrlPacketType.VOICE || type == NrlPacketType.OPUS || type == NrlPacketType.SERVER_VOICE
        var latitude: Float? = null
        var longitude: Float? = null
        var originalCallsign: String? = null
        var originalSsid: Int? = null
        var originalIp: Long? = null

        if (type == NrlPacketType.SERVER_VOICE && data.size >= 43) {
            originalCallsign = data.ascii(32, 6)
            originalSsid = data[38].uInt()
            originalIp = (data[39].uInt().toLong() shl 24) or (data[40].uInt().toLong() shl 16) or
                (data[41].uInt().toLong() shl 8) or data[42].uInt().toLong()
        } else if ((type == NrlPacketType.HEARTBEAT || type == NrlPacketType.VOICE || type == NrlPacketType.OPUS) && data.size >= 40) {
            val lat = ByteBuffer.wrap(data, 32, 4).order(ByteOrder.BIG_ENDIAN).float
            val lon = ByteBuffer.wrap(data, 36, 4).order(ByteOrder.BIG_ENDIAN).float
            if (lat.isFinite() && lon.isFinite() && lat in -90f..90f && lon in -180f..180f && (lat != 0f || lon != 0f)) {
                latitude = lat
                longitude = lon
            }
        }

        return NrlPacket(
            type = type,
            sequence = (data[22].uInt() shl 8) or data[23].uInt(),
            callsign = data.ascii(24, 6),
            ssid = data[30].uInt(),
            payload = if (data.size > HEADER_SIZE) data.copyOfRange(HEADER_SIZE, data.size) else ByteArray(0),
            dmrId = if (hasDmr && dmrValue > 0) dmrValue.toString() else null,
            originalCallsign = originalCallsign,
            originalSsid = originalSsid,
            originalIp = originalIp,
            latitude = latitude,
            longitude = longitude,
        )
    }

    fun heartbeat(callsign: String, ssid: Int = DEFAULT_SSID, latitude: Double? = null, longitude: Double? = null): ByteArray =
        header(NrlPacketType.HEARTBEAT, 0, callsign, ssid).also { writeLocation(it, latitude, longitude) }

    fun voice(payload: ByteArray, sequence: Int, callsign: String, ssid: Int = DEFAULT_SSID, latitude: Double? = null, longitude: Double? = null): ByteArray {
        val packet = header(NrlPacketType.VOICE, sequence, callsign, ssid) + ByteArray(160) { 0x55.toByte() }
        writeLocation(packet, latitude, longitude)
        payload.copyInto(packet, HEADER_SIZE, 0, minOf(payload.size, 160))
        return packet
    }

    fun opus(payload: ByteArray, sequence: Int, callsign: String, ssid: Int = DEFAULT_SSID, latitude: Double? = null, longitude: Double? = null): ByteArray =
        (header(NrlPacketType.OPUS, sequence, callsign, ssid) + payload).also { writeLocation(it, latitude, longitude) }

    fun text(text: String, callsign: String, ssid: Int = DEFAULT_SSID): ByteArray =
        header(NrlPacketType.TEXT, 0, callsign, ssid) + text.toByteArray(Charsets.UTF_8)

    fun com(payload: ByteArray, sequence: Int, callsign: String, ssid: Int = DEFAULT_SSID): ByteArray {
        val packet = header(NrlPacketType.COM, sequence, callsign, ssid) + payload
        val totalSize = packet.size
        packet[4] = (totalSize shr 8).toByte()
        packet[5] = (totalSize and 0xff).toByte()
        return packet
    }

    private fun header(type: NrlPacketType, sequence: Int, callsign: String, ssid: Int): ByteArray {
        val result = ByteArray(HEADER_SIZE)
        result[0] = 0x4e; result[1] = 0x52; result[2] = 0x4c; result[3] = 0x32
        result[4] = 0; result[5] = HEADER_SIZE.toByte()
        result[20] = type.code.toByte()
        result[21] = 1
        result[22] = (sequence shr 8).toByte(); result[23] = sequence.toByte()
        val identity = callsign.uppercase().take(6).toByteArray(Charsets.US_ASCII)
        identity.copyInto(result, 24)
        result[30] = ssid.coerceIn(0, 255).toByte()
        result[31] = DEV_MODEL.toByte()
        return result
    }

    private fun writeLocation(packet: ByteArray, latitude: Double?, longitude: Double?) {
        if (latitude == null || longitude == null) return
        val buffer = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
            .putFloat(latitude.toFloat()).putFloat(longitude.toFloat()).array()
        buffer.copyInto(packet, 32)
    }

    private fun Byte.uInt() = toInt() and 0xff
    private fun ByteArray.ascii(offset: Int, count: Int): String =
        String(this, offset, count, Charsets.US_ASCII).trim { it <= ' ' }
}
