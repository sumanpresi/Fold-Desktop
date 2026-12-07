# FoldDesk OS v1.2 — Native Android Desktop Workspace for Samsung Galaxy Z Fold 8

FoldDesk OS v1.2 is a native Kotlin + Jetpack Compose + Material 3 desktop workspace for foldable Android devices, upgrading v1.1 with region-based separating-hinge tiling (B01), overlap-free tiled minimize/restore reflow (B02), atomic optimistic-lock document saves (B03/B04), SHA-256 verified SAF file transfers (B05), a bounded window lifecycle manager that unmounts hidden windows cleanly (B06/B07), Touch/Desktop modes, adaptive unified Start Menu, visual workspace switcher, and Room v3 migrations (`1 -> 2 -> 3` and `1 -> 3`).

## Quick Start: Build Debug APK via GitHub Actions
1. Push the `FoldDeskOS` folder to a GitHub repository (`main` branch).
2. Open the **Actions** tab and run **Build & Verify FoldDesk OS v1.2 APK**.
3. Download **`FoldDeskOS-v1.2-debug-apk`**, **`FoldDeskOS-v1.2-unit-test-report`**, and **`FoldDeskOS-v1.2-lint-report`** from the workflow run artifacts.
4. Optional signed release APK: configure `FOLDDESK_KEYSTORE_BASE64`, `FOLDDESK_KEYSTORE_PASSWORD`, `FOLDDESK_KEY_ALIAS`, and `FOLDDESK_KEY_PASSWORD` in repository secrets.

## Local Build in Android Studio
1. Open `FoldDeskOS` in **Android Studio Ladybug (2024.2+)** with JDK 17 and Android SDK 35.
2. Run `gradle wrapper --gradle-version 8.7` once locally if you wish to populate `gradle/wrapper/gradle-wrapper.jar` for `./gradlew`.
3. Run unit tests (`gradle testDebugUnitTest`), lint (`gradle lintDebug`), and debug APK build (`gradle assembleDebug`).
