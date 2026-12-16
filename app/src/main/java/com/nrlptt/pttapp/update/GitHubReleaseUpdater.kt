package com.nrlptt.pttapp.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class ReleaseUpdateInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val releaseNotes: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkName: String? = null,
    val apkDownloadUrl: String? = null,
    val apkSizeBytes: Long = 0L,
    val sha256SumsUrl: String? = null,
) {
    val displayTitle: String get() = title.ifBlank { "NRL互联 v$versionName" }
    val formattedSize: String
        get() = when {
            apkSizeBytes <= 0L -> ""
            apkSizeBytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", apkSizeBytes / (1024.0 * 1024.0))
            apkSizeBytes >= 1024L -> String.format(Locale.US, "%.0f KB", apkSizeBytes / 1024.0)
            else -> "$apkSizeBytes B"
        }
}

enum class InstallLaunchResult {
    LAUNCHED,
    NEEDS_UNKNOWN_SOURCES_PERMISSION,
    FILE_MISSING,
    FAILED,
}

object AppVersionComparator {
    fun normalize(raw: String): String = raw.trim().removePrefix("v").removePrefix("V")

    /**
     * Returns > 0 if [remote] is newer than [current], 0 if equal, < 0 if older.
     * Supports semantic versions such as "3.3.32", "v3.3.33", "3.4.0-beta.1".
     */
    fun compare(remote: String, current: String): Int {
        val (remoteCore, remotePre) = splitVersion(normalize(remote))
        val (currentCore, currentPre) = splitVersion(normalize(current))
        val maxLen = maxOf(remoteCore.size, currentCore.size)
        for (index in 0 until maxLen) {
            val r = remoteCore.getOrElse(index) { 0 }
            val c = currentCore.getOrElse(index) { 0 }
            if (r != c) return r.compareTo(c)
        }
        // Stable release is newer than a prerelease of the same base version.
        if (remotePre.isEmpty() && currentPre.isNotEmpty()) return 1
        if (remotePre.isNotEmpty() && currentPre.isEmpty()) return -1
        return remotePre.compareTo(currentPre)
    }

    fun isNewer(remote: String, current: String): Boolean = compare(remote, current) > 0

    private fun splitVersion(version: String): Pair<List<Int>, String> {
        val withoutBuild = version.substringBefore('+')
        val hyphen = withoutBuild.indexOf('-')
        val coreText = if (hyphen >= 0) withoutBuild.substring(0, hyphen) else withoutBuild
        val pre = if (hyphen >= 0) withoutBuild.substring(hyphen + 1) else ""
        val parts = coreText.split('.').map { segment ->
            segment.takeWhile(Char::isDigit).toIntOrNull() ?: 0
        }
        return parts to pre
    }
}

object GitHubReleaseParser {
    fun parseRelease(json: JSONObject, repoSlug: String = GitHubReleaseUpdater.DEFAULT_REPO): ReleaseUpdateInfo? {
        if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) return null
        val tag = json.optString("tag_name").trim()
        if (tag.isBlank()) return null
        val version = AppVersionComparator.normalize(tag)
        if (version.isBlank()) return null

        val assets = json.optJSONArray("assets") ?: JSONArray()
        var apkName: String? = null
        var apkUrl: String? = null
        var apkSize = 0L
        var bestApkScore = -1
        var sha256Url: String? = null

        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            val name = asset.optString("name").trim()
            val url = asset.optString("browser_download_url").trim()
            if (name.isBlank() || !url.startsWith("https://")) continue
            val lower = name.lowercase(Locale.US)
            if (lower == "sha256sums.txt" || lower.endsWith("sha256sums.txt")) {
                sha256Url = url
                continue
            }
            if (lower.endsWith(".apk")) {
                val score = when {
                    lower.startsWith("nrl-pulse-") && !lower.contains("debug") -> 3
                    !lower.contains("debug") -> 2
                    else -> 1
                }
                if (score > bestApkScore) {
                    bestApkScore = score
                    apkName = name
                    apkUrl = url
                    apkSize = asset.optLong("size", 0L).coerceAtLeast(0L)
                }
            }
        }

        val htmlUrl = json.optString("html_url").trim()
            .takeIf { it.startsWith("https://") }
            ?: "https://github.com/$repoSlug/releases/tag/$tag"
        val rawPublished = json.optString("published_at").trim()
        val publishedDate = rawPublished.substringBefore('T').takeIf { it.length == 10 }.orEmpty()

        return ReleaseUpdateInfo(
            tagName = tag,
            versionName = version,
            title = json.optString("name").trim().ifBlank { "NRL互联 $tag" },
            releaseNotes = json.optString("body").trim(),
            publishedAt = publishedDate,
            htmlUrl = htmlUrl,
            apkName = apkName,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = apkSize,
            sha256SumsUrl = sha256Url,
        )
    }

    fun parseRedirectLocation(location: String, repoSlug: String = GitHubReleaseUpdater.DEFAULT_REPO): ReleaseUpdateInfo? {
        val marker = "/releases/tag/"
        val idx = location.indexOf(marker)
        if (idx < 0) return null
        val tag = location.substring(idx + marker.length).substringBefore('?').substringBefore('#').trim()
        if (tag.isBlank()) return null
        val version = AppVersionComparator.normalize(tag)
        if (version.isBlank()) return null
        val apkName = "nrl-pulse-$version.apk"
        return ReleaseUpdateInfo(
            tagName = tag,
            versionName = version,
            title = "NRL互联 $tag",
            releaseNotes = "",
            publishedAt = "",
            htmlUrl = "https://github.com/$repoSlug/releases/tag/$tag",
            apkName = apkName,
            apkDownloadUrl = "https://github.com/$repoSlug/releases/download/$tag/$apkName",
            apkSizeBytes = 0L,
            sha256SumsUrl = "https://github.com/$repoSlug/releases/download/$tag/SHA256SUMS.txt",
        )
    }

    fun parseExpectedSha256(checksumsText: String, targetFileName: String): String? {
        val wanted = File(targetFileName).name
        for (line in checksumsText.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split(Regex("\\s+"), limit = 2)
            if (parts.size != 2) continue
            val hash = parts[0].lowercase(Locale.US)
            val file = File(parts[1].trim().removePrefix("*")).name
            if (hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' } && file == wanted) {
                return hash
            }
        }
        return null
    }
}

class GitHubReleaseUpdater(
    private val repoSlug: String = DEFAULT_REPO,
    private val apiUrl: String = "https://api.github.com/repos/$repoSlug/releases/latest",
    private val latestPageUrl: String = "https://github.com/$repoSlug/releases/latest",
    private val userAgent: String = "NRL-Pulse-Android",
) {
    suspend fun fetchLatestRelease(): ReleaseUpdateInfo? = withContext(Dispatchers.IO) {
        val connection = openGet(apiUrl, followRedirects = true).apply {
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        try {
            val code = connection.responseCode
            when {
                code == 200 -> {
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    GitHubReleaseParser.parseRelease(JSONObject(body), repoSlug)
                }
                code == 404 -> null
                code == 403 || code == 429 -> fetchViaLatestRedirect()
                    ?: throw IOException("GitHub API 请求频率受限，请稍后重试或点击浏览器查看")
                else -> throw IOException("检查更新失败 (HTTP $code)")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchViaLatestRedirect(): ReleaseUpdateInfo? {
        val connection = openGet(latestPageUrl, followRedirects = false)
        return try {
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location").orEmpty()
                GitHubReleaseParser.parseRedirectLocation(location, repoSlug)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: ReleaseUpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val downloadUrl = release.apkDownloadUrl?.takeIf { it.startsWith("https://") }
            ?: throw IOException("该版本未提供可直接下载的 APK 安装包，请使用浏览器前往 GitHub 下载")
        val rawName = release.apkName?.takeIf { it.isNotBlank() } ?: "nrl-pulse-${release.versionName}.apk"
        val safeName = File(rawName).name.ifBlank { "nrl-pulse-${release.versionName}.apk" }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean up older downloaded APKs to avoid wasting cache storage.
        updatesDir.listFiles()?.forEach { old ->
            if (old.name != safeName) old.delete()
        }

        val finalFile = File(updatesDir, safeName)
        val partFile = File(updatesDir, "$safeName.part")
        if (partFile.exists()) partFile.delete()

        val expectedSha256 = release.sha256SumsUrl?.let { url ->
            runCatching { fetchText(url) }.getOrNull()?.let { text ->
                GitHubReleaseParser.parseExpectedSha256(text, safeName)
            }
        }

        val connection = openHttpsFollowingRedirects(downloadUrl)
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("安装包下载失败 (HTTP $code)")
            }
            val contentLength = connection.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastReportedAt = 0L

            connection.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastReportedAt >= 100L || (contentLength > 0L && downloaded >= contentLength)) {
                            lastReportedAt = now
                            onProgress(downloaded, contentLength)
                        }
                    }
                    output.fd.sync()
                }
            }

            if (downloaded <= 0L) {
                partFile.delete()
                throw IOException("下载的安装包为空，请重试")
            }

            if (expectedSha256 != null) {
                val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                    partFile.delete()
                    throw IOException("安装包 SHA-256 校验失败，请重新下载或通过浏览器获取")
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            onProgress(downloaded, maxOf(downloaded, contentLength))
            finalFile
        } catch (error: Throwable) {
            partFile.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchText(url: String): String {
        val connection = openHttpsFollowingRedirects(url)
        return try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun openHttpsFollowingRedirects(initialUrl: String): HttpURLConnection {
        var current = initialUrl
        repeat(MAX_REDIRECTS) {
            val connection = openGet(current, followRedirects = false)
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location").orEmpty()
                connection.disconnect()
                if (location.isBlank()) throw IOException("下载地址重定向无效")
                val resolved = URL(URL(current), location).toString()
                if (!resolved.startsWith("https://")) {
                    throw IOException("已拒绝非 HTTPS 重定向下载")
                }
                current = resolved
            } else {
                return connection
            }
        }
        throw IOException("下载重定向次数过多")
    }

    private fun openGet(url: String, followRedirects: Boolean): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = followRedirects
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", userAgent)
        }

    companion object {
        const val DEFAULT_REPO = "hicaoc/nrl-pulse-android"
        const val DEFAULT_RELEASES_URL = "https://github.com/$DEFAULT_REPO/releases/latest"
        private const val MAX_REDIRECTS = 6
    }
}

object ApkInstaller {
    fun install(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.isFile || apkFile.length() <= 0L) return InstallLaunchResult.FILE_MISSING

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(settingsIntent)
                InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION
            }.getOrDefault(InstallLaunchResult.FAILED)
        }

        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.LAUNCHED
        }.getOrDefault(InstallLaunchResult.FAILED)
    }

    fun openUrl(context: Context, url: String): Boolean {
        val safeUrl = url.trim().takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
