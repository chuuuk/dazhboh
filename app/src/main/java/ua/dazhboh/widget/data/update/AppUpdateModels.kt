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

/**
 * Visual presentation style for the compact GitHub update pill in the Settings footer:
 * - [NO_UPDATE]: outlined amber pill matching the Reset ("Скинути") button.
 * - [UPDATE_AVAILABLE]: solid orange/amber pill matching the Save ("Зберегти") button.
 */
enum class UpdateButtonStyle {
    NO_UPDATE,
    UPDATE_AVAILABLE
}

enum class UpdateButtonLabelKey {
    LATEST_VERSION,
    CHECKING,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    READY_TO_INSTALL,
    NEEDS_INSTALL_PERMISSION,
    RETRY_UPDATE
}

data class UpdateButtonPresentation(
    val style: UpdateButtonStyle,
    val labelKey: UpdateButtonLabelKey,
    val showSyncIcon: Boolean,
    val showCheckIcon: Boolean = false,
    val showSpinner: Boolean = false,
    val versionName: String? = null
)

fun AppUpdateUiState.toButtonStyle(): UpdateButtonStyle = when (this) {
    is AppUpdateUiState.Available,
    is AppUpdateUiState.Downloading,
    is AppUpdateUiState.ReadyToInstall,
    is AppUpdateUiState.NeedsInstallPermission -> UpdateButtonStyle.UPDATE_AVAILABLE
    is AppUpdateUiState.Error -> if (release != null) {
        UpdateButtonStyle.UPDATE_AVAILABLE
    } else {
        UpdateButtonStyle.NO_UPDATE
    }
    AppUpdateUiState.Idle,
    AppUpdateUiState.Checking,
    is AppUpdateUiState.UpToDate -> UpdateButtonStyle.NO_UPDATE
}

fun AppUpdateUiState.toButtonPresentation(): UpdateButtonPresentation = when (this) {
    AppUpdateUiState.Idle,
    is AppUpdateUiState.UpToDate -> UpdateButtonPresentation(
        style = UpdateButtonStyle.NO_UPDATE,
        labelKey = UpdateButtonLabelKey.LATEST_VERSION,
        showSyncIcon = false,
        showCheckIcon = true
    )
    AppUpdateUiState.Checking -> UpdateButtonPresentation(
        style = UpdateButtonStyle.NO_UPDATE,
        labelKey = UpdateButtonLabelKey.CHECKING,
        showSyncIcon = false,
        showCheckIcon = false,
        showSpinner = true
    )
    is AppUpdateUiState.Available -> UpdateButtonPresentation(
        style = UpdateButtonStyle.UPDATE_AVAILABLE,
        labelKey = UpdateButtonLabelKey.UPDATE_AVAILABLE,
        showSyncIcon = true,
        showCheckIcon = false,
        versionName = release.versionName
    )
    is AppUpdateUiState.Downloading -> UpdateButtonPresentation(
        style = UpdateButtonStyle.UPDATE_AVAILABLE,
        labelKey = UpdateButtonLabelKey.DOWNLOADING,
        showSyncIcon = false,
        showCheckIcon = false,
        showSpinner = true,
        versionName = release.versionName
    )
    is AppUpdateUiState.ReadyToInstall -> UpdateButtonPresentation(
        style = UpdateButtonStyle.UPDATE_AVAILABLE,
        labelKey = UpdateButtonLabelKey.READY_TO_INSTALL,
        showSyncIcon = true,
        showCheckIcon = false,
        versionName = release.versionName
    )
    is AppUpdateUiState.NeedsInstallPermission -> UpdateButtonPresentation(
        style = UpdateButtonStyle.UPDATE_AVAILABLE,
        labelKey = UpdateButtonLabelKey.NEEDS_INSTALL_PERMISSION,
        showSyncIcon = false,
        showCheckIcon = false,
        versionName = release.versionName
    )
    is AppUpdateUiState.Error -> if (release != null) {
        UpdateButtonPresentation(
            style = UpdateButtonStyle.UPDATE_AVAILABLE,
            labelKey = UpdateButtonLabelKey.RETRY_UPDATE,
            showSyncIcon = true,
            showCheckIcon = false,
            versionName = release.versionName
        )
    } else {
        UpdateButtonPresentation(
            style = UpdateButtonStyle.NO_UPDATE,
            labelKey = UpdateButtonLabelKey.LATEST_VERSION,
            showSyncIcon = false,
            showCheckIcon = true
        )
    }
}

object UpdateButtonLabels {
    const val UK_LATEST_VERSION = "Остання версія додатку"
    const val EN_LATEST_VERSION = "Latest app version"
    const val UK_UPDATE_AVAILABLE = "Доступне оновлення додатку"
    const val EN_UPDATE_AVAILABLE = "App update available"

    fun resolveStaticLabel(key: UpdateButtonLabelKey, isEnglish: Boolean): String? = when (key) {
        UpdateButtonLabelKey.LATEST_VERSION -> if (isEnglish) EN_LATEST_VERSION else UK_LATEST_VERSION
        UpdateButtonLabelKey.UPDATE_AVAILABLE -> if (isEnglish) EN_UPDATE_AVAILABLE else UK_UPDATE_AVAILABLE
        else -> null
    }
}
