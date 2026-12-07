# FoldDesk OS v1.1 — Bug-Fix and Stability Upgrade Report

This report documents every fix implemented in FoldDesk OS v1.1 on top of the v1.0 codebase in response to the independent technical inspection.

## Priority 1: Window Management Fixes

| Issue | Files Modified | Concrete Fix Implemented |
| :--- | :--- | :--- |
| 1–2. `FOUR_GRID` overlapping windows & `SIDE_BY_SIDE` / cover-screen out-of-bounds | `windowmanager/WindowManagerEngine.kt`, `windowmanager/WindowModels.kt` | Replaced modulo slot reuse with adaptive column/row fitting (`maxFittingCols`, `maxFittingRows`) strictly bounded by `[0, deskWidthDp] × [0, deskHeightDp]`. Resolved min-size conflicts via `effectiveMinW = min(minWidthDp, deskWidthDp)` and `effectiveMinH = min(minHeightDp, deskHeightDp)`. |
| 5. Overflow when windows cannot fit | `windowmanager/WindowManagerEngine.kt`, `shell/FoldDeskViewModel.kt`, `shell/DesktopShellScreen.kt`, `taskbar/DesktopTaskbar.kt` | Added explicit workspace pagination (`pageIndex`, `totalPages`, `< 1/2 >` page switcher in top bar, `Ctrl+PageUp/PageDown`, and taskbar `P1`/`P2` badges). |
| 6–7. Missing Compose keys & state destruction on minimize | `shell/DesktopShellScreen.kt`, `windowmanager/DesktopWindowFrame.kt` | Wrapped every window in `key(win.id) { ... }` and kept minimized/off-page windows mounted offscreen (`alpha = 0f`, `translationX = -100_000f`, `zIndex = -1000f`) instead of removing them from composition. |
| 8. Persisting per-window app state | `windowmanager/WindowModels.kt`, `apps/BrowserWindow.kt`, `apps/ScratchpadWindow.kt`, `viewer/DocumentViewerWindow.kt`, `files/FileManagerWindow.kt`, `apps/TextEditorWindow.kt`, `apps/NotesWindow.kt` | Extended `WindowPayload` to persist browser tabs & active tab ID, document viewer PDF page/zoom/scroll offset, file manager dual-pane flag & folder paths, text editor active tab & MD preview flag, selected note ID, and serialized scratchpad strokes. |
| 9. Maximized window restore after restart / missing `restoreRect` | `storage/Entities.kt`, `storage/FoldDeskDatabase.kt`, `workspace/WorkspaceManager.kt`, `windowmanager/WindowManagerEngine.kt` | Added `restoreXDp/YDp/WidthDp/HeightDp` and `pageIndex` columns in Room v2 (`MIGRATION_1_2`) and added a deterministic fallback rect inside `toggleMaximize()` so restoring a maximized window with `restoreRect == null` always un-maximizes cleanly. |
| 10. Resize dimensions not persisted immediately | `windowmanager/DesktopWindowFrame.kt`, `shell/FoldDeskViewModel.kt`, `shell/DesktopShellScreen.kt` | Added `onResizeEnd` callback on the resize grip wired to `viewModel.finishResizeWindow(win.id)`. |
| 11. Saved `layoutMode` not restored | `workspace/WorkspaceManager.kt`, `shell/FoldDeskViewModel.kt` | Replaced `loadWorkspaceWindows` with `loadWorkspaceState()` returning `LoadedWorkspaceState(workspaceId, layoutMode, windows)` and restoring `_layoutMode.value` on startup and workspace switch. |
| 12. Non-atomic / concurrent workspace saves | `storage/Daos.kt`, `workspace/WorkspaceManager.kt`, `shell/FoldDeskViewModel.kt` | Added `@Transaction saveWorkspaceAtomically()` in `WorkspaceDao`, serialized all save/load/delete operations via a `Mutex` in `WorkspaceManager`, and wrapped saves in `NonCancellable`. |

## Priority 2: Data Protection Fixes

| Issue | Files Modified | Concrete Fix Implemented |
| :--- | :--- | :--- |
| 1. Reopening SAF file overwrites unsaved local draft | `apps/EditorConflictResolver.kt`, `apps/TextEditorWindow.kt`, `storage/Entities.kt` | Added `hasUnsavedChanges`, `lastSyncedDiskHash`, and `revision` to `EditorDocumentEntity`. Reopening a SAF URI checks existing Room drafts and displays a non-destructive conflict banner (`Keep Draft` / `Reload Disk`) instead of overwriting. |
| 2. Data loss during autosave debounce on close/minimize/switch | `apps/TextEditorWindow.kt`, `apps/NotesWindow.kt`, `shell/FoldDeskViewModel.kt` | Added immediate `flushDirtyNow()` triggered on tab switch, `DisposableEffect.onDispose`, `Lifecycle.Event.ON_PAUSE`/`ON_STOP`, and `Ctrl+S`, backed by `viewModelScope` + `NonCancellable`. |
| 3. Simultaneous editing in multiple windows | `apps/EditorConflictResolver.kt`, `apps/TextEditorWindow.kt` | Tracks document `revision`; auto-pulls newer changes when local buffer is clean and surfaces a `Load Latest` / `Keep Mine` / `Save Copy` banner if both windows diverge. |
| 4. Unbounded memory read for large text files | `files/SafFileRepository.kt`, `viewer/DocumentViewerWindow.kt`, `apps/TextEditorWindow.kt` | Replaced `stream.readBytes()` with `BoundedStreamReader.readTextBounded()` using an 8 KB buffer loop capped at 512 KB, with explicit truncation banners and write-protection against overwriting truncated files. |
| 5–7. File copy/move verification & conflicts | `files/SafFileRepository.kt`, `files/FileManagerWindow.kt` | Implemented `FileTransferPolicy` and `transferFileToFolder()`: generates unique filenames on destination conflict, verifies exact copied byte count against source size, deletes partial copies on mismatch, and returns `FileTransferResult.PartialSuccess` if source deletion fails during a move. |
| 8. Persisted SAF URI validation | `files/SafFileRepository.kt`, `files/FileManagerWindow.kt` | Added `hasPersistedTreePermission()` validating `contentResolver.persistedUriPermissions` and prompting re-authorization if expired. |
| 9. Confidential local data in cloud backups | `app/src/main/AndroidManifest.xml`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml` | Set `android:allowBackup="false"` and explicitly excluded `folddesk_os.db*`, `folddesk_secure_prefs.xml`, `documents/`, and `datastore/` in backup/data-extraction XMLs. |

## Priority 3: Z Fold Optimisation Fixes

| Issue | Files Modified | Concrete Fix Implemented |
| :--- | :--- | :--- |
| 1–2. Cover/Unfolded transitions & state preservation | `shell/FoldDeskViewModel.kt`, `windowmanager/WindowManagerEngine.kt` | Saves `preCoverRects` when folding to `COVER_COMPACT` and restores unfolded freeform geometry when unfolding; preserves all window payloads across fold/unfold/rotation. |
| 3. Actual hinge geometry (Book & Tabletop) | `foldable/FoldableScreenManager.kt`, `windowmanager/WindowManagerEngine.kt` | Maps `FoldingFeature.bounds` into `HingeGeometryDp` (both vertical Book and horizontal Tabletop hinges) and splits tiles cleanly around the hinge bounds. |
| 4. Narrow cover-screen usability | `windowmanager/DesktopWindowFrame.kt`, `taskbar/DesktopTaskbar.kt`, `shell/DesktopShellScreen.kt` | Enlarged cover-screen window control buttons to `36.dp`, resize grip to `30.dp`, adaptive Start menu / notification panel widths, and scrollable taskbar strips. |
| 6. `Ctrl + S` keyboard shortcut | `shell/DesktopShellScreen.kt`, `shell/FoldDeskViewModel.kt`, `apps/TextEditorWindow.kt`, `apps/NotesWindow.kt` | Added `saveSignal: SharedFlow<String>` wired to `Ctrl+S`, flushing and saving the currently focused Text Editor or Notes window. |
| 7. Optional non-root Android Home / Launcher Mode | `AndroidManifest.xml`, `androidintegration/AndroidIntegrationManager.kt`, `settings/SettingsWindow.kt` | Added disabled-by-default `.LauncherAlias` (`CATEGORY_HOME`) toggled via `PackageManager.setComponentEnabledSetting()` with a Settings switch and shortcut to Default Home App settings. |

## Priority 4: Browser & Web Application Fixes

| Issue | Files Modified | Concrete Fix Implemented |
| :--- | :--- | :--- |
| 1–2. Per-tab state & WebView leak prevention | `apps/BrowserWindow.kt` | Per-tab `WebView` pool mounted inside a `FrameLayout`; pauses WebViews (`onPause()`) when minimized/hidden, resumes (`onResume()`) when restored, and calls `stopLoading()` + `loadUrl("about:blank")` + `removeAllViews()` + `destroy()` on tab close and window close. |
| 3. Shared cookie behavior disclosure | `security/SecurityManager.kt`, `webapps/WebAppManagerWindow.kt`, `settings/SettingsWindow.kt` | Added honest single-process `CookieManager` disclosure and a "Clear WebView Cookies & Site Data" control in Settings. |
| 4–6. Redirect URL validation, OAuth handoff & web app settings | `security/SecurityManager.kt`, `apps/BrowserWindow.kt`, `webapps/WebAppManagerWindow.kt` | Validates all navigation & redirect URLs in `shouldOverrideUrlLoading`, hands off OAuth domains to Chrome Custom Tabs, and honors `desktopMode` and `preferExternalBrowser` consistently. |

## Priority 5: Build & CI/CD Fixes

| Issue | Files Modified | Concrete Fix Implemented |
| :--- | :--- | :--- |
| 1. Gradle wrapper scripts | `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.properties` | Added POSIX `gradlew` (executable) and Windows `gradlew.bat` wrapper scripts. Note: `gradle-wrapper.jar` binary is intentionally omitted in this offline sandbox rather than shipping a fake binary; GitHub Actions invokes Gradle 8.7 directly via `gradle/actions/setup-gradle@v4`. |
| 4–5. GitHub Actions release signing & guaranteed Debug APK | `.github/workflows/build-apk.yml`, `app/build.gradle.kts` | Uploads `FoldDeskOS-debug-apk` immediately after `assembleDebug` before release builds; decodes `FOLDDESK_KEYSTORE_BASE64` into `$RUNNER_TEMP/folddesk-release.jks`, runs `assembleRelease` with `continue-on-error: true`, and cleans up the temporary keystore in `if: always()`. |
