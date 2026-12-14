package com.nrlptt.pttapp.audio.speech

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

class ModelPackageInstaller(private val root: File) {
    fun modelDirectory(language: SpeechLanguage): File = File(root, language.id)
    fun isReady(language: SpeechLanguage): Boolean = modelDirectory(language).resolve(MARKER).isFile
    fun delete(language: SpeechLanguage) { modelDirectory(language).deleteRecursively() }

    @Synchronized
    fun install(model: SpeechModel, source: InputStream, contentLength: Long, onProgress: (Float) -> Unit): File {
        val destination = modelDirectory(model.language)
        val staging = File(root, ".${model.language.id}.download-${UUID.randomUUID()}")
        check(!staging.exists())
        root.mkdirs()
        staging.mkdirs()
        var downloaded = 0L
        var expanded = 0L
        try {
            source.use { input ->
                val counting = object : InputStream() {
                    override fun read(): Int = input.read().also { if (it >= 0) downloaded++ }
                    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                        val count = input.read(bytes, offset, length)
                        if (count > 0) downloaded += count
                        return count
                    }
                    override fun close() = input.close()
                }
                ZipInputStream(counting.buffered()).use { zip ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val target = File(staging, entry.name)
                        val prefix = staging.canonicalPath + File.separator
                        require(target.canonicalPath.startsWith(prefix)) { "Invalid model archive path" }
                        if (entry.isDirectory) {
                            target.mkdirs()
                        } else {
                            target.parentFile?.mkdirs()
                            FileOutputStream(target).use { output ->
                                while (true) {
                                    val count = zip.read(buffer)
                                    if (count < 0) break
                                    expanded += count
                                    if (expanded > MAX_EXPANDED_BYTES) throw IllegalArgumentException("Model archive is too large")
                                    output.write(buffer, 0, count)
                                    if (contentLength > 0) onProgress((downloaded.toFloat() / contentLength).coerceIn(0f, 0.99f))
                                }
                            }
                        }
                        zip.closeEntry()
                    }
                }
            }
            if (downloaded == 0L || staging.listFiles().isNullOrEmpty()) throw IllegalArgumentException("Empty speech model archive")
            destination.deleteRecursively()
            val files = staging.listFiles().orEmpty()
            if (files.size == 1 && files[0].isDirectory) {
                if (!files[0].renameTo(destination)) throw java.io.IOException("Could not move model into place")
                staging.deleteRecursively()
            } else if (!staging.renameTo(destination)) throw java.io.IOException("Could not move model into place")
            File(destination, MARKER).writeText(model.version)
            onProgress(1f)
            return destination
        } catch (error: Throwable) {
            staging.deleteRecursively()
            destination.deleteRecursively()
            throw error
        }
    }

    private companion object {
        const val MARKER = ".complete"
        const val MAX_EXPANDED_BYTES = 512L * 1024 * 1024
    }
}
