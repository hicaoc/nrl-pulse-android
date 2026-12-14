package com.nrlptt.pttapp.audio

import kotlin.math.PI
import kotlin.math.sin

object ToneGenerator {
    private const val SAMPLE_RATE = 16_000
    private val dtmfFrequencies = mapOf(
        '1' to (697.0 to 1209.0), '2' to (697.0 to 1336.0), '3' to (697.0 to 1477.0), 'A' to (697.0 to 1633.0),
        '4' to (770.0 to 1209.0), '5' to (770.0 to 1336.0), '6' to (770.0 to 1477.0), 'B' to (770.0 to 1633.0),
        '7' to (852.0 to 1209.0), '8' to (852.0 to 1336.0), '9' to (852.0 to 1477.0), 'C' to (852.0 to 1633.0),
        '*' to (941.0 to 1209.0), '0' to (941.0 to 1336.0), '#' to (941.0 to 1477.0), 'D' to (941.0 to 1633.0),
    )
    private val morse = mapOf(
        'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".", 'F' to "..-.",
        'G' to "--.", 'H' to "....", 'I' to "..", 'J' to ".---", 'K' to "-.-", 'L' to ".-..",
        'M' to "--", 'N' to "-.", 'O' to "---", 'P' to ".--.", 'Q' to "--.-", 'R' to ".-.",
        'S' to "...", 'T' to "-", 'U' to "..-", 'V' to "...-", 'W' to ".--", 'X' to "-..-",
        'Y' to "-.--", 'Z' to "--..", '0' to "-----", '1' to ".----", '2' to "..---",
        '3' to "...--", '4' to "....-", '5' to ".....", '6' to "-....", '7' to "--...",
        '8' to "---..", '9' to "----.", '/' to "-..-.", '?' to "..--..", '.' to ".-.-.-",
        ',' to "--..--", '=' to "-...-", '+' to ".-.-.", '-' to "-....-",
    )

    fun dtmf(digits: String, digitMs: Int = 120, pauseMs: Int = 60): ShortArray {
        require(digits.isNotEmpty() && digits.uppercase().all { it in dtmfFrequencies }) { "Invalid DTMF sequence" }
        val output = ShortArray(SAMPLE_RATE * (digitMs + pauseMs) * digits.length / 1000)
        var offset = 0
        for (character in digits.uppercase()) {
            val (low, high) = dtmfFrequencies.getValue(character)
            val count = SAMPLE_RATE * digitMs / 1000
            for (index in 0 until count) {
                val time = index.toDouble() / SAMPLE_RATE
                val envelope = minOf(1.0, index / 80.0, (count - index) / 80.0)
                output[offset + index] = ((sin(2 * PI * low * time) + sin(2 * PI * high * time)) * 0.25 * Short.MAX_VALUE * envelope).toInt().toShort()
            }
            offset += count + SAMPLE_RATE * pauseMs / 1000
        }
        return output
    }

    fun morse(text: String, wordsPerMinute: Int = 20, frequencyHz: Int = 700): ShortArray {
        require(text.isNotBlank() && wordsPerMinute in 5..30 && frequencyHz in 400..1200)
        val unitMs = 1200.0 / wordsPerMinute
        val segments = mutableListOf<Pair<Int, Boolean>>()
        text.uppercase().forEachIndexed { charIndex, character ->
            if (character == ' ') {
                segments += (7 * unitMs).toInt() to false
                return@forEachIndexed
            }
            val pattern = morse[character] ?: return@forEachIndexed
            pattern.forEachIndexed { index, symbol ->
                segments += ((if (symbol == '.') 1 else 3) * unitMs).toInt() to true
                if (index < pattern.lastIndex) segments += unitMs.toInt() to false
            }
            if (charIndex < text.lastIndex && text[charIndex + 1] != ' ') segments += (3 * unitMs).toInt() to false
        }
        val size = segments.sumOf { SAMPLE_RATE * it.first / 1000 }
        val result = ShortArray(size)
        var offset = 0
        for ((durationMs, audible) in segments) {
            val count = SAMPLE_RATE * durationMs / 1000
            if (audible) {
                for (index in 0 until count) {
                    val envelope = minOf(1.0, index / 60.0, (count - index) / 60.0)
                    result[offset + index] = (sin(2 * PI * frequencyHz * index / SAMPLE_RATE) * 0.35 * Short.MAX_VALUE * envelope).toInt().toShort()
                }
            }
            offset += count
        }
        return result
    }

    fun pattern(character: Char) = morse[character.uppercaseChar()]
}
