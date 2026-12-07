package com.folddesk.os

import com.folddesk.os.apps.BrowserTabStateManager
import com.folddesk.os.shell.StartMenuPolicy
import com.folddesk.os.storage.EditorDocumentEntity
import com.folddesk.os.storage.NoteEntity
import com.folddesk.os.taskbar.TaskbarLayoutPolicy
import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.WindowLifecycleManager
import com.folddesk.os.windowmanager.WindowLifecycleState
import com.folddesk.os.windowmanager.WindowRectDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowLifecycleAndUiPolicyTest {

    @Test
    fun regressionB06AndB07_unmountsHiddenWindowsAndSuspendsExcessHeavyWindows() {
        val lm = WindowLifecycleManager(maxRetainedHeavyWindows = 2)
        val windows = listOf(
            DesktopWindow("w1", InternalAppType.WEB_BROWSER, "Browser 1", WindowRectDp(0f, 0f, 400f, 400f), zIndex = 10, pageIndex = 0, lastFocusedAt = 1000L),
            DesktopWindow("w2", InternalAppType.DOCUMENT_VIEWER, "PDF 1", WindowRectDp(400f, 0f, 400f, 400f), zIndex = 11, pageIndex = 0, lastFocusedAt = 2000L),
            DesktopWindow("w3", InternalAppType.WEB_BROWSER, "Browser 2", WindowRectDp(0f, 0f, 400f, 400f), zIndex = 8, pageIndex = 0, isMinimized = true, lastFocusedAt = 500L),
            DesktopWindow("w4", InternalAppType.DOCUMENT_VIEWER, "PDF 2", WindowRectDp(0f, 0f, 400f, 400f), zIndex = 7, pageIndex = 1, lastFocusedAt = 300L),
            DesktopWindow("w5", InternalAppType.NOTES, "Notes", WindowRectDp(0f, 0f, 400f, 400f), zIndex = 6, pageIndex = 1, lastFocusedAt = 200L)
        )

        val reconciled = lm.reconcileLifecycle(windows, activePage = 0, activeWindowId = "w2")
        assertEquals(WindowLifecycleState.VISIBLE, reconciled.first { it.id == "w1" }.lifecycleState)
        assertEquals(WindowLifecycleState.ACTIVE, reconciled.first { it.id == "w2" }.lifecycleState)
        // Heavy budget (2) is full on page 0 -> hidden heavy windows w3 & w4 MUST be SUSPENDED!
        assertEquals(WindowLifecycleState.SUSPENDED, reconciled.first { it.id == "w3" }.lifecycleState)
        assertEquals(WindowLifecycleState.SUSPENDED, reconciled.first { it.id == "w4" }.lifecycleState)
        assertEquals(WindowLifecycleState.BACKGROUND, reconciled.first { it.id == "w5" }.lifecycleState)

        // Mounted UI list MUST ONLY contain visible/active windows (fixes B07: hidden windows cannot get focus/touch/TalkBack)
        val mounted = lm.getMountedWindows(reconciled)
        assertEquals(listOf("w1", "w2"), mounted.map { it.id })
    }

    @Test
    fun browserTabMemoryCapSuspendsInactiveTabsBeyondLimit() {
        val toSuspend = BrowserTabStateManager.selectTabsToSuspend(
            liveTabIdsInMruOrder = listOf("t1", "t2", "t3", "t4"),
            activeTabId = "t1",
            maxLive = 2
        )
        assertEquals(listOf("t3", "t4"), toSuspend)
    }

    @Test
    fun taskbarOverflowPolicyGroupsWindowsCleanlyAtSixOrMoreAndOnCoverScreen() {
        assertTrue(TaskbarLayoutPolicy.shouldGroupWindows(windowCount = 6, availableWidthDp = 720f))
        assertTrue(TaskbarLayoutPolicy.shouldGroupWindows(windowCount = 4, availableWidthDp = 360f))
        assertFalse(TaskbarLayoutPolicy.shouldGroupWindows(windowCount = 3, availableWidthDp = 840f))

        val windows = listOf(
            DesktopWindow("n1", InternalAppType.NOTES, "Note 1", WindowRectDp(0f, 0f, 300f, 300f), zIndex = 1, lifecycleState = WindowLifecycleState.ACTIVE),
            DesktopWindow("n2", InternalAppType.NOTES, "Note 2", WindowRectDp(0f, 0f, 300f, 300f), zIndex = 2, lifecycleState = WindowLifecycleState.MINIMIZED, isMinimized = true),
            DesktopWindow("b1", InternalAppType.WEB_BROWSER, "Web", WindowRectDp(0f, 0f, 300f, 300f), zIndex = 3, lifecycleState = WindowLifecycleState.SUSPENDED, isMinimized = true)
        )
        val grouped = TaskbarLayoutPolicy.groupByApplication(windows, activeWindowId = "n1")
        assertEquals(2, grouped.size)
        assertEquals("Notes (2)", grouped.first { it.appType == InternalAppType.NOTES }.label)
        assertTrue(grouped.first { it.appType == InternalAppType.WEB_BROWSER }.label.startsWith("[Zz]"))
    }

    @Test
    fun startMenuFitsNarrowCoverScreenAndSearchesUnifiedSources() {
        val (w, h) = StartMenuPolicy.computeAdaptiveBoundsDp(deskWidthDp = 340f, deskHeightDp = 500f)
        assertTrue("Start menu width $w must fit inside 340dp", w <= 320f)
        assertTrue("Start menu max height $h must fit inside 500dp", h <= 476f)

        val res = StartMenuPolicy.filterAll(
            query = "NGDR",
            installedApps = emptyList(),
            notes = listOf(NoteEntity(1L, "NGDR Committee Minutes", "Review portal")),
            documents = listOf(EditorDocumentEntity("d1", "NGDR-Spec.md", "Details")),
            files = emptyList()
        )
        assertEquals(1, res.notes.size)
        assertEquals(1, res.documents.size)
    }
}
