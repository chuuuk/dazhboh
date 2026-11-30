package ua.dazhboh.widget.data

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ua.dazhboh.widget.data.update.GitHubUpdateChecker
import ua.dazhboh.widget.data.update.UpdateCheckResult
import ua.dazhboh.widget.data.update.VersionComparator
import java.io.File

class AppUpdateTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun versionComparator_detectsNewerVersionsProperly() {
        assertTrue(VersionComparator.isNewerVersion("v1.1.7", "1.1.6"))
        assertTrue(VersionComparator.isNewerVersion("1.2.0", "1.1.6"))
        assertTrue(VersionComparator.isNewerVersion("v1.10.0", "1.2.9"))
        assertTrue(VersionComparator.isNewerVersion("v2.0.0", "1.9.9"))
        assertTrue(VersionComparator.isNewerVersion("v1.2.0", "1.2.0-beta.1"))
        assertTrue(VersionComparator.isNewerVersion("v1.2.0-beta.2", "1.2.0-beta.1"))

        assertFalse(VersionComparator.isNewerVersion("v1.1.6", "1.1.6"))
        assertFalse(VersionComparator.isNewerVersion("1.1.5", "1.1.6"))
        assertFalse(VersionComparator.isNewerVersion("v1.1.6-rc.1", "1.1.6"))
        assertFalse(VersionComparator.isNewerVersion("invalid", "1.1.6"))
        assertFalse(VersionComparator.isNewerVersion("", "1.1.6"))
    }

    @Test
    fun checkForUpdate_returnsUpdateAvailableWithApkAsset() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val apkUrl = server.url("/downloads/dazhboh-1.2.0.apk").toString()
            val payload = """
                {
                  "tag_name": "v1.2.0",
                  "name": "Дажбог v1.2.0",
                  "draft": false,
                  "prerelease": false,
                  "html_url": "https://github.com/chuuuk/dazhboh/releases/tag/v1.2.0",
                  "body": "### Що нового\n- Автоматичне оновлення в додатку",
                  "assets": [
                    {
                      "name": "checksums.txt",
                      "size": 128,
                      "content_type": "text/plain",
                      "browser_download_url": "https://example.com/checksums.txt"
                    },
                    {
                      "name": "dazhboh-1.2.0.apk",
                      "size": 1024,
                      "content_type": "application/vnd.android.package-archive",
                      "browser_download_url": "$apkUrl"
                    }
                  ]
                }
            """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody(payload))

            val checker = GitHubUpdateChecker(
                baseClient = OkHttpClient(),
                latestReleaseUrl = server.url("/repos/chuuuk/dazhboh/releases/latest").toString(),
                userAgent = "Dazhboh-Test"
            )

            val result = checker.checkForUpdate(currentVersionName = "1.1.6")
            assertTrue(result is UpdateCheckResult.UpdateAvailable)
            val release = (result as UpdateCheckResult.UpdateAvailable).release
            assertEquals("v1.2.0", release.tagName)
            assertEquals("1.2.0", release.versionName)
            assertEquals("dazhboh-1.2.0.apk", release.apkAssetName)
            assertEquals(apkUrl, release.apkDownloadUrl)
            assertEquals(1024L, release.apkSizeBytes)
            assertTrue(release.hasApkAsset)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun checkForUpdate_returnsUpToDateOnSameVersionOr404() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"tag_name": "v1.1.6", "name": "v1.1.6", "assets": []}"""
                )
            )
            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message": "Not Found"}"""))

            val checker = GitHubUpdateChecker(
                baseClient = OkHttpClient(),
                latestReleaseUrl = server.url("/releases/latest").toString(),
                userAgent = "Dazhboh-Test"
            )

            val sameResult = checker.checkForUpdate(currentVersionName = "1.1.6")
            assertTrue(sameResult is UpdateCheckResult.UpToDate)

            val notFoundResult = checker.checkForUpdate(currentVersionName = "1.1.6")
            assertTrue(notFoundResult is UpdateCheckResult.UpToDate)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun downloadApk_savesFileIntoCacheUpdatesDirAndCleansOldApks() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val fakeApkBytes = ByteArray(2048) { (it % 251).toByte() }
            val apkUrl = server.url("/dazhboh-1.2.0.apk").toString()
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(Buffer().write(fakeApkBytes))
                    .addHeader("Content-Length", fakeApkBytes.size)
            )

            val cacheDir = tempFolder.newFolder("cache")
            val staleFile = File(File(cacheDir, GitHubUpdateChecker.UPDATES_CACHE_SUBDIR).apply { mkdirs() }, "dazhboh-1.1.5.apk")
            staleFile.writeText("old-apk")
            assertTrue(staleFile.exists())

            val checker = GitHubUpdateChecker(
                baseClient = OkHttpClient(),
                latestReleaseUrl = server.url("/releases/latest").toString(),
                userAgent = "Dazhboh-Test"
            )

            val release = ua.dazhboh.widget.data.update.GitHubReleaseInfo(
                tagName = "v1.2.0",
                versionName = "1.2.0",
                releaseName = "Дажбог v1.2.0",
                releaseNotes = "",
                htmlUrl = "https://github.com/chuuuk/dazhboh/releases/tag/v1.2.0",
                apkAssetName = "dazhboh-1.2.0.apk",
                apkDownloadUrl = apkUrl,
                apkSizeBytes = fakeApkBytes.size.toLong()
            )

            var lastDownloaded = 0L
            val downloadResult = checker.downloadApk(release, cacheDir) { downloaded, _ ->
                lastDownloaded = downloaded
            }

            assertTrue(downloadResult.isSuccess)
            val savedFile = downloadResult.getOrThrow()
            assertTrue(savedFile.isFile)
            assertEquals("dazhboh-1.2.0.apk", savedFile.name)
            assertEquals(fakeApkBytes.size.toLong(), savedFile.length())
            assertEquals(fakeApkBytes.size.toLong(), lastDownloaded)
            assertFalse("Stale cached APK should be deleted", staleFile.exists())
        } finally {
            server.shutdown()
        }
    }
}
