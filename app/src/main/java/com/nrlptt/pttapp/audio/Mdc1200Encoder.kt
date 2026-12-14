package com.nrlptt.pttapp.audio

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class Mdc1200Encoder(
    private val sampleRate: Int,
    preambleRepeat: Int = 10,
    operation: Int = 0x01,
    argument: Int = 0x00,
    unitId: Int,
) {
    private val increment1200 = (1200.0 / sampleRate * 0x1_0000_0000L).roundToInt().toUInt()
    private val increment1800 = (1800.0 / sampleRate * 0x1_0000_0000L).roundToInt().toUInt()
    private val sine = ShortArray(256) { (sin(2 * PI * it / 256) * 22282).roundToInt().toShort() }
    private val data = ByteArray(26)
    private var preambleCount = preambleRepeat.coerceAtLeast(0)
    private var tonePhase = 0u
    private var bitPhase = 0u
    private var bytePosition = 0
    private var bitPosition = 0
    private var lastBit = 0
    private var transition = true
    private var running = false

    init {
        data.fill(0x55, 0, 7)
        data[7] = 0x07; data[8] = 0x09; data[9] = 0x2a; data[10] = 0x44; data[11] = 0x6f
        data[12] = operation.toByte(); data[13] = argument.toByte()
        data[14] = (unitId shr 8).toByte(); data[15] = unitId.toByte()
        encodeBlock(12)
    }

    fun samples(): ShortArray {
        tonePhase = 0u; bitPhase = 0u; bytePosition = 0; bitPosition = 0; lastBit = 0; transition = true; running = true
        val maximum = (data.size * 8.0 * sampleRate / 1200.0 * 1.5).toInt()
        val result = ArrayList<Short>(maximum)
        while (running && result.size < maximum) result += nextSample()
        return result.toShortArray()
    }

    private fun nextSample(): Short {
        val previous = bitPhase
        bitPhase += increment1200
        if (bitPhase < previous) {
            bitPosition++
            if (bitPosition > 7) {
                bitPosition = 0
                if (preambleCount > 0) preambleCount-- else bytePosition++
                if (bytePosition >= data.size) {
                    running = false
                    return 0
                }
            }
            val bit = data[bytePosition].toInt() and 0xff shr (7 - bitPosition) and 1
            transition = bit != lastBit
            lastBit = bit
        }
        tonePhase += if (transition) increment1800 else increment1200
        return sine[(tonePhase shr 24).toInt()]
    }

    private fun encodeBlock(offset: Int) {
        val crc = crc16(data.copyOfRange(offset, offset + 4))
        data[offset + 4] = crc.toByte(); data[offset + 5] = (crc shr 8).toByte(); data[offset + 6] = 0
        val shift = IntArray(7)
        for (index in 0 until 7) {
            val input = data[offset + index].toInt() and 0xff
            var output = 0
            for (bit in 0 until 8) {
                for (position in 6 downTo 1) shift[position] = shift[position - 1]
                shift[0] = input shr bit and 1
                output = output or ((shift[0] xor shift[2] xor shift[5] xor shift[6]) and 1 shl bit)
            }
            data[offset + 7 + index] = output.toByte()
        }
        val interleaved = IntArray(112)
        var target = 0
        var row = 0
        for (index in 0 until 14) {
            val input = data[offset + index].toInt() and 0xff
            for (bit in 0 until 8) {
                interleaved[target] = input shr bit and 1
                target += 16
                if (target >= 112) { row++; target = row }
            }
        }
        target = 0
        for (index in 0 until 14) {
            var output = 0
            for (bit in 7 downTo 0) {
                if (interleaved[target] != 0) output = output or (1 shl bit)
                target++
            }
            data[offset + index] = output.toByte()
        }
    }

    private fun crc16(input: ByteArray): Int {
        var crc = 0
        for (byte in input) {
            val reflected = flip(byte.toInt() and 0xff, 8)
            var mask = 0x80
            while (mask != 0) {
                var bit = crc and 0x8000
                crc = crc shl 1 and 0xffff
                if (reflected and mask != 0) bit = bit xor 0x8000
                if (bit != 0) crc = crc xor 0x1021
                mask = mask shr 1
            }
        }
        return flip(crc, 16) xor 0xffff
    }

    private fun flip(value: Int, bits: Int): Int {
        var result = 0
        for (index in 0 until bits) if (value and (1 shl index) != 0) result = result or (1 shl (bits - 1 - index))
        return result
    }
}
