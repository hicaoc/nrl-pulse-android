package com.nrlptt.pttapp.codec

class AudioResampler(private val inputSampleRate: Int, private val outputSampleRate: Int) {
    private val ratio: Double
    private var buffered = floatArrayOf()
    private var position = 0.0

    init {
        require(inputSampleRate > 0 && outputSampleRate > 0)
        ratio = inputSampleRate.toDouble() / outputSampleRate
    }

    fun resample(input: ShortArray): ShortArray {
        if (input.isEmpty()) return ShortArray(0)
        if (inputSampleRate == outputSampleRate) return input.copyOf()
        val combined = FloatArray(buffered.size + input.size)
        buffered.copyInto(combined)
        input.forEachIndexed { index, sample -> combined[buffered.size + index] = sample / 32768f }
        val output = ArrayList<Short>()
        while (position < combined.size) {
            val lower = position.toInt().coerceAtMost(combined.lastIndex)
            if (lower == combined.lastIndex && position > lower) break
            val upper = (lower + 1).coerceAtMost(combined.lastIndex)
            val fraction = (position - lower).toFloat()
            output += toPcm(combined[lower] * (1 - fraction) + combined[upper] * fraction)
            position += ratio
        }
        val drop = (position.toInt() - 1).coerceIn(0, combined.size)
        buffered = combined.copyOfRange(drop, combined.size)
        position -= drop
        return output.toShortArray()
    }

    fun reset() {
        buffered = floatArrayOf()
        position = 0.0
    }

    companion object {
        fun resampleAndConvertPCM(samples: FloatArray, inputSampleRate: Int, outputSampleRate: Int): ShortArray {
            if (samples.isEmpty() || inputSampleRate <= 0 || outputSampleRate <= 0) return ShortArray(0)
            val ratio = inputSampleRate.toDouble() / outputSampleRate
            if (kotlin.math.abs(ratio - 1) < 0.0001) return ShortArray(samples.size) { toPcm(samples[it]) }
            val outputCount = maxOf(1, (samples.size / ratio).toInt())
            return ShortArray(outputCount) { index ->
                val position = index * ratio
                val lower = position.toInt().coerceAtMost(samples.lastIndex)
                val upper = (lower + 1).coerceAtMost(samples.lastIndex)
                val fraction = (position - lower).toFloat()
                toPcm(samples[lower] * (1 - fraction) + samples[upper] * fraction)
            }
        }

        private fun toPcm(value: Float): Short = (value * 32767).toInt().coerceIn(-32768, 32767).toShort()
    }
}
