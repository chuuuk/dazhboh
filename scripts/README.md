# Release Publishing Scripts — Дажбог (Dazhboh)

This folder contains the automated, non-interactive release script for syncing repository metadata, verifying the signed release APK, pushing to GitHub, and publishing the matching GitHub Release.

> **Mandatory for all builds (`v1.1.9+`):** Every release build automatically finishes by running `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\publish-release.ps1 -SkipBuild` (see `.agent/workflows/release.md`) unless a local-only build is explicitly requested.

## Quick Start (`publish-release.ps1`)

After bumping `versionCode` / `versionName` in `app/build.gradle.kts` and adding a changelog entry in `DebugSimulationScreen.kt`:

### 1. Preview without making changes (Dry Run)
```powershell
.\scripts\publish-release.ps1 -DryRun
```

### 2. Full automated build, test, sync, push & publish
Runs `testDebugUnitTest assembleRelease` using Temurin JDK 17 (`C:\Users\thefa\android_env\jdk\jdk-17.0.12+7`), verifies `apk/dazhboh-<versionName>.apk` with `apksigner`, updates `README.md`, commits & pushes to `origin`, tags `v<versionName>`, and publishes the GitHub Release via `gh`:
```powershell
.\scripts\publish-release.ps1
```

### 3. Publish an already-built signed APK (skip Gradle rebuild)
Reuses the existing `apk/dazhboh-<versionName>.apk` (still runs `apksigner verify` and secret-safety checks):
```powershell
.\scripts\publish-release.ps1 -SkipBuild
```

### 4. Only sync `README.md` version badge & latest release notes
```powershell
.\scripts\publish-release.ps1 -SyncOnly
```

## Available Parameters

| Parameter | Description |
| :--- | :--- |
| `-DryRun` | Shows every step, secret check, `apksigner` result, and Ukrainian release notes preview without modifying files, committing, pushing, or publishing. |
| `-SyncOnly` | Syncs `README.md` (version badge, ADB command, and `<!-- RELEASE_NOTES_START/END -->` block) and exits. |
| `-SkipBuild` | Skips Gradle build/test and uses existing `apk/dazhboh-<versionName>.apk` (still verifies signature). |
| `-SkipTests` | Runs `assembleRelease` without `testDebugUnitTest`. |
| `-SkipPush` | Runs sync/build/verify/commit/tag locally without pushing or calling `gh release`. |
| `-CommitMessage "..."` | Overrides the default commit message (`release: Дажбог vX.Y.Z (build N)`). |
| `-NotesFile <path>` | Uses a custom UTF-8 Markdown release notes file instead of auto-extracting from `DebugSimulationScreen.kt`. |
| `-JavaHome <path>` | Custom JDK 17 path (default: `C:\Users\thefa\android_env\jdk\jdk-17.0.12+7`). |
| `-SdkRoot <path>` | Custom Android SDK root for `apksigner` (default: `C:\Users\thefa\android_env\sdk`). |

## Signing Security & CI (`.github/workflows/release.yml`)

- **Local signing secrets stay out of Git:** `dazhboh-release.jks`, `keystore.properties`, `local.properties`, and `apk/*.apk` are excluded by `.gitignore` and actively checked by `Assert-NoSecretsInGit` before every commit.
- **GitHub Actions on `v*` tags:** `.github/workflows/release.yml` automatically runs `./gradlew testDebugUnitTest` on every `v*` tag push. If you also want CI to build & attach signed APKs automatically, configure these encrypted repository secrets in GitHub Settings → Secrets → Actions:
  - `DAZHBOH_KEYSTORE_BASE64` (base64 of `dazhboh-release.jks`)
  - `DAZHBOH_KEYSTORE_PASS`
  - `DAZHBOH_KEY_ALIAS`
  - `DAZHBOH_KEY_PASS`
