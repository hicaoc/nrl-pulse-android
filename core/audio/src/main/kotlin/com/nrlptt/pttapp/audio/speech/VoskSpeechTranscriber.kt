package com.nrlptt.pttapp.audio.speech

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File

class VoskSpeechTranscriber(modelDirectory: File) : SpeechTranscriber {
    private val model = Model(modelDirectory.absolutePath)
    private val recognizer = Recognizer(model, 16_000f)
    private val lock = Any()
    private val finalSegments = mutableListOf<TranscriptionSegment>()
    private var samplesConsumed = 0L
    private var lastPartial = ""
    @Volatile override var isClosed = false
        private set

    override fun acceptPcm(samples: ShortArray): Flow<TranscriptionSegment> = flow {
        if (samples.isEmpty()) return@flow
        val result = synchronized(lock) {
            check(!isClosed) { "Transcriber is closed" }
            val complete = recognizer.acceptWaveForm(samples, samples.size)
            val start = samplesConsumed * 1000 / 16_000
            samplesConsumed += samples.size
            val end = samplesConsumed * 1000 / 16_000
            if (complete) {
                val text = text(recognizer.result, "text")
                if (text.isBlank()) null
                else TranscriptionSegment(text, true, start, end).also(finalSegments::add).also { lastPartial = "" }
            } else {
                val text = text(recognizer.partialResult, "partial")
                if (text.isBlank() || text == lastPartial) null
                else TranscriptionSegment(text, false, start, end).also { lastPartial = text }
            }
        }
        result?.let { emit(it) }
    }

    override fun finish(): TranscriptionResult = synchronized(lock) {
        if (isClosed) return@synchronized TranscriptionResult(finalSegments.joinToString(" ") { it.text }, finalSegments.toList())
        val text = text(recognizer.finalResult, "text")
        if (text.isNotBlank()) finalSegments += TranscriptionSegment(text, true, samplesConsumed * 1000 / 16_000, samplesConsumed * 1000 / 16_000)
        isClosed = true
        recognizer.close()
        model.close()
        TranscriptionResult(finalSegments.joinToString(" ") { it.text }, finalSegments.toList())
    }

    override fun cancel() = synchronized(lock) {
        if (isClosed) return@synchronized
        isClosed = true
        finalSegments.clear()
        recognizer.close()
        model.close()
    }

    override fun close() {
        if (!isClosed) cancel()
    }

    private fun text(json: String, key: String): String = runCatching { JSONObject(json).optString(key).trim() }.getOrDefault("")

    companion object {
        init { LibVosk.setLogLevel(LogLevel.WARNINGS) }
    }
}
