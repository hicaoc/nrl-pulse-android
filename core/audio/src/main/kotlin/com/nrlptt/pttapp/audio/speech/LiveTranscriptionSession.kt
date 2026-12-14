package com.nrlptt.pttapp.audio.speech

import com.nrlptt.pttapp.codec.AudioResampler
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking

class LiveTranscriptionSession(
    private val transcriber: SpeechTranscriber,
    sampleRate: Int,
    private val speakerId: String,
) {
    private val resampler = AudioResampler(sampleRate, 16_000)
    private val lock = Any()
    private var finished = false

    fun append(samples: ShortArray): List<TranscriptionSegment> = synchronized(lock) {
        if (finished) return@synchronized emptyList()
        runBlocking { transcriber.acceptPcm(resampler.resample(samples)).toList() }
            .map { it.copy(speakerId = speakerId) }
    }

    fun finish(): TranscriptionResult = synchronized(lock) {
        if (finished) return@synchronized TranscriptionResult("", emptyList())
        finished = true
        val result = transcriber.finish()
        result.copy(segments = result.segments.map { it.copy(speakerId = speakerId) })
    }

    fun cancel() = synchronized(lock) {
        finished = true
        transcriber.cancel()
    }
}
