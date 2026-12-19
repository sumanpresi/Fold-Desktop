# What FoldDesk can take from Taskbar and similar projects (Dec 2026)

FoldDesk is a normal app installed from an APK: no root, no Shizuku, no accessibility or notification-listener
service (Google Play Protect blocks sideloaded apps that declare those). That decides what can be copied.

**Licences.** FoldDesk has no LICENSE file yet. Apache-2.0 projects (Taskbar, libtaskbar, Google's samples) can be
used with attribution. GPL-3.0 projects (Mi-Freeform, DroidGestures, possibly SmartDock / FreeformShell) can only be
*studied*: copying their code would make FoldDesk GPL-3.0 too. Everything in 1.21.0 is FoldDesk's own code.

## Already in FoldDesk (before 1.21.0)
| Taskbar feature | FoldDesk |
|---|---|
| Start menu, pinned apps, app search | Start (favourites + A–Z), taskbar pins, universal search |
| Freeform launch of Android apps | Pop-up launch with launch bounds, Fill desktop / Default size |
| Window snapping to halves, hinge-aware | Snap layouts for FoldDesk windows; halves follow the hinge |
| Multiple desktops, Task View | Desktops + Task View (Win+Tab) |
| Above-other-apps panels (overlay) | "Show Start and taskbar menus above pop-up apps" (1.20.14) |
| Keyboard shortcuts | Win+1..9, Alt+Tab, Win+D/E/I/A/N/S |

## Added in 1.21.0
1. **Recent apps on the taskbar** (Taskbar's core idea). Uses Usage access, which FoldDesk already declares for the
   Storage page; off by default.
2. **Android widgets on the Widgets board** (Taskbar's Dashboard / AppWidgetHost). Public API; Android asks the
   person once. Win+W opens the board in every style.
3. **Window presets** for Android apps: Left half, Right half (hinge-aware), Phone size (Taskbar's launch presets).

## Worth doing next (no special permissions)
- **Taskbar position**: top, left or right docking. Big layout change (vertical taskbar), needs device testing.
- **libtaskbar-style "secondary home"**: when DeX or an external monitor is connected, open FoldDesk there as the
  home screen (Taskbar does this with a `SECONDARY_HOME` activity). Needs a test with a USB-C monitor.
- **Hinge-aware FoldDesk windows in tabletop posture** (Jetpack `FoldingFeature`, horizontal hinge): keep windows
  on the top half, controls on the bottom half, like Google's `SplitLayout` sample.
- **Recent apps panel in Start** ("Recommended" list) reusing the same Usage-access data.

## Needs Shizuku (a separate app the person installs and starts over wireless debugging)
These are the GPL / Shizuku projects in the list. They give real power, but every phone restart needs Shizuku
started again, and Samsung can change the hidden APIs in any One UI update.
- **Move/resize other apps' windows after they open** (`IActivityTaskManager.resizeTask`, SmartDock / FreeformShell).
  Today FoldDesk can only choose a size when it *opens* an app.
- **Isolated freeform displays** (Mi-Freeform: hidden display APIs).
- **On-screen trackpad that moves a real mouse pointer** (`IInputManager.injectInputEvent`, android-desktop-touchpad).
  The touch maths (relative movement with acceleration, 1-finger tap, 2-finger right-click/scroll, drag) from
  termux-x11 could be re-implemented without Shizuku for FoldDesk's *own* windows only.
- **3/4-finger touchpad gestures** (DroidGestures: uinput). Needs root or Shizuku.

Recommendation: keep FoldDesk Shizuku-free by default, and if wanted later add an *optional* "Advanced (Shizuku)"
module that turns these on only when Shizuku is running.
