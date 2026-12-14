package com.nrlptt.pttapp.parity

import com.nrlptt.pttapp.audio.speech.ModelPackageInstaller
import com.nrlptt.pttapp.audio.speech.SpeechLanguage
import com.nrlptt.pttapp.audio.speech.SpeechModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SpeechModelInstallerTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun modelDownloadExtractsAndBecomesAvailable() {
        val installer = ModelPackageInstaller(temporary.root)
        var progress = 0f
        installer.install(model("cn", "zh-CN"), zip("vosk-model-small-cn-0.22/am/final.mdl" to "model"), 42) { progress = it }
        assertTrue(installer.isReady(SpeechLanguage.ZH_CN))
        assertTrue(installer.modelDirectory(SpeechLanguage.ZH_CN).resolve("am/final.mdl").isFile)
        assertEquals(1f, progress)
    }

    @Test(expected = IllegalArgumentException::class)
    fun zipSlipIsRejectedAndPartialFilesRemoved() {
        val installer = ModelPackageInstaller(temporary.root)
        try { installer.install(model("en", "en-US"), zip("../outside" to "bad"), 4) {} }
        finally {
            assertFalse(installer.isReady(SpeechLanguage.EN_US))
            assertFalse(temporary.root.parentFile?.resolve("outside")?.exists() == true)
        }
    }

    @Test fun failedDownloadNeverLooksReady() {
        val installer = ModelPackageInstaller(temporary.root)
        val broken = object : ByteArrayInputStream(ByteArray(10)) {
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int = throw java.io.IOException("network lost")
        }
        runCatching { installer.install(model("en", "en-US"), broken, 100) {} }
        assertFalse(installer.isReady(SpeechLanguage.EN_US))
        assertFalse(temporary.root.listFiles().orEmpty().any { it.name.contains("download") })
    }

    @Test fun cancelledDownloadAndDeleteCleanFiles() {
        val installer = ModelPackageInstaller(temporary.root)
        var cancelled = false
        runCatching {
            installer.install(model("en", "en-US"), zip("en/model" to "abc"), 3) {
                cancelled = true
                throw kotlinx.coroutines.CancellationException("user cancelled")
            }
        }
        assertTrue(cancelled)
        assertFalse(installer.isReady(SpeechLanguage.EN_US))
        installer.delete(SpeechLanguage.EN_US)
        assertFalse(installer.modelDirectory(SpeechLanguage.EN_US).exists())
    }

    private fun model(id: String, locale: String) = SpeechModel(SpeechLanguage.entries.first { it.locale == locale }, id, "https://example.invalid/model.zip", 42)
    private fun zip(vararg entries: Pair<String, String>): ByteArrayInputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return ByteArrayInputStream(bytes.toByteArray())
    }
}
