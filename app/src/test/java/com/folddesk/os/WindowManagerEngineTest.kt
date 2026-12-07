package com.folddesk.os

import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.HingeGeometryDp
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.WindowLayoutMode
import com.folddesk.os.windowmanager.WindowManagerEngine
import com.folddesk.os.windowmanager.WindowPayload
import com.folddesk.os.windowmanager.WindowRectDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowManagerEngineTest {

    private val engine = WindowManagerEngine()

    private fun rectsOverlap(a: WindowRectDp, b: WindowRectDp, eps: Float = 0.05f): Boolean {
        val separatedX = (a.x + a.width <= b.x + eps) || (b.x + b.width <= a.x + eps)
        val separatedY = (a.y + a.height <= b.y + eps) || (b.y + b.height <= a.y + eps)
        return !(separatedX || separatedY)
    }

    private fun assertInBoundsAndNoHingeCross(
        windows: List<DesktopWindow>,
        deskW: Float,
        deskH: Float,
        hinge: HingeGeometryDp? = null
    ) {
        val hingeRect = hinge?.takeIf { it.isSeparating }?.let {
            WindowRectDp(it.left, it.top, it.right - it.left, it.bottom - it.top)
        }
        windows.filter { !it.isMinimized }.forEach { w ->
            assertTrue("x=${w.rect.x} < 0", w.rect.x >= -0.05f)
            assertTrue("y=${w.rect.y} < 0", w.rect.y >= -0.05f)
            assertTrue("right=${w.rect.x + w.rect.width} > $deskW", w.rect.x + w.rect.width <= deskW + 0.05f)
            assertTrue("bottom=${w.rect.y + w.rect.height} > $deskH", w.rect.y + w.rect.height <= deskH + 0.05f)
            if (hingeRect != null) {
                assertFalse("Window ${w.id} crossed separating hinge: ${w.rect}", rectsOverlap(w.rect, hingeRect))
            }
        }
    }

    private fun assertNoOverlapPerPage(windows: List<DesktopWindow>) {
        windows.filter { !it.isMinimized }.groupBy { it.pageIndex }.forEach { (page, group) ->
            for (i in group.indices) {
                for (j in i + 1 until group.size) {
                    assertFalse(
                        "Page $page overlap: ${group[i].rect} vs ${group[j].rect}",
                        rectsOverlap(group[i].rect, group[j].rect)
                    )
                }
            }
        }
    }

    private fun createN(n: Int, w: Float, h: Float): List<DesktopWindow> {
        var list = emptyList<DesktopWindow>()
        repeat(n) { i ->
            list = engine.createWindow(list, InternalAppType.entries[i % InternalAppType.entries.size], w, h)
        }
        return list
    }

    @Test
    fun regressionB01_sixWindowGridWithVerticalSeparatingHinge900x700NeverCrossesHinge() {
        val hinge = HingeGeometryDp(left = 440f, top = 0f, right = 460f, bottom = 700f, isVertical = true, isSeparating = true)
        val arranged = engine.arrangeLayout(createN(6, 900f, 700f), WindowLayoutMode.FOUR_GRID, 900f, 700f, hinge)
        assertInBoundsAndNoHingeCross(arranged, 900f, 700f, hinge)
        assertNoOverlapPerPage(arranged)
        assertEquals(6, arranged.size)
        // 3 on left region, 3 on right region -> all 6 fit cleanly on page 0 without crossing x=440..460
        assertEquals(3, arranged.count { it.rect.x + it.rect.width <= 440f })
        assertEquals(3, arranged.count { it.rect.x >= 460f })
    }

    @Test
    fun regressionB01_gridWithHorizontalSeparatingHingeNeverCrossesHinge() {
        val hinge = HingeGeometryDp(left = 0f, top = 340f, right = 900f, bottom = 360f, isVertical = false, isSeparating = true)
        val arranged = engine.arrangeLayout(createN(6, 900f, 700f), WindowLayoutMode.FOUR_GRID, 900f, 700f, hinge)
        assertInBoundsAndNoHingeCross(arranged, 900f, 700f, hinge)
        assertNoOverlapPerPage(arranged)
    }

    @Test
    fun regressionB01_nonSeparatingFlatHingeDoesNotDivideDisplay() {
        val flatHinge = HingeGeometryDp(left = 448f, top = 0f, right = 452f, bottom = 700f, isVertical = true, isSeparating = false)
        val regions = engine.computeRegions(900f, 700f, flatHinge)
        assertEquals(1, regions.size)
    }

    @Test
    fun regressionB02_minimizeRearrangeAndRestoreNeverCausesOverlap() {
        var windows = createN(4, 900f, 700f)
        windows = engine.arrangeLayout(windows, WindowLayoutMode.FOUR_GRID, 900f, 700f)
        val firstId = windows.first().id

        // Step 3 & 4: Minimize first window and rearrange remaining three
        windows = engine.minimizeWindowWithLayout(windows, firstId, WindowLayoutMode.FOUR_GRID, 900f, 700f)
        assertEquals(3, windows.count { !it.isMinimized })
        assertNoOverlapPerPage(windows)

        // Step 5: Restore minimized window in FOUR_GRID mode
        windows = engine.focusWindowWithLayout(windows, firstId, WindowLayoutMode.FOUR_GRID, 900f, 700f)
        assertEquals(4, windows.count { !it.isMinimized })
        assertInBoundsAndNoHingeCross(windows, 900f, 700f)
        assertNoOverlapPerPage(windows)
        assertEquals(4, windows.map { it.rect }.toSet().size)
    }

    @Test
    fun openingAndClosingWindowsAcrossMultiplePagesMaintainsIntegrity() {
        var windows = createN(6, 700f, 450f)
        windows = engine.arrangeLayout(windows, WindowLayoutMode.FOUR_GRID, 700f, 450f)
        assertEquals(2, engine.totalPages(windows))
        assertInBoundsAndNoHingeCross(windows, 700f, 450f)
        assertNoOverlapPerPage(windows)

        // Close 2 windows -> should compact back to 1 page cleanly
        windows = engine.closeWindowWithLayout(windows, windows.last().id, WindowLayoutMode.FOUR_GRID, 700f, 450f)
        windows = engine.closeWindowWithLayout(windows, windows.last().id, WindowLayoutMode.FOUR_GRID, 700f, 450f)
        assertEquals(1, engine.totalPages(windows))
        assertNoOverlapPerPage(windows)
    }

    @Test
    fun foldAndUnfoldTransitionsPreserveActiveDocuments() {
        val original = listOf(
            DesktopWindow(
                id = "ed-1",
                appType = InternalAppType.TEXT_EDITOR,
                title = "NGDR-Report.md",
                rect = WindowRectDp(10f, 10f, 400f, 400f),
                zIndex = 11,
                payload = WindowPayload(activeEditorDocId = "doc-42", editorFontSizeSp = 16)
            ),
            DesktopWindow(
                id = "pdf-1",
                appType = InternalAppType.DOCUMENT_VIEWER,
                title = "Survey.pdf",
                rect = WindowRectDp(430f, 10f, 400f, 400f),
                zIndex = 12,
                payload = WindowPayload(fileName = "Survey.pdf", pdfPageIndex = 7, viewerZoom = 1.5f)
            )
        )
        val folded = engine.arrangeLayout(original, WindowLayoutMode.SIDE_BY_SIDE, 360f, 600f)
        assertInBoundsAndNoHingeCross(folded, 360f, 600f)
        assertNoOverlapPerPage(folded)
        assertEquals("doc-42", folded.first { it.id == "ed-1" }.payload.activeEditorDocId)
        assertEquals(7, folded.first { it.id == "pdf-1" }.payload.pdfPageIndex)

        val unfolded = engine.arrangeLayout(folded, WindowLayoutMode.SIDE_BY_SIDE, 860f, 700f)
        assertInBoundsAndNoHingeCross(unfolded, 860f, 700f)
        assertNoOverlapPerPage(unfolded)
    }

    @Test
    fun restoringMaximizedWindowWithoutRestoreRectUnmaximizesCleanly() {
        val raw = DesktopWindow(
            id = "max-1",
            appType = InternalAppType.NOTES,
            title = "Notes",
            rect = WindowRectDp(0f, 0f, 900f, 700f),
            restoreRect = null,
            zIndex = 20,
            isMaximized = true
        )
        val restored = engine.toggleMaximize(listOf(raw), "max-1", 900f, 700f).first()
        assertFalse(restored.isMaximized)
        assertTrue(restored.rect.width < 900f)
    }
}
