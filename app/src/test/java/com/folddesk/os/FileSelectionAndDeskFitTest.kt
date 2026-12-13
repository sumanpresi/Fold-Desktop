package com.folddesk.os

import com.folddesk.os.files.FileSelection
import com.folddesk.os.windowmanager.DeskFitMemory
import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.WindowManagerEngine
import com.folddesk.os.windowmanager.WindowRectDp
import org.junit.Assert.assertEquals
import org.junit.Test

class FileSelectionAndDeskFitTest {
    private val order = listOf("a", "b", "c", "d", "e")

    @Test fun plainClickSelectsOnlyThatItem() {
        val s = FileSelection(setOf("a", "b"), "a").click("d", order)
        assertEquals(setOf("d"), s.keys); assertEquals("d", s.anchor)
    }

    @Test fun ctrlClickAddsAndRemoves() {
        var s = FileSelection.NONE.click("b", order)
        s = s.click("d", order, ctrl = true)
        assertEquals(setOf("b", "d"), s.keys)
        s = s.click("b", order, ctrl = true)
        assertEquals(setOf("d"), s.keys)
    }

    @Test fun shiftClickSelectsARangeInEitherDirection() {
        val s = FileSelection.NONE.click("b", order)
        assertEquals(setOf("b", "c", "d"), s.click("d", order, shift = true).keys)
        val back = FileSelection.NONE.click("d", order)
        assertEquals(setOf("a", "b", "c", "d"), back.click("a", order, shift = true).keys)
        // The anchor stays, so a second Shift+click changes the range from the same item.
        assertEquals(setOf("b", "c"), s.click("d", order, shift = true).click("c", order, shift = true).keys)
    }

    @Test fun ctrlShiftAddsTheRangeToTheSelection() {
        val s = FileSelection.NONE.click("a", order).click("d", order, ctrl = true)
        assertEquals(setOf("a", "d", "e"), s.click("e", order, ctrl = true, shift = true).keys)
    }

    @Test fun shiftWithoutAnchorIsAPlainClick() {
        assertEquals(setOf("c"), FileSelection.NONE.click("c", order, shift = true).keys)
    }

    @Test fun tickTogglesAndSelectAllAndKeepOnly() {
        assertEquals(setOf("a", "c"), FileSelection.NONE.tick("a").tick("c").keys)
        assertEquals(order.toSet(), FileSelection.NONE.selectAll(order).keys)
        val kept = FileSelection(setOf("a", "x"), "x").keepOnly(order)
        assertEquals(setOf("a"), kept.keys); assertEquals(null, kept.anchor)
    }

    @Test fun copyAsPathJoinsFolderAndName() {
        assertEquals("Download/Reports/Map.pdf", com.folddesk.os.files.FileActions.pathText(listOf("Download", "Reports"), listOf("Map.pdf")))
        assertEquals("Download/a.txt\nDownload/b.txt", com.folddesk.os.files.FileActions.pathText(listOf("Download", ""), listOf("a.txt", "b.txt")))
    }

    // ---------------- Window sizes when the desktop shrinks ----------------

    private val engine = WindowManagerEngine()
    private fun win(id: String, r: WindowRectDp) = DesktopWindow(id = id, appType = InternalAppType.FILE_MANAGER, title = id, rect = r, zIndex = 1)

    @Test fun windowGetsItsSizeBackWhenTheKeyboardCloses() {
        val mem = DeskFitMemory()
        val start = listOf(win("e", WindowRectDp(10f, 100f, 400f, 500f)))
        val squeezed = mem.fit(start, 800f, 350f, engine::clampToBounds)
        assertEquals(350f, squeezed[0].rect.height + squeezed[0].rect.y, 0.01f) // fits the smaller desk
        val back = mem.fit(squeezed, 800f, 700f, engine::clampToBounds)
        assertEquals(WindowRectDp(10f, 100f, 400f, 500f), back[0].rect)
    }

    @Test fun aWindowThePersonChangedKeepsTheNewSize() {
        val mem = DeskFitMemory()
        val squeezed = mem.fit(listOf(win("e", WindowRectDp(10f, 100f, 400f, 500f))), 800f, 350f, engine::clampToBounds)
        val moved = listOf(squeezed[0].copy(rect = WindowRectDp(20f, 20f, 300f, 250f)))
        val back = mem.fit(moved, 800f, 700f, engine::clampToBounds)
        assertEquals(WindowRectDp(20f, 20f, 300f, 250f), back[0].rect)
    }

    @Test fun windowsThatFitAreLeftAlone() {
        val mem = DeskFitMemory()
        val list = listOf(win("a", WindowRectDp(0f, 0f, 300f, 300f)))
        assertEquals(list, mem.fit(list, 800f, 600f, engine::clampToBounds))
    }
}
