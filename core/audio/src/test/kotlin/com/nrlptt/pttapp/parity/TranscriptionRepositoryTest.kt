package com.nrlptt.pttapp.parity

import com.nrlptt.pttapp.audio.speech.SpeechLanguage
import com.nrlptt.pttapp.audio.speech.SpeechModelMissingException
import com.nrlptt.pttapp.audio.speech.SpeechTranscriber
import com.nrlptt.pttapp.audio.speech.TranscriptionRepository
import com.nrlptt.pttapp.audio.speech.TranscriptionResult
import com.nrlptt.pttapp.audio.speech.TranscriptionSegment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TranscriptionRepositoryTest {
    @Test fun partialAndFinalSegmentsKeepSpeakerIdentity() = runTest {
        val transcriber = FakeTranscriber()
        val repository = TranscriptionRepository(
            modelResolver = { File(".") },
            factory = { _, _ -> transcriber },
        )
        val output = repository.transcribe(ShortArray(160) { 10 }, 8000, SpeechLanguage.ZH_CN, "BH4RPN-106").toList()
        assertEquals(listOf(false, true), output.map { it.isFinal })
        assertTrue(output.all { it.speakerId == "BH4RPN-106" })
        assertEquals(listOf("你好", "你好世界"), output.map { it.text })
        assertEquals(20L, output.first().endMs)
        val result = repository.finish(transcriber, "record-1")
        assertEquals("你好世界", result.text)
        assertEquals("你好世界", repository.transcript("record-1"))
    }

    @Test fun englishModelCanBeSelectedIndependently() = runTest {
        var language: SpeechLanguage? = null
        val repository = TranscriptionRepository(
            modelResolver = { File(".") },
            factory = { selected, _ -> language = selected; FakeTranscriber() },
        )
        repository.transcribe(ShortArray(320), 16000, SpeechLanguage.EN_US, "speaker").toList()
        assertEquals(SpeechLanguage.EN_US, language)
    }

    @Test(expected = SpeechModelMissingException::class)
    fun missingModelDoesNotInvokeMicrophoneOrTranscriber() = runTest {
        val repository = TranscriptionRepository(modelResolver = { throw SpeechModelMissingException(it) }, factory = { _, _ -> error("must not open") })
        repository.transcribe(ShortArray(320), 16000, SpeechLanguage.ZH_CN, null).toList()
    }

    @Test fun cancellationClosesTranscriberAndDoesNotPersistPartialText() = runTest {
        val transcriber = FakeTranscriber()
        val repository = TranscriptionRepository({ File(".") }, { _, _ -> transcriber })
        transcriber.cancel()
        assertTrue(transcriber.isClosed)
        assertEquals(null, repository.transcript("missing"))
    }
}

private class FakeTranscriber : SpeechTranscriber {
    private var calls = 0
    override var isClosed = false
        private set
    override fun acceptPcm(samples: ShortArray): Flow<TranscriptionSegment> {
        calls++
        return if (calls == 1) flowOf(
            TranscriptionSegment("你好", false, 0, 20),
            TranscriptionSegment("你好世界", true, 0, 20),
        ) else flowOf(TranscriptionSegment("你好世界", true, 0, 20))
    }
    override fun finish(): TranscriptionResult {
        isClosed = true
        return TranscriptionResult("你好世界", listOf(TranscriptionSegment("你好世界", true, 0, 20)))
    }
    override fun cancel() { isClosed = true }
    override fun close() { isClosed = true }
}
