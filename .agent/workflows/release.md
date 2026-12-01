---
description: Mandatory automated release pipeline for Dazhboh (Дажбог) v1.1.9+ — version bump, UK/EN changelog entries, unit tests & signed APK build, apksigner verification, automatic README sync, git push + tag, and GitHub Release publishing via scripts/publish-release.ps1.
---

# Mandatory Release Workflow — Дажбог (Dazhboh)

> **MANDATORY POLICY (v1.1.9 and all future releases):**
> For **every** release/update build in `https://github.com/chuuuk/dazhboh`, the agent **MUST** complete all steps below — including automatically running `scripts/publish-release.ps1` to sync `README.md`, commit & push changes + tag `v<versionName>`, and publish the signed `.apk` to GitHub Releases — **unless the user explicitly requests a local-only build**.

## 1. Pre-flight Checks

1. Confirm you are on `main` with valid GitHub CLI auth and local signing files (`dazhboh-release.jks`, `keystore.properties` — both ignored by `.gitignore`):
   ```powershell
   git branch --show-current
   gh auth status
   ```

## 2. Bump Version (`app/build.gradle.kts`)

Update `android.defaultConfig` in `app/build.gradle.kts`:
- Increment `versionCode` by `+1` (e.g., `20` → `21`).
- Set `versionName` using SemVer (e.g., `"1.1.9"` → `"1.2.0"`).

*(Note: `strings.xml` uses `Версія %1$s` / `Version %1$s` with `BuildConfig.VERSION_NAME`, so UI version strings update automatically.)*

## 3. Add Structured UK/EN Changelog Entries (`DebugSimulationScreen.kt`)

**REQUIRED:** Add the new version at the **top** of both `changelogReleasesUk` and `changelogReleasesEn` in `app/src/main/java/ua/dazhboh/widget/ui/debug/DebugSimulationScreen.kt` using the **exact** structure below so `scripts/publish-release.ps1` automatically extracts the Ukrainian bullets for `README.md` and GitHub Release notes:

```kotlin
    ChangelogRelease(
        version = "vX.Y.Z",
        tag = null,
        bullets = listOf(
            "Перший пункт змін українською мовою.",
            "Другий пункт змін українською мовою."
        )
    ),
```

And mirror the English bullets in `changelogReleasesEn` with the same `version = "vX.Y.Z"`.

## 4. Run Unit Tests, Build Signed Release APK & Verify Signature

Run with Temurin JDK 17 (`C:\Users\thefa\android_env\jdk\jdk-17.0.12+7`):

```powershell
$env:JAVA_HOME = "C:\Users\thefa\android_env\jdk\jdk-17.0.12+7"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
.\gradlew.bat testDebugUnitTest assembleRelease --console=plain
```

Verify `apk/dazhboh-<versionName>.apk` exists and passes Android SDK `apksigner`:

```powershell
& "C:\Users\thefa\android_env\sdk\build-tools\35.0.0\apksigner.bat" verify --verbose --print-certs "apk\dazhboh-<versionName>.apk"
```

## 5. Mandatory Automatic GitHub Sync, Push & Release Publish

As the **mandatory final step** of every release build (unless the user explicitly requested a local-only build), run `scripts/publish-release.ps1` non-interactively with `-SkipBuild` (reusing the verified APK from Step 4):

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\publish-release.ps1 -SkipBuild
```

*(Or run `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\publish-release.ps1` without `-SkipBuild` to execute tests, build, verification, README sync, push, and publish in a single command.)*

What this script performs automatically and non-interactively:
1. Reads `versionName` and `versionCode` from `app/build.gradle.kts` and extracts Ukrainian changelog bullets from `DebugSimulationScreen.kt`.
2. Enforces secret safety (`Assert-NoSecretsInGit`: aborts if any `*.jks`, `keystore.properties`, `local.properties`, or `*.apk` would be tracked/staged).
3. Syncs `README.md` (version badge, ADB snippet, and `<!-- RELEASE_NOTES_START/END -->` block).
4. Re-verifies `apk/dazhboh-<versionName>.apk` signature via `apksigner`.
5. Stages, commits, creates annotated tag `v<versionName>`, and pushes `main` + tag to `origin`.
6. Creates a new GitHub Release via `gh release create` (or updates an existing release via `gh release edit` + `gh release upload --clobber`) with structured Ukrainian release notes and the signed `.apk` attached.

## 6. Post-Release Verification

Confirm the release and downloadable `.apk` asset are live on GitHub (and visible to the in-app updater):

```powershell
gh release view "v<versionName>" --repo chuuuk/dazhboh
```
