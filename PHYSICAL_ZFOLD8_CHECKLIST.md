# Physical Samsung Galaxy Z Fold 8 Verification Checklist (v1.2)

## 1. Hinge-Aware Regions & Tiled Reflow (B01, B02)
- [ ] Half-fold Z Fold 8 into **Book posture** (vertical separating hinge), open 6 windows, tap **Adaptive Grid**: confirm 3 windows on left half, 3 on right half, zero windows crossing the crease.
- [ ] Half-fold into **Tabletop posture** (horizontal separating hinge), open 4–6 windows, tap **Adaptive Grid**: confirm top and bottom regions stay separated across the hinge.
- [ ] Unfold fully flat: verify `isSeparating = false` in Settings > Foldable Diagnostics and confirm the full screen tiles as a single unified canvas without an artificial gap.
- [ ] Open 4 windows in Grid, minimize window 1 (confirm remaining 3 reflow), then restore window 1 from taskbar: confirm all 4 occupy 4 distinct non-overlapping slots.

## 2. Concurrency, Dirty State & Verified File Moves (B03, B04, B05)
- [ ] Open two Text Editor windows showing the same document; edit both simultaneously and verify the conflict banner (`Load Latest` / `Keep Mine` / `Save Copy`) prevents silent overwrite.
- [ ] Type rapidly while save is running and confirm the status badge accurately transitions `UNSAVED -> SAVING -> SAVED` without prematurely clearing dirty state.
- [ ] Copy and Move a large file in File Manager; observe live progress bar, test **Cancel** mid-transfer (verify partial file is deleted and source stays intact), and verify completed move reports SHA-256 verification.

## 3. Lifecycle Memory Cap, Hidden Window Isolation & Ergonomics (B06, B07)
- [ ] Enable **TalkBack** and minimize a window: swipe through screen elements and confirm the minimized window cannot be focused or read by TalkBack.
- [ ] Open 3+ Browser windows / PDF viewers, minimize two of them, and confirm taskbar shows `[Zz]` suspended state and RAM remains bounded.
- [ ] Switch between **Touch Mode** (verify 48 dp buttons & draggable split divider) and **Desktop Mode** (connect Bluetooth mouse + keyboard, test hover/compact controls, double-click title bar maximize, edge snap preview, and `Ctrl+N/S/W/Tab/F/PageUp/PageDown/Esc`).
- [ ] Switch to **NGDR Project Management** via the **Visual Workspace Switcher** (verify miniature layout preview) and confirm taskbar shortcuts, UI scale, and wallpaper restore cleanly.
