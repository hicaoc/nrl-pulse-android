package com.nrlptt.pttapp.audio

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class AudioAgc(
    private val sampleRate: Float = 16000f,
    private val targetRms: Float = 8000f,
    private val maxGain: Float = 3f,
    private val minGain: Float = 0.5f,
    attackTimeMs: Float = 10f,
    releaseTimeMs: Float = 300f,
    private val noiseGateThreshold: Float = 500f,
    private val rmsSmoothing: Float = 0.3f,
) {
    private val attackCoeff = 1f - exp(-1f / (attackTimeMs * 0.001f * sampleRate))
    private val releaseCoeff = 1f - exp(-1f / (releaseTimeMs * 0.001f * sampleRate))
    var gain: Float = 1f
        private set
    var rms: Float = 0f
        private set

    @Synchronized
    fun process(samples: FloatArray) {
        if (samples.isEmpty()) return
        val frameRms = sqrt(samples.sumOf { it.toDouble() * it } / samples.size).toFloat()
        rms = rmsSmoothing * frameRms + (1f - rmsSmoothing) * rms
        val target = if (rms < noiseGateThreshold) min(gain, 1f) else targetRms / max(rms, 1f)
        val targetGain = target.coerceIn(minGain, maxGain)
        for (index in samples.indices) {
            val coefficient = if (targetGain < gain) attackCoeff else releaseCoeff
            gain += coefficient * (targetGain - gain)
            samples[index] *= gain
        }
    }

    fun processed(samples: FloatArray): FloatArray = samples.copyOf().also(::process)

    @Synchronized
    fun reset() {
        gain = 1f
        rms = 0f
    }
}
