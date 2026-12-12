package com.folddesk.os

import com.folddesk.os.windowmanager.DesktopRegionDp
import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.SnapLayout
import com.folddesk.os.windowmanager.SnapLayouts
import com.folddesk.os.windowmanager.WindowRectDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapLayoutsTest {
    private val g = SnapLayouts.GAP

    private fun win(id: String, z: Int, minimized: Boolean = false, maximized: Boolean = false) = DesktopWindow(
        id = id, appType = InternalAppType.NOTES, title = id, rect = WindowRectDp(10f, 10f, 300f, 200f),
        restoreRect = if (maximized) WindowRectDp(1f, 1f, 2f, 2f) else null,
        zIndex = z, isMinimized = minimized, isMaximized = maximized
    )

    @Test
    fun halvesSplitTheDesktopEvenlyWithGaps() {
        val l = SnapLayouts.zoneRect(SnapLayout.HALVES, 0, 1000f, 600f)
        val r = SnapLayouts.zoneRect(SnapLayout.HALVES, 1, 1000f, 600f)
        assertEquals(g, l.x, 0.01f); assertEquals(g, l.y, 0.01f)
        assertEquals(l.width, r.width, 0.01f)
        assertEquals(1000f - g, r.x + r.width, 0.01f)          // right edge keeps a full gap
        assertEquals(g, r.x - (l.x + l.width), 0.01f)          // one gap between the two windows
        assertEquals(600f - 2 * g, l.height, 0.01f)
    }

    @Test
    fun everyZoneOfEveryLayoutStaysOnTheDesktop() {
        SnapLayout.entries.forEach { layout ->
            layout.zones.indices.forEach { i ->
                val r = SnapLayouts.zoneRect(layout, i, 840f, 700f)
                assertTrue("$layout $i", r.x >= 0f && r.y >= 0f && r.x + r.width <= 840f + 0.01f && r.y + r.height <= 700f + 0.01f)
                assertTrue(r.width > 100f && r.height > 100f)
            }
        }
        val q = (0..3).map { SnapLayouts.zoneRect(SnapLayout.QUARTERS, it, 800f, 600f) }
        assertEquals(q[0].width, q[3].width, 0.01f)
        assertEquals(q[0].y, q[1].y, 0.01f)
    }

    @Test
    fun halvesFollowTheHingeOnAnUnfoldedFold() {
        val regions = listOf(DesktopRegionDp(8f, 8f, 400f, 600f), DesktopRegionDp(440f, 8f, 400f, 600f))
        assertEquals(WindowRectDp(440f, 8f, 400f, 600f), SnapLayouts.zoneRect(SnapLayout.HALVES, 1, 850f, 620f, regions))
    }

    @Test
    fun snappingUnmaximizesBringsToFrontAndLeavesOthersAlone() {
        val ws = listOf(win("a", 1, maximized = true), win("b", 2, minimized = true))
        val rect = WindowRectDp(6f, 6f, 400f, 500f)
        val out = SnapLayouts.snap(ws, "a", rect)
        val a = out.first { it.id == "a" }
        assertEquals(rect, a.rect); assertFalse(a.isMaximized); assertNull(a.restoreRect)
        assertEquals(3, a.zIndex)
        assertEquals(ws[1], out.first { it.id == "b" })
        // Snapping a minimized window brings it back.
        assertFalse(SnapLayouts.snap(ws, "b", rect).first { it.id == "b" }.isMinimized)
    }

    @Test
    fun altTabListsRecentFirstAndMinimizedLast() {
        val ws = listOf(win("old", 1), win("min", 9, minimized = true), win("new", 5), win("mid", 3))
        assertEquals(listOf("new", "mid", "old", "min"), SnapLayouts.altTabOrder(ws).map { it.id })
        assertEquals(listOf("min", "new", "old"), SnapLayouts.assistCandidates(ws, setOf("mid")).map { it.id })
    }
}
