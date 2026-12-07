# FoldDesk OS Architecture

FoldDesk OS follows a clean, modular package architecture under `com.folddesk.os`, isolating desktop window mechanics, storage, foldable posture sensing, Android platform integration, and individual productivity tools.

## Module Breakdown

1. **`shell`** (`DesktopShellScreen`, `FoldDeskViewModel`): Root desktop surface, wallpaper engine, shortcut grid, Start Menu with search and recent apps, right-click / long-press desktop context menu, keyboard shortcut dispatcher, and notification panel.
2. **`windowmanager`** (`WindowManagerEngine`, `DesktopWindowFrame`, `WindowModels`): Pure Kotlin layout & z-order engine supporting drag, resize, edge snapping (left/right/top-maximize), side-by-side (hinge-aware), 4-window grid, cascade, minimize, maximize/restore, and independent window state.
3. **`taskbar`** (`DesktopTaskbar`): Adaptive bottom taskbar (compact on Cover Screen, expanded on Unfolded Inner Screen and DeX), Start button, pinned apps, running window strip, workspace badge, live clock/date, and battery status.
4. **`workspace`** (`WorkspaceManager`): Pre-seeds 8 desktop profiles (`General Productivity`, `Office Work`, `Geological Research`, `Document Management`, `AI and Research`, `Personal Planning`, `Photography`, `Custom Workspace`), supports creating/deleting custom profiles, and persists every window's bounds and payload to Room.
5. **`launcher`** (`AppLauncherRepository`, `AppLauncherWindow`): Lists launchable Android apps via `PackageManager` and provides Standard, Adjacent Split-Screen, and Freeform Bounds launch triggers.
6. **`files`** (`SafFileRepository`, `FileManagerWindow`): SAF-based file explorer with dual-pane toggle, folder creation, rename, explicit-confirmation delete, copy/move, and filename filtering.
7. **`viewer`** (`DocumentViewerWindow`, `CsvParser`): Native `PdfRenderer` PDF viewer with page controls and zoom, image viewer, text viewer, Markdown previewer, CSV table viewer, and external Office app handoff.
8. **`apps`**: Built-in native internal windows: `TextEditorWindow` (multi-tab Markdown + auto-save + SAF export/share), `BrowserWindow` (multi-tab hardened WebView + bookmarks + history + DownloadManager), `CalculatorWindow` (`CalculatorEngine`), `NotesWindow`, `TasksWindow`, `CalendarWindow`, `ClipboardWindow`, and `ScratchpadWindow` (Touch, Mouse, and S Pen canvas).
9. **`webapps`** (`WebAppRepository`, `WebAppManagerWindow`): Runtime CRUD for custom web applications (pre-seeded templates for LifeOS, LifePilot, DriveSync, FoldFiles, Speakwell) without rebuilding the APK.
10. **`storage`** (`FoldDeskDatabase`, `Entities`, `Daos`, `PreferencesStore`): Local-first Room SQLite database + Jetpack DataStore Preferences.
11. **`foldable`** (`FoldableScreenManager`): Jetpack WindowManager (`WindowInfoTracker` + `WindowMetricsCalculator`) observer computing runtime dp bounds, cover vs. unfolded vs. DeX form factors, and fold posture (`FLAT`, `HALF_OPENED_BOOK`, `HALF_OPENED_TABLETOP`) without hard-coded device pixel dimensions.
12. **`androidintegration`** (`AndroidIntegrationManager`): Public Android API wrapper cleanly separating supported platform hooks from Samsung One UI system restrictions.
13. **`security`** (`SecurityManager`, `UrlSecurityPolicy`): EncryptedSharedPreferences (AES-256-GCM), WebView hardening, URL validation, and live permission disclosures.
14. **`settings`** (`SettingsWindow`): Appearance, wallpapers, immersive mode, workspace management, live foldable diagnostics, platform capability matrix, and privacy disclosures.

## Adding New Internal Applications in the Future
1. Add a new entry to `InternalAppType` in `windowmanager/WindowModels.kt`.
2. Create a Composable window in `apps/` (and an optional Room entity/DAO in `storage/`).
3. Wire the `when (win.appType)` branch in `shell/DesktopShellScreen.kt` and add an icon in `iconForAppType()`.
