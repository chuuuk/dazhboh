package ua.dazhboh.widget.data.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import ua.dazhboh.widget.BuildConfig
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogStore
import ua.dazhboh.widget.data.network.NetworkDataSource
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Checks for new app releases via the GitHub Releases API and downloads release APKs
 * into the app's cache directory (`cacheDir/updates/`).
 */
class GitHubUpdateChecker(
    baseClient: OkHttpClient = NetworkDataSource.sharedHttpClient,
    private val latestReleaseUrl: String = DEFAULT_LATEST_RELEASE_URL,
    private val releasesListUrl: String? = DEFAULT_RELEASES_LIST_URL,
    private val userAgent: String = "Dazhboh-Android/${BuildConfig.VERSION_NAME}"
) {
    private val apiClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    private val downloadClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.MINUTES)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun checkForUpdate(
        currentVersionName: String = BuildConfig.VERSION_NAME
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val latestRequest = buildApiRequest(latestReleaseUrl)
            var fallbackError: String? = null

            apiClient.newCall(latestRequest).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    val release = parseLatestReleaseJson(body)
                    if (release != null) {
                        return@withContext evaluateRelease(release, currentVersionName)
                    }
                    fallbackError = "Invalid GitHub release payload"
                } else if (response.code == 404) {
                    DiagnosticLogStore.info("UPDATE", "/releases/latest returned 404; trying releases list fallback")
                } else {
                    fallbackError = "HTTP ${response.code}"
                    DiagnosticLogStore.warn("UPDATE", "/releases/latest failed: $fallbackError; trying releases list fallback")
                }
            }

            // Fallback to /releases list endpoint if /releases/latest returned 404 or failed
            val listUrl = releasesListUrl
            if (!listUrl.isNullOrBlank()) {
                val listRequest = buildApiRequest(listUrl)
                apiClient.newCall(listRequest).execute().use { listResp ->
                    if (listResp.isSuccessful) {
                        val listBody = listResp.body?.string().orEmpty()
                        val release = parseReleasesListJson(listBody)
                        if (release != null) {
                            return@withContext evaluateRelease(release, currentVersionName)
                        }
                        DiagnosticLogStore.info("UPDATE", "No published GitHub releases found in releases list")
                        return@withContext UpdateCheckResult.UpToDate(
                            currentVersion = currentVersionName,
                            latestVersion = null
                        )
                    } else if (listResp.code == 404 && fallbackError == null) {
                        DiagnosticLogStore.info("UPDATE", "No published GitHub releases yet (HTTP 404)")
                        return@withContext UpdateCheckResult.UpToDate(
                            currentVersion = currentVersionName,
                            latestVersion = null
                        )
                    } else if (fallbackError == null) {
                        fallbackError = "HTTP ${listResp.code}"
                    }
                }
            } else if (fallbackError == null) {
                return@withContext UpdateCheckResult.UpToDate(
                    currentVersion = currentVersionName,
                    latestVersion = null
                )
            }

            val finalErr = fallbackError ?: "Unknown update error"
            DiagnosticLogStore.warn("UPDATE", "Release check failed: $finalErr")
            UpdateCheckResult.Error(finalErr)
        } catch (e: Exception) {
            val msg = e.message ?: e::class.java.simpleName
            DiagnosticLogStore.warn("UPDATE", "Release check exception: $msg")
            UpdateCheckResult.Error(msg)
        }
    }

    private fun buildApiRequest(url: String): Request = Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", userAgent)
        .header("Cache-Control", "no-cache")
        .build()

    private fun evaluateRelease(
        release: GitHubReleaseInfo,
        currentVersionName: String
    ): UpdateCheckResult {
        val newer = VersionComparator.isNewerVersion(
            latestTag = release.tagName,
            currentVersion = currentVersionName
        )

        return if (newer) {
            DiagnosticLogStore.info(
                "UPDATE",
                "New version available: ${release.tagName} (current=$currentVersionName, apk=${release.apkAssetName ?: "none"})"
            )
            UpdateCheckResult.UpdateAvailable(release)
        } else {
            DiagnosticLogStore.info(
                "UPDATE",
                "App is up to date (current=$currentVersionName, latest=${release.tagName})"
            )
            UpdateCheckResult.UpToDate(
                currentVersion = currentVersionName,
                latestVersion = release.versionName
            )
        }
    }

    /**
     * Downloads the release `.apk` asset into `[cacheDir]/updates/` and returns the downloaded [File].
     */
    suspend fun downloadApk(
        release: GitHubReleaseInfo,
        cacheDir: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        val downloadUrl = release.apkDownloadUrl
            ?: return@withContext Result.failure(IllegalStateException("Release has no downloadable APK asset"))

        val updatesDir = File(cacheDir, UPDATES_CACHE_SUBDIR).apply { mkdirs() }
        val safeFileName = sanitizeFileName(
            release.apkAssetName ?: "dazhboh-${release.versionName}.apk"
        )
        val targetFile = File(updatesDir, safeFileName)
        val tempFile = File(updatesDir, "$safeFileName.part")

        try {
            // Clean up outdated cached APKs & stale partial downloads
            updatesDir.listFiles()?.forEach { existing ->
                if (existing.name != safeFileName) {
                    runCatching { existing.delete() }
                }
            }

            // Reuse already-downloaded file if size matches expected asset size
            if (targetFile.isFile && release.apkSizeBytes > 0L && targetFile.length() == release.apkSizeBytes) {
                onProgress(release.apkSizeBytes, release.apkSizeBytes)
                DiagnosticLogStore.info("UPDATE", "Reusing cached APK: ${targetFile.name}")
                return@withContext Result.success(targetFile)
            }

            if (tempFile.exists()) {
                tempFile.delete()
            }

            val request = Request.Builder()
                .url(downloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", userAgent)
                .build()

            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}")
                }
                val body = response.body ?: throw IOException("Empty APK response body")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes

                var downloaded = 0L
                var lastReported = 0L
                val buffer = ByteArray(16 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (downloaded - lastReported >= PROGRESS_NOTIFY_STEP_BYTES || downloaded == totalBytes) {
                                lastReported = downloaded
                                onProgress(downloaded, totalBytes)
                            }
                        }
                        output.fd.sync()
                    }
                }

                if (downloaded == 0L) {
                    throw IOException("Downloaded APK is empty")
                }

                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                onProgress(downloaded, if (totalBytes > 0L) totalBytes else downloaded)
                DiagnosticLogStore.info("UPDATE", "Downloaded APK ${targetFile.name} ($downloaded bytes)")
                Result.success(targetFile)
            }
        } catch (e: Exception) {
            runCatching { tempFile.delete() }
            DiagnosticLogStore.error("UPDATE", "APK download failed: ${e.message}")
            Result.failure(e)
        }
    }

    companion object {
        const val REPOSITORY_OWNER = "chuuuk"
        const val REPOSITORY_NAME = "dazhboh"
        const val RELEASES_PAGE_URL = "https://github.com/$REPOSITORY_OWNER/$REPOSITORY_NAME/releases"
        const val DEFAULT_LATEST_RELEASE_URL =
            "https://api.github.com/repos/$REPOSITORY_OWNER/$REPOSITORY_NAME/releases/latest"
        const val DEFAULT_RELEASES_LIST_URL =
            "https://api.github.com/repos/$REPOSITORY_OWNER/$REPOSITORY_NAME/releases?per_page=10"
        const val UPDATES_CACHE_SUBDIR = "updates"
        private const val PROGRESS_NOTIFY_STEP_BYTES = 64L * 1024L

        private val json = Json { ignoreUnknownKeys = true }

        internal fun parseLatestReleaseJson(rawJson: String): GitHubReleaseInfo? {
            return runCatching {
                parseReleaseObject(json.parseToJsonElement(rawJson).jsonObject)
            }.getOrNull()
        }

        internal fun parseReleasesListJson(rawJson: String): GitHubReleaseInfo? {
            return runCatching {
                val arr = json.parseToJsonElement(rawJson).jsonArray
                val candidates = arr.mapNotNull { el ->
                    val obj = el.jsonObject
                    val isPre = obj["prerelease"]?.jsonPrimitive?.booleanOrNull == true
                    val info = parseReleaseObject(obj) ?: return@mapNotNull null
                    info to isPre
                }
                // Prefer latest stable release with APK, then latest stable, then any non-draft release
                candidates.firstOrNull { (info, pre) -> !pre && info.hasApkAsset }?.first
                    ?: candidates.firstOrNull { (_, pre) -> !pre }?.first
                    ?: candidates.firstOrNull()?.first
            }.getOrNull()
        }

        private fun parseReleaseObject(root: kotlinx.serialization.json.JsonObject): GitHubReleaseInfo? {
            if (root["draft"]?.jsonPrimitive?.booleanOrNull == true) {
                return null
            }
            val tagName = root["tag_name"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (tagName.isBlank()) return null

            val versionName = VersionComparator.normalizeVersion(tagName)
            val releaseName = root["name"]?.jsonPrimitive?.content?.trim()
                .orEmpty()
                .ifBlank { tagName }
            val releaseNotes = root["body"]?.jsonPrimitive?.content?.trim().orEmpty()
            val htmlUrl = root["html_url"]?.jsonPrimitive?.content?.trim()
                .orEmpty()
                .ifBlank { "$RELEASES_PAGE_URL/tag/$tagName" }

            val assets = root["assets"]?.jsonArray.orEmpty()
            var apkName: String? = null
            var apkUrl: String? = null
            var apkSize = 0L

            for (assetEl in assets) {
                val asset = assetEl.jsonObject
                val name = asset["name"]?.jsonPrimitive?.content?.trim().orEmpty()
                val url = asset["browser_download_url"]?.jsonPrimitive?.content?.trim().orEmpty()
                val contentType = asset["content_type"]?.jsonPrimitive?.content?.trim().orEmpty()
                val isApk = name.endsWith(".apk", ignoreCase = true) ||
                    contentType.equals("application/vnd.android.package-archive", ignoreCase = true)

                if (isApk && url.isNotBlank()) {
                    apkName = name.ifBlank { "dazhboh-$versionName.apk" }
                    apkUrl = url
                    apkSize = asset["size"]?.jsonPrimitive?.longOrNull ?: 0L
                    break
                }
            }

            return GitHubReleaseInfo(
                tagName = tagName,
                versionName = versionName,
                releaseName = releaseName,
                releaseNotes = releaseNotes,
                htmlUrl = htmlUrl,
                apkAssetName = apkName,
                apkDownloadUrl = apkUrl,
                apkSizeBytes = apkSize
            )
        }

        private fun sanitizeFileName(raw: String): String {
            val base = raw.substringAfterLast('/').substringAfterLast('\\')
            val cleaned = base.replace(Regex("[^A-Za-z0-9._-]"), "_")
            return if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned else "$cleaned.apk"
        }
    }
}
