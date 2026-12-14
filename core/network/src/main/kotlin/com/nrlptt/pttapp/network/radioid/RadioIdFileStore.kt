package com.nrlptt.pttapp.network.radioid

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import org.json.JSONObject

data class RadioIdMetadata(
    val lastUpdated: Long,
    val etag: String? = null,
    val lastModified: String? = null,
)

data class RadioIdCachedSnapshot(
    val records: Map<Int, RadioIdRecord>,
    val metadata: RadioIdMetadata,
)

class RadioIdFileStore(
    private val metadataWriter: (ByteArray, File) -> Unit = ::atomicWrite,
    private val manifestWriter: (ByteArray, File) -> Unit = ::atomicWrite,
) {
    fun load(directory: File): RadioIdCachedSnapshot {
        runCatching {
            val generation = JSONObject(directory.resolve("current.json").readText()).getString("generation")
            require(runCatching { UUID.fromString(generation) }.isSuccess)
            return loadSnapshot(directory.resolve("snapshots/$generation"))
        }
        return loadSnapshot(directory)
    }

    fun save(csv: ByteArray, metadata: RadioIdMetadata, directory: File) {
        prepareDirectory(directory)
        val generation = UUID.randomUUID().toString()
        val snapshots = directory.resolve("snapshots")
        val snapshot = snapshots.resolve(generation)
        var committed = false
        try {
            snapshot.mkdirs()
            atomicWrite(csv, snapshot.resolve("user.csv"))
            metadataWriter(metadataJson(metadata).toByteArray(), snapshot.resolve("metadata.json"))
            manifestWriter(JSONObject().put("generation", generation).toString().toByteArray(), directory.resolve("current.json"))
            committed = true
        } finally {
            if (!committed) snapshot.deleteRecursively()
        }
        snapshots.listFiles()?.filter { it.name != generation }?.forEach(File::deleteRecursively)
        directory.resolve("user.csv").delete()
        directory.resolve("metadata.json").delete()
        removeTemporaryFiles(directory)
    }

    fun saveMetadata(metadata: RadioIdMetadata, directory: File) {
        val snapshot = runCatching {
            val generation = JSONObject(directory.resolve("current.json").readText()).getString("generation")
            directory.resolve("snapshots/$generation")
        }.getOrElse { directory }
        metadataWriter(metadataJson(metadata).toByteArray(), snapshot.resolve("metadata.json"))
    }

    private fun loadSnapshot(directory: File): RadioIdCachedSnapshot {
        val records = RadioIdCsvParser.parse(directory.resolve("user.csv").readBytes())
        val json = JSONObject(directory.resolve("metadata.json").readText())
        return RadioIdCachedSnapshot(
            records,
            RadioIdMetadata(
                lastUpdated = json.getLong("lastUpdated"),
                etag = if (json.isNull("etag")) null else json.optString("etag"),
                lastModified = if (json.isNull("lastModified")) null else json.optString("lastModified"),
            ),
        )
    }

    private fun metadataJson(metadata: RadioIdMetadata) = JSONObject()
        .put("lastUpdated", metadata.lastUpdated)
        .put("etag", metadata.etag ?: JSONObject.NULL)
        .put("lastModified", metadata.lastModified ?: JSONObject.NULL)
        .toString()

    private fun prepareDirectory(directory: File) {
        directory.mkdirs()
        removeTemporaryFiles(directory)
    }

    fun removeTemporaryFiles(directory: File) {
        directory.listFiles()?.filter { ".tmp-" in it.name }?.forEach(File::deleteRecursively)
    }

    companion object {
        private fun atomicWrite(data: ByteArray, target: File) {
            target.parentFile?.mkdirs()
            val temporary = File.createTempFile(".tmp-${target.name}", null, target.parentFile)
            try {
                temporary.writeBytes(data)
                try {
                    Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally { temporary.delete() }
        }
    }
}
