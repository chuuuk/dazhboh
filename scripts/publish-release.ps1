<#
.SYNOPSIS
    Automated repo info sync, signed APK verification, git push, and GitHub Release publisher for Dazhboh.

.DESCRIPTION
    Reads versionName and versionCode from app/build.gradle.kts, syncs README.md badges and latest release
    highlights from the in-app Ukrainian changelog, optionally builds and verifies the signed release APK
    using Temurin JDK 17 and apksigner, enforces strict secret-exclusion checks, commits & pushes to origin,
    and creates or updates the matching GitHub Release with the attached signed APK.

.EXAMPLE
    # Dry-run without modifying files, pushing, or publishing:
    .\scripts\publish-release.ps1 -DryRun

.EXAMPLE
    # Publish already-built v1.1.8 APK (skipping Gradle rebuild, still running apksigner verify):
    .\scripts\publish-release.ps1 -SkipBuild

.EXAMPLE
    # Full end-to-end build, test, sync, commit, tag, push, and GitHub Release publish:
    .\scripts\publish-release.ps1
#>
[CmdletBinding()]
param(
    [switch]$DryRun,
    [switch]$SyncOnly,
    [switch]$SkipBuild,
    [switch]$SkipTests,
    [switch]$SkipPush,
    [string]$CommitMessage = "",
    [string]$NotesFile = "",
    [string]$JavaHome = "C:\Users\thefa\android_env\jdk\jdk-17.0.12+7",
    [string]$SdkRoot = "C:\Users\thefa\android_env\sdk"
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

# Guarantee completely non-interactive execution in CI and agent shells
$env:GH_PROMPT_DISABLED = "1"
$env:GIT_TERMINAL_PROMPT = "0"
$env:GCM_INTERACTIVE = "never"

# Ensure UTF-8 console output on Windows PowerShell
try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {}

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
Set-Location $RepoRoot

# Ensure git, gh, and Temurin JDK 17 are reachable even if shell PATH has not refreshed
if ((Test-Path (Join-Path $JavaHome "bin\java.exe"))) {
    $env:JAVA_HOME = $JavaHome
    if ($env:PATH -notlike "*$JavaHome\bin*") {
        $env:PATH = "$JavaHome\bin;$env:PATH"
    }
}

$extraPaths = @(
    "C:\Program Files\Git\cmd",
    "C:\Program Files\GitHub CLI",
    "$env:LOCALAPPDATA\Programs\Git\cmd",
    "$env:LOCALAPPDATA\Programs\GitHub CLI"
)
foreach ($p in $extraPaths) {
    if ((Test-Path $p) -and ($env:PATH -notlike "*$p*")) {
        $env:PATH = "$p;$env:PATH"
    }
}

function Write-Step([string]$Message) {
    Write-Host ""
    Write-Host "==> $Message" -ForegroundColor Cyan
}

function Write-Info([string]$Message) {
    Write-Host "    $Message" -ForegroundColor Gray
}

function Write-Ok([string]$Message) {
    Write-Host "    [OK] $Message" -ForegroundColor Green
}

function Write-Warn([string]$Message) {
    Write-Host "    [WARN] $Message" -ForegroundColor Yellow
}

function Assert-Command([string]$Name) {
    if (-not (Get-Command $Name -ErrorAction SilentlyContinue)) {
        throw "Required tool '$Name' was not found on PATH."
    }
}

function Invoke-Native([scriptblock]$Command, [string]$ErrorMessage) {
    $prevEap = $ErrorActionPreference
    try {
        $ErrorActionPreference = "Continue"
        & $Command
        $exitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prevEap
    }
    if ($exitCode -ne 0) {
        throw "$ErrorMessage (exit code $exitCode)"
    }
}

function Get-ProjectVersion {
    $gradlePath = Join-Path $RepoRoot "app\build.gradle.kts"
    if (-not (Test-Path $gradlePath)) {
        throw "app/build.gradle.kts not found at $gradlePath"
    }
    $content = [System.IO.File]::ReadAllText($gradlePath, [System.Text.Encoding]::UTF8)

    $vCodeMatch = [regex]::Match($content, 'versionCode\s*=\s*(\d+)')
    $vNameMatch = [regex]::Match($content, 'versionName\s*=\s*"([^"]+)"')
    if (-not $vCodeMatch.Success -or -not $vNameMatch.Success) {
        throw "Could not parse versionCode / versionName from app/build.gradle.kts"
    }

    return [pscustomobject]@{
        VersionCode = [int]$vCodeMatch.Groups[1].Value
        VersionName = $vNameMatch.Groups[1].Value.Trim()
        TagName     = "v$($vNameMatch.Groups[1].Value.Trim())"
    }
}

function Get-UkrainianChangelogBullets([string]$TagName) {
    $debugScreenPath = Join-Path $RepoRoot "app\src\main\java\ua\dazhboh\widget\ui\debug\DebugSimulationScreen.kt"
    if (-not (Test-Path $debugScreenPath)) {
        return @()
    }
    $content = [System.IO.File]::ReadAllText($debugScreenPath, [System.Text.Encoding]::UTF8)

    # Isolate changelogReleasesUk block
    $ukStart = $content.IndexOf("private val changelogReleasesUk")
    $enStart = $content.IndexOf("private val changelogReleasesEn")
    if ($ukStart -lt 0) { return @() }
    $ukSection = if ($enStart -gt $ukStart) {
        $content.Substring($ukStart, $enStart - $ukStart)
    } else {
        $content.Substring($ukStart)
    }

    $escapedTag = [regex]::Escape($TagName)
    $entryPattern = "ChangelogRelease\s*\(\s*version\s*=\s*`"$escapedTag`"[\s\S]*?bullets\s*=\s*listOf\s*\(([\s\S]*?)\)\s*\)"
    $entryMatch = [regex]::Match($ukSection, $entryPattern)
    if (-not $entryMatch.Success) {
        return @()
    }

    $bulletsBlock = $entryMatch.Groups[1].Value
    $bulletMatches = [regex]::Matches($bulletsBlock, '"((?:[^"\\]|\\.)*)"')
    $bullets = @()
    foreach ($m in $bulletMatches) {
        $text = $m.Groups[1].Value -replace '\\"', '"' -replace '\\n', ' '
        if (-not [string]::IsNullOrWhiteSpace($text)) {
            $bullets += $text.Trim()
        }
    }
    return $bullets
}

function Build-ReleaseNotesMarkdown([pscustomobject]$VersionInfo, [string[]]$Bullets) {
    $tag = $VersionInfo.TagName
    $ver = $VersionInfo.VersionName
    $code = $VersionInfo.VersionCode

    $bulletLines = if ($Bullets.Count -gt 0) {
        ($Bullets | ForEach-Object { "- $_" }) -join "`n"
    } else {
        "- Покращення стабільності, продуктивності та зручності інтерфейсу."
    }

    return @"
## ✨ Що нового у $tag (build $code)
$bulletLines

## 📲 Встановлення та оновлення
- **Вже встановлено Дажбог?** Відкрийте додаток — кнопка оновлення внизу налаштувань підсвітиться помаранчевим (**«Доступне оновлення додатку»**) і дозволить завантажити та встановити APK напряму.
- **Перше встановлення:** завантажте підписаний файл ``dazhboh-$ver.apk`` нижче, відкрийте його на Android 8.0+ (API 26+) та дозвольте встановлення з цього джерела.
"@
}

function Sync-ReadmeInfo([pscustomobject]$VersionInfo, [string[]]$Bullets, [switch]$IsDryRun) {
    $readmePath = Join-Path $RepoRoot "README.md"
    if (-not (Test-Path $readmePath)) {
        Write-Warn "README.md not found; skipping repo info sync."
        return $false
    }

    $original = [System.IO.File]::ReadAllText($readmePath, [System.Text.Encoding]::UTF8)
    $updated = $original
    $ver = $VersionInfo.VersionName
    $tag = $VersionInfo.TagName
    $code = $VersionInfo.VersionCode

    # 1. Update Shields.io version badge (e.g. %D0%92%D0%B5%D1%80%D1%81%D1%96%D1%8F-v1.1.6-F5A623)
    $updated = [regex]::Replace(
        $updated,
        '(%D0%92%D0%B5%D1%80%D1%81%D1%96%D1%8F-)v[0-9]+\.[0-9]+\.[0-9]+(?:-[0-9A-Za-z.]+)?(-F5A623)',
        "`${1}$tag`${2}"
    )

    # 2. Update ADB install snippet (apk/dazhboh-X.Y.Z.apk)
    $updated = [regex]::Replace(
        $updated,
        'apk/dazhboh-[0-9]+\.[0-9]+\.[0-9]+(?:-[0-9A-Za-z.]+)?\.apk',
        "apk/dazhboh-$ver.apk"
    )

    # 3. Sync managed latest release block between markers if present
    $startMarker = "<!-- RELEASE_NOTES_START -->"
    $endMarker = "<!-- RELEASE_NOTES_END -->"
    if ($updated.Contains($startMarker) -and $updated.Contains($endMarker)) {
        $bulletMd = if ($Bullets.Count -gt 0) {
            ($Bullets | ForEach-Object { "- $_" }) -join "`n"
        } else {
            "- Покращення стабільності та інтерфейсу."
        }
        $blockContent = @"
$startMarker
### 🚀 Останній реліз: [$tag](https://github.com/chuuuk/dazhboh/releases/tag/$tag) (build $code)

$bulletMd
$endMarker
"@
        $markerPattern = [regex]::Escape($startMarker) + '[\s\S]*?' + [regex]::Escape($endMarker)
        $updated = [regex]::Replace($updated, $markerPattern, [System.Text.RegularExpressions.MatchEvaluator]{ param($m) $blockContent })
    }

    if ($updated -eq $original) {
        Write-Ok "README.md is already synced with $tag (build $code)."
        return $false
    }

    if ($IsDryRun) {
        Write-Info "[DryRun] Would update README.md version badge, ADB command, and latest release section to $tag (build $code)."
    } else {
        [System.IO.File]::WriteAllText($readmePath, $updated, (New-Object System.Text.UTF8Encoding($false)))
        Write-Ok "Synced README.md to $tag (build $code)."
    }
    return $true
}

function Assert-NoSecretsInGit {
    $forbiddenPattern = '(?i)(\.(jks|keystore|p12|pfx|pem|pk8|key|apk|aab)$|(?:^|/)(keystore|signing|secrets|local)\.properties$|(?:^|/)apk/|(?:^|/)\.env(?:\.|$))'

    $tracked = @(git ls-files)
    $trackedBad = @($tracked | Where-Object { $_ -match $forbiddenPattern })
    if ($trackedBad.Count -gt 0) {
        throw "SAFETY ABORT: Forbidden secret/artifact files are tracked by Git:`n$($trackedBad -join "`n")"
    }

    $statusLines = @(git status --porcelain)
    $dirtyPaths = @($statusLines | ForEach-Object {
        if ($_.Length -ge 4) { $_.Substring(3).Trim().Trim('"') }
    } | Where-Object { $_ })

    $dirtyBad = @($dirtyPaths | Where-Object { $_ -match $forbiddenPattern })
    if ($dirtyBad.Count -gt 0) {
        throw "SAFETY ABORT: Forbidden secret/artifact files would be staged/committed:`n$($dirtyBad -join "`n")"
    }

    # Verify critical local files are explicitly ignored if present on disk
    foreach ($secretFile in @("dazhboh-release.jks", "keystore.properties", "local.properties")) {
        if (Test-Path (Join-Path $RepoRoot $secretFile)) {
            $null = git check-ignore -q $secretFile
            if ($LASTEXITCODE -ne 0) {
                throw "SAFETY ABORT: '$secretFile' exists on disk and is NOT ignored by .gitignore!"
            }
        }
    }

    Write-Ok "Safety check passed: zero keystores, signing secrets, or APKs are tracked or stageable."
}

function Verify-SignedApk([string]$ApkPath, [string]$AndroidSdkRoot) {
    if (-not (Test-Path $ApkPath)) {
        throw "Signed release APK not found: $ApkPath"
    }
    $apkFile = Get-Item $ApkPath
    if ($apkFile.Length -le 0) {
        throw "Release APK is empty: $ApkPath"
    }

    $buildToolsDir = Join-Path $AndroidSdkRoot "build-tools"
    $apksigner = $null
    if (Test-Path $buildToolsDir) {
        $apksigner = Get-ChildItem $buildToolsDir -Recurse -Filter "apksigner.bat" -ErrorAction SilentlyContinue |
            Sort-Object FullName -Descending |
            Select-Object -First 1
    }

    if ($apksigner) {
        Write-Info "Verifying APK signature with $($apksigner.FullName)..."
        & $apksigner.FullName verify $apkFile.FullName
        if ($LASTEXITCODE -ne 0) {
            throw "apksigner verify FAILED for $($apkFile.FullName)"
        }
        Write-Ok "APK verified: $($apkFile.Name) ($([math]::Round($apkFile.Length / 1MB, 2)) MB, signature valid)."
    } else {
        Write-Warn "apksigner.bat not found under $buildToolsDir; verified APK exists ($($apkFile.Length) bytes)."
    }
}

# ==============================================================================
# Main Execution Pipeline
# ==============================================================================

Assert-Command "git"
if (-not $SyncOnly -and -not $SkipPush) {
    Assert-Command "gh"
}

Write-Step "1. Reading version metadata from app/build.gradle.kts"
$versionInfo = Get-ProjectVersion
$apkRelative = "apk\dazhboh-$($versionInfo.VersionName).apk"
$apkFullPath = Join-Path $RepoRoot $apkRelative
$branch = (git branch --show-current).Trim()
$remoteUrl = (git remote get-url origin).Trim()
$ukBullets = @(Get-UkrainianChangelogBullets -TagName $versionInfo.TagName)

Write-Ok "Version: $($versionInfo.TagName) (versionCode=$($versionInfo.VersionCode))"
Write-Info "Branch: $branch | Remote: $remoteUrl"
Write-Info "Extracted $($ukBullets.Count) Ukrainian changelog bullet(s) from DebugSimulationScreen.kt"

Write-Step "2. Checking .gitignore & secret safety"
Assert-NoSecretsInGit

Write-Step "3. Syncing repository info in README.md"
$null = Sync-ReadmeInfo -VersionInfo $versionInfo -Bullets $ukBullets -IsDryRun:$DryRun

if ($SyncOnly) {
    Write-Ok "SyncOnly mode completed."
    exit 0
}

Write-Step "4. Building & verifying signed release APK"
if (-not $SkipBuild) {
    if (-not (Test-Path (Join-Path $JavaHome "bin\java.exe"))) {
        throw "Temurin JDK 17 not found at '$JavaHome'. Pass -JavaHome <path> or use -SkipBuild."
    }
    $gradleTasks = if ($SkipTests) { @("assembleRelease") } else { @("testDebugUnitTest", "assembleRelease") }
    if ($DryRun) {
        Write-Info "[DryRun] Would run: JAVA_HOME=$JavaHome .\gradlew.bat $($gradleTasks -join ' ') --console=plain"
    } else {
        $env:JAVA_HOME = $JavaHome
        $env:PATH = "$JavaHome\bin;$env:PATH"
        & .\gradlew.bat @gradleTasks --console=plain
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle build failed with exit code $LASTEXITCODE"
        }
        Write-Ok "Gradle tasks ($($gradleTasks -join ', ')) succeeded."
    }
} else {
    Write-Info "SkipBuild enabled: reusing existing $apkRelative"
}

if (Test-Path $apkFullPath) {
    Verify-SignedApk -ApkPath $apkFullPath -AndroidSdkRoot $SdkRoot
} elseif ($DryRun) {
    Write-Warn "[DryRun] $apkRelative does not exist yet (would be created by assembleRelease)."
} else {
    throw "Expected signed APK not found at $apkFullPath"
}

Write-Step "5. Staging, committing, tagging & pushing to Git"
Assert-NoSecretsInGit
$pendingStatus = @(git status --porcelain)
$finalCommitMsg = if (-not [string]::IsNullOrWhiteSpace($CommitMessage)) {
    $CommitMessage
} else {
    "release: Дажбог $($versionInfo.TagName) (build $($versionInfo.VersionCode))"
}

if ($pendingStatus.Count -gt 0) {
    Write-Info "Pending working tree changes ($($pendingStatus.Count) item(s)):"
    $pendingStatus | ForEach-Object { Write-Info "  $_" }

    if ($DryRun) {
        Write-Info "[DryRun] Would run: git add -A && git commit -m `"$finalCommitMsg`""
    } else {
        Invoke-Native { git add -A } "git add failed"
        Assert-NoSecretsInGit
        Invoke-Native { git commit -m $finalCommitMsg } "git commit failed"
        Write-Ok "Committed changes on branch '$branch'."
    }
} else {
    Write-Ok "Working tree already clean; skipping commit."
}

$existingTag = ((git tag -l $versionInfo.TagName) -join "").Trim()
if (-not $existingTag) {
    if ($DryRun) {
        Write-Info "[DryRun] Would create annotated tag: $($versionInfo.TagName)"
    } else {
        Invoke-Native { git tag -a $versionInfo.TagName -m "Дажбог $($versionInfo.TagName)" } "git tag failed"
        Write-Ok "Created annotated tag $($versionInfo.TagName)."
    }
} else {
    Write-Info "Tag $($versionInfo.TagName) already exists locally."
}

if ($SkipPush) {
    Write-Ok "SkipPush enabled: local sync, commit, and tag completed."
    exit 0
}

if ($DryRun) {
    Write-Info "[DryRun] Would run: git push origin $branch"
    Write-Info "[DryRun] Would run: git push origin $($versionInfo.TagName)"
} else {
    Invoke-Native { git push origin $branch } "git push origin $branch failed"
    Invoke-Native { git push origin $versionInfo.TagName } "git push origin $($versionInfo.TagName) failed"
    Write-Ok "Pushed branch '$branch' and tag '$($versionInfo.TagName)' to origin."
}

Write-Step "6. Publishing GitHub Release $($versionInfo.TagName) via gh CLI"
if ($DryRun) {
    $previewNotes = if (-not [string]::IsNullOrWhiteSpace($NotesFile) -and (Test-Path $NotesFile)) {
        [System.IO.File]::ReadAllText($NotesFile, [System.Text.Encoding]::UTF8)
    } else {
        Build-ReleaseNotesMarkdown -VersionInfo $versionInfo -Bullets $ukBullets
    }
    Write-Info "[DryRun] Checking gh auth status..."
    Invoke-Native { gh auth status } "GitHub CLI is not authenticated. Run 'gh auth login' first"
    Write-Info "[DryRun] Would publish GitHub release '$($versionInfo.TagName)' with asset '$apkRelative'."
    Write-Info "[DryRun] Generated Ukrainian release notes preview:"
    Write-Host "------------------------------------------------------------" -ForegroundColor DarkGray
    Write-Host $previewNotes
    Write-Host "------------------------------------------------------------" -ForegroundColor DarkGray
    Write-Ok "Dry-run completed cleanly with zero changes made."
    exit 0
}

Invoke-Native { gh auth status | Out-Null } "GitHub CLI is not authenticated. Run 'gh auth login' first"

$tempNotesPath = $null
try {
    $resolvedNotesPath = $NotesFile
    if ([string]::IsNullOrWhiteSpace($resolvedNotesPath)) {
        $notesContent = Build-ReleaseNotesMarkdown -VersionInfo $versionInfo -Bullets $ukBullets
        $tempNotesPath = Join-Path $env:TEMP "dazhboh_$($versionInfo.TagName)_notes.md"
        [System.IO.File]::WriteAllText($tempNotesPath, $notesContent, (New-Object System.Text.UTF8Encoding($false)))
        $resolvedNotesPath = $tempNotesPath
    }

    $releaseExists = $false
    $prevEap = $ErrorActionPreference
    try {
        $ErrorActionPreference = "Continue"
        $null = gh release view $versionInfo.TagName --json tagName 2>&1
        if ($LASTEXITCODE -eq 0) {
            $releaseExists = $true
        }
    } finally {
        $ErrorActionPreference = $prevEap
    }

    if ($releaseExists) {
        Write-Info "Release $($versionInfo.TagName) already exists; updating notes and uploading APK (--clobber)..."
        Invoke-Native {
            gh release edit $versionInfo.TagName `
                --title "Дажбог $($versionInfo.TagName)" `
                --notes-file $resolvedNotesPath
        } "gh release edit failed"

        Invoke-Native {
            gh release upload $versionInfo.TagName $apkFullPath --clobber
        } "gh release upload failed"
        Write-Ok "Updated GitHub Release $($versionInfo.TagName) and replaced APK asset."
    } else {
        Invoke-Native {
            gh release create $versionInfo.TagName $apkFullPath `
                --title "Дажбог $($versionInfo.TagName)" `
                --notes-file $resolvedNotesPath
        } "gh release create failed"
        Write-Ok "Created GitHub Release $($versionInfo.TagName) with attached APK."
    }
} finally {
    if ($tempNotesPath -and (Test-Path $tempNotesPath)) {
        Remove-Item $tempNotesPath -Force
    }
}

Write-Step "7. Verifying GitHub Release"
Invoke-Native { gh release view $versionInfo.TagName --json tagName,name,url,assets } "gh release view verification failed"
Write-Ok "Release $($versionInfo.TagName) published successfully!"
