package com.folddesk.os

import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.WindowManagerEngine
import com.folddesk.os.windowmanager.WindowRectDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dragging a maximized window's title bar restores it under the pointer (it used to jump to its old place). */
class RestoreForDragTest {
    private val engine = WindowManagerEngine()
    private val deskW = 1000f
    private val deskH = 700f
    private fun maxed(restore: WindowRectDp?) = DesktopWindow(
        id = "w", appType = InternalAppType.FILE_MANAGER, title = "File Explorer",
        rect = WindowRectDp(0f, 0f, deskW, deskH), restoreRect = restore, zIndex = 1, isMaximized = true
    )

    @Test fun pointerStaysOverTheSamePartOfTheTitleBar() {
        // Grab 3/4 of the way across a maximized window whose normal size sits far to the left.
        val out = engine.restoreForDrag(listOf(maxed(WindowRectDp(20f, 300f, 400f, 300f))), "w", 750f, 12f, deskW, deskH).single()
        assertFalse(out.isMaximized)
        assertNull(out.restoreRect)
        assertEquals(400f, out.rect.width, 0.01f); assertEquals(300f, out.rect.height, 0.01f)
        // The pointer (x = 750) is 3/4 across the restored window too: 750 - 0.75 * 400 = 450.
        assertEquals(450f, out.rect.x, 0.01f)
        assertEquals(0f, out.rect.y, 0.01f)
        assertTrue(750f >= out.rect.x && 750f <= out.rect.x + out.rect.width)
    }

    @Test fun nearTheRightEdgeItStaysOnTheDesk() {
        val out = engine.restoreForDrag(listOf(maxed(WindowRectDp(0f, 0f, 600f, 400f))), "w", 999f, 10f, deskW, deskH).single()
        assertTrue(out.rect.x + out.rect.width <= deskW + 0.01f)
        assertTrue(999f >= out.rect.x)
    }

    @Test fun withoutASavedSizeItUsesAReasonableOne() {
        val out = engine.restoreForDrag(listOf(maxed(null)), "w", 500f, 10f, deskW, deskH).single()
        assertEquals(720f, out.rect.width, 0.01f)
        assertFalse(out.isMaximized)
    }

    @Test fun normalWindowsAndBadNumbersAreSafe() {
        val normal = maxed(null).copy(isMaximized = false, rect = WindowRectDp(10f, 10f, 300f, 300f))
        assertEquals(normal, engine.restoreForDrag(listOf(normal), "w", 50f, 10f, deskW, deskH).single())
        val out = engine.restoreForDrag(listOf(maxed(WindowRectDp(0f, 0f, 400f, 300f))), "w", Float.NaN, Float.POSITIVE_INFINITY, deskW, deskH).single()
        assertTrue(out.rect.x.isFinite() && out.rect.y.isFinite())
        assertTrue(out.rect.y >= 0f && out.rect.y + out.rect.height <= deskH + 0.01f)
    }
}
