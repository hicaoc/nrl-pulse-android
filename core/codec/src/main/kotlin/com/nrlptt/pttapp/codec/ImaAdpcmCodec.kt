package com.nrlptt.pttapp.codec

data class ImaAdpcmState(var previousSample: Short = 0, var index: Int = 0)

object ImaAdpcmCodec {
    private val indexChanges = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8)
    private val steps = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31,
        34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143,
        157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544,
        598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707,
        1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871,
        5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635,
        13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767,
    )

    fun encode(pcm: ShortArray, state: ImaAdpcmState): ByteArray {
        require(pcm.size == 640) { "IMA ADPCM input must contain 640 samples" }
        require(state.index in steps.indices) { "Invalid IMA ADPCM step index" }
        var predictor = state.previousSample.toInt()
        var stepIndex = state.index
        val encoded = ByteArray(320)
        for (index in pcm.indices step 2) {
            val high = quantize(pcm[index].toInt(), predictor, stepIndex, steps, indexChanges).also {
                predictor = it.first; stepIndex = it.second
            }
            val low = quantize(pcm[index + 1].toInt(), predictor, stepIndex, steps, indexChanges).also {
                predictor = it.first; stepIndex = it.second
            }
            encoded[index / 2] = (high.third shl 4 or low.third).toByte()
        }
        state.previousSample = predictor.toShort()
        state.index = stepIndex
        return encoded
    }

    fun decode(payload: ByteArray, state: ImaAdpcmState): ShortArray {
        require(payload.size == 320) { "IMA ADPCM payload must contain 320 bytes" }
        require(state.index in steps.indices) { "Invalid IMA ADPCM step index" }
        var predictor = state.previousSample.toInt()
        var stepIndex = state.index
        val pcm = ShortArray(640)
        var output = 0
        payload.forEach { byte ->
            val value = byte.toInt() and 0xff
            for (nibble in intArrayOf(value shr 4, value and 0x0f)) {
                val step = steps[stepIndex]
                var difference = step shr 3
                if (nibble and 4 != 0) difference += step
                if (nibble and 2 != 0) difference += step shr 1
                if (nibble and 1 != 0) difference += step shr 2
                predictor += if (nibble and 8 == 0) difference else -difference
                predictor = predictor.coerceIn(-32768, 32767)
                stepIndex = (stepIndex + indexChanges[nibble]).coerceIn(0, 88)
                pcm[output++] = predictor.toShort()
            }
        }
        state.previousSample = predictor.toShort()
        state.index = stepIndex
        return pcm
    }

    private fun quantize(
        sample: Int, predictor: Int, stepIndex: Int, steps: IntArray, indexChanges: IntArray,
    ): Triple<Int, Int, Int> {
        val step = steps[stepIndex]
        var remaining = sample - predictor
        var nibble = 0
        if (remaining < 0) { nibble = 8; remaining = -remaining }
        var difference = step shr 3
        if (remaining >= step) { nibble = nibble or 4; remaining -= step; difference += step }
        if (remaining >= step shr 1) { nibble = nibble or 2; remaining -= step shr 1; difference += step shr 1 }
        if (remaining >= step shr 2) { nibble = nibble or 1; difference += step shr 2 }
        val updatedPredictor = (predictor + if (nibble and 8 == 0) difference else -difference).coerceIn(-32768, 32767)
        val updatedIndex = (stepIndex + indexChanges[nibble]).coerceIn(0, 88)
        return Triple(updatedPredictor, updatedIndex, nibble)
    }
}
