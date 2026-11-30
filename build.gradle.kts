plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

// Redirect Gradle build outputs outside OneDrive to permanently avoid cloud-sync file locks
val externalBuildRoot = java.io.File(System.getenv("LOCALAPPDATA") ?: "C:/Temp", "dazhboh-build")
allprojects {
    layout.buildDirectory.set(java.io.File(externalBuildRoot, project.name))
}
