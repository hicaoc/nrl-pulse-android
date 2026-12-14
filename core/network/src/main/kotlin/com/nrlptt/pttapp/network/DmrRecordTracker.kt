package com.nrlptt.pttapp.network

import java.io.ByteArrayOutputStream
import java.util.UUID

data class DmrRecordedTransmission(
    val id: String,
    val sourceId: Long,
    val slot: Int,
    val talkgroup: Long,
    val startedAt: Long,
    val endedAt: Long,
    val isSelf: Boolean,
    val pcm: ByteArray,
) {
    val durationSeconds: Double get() = (endedAt - startedAt).coerceAtLeast(0) / 1000.0
}

class DmrRecordTracker(private val now: () -> Long = System::currentTimeMillis) {
    private data class Active(
        val id: String,
        val sourceId: Long,
        val slot: Int,
        val talkgroup: Long,
        val startedAt: Long,
        val isSelf: Boolean,
        val audio: ByteArrayOutputStream,
    )

    private val records = ArrayDeque<DmrRecordedTransmission>()
    private var active: Active? = null

    @Synchronized fun start(sourceId: Long, slot: Int, talkgroup: Long, isSelf: Boolean): DmrRecordedTransmission? {
        val previous = finish()
        active = Active(UUID.randomUUID().toString(), sourceId, slot, talkgroup, now(), isSelf, ByteArrayOutputStream())
        return previous
    }

    @Synchronized fun append(samples: ShortArray) {
        val current = active ?: return
        samples.forEach { sample ->
            val value = sample.toInt()
            current.audio.write(value and 0xff)
            current.audio.write((value ushr 8) and 0xff)
        }
    }

    @Synchronized fun finish(): DmrRecordedTransmission? {
        val current = active ?: return null
        active = null
        val pcm = current.audio.toByteArray()
        if (pcm.isEmpty()) return null
        val record = DmrRecordedTransmission(
            current.id, current.sourceId, current.slot, current.talkgroup,
            current.startedAt, now(), current.isSelf, pcm,
        )
        records += record
        while (records.size > 30) records.removeFirst()
        return record
    }

    @Synchronized fun history(): List<DmrRecordedTransmission> = records.toList()
}
