package com.nrlptt.pttapp.rig.driver.civ

import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

data class CivFrame(
    val toAddr: Int,
    val fromAddr: Int,
    val cmd: Int,
    val data: ByteArray = ByteArray(0),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CivFrame) return false
        return toAddr == other.toAddr &&
            fromAddr == other.fromAddr &&
            cmd == other.cmd &&
            data.contentEquals(other.data)
    }

    override fun hashCode(): Int {
        var result = toAddr
        result = 31 * result + fromAddr
        result = 31 * result + cmd
        result = 31 * result + data.contentHashCode()
        return result
    }
}

object CivCodec {
    const val PREAMBLE: Byte = 0xFE.toByte()
    const val TERMINATOR: Byte = 0xFD.toByte()
    const val CMD_ACK: Int = 0xFB
    const val CMD_NAK: Int = 0xFA

    fun encodeFrame(
        toAddr: Int,
        fromAddr: Int,
        cmd: Int,
        data: ByteArray = ByteArray(0),
        preambleCount: Int = 2,
    ): ByteArray {
        val count = preambleCount.coerceAtLeast(2)
        val out = ByteArray(count + 4 + data.size)
        for (i in 0 until count) out[i] = PREAMBLE
        out[count] = (toAddr and 0xFF).toByte()
        out[count + 1] = (fromAddr and 0xFF).toByte()
        out[count + 2] = (cmd and 0xFF).toByte()
        if (data.isNotEmpty()) data.copyInto(out, count + 3)
        out[out.lastIndex] = TERMINATOR
        return out
    }

    /**
     * Encodes frequency in Hz as LSB-first BCD bytes (5 bytes standard, 4 bytes for 731 mode).
     */
    fun encodeFrequencyBcd(hz: Long, bytes: Int = 5): ByteArray {
        val safeHz = hz.coerceAtLeast(0L)
        val digits = safeHz.toString().padStart(bytes * 2, '0').takeLast(bytes * 2)
        val out = ByteArray(bytes)
        for (i in 0 until bytes) {
            val pairStart = digits.length - 2 - (i * 2)
            val high = digits[pairStart] - '0'
            val low = digits[pairStart + 1] - '0'
            out[i] = ((high shl 4) or low).toByte()
        }
        return out
    }

    /**
     * Decodes LSB-first BCD frequency bytes (4 or 5 bytes). Returns null if invalid BCD.
     */
    fun decodeFrequencyBcd(data: ByteArray): Long? {
        if (data.size != 4 && data.size != 5) return null
        var multiplier = 1L
        var result = 0L
        for (byte in data) {
            val v = byte.toInt() and 0xFF
            val low = v and 0x0F
            val high = (v shr 4) and 0x0F
            if (low > 9 || high > 9) return null
            result += low * multiplier
            multiplier *= 10L
            result += high * multiplier
            multiplier *= 10L
        }
        return result
    }

    /**
     * Encodes 0..255 level as 2-byte big-endian BCD (e.g., 255 -> 0x02 0x55).
     */
    fun encodeLevelBcd(value: Int): ByteArray {
        val clamped = value.coerceIn(0, 255)
        val hundreds = clamped / 100
        val tens = (clamped % 100) / 10
        val ones = clamped % 10
        return byteArrayOf(
            hundreds.toByte(),
            ((tens shl 4) or ones).toByte(),
        )
    }

    /**
     * Decodes 2-byte big-endian BCD value (0000..0999). Returns null if invalid.
     */
    fun decodeLevelBcd(data: ByteArray, offset: Int = 0): Int? {
        if (data.size - offset < 2) return null
        val b0 = data[offset].toInt() and 0xFF
        val b1 = data[offset + 1].toInt() and 0xFF
        val d3 = (b0 shr 4) and 0x0F
        val d2 = b0 and 0x0F
        val d1 = (b1 shr 4) and 0x0F
        val d0 = b1 and 0x0F
        if (d3 > 9 || d2 > 9 || d1 > 9 || d0 > 9) return null
        return d3 * 1000 + d2 * 100 + d1 * 10 + d0
    }

    fun percentToCivLevel(percent: Int): Int = ((percent.coerceIn(0, 100) * 255f) / 100f).roundToInt()

    fun civLevelToPercent(raw: Int): Int = ((raw.coerceIn(0, 255) * 100f) / 255f).roundToInt()

    fun formatSMeter(raw: Int, s9Raw: Int = 120): String {
        val value = raw.coerceIn(0, 255)
        if (value <= 0) return "S0"
        val s9 = s9Raw.coerceIn(60, 180)
        return if (value <= s9) {
            val s = ((value * 9f) / s9).roundToInt().coerceIn(1, 9)
            "S$s"
        } else {
            val span = (241 - s9).coerceAtLeast(1)
            val db = (((value - s9) * 60f) / span).roundToInt().coerceIn(0, 60)
            val roundedDb = ((db + 5) / 10) * 10
            if (roundedDb <= 0) "S9" else "S9+$roundedDb"
        }
    }

    fun parseHexBytes(input: String): ByteArray? {
        val cleaned = input
            .replace("0x", "", ignoreCase = true)
            .replace(Regex("[^0-9A-Fa-f]"), "")
        if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
        return ByteArray(cleaned.length / 2) { idx ->
            cleaned.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
    }

    fun toHexString(bytes: ByteArray): String =
        bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
}

/**
 * Streaming CI-V parser handling fragmented packets, concatenated frames,
 * stray bytes before FE FE, and extended FE wake-up preambles.
 */
class CivFrameParser {
    private val buffer = ByteArrayOutputStream()
    private var inFrame = false
    private var prevWasPreamble = false

    fun feed(chunk: ByteArray): List<CivFrame> {
        val frames = mutableListOf<CivFrame>()
        for (byte in chunk) {
            if (byte == CivCodec.PREAMBLE) {
                if (inFrame) {
                    // Restart cleanly if a new preamble interrupts an incomplete frame.
                    buffer.reset()
                    inFrame = false
                }
                prevWasPreamble = true
                continue
            }
            if (!inFrame) {
                if (prevWasPreamble) {
                    buffer.reset()
                    buffer.write(byte.toInt() and 0xFF)
                    inFrame = true
                    prevWasPreamble = false
                }
                continue
            }
            if (byte == CivCodec.TERMINATOR) {
                val content = buffer.toByteArray()
                buffer.reset()
                inFrame = false
                prevWasPreamble = false
                if (content.size >= 3) {
                    val toAddr = content[0].toInt() and 0xFF
                    val fromAddr = content[1].toInt() and 0xFF
                    val cmd = content[2].toInt() and 0xFF
                    val data = if (content.size > 3) content.copyOfRange(3, content.size) else ByteArray(0)
                    frames.add(CivFrame(toAddr, fromAddr, cmd, data))
                }
            } else {
                buffer.write(byte.toInt() and 0xFF)
                if (buffer.size() > MAX_FRAME_BODY_BYTES) {
                    buffer.reset()
                    inFrame = false
                }
            }
        }
        return frames
    }

    fun reset() {
        buffer.reset()
        inFrame = false
        prevWasPreamble = false
    }

    private companion object {
        const val MAX_FRAME_BODY_BYTES = 256
    }
}
