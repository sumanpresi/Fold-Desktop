package com.folddesk.os.windowmanager

import kotlin.math.max

/**
 * Windows 11 "Snap layouts": the grid of layouts shown from a window's maximize button. Each layout is a list
 * of zones given as fractions of the desktop (x, y, width, height), in the order Snap Assist fills them.
 */
enum class SnapLayout(val label: String, val zones: List<FloatArray>) {
    HALVES("Two halves", listOf(f(0f, 0f, .5f, 1f), f(.5f, 0f, .5f, 1f))),
    WIDE_LEFT("Large left, small right", listOf(f(0f, 0f, 2f / 3f, 1f), f(2f / 3f, 0f, 1f / 3f, 1f))),
    THIRDS("Three columns", listOf(f(0f, 0f, 1f / 3f, 1f), f(1f / 3f, 0f, 1f / 3f, 1f), f(2f / 3f, 0f, 1f / 3f, 1f))),
    LEFT_AND_STACK("Left half, two on the right", listOf(f(0f, 0f, .5f, 1f), f(.5f, 0f, .5f, .5f), f(.5f, .5f, .5f, .5f))),
    QUARTERS("Four quarters", listOf(f(0f, 0f, .5f, .5f), f(.5f, 0f, .5f, .5f), f(0f, .5f, .5f, .5f), f(.5f, .5f, .5f, .5f)));
}

private fun f(x: Float, y: Float, w: Float, h: Float) = floatArrayOf(x, y, w, h)

object SnapLayouts {
    /** Gap between snapped windows and around the desktop edge, in dp. */
    const val GAP = 6f

    /**
     * The desktop rectangle for [zone] of [layout]. On an unfolded Fold with a hinge down the middle, the two
     * halves of [SnapLayout.HALVES] follow the hinge regions so no window sits across the fold.
     */
    fun zoneRect(layout: SnapLayout, zone: Int, deskW: Float, deskH: Float, hingeRegions: List<DesktopRegionDp> = emptyList()): WindowRectDp {
        val w = deskW.coerceAtLeast(1f)
        val h = deskH.coerceAtLeast(1f)
        if (layout == SnapLayout.HALVES && hingeRegions.size == 2 && zone in 0..1) {
            val r = hingeRegions[zone]
            return WindowRectDp(r.x, r.y, r.width, r.height)
        }
        val z = layout.zones[zone.coerceIn(0, layout.zones.lastIndex)]
        // Inner edges get half a gap on each side, outer edges a full gap: every window ends up evenly spaced.
        val left = z[0] * w + if (z[0] == 0f) GAP else GAP / 2f
        val top = z[1] * h + if (z[1] == 0f) GAP else GAP / 2f
        val right = (z[0] + z[2]) * w - if (z[0] + z[2] >= 0.999f) GAP else GAP / 2f
        val bottom = (z[1] + z[3]) * h - if (z[1] + z[3] >= 0.999f) GAP else GAP / 2f
        return WindowRectDp(left, top, max(1f, right - left), max(1f, bottom - top))
    }

    /** Puts window [id] into [rect]: not maximized, and remembered size cleared (as Windows does when snapping). */
    fun snap(windows: List<DesktopWindow>, id: String, rect: WindowRectDp): List<DesktopWindow> {
        val top = (windows.maxOfOrNull { it.zIndex } ?: 0) + 1
        return windows.map { win ->
            if (win.id != id) win
            else win.copy(rect = rect, isMaximized = false, isMinimized = false, restoreRect = null, pageIndex = 0, zIndex = top)
        }
    }

    /** Windows that Snap Assist can offer: everything else on the desktop, most recently used first. */
    fun assistCandidates(windows: List<DesktopWindow>, exclude: Set<String>): List<DesktopWindow> =
        windows.filter { it.id !in exclude }.sortedByDescending { it.zIndex }

    /**
     * Order for the Alt+Tab switcher: most recently used first (highest zIndex), minimized windows last,
     * like Windows. The switcher starts on index 1, the window you were using before the current one.
     */
    fun altTabOrder(windows: List<DesktopWindow>): List<DesktopWindow> =
        windows.sortedWith(compareBy<DesktopWindow> { it.isMinimized }.thenByDescending { it.zIndex })
}

/** Snap Assist in progress: [zones] still empty in [layout], and the windows already placed. */
data class SnapAssistState(
    val layout: SnapLayout,
    val zones: List<Int>,
    val placed: Set<String>
)
