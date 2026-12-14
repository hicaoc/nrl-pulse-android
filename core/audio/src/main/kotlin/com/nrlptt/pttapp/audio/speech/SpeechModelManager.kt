package com.nrlptt.pttapp.audio.speech

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

sealed interface SpeechModelDownloadState {
    data object Missing : SpeechModelDownloadState
    data class Downloading(val progress: Float) : SpeechModelDownloadState
    data object Ready : SpeechModelDownloadState
    data class Error(val message: String) : SpeechModelDownloadState
}

class SpeechModelManager(context: Context, private val connect: (String) -> HttpURLConnection = ::defaultConnection) {
    private val installer = ModelPackageInstaller(File(context.filesDir, "speech-models"))
    fun isReady(language: SpeechLanguage) = installer.isReady(language)
    fun modelDirectory(language: SpeechLanguage): File = installer.modelDirectory(language)
    fun delete(language: SpeechLanguage) = installer.delete(language)

    suspend fun download(language: SpeechLanguage, onProgress: (SpeechModelDownloadState) -> Unit): File = withContext(Dispatchers.IO) {
        val model = SpeechModelCatalog.find(language)
        if (installer.isReady(language)) return@withContext installer.modelDirectory(language)
        var connection: HttpURLConnection? = null
        try {
            onProgress(SpeechModelDownloadState.Downloading(0f))
            connection = connect(model.downloadUrl).apply {
                connectTimeout = 30_000
                readTimeout = 120_000
                instanceFollowRedirects = true
                connect()
            }
            if (connection.responseCode !in 200..299) throw java.io.IOException("Model download failed: HTTP ${connection.responseCode}")
            if (connection.contentLengthLong > MAX_DOWNLOAD_BYTES) throw IllegalArgumentException("Model download is too large")
            installer.install(model, connection.inputStream, connection.contentLengthLong) { progress ->
                coroutineContext.ensureActive()
                onProgress(SpeechModelDownloadState.Downloading(progress))
            }.also { onProgress(SpeechModelDownloadState.Ready) }
        } catch (cancelled: CancellationException) {
            installer.delete(language)
            throw cancelled
        } catch (error: Throwable) {
            installer.delete(language)
            onProgress(SpeechModelDownloadState.Error(error.message ?: "Model download failed"))
            throw error
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        private const val MAX_DOWNLOAD_BYTES = 256L * 1024 * 1024
        private fun defaultConnection(url: String) = URL(url).openConnection() as HttpURLConnection
    }
}
