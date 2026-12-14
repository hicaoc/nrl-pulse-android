package com.nrlptt.pttapp.network.radioid

import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request

interface RadioIdSourceStore {
    fun load(): String?
    fun save(value: String)
    fun clear()
}

class InMemoryRadioIdSourceStore : RadioIdSourceStore {
    private var value: String? = null
    @Synchronized override fun load() = value
    @Synchronized override fun save(value: String) { this.value = value }
    @Synchronized override fun clear() { value = null }
}

data class RadioIdDatabaseStatus(
    val lastUpdated: Long? = null,
    val isUpdating: Boolean = false,
    val lastError: String? = null,
    val recordCount: Int = 0,
)

class RadioIdDatabase(
    private val directory: File,
    private val client: OkHttpClient = OkHttpClient(),
    sourceUrl: String = DEFAULT_SOURCE_URL,
    private val sourceStore: RadioIdSourceStore = InMemoryRadioIdSourceStore(),
    private val now: () -> Long = System::currentTimeMillis,
    private val maximumBytes: Int = 64 * 1024 * 1024,
    private val staleAfterMs: Long = 7 * 24 * 60 * 60 * 1000,
    private val fileStore: RadioIdFileStore = RadioIdFileStore(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : AutoCloseable {
    private val index = RadioIdIndex()
    private val operationMutex = Mutex()
    private val cacheMutex = Mutex()
    private val updateLock = Any()
    private var updateJob: Job? = null
    @Volatile private var cacheRestored = false
    @Volatile private var currentSourceUrl = validSourceUrl(sourceStore.load()) ?: sourceUrl
    @Volatile private var etag: String? = null
    @Volatile private var lastModified: String? = null
    private val mutableStatus = MutableStateFlow(RadioIdDatabaseStatus())
    val status = mutableStatus.asStateFlow()
    val lastUpdated: Long? get() = status.value.lastUpdated
    val isUpdating: Boolean get() = status.value.isUpdating
    val lastError: String? get() = status.value.lastError
    val recordCount: Int get() = status.value.recordCount
    val sourceURLString: String get() = currentSourceUrl

    fun record(id: Int): RadioIdRecord? = index.record(id)

    fun setSourceURL(text: String) {
        val valid = validSourceUrl(text) ?: throw IllegalArgumentException("RadioID 下载地址无效，请输入完整的 HTTP 或 HTTPS 地址")
        currentSourceUrl = valid
        sourceStore.save(valid)
        etag = null
        lastModified = null
    }

    fun resetSourceURL() {
        currentSourceUrl = DEFAULT_SOURCE_URL
        sourceStore.clear()
        etag = null
        lastModified = null
    }

    suspend fun updateIfStale() {
        restoreCacheIfNeeded()
        val updated = lastUpdated
        if (updated != null && now() - updated < staleAfterMs) return
        updateNow()
    }

    suspend fun updateNow() {
        val job = synchronized(updateLock) {
            updateJob?.takeIf(Job::isActive) ?: scope.launch {
                operationMutex.withLock {
                    mutableStatus.value = status.value.copy(isUpdating = true)
                    try {
                        restoreCacheIfNeeded()
                        val installed = downloadAndInstall()
                        index.replace(installed.records)
                        etag = installed.metadata.etag
                        lastModified = installed.metadata.lastModified
                        mutableStatus.value = RadioIdDatabaseStatus(
                            lastUpdated = installed.metadata.lastUpdated,
                            isUpdating = false,
                            lastError = null,
                            recordCount = installed.records.size,
                        )
                    } catch (error: Throwable) {
                        mutableStatus.value = status.value.copy(isUpdating = false, lastError = error.message ?: error.javaClass.simpleName)
                    }
                }
            }.also { updateJob = it }
        }
        job.join()
        synchronized(updateLock) { if (updateJob === job && !job.isActive) updateJob = null }
    }

    suspend fun importCsv(source: File) {
        updateJob?.join()
        operationMutex.withLock {
            mutableStatus.value = status.value.copy(isUpdating = true)
            try {
                restoreCacheIfNeeded()
                require(source.length() <= maximumBytes) { "RadioID 数据库超过大小限制（$maximumBytes 字节）" }
                require(source.length() > 0) { "RadioID 数据库为空" }
                importBytes(source.readBytes())
            } catch (error: Throwable) {
                mutableStatus.value = status.value.copy(isUpdating = false, lastError = error.message ?: error.javaClass.simpleName)
            }
        }
    }

    suspend fun importCsv(data: ByteArray) {
        updateJob?.join()
        operationMutex.withLock {
            mutableStatus.value = status.value.copy(isUpdating = true)
            try {
                restoreCacheIfNeeded()
                importBytes(data)
            } catch (error: Throwable) {
                mutableStatus.value = status.value.copy(isUpdating = false, lastError = error.message ?: error.javaClass.simpleName)
            }
        }
    }

    private fun importBytes(data: ByteArray) {
        require(data.size <= maximumBytes) { "RadioID 数据库超过大小限制（$maximumBytes 字节）" }
        require(data.isNotEmpty()) { "RadioID 数据库为空" }
        val records = RadioIdCsvParser.parse(data)
        val metadata = RadioIdMetadata(now())
        fileStore.save(data, metadata, directory)
        index.replace(records)
        etag = null
        lastModified = null
        mutableStatus.value = RadioIdDatabaseStatus(metadata.lastUpdated, false, null, records.size)
    }

    private suspend fun restoreCacheIfNeeded() {
        if (cacheRestored) return
        cacheMutex.withLock {
            if (cacheRestored) return
            cacheRestored = true
            val cached = runCatching { fileStore.load(directory) }.getOrNull() ?: return
            index.replace(cached.records)
            etag = cached.metadata.etag
            lastModified = cached.metadata.lastModified
            mutableStatus.value = status.value.copy(
                lastUpdated = cached.metadata.lastUpdated,
                recordCount = cached.records.size,
            )
        }
    }

    private fun downloadAndInstall(): RadioIdCachedSnapshot {
        directory.mkdirs()
        fileStore.removeTemporaryFiles(directory)
        val request = Request.Builder().url(currentSourceUrl)
            .cacheControl(CacheControl.Builder().noCache().build())
            .apply {
                etag?.let { header("If-None-Match", it) }
                lastModified?.let { header("If-Modified-Since", it) }
            }.build()
        client.newCall(request).execute().use { response ->
            if (response.code !in listOf(200, 304)) throw IllegalStateException("RadioID 下载失败（HTTP ${response.code}）")
            val body = response.body ?: throw IllegalStateException("RadioID 服务器响应无效")
            if (body.contentLength() > maximumBytes) throw IllegalArgumentException("RadioID 数据库超过大小限制（$maximumBytes 字节）")
            val updated = now()
            if (response.code == 304) {
                require(recordCount > 0) { "服务器未返回新数据，且本地没有可用 RadioID 数据库" }
                val metadata = RadioIdMetadata(
                    updated,
                    response.header("ETag") ?: etag,
                    response.header("Last-Modified") ?: lastModified,
                )
                fileStore.saveMetadata(metadata, directory)
                return RadioIdCachedSnapshot(index.all(), metadata)
            }
            val data = body.byteStream().readLimited(maximumBytes)
            require(data.size <= maximumBytes) { "RadioID 数据库超过大小限制（$maximumBytes 字节）" }
            require(data.isNotEmpty()) { "RadioID 数据库为空" }
            val records = RadioIdCsvParser.parse(data)
            val metadata = RadioIdMetadata(updated, response.header("ETag"), response.header("Last-Modified"))
            fileStore.save(data, metadata, directory)
            return RadioIdCachedSnapshot(records, metadata)
        }
    }

    override fun close() { scope.cancel() }

    companion object {
        const val DEFAULT_SOURCE_URL = "https://radioid.net/static/user.csv"
        private fun validSourceUrl(text: String?): String? {
            val normalized = text?.trim()?.takeIf(String::isNotEmpty) ?: return null
            val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
            if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrBlank()) return null
            return normalized
        }
    }
}

private fun java.io.InputStream.readLimited(maximumBytes: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(32 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        if (output.size() + count > maximumBytes) {
            output.write(buffer, 0, maximumBytes - output.size())
            break
        }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
