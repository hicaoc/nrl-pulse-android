package com.nrlptt.pttapp.protocol

data class DmrDFrame(
    val sequence: Int,
    val sourceId: Long,
    val destinationId: Long,
    val repeaterId: Long,
    val streamId: Long,
    val slot: Int,
    val isGroupCall: Boolean,
    val dataType: Int,
    val isVoice: Boolean,
    val isHeader: Boolean,
    val isEndOfTransmission: Boolean,
    val ber: Int,
    val rssi: Int,
    val payload: ByteArray,
    val ambeFrames: List<ByteArray>,
) {
    val isPrivateCall: Boolean get() = !isGroupCall

    companion object {
        const val BYTE_COUNT = 55
        fun parse(packet: ByteArray): DmrDFrame {
            require(packet.size == BYTE_COUNT) { "Invalid DMRD length ${packet.size}" }
            require(String(packet, 0, 4, Charsets.US_ASCII) == "DMRD") { "Invalid DMRD signature" }
            val control = packet[15].toInt() and 0xff
            val dataType = control and 0x0f
            val dataSync = control and 0x20 != 0
            val payload = packet.copyOfRange(20, 53)
            var ambe = payload.copyOfRange(0, 14)
            ambe[13] = ((payload[13].toInt() and 0xf0) or (payload[19].toInt() and 0x0f)).toByte()
            ambe += payload.copyOfRange(20, 33)
            return DmrDFrame(
                sequence = packet[4].toInt() and 0xff,
                sourceId = uint24(packet, 5), destinationId = uint24(packet, 8),
                repeaterId = uint32(packet, 11), streamId = uint32Le(packet, 16),
                slot = if (control and 0x80 == 0) 1 else 2,
                isGroupCall = control and 0x40 == 0,
                dataType = dataType, isVoice = !dataSync,
                isHeader = dataSync && dataType == 1,
                isEndOfTransmission = dataSync && dataType == 2,
                ber = packet[53].toInt() and 0xff, rssi = packet[54].toInt() and 0xff,
                payload = payload, ambeFrames = listOf(ambe.copyOfRange(0, 9), ambe.copyOfRange(9, 18), ambe.copyOfRange(18, 27)),
            )
        }

        private fun uint24(data: ByteArray, offset: Int): Long = (0 until 3).fold(0L) { value, index ->
            (value shl 8) or (data[offset + index].toLong() and 0xff)
        }
        private fun uint32(data: ByteArray, offset: Int): Long = (0 until 4).fold(0L) { value, index ->
            (value shl 8) or (data[offset + index].toLong() and 0xff)
        }
        private fun uint32Le(data: ByteArray, offset: Int): Long = (3 downTo 0).fold(0L) { value, index ->
            (value shl 8) or (data[offset + index].toLong() and 0xff)
        }
    }
}
