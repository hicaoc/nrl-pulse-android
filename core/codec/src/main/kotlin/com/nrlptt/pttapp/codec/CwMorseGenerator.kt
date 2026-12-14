package com.nrlptt.pttapp.codec

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object CwMorseGenerator {
    const val maximumCharacters = 60
    private val morse = mapOf(
        'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".", 'F' to "..-.",
        'G' to "--.", 'H' to "....", 'I' to "..", 'J' to ".---", 'K' to "-.-", 'L' to ".-..",
        'M' to "--", 'N' to "-.", 'O' to "---", 'P' to ".--.", 'Q' to "--.-", 'R' to ".-.",
        'S' to "...", 'T' to "-", 'U' to "..-", 'V' to "...-", 'W' to ".--", 'X' to "-..-",
        'Y' to "-.--", 'Z' to "--..", '0' to "-----", '1' to ".----", '2' to "..---",
        '3' to "...--", '4' to "....-", '5' to ".....", '6' to "-....", '7' to "--...",
        '8' to "---..", '9' to "----.", '.' to ".-.-.-", ',' to "--..--", '?' to "..--..",
        '/' to "-..-.", '=' to "-...-", '+' to ".-.-.", '-' to "-....-", '@' to ".--.-.",
    )

    fun normalize(value: String): String = value.uppercase().filter { it == ' ' || morse.containsKey(it) }.take(maximumCharacters)
    fun pattern(character: Char): String? = morse[character.uppercaseChar()]

    fun sampleCount(text: String, sampleRate: Int = 16_000, wordsPerMinute: Int = 20): Int {
        val unitDuration = 1.2 / maxOf(wordsPerMinute, 1)
        return events(text).sumOf { (it.units * unitDuration * sampleRate).roundToInt() }
    }

    fun samples(text: String, sampleRate: Int = 16_000, frequency: Double = 700.0, wordsPerMinute: Int = 20): ShortArray {
        require(sampleRate > 0 && frequency > 0)
        val unitDuration = 1.2 / maxOf(wordsPerMinute, 1)
        val phaseStep = 2 * PI * frequency / sampleRate
        val result = ArrayList<Short>(sampleCount(text, sampleRate, wordsPerMinute))
        for (event in events(text)) {
            val count = (event.units * unitDuration * sampleRate).roundToInt()
            if (count <= 0) continue
            if (!event.isTone) { repeat(count) { result += 0.toShort() }; continue }
            val fadeCount = minOf((sampleRate * 0.008).toInt(), count / 2)
            for (index in 0 until count) {
                var envelope = 1.0
                if (fadeCount > 0) {
                    val position = minOf(1.0, minOf(index, count - 1 - index).toDouble() / fadeCount)
                    envelope = 0.5 - 0.5 * cos(PI * position)
                }
                val value = sin(index * phaseStep) * 0.45 * envelope
                result += (value * 32767).roundToInt().coerceIn(-32768, 32767).toShort()
            }
        }
        return result.toShortArray()
    }

    private data class Event(val isTone: Boolean, val units: Int)

    private fun events(text: String): List<Event> {
        val characters = normalize(text)
        val result = mutableListOf<Event>()
        characters.forEachIndexed { index, character ->
            if (character == ' ') {
                val last = result.lastOrNull()
                if (last != null && !last.isTone && last.units == 3) result[result.lastIndex] = Event(false, 7)
                else if (result.isNotEmpty()) result += Event(false, 7)
                return@forEachIndexed
            }
            val pattern = morse[character] ?: return@forEachIndexed
            pattern.forEachIndexed { symbolIndex, symbol ->
                result += Event(true, if (symbol == '.') 1 else 3)
                if (symbolIndex + 1 < pattern.length) result += Event(false, 1)
            }
            if (index + 1 < characters.length) result += Event(false, 3)
        }
        return result
    }
}
