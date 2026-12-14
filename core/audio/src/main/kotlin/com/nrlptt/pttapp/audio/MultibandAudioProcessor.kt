package com.nrlptt.pttapp.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class BiquadFilter {
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f
    private var z1 = 0f
    private var z2 = 0f

    fun configureLowpass(frequency: Float, q: Float, sampleRate: Float) {
        val omega = 2f * PI.toFloat() * frequency / sampleRate
        val sine = sin(omega)
        val cosine = cos(omega)
        val alpha = sine / (2f * q)
        val a0 = 1f + alpha
        b0 = ((1f - cosine) / 2f) / a0
        b1 = (1f - cosine) / a0
        b2 = b0
        a1 = -2f * cosine / a0
        a2 = (1f - alpha) / a0
    }

    fun configureHighpass(frequency: Float, q: Float, sampleRate: Float) {
        val omega = 2f * PI.toFloat() * frequency / sampleRate
        val sine = sin(omega)
        val cosine = cos(omega)
        val alpha = sine / (2f * q)
        val a0 = 1f + alpha
        b0 = ((1f + cosine) / 2f) / a0
        b1 = -(1f + cosine) / a0
        b2 = b0
        a1 = -2f * cosine / a0
        a2 = (1f - alpha) / a0
    }

    fun configureBandpass(frequency: Float, q: Float, sampleRate: Float) {
        val omega = 2f * PI.toFloat() * frequency / sampleRate
        val sine = sin(omega)
        val cosine = cos(omega)
        val alpha = sine / (2f * q)
        val a0 = 1f + alpha
        b0 = alpha / a0
        b1 = 0f
        b2 = -alpha / a0
        a1 = -2f * cosine / a0
        a2 = (1f - alpha) / a0
    }

    fun configureLowShelf(frequency: Float, gainDb: Float, q: Float, sampleRate: Float) {
        val a = 10f.pow(gainDb / 40f)
        val omega = 2f * PI.toFloat() * frequency / sampleRate
        val sine = sin(omega)
        val cosine = cos(omega)
        val alpha = sine / (2f * q)
        val a0 = (a + 1f) + (a - 1f) * cosine + 2f * sqrt(a) * alpha
        b0 = a * ((a + 1f) - (a - 1f) * cosine + 2f * sqrt(a) * alpha) / a0
        b1 = 2f * a * ((a - 1f) - (a + 1f) * cosine) / a0
        b2 = a * ((a + 1f) - (a - 1f) * cosine - 2f * sqrt(a) * alpha) / a0
        a1 = -2f * ((a - 1f) + (a + 1f) * cosine) / a0
        a2 = ((a + 1f) + (a - 1f) * cosine - 2f * sqrt(a) * alpha) / a0
    }

    fun configureHighShelf(frequency: Float, gainDb: Float, q: Float, sampleRate: Float) {
        val a = 10f.pow(gainDb / 40f)
        val omega = 2f * PI.toFloat() * frequency / sampleRate
        val sine = sin(omega)
        val cosine = cos(omega)
        val alpha = sine / (2f * q)
        val a0 = (a + 1f) - (a - 1f) * cosine + 2f * sqrt(a) * alpha
        b0 = a * ((a + 1f) + (a - 1f) * cosine + 2f * sqrt(a) * alpha) / a0
        b1 = -2f * a * ((a - 1f) + (a + 1f) * cosine) / a0
        b2 = a * ((a + 1f) + (a - 1f) * cosine - 2f * sqrt(a) * alpha) / a0
        a1 = 2f * ((a - 1f) - (a + 1f) * cosine) / a0
        a2 = ((a + 1f) - (a - 1f) * cosine - 2f * sqrt(a) * alpha) / a0
    }

    fun configurePeaking(frequency: Float, gainDb: Float, q: Float, sampleRate: Float) {
        val a = 10f.pow(gainDb / 40f)
        val omega = 2f * PI.toFloat() * frequency / sampleRate
        val sine = sin(omega)
        val cosine = cos(omega)
        val alpha = sine / (2f * q)
        val a0 = 1f + alpha / a
        b0 = (1f + alpha * a) / a0
        b1 = -2f * cosine / a0
        b2 = (1f - alpha * a) / a0
        a1 = b1
        a2 = (1f - alpha / a) / a0
    }

    fun process(input: Float): Float {
        val output = b0 * input + z1
        z1 = b1 * input - a1 * output + z2
        z2 = b2 * input - a2 * output
        return output
    }

    fun process(samples: FloatArray) {
        for (index in samples.indices) samples[index] = process(samples[index])
    }

    fun processed(samples: FloatArray): FloatArray = samples.copyOf().also(::process)

    fun reset() {
        z1 = 0f
        z2 = 0f
    }
}

class LinkwitzRileyCrossover(frequency: Float, sampleRate: Float) {
    private val lowpass1 = BiquadFilter()
    private val lowpass2 = BiquadFilter()
    private val highpass1 = BiquadFilter()
    private val highpass2 = BiquadFilter()

    init {
        listOf(lowpass1, lowpass2).forEach { it.configureLowpass(frequency, 0.7071f, sampleRate) }
        listOf(highpass1, highpass2).forEach { it.configureHighpass(frequency, 0.7071f, sampleRate) }
    }

    fun process(input: FloatArray): Pair<FloatArray, FloatArray> =
        (input.copyOf().also { lowpass1.process(it); lowpass2.process(it) }) to
            (input.copyOf().also { highpass1.process(it); highpass2.process(it) })

    fun reset() = listOf(lowpass1, lowpass2, highpass1, highpass2).forEach(BiquadFilter::reset)
}

data class BandAgcConfig(
    val targetRms: Float,
    val maxGain: Float,
    val minGain: Float,
    val attackMs: Float,
    val releaseMs: Float,
    val noiseGate: Float,
) {
    companion object {
        val Low = BandAgcConfig(0.15f, 2.2f, 0.6f, 15f, 600f, 0.009f)
        val Mid = BandAgcConfig(0.24f, 2.5f, 0.5f, 10f, 500f, 0.012f)
        val High = BandAgcConfig(0.18f, 2f, 0.4f, 8f, 400f, 0.006f)
    }
}

class BandAgc(private val config: BandAgcConfig, private val sampleRate: Float) {
    private var currentGain = 1f
    private var smoothedRms = 0f

    fun process(samples: FloatArray) {
        if (samples.isEmpty()) return
        val framesPerMs = sampleRate / (samples.size * 1000f)
        val attack = 1f - exp(-1f / (config.attackMs * framesPerMs))
        val release = 1f - exp(-1f / (config.releaseMs * framesPerMs))
        val rms = sqrt(samples.sumOf { it.toDouble() * it } / samples.size).toFloat()
        smoothedRms = 0.1f * rms + 0.9f * smoothedRms
        val target = if (smoothedRms < config.noiseGate) minOf(currentGain, 1f)
        else config.targetRms / maxOf(smoothedRms, 0.000001f)
        val targetGain = target.coerceIn(config.minGain, config.maxGain)
        val coefficient = if (targetGain < currentGain) attack else release
        val newGain = currentGain + coefficient * (targetGain - currentGain)
        val step = (newGain - currentGain) / samples.size
        for (index in samples.indices) samples[index] *= currentGain + step * index
        currentGain = newGain
    }

    fun reset() {
        currentGain = 1f
        smoothedRms = 0f
    }
}

class SoftLimiter(
    private val threshold: Float = 20000f,
    private val ratio: Float = 10f,
    private val kneeWidth: Float = 3000f,
    private val sampleRate: Float = 16000f,
) {
    private var currentGain = 1f

    fun process(samples: FloatArray) {
        if (samples.isEmpty()) return
        val kneeStart = threshold - kneeWidth / 2f
        val kneeEnd = threshold + kneeWidth / 2f
        val peak = samples.maxOf(::abs)
        var targetGain = 1f
        if (peak > kneeEnd) targetGain = (threshold + (peak - threshold) / ratio) / peak
        else if (peak > kneeStart && kneeWidth > 0 && kneeEnd > 0) {
            val position = (peak - kneeStart) / kneeWidth
            val endGain = (threshold + (kneeEnd - threshold) / ratio) / kneeEnd
            targetGain = 1f - position * position * (1f - endGain)
        }
        val framesPerMs = sampleRate / (samples.size * 1000f)
        val attack = 1f - exp(-1f / (2f * framesPerMs))
        val release = 1f - exp(-1f / (100f * framesPerMs))
        val coefficient = if (targetGain < currentGain) attack else release
        val newGain = currentGain + coefficient * (targetGain - currentGain)
        val step = (newGain - currentGain) / samples.size
        for (index in samples.indices) samples[index] *= currentGain + step * index
        currentGain = newGain
    }

    fun processed(samples: FloatArray): FloatArray = samples.copyOf().also(::process)
    fun reset() { currentGain = 1f }
}

class MultibandAudioProcessor(sampleRate: Float = 16000f) {
    private val highpassFilter1 = BiquadFilter().apply { configureHighpass(150f, 0.7071f, sampleRate) }
    private val highpassFilter2 = BiquadFilter().apply { configureHighpass(150f, 0.7071f, sampleRate) }
    private val crossover1 = LinkwitzRileyCrossover(600f, sampleRate)
    private val crossover2 = LinkwitzRileyCrossover(2500f, sampleRate)
    private val lowAgc = BandAgc(BandAgcConfig.Low, sampleRate)
    private val midAgc = BandAgc(BandAgcConfig.Mid, sampleRate)
    private val highAgc = BandAgc(BandAgcConfig.High, sampleRate)
    private val lowShelf = BiquadFilter().apply { configureLowShelf(250f, -2f, 0.7071f, sampleRate) }
    private val midBoost1600 = BiquadFilter().apply { configurePeaking(1600f, 2f, 1.5f, sampleRate) }
    private val midBoost2400 = BiquadFilter().apply { configurePeaking(2400f, 3f, 1.5f, sampleRate) }
    private val highBoost3200 = BiquadFilter().apply { configurePeaking(3200f, 1f, 1.5f, sampleRate) }
    private val limiter = SoftLimiter(0.76f, 8f, 0.15f, sampleRate)

    @Synchronized
    fun process(samples: FloatArray) {
        if (samples.isEmpty()) return
        highpassFilter1.process(samples)
        highpassFilter2.process(samples)
        val (low, midHigh) = crossover1.process(samples)
        val (mid, high) = crossover2.process(midHigh)
        lowAgc.process(low)
        midAgc.process(mid)
        highAgc.process(high)
        for (index in samples.indices) samples[index] = low[index] + mid[index] + high[index]
        lowShelf.process(samples)
        midBoost1600.process(samples)
        midBoost2400.process(samples)
        highBoost3200.process(samples)
        for (index in samples.indices) samples[index] *= 1.5f
        limiter.process(samples)
    }

    fun processed(samples: FloatArray): FloatArray = samples.copyOf().also(::process)

    @Synchronized
    fun reset() {
        highpassFilter1.reset()
        highpassFilter2.reset()
        crossover1.reset()
        crossover2.reset()
        lowAgc.reset()
        midAgc.reset()
        highAgc.reset()
        lowShelf.reset()
        midBoost1600.reset()
        midBoost2400.reset()
        highBoost3200.reset()
        limiter.reset()
    }
}
