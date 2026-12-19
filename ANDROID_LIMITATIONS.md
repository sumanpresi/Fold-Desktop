# Android and Samsung limitations (FoldDesk 1.21.1)

FoldDesk is an ordinary Android app. It does not use root, Shizuku, hidden APIs, device-owner rights or shell commands, so some things are only possible through Android's own screens.

## USB drives and SD cards
- **FoldDesk cannot unmount a drive.** Unmounting needs a system-only permission. "Prepare to remove" makes FoldDesk stop using the drive and opens Android's storage page, where *you* tap **Unmount**.
- Which page opens depends on the phone. Most open the drive's own page; some open general storage settings; if none opens, FoldDesk shows where to find Unmount (on Samsung: Settings › Battery and device care › Storage › ⋮ › Advanced › *drive* › Unmount).
- FoldDesk can only see its own windows. Another app writing to the drive is not visible to FoldDesk; Android's Unmount handles that.
- "Safe to unplug" is shown only when Android itself reports the drive unmounted or removed.

## Recycle Bin
- **FoldDesk Recycle Bin** only contains files deleted in FoldDesk's File Explorer. It works on folders you allowed FoldDesk to use. Some cloud folders can't move files; there FoldDesk can only delete permanently (and says so before deleting).
- Restoring after the original folder is gone offers two places: the recreated original folder, or the top of the same location. Restoring into a different allowed location isn't offered, because Android can only *move* within one location (other places would need a copy).
- **Device media trash** lists only what Android's MediaStore exposes (photos, videos, audio, some files). Android shows its own confirmation for every restore or permanent delete, and empties this trash itself after about 30 days.
- **Samsung My Files Trash and Gallery Trash are private to Samsung's apps.** FoldDesk cannot list, restore or empty them; it only opens those apps.

## Updates and signing
- FoldDesk 1.20.0 and older were signed with a public key; 1.20.1+ use a private key. Moving across that change needs one backup → uninstall → install → restore. Later updates install normally.
