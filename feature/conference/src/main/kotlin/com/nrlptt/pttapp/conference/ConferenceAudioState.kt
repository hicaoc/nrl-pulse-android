package com.nrlptt.pttapp.conference

import kotlin.math.sqrt

data class ConferenceSpeaker(
    val id: String,
    val level: Float,
    val speaking: Boolean,
    val muted: Boolean,
    val lastAudioAt: Long,
)

class ConferenceAudioState(private val staleMs: Long = 5000) {
    private val values = mutableMapOf<String, ConferenceSpeaker>()
    private val mutedIds = mutableSetOf<String>()

    @Synchronized
    fun onAudio(id: String, samples: ShortArray, nowMs: Long) {
        if (id.isBlank() || samples.isEmpty()) return
        val energy = samples.fold(0.0) { sum, sample -> sum + sample.toDouble() * sample.toDouble() }
        val level = (sqrt(energy / samples.size) / 32768.0).toFloat().coerceIn(0f, 1f)
        val muted = id in mutedIds || (values[id]?.muted == true)
        values[id] = ConferenceSpeaker(id, level, true, muted, nowMs)
    }

    @Synchronized
    fun finish(id: String, nowMs: Long) {
        values[id]?.let { values[id] = it.copy(speaking = false, level = 0f, lastAudioAt = nowMs) }
    }

    @Synchronized
    fun setMuted(id: String, muted: Boolean) {
        if (muted) mutedIds += id else mutedIds -= id
        val existing = values[id]
        values[id] = existing?.copy(muted = muted)
            ?: ConferenceSpeaker(id, 0f, false, muted, System.currentTimeMillis())
    }

    @Synchronized
    fun isMuted(id: String): Boolean = id in mutedIds

    @Synchronized
    fun prune(nowMs: Long) {
        values.entries.removeAll { it.key !in mutedIds && nowMs - it.value.lastAudioAt >= staleMs }
    }

    @Synchronized
    fun speakers(): List<ConferenceSpeaker> = values.values.sortedWith(
        compareByDescending<ConferenceSpeaker> { it.speaking }.thenByDescending { it.lastAudioAt }.thenBy { it.id },
    )

    @Synchronized
    fun reset() {
        values.clear()
        mutedIds.clear()
    }
}
