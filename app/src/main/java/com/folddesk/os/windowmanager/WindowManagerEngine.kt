package com.folddesk.os.windowmanager

import java.util.UUID
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Which sides of a window a resize drag moves: one edge, or two for a corner. */
data class ResizeEdges(val left: Boolean = false, val top: Boolean = false, val right: Boolean = false, val bottom: Boolean = false) {
    companion object {
        val LEFT = ResizeEdges(left = true)
        val TOP = ResizeEdges(top = true)
        val RIGHT = ResizeEdges(right = true)
        val BOTTOM = ResizeEdges(bottom = true)
        val TOP_LEFT = ResizeEdges(left = true, top = true)
        val TOP_RIGHT = ResizeEdges(top = true, right = true)
        val BOTTOM_LEFT = ResizeEdges(left = true, bottom = true)
        val BOTTOM_RIGHT = ResizeEdges(right = true, bottom = true)
    }
}

/**
 * Pure Kotlin region-based multi-window layout, pagination, and state engine.
 *
 * Guarantees:
 * - B01: Separating vertical/horizontal hinges split the workspace into independent regions;
 *   non-separating flat hinges are NOT unnecessarily divided.
 * - B02: Minimizing, restoring, opening, or closing a window in any tiled mode recalculates
 *   layout and pagination so no two visible windows on the same page ever overlap.
 * - Every window rectangle stays strictly within [0, deskWidthDp] x [0, deskHeightDp].
 */
class WindowManagerEngine(
    private val minWidthDp: Float = 240f,
    private val minHeightDp: Float = 200f,
    private val gapDp: Float = 8f,
    private val snapThresholdDp: Float = 24f
) {
    private var nextZIndex = 10

    private fun effectiveMinW(regionWidthDp: Float): Float =
        min(minWidthDp, regionWidthDp.coerceAtLeast(1f))

    private fun effectiveMinH(regionHeightDp: Float): Float =
        min(minHeightDp, regionHeightDp.coerceAtLeast(1f))

    /**
     * Computes usable rectangular regions.
     * Divides around a hinge ONLY when hinge.isSeparating is true and each side has usable space.
     */
    fun computeRegions(
        deskWidthDp: Float,
        deskHeightDp: Float,
        hinge: HingeGeometryDp?
    ): List<DesktopRegionDp> {
        val safeW = deskWidthDp.coerceAtLeast(1f)
        val safeH = deskHeightDp.coerceAtLeast(1f)
        val pad = min(gapDp, min(safeW, safeH) / 6f)

        if (hinge == null || !hinge.isSeparating) {
            return listOf(
                DesktopRegionDp(
                    x = pad,
                    y = pad,
                    width = (safeW - 2f * pad).coerceAtLeast(1f),
                    height = (safeH - 2f * pad).coerceAtLeast(1f)
                )
            )
        }

        return if (hinge.isVertical) {
            val leftW = (hinge.left - pad - pad / 2f).coerceAtLeast(0f)
            val rightX = (hinge.right + pad / 2f).coerceAtMost(safeW)
            val rightW = (safeW - rightX - pad).coerceAtLeast(0f)
            if (leftW >= 120f && rightW >= 120f) {
                listOf(
                    DesktopRegionDp(pad, pad, leftW, (safeH - 2f * pad).coerceAtLeast(1f)),
                    DesktopRegionDp(rightX, pad, rightW, (safeH - 2f * pad).coerceAtLeast(1f))
                )
            } else {
                listOf(DesktopRegionDp(pad, pad, (safeW - 2f * pad).coerceAtLeast(1f), (safeH - 2f * pad).coerceAtLeast(1f)))
            }
        } else {
            val topH = (hinge.top - pad - pad / 2f).coerceAtLeast(0f)
            val bottomY = (hinge.bottom + pad / 2f).coerceAtMost(safeH)
            val bottomH = (safeH - bottomY - pad).coerceAtLeast(0f)
            if (topH >= 120f && bottomH >= 120f) {
                listOf(
                    DesktopRegionDp(pad, pad, (safeW - 2f * pad).coerceAtLeast(1f), topH),
                    DesktopRegionDp(pad, bottomY, (safeW - 2f * pad).coerceAtLeast(1f), bottomH)
                )
            } else {
                listOf(DesktopRegionDp(pad, pad, (safeW - 2f * pad).coerceAtLeast(1f), (safeH - 2f * pad).coerceAtLeast(1f)))
            }
        }
    }

    private data class RegionCapacity(
        val maxCols: Int,
        val maxRows: Int,
        val capacity: Int
    )

    private fun computeRegionCapacity(region: DesktopRegionDp, mode: WindowLayoutMode): RegionCapacity {
        val eMinW = effectiveMinW(region.width)
        val eMinH = effectiveMinH(region.height)
        val gap = min(gapDp, min(region.width, region.height) / 8f)
        val maxCols = max(1, floor((region.width + gap) / (eMinW + gap)).toInt())
        val maxRows = max(1, floor((region.height + gap) / (eMinH + gap)).toInt())
        return if (mode == WindowLayoutMode.SIDE_BY_SIDE) {
            val cols = min(2, maxCols)
            RegionCapacity(cols, maxRows, cols * maxRows)
        } else {
            RegionCapacity(maxCols, maxRows, maxCols * maxRows)
        }
    }

    private fun layoutSlotsInRegion(
        region: DesktopRegionDp,
        count: Int,
        cap: RegionCapacity,
        mode: WindowLayoutMode,
        splitRatio: Float?
    ): List<WindowRectDp> {
        if (count <= 0) return emptyList()
        val gap = min(gapDp, min(region.width, region.height) / 8f)

        val cols: Int
        val rows: Int
        if (mode == WindowLayoutMode.SIDE_BY_SIDE) {
            cols = if (count == 1) 1 else min(2, cap.maxCols)
            rows = min(cap.maxRows, ceil(count / cols.toFloat()).toInt().coerceAtLeast(1))
        } else {
            when {
                count == 1 -> {
                    cols = 1; rows = 1
                }
                count == 2 -> {
                    if (cap.maxCols >= 2) { cols = 2; rows = 1 }
                    else { cols = 1; rows = min(2, cap.maxRows) }
                }
                count <= 4 && cap.maxCols >= 2 && cap.maxRows >= 2 -> {
                    cols = 2; rows = 2
                }
                else -> {
                    var c = min(cap.maxCols, ceil(sqrt(count.toDouble())).toInt()).coerceAtLeast(1)
                    var r = ceil(count / c.toFloat()).toInt()
                    if (r > cap.maxRows) {
                        c = cap.maxCols
                        r = min(cap.maxRows, ceil(count / c.toFloat()).toInt().coerceAtLeast(1))
                    }
                    cols = c
                    rows = r
                }
            }
        }

        // Adjustable split divider support for 2 horizontal windows inside a single flat region
        if (count == 2 && cols == 2 && rows == 1 && splitRatio != null) {
            val usableW = (region.width - gap).coerceAtLeast(2f)
            val eMinW = effectiveMinW(region.width)
            val minFrac = min(0.45f, eMinW / usableW)
            val clampedRatio = splitRatio.coerceIn(minFrac, 1f - minFrac)
            val leftW = usableW * clampedRatio
            val rightW = usableW - leftW
            return listOf(
                WindowRectDp(region.x, region.y, leftW, region.height),
                WindowRectDp(region.x + leftW + gap, region.y, rightW, region.height)
            )
        }

        val cellW = ((region.width - (cols - 1) * gap) / cols).coerceAtLeast(1f)
        val cellH = ((region.height - (rows - 1) * gap) / rows).coerceAtLeast(1f)

        return List(count) { idx ->
            val col = idx % cols
            val row = idx / cols
            WindowRectDp(
                x = region.x + col * (cellW + gap),
                y = region.y + row * (cellH + gap),
                width = cellW,
                height = cellH
            )
        }
    }

    fun createWindow(
        existing: List<DesktopWindow>,
        appType: InternalAppType,
        deskWidthDp: Float,
        deskHeightDp: Float,
        customTitle: String? = null,
        payload: WindowPayload = WindowPayload(),
        activePage: Int = 0
    ): List<DesktopWindow> {
        val safeW = deskWidthDp.coerceAtLeast(1f)
        val safeH = deskHeightDp.coerceAtLeast(1f)
        val eMinW = effectiveMinW(safeW)
        val eMinH = effectiveMinH(safeH)

        val count = existing.size
        val defaultW = min(max(eMinW, safeW * 0.56f), 540f).coerceIn(eMinW, safeW)
        val defaultH = min(max(eMinH, safeH * 0.65f), 460f).coerceIn(eMinH, safeH)
        val step = 28f
        val availX = max(0f, safeW - defaultW)
        val availY = max(0f, safeH - defaultH)
        val x = if (availX > 1f) (16f + (count * step)) % availX else 0f
        val y = if (availY > 1f) (16f + (count * step)) % availY else 0f

        val maxExistingZ = existing.maxOfOrNull { it.zIndex } ?: nextZIndex
        nextZIndex = max(nextZIndex, maxExistingZ) + 1

        val newWindow = DesktopWindow(
            id = UUID.randomUUID().toString(),
            appType = appType,
            title = customTitle ?: appType.defaultTitle,
            rect = WindowRectDp(
                x = x.coerceIn(0f, availX),
                y = y.coerceIn(0f, availY),
                width = defaultW,
                height = defaultH
            ),
            zIndex = nextZIndex,
            pageIndex = activePage.coerceAtLeast(0),
            lastFocusedAt = System.currentTimeMillis(),
            payload = payload
        )
        return existing + newWindow
    }

    fun focusWindow(windows: List<DesktopWindow>, id: String): List<DesktopWindow> {
        val maxExistingZ = windows.maxOfOrNull { it.zIndex } ?: nextZIndex
        nextZIndex = max(nextZIndex, maxExistingZ) + 1
        val now = System.currentTimeMillis()
        return windows.map { w ->
            if (w.id == id) w.copy(zIndex = nextZIndex, isMinimized = false, lastFocusedAt = now) else w
        }
    }

    /**
     * B02 Fix: Restoring a minimized window (or focusing in tiled mode) immediately recomputes
     * tiled arrangement so restored windows NEVER overlap rearranged windows.
     */
    fun focusWindowWithLayout(
        windows: List<DesktopWindow>,
        id: String,
        mode: WindowLayoutMode,
        deskWidthDp: Float,
        deskHeightDp: Float,
        hinge: HingeGeometryDp? = null,
        splitRatio: Float = 0.5f
    ): List<DesktopWindow> {
        val wasMinimized = windows.find { it.id == id }?.isMinimized == true
        val focused = focusWindow(windows, id)
        return if (wasMinimized && isTiledMode(mode)) {
            arrangeLayout(focused, mode, deskWidthDp, deskHeightDp, hinge, splitRatio)
        } else {
            focused
        }
    }

    fun minimizeWindow(windows: List<DesktopWindow>, id: String): List<DesktopWindow> {
        return windows.map { w -> if (w.id == id) w.copy(isMinimized = true) else w }
    }

    fun minimizeWindowWithLayout(
        windows: List<DesktopWindow>,
        id: String,
        mode: WindowLayoutMode,
        deskWidthDp: Float,
        deskHeightDp: Float,
        hinge: HingeGeometryDp? = null,
        splitRatio: Float = 0.5f
    ): List<DesktopWindow> {
        val minimized = minimizeWindow(windows, id)
        return if (isTiledMode(mode)) {
            arrangeLayout(minimized, mode, deskWidthDp, deskHeightDp, hinge, splitRatio)
        } else {
            minimized
        }
    }

    fun closeWindow(windows: List<DesktopWindow>, id: String): List<DesktopWindow> {
        return windows.filterNot { it.id == id }
    }

    fun closeWindowWithLayout(
        windows: List<DesktopWindow>,
        id: String,
        mode: WindowLayoutMode,
        deskWidthDp: Float,
        deskHeightDp: Float,
        hinge: HingeGeometryDp? = null,
        splitRatio: Float = 0.5f
    ): List<DesktopWindow> {
        val remaining = closeWindow(windows, id)
        return if (isTiledMode(mode)) {
            arrangeLayout(remaining, mode, deskWidthDp, deskHeightDp, hinge, splitRatio)
        } else {
            remaining
        }
    }

    fun isTiledMode(mode: WindowLayoutMode): Boolean =
        mode == WindowLayoutMode.SIDE_BY_SIDE || mode == WindowLayoutMode.FOUR_GRID

    fun updateWindowPayload(
        windows: List<DesktopWindow>,
        id: String,
        transform: (WindowPayload) -> WindowPayload
    ): List<DesktopWindow> {
        return windows.map { w ->
            if (w.id == id) w.copy(payload = transform(w.payload)) else w
        }
    }

    fun toggleMaximize(
        windows: List<DesktopWindow>,
        id: String,
        deskWidthDp: Float,
        deskHeightDp: Float
    ): List<DesktopWindow> {
        val safeW = deskWidthDp.coerceAtLeast(1f)
        val safeH = deskHeightDp.coerceAtLeast(1f)
        val eMinW = effectiveMinW(safeW)
        val eMinH = effectiveMinH(safeH)

        return windows.map { w ->
            if (w.id != id) w
            else if (w.isMaximized) {
                val restored = w.restoreRect?.let { r ->
                    val rw = r.width.coerceIn(eMinW, safeW)
                    val rh = r.height.coerceIn(eMinH, safeH)
                    val rx = r.x.coerceIn(0f, max(0f, safeW - rw))
                    val ry = r.y.coerceIn(0f, max(0f, safeH - rh))
                    WindowRectDp(rx, ry, rw, rh)
                } ?: run {
                    val rw = (safeW * 0.72f).coerceIn(eMinW, safeW)
                    val rh = (safeH * 0.72f).coerceIn(eMinH, safeH)
                    val rx = ((safeW - rw) / 2f).coerceAtLeast(0f)
                    val ry = ((safeH - rh) / 2f).coerceAtLeast(0f)
                    WindowRectDp(rx, ry, rw, rh)
                }
                w.copy(
                    rect = restored,
                    restoreRect = null,
                    isMaximized = false,
                    isMinimized = false
                )
            } else {
                w.copy(
                    restoreRect = w.rect,
                    rect = WindowRectDp(0f, 0f, safeW, safeH),
                    isMaximized = true,
                    isMinimized = false
                )
            }
        }
    }

    fun moveWindow(
        windows: List<DesktopWindow>,
        id: String,
        deltaXDp: Float,
        deltaYDp: Float,
        deskWidthDp: Float,
        deskHeightDp: Float
    ): List<DesktopWindow> {
        val safeW = deskWidthDp.coerceAtLeast(1f)
        val safeH = deskHeightDp.coerceAtLeast(1f)
        val eMinW = effectiveMinW(safeW)
        val eMinH = effectiveMinH(safeH)

        return windows.map { w ->
            if (w.id != id) w
            else {
                val baseRect = if (w.isMaximized) {
                    w.restoreRect ?: WindowRectDp(
                        x = 0f,
                        y = 0f,
                        width = (safeW * 0.72f).coerceIn(eMinW, safeW),
                        height = (safeH * 0.72f).coerceIn(eMinH, safeH)
                    )
                } else {
                    w.rect
                }
                val clampedW = baseRect.width.coerceIn(eMinW, safeW)
                val clampedH = baseRect.height.coerceIn(eMinH, safeH)
                val maxX = max(0f, safeW - clampedW)
                val maxY = max(0f, safeH - clampedH)
                val newX = (baseRect.x + deltaXDp).coerceIn(0f, maxX)
                val newY = (baseRect.y + deltaYDp).coerceIn(0f, maxY)
                w.copy(
                    rect = WindowRectDp(newX, newY, clampedW, clampedH),
                    pageIndex = 0,
                    isMaximized = false,
                    restoreRect = null
                )
            }
        }
    }

    /**
     * Start of a title-bar drag on a MAXIMIZED window: restore it to its normal size UNDER the pointer, as Windows
     * does. Before, the first drag step restored it at its old position, so it jumped away from the finger.
     * [grabXDp]/[grabYDp] are where the pointer pressed, relative to the window's top-left. The point under the
     * pointer keeps the same relative position across the title bar. Other windows, and windows that aren't
     * maximized, are returned unchanged.
     */
    fun restoreForDrag(
        windows: List<DesktopWindow>,
        id: String,
        grabXDp: Float,
        grabYDp: Float,
        deskWidthDp: Float,
        deskHeightDp: Float
    ): List<DesktopWindow> {
        val safeW = deskWidthDp.coerceAtLeast(1f)
        val safeH = deskHeightDp.coerceAtLeast(1f)
        val eMinW = effectiveMinW(safeW)
        val eMinH = effectiveMinH(safeH)
        return windows.map { w ->
            if (w.id != id || !w.isMaximized) w
            else {
                val base = w.restoreRect ?: WindowRectDp(0f, 0f, safeW * 0.72f, safeH * 0.72f)
                val newW = base.width.coerceIn(eMinW, safeW)
                val newH = base.height.coerceIn(eMinH, safeH)
                val gx = (if (grabXDp.isFinite()) grabXDp else 0f).coerceIn(0f, w.rect.width.coerceAtLeast(1f))
                val gy = (if (grabYDp.isFinite()) grabYDp else 0f).coerceAtLeast(0f)
                val fraction = gx / w.rect.width.coerceAtLeast(1f)
                val pointerX = w.rect.x + gx
                val newX = (pointerX - fraction * newW).coerceIn(0f, max(0f, safeW - newW))
                // Keep the pressed point inside the title bar: same distance from the top, at most the window's height.
                val newY = (w.rect.y + gy - gy.coerceAtMost(newH)).coerceIn(0f, max(0f, safeH - newH))
                w.copy(
                    rect = WindowRectDp(newX, newY, newW, newH),
                    isMaximized = false,
                    restoreRect = null,
                    pageIndex = 0
                )
            }
        }
    }

    fun computeSnapPreview(
        window: DesktopWindow,
        deskWidthDp: Float,
        deskHeightDp: Float,
        hinge: HingeGeometryDp? = null
    ): SnapTargetPreview? {
        if (window.isMaximized) return null
        val safeW = deskWidthDp.coerceAtLeast(1f)
        val safeH = deskHeightDp.coerceAtLeast(1f)
        if (safeW < effectiveMinW(safeW) * 2f) return null

        val regions = computeRegions(safeW, safeH, hinge)
        return when {
            window.rect.y <= snapThresholdDp / 2f &&
                window.rect.x > snapThresholdDp &&
                (window.rect.x + window.rect.width) < (safeW - snapThresholdDp) -> {
                SnapTargetPreview(
                    label = "Maximize",
                    rect = WindowRectDp(0f, 0f, safeW, safeH),
                    isMaximize = true
                )
            }
            window.rect.x <= snapThresholdDp -> {
                val rect = if (regions.size == 2 && hinge?.isVertical == true) {
                    WindowRectDp(regions[0].x, regions[0].y, regions[0].width, regions[0].height)
                } else {
                    val halfW = (safeW - gapDp * 3f) / 2f
                    WindowRectDp(gapDp, gapDp, halfW, (safeH - gapDp * 2f).coerceAtLeast(1f))
                }
                SnapTargetPreview(label = "Snap Left", rect = rect)
            }
            (window.rect.x + window.rect.width) >= (safeW - snapThresholdDp) -> {
                val rect = if (regions.size == 2 && hinge?.isVertical == true) {
                    WindowRectDp(regions[1].x, regions[1].y, regions[1].width, regions[1].height)
                } else {
                    val halfW = (safeW - gapDp * 3f) / 2f
                    WindowRectDp(gapDp * 2f + halfW, gapDp, halfW, (safeH - gapDp * 2f).coerceAtLeast(1f))
                }
                SnapTargetPreview(label = "Snap Right", rect = rect)
            }
            else -> null
        }
    }

    fun applyEdgeSnap(
        windows: List<DesktopWindow>,
        id: String,
        deskWidthDp: Float,
        deskHeightDp: Float,
        hinge: HingeGeometryDp? = null
    ): List<DesktopWindow> {
        val target = windows.find { it.id == id } ?: return windows
        val preview = computeSnapPreview(target, deskWidthDp, deskHeightDp, hinge)
            ?: return clampToBounds(windows, deskWidthDp, deskHeightDp)

        return windows.map { w ->
            if (w.id != id) w
            else if (preview.isMaximize) {
                w.copy(restoreRect = w.rect, rect = preview.rect, isMaximized = true)
            } else {
                w.copy(rect = preview.rect, isMaximized = false, restoreRect = null)
            }
        }
    }

    fun resizeWindow(
        windows: List<DesktopWindow>,
        id: String,
        deltaWidthDp: Float,
        deltaHeightDp: Float,
        deskWidthDp: Float,
        deskHeightDp: Float
    ): List<DesktopWindow> {
        val safeW = deskWidthDp.coerceAtLeast(1f)
        val safeH = deskHeightDp.coerceAtLeast(1f)
        val eMinW = effectiveMinW(safeW)
        val eMinH = effectiveMinH(safeH)

        return windows.map { w ->
            if (w.id != id) w
            else {
                val safeX = w.rect.x.coerceIn(0f, max(0f, safeW - eMinW))
                val safeY = w.rect.y.coerceIn(0f, max(0f, safeH - eMinH))
                val maxW = max(eMinW, safeW - safeX)
                val maxH = max(eMinH, safeH - safeY)
                val newW = (w.rect.width + deltaWidthDp).coerceIn(eMinW, maxW)
                val newH = (w.rect.height + deltaHeightDp).coerceIn(eMinH, maxH)
                w.copy(
                    rect = WindowRectDp(safeX, safeY, newW, newH),
                    pageIndex = 0,
                    isMaximized = false,
                    restoreRect = null
                )
            }
        }
    }

    /**
     * Resizes a window from any edge or corner. The opposite edge stays where it is; the window never gets
     * smaller than the minimum size and never leaves the desk. Like [resizeWindow], the result is a free-form
     * window on page 0 that is no longer maximized.
     */
    fun resizeWindowEdges(
        windows: List<DesktopWindow>,
        id: String,
        edges: ResizeEdges,
        deltaXDp: Float,
        deltaYDp: Float,
        deskWidthDp: Float,
        deskHeightDp: Float
    ): List<DesktopWindow> {
        val safeW = deskWidthDp.coerceAtLeast(1f)
        val safeH = deskHeightDp.coerceAtLeast(1f)
        val eMinW = effectiveMinW(safeW)
        val eMinH = effectiveMinH(safeH)
        val dx = if (deltaXDp.isFinite()) deltaXDp else 0f
        val dy = if (deltaYDp.isFinite()) deltaYDp else 0f

        return windows.map { w ->
            if (w.id != id) w
            else {
                // Start from the window as it would be after clamping to the desk.
                var left = w.rect.x.coerceIn(0f, max(0f, safeW - eMinW))
                var top = w.rect.y.coerceIn(0f, max(0f, safeH - eMinH))
                var right = (left + w.rect.width).coerceIn(left + eMinW, max(left + eMinW, safeW))
                var bottom = (top + w.rect.height).coerceIn(top + eMinH, max(top + eMinH, safeH))
                if (edges.right) right = (right + dx).coerceIn(left + eMinW, max(left + eMinW, safeW))
                if (edges.left) left = (left + dx).coerceIn(0f, max(0f, right - eMinW))
                if (edges.bottom) bottom = (bottom + dy).coerceIn(top + eMinH, max(top + eMinH, safeH))
                if (edges.top) top = (top + dy).coerceIn(0f, max(0f, bottom - eMinH))
                w.copy(
                    rect = WindowRectDp(left, top, right - left, bottom - top),
                    pageIndex = 0,
                    isMaximized = false,
                    restoreRect = null
                )
            }
        }
    }

    /**
     * Region-based adaptive window arrangement (fixes B01).
     */
    fun arrangeLayout(
        windows: List<DesktopWindow>,
        mode: WindowLayoutMode,
        deskWidthDp: Float,
        deskHeightDp: Float,
        hinge: HingeGeometryDp? = null,
        splitRatio: Float = 0.5f
    ): List<DesktopWindow> {
        val safeW = deskWidthDp.coerceAtLeast(1f)
        val safeH = deskHeightDp.coerceAtLeast(1f)
        val visible = windows.filter { !it.isMinimized }
        if (visible.isEmpty()) return windows

        if (mode == WindowLayoutMode.FREEFORM) {
            return clampToBounds(windows.map { it.copy(pageIndex = 0) }, safeW, safeH)
        }

        val updatedMap = mutableMapOf<String, DesktopWindow>()

        if (mode == WindowLayoutMode.CASCADE) {
            val eMinW = effectiveMinW(safeW)
            val eMinH = effectiveMinH(safeH)
            val width = max(eMinW, safeW * 0.72f).coerceAtMost(safeW)
            val height = max(eMinH, safeH * 0.72f).coerceAtMost(safeH)
            val availX = max(0f, safeW - width)
            val availY = max(0f, safeH - height)
            val maxZ = windows.maxOfOrNull { it.zIndex } ?: nextZIndex
            nextZIndex = max(nextZIndex, maxZ)

            visible.forEachIndexed { index, w ->
                val x = if (availX > 1f) (index * 28f) % availX else 0f
                val y = if (availY > 1f) (index * 28f) % availY else 0f
                nextZIndex += 1
                updatedMap[w.id] = w.copy(
                    rect = WindowRectDp(x.coerceIn(0f, availX), y.coerceIn(0f, availY), width, height),
                    zIndex = nextZIndex,
                    pageIndex = 0,
                    isMaximized = false,
                    restoreRect = null
                )
            }
            return windows.map { updatedMap[it.id] ?: it }
        }

        // SIDE_BY_SIDE or FOUR_GRID: independent region-based layout + explicit pagination
        val regions = computeRegions(safeW, safeH, hinge)
        val caps = regions.map { computeRegionCapacity(it, mode) }
        val pageCapacity = caps.sumOf { it.capacity }.coerceAtLeast(1)
        val totalPages = ceil(visible.size / pageCapacity.toFloat()).toInt().coerceAtLeast(1)

        var vIdx = 0
        for (page in 0 until totalPages) {
            val countOnPage = min(pageCapacity, visible.size - vIdx)
            val alloc = IntArray(regions.size)
            var rem = countOnPage
            while (rem > 0) {
                var progressed = false
                for (ri in regions.indices) {
                    if (rem > 0 && alloc[ri] < caps[ri].capacity) {
                        alloc[ri]++
                        rem--
                        progressed = true
                    }
                }
                if (!progressed) break
            }

            for (ri in regions.indices) {
                val ratioArg = if (regions.size == 1) splitRatio else null
                val slots = layoutSlotsInRegion(regions[ri], alloc[ri], caps[ri], mode, ratioArg)
                for (slot in slots) {
                    val w = visible[vIdx++]
                    updatedMap[w.id] = w.copy(
                        rect = slot,
                        pageIndex = page,
                        isMaximized = false,
                        restoreRect = null
                    )
                }
            }
        }

        return windows.map { updatedMap[it.id] ?: it }
    }

    fun clampToBounds(
        windows: List<DesktopWindow>,
        deskWidthDp: Float,
        deskHeightDp: Float
    ): List<DesktopWindow> {
        if (deskWidthDp <= 0f || deskHeightDp <= 0f) return windows
        val eMinW = effectiveMinW(deskWidthDp)
        val eMinH = effectiveMinH(deskHeightDp)

        return windows.map { w ->
            if (w.isMaximized) {
                w.copy(rect = WindowRectDp(0f, 0f, deskWidthDp, deskHeightDp))
            } else {
                val width = w.rect.width.coerceIn(eMinW, deskWidthDp)
                val height = w.rect.height.coerceIn(eMinH, deskHeightDp)
                val x = w.rect.x.coerceIn(0f, max(0f, deskWidthDp - width))
                val y = w.rect.y.coerceIn(0f, max(0f, deskHeightDp - height))
                w.copy(rect = WindowRectDp(x, y, width, height))
            }
        }
    }

    fun totalPages(windows: List<DesktopWindow>): Int {
        val visible = windows.filter { !it.isMinimized }
        if (visible.isEmpty()) return 1
        return (visible.maxOf { it.pageIndex } + 1).coerceAtLeast(1)
    }

    fun cycleActiveWindow(windows: List<DesktopWindow>, activePage: Int? = null): List<DesktopWindow> {
        val visible = windows
            .filter { !it.isMinimized && (activePage == null || it.pageIndex == activePage) }
            .sortedBy { it.zIndex }
        if (visible.size <= 1) return windows
        val target = visible.first()
        return focusWindow(windows, target.id)
    }

    fun activeWindowId(windows: List<DesktopWindow>, activePage: Int? = null): String? {
        return windows
            .filter { !it.isMinimized && (activePage == null || it.pageIndex == activePage) }
            .maxByOrNull { it.zIndex }
            ?.id
    }
}
