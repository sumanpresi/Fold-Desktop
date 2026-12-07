# FoldDesk OS v1.2 — Performance Measurement Plan (No Fabricated Benchmarks)

Because Android hardware/emulator profiling cannot run inside this offline build sandbox, **no performance numbers are invented here**. Use the steps below on your Samsung Galaxy Z Fold 8 (with a Release or profileable Debug build in Android Studio Profiler) to record true measurements:

## Metrics to Measure on Galaxy Z Fold 8
1. **Cold Startup Time:** Run `adb shell am start-activity -W com.folddesk.os.debug/com.folddesk.os.MainActivity` (record `TotalTime` and `WaitTime` across 5 cold starts).
2. **Window Opening & Switching Time:** Use Android Studio **CPU Profiler (System Trace)** while tapping Notes, File Manager, Browser, and PDF Viewer; measure frame render latency against the 120 Hz (`8.3 ms`) and 60 Hz (`16.6 ms`) jank thresholds.
3. **Memory Consumption (1, 4, and 8 Windows):** Run `adb shell dumpsys meminfo com.folddesk.os.debug` with 1 window, 4 windows, and 8 windows (recording `TOTAL PSS`, `Native Heap`, and `Graphics`).
4. **Browser Tab & PDF Viewer Memory Verification (B06):** Open 4 browser tabs and 2 PDF viewers, record `dumpsys meminfo`, then minimize/paginate to confirm `WindowLifecycleManager` unmounts hidden windows and `BrowserWindow` suspends tabs beyond 2 live WebViews (verify `Native Heap` / `WebView` PSS drops).
5. **Battery Consumption:** Run `adb shell dumpsys batterystats --reset`, use FoldDesk for 30 minutes of active document + browser work, then inspect `adb shell dumpsys batterystats com.folddesk.os.debug`.
