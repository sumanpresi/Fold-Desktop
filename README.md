# FoldDesk OS v1.2 — Native Android Desktop Workspace for Samsung Galaxy Z Fold 8

FoldDesk OS v1.2 is a native Kotlin + Jetpack Compose + Material 3 desktop workspace for foldable Android devices, upgrading v1.1 with region-based separating-hinge tiling (B01), overlap-free tiled minimize/restore reflow (B02), atomic optimistic-lock document saves (B03/B04), SHA-256 verified SAF file transfers (B05), a bounded window lifecycle manager that unmounts hidden windows cleanly (B06/B07), Touch/Desktop modes, adaptive unified Start Menu, visual workspace switcher, and Room v3 migrations (`1 -> 2 -> 3` and `1 -> 3`).

## Report bug & Update (v1.20.0+)
- **Report bug**: Start → bug icon, the desktop's long-press menu, or Settings → *Updates & bug reports*. FoldDesk screenshots itself and attaches its version, phone, fold state, open windows, recent messages and its own warnings/errors from the system log, then opens Android's Share menu (pick Claude). *Copy text* is a fallback.
- **Crash reports**: if FoldDesk crashes, it saves the error; next start asks *Send crash report?*.
- **Update**: FoldDesk checks this repo's latest GitHub release at start-up. A banner offers *Update*; it downloads the APK, checks it is FoldDesk, newer and signed with the same key, then opens Android's installer (one *Install* tap). The first time, Android asks to allow FoldDesk to install apps. The release notes (shown in the banner) come from the commit message.

## Quick Start: Build Debug APK via GitHub Actions
1. Every push to `main` builds automatically. To build on demand, open the **Actions** tab and run **Build & Verify FoldDesk OS v1.2 APK**.
2. Download **`FoldDeskOS-v1.2-debug-apk`**, **`FoldDeskOS-v1.2-unit-test-report`**, and **`FoldDeskOS-v1.2-lint-report`** from the workflow run artifacts.
3. Optional signed release APK: configure `FOLDDESK_KEYSTORE_BASE64`, `FOLDDESK_KEYSTORE_PASSWORD`, `FOLDDESK_KEY_ALIAS`, and `FOLDDESK_KEY_PASSWORD` in repository secrets.

## Local Build in Android Studio
1. Open `FoldDeskOS` in **Android Studio Ladybug (2024.2+)** with JDK 17 and Android SDK 35.
2. Run unit tests (`./gradlew testDebugUnitTest`), lint (`./gradlew lintDebug`), and debug APK build (`./gradlew assembleDebug`). The Gradle wrapper is included.

See `REVIEW_v1.2.1.md` for the v1.2.1 review fixes.
