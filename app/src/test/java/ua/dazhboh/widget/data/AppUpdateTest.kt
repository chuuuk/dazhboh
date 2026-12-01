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
import ua.dazhboh.widget.data.update.AppUpdateUiState
import ua.dazhboh.widget.data.update.GitHubReleaseInfo
import ua.dazhboh.widget.data.update.GitHubUpdateChecker
import ua.dazhboh.widget.data.update.UpdateButtonLabelKey
import ua.dazhboh.widget.data.update.UpdateButtonLabels
import ua.dazhboh.widget.data.update.UpdateButtonStyle
import ua.dazhboh.widget.data.update.UpdateCheckResult
import ua.dazhboh.widget.data.update.VersionComparator
import ua.dazhboh.widget.data.update.toButtonPresentation
import ua.dazhboh.widget.data.update.toButtonStyle
import java.io.File

class AppUpdateTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun versionComparator_detectsNewerVersionsProperly() {
        assertTrue(VersionComparator.isNewerVersion("v1.1.8", "1.1.7"))
        assertTrue(VersionComparator.isNewerVersion("1.2.0", "1.1.7"))
        assertTrue(VersionComparator.isNewerVersion("v1.10.0", "1.2.9"))
        assertTrue(VersionComparator.isNewerVersion("v2.0.0", "1.9.9"))
        assertTrue(VersionComparator.isNewerVersion("v1.2.0", "1.2.0-beta.1"))
        assertTrue(VersionComparator.isNewerVersion("v1.2.0-beta.2", "1.2.0-beta.1"))

        assertFalse(VersionComparator.isNewerVersion("v1.1.7", "1.1.7"))
        assertFalse(VersionComparator.isNewerVersion("1.1.6", "1.1.7"))
        assertFalse(VersionComparator.isNewerVersion("v1.1.7-rc.1", "1.1.7"))
        assertFalse(VersionComparator.isNewerVersion("invalid", "1.1.7"))
        assertFalse(VersionComparator.isNewerVersion("", "1.1.7"))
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
                releasesListUrl = server.url("/repos/chuuuk/dazhboh/releases?per_page=10").toString(),
                userAgent = "Dazhboh-Test"
            )

            val result = checker.checkForUpdate(currentVersionName = "1.1.7")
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
    fun checkForUpdate_fallsBackToReleasesListWhenLatestReturns404() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val apkUrl = server.url("/downloads/dazhboh-1.2.1.apk").toString()
            val listPayload = """
                [
                  {
                    "tag_name": "v1.3.0-draft",
                    "name": "Draft",
                    "draft": true,
                    "prerelease": false,
                    "assets": []
                  },
                  {
                    "tag_name": "v1.2.1",
                    "name": "Дажбог v1.2.1",
                    "draft": false,
                    "prerelease": false,
                    "html_url": "https://github.com/chuuuk/dazhboh/releases/tag/v1.2.1",
                    "body": "Fallback release notes",
                    "assets": [
                      {
                        "name": "dazhboh-1.2.1.apk",
                        "size": 2048,
                        "content_type": "application/vnd.android.package-archive",
                        "browser_download_url": "$apkUrl"
                      }
                    ]
                  }
                ]
            """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message": "Not Found"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody(listPayload))

            val checker = GitHubUpdateChecker(
                baseClient = OkHttpClient(),
                latestReleaseUrl = server.url("/repos/chuuuk/dazhboh/releases/latest").toString(),
                releasesListUrl = server.url("/repos/chuuuk/dazhboh/releases?per_page=10").toString(),
                userAgent = "Dazhboh-Test"
            )

            val result = checker.checkForUpdate(currentVersionName = "1.1.7")
            assertTrue(result is UpdateCheckResult.UpdateAvailable)
            val release = (result as UpdateCheckResult.UpdateAvailable).release
            assertEquals("v1.2.1", release.tagName)
            assertEquals("1.2.1", release.versionName)
            assertEquals(apkUrl, release.apkDownloadUrl)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun checkForUpdate_returnsUpToDateOnSameVersionOrEmptyReleases() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"tag_name": "v1.1.7", "name": "v1.1.7", "assets": []}"""
                )
            )
            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message": "Not Found"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))

            val checker = GitHubUpdateChecker(
                baseClient = OkHttpClient(),
                latestReleaseUrl = server.url("/releases/latest").toString(),
                releasesListUrl = server.url("/releases?per_page=10").toString(),
                userAgent = "Dazhboh-Test"
            )

            val sameResult = checker.checkForUpdate(currentVersionName = "1.1.7")
            assertTrue(sameResult is UpdateCheckResult.UpToDate)

            val emptyResult = checker.checkForUpdate(currentVersionName = "1.1.7")
            assertTrue(emptyResult is UpdateCheckResult.UpToDate)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun buttonStyleAndLabelMapping_mapsNoUpdateToLatestAndAvailableToSyncOrange() {
        val sampleRelease = GitHubReleaseInfo(
            tagName = "v1.1.9",
            versionName = "1.1.9",
            releaseName = "Дажбог v1.1.9",
            releaseNotes = "Notes",
            htmlUrl = "https://github.com/chuuuk/dazhboh/releases/tag/v1.1.9",
            apkAssetName = "dazhboh-1.1.9.apk",
            apkDownloadUrl = "https://example.com/dazhboh-1.1.9.apk",
            apkSizeBytes = 6_000_000L
        )
        val dummyFile = File("dazhboh-1.1.9.apk")

        // NO_UPDATE states -> transparent outlined pill with green check vector + emoji-free label
        assertEquals(UpdateButtonStyle.NO_UPDATE, AppUpdateUiState.Idle.toButtonStyle())
        assertEquals(UpdateButtonStyle.NO_UPDATE, AppUpdateUiState.Checking.toButtonStyle())
        assertEquals(UpdateButtonStyle.NO_UPDATE, AppUpdateUiState.UpToDate("1.1.9").toButtonStyle())
        assertEquals(UpdateButtonStyle.NO_UPDATE, AppUpdateUiState.Error("Offline").toButtonStyle())

        val upToDatePres = AppUpdateUiState.UpToDate("1.1.9").toButtonPresentation()
        assertEquals(UpdateButtonStyle.NO_UPDATE, upToDatePres.style)
        assertEquals(UpdateButtonLabelKey.LATEST_VERSION, upToDatePres.labelKey)
        assertFalse(upToDatePres.showSyncIcon)
        assertTrue(upToDatePres.showCheckIcon)
        assertEquals(
            "Остання версія додатку",
            UpdateButtonLabels.resolveStaticLabel(upToDatePres.labelKey, isEnglish = false)
        )
        assertEquals(
            "Latest app version",
            UpdateButtonLabels.resolveStaticLabel(upToDatePres.labelKey, isEnglish = true)
        )

        val idlePres = AppUpdateUiState.Idle.toButtonPresentation()
        assertEquals(UpdateButtonStyle.NO_UPDATE, idlePres.style)
        assertEquals(UpdateButtonLabelKey.LATEST_VERSION, idlePres.labelKey)
        assertFalse(idlePres.showSyncIcon)
        assertTrue(idlePres.showCheckIcon)

        // UPDATE_AVAILABLE states -> solid orange pill with "Доступне оновлення додатку" + sync icon
        val availablePres = AppUpdateUiState.Available(sampleRelease).toButtonPresentation()
        assertEquals(UpdateButtonStyle.UPDATE_AVAILABLE, availablePres.style)
        assertEquals(UpdateButtonLabelKey.UPDATE_AVAILABLE, availablePres.labelKey)
        assertTrue(availablePres.showSyncIcon)
        assertFalse(availablePres.showCheckIcon)
        assertEquals(
            "Доступне оновлення додатку",
            UpdateButtonLabels.resolveStaticLabel(availablePres.labelKey, isEnglish = false)
        )
        assertEquals(
            "App update available",
            UpdateButtonLabels.resolveStaticLabel(availablePres.labelKey, isEnglish = true)
        )

        assertEquals(
            UpdateButtonStyle.UPDATE_AVAILABLE,
            AppUpdateUiState.Downloading(sampleRelease, 512L, 1024L).toButtonStyle()
        )
        assertEquals(
            UpdateButtonStyle.UPDATE_AVAILABLE,
            AppUpdateUiState.ReadyToInstall(sampleRelease, dummyFile).toButtonStyle()
        )
        assertEquals(
            UpdateButtonStyle.UPDATE_AVAILABLE,
            AppUpdateUiState.NeedsInstallPermission(sampleRelease, dummyFile).toButtonStyle()
        )
        assertEquals(
            UpdateButtonStyle.UPDATE_AVAILABLE,
            AppUpdateUiState.Error("Download failed", sampleRelease).toButtonStyle()
        )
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
            val staleFile = File(
                File(cacheDir, GitHubUpdateChecker.UPDATES_CACHE_SUBDIR).apply { mkdirs() },
                "dazhboh-1.1.5.apk"
            )
            staleFile.writeText("old-apk")
            assertTrue(staleFile.exists())

            val checker = GitHubUpdateChecker(
                baseClient = OkHttpClient(),
                latestReleaseUrl = server.url("/releases/latest").toString(),
                releasesListUrl = server.url("/releases?per_page=10").toString(),
                userAgent = "Dazhboh-Test"
            )

            val release = GitHubReleaseInfo(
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
