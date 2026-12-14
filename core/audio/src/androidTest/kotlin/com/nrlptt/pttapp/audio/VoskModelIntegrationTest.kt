package com.nrlptt.pttapp.audio.speech

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nrlptt.pttapp.audio.toPcm16
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoskModelIntegrationTest {
    @Test fun englishModelTranscribesRealPcmOffline() {
        assumeNativeModelTest()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking { verify(SpeechModelManager(context), context, SpeechLanguage.EN_US, "english", "one") }
    }

    @Test fun chineseModelTranscribesRealPcmOffline() {
        assumeNativeModelTest()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking { verify(SpeechModelManager(context), context, SpeechLanguage.ZH_CN, "chinese", "你好") }
    }

    private fun assumeNativeModelTest() {
        assumeTrue("Set downloadSpeechModels=true for native model verification", InstrumentationRegistry.getArguments().getString("downloadSpeechModels") == "true")
    }

    private suspend fun verify(manager: SpeechModelManager, context: android.content.Context, language: SpeechLanguage, fixture: String, expected: String) {
        if (!manager.isReady(language)) {
            val packaged = java.io.File(context.getExternalFilesDir(null), "models/${language.id}.zip")
            if (packaged.isFile) {
                val root = java.io.File(context.filesDir, "speech-models")
                ModelPackageInstaller(root).install(SpeechModelCatalog.find(language), packaged.inputStream(), packaged.length()) {}
            } else withTimeout(1_800_000) { manager.download(language) {} }
        }
        val samples = context.assets.open("speech/$fixture.pcm").use { it.readBytes().toPcm16() }
        val transcriber = VoskSpeechTranscriber(manager.modelDirectory(language))
        var sawPartial = false
        val segments = mutableListOf<TranscriptionSegment>()
        for (offset in samples.indices step 1600) {
            val chunk = samples.copyOfRange(offset, minOf(offset + 1600, samples.size))
            val current = transcriber.acceptPcm(chunk).toList()
            sawPartial = sawPartial || current.any { !it.isFinal }
            segments += current
        }
        val result = transcriber.finish()
        Log.i("VoskModelTest", "${language.locale}: ${result.text}")
        assertTrue("Expected some PCM transcription for $language", result.text.isNotBlank())
        assertTrue("Expected $expected in ${result.text}", result.text.contains(expected, ignoreCase = true))
        assertTrue("Expected streamed results for $language", sawPartial || segments.isNotEmpty())
    }
}
