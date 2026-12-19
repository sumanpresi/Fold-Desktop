# FoldDesk OS v1.2.1 — Code & UX Review Fixes

v1.2 had never been compiled: the CI workflow failed before reaching Gradle, and the code contained a Kotlin
compile error. v1.2.1 builds, passes the JVM unit tests, runs Lint and produces a debug APK in GitHub Actions.

## Build & CI
| Problem | Fix |
| :--- | :--- |
| `android-actions/setup-android@v3` tried to install the removed legacy `tools` package, so every run failed. | Install only `platform-tools`, `platforms;android-35`, `build-tools;35.0.0`. |
| `SafFileRepository.resolvePathFromRoot` did not compile (nullable `DocumentFile` receiver). | Explicit non-null types. |
| `gradlew` was a stub and `gradle-wrapper.jar` was missing. | Real Gradle 8.7 wrapper scripts and jar. |
| No `.gitignore` (build output and keystores could be committed). | Added. |

## Window manager & desktop
| Problem | Fix |
| :--- | :--- |
| Fold/hinge bounds are in whole-window coordinates but windows are laid out in the desktop canvas (below the top bar and status bar). A horizontal (tabletop) fold split the desktop away from the real crease by the height of the top bar and status bar. | View model tracks the canvas origin and translates the hinge (`deskHinge()`). |
| Desktop tap / long-press / right-click handlers were on the parent of all windows, so they also fired for touches **inside** windows (long-press in the editor opened the desktop menu; taps toggled the auto-hide taskbar). | Handlers moved to a background layer behind shortcuts and windows. |
| Window focus used `detectTapGestures(onPress)`, which misses presses consumed by children (text fields, lists, WebViews). | Observe the press in the `Initial` pointer pass without consuming it. |
| Every tap inside a window re-ran focus + layout and rewrote the whole workspace in Room. | No-op when the window is already in front. |
| Dragging a tiled window switched to free-form but left other windows on page 2+, so they vanished mid-drag. | Flatten pages when leaving tiled mode. |
| Every payload change (each keystroke in file search, each page load) rewrote the workspace. | 400 ms debounce. |

## Workspaces & settings
| Problem | Fix |
| :--- | :--- |
| Switching workspace set the new id before loading its windows; a save in that gap wrote the old windows into the new workspace. | Load first, swap id + windows together, block saves while switching. |
| A workspace with no photo wallpaper kept the previous workspace's photo. | Always apply the target value, including "none". |
| Choosing a wallpaper preset did nothing once a photo wallpaper was set (photo is drawn on top), and the photo could not be removed. | Preset clears the photo; DB stores the cleared value. |
| Workspace saves read a `StateFlow` that can lag a just-written DataStore value (pinned apps, wallpaper, UI scale saved stale). | Read DataStore directly when saving. |
| Theme button did nothing on first tap when theme = "follow system" in dark mode. | Resolve the effective theme. |
| Warning/conflict banners used Material's default purple. | Amber tertiary palette in both themes. |

## Editor & notes
| Problem | Fix |
| :--- | :--- |
| Ctrl+S only wrote the linked file if there were unsaved edits; auto-save (450 ms) almost always ran first, so Ctrl+S rarely wrote to disk. | Treat "nothing new to save" as success and still write the file. |
| Linked files were never marked as synced after writing, so reopening always showed "Local draft differs from disk". | Mark synced after a successful write (and after "Reload Disk"). |
| Deleting the open document / note left its text on screen with nothing behind it; anything typed next was silently lost. | Switch to another document / note. |

## Viewer & browser
| Problem | Fix |
| :--- | :--- |
| PDF pages were rendered with width and height capped separately, stretching large/landscape pages (e.g. A0 maps). | Uniform scale. |
| Images and photo wallpapers were decoded at full resolution (50–200 MP photos → OutOfMemoryError). | Downsampled decode. |
| Typing words in the address bar ("deccan traps basalt") was rejected as an unsafe URL. | Plain text becomes a DuckDuckGo search (`BrowserAddressBarTest`). |

## Design recommendations (not yet implemented)
1. **UI scale only changes font size.** The "UI scale" setting multiplies `fontScale` only; icons, title bars and touch targets stay the same size. Scale `density` too, or rename the setting to "Text size".
2. **Status labels are developer-facing.** Taskbar badges `[Min]` / `[Zz]`, save status "SAVED: Saved (Rev 3)", and notification text such as "Storage Access Framework" read as debug output. Use plain words ("Minimised", "Sleeping to save memory", "Saved").
3. **Too many top-bar buttons on the cover screen.** Seven icon buttons plus pager on a ~400 dp screen leave little room; collapse layout buttons into one "Arrange" menu on compact screens.
4. **Dragging a tiled window silently switches to free-form.** Show a short toast or snap the window back into the grid.
5. **Notes have no conflict protection.** Unlike the editor, two Notes windows on the same note overwrite each other (`upsert`). The `updateIfRevisionMatches` query already exists; use it.
6. **Cleartext http is blocked app-wide** (`usesCleartextTraffic=false`) but the browser accepts `http://` URLs, which then fail. Upgrade to https automatically or show a clear message.
7. **Auto-hide taskbar can be unreachable** when windows cover the whole desktop; add an edge swipe or keep a thin reveal strip.
