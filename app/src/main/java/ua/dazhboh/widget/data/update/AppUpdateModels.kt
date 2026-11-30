package ua.dazhboh.widget.data.update

import java.io.File

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkAssetName: String?,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long
) {
    val hasApkAsset: Boolean
        get() = !apkDownloadUrl.isNullOrBlank()
}

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: GitHubReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestVersion: String?) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

sealed interface AppUpdateUiState {
    data object Idle : AppUpdateUiState
    data object Checking : AppUpdateUiState
    data class UpToDate(val currentVersion: String) : AppUpdateUiState
    data class Available(val release: GitHubReleaseInfo) : AppUpdateUiState
    data class Downloading(
        val release: GitHubReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateUiState {
        val progressFraction: Float?
            get() = if (totalBytes > 0L) {
                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                null
            }
    }

    data class ReadyToInstall(
        val release: GitHubReleaseInfo,
        val apkFile: File
    ) : AppUpdateUiState

    data class NeedsInstallPermission(
        val release: GitHubReleaseInfo,
        val apkFile: File
    ) : AppUpdateUiState

    data class Error(
        val message: String,
        val release: GitHubReleaseInfo? = null
    ) : AppUpdateUiState
}
