package ua.dazhboh.widget.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogStore
import java.io.File

sealed interface ApkInstallLaunchResult {
    data object Launched : ApkInstallLaunchResult
    data object PermissionRequired : ApkInstallLaunchResult
    data class Failed(val message: String) : ApkInstallLaunchResult
}

/**
 * Handles Android `REQUEST_INSTALL_PACKAGES` verification and launches the system
 * package installer using a [FileProvider] content URI backed by `cacheDir/updates/`.
 */
object ApkInstaller {

    const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildInstallPermissionIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun buildInstallApkIntent(context: Context, apkFile: File): Intent {
        val authority = "${context.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun installApkOrRequestPermission(context: Context, apkFile: File): ApkInstallLaunchResult {
        if (!apkFile.isFile || apkFile.length() <= 0L) {
            return ApkInstallLaunchResult.Failed("APK file is missing or empty")
        }

        if (!canRequestPackageInstalls(context)) {
            DiagnosticLogStore.info("UPDATE", "REQUEST_INSTALL_PACKAGES permission not yet granted")
            return ApkInstallLaunchResult.PermissionRequired
        }

        return runCatching {
            val installIntent = buildInstallApkIntent(context, apkFile)
            context.startActivity(installIntent)
            DiagnosticLogStore.info("UPDATE", "Launched system package installer for ${apkFile.name}")
            ApkInstallLaunchResult.Launched
        }.getOrElse { e ->
            val msg = e.message ?: e::class.java.simpleName
            DiagnosticLogStore.error("UPDATE", "Failed to launch APK installer: $msg")
            ApkInstallLaunchResult.Failed(msg)
        }
    }
}
