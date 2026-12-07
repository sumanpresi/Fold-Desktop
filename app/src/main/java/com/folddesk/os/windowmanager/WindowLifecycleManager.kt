package com.folddesk.os.windowmanager

/**
 * Pure Kotlin window lifecycle coordinator (fixes B06 and B07).
 *
 * Rules:
 * - Only ACTIVE and VISIBLE windows on the active page are rendered into the Compose hierarchy.
 * - MINIMIZED windows transition to MINIMIZED (or SUSPENDED if heavy) and are UNMOUNTED from UI,
 *   so they consume zero UI/WebView/PdfRenderer memory and cannot receive touch, focus, or TalkBack events.
 * - Off-page windows transition to BACKGROUND (lightweight) or SUSPENDED (when exceeding the heavy LRU cap).
 * - All durable lightweight state lives in DesktopWindow.payload and Room, independent of UI composition.
 */
class WindowLifecycleManager(
    private val maxRetainedHeavyWindows: Int = 2
) {
    fun reconcileLifecycle(
        windows: List<DesktopWindow>,
        activePage: Int,
        activeWindowId: String?
    ): List<DesktopWindow> {
        val heavyVisibleIds = windows
            .filter { !it.isMinimized && it.pageIndex == activePage && it.appType.isHeavyResource }
            .map { it.id }
            .toSet()

        val remainingHeavyBudget = (maxRetainedHeavyWindows - heavyVisibleIds.size).coerceAtLeast(0)
        val retainedOffscreenHeavyIds = windows
            .filter { (it.isMinimized || it.pageIndex != activePage) && it.appType.isHeavyResource }
            .sortedByDescending { it.lastFocusedAt }
            .take(remainingHeavyBudget)
            .map { it.id }
            .toSet()

        return windows.map { w ->
            val state = when {
                w.isMinimized -> {
                    if (w.appType.isHeavyResource && w.id !in retainedOffscreenHeavyIds) {
                        WindowLifecycleState.SUSPENDED
                    } else {
                        WindowLifecycleState.MINIMIZED
                    }
                }
                w.pageIndex != activePage -> {
                    if (w.appType.isHeavyResource && w.id !in retainedOffscreenHeavyIds) {
                        WindowLifecycleState.SUSPENDED
                    } else {
                        WindowLifecycleState.BACKGROUND
                    }
                }
                w.id == activeWindowId -> WindowLifecycleState.ACTIVE
                else -> WindowLifecycleState.VISIBLE
            }
            if (w.lifecycleState == state) w else w.copy(lifecycleState = state)
        }
    }

    /**
     * Only ACTIVE and VISIBLE windows are mounted on screen.
     * Guarantees hidden/minimized/background/suspended windows can NEVER receive touch, keyboard focus,
     * TalkBack focus, or waste Compose layout/render cycles (fixes B06 & B07).
     */
    fun getMountedWindows(windows: List<DesktopWindow>): List<DesktopWindow> {
        return windows.filter {
            it.lifecycleState == WindowLifecycleState.ACTIVE ||
                it.lifecycleState == WindowLifecycleState.VISIBLE
        }
    }
}
