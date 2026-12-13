package com.folddesk.os

import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.WindowManagerEngine
import com.folddesk.os.windowmanager.WindowRectDp
import com.folddesk.os.windowmanager.WindowSizeMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowSizeMemoryTest {
    private val engine = WindowManagerEngine()
    private fun win(id: String, r: WindowRectDp, type: InternalAppType = InternalAppType.FILE_MANAGER) =
        DesktopWindow(id = id, appType = type, title = id, rect = r, zIndex = 1)
    private val key = WindowSizeMemory.keyFor(InternalAppType.FILE_MANAGER, null)

    @Test fun reopensWithTheLastSizeAndPlace() {
        val mem = WindowSizeMemory()
        mem.remember(key, win("a", WindowRectDp(50f, 40f, 500f, 420f)))
        val fresh = mem.applyTo(win("b", WindowRectDp(16f, 16f, 300f, 300f)), key, emptyList(), 1000f, 700f, engine::clampToBounds)
        assertEquals(WindowRectDp(50f, 40f, 500f, 420f), fresh.rect)
        assertFalse(fresh.isMaximized)
    }

    @Test fun unknownAppKeepsTheDefaultSize() {
        val created = win("b", WindowRectDp(16f, 16f, 300f, 300f))
        assertEquals(created, WindowSizeMemory().applyTo(created, key, emptyList(), 1000f, 700f, engine::clampToBounds))
    }

    @Test fun aSecondWindowOfTheSameAppIsShiftedNotStacked() {
        val mem = WindowSizeMemory()
        mem.remember(key, win("a", WindowRectDp(50f, 40f, 500f, 420f)))
        val open = listOf(win("x", WindowRectDp(50f, 40f, 500f, 420f)))
        val second = mem.applyTo(win("b", WindowRectDp(0f, 0f, 300f, 300f)), key, open, 1000f, 700f, engine::clampToBounds)
        assertEquals(78f, second.rect.x, 0.01f); assertEquals(68f, second.rect.y, 0.01f)
    }

    @Test fun maximizedReopensMaximizedAndRestoresToItsNormalSize() {
        val mem = WindowSizeMemory()
        mem.remember(key, win("a", WindowRectDp(0f, 0f, 1000f, 700f)).copy(isMaximized = true, restoreRect = WindowRectDp(60f, 60f, 400f, 300f)))
        val fresh = mem.applyTo(win("b", WindowRectDp(0f, 0f, 300f, 300f)), key, emptyList(), 1000f, 700f, engine::clampToBounds)
        assertTrue(fresh.isMaximized)
        assertEquals(WindowRectDp(0f, 0f, 1000f, 700f), fresh.rect)
        assertEquals(WindowRectDp(60f, 60f, 400f, 300f), fresh.restoreRect)
    }

    @Test fun aSizeFromABiggerScreenIsFittedToTheCoverScreen() {
        val mem = WindowSizeMemory()
        mem.remember(key, win("a", WindowRectDp(400f, 300f, 800f, 600f)))
        val r = mem.applyTo(win("b", WindowRectDp(0f, 0f, 300f, 300f)), key, emptyList(), 360f, 600f, engine::clampToBounds).rect
        assertTrue(r.x >= 0f && r.y >= 0f && r.x + r.width <= 360.01f && r.y + r.height <= 600.01f)
    }

    @Test fun savesAndLoadsAndIgnoresBadLines() {
        val mem = WindowSizeMemory()
        mem.remember(key, win("a", WindowRectDp(1f, 2f, 300f, 250f)))
        mem.remember(WindowSizeMemory.keyFor(InternalAppType.CUSTOM_WEB_APP, "Gmail"), win("g", WindowRectDp(5f, 6f, 400f, 350f), InternalAppType.CUSTOM_WEB_APP))
        val back = WindowSizeMemory().apply { decode(mem.encode() + "\nbroken line\nX\tNaN\t1\t2\t3\t0") }
        assertEquals(WindowRectDp(1f, 2f, 300f, 250f), back.recall(key)?.rect)
        assertEquals(WindowRectDp(5f, 6f, 400f, 350f), back.recall("web:Gmail")?.rect)
        assertNull(back.recall("X"))
    }
}
