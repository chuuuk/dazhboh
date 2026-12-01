---
description: Automated release pipeline for Dazhboh (Дажбог) — version bump, signed APK build, README badge update, git push, and GitHub Release creation with Ukrainian release notes.
---

# Release Workflow — Дажбог (Dazhboh)

Виконуйте кроки послідовно для підготовки та публікації нового релізу в репозиторії `https://github.com/chuuuk/dazhboh`.

> **Швидкий автоматичний запуск (Windows PowerShell):** після оновлення версії в `app/build.gradle.kts` та списку змін у `DebugSimulationScreen.kt` достатньо виконати:
> ```powershell
> .\scripts\publish-release.ps1 -DryRun   # перевірка без змін
> .\scripts\publish-release.ps1           # тести, збірка, apksigner, синк README, push і gh release
> ```
> Детальний опис параметрів (`-SkipBuild`, `-SyncOnly`, `-SkipPush`) — у `scripts/README.md`.

## 1. Перевірка передумов (Pre-flight)

1. Переконайтеся, що робоче дерево чисте і ви перебуваєте на гілці `main`:
   ```bash
   git status
   git branch --show-current
   git pull --ff-only origin main
   ```
2. Перевірте авторизацію GitHub CLI:
   ```bash
   gh auth status
   ```
3. Переконайтеся, що локально присутні файли підпису релізу (ігноруються `.gitignore`):
   - `dazhboh-release.jks`
   - `keystore.properties` (або змінні середовища `DAZHBOH_KEYSTORE_PASS`, `DAZHBOH_KEY_ALIAS`, `DAZHBOH_KEY_PASS`).

## 2. Оновлення версії (`versionCode` та `versionName`)

1. Відкрийте `app/build.gradle.kts` та у блоці `android.defaultConfig`:
   - Збільште `versionCode` на `+1` (наприклад, `17` → `18`).
   - Оновіть `versionName` за SemVer (наприклад, `"1.1.6"` → `"1.1.7"`).
2. *(Опціонально, рекомендовано)* Додайте новий запис релізу на початок списків `changelogReleasesUk` та `changelogReleasesEn` у `app/src/main/java/ua/dazhboh/widget/ui/debug/DebugSimulationScreen.kt`, щоб історія змін у «Лабораторії» збігалася з релізом.

## 3. Тести та збірка підписаного Release APK

Запустіть усі unit-тести та зберіть підписаний release APK (задача `assembleRelease` автоматично копіює підписаний APK у `apk/dazhboh-<VERSION>.apk`):

**macOS / Linux:**
```bash
./gradlew testDebugUnitTest assembleRelease
```

**Windows (PowerShell):**
```powershell
$env:JAVA_HOME = "C:\Users\thefa\android_env\jdk\jdk-17.0.12+7"
.\gradlew.bat testDebugUnitTest assembleRelease
```

Переконайтеся, що файл створено та підписано коректно:
```bash
ls -lh apk/dazhboh-<VERSION>.apk
```
*(Опціонально через Android SDK `apksigner`)*:
```bash
apksigner verify --print-certs apk/dazhboh-<VERSION>.apk
```

## 4. Оновлення бейджів версії в `README.md`

У файлі `README.md` оновіть усі посилання на поточну версію:
1. Статус-бейдж версії в шапці:
   - `https://img.shields.io/badge/%D0%92%D0%B5%D1%80%D1%81%D1%96%D1%8F-v<OLD_VERSION>-F5A623?style=for-the-badge`
   - → `https://img.shields.io/badge/%D0%92%D0%B5%D1%80%D1%81%D1%96%D1%8F-v<VERSION>-F5A623?style=for-the-badge`
2. Приклад команди ADB у розділі «Збірка проєкту локально»:
   - `adb install -r apk/dazhboh-<VERSION>.apk`

## 5. Коміт, тег та публікація в Git

Перевірте зміни, щоб жодні секрети (`*.jks`, `keystore.properties`, `local.properties`, `apk/*.apk`) не потрапили до індексу:

```bash
git status
git add app/build.gradle.kts README.md
# Якщо оновлювали історію змін у Лабораторії:
# git add app/src/main/java/ua/dazhboh/widget/ui/debug/DebugSimulationScreen.kt

git commit -m "chore(release): v<VERSION>"
git tag -a "v<VERSION>" -m "Дажбог v<VERSION>"
git push origin main
git push origin "v<VERSION>"
```

## 6. Публікація GitHub Release із прикріпленим APK

Підготуйте структуровані нотатки релізу **українською мовою** (використовуючи коміти з попереднього тегу `git log <PREV_TAG>..HEAD --oneline`) та створіть реліз через GitHub CLI:

```bash
gh release create "v<VERSION>" "apk/dazhboh-<VERSION>.apk" \
  --repo chuuuk/dazhboh \
  --title "Дажбог v<VERSION>" \
  --notes "$(cat <<'EOF'
## ✨ Що нового
- <Опис нової функції 1>
- <Опис нової функції 2>

## 🔧 Покращення
- <Покращення стабільності, продуктивності або UI>

## 🐛 Виправлення
- <Виправлена помилка 1>

## 📲 Встановлення та оновлення
- **Вже встановлено Дажбог?** Відкрийте додаток — оновлення з'явиться автоматично (або натисніть **«Дані» → «Перевірити оновлення»**).
- **Перше встановлення:** завантажте файл `dazhboh-<VERSION>.apk` нижче, відкрийте його на пристрої Android 8.0+ та дозвольте встановлення з цього джерела.
EOF
)"
```

**Windows (PowerShell) варіант із тимчасовим файлом нотаток:**
```powershell
@'
## ✨ Що нового
- <Опис нової функції 1>

## 🔧 Покращення
- <Покращення стабільності або UI>

## 🐛 Виправлення
- <Виправлена помилка 1>

## 📲 Встановлення та оновлення
- **Вже встановлено Дажбог?** Відкрийте додаток — оновлення з'явиться автоматично (або натисніть **«Дані» → «Перевірити оновлення»**).
- **Перше встановлення:** завантажте файл `dazhboh-<VERSION>.apk` нижче, відкрийте його на пристрої Android 8.0+ та дозвольте встановлення з цього джерела.
'@ | Set-Content -Encoding UTF8 release_notes.tmp.md

gh release create "v<VERSION>" "apk/dazhboh-<VERSION>.apk" `
  --repo chuuuk/dazhboh `
  --title "Дажбог v<VERSION>" `
  --notes-file release_notes.tmp.md

Remove-Item release_notes.tmp.md
```

## 7. Перевірка після релізу

Переконайтеся, що GitHub Releases API повертає новий тег і пряме посилання на `.apk` (це гарантує коректну роботу вбудованого оновлювача в додатку):

```bash
gh release view "v<VERSION>" --repo chuuuk/dazhboh
curl -s https://api.github.com/repos/chuuuk/dazhboh/releases/latest | grep -E '"tag_name"|"browser_download_url"'
```
