plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

// On Windows, redirect Gradle build outputs outside OneDrive to avoid cloud-sync file locks.
// On Linux/macOS (including GitHub Actions CI), use Gradle's standard build directory so paths never contain ':'.
if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
    val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
    val externalBuildRoot = java.io.File(localAppData ?: System.getProperty("java.io.tmpdir"), "dazhboh-build")
    allprojects {
        layout.buildDirectory.set(java.io.File(externalBuildRoot, project.name))
    }
}
