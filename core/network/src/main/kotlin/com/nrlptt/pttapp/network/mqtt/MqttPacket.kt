package com.nrlptt.pttapp.network.mqtt

import java.io.ByteArrayOutputStream

object MqttRemainingLength {
    const val MAXIMUM = 268435455
    fun encode(value: Int): ByteArray {
        require(value in 0..MAXIMUM) { "Invalid MQTT remaining length" }
        var remaining = value
        val output = ByteArrayOutputStream()
        do {
            var byte = remaining % 128
            remaining /= 128
            if (remaining > 0) byte = byte or 0x80
            output.write(byte)
        } while (remaining > 0)
        return output.toByteArray()
    }
    fun decode(bytes: ByteArray): Pair<Int, Int>? {
        var multiplier = 1
        var value = 0
        for (index in 0 until minOf(bytes.size, 4)) {
            val byte = bytes[index].toInt() and 0xff
            value += (byte and 0x7f) * multiplier
            if (byte and 0x80 == 0) {
                require(!(index > 0 && byte == 0)) { "Noncanonical MQTT remaining length" }
                return value to index + 1
            }
            multiplier *= 128
        }
        require(bytes.size < 4) { "Invalid MQTT remaining length" }
        return null
    }
}

object MqttPacket {
    fun connect(clientId: String, username: String, password: String, keepAlive: Int = 60): ByteArray {
        var body = byteArrayOf(0, 4) + "MQTT".toByteArray() + byteArrayOf(5, 0xc2.toByte()) + uint16(keepAlive) + 0
        body += mqttString(clientId) + mqttString(username) + mqttBinary(password.toByteArray())
        return fixed(0x10, body)
    }
    fun subscribe(packetId: Int, topics: List<String>): ByteArray {
        var body = uint16(packetId) + 0
        topics.forEach { body += mqttString(it) + 4 }
        return fixed(0x82, body)
    }
    fun publish(topic: String, payload: ByteArray): ByteArray {
        require(validTopic(topic)) { "Invalid MQTT topic" }
        return fixed(0x30, mqttString(topic) + 0 + payload)
    }
    fun connackReason(packet: ByteArray): Int = body(packet, 0x20).let {
        require(it.size >= 2) { "Truncated CONNACK" }
        it[1].toInt() and 0xff
    }
    fun suback(packet: ByteArray): Pair<Int, List<Int>> {
        val reader = Reader(body(packet, 0x90))
        val id = reader.uint16()
        reader.properties()
        val reasons = reader.rest().map { it.toInt() and 0xff }
        require(reasons.isNotEmpty()) { "Empty SUBACK" }
        return id to reasons
    }
    fun incomingPublish(packet: ByteArray): Pair<String, ByteArray> {
        require(packet[0].toInt() and 0xff in listOf(0x30, 0x31)) { "Unexpected packet" }
        val reader = Reader(body(packet))
        val topic = reader.string()
        reader.properties()
        return topic to reader.rest()
    }
    fun validate(packet: ByteArray) {
        require(packet.size >= 2) { "Truncated MQTT packet" }
        val decoded = MqttRemainingLength.decode(packet.copyOfRange(1, packet.size))
        require(decoded != null && 1 + decoded.second + decoded.first == packet.size) { "MQTT remaining length mismatch" }
        val reader = Reader(body(packet))
        when (packet[0].toInt() and 0xff) {
            0x20 -> {
                val flags = reader.byte(); reader.byte()
                require(flags and 0xfe == 0) { "Invalid CONNACK flags" }
                reader.properties(); reader.end()
            }
            0x90 -> { require(reader.uint16() != 0); reader.properties(); require(!reader.isEmpty); reader.offset = reader.bytes.size }
            0x30, 0x31 -> { require(validTopic(reader.string())); reader.properties(); reader.offset = reader.bytes.size }
            0xd0 -> require(reader.isEmpty) { "Nonempty PINGRESP" }
            0xe0 -> if (!reader.isEmpty) {
                if (reader.bytes.size == 1) reader.offset = 1 else { reader.byte(); reader.properties(); reader.end() }
            }
            else -> throw IllegalArgumentException("Unexpected MQTT packet")
        }
    }
    private fun fixed(header: Int, body: ByteArray) = byteArrayOf(header.toByte()) + MqttRemainingLength.encode(body.size) + body
    private fun body(packet: ByteArray, expected: Int? = null): ByteArray {
        if (expected != null) require((packet[0].toInt() and 0xff) == expected) { "Unexpected MQTT header" }
        val decoded = MqttRemainingLength.decode(packet.copyOfRange(1, packet.size)) ?: throw IllegalArgumentException("Invalid MQTT packet")
        return packet.copyOfRange(1 + decoded.second, packet.size)
    }
    private fun validTopic(topic: String) = topic.isNotEmpty() && '\u0000' !in topic && '#' !in topic && '+' !in topic
    private class Reader(val bytes: ByteArray) {
        var offset = 0
        val isEmpty get() = offset == bytes.size
        fun byte(): Int {
            require(offset < bytes.size) { "Truncated MQTT body" }
            return bytes[offset++].toInt() and 0xff
        }
        fun uint16() = (byte() shl 8) or byte()
        fun uint32(): Long = (0 until 4).fold(0L) { value, _ -> (value shl 8) or byte().toLong() }
        fun data(count: Int): ByteArray {
            require(count >= 0 && count <= bytes.size - offset) { "Truncated MQTT field" }
            return bytes.copyOfRange(offset, offset + count).also { offset += count }
        }
        fun string(): String {
            val text = String(data(uint16()), Charsets.UTF_8)
            require('\u0000' !in text) { "Invalid MQTT UTF-8" }
            return text
        }
        fun variableLength(): Int {
            val encoded = ByteArrayOutputStream()
            repeat(4) {
                val value = byte(); encoded.write(value)
                if (value and 0x80 == 0) return MqttRemainingLength.decode(encoded.toByteArray())!!.first
            }
            throw IllegalArgumentException("Invalid MQTT variable length")
        }
        fun properties() {
            val properties = Reader(data(variableLength()))
            while (!properties.isEmpty) when (val id = properties.byte()) {
                1, 23, 25, 36, 37, 40, 41, 42 -> properties.byte()
                19, 33, 34, 35 -> properties.uint16()
                2, 17, 24, 39 -> properties.uint32()
                11 -> properties.variableLength()
                3, 8, 18, 21, 26, 28, 31 -> properties.string()
                9, 22 -> properties.data(properties.uint16())
                38 -> { properties.string(); properties.string() }
                else -> throw IllegalArgumentException("Unknown MQTT property $id")
            }
        }
        fun rest() = data(bytes.size - offset)
        fun end() = require(isEmpty) { "Trailing MQTT bytes" }
    }
}

class MqttPacketDecoder(private val maxPacketSize: Int = 1048576) {
    private var buffer = ByteArray(0)
    fun append(data: ByteArray): List<ByteArray> {
        buffer += data
        val packets = mutableListOf<ByteArray>()
        try {
            while (buffer.isNotEmpty()) {
                val remaining = MqttRemainingLength.decode(buffer.copyOfRange(1, buffer.size))
                if (remaining == null) {
                    require(buffer.size < 5) { "Invalid MQTT remaining length" }
                    break
                }
                val total = 1 + remaining.second + remaining.first
                require(total <= maxPacketSize) { "MQTT 包超过 $maxPacketSize 字节上限" }
                if (buffer.size < total) break
                val packet = buffer.copyOf(total)
                buffer = buffer.copyOfRange(total, buffer.size)
                MqttPacket.validate(packet)
                packets += packet
            }
            return packets
        } catch (error: Throwable) { buffer = ByteArray(0); throw error }
    }
}

private fun uint16(value: Int) = byteArrayOf((value shr 8).toByte(), value.toByte())
private fun mqttString(value: String) = mqttBinary(value.toByteArray())
private fun mqttBinary(value: ByteArray): ByteArray {
    require(value.size <= 65535) { "MQTT field too long" }
    return uint16(value.size) + value
}
