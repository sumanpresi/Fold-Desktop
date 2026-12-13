package com.folddesk.os

import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.ResizeEdges
import com.folddesk.os.windowmanager.WindowManagerEngine
import com.folddesk.os.windowmanager.WindowRectDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WindowResizeEdgesTest {
    // Minimum size 240 x 200 dp; desk 800 x 600 dp.
    private val engine = WindowManagerEngine()
    private val deskW = 800f
    private val deskH = 600f
    private val win = DesktopWindow(
        id = "w", appType = InternalAppType.FILE_MANAGER, title = "File Explorer",
        rect = WindowRectDp(100f, 100f, 400f, 300f), zIndex = 1
    )

    private fun resize(edges: ResizeEdges, dx: Float, dy: Float, w: DesktopWindow = win): WindowRectDp =
        engine.resizeWindowEdges(listOf(w), "w", edges, dx, dy, deskW, deskH).single().rect

    private fun assertRect(expected: WindowRectDp, actual: WindowRectDp) {
        assertEquals(expected.x, actual.x, 0.01f); assertEquals(expected.y, actual.y, 0.01f)
        assertEquals(expected.width, actual.width, 0.01f); assertEquals(expected.height, actual.height, 0.01f)
    }

    @Test fun rightAndBottomGrowFromTheTopLeft() {
        assertRect(WindowRectDp(100f, 100f, 450f, 300f), resize(ResizeEdges.RIGHT, 50f, 99f))
        assertRect(WindowRectDp(100f, 100f, 400f, 340f), resize(ResizeEdges.BOTTOM, 99f, 40f))
        assertRect(WindowRectDp(100f, 100f, 430f, 320f), resize(ResizeEdges.BOTTOM_RIGHT, 30f, 20f))
    }

    @Test fun leftEdgeMovesOnlyTheLeftSide() {
        // Drag left by 60: x moves left, right edge (500) stays.
        assertRect(WindowRectDp(40f, 100f, 460f, 300f), resize(ResizeEdges.LEFT, -60f, 99f))
        // Drag right by 60: window narrows, right edge still at 500.
        assertRect(WindowRectDp(160f, 100f, 340f, 300f), resize(ResizeEdges.LEFT, 60f, 0f))
    }

    @Test fun topEdgeMovesOnlyTheTopSide() {
        assertRect(WindowRectDp(100f, 50f, 400f, 350f), resize(ResizeEdges.TOP, 99f, -50f))
        assertRect(WindowRectDp(100f, 150f, 400f, 250f), resize(ResizeEdges.TOP, 0f, 50f))
    }

    @Test fun cornersMoveTwoSides() {
        assertRect(WindowRectDp(80f, 90f, 420f, 310f), resize(ResizeEdges.TOP_LEFT, -20f, -10f))
        assertRect(WindowRectDp(100f, 90f, 420f, 310f), resize(ResizeEdges.TOP_RIGHT, 20f, -10f))
        assertRect(WindowRectDp(80f, 100f, 420f, 310f), resize(ResizeEdges.BOTTOM_LEFT, -20f, 10f))
    }

    @Test fun neverSmallerThanTheMinimumAndTheOppositeEdgeStays() {
        assertRect(WindowRectDp(260f, 100f, 240f, 300f), resize(ResizeEdges.LEFT, 1000f, 0f))
        assertRect(WindowRectDp(100f, 200f, 400f, 200f), resize(ResizeEdges.TOP, 0f, 1000f))
        assertRect(WindowRectDp(100f, 100f, 240f, 200f), resize(ResizeEdges.BOTTOM_RIGHT, -1000f, -1000f))
    }

    @Test fun neverLeavesTheDesk() {
        assertRect(WindowRectDp(0f, 0f, 500f, 400f), resize(ResizeEdges.TOP_LEFT, -1000f, -1000f))
        assertRect(WindowRectDp(100f, 100f, 700f, 500f), resize(ResizeEdges.BOTTOM_RIGHT, 1000f, 1000f))
    }

    @Test fun badNumbersChangeNothing() {
        assertRect(win.rect, resize(ResizeEdges.TOP_LEFT, Float.NaN, Float.POSITIVE_INFINITY))
    }

    @Test fun resizingUnmaximizesAndLeavesOtherWindowsAlone() {
        val other = win.copy(id = "o", rect = WindowRectDp(0f, 0f, 300f, 300f))
        val maxed = win.copy(isMaximized = true, restoreRect = WindowRectDp(1f, 1f, 300f, 300f), pageIndex = 2)
        val out = engine.resizeWindowEdges(listOf(maxed, other), "w", ResizeEdges.LEFT, -10f, 0f, deskW, deskH)
        assertFalse(out[0].isMaximized)
        assertEquals(null, out[0].restoreRect)
        assertEquals(0, out[0].pageIndex)
        assertEquals(other, out[1])
    }
}
