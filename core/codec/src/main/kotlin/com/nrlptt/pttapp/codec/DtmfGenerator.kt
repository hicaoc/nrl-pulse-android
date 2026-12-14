package com.nrlptt.pttapp.codec

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

object DtmfGenerator {
    fun normalize(value: String): String = value.uppercase().filter {
        it.isDigit() || it == '*' || it == '#' || it in "ABCD"
    }.take(16)

    fun samples(digits: String, sampleRate: Int = 16_000): ShortArray {
        require(sampleRate > 0)
        val toneCount = (sampleRate * 0.16).toInt()
        val gapCount = (sampleRate * 0.06).toInt()
        val result = ArrayList<Short>(digits.length * (toneCount + gapCount))
        for (character in digits) {
            val index = "123A456B789C*0#D".indexOf(character)
            if (index < 0) continue
            val low = listOf(697.0, 770.0, 852.0, 941.0)[index / 4]
            val high = listOf(1209.0, 1336.0, 1477.0, 1633.0)[index % 4]
            var lowPhase = 0.0
            var highPhase = 0.0
            val lowStep = 2 * PI * low / sampleRate
            val highStep = 2 * PI * high / sampleRate
            repeat(toneCount) {
                val value = (sin(lowPhase) + sin(highPhase)) * 0.35
                result += (value * 32767).roundToInt().coerceIn(-32768, 32767).toShort()
                lowPhase = (lowPhase + lowStep) % (2 * PI)
                highPhase = (highPhase + highStep) % (2 * PI)
            }
            repeat(gapCount) { result += 0.toShort() }
        }
        return result.toShortArray()
    }
}
