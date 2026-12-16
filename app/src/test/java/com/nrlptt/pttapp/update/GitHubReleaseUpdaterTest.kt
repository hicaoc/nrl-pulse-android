package com.nrlptt.pttapp.update

import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppStateReducer
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.AppUpdateState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseUpdaterTest {
    @Test fun versionComparatorHandlesSemanticVersionsAndPrereleases() {
        assertTrue(AppVersionComparator.isNewer("v3.3.33", "3.3.32"))
        assertTrue(AppVersionComparator.isNewer("3.3.10", "3.3.9"))
        assertTrue(AppVersionComparator.isNewer("3.4.0", "3.3.99"))
        assertTrue(AppVersionComparator.isNewer("4.0", "3.9.9"))
        assertTrue(AppVersionComparator.isNewer("3.3.33", "3.3.33-beta.1"))

        assertFalse(AppVersionComparator.isNewer("3.3.32", "3.3.32"))
        assertFalse(AppVersionComparator.isNewer("v3.3.32", "3.3.32"))
        assertFalse(AppVersionComparator.isNewer("3.3.31", "3.3.32"))
        assertFalse(AppVersionComparator.isNewer("3.3.32-rc.1", "3.3.32"))
    }

    @Test fun parseReleasePicksReleaseApkAndSha256Sums() {
        val json = JSONObject(
            """
            {
              "tag_name": "v3.3.33",
              "name": "NRL互联 (NRL Pulse) v3.3.33",
              "body": "## 更新内容\n- 新增自动检查更新功能",
              "published_at": "2026-12-16T04:20:00Z",
              "html_url": "https://github.com/hicaoc/nrl-pulse-android/releases/tag/v3.3.33",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "nrl-pulse-3.3.33.aab",
                  "size": 15000000,
                  "browser_download_url": "https://github.com/hicaoc/nrl-pulse-android/releases/download/v3.3.33/nrl-pulse-3.3.33.aab"
                },
                {
                  "name": "nrl-pulse-3.3.33.apk",
                  "size": 24117248,
                  "browser_download_url": "https://github.com/hicaoc/nrl-pulse-android/releases/download/v3.3.33/nrl-pulse-3.3.33.apk"
                },
                {
                  "name": "SHA256SUMS.txt",
                  "size": 180,
                  "browser_download_url": "https://github.com/hicaoc/nrl-pulse-android/releases/download/v3.3.33/SHA256SUMS.txt"
                }
              ]
            }
            """.trimIndent(),
        )

        val info = GitHubReleaseParser.parseRelease(json)
        assertNotNull(info)
        assertEquals("v3.3.33", info!!.tagName)
        assertEquals("3.3.33", info.versionName)
        assertEquals("2026-12-16", info.publishedAt)
        assertEquals("nrl-pulse-3.3.33.apk", info.apkName)
        assertEquals(
            "https://github.com/hicaoc/nrl-pulse-android/releases/download/v3.3.33/nrl-pulse-3.3.33.apk",
            info.apkDownloadUrl,
        )
        assertEquals("23.0 MB", info.formattedSize)
        assertEquals(
            "https://github.com/hicaoc/nrl-pulse-android/releases/download/v3.3.33/SHA256SUMS.txt",
            info.sha256SumsUrl,
        )
    }

    @Test fun parseReleaseSkipsDraftsAndPrereleases() {
        val draft = JSONObject("""{"tag_name":"v3.4.0","draft":true,"prerelease":false}""")
        val prerelease = JSONObject("""{"tag_name":"v3.4.0-beta.1","draft":false,"prerelease":true}""")
        assertNull(GitHubReleaseParser.parseRelease(draft))
        assertNull(GitHubReleaseParser.parseRelease(prerelease))
    }

    @Test fun parseRedirectLocationFallbackBuildsApkAndChecksumUrls() {
        val info = GitHubReleaseParser.parseRedirectLocation(
            "https://github.com/hicaoc/nrl-pulse-android/releases/tag/v3.3.34",
        )
        assertNotNull(info)
        assertEquals("3.3.34", info!!.versionName)
        assertEquals("nrl-pulse-3.3.34.apk", info.apkName)
        assertEquals(
            "https://github.com/hicaoc/nrl-pulse-android/releases/download/v3.3.34/nrl-pulse-3.3.34.apk",
            info.apkDownloadUrl,
        )
        assertEquals(
            "https://github.com/hicaoc/nrl-pulse-android/releases/download/v3.3.34/SHA256SUMS.txt",
            info.sha256SumsUrl,
        )
    }

    @Test fun parseExpectedSha256MatchesTargetAsset() {
        val checksums = """
            0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef  nrl-pulse-3.3.33.apk
            fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210 *nrl-pulse-3.3.33.aab
        """.trimIndent()
        assertEquals(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            GitHubReleaseParser.parseExpectedSha256(checksums, "nrl-pulse-3.3.33.apk"),
        )
        assertNull(GitHubReleaseParser.parseExpectedSha256(checksums, "other.apk"))
    }

    @Test fun reducerHandlesUpdateDialogAndSkipTransitions() {
        val release = ReleaseUpdateInfo(
            tagName = "v3.3.33",
            versionName = "3.3.33",
            title = "v3.3.33",
            releaseNotes = "notes",
            publishedAt = "2026-12-16",
            htmlUrl = "https://github.com/hicaoc/nrl-pulse-android/releases/tag/v3.3.33",
        )
        val initial = AppUiState(appUpdate = AppUpdateState(availableRelease = release, showDialog = true))

        val dismissed = AppStateReducer.reduce(initial, AppAction.DismissUpdateDialog)
        assertFalse(dismissed.appUpdate.showDialog)
        assertTrue(dismissed.appUpdate.hasUpdate)

        val reopened = AppStateReducer.reduce(dismissed, AppAction.OpenUpdateDialog)
        assertTrue(reopened.appUpdate.showDialog)

        val skipped = AppStateReducer.reduce(reopened, AppAction.SkipAvailableUpdate)
        assertFalse(skipped.appUpdate.showDialog)
        assertFalse(skipped.appUpdate.hasUpdate)

        val toggled = AppStateReducer.reduce(skipped, AppAction.SetAutoCheckUpdates(false))
        assertFalse(toggled.appUpdate.autoCheckEnabled)
    }
}
