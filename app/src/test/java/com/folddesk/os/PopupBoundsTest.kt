package com.folddesk.os

import com.folddesk.os.androidintegration.PopupBounds
import com.folddesk.os.androidintegration.PxBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupBoundsTest {
    // Unfolded Fold: status bar 100 px, taskbar starts at 1660 px.
    private val desk = PxBox(0, 100, 2200, 1660)

    private fun inside(b: PxBox, a: PxBox) = b.left >= a.left && b.top >= a.top && b.right <= a.right && b.bottom <= a.bottom

    @Test fun defaultPopupIsCentredInTheDesktopAndNeverOverTheTaskbar() {
        val b = PopupBounds.default(desk)
        assertTrue(inside(b, desk))
        assertEquals(1320, b.width); assertEquals(1092, b.height)
        assertTrue(kotlin.math.abs(desk.left + desk.width / 2 - (b.left + b.right) / 2) <= 1)
        assertTrue(kotlin.math.abs(desk.top + desk.height / 2 - (b.top + b.bottom) / 2) <= 1)
    }

    @Test fun fillDesktopCoversTheDesktopButLeavesTheTaskbar() {
        val b = PopupBounds.fill(desk, 12)
        assertEquals(PxBox(12, 112, 2188, 1648), b)
        assertTrue(b.bottom < 1660)
    }

    @Test fun hugeGapIsLimitedAndTinyAreasStayValid() {
        val b = PopupBounds.fill(PxBox(0, 0, 100, 80), 500)
        assertTrue(b.width > 0 && b.height > 0)
        val d = PopupBounds.default(PxBox(10, 10, 11, 11))
        assertTrue(d.width >= 1 && d.height >= 1)
    }

    @Test fun fallbackAreaLeavesRoomForTopBarAndTaskbar() {
        val a = PopupBounds.fallbackArea(1080, 2340, 2.5f)
        assertEquals(130, a.top); assertEquals(2340 - 150, a.bottom)
    }
}
