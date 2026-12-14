package com.nrlptt.pttapp.audio.speech

import com.nrlptt.pttapp.audio.toPcm16
import com.nrlptt.pttapp.codec.AudioResampler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import java.io.File
import java.util.UUID

enum class SpeechLanguage(val id: String, val locale: String) {
    ZH_CN("zh-CN", "zh-CN"),
    EN_US("en-US", "en-US"),
}

data class SpeechModel(
    val language: SpeechLanguage,
    val version: String,
    val downloadUrl: String,
    val approximateBytes: Long,
)

object SpeechModelCatalog {
    val models = listOf(
        SpeechModel(SpeechLanguage.ZH_CN, "0.22", "https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip", 42_000_000),
        SpeechModel(SpeechLanguage.EN_US, "0.15", "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip", 40_000_000),
    )
    fun find(language: SpeechLanguage) = models.first { it.language == language }
}

data class TranscriptionSegment(
    val text: String,
    val isFinal: Boolean,
    val startMs: Long,
    val endMs: Long,
    val speakerId: String? = null,
    val sessionId: String = UUID.randomUUID().toString(),
    val recordId: String? = null,
)

data class TranscriptionResult(val text: String, val segments: List<TranscriptionSegment>)

interface SpeechTranscriber : AutoCloseable {
    val isClosed: Boolean
    fun acceptPcm(samples: ShortArray): Flow<TranscriptionSegment>
    fun finish(): TranscriptionResult
    fun cancel()
    override fun close()
}

class SpeechModelMissingException(language: SpeechLanguage) : IllegalStateException("Speech model is not installed: ${language.locale}")

interface TranscriptStore {
    fun save(recordId: String, text: String)
    fun transcript(recordId: String): String?
}

class InMemoryTranscriptStore : TranscriptStore {
    private val values = mutableMapOf<String, String>()
    @Synchronized override fun save(recordId: String, text: String) { values[recordId] = text }
    @Synchronized override fun transcript(recordId: String): String? = values[recordId]
}

class FileTranscriptStore(private val root: File) : TranscriptStore {
    init { root.mkdirs() }
    @Synchronized override fun save(recordId: String, text: String) {
        val file = file(recordId)
        val temporary = File(root, "${file.name}.tmp")
        temporary.writeText(text, Charsets.UTF_8)
        if (!temporary.renameTo(file)) {
            temporary.copyTo(file, overwrite = true)
            temporary.delete()
        }
    }
    @Synchronized override fun transcript(recordId: String): String? = file(recordId).takeIf(File::isFile)?.readText(Charsets.UTF_8)
    private fun file(recordId: String): File {
        require(recordId.isNotBlank() && recordId.all { it.isLetterOrDigit() || it in "-_" })
        return File(root, "$recordId.txt")
    }
}

class TranscriptionRepository(
    private val modelResolver: (SpeechLanguage) -> File,
    private val factory: (SpeechLanguage, File) -> SpeechTranscriber,
    private val store: TranscriptStore = InMemoryTranscriptStore(),
) {
    fun transcribe(
        samples: ShortArray,
        sampleRate: Int,
        language: SpeechLanguage,
        speakerId: String?,
        recordId: String? = null,
    ): Flow<TranscriptionSegment> = flow {
        val transcriber = factory(language, modelResolver(language))
        try {
            val pcm = if (sampleRate == 16_000) samples else AudioResampler(sampleRate, 16_000).resample(samples)
            transcriber.acceptPcm(pcm).collect { segment ->
                emit(segment.copy(speakerId = speakerId, recordId = recordId))
            }
        } catch (error: Throwable) {
            transcriber.cancel()
            throw error
        }
    }

    fun transcribeLive(
        audio: Flow<ShortArray>,
        sampleRate: Int,
        language: SpeechLanguage,
        speakerId: () -> String?,
    ): Flow<TranscriptionSegment> = flow {
        val transcriber = factory(language, modelResolver(language))
        val resampler = AudioResampler(sampleRate, 16_000)
        try {
            audio.collect { samples ->
                transcriber.acceptPcm(resampler.resample(samples)).collect { segment ->
                    emit(segment.copy(speakerId = speakerId()))
                }
            }
            finish(transcriber).segments.forEach { emit(it) }
        } catch (error: Throwable) {
            transcriber.cancel()
            throw error
        }
    }

    fun transcribeRecord(recordId: String, pcmFile: File, sampleRate: Int, language: SpeechLanguage): Flow<TranscriptionSegment> = flow {
        require(pcmFile.isFile && pcmFile.length() >= 2)
        val transcriber = factory(language, modelResolver(language))
        val resampler = AudioResampler(sampleRate, 16_000)
        try {
            val samples = pcmFile.readBytes().toPcm16()
            for (offset in samples.indices step 320) {
                val chunk = samples.copyOfRange(offset, minOf(offset + 320, samples.size))
                transcriber.acceptPcm(resampler.resample(chunk)).collect { emit(it.copy(recordId = recordId)) }
            }
            finish(transcriber, recordId).segments.forEach { emit(it) }
        } catch (error: Throwable) {
            transcriber.cancel()
            throw error
        }
    }

    fun finish(transcriber: SpeechTranscriber, recordId: String? = null): TranscriptionResult {
        val result = transcriber.finish()
        if (recordId != null) store.save(recordId, result.text)
        return result.copy(segments = result.segments.map { it.copy(recordId = recordId ?: it.recordId) })
    }

    fun transcript(recordId: String): String? = store.transcript(recordId)
    fun saveTranscript(recordId: String, text: String) = store.save(recordId, text)
}
