# FoldDesk OS 1.20.1 — Native Android Desktop Workspace for Samsung Galaxy Z Fold 8

FoldDesk OS is a native Kotlin + Jetpack Compose + Material 3 desktop workspace for foldable Android devices (Android 10+, tuned for the Galaxy Z Fold 8): a Windows 11-style desktop with movable, resizable and snappable windows, a taskbar and Start menu, multiple desktops, File Explorer (SAF folders, USB/SD drives, Google Drive, OneDrive), built-in apps (editor, notes, browser, calculator, calendar, tasks, viewer), hinge-aware tiling, and Room/DataStore persistence with migrations. See `CHANGELOG.md` for what changed in each version.

## Report bug & Update (v1.20.0+)
- **Report bug**: Start → bug icon, the desktop's long-press menu, or Settings → *Updates & bug reports*. FoldDesk screenshots itself and attaches its version, phone, fold state, open windows, recent messages and its own warnings/errors from the system log, then opens Android's Share menu (pick Claude). *Copy text* is a fallback.
- **Crash reports**: if FoldDesk crashes, it saves the error; next start asks *Send crash report?*.
- **Update**: FoldDesk checks this repo's latest GitHub release at start-up. A banner offers *Update*; it downloads the APK, checks it is FoldDesk, newer and signed with the same key, then opens Android's installer (one *Install* tap). The first time, Android asks to allow FoldDesk to install apps. The release notes (shown in the banner) come from the commit message.

## Release signing (v1.20.1+)
Public releases are signed **only** with a private key stored in GitHub Actions secrets. The shared key committed in `app/folddesk-shared-debug.jks` is public and is used for debug builds only.

| Secret | Value |
|---|---|
| `FOLDDESK_KEYSTORE_BASE64` | `base64 -w 0` of the PKCS12 keystore |
| `FOLDDESK_KEYSTORE_PASSWORD` | keystore password |
| `FOLDDESK_KEY_ALIAS` | key alias (e.g. `folddesk`) |
| `FOLDDESK_KEY_PASSWORD` | key password (same as the keystore password for PKCS12) |

Without all four secrets, CI builds and tests everything but publishes **no** release (only a debug APK run artifact). CI refuses to publish if unit tests or lint fail, if the release APK is debuggable, unsigned or signed with the shared key, or declares a blocked permission. Each release carries the APK, its `.sha256` file, and both the APK and signing-certificate SHA-256 in the notes. The in-app updater checks that SHA-256 before installing.

Moving from a shared-key build (1.20.0 and older) to a private-key build needs a one-time uninstall: save a backup in **Settings → Backup & restore**, uninstall, install the new APK, restore, then re-add folder access and cloud sign-ins.

## Build via GitHub Actions
1. Every push to `main` (and **Run workflow** in the Actions tab) runs unit tests, lint (errors fail the build), the debug build and, with the signing secrets, the signed release.
2. Test results, the lint report and UI screenshots are attached to the `ci-screenshots` pre-release; the debug APK and reports are also run artifacts.

## Local Build in Android Studio
1. Open the project in **Android Studio Ladybug (2024.2+)** with JDK 17 and Android SDK 35.
2. Run unit tests (`./gradlew testDebugUnitTest`), lint (`./gradlew lintDebug`), and debug APK build (`./gradlew assembleDebug`).

Older review documents (`BUG_FIX_REPORT_v1.1.md`, `BUG_FIX_REPORT_v1.2.md`, `REVIEW_v1.2.1.md`) are kept as history.
