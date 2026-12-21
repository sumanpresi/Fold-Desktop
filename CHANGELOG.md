# Changelog

## 1.23.0 — Eject without Shizuku
- **FoldDesk can now eject USB drives and SD cards by itself, without the Shizuku app.** Set it up once from the eject sheet (**Set up eject without Shizuku**): turn on Wireless debugging, tap "Pair device with pairing code" and type the 6-digit code into FoldDesk. This is the same method Shizuku uses to start, built into FoldDesk.
- After that, **Eject** works even after the phone restarts: when Shizuku isn't running, FoldDesk switches Wireless debugging on just for the eject, unmounts the drive, and switches it off again.
- Needs **Wi-Fi** at the moment you eject (Android runs Wireless debugging only on Wi-Fi). Without Wi-Fi, or before the set-up, Eject still opens Android's storage page as before (the manual way), and Shizuku still works if you use it.
- The pairing can be removed any time (Forget pairing in the set-up window, or Wireless debugging › Paired devices). FoldDesk's pairing key stays on this phone and isn't included in backups.

## 1.22.1 — safer updates, errors in bug reports
- **Old public signing key removed.** `app/folddesk-shared-debug.jks` had a public password, so anyone could sign a fake FoldDesk update that installs over 1.20.0 or older and reads its data. It is gone from the project; debug builds use the machine's own debug key (or your own git-ignored `app/local-debug.jks`). The release check still refuses any APK signed with the old key, using its certificate fingerprint. If you are still on 1.20.0 or older, move to a current release (Settings › Backup & restore, uninstall, install, restore).
- **Updates are checked strictly.** The updater now refuses a release that has no SHA-256 file, a download that isn't signed, or an install whose signature it can't read. Before, those cases skipped the check. Android's installer still makes the final signature check, as before.
- **Bug and crash reports list errors FoldDesk caught.** File operations, folder access, OneDrive sign-in, backups and the desktop's own state used to drop failures silently. They are now written to the system log and to a new "Errors FoldDesk caught recently" section in every bug and crash report, so a report shows what actually failed.
- Docs: old review and test reports moved to `docs/history/`; version headings brought up to date.
- No new permissions.

## 1.22.0 — automatic drive eject (FoldFiles' way), manual route kept
- **Eject now unmounts the drive by itself** when the free **Shizuku** app is running, the same way FoldFiles does: FoldDesk closes its File Explorer windows on the drive, saves everything onto it, then asks Android to unmount it (`sm unmount`, run through Shizuku) and says "You can unplug it now" only once Android reports it unmounted. The first time, Shizuku asks whether FoldDesk may use it.
- **Manual route kept as the fallback.** Without Shizuku (not installed, not started since the phone restarted, permission refused, or any error) FoldDesk opens Android's storage page as before, where you tap Unmount, and the sheet explains why it couldn't eject by itself. When Shizuku would help, an **Open Shizuku** button starts it (or opens its download page). The **Open Android storage settings** button is still on the sheet if you prefer the manual way.
- No new Android permissions. FoldDesk adds Shizuku's small library and its standard hand-over point, which only Android and Shizuku can reach.

## 1.21.0 — ideas from Taskbar (Bliss OS): recent apps, Android widgets, window presets
Three features modelled on [farmerbb/Taskbar](https://github.com/farmerbb/Taskbar) (Apache-2.0; ideas only, FoldDesk's own code). See `TASKBAR_FEATURE_STUDY.md` for the full comparison.
- **Recent apps on the taskbar** (Settings › Taskbar › Show recently used apps): the Android apps you used in the last 24 hours appear after your pinned apps, so you can jump back in one tap. Choose Off / 3 / 5 / 8. It needs Android's **Usage access** for FoldDesk (the button opens the right page); without it nothing is read or shown. Long-press or right-click a recent app to pin it or remove it from the list.
- **Your phone's own widgets on the Widgets board** (tap the weather on the taskbar, or **Win+W** in any style): **Add widget** lists every widget on the phone (clock, calendar, Google search, Keep, music…). The first time, Android asks whether FoldDesk may show widgets. Each widget has a ✕ to remove it. Widgets that need setting up open their own set-up screen.
- **Window presets for Android apps** (long-press or right-click an app on the taskbar): **Left half**, **Right half** and **Phone size**, next to Fill desktop. When the Fold is half-open like a book, the halves stop at the hinge so no window sits across the crease. As before, Android applies a size when it opens the app's window; if it's already open, close it with its ✕ and open it again.
- No new permissions.


## 1.20.14 — taskbar shows the apps that fit; menus above pop-up apps
- **Pinned apps use the taskbar's real free space.** They used to get a fixed share of the screen width, so apps went into "^ More" while the taskbar still had empty room. Now "^" appears only when they really don't fit.
- **New: Settings › Taskbar › Show Start and taskbar menus above pop-up apps.** Android keeps pop-up apps (Calculator, Spotify…) above FoldDesk, so the Start menu, the "^" apps panel, notifications and Quick settings could open behind them. Turn on Android's "Display over other apps" for FoldDesk (the button in Settings opens the right page) and these open on top. FoldDesk uses it only while one of them is open and only over its desktop area; turn it off any time. Without it, everything works as before.

## 1.20.13 — File Explorer titles; pop-up windows explained
- **File Explorer's title shows the folder it's in** (Documents, Imobile, Recycle Bin, a Google Drive folder…), as on Windows. It used to stay "This PC" whatever folder was open.
- Android always keeps **pop-up apps** (Spotify, Calculator…) above full-screen apps, FoldDesk included; no app can change that. The first time you open a FoldDesk window while a pop-up is open, FoldDesk now explains this once and how to tuck the pop-up away (tap – on its title bar).

## 1.20.12 — Android app pop-ups stay on the desktop
- Android apps opened from FoldDesk (Calculator, Spotify, YouTube…) now open **inside FoldDesk's desktop area**, centred between the top bar and the taskbar, instead of centred on the whole screen where they could cover the taskbar. Side by side / Grid / Cascade for pop-ups use the real desktop area too.
- New in an app's taskbar menu (long-press or right-click its icon): **Fill desktop (keep taskbar)**, the biggest size that still keeps the taskbar visible, and **Default size**. "Open full screen" is now labelled "(leaves FoldDesk)".
- What FoldDesk can't do: an Android app's pop-up window belongs to Android (One UI), including its title bar buttons. FoldDesk can only suggest its size when it opens it, can't add buttons to it, and can't stop One UI's own full-screen button from taking the app out of FoldDesk. Use **Fill desktop** instead of that button.

## 1.20.11 — subtle window animations
- Opening or restoring a window (from the taskbar, Start or a shortcut) rises it a little from the taskbar while it fades in; minimizing shrinks it toward the taskbar and fades it out, like Windows 11. About 0.17 s, so nothing feels slower.
- Off when Android's animations are off (Settings › Accessibility › Remove animations).

## 1.20.10 — desktop reliability (Phase 1)
- **Dragging a maximized window** restores it to its normal size under your finger or pointer, as on Windows. It used to jump back to where it was before it was maximized.
- **Keyboard shortcuts work without first tapping a text field.** Android only sends keys to a focused element; FoldDesk now catches the shortcuts no element used.
- **Escape** is left for the app in the window when there is nothing for the desktop to close (it was always taken). It now also closes Quick settings, Search and Widgets.
- Fixed a crash when opening **Notes** while its notes were still loading from the database.
- New Windows shortcuts: **Alt+F4** closes the active window, **Win+D** shows the desktop (again brings the windows back), **Win+E** File Explorer, **Win+I** Settings, **Win+A** Quick settings, **Win+N** notifications. Android or One UI may keep some Win-key combinations for itself.

## 1.20.9 — notification center at the bottom right, apps reopen at their last size
- Tapping the bell (or the clock) opens FoldDesk's notification center **above the bottom-right corner of the taskbar**, like Windows. It stays on screen on the cover screen, the unfolded screen, in portrait and landscape and in resized windows; long lists scroll. It stays at the physical bottom right in right-to-left languages too.
- Close it with the bell, the ✕, **Back**, **Escape**, or a tap outside it.
- Each FoldDesk message has its own **✕**, plus **Clear all**; the badge always shows how many are left. The bell is always visible.
- **Phone notifications** (WhatsApp, SMS…) stay in Android's own panel, and the notification center says where to find it (swipe down from the top). FoldDesk doesn't read other apps' notifications: Google Play Protect blocks installing a file-installed app that can, so this build keeps them private to Android.
- Fixed: two FoldDesk messages arriving in the same millisecond could crash the list.

- Fixed: on the unfolded screen in portrait, the taskbar was wider than the screen and pushed the clock and bell off the right edge. The tray now always keeps its place; the pinned apps get the space that's left.

**Apps reopen at their last size**
- Close a window and open the same app again: it comes back at the size and place it had (maximized if it was maximized), as on Windows. Each app and web app is remembered separately, on this phone only. A second window of the same app opens slightly offset so both are visible; a size from the big screen is fitted to the cover screen.

## 1.20.8 — select many files, Windows 11 right-click menu, windows keep their size
**Selecting files (phone folders, Google Drive, OneDrive)**
- **Mouse:** click selects one; **Ctrl+click** adds or removes; **Shift+click** selects a range. Hovering a file shows a **check box**: click it to add that file without a keyboard.
- **Finger:** **long-press** a file to start selection mode: check boxes appear, taps tick more files, and the bar shows **Select all** and **Done**. Untick the last file (or tap Done) to stop.
- Google Drive and OneDrive now work the same way as phone folders: tap selects, tap again or double-tap opens.

**Right-click menu, like Windows 11** (right-click, or long-press with a finger)
- Icon row on top: **Cut, Copy, Rename, Share, Delete** (Share sends files through Android's Share menu).
- Then **Open**, **Open with…** (files) or **Open in new window** (folders), **Paste into folder** (folders, when something is cut or copied), **Copy as path**, **Select all**, **Properties**. With several files selected, it acts on all of them.
- Google Drive / OneDrive: **Rename, Share link, Delete**, then Open, Open in browser, offline copies, **Copy link**, Select all, Properties.

**Storage details** (This PC › Phone storage › tap the drive, or "Storage details")
- A coloured bar and list show what uses the phone's space: **Apps, Images, Videos, Audio, Documents & other, System & other**, and free space.
- **Largest files** (10 MB and up) with filters, newest location and size: tap to open; tick photos, videos or audio and **Move to Trash** (Android confirms; restorable for 30 days from the Recycle bin).
- **Biggest folders** (e.g. DCIM/Camera, WhatsApp media, Screenshots) and **Apps** by size (tap one for App info to clear its cache or uninstall).
- **Suggestions**: large videos, big downloads and installers, WhatsApp media, screenshots, app cache, plus what to allow for a complete picture (media access, Usage access, Download/Documents folders).
- **Ask Claude about it**: sends a text summary (folder and file names with sizes, never file contents) to your Claude chat for clean-up advice.

**Windows keep their size**
- Opening a window or app no longer resizes the File Explorer (or any window). A tiled desktop (Side by side / Grid) becomes free-form when you open another window, so nothing already open moves; choose a layout again to re-tile.
- When the keyboard or split screen makes the desktop smaller, windows shrink to fit and get their size back when the room returns.

**Google Drive and OneDrive header on one line**
- In File Explorer, the account bar of Google Drive / OneDrive is now a single slim line: your e-mail with the free space under it, a compact search box, New folder and Refresh. The tall search field on its own line is gone, so the file list gets that space back. In a narrow window the free space is shortened ("4482.5 GB free") and New folder becomes an icon.

## 1.20.7 — resize windows from every edge and corner
- **Every FoldDesk window** (File Explorer, Settings, Notes, the browser…) now resizes from all four edges and all four corners, as on Windows. Drag just outside or right on a window's edge; the opposite side stays put. The bottom-right grip still works.
- The resize areas are a little wider for a finger than for a mouse. Beside the title bar they stay outside the window, so the minimize, maximize and close buttons are never covered.
- Windows still can't be made smaller than the minimum size or dragged past the screen edge. Maximized windows don't resize until restored.

## 1.20.6 — taskbar icons minimize and restore, bug reports to one Claude chat
- **Tap a taskbar icon of an open app** (File Explorer, Settings, Notes…): it no longer opens another window. If that app is in front, its windows minimize; tap again and the last one comes back. If it's behind another window or minimized, it comes to the front. Win+1…9 works the same way.
- **New window:** long-press (or right-click) the icon and choose **New window** when you really want a second one.
- Built-in apps with an open window now show the accent bar under their taskbar icon.
- **Bug report chat (Settings › Updates & bug reports):** paste the link of your Claude chat once. Report a bug then shows **Send to my chat**: it copies the report, saves the screenshot and photos to Pictures › FoldDesk bug reports, and opens that chat, so you just paste and attach. Crash reports go there too. **Share…** is still in the dialog, and if the chat can't be opened FoldDesk falls back to the Share menu. Pictures FoldDesk saved there are removed after 7 days. Leave the link empty to keep the old Share menu.

## 1.20.5 — photos in bug reports, a Downloads page, clearer Recycle Bin
- **Report bug → Add photos:** attach up to 5 screenshots or photos from the gallery through Android's photo picker (no storage permission needed). They are shared together with the report.
- **Downloads opens:** Android 11+ doesn't let any app open the whole Download folder, so tapping Downloads used to leave you on This PC. It now opens a Downloads page: folders you added inside Download, the photos, videos and music in Download (with the media permission), **Open a file…** (Android's picker, opened at Download, for PDFs, documents, APKs and more), **Add a folder inside Download…** and **Show all in Android**.
- **Recycle Bin:** "Select all", Restore and Delete only appear when a section has items, so an empty bin no longer shows a checkbox that does nothing.

## 1.20.4 — clear Google Drive sign-in errors, no hidden APIs
- **Google Drive sign-in:** FoldDesk now shows Google's real reason. A refused signing key (DEVELOPER_ERROR 10, e.g. after the move to the private key) says so and shows the exact package and SHA-1 to register in Google Cloud, instead of "cancelled or refused". Network errors and real cancellations are named as such.
- **No hidden APIs:** removed a reflection call to the hidden `ActivityOptions.setLaunchWindowingMode` used for pop-up launches. Android blocks it for apps (it never worked); pop-ups still use the public launch-bounds API. A test now fails the build if hidden-API reflection is added again.

## 1.20.3 — Prepare to remove, a complete Recycle Bin
**External storage**
- "Eject" is now **Prepare to remove**: a FoldDesk sheet shows the drive, its live Android status and what will happen, then opens Android's storage page, where Android does the final unmount. FoldDesk never claims to unmount a drive itself.
- FoldDesk warns about open editor/viewer windows that use files on the drive, closes its File Explorer windows on it, and shows **"safe to unplug"** as soon as Android reports the drive unmounted or removed.
- If the phone won't open its storage settings, the sheet explains where to find Unmount instead of failing silently.
- Drive state refreshes when FoldDesk returns to the front; unplugged drives disappear from the desktop, taskbar and File Explorer.

**Recycle Bin**
- Three clearly separate parts: **FoldDesk Recycle Bin** (fully managed), **Device media trash** (Android MediaStore; Android confirms every change) and **Samsung My Files / Gallery Trash** (private to Samsung; shortcuts only).
- Each item shows its original location, deletion time, size, and whether it can be restored.
- If the original folder is gone, FoldDesk asks: recreate the folder, or restore to the top of the location.
- Restore never overwrites: a name clash becomes "name (restored).ext".
- **Delete permanently** and **Empty FoldDesk bin** both ask for confirmation; emptying never touches Android's or Samsung's trash.
- Optional retention: keep until emptied (default), 30 or 60 days.
- Data safety: items on an unplugged drive are kept (they used to be dropped from the list); an item moved into the bin just before FoldDesk was stopped is recovered on the next start.
- Restore and delete are transactions: the intent is saved before any file is touched, a restore counts only once the item is verified in its folder with its final name, a half-done step is undone, and anything that can't be undone is kept as **Needs recovery** (where it is, what it should be called, what went wrong) with Restore to retry. A reported failure is checked against where the item really is.
- The bin's index is written crash-safely (flushed to disk, then atomically renamed); an interrupted write leaves the previous index intact.
- File Explorer's Delete dialog now leads with **Move to Recycle Bin**.

**Fixes found in the release-candidate audit**
- Returning to FoldDesk no longer rebuilds the storage-location list (which asks cloud apps for folder names on the main thread) unless a drive was attached or removed.
- Update check: the "every few hours" limit didn't work (FoldDesk asked GitHub on every start); it now does, and an update found earlier still shows its banner after a restart.
- Delete → Recycle Bin: the message no longer blames cloud folders for items that became "Needs recovery"; it says where to find them.
- Accessibility: each Recycle Bin item and "Select all" is one toggle with its selected state for TalkBack and keyboards (the row and its checkbox used to be two separate targets).

**CI**: new manual **signed QA build** (Run workflow on `main`, mode "qa"): signs and verifies exactly like a release after the owner approves the protected environment, and uploads the APK + SHA-256 as a workflow artifact only; no Release, tag or pre-release, read-only token. Release signing and checks now live in shared scripts used by both jobs. Pull requests also run `lintRelease` and an unsigned release build, still without secrets.

**Tests**: unit tests for drive-state mapping, settings fallback, URI-on-drive detection and every Recycle Bin path (recycle → restore, name clash, missing folder, delete permanently, empty, unplugged drive, retention, failures, process death, index from 1.20.2); Robolectric UI tests and screenshots at phone and unfolded sizes, rotation and activity recreation.

## 1.20.2 — clear version label, signing-key migration guide
- **Version label:** one format everywhere. The top bar and Start show "1.20.2"; Settings, Update and bug reports show "1.20.2 (build N · code M)". Build N is the GitHub run and matches the release tag; code M = N + 100 is Android's version code. (1.20.1's top bar showed only "build 113", which looked inconsistent with version code 213.)
- **Signing-key change guide:** when an update is genuine (SHA-256 matches the release) but signed with a different key, FoldDesk shows "needs a one-time reinstall" and a 4-step guide instead of a download error: save a backup (shows when it was saved), save the verified APK to Download, open App info to uninstall (enabled only after steps 1–2), then install and restore. Applies to installs of 1.20.1 or later; 1.20.0 and older can't be changed retroactively.

## 1.20.1 — secure release
- **Release signing:** public releases are signed only with a private key from GitHub Actions secrets; the public shared key is used for debug builds only. Without the secrets, CI publishes nothing. One-time uninstall needed when coming from 1.20.0 or older (backup → uninstall → install → restore).
- **Quality gate:** lint errors now fail the build (`abortOnError = true`); a release is published only after unit tests and lint pass and the APK is verified (signed with the private key, not debuggable, no blocked permissions).
- **Release evidence:** each release includes the APK's SHA-256 (`.sha256` file and notes) and the signing-certificate SHA-256. Test results and the lint report are published with each CI run.
- **Updater:** checks the downloaded APK against the release's SHA-256; explains clearly when an update uses a new signing key.
- **OneDrive:** sign-in tokens are stored only in encrypted storage. If the phone's encrypted storage fails, FoldDesk refuses to save the sign-in and explains why (it used to fall back to unencrypted storage). Tokens left unencrypted by older versions are moved into encrypted storage, or deleted if that isn't possible.
- **CI split (security):** a read-only `verify` job (tests, lintDebug, debug build) runs for pull requests and never references signing secrets; a separate `release` job runs only on `main` (push or manual run on main), in the protected `release` environment, adds `lintRelease`, and is the only place the signing secrets are used and releases are created.
- **Labels:** stale "v1.2" labels removed from the README, workflow, artifacts and the sample document.

## 1.20.0
- **Report bug** (Start menu, desktop long-press menu, Settings): screenshot + version, phone, fold state, open windows, recent messages and FoldDesk's own warnings/errors, shared through Android's Share menu.
- **Crash reports:** crashes are saved and offered for sending at the next start.
- **Update:** checks GitHub releases, downloads, verifies package/version/signing key and opens Android's installer.

## 1.19.x and older
See the GitHub release history and the commit log.
