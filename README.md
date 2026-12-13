# FoldDesk OS 1.20.1 — Native Android Desktop Workspace for Samsung Galaxy Z Fold 8

FoldDesk OS is a native Kotlin + Jetpack Compose + Material 3 desktop workspace for foldable Android devices (Android 10+, tuned for the Galaxy Z Fold 8): a Windows 11-style desktop with movable, resizable and snappable windows, a taskbar and Start menu, multiple desktops, File Explorer (SAF folders, USB/SD drives, Google Drive, OneDrive), built-in apps (editor, notes, browser, calculator, calendar, tasks, viewer), hinge-aware tiling, and Room/DataStore persistence with migrations. See `CHANGELOG.md` for what changed in each version.

## Report bug & Update (v1.20.0+)
- **Report bug**: Start → bug icon, the desktop's long-press menu, or Settings → *Updates & bug reports*. FoldDesk screenshots itself and attaches its version, phone, fold state, open windows, recent messages and its own warnings/errors from the system log, then opens Android's Share menu (pick Claude). *Copy text* is a fallback.
- **Crash reports**: if FoldDesk crashes, it saves the error; next start asks *Send crash report?*.
- **Update**: FoldDesk checks this repo's latest GitHub release at start-up. A banner offers *Update*; it downloads the APK, checks it is FoldDesk, newer and signed with the same key, then opens Android's installer (one *Install* tap). The first time, Android asks to allow FoldDesk to install apps. The release notes (shown in the banner) come from the commit message.

## Release signing (v1.20.1+)
Public releases are signed **only** with a private key. The shared key committed in `app/folddesk-shared-debug.jks` is public and is used for local and debug builds only; it will be removed from the repository once installs have moved to the private signer.

CI has two jobs:
- **verify** runs for pull requests, pushes and manual runs with a read-only token. It runs unit tests, `lintDebug` and the debug build, and uploads reports and the debug APK as run artifacts. It never references signing secrets and never creates releases.
- **release** runs only for `main` (a push, or **Run workflow** on `main`) after verify passed. It runs `lintRelease`, then, if the signing secrets exist, builds the release APK, verifies it and publishes it. Only this job references the secrets.

The secrets belong in a GitHub **environment** named `release` whose deployment branches are limited to `main` (repo **Settings → Environments**). Do **not** add them as repository-level secrets: environment secrets are unavailable to any other branch, even one that edits the workflow.

| Secret (environment `release`) | Value |
|---|---|
| `FOLDDESK_KEYSTORE_BASE64` | `base64 -w 0` of the PKCS12 keystore |
| `FOLDDESK_KEYSTORE_PASSWORD` | keystore password |
| `FOLDDESK_KEY_ALIAS` | key alias (e.g. `folddesk`) |
| `FOLDDESK_KEY_PASSWORD` | key password (same as the keystore password for PKCS12) |

Without the secrets nothing is published. The release job refuses to publish if the APK is debuggable, unsigned, signed with the shared key, or declares a blocked permission. Each release carries the APK, its `.sha256` file, and the APK and signing-certificate SHA-256 in the notes; the in-app updater checks that SHA-256 before installing.

Moving from a shared-key build (1.20.0 and older) to a private-key build needs a one-time uninstall: save a backup in **Settings → Backup & restore**, uninstall, install the new APK, restore, then re-add folder access and cloud sign-ins.

## Signed QA build (test before releasing)
To test a signed build (for example an upgrade over the installed release) without publishing anything: open **Actions → Build, test & release FoldDesk OS → Run workflow**, choose branch `main` and mode **qa**, then approve the `release` environment when asked. The `signed-qa` job builds and verifies the APK exactly like a release and uploads `FoldDeskOS-<version>-QA-build<N>.apk` and its `.sha256` as the run artifact **FoldDeskOS-<version>-signed-QA** (kept 7 days). It has a read-only token and creates no Release, tag or pre-release, so the in-app updater never sees it. **Not private:** this repository is public, so its workflow artifacts, including the signed QA APK, can be downloaded by any signed-in GitHub user while they exist. The artifact contains only the signed APK and its SHA-256, never the key or passwords.

## Build and install from the phone (Termux)
Everything can be done from the Galaxy Z Fold in Termux; no computer needed. GitHub still compiles, tests and signs
the APK, so the private signing key never leaves the protected `release` environment. The `folddesk` script uses your
own GitHub sign-in to start the build, lets **you** approve the signing step, then downloads the APK, checks its
SHA-256 and that it is signed with FoldDesk's private key, and opens Android's installer.

One-time setup in Termux:
```
pkg install -y gh jq python && gh auth login
curl -fsSL -o $PREFIX/bin/folddesk https://raw.githubusercontent.com/sumanpresi/Fold-Desktop/main/tools/termux/folddesk && chmod +x $PREFIX/bin/folddesk
termux-setup-storage
```
(`termux-setup-storage` is optional: it saves APKs to Download/FoldDesk instead of Termux's own folder. The first
install asks you to allow Termux to install apps.)

| Command | What it does |
|---|---|
| `folddesk build` | Builds main, asks you to approve signing, publishes the release, downloads, checks and installs it |
| `folddesk get` | Downloads, checks and installs the latest release (`folddesk get v1.20.5-build128` for a specific one) |
| `folddesk approve` | Approves a build that is waiting at the release gate |
| `folddesk qa` | Signed test APK as a 7-day workflow artifact (no Release; public-repo artifacts are not private) |
| `folddesk status` | Latest builds and release |
| `folddesk self-update` | Gets the newest version of the script |

Changes to the script or documents alone don't start a new app release.

## Build via GitHub Actions
Every push to `main` and every pull request runs **verify**; a test, lint or build failure stops the run. Run summaries show the test and lint counts; main runs also attach test results, lint reports and UI screenshots to the `ci-screenshots` pre-release.

## Local Build in Android Studio
1. Open the project in **Android Studio Ladybug (2024.2+)** with JDK 17 and Android SDK 35.
2. Run unit tests (`./gradlew testDebugUnitTest`), lint (`./gradlew lintDebug`), and debug APK build (`./gradlew assembleDebug`).

Older review documents (`BUG_FIX_REPORT_v1.1.md`, `BUG_FIX_REPORT_v1.2.md`, `REVIEW_v1.2.1.md`) are kept as history.
