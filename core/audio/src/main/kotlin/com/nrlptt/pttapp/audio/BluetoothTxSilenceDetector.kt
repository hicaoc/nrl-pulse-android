package com.nrlptt.pttapp.audio

/**
 * Adaptive end-of-speech silence detector for Bluetooth HFP PTT transmissions whose hardware
 * suppresses AVRCP release keys (e.g. Hytera 87/88) while HFP SCO is active.
 *
 * Input [level] is normalized RMS amplitude in `0f..1f` (from `ManagedAudioEngine` capture loop).
 */
class BluetoothTxSilenceDetector(
    private val startedAtMs: Long,
    private val silenceHoldMs: Long = DEFAULT_SILENCE_HOLD_MS,
    private val minTxDurationMs: Long = MIN_TX_DURATION_MS,
    private val noSpeechTimeoutMs: Long = NO_SPEECH_TIMEOUT_MS,
    private val maxTxDurationMs: Long = MAX_TX_DURATION_MS,
    private val minSpeechThreshold: Float = MIN_SPEECH_THRESHOLD,
) {
    private var noiseFloor: Float = INITIAL_NOISE_FLOOR
    private var speechFrames: Int = 0
    private var hasSpoken: Boolean = false
    private var lastSpeechAtMs: Long = startedAtMs
    private var released: Boolean = false

    // Rolling flat-noise window so elevated steady HFP mic/AGC noise (e.g. 0.03..0.06)
    // still adapts noiseFloor upward instead of pinning lastSpeechAtMs forever.
    private var windowStartedAtMs: Long = startedAtMs
    private var windowMin: Float = Float.MAX_VALUE
    private var windowMax: Float = 0f
    private var windowFrames: Int = 0

    /**
     * Feeds a capture RMS level sample at [nowMs].
     * Returns `true` once when PTT should be automatically released.
     */
    @Synchronized
    fun onLevel(level: Float, nowMs: Long): Boolean {
        if (released) return false
        val elapsed = (nowMs - startedAtMs).coerceAtLeast(0L)
        if (elapsed >= maxTxDurationMs) {
            released = true
            return true
        }

        val safeLevel = if (level.isFinite()) level.coerceIn(0f, 1f) else 0f

        // Update rolling window for steady background noise tracking
        if (safeLevel < windowMin) windowMin = safeLevel
        if (safeLevel > windowMax) windowMax = safeLevel
        windowFrames++
        if (windowFrames >= FLAT_WINDOW_MIN_FRAMES && (nowMs - windowStartedAtMs) >= FLAT_WINDOW_MS) {
            val isFlatAmbientNoise = windowMax <= FLAT_NOISE_CAP &&
                windowMax <= maxOf(windowMin * FLAT_RATIO_MAX, windowMin + FLAT_DELTA_MAX)
            if (isFlatAmbientNoise) {
                val targetFloor = ((windowMin + windowMax) * 0.5f).coerceIn(MIN_NOISE_FLOOR, MAX_NOISE_FLOOR)
                noiseFloor = (noiseFloor * 0.45f + targetFloor * 0.55f).coerceIn(MIN_NOISE_FLOOR, MAX_NOISE_FLOOR)
            }
            windowStartedAtMs = nowMs
            windowMin = Float.MAX_VALUE
            windowMax = 0f
            windowFrames = 0
        }

        val threshold = maxOf(minSpeechThreshold, noiseFloor * NOISE_MULTIPLIER).coerceAtMost(MAX_SPEECH_THRESHOLD)

        if (safeLevel >= threshold) {
            speechFrames++
            if (speechFrames >= SPEECH_CONFIRM_FRAMES) {
                hasSpoken = true
            }
            lastSpeechAtMs = nowMs
        } else {
            // Adapt noise floor smoothly downward (faster) and upward (slower) during non-speech
            val alpha = if (safeLevel < noiseFloor) 0.12f else 0.04f
            noiseFloor = (noiseFloor * (1f - alpha) + safeLevel * alpha).coerceIn(MIN_NOISE_FLOOR, MAX_NOISE_FLOOR)
        }

        if (elapsed < minTxDurationMs) return false

        if (hasSpoken) {
            if (nowMs - lastSpeechAtMs >= silenceHoldMs) {
                released = true
                return true
            }
        } else if (elapsed >= noSpeechTimeoutMs) {
            released = true
            return true
        }
        return false
    }

    companion object {
        const val DEFAULT_SILENCE_HOLD_MS = 1_500L
        const val MIN_TX_DURATION_MS = 900L
        const val NO_SPEECH_TIMEOUT_MS = 3_500L
        const val MAX_TX_DURATION_MS = 60_000L
        const val MIN_SPEECH_THRESHOLD = 0.022f
        private const val INITIAL_NOISE_FLOOR = 0.008f
        private const val MIN_NOISE_FLOOR = 0.002f
        private const val MAX_NOISE_FLOOR = 0.070f
        private const val MAX_SPEECH_THRESHOLD = 0.16f
        private const val NOISE_MULTIPLIER = 2.4f
        private const val SPEECH_CONFIRM_FRAMES = 2
        private const val FLAT_WINDOW_MS = 360L
        private const val FLAT_WINDOW_MIN_FRAMES = 8
        private const val FLAT_NOISE_CAP = 0.065f
        private const val FLAT_RATIO_MAX = 1.6f
        private const val FLAT_DELTA_MAX = 0.008f
    }
}
