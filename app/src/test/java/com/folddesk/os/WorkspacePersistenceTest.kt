package com.folddesk.os

import com.folddesk.os.storage.SavedWindowDao
import com.folddesk.os.storage.SavedWindowEntity
import com.folddesk.os.storage.WorkspaceDao
import com.folddesk.os.storage.WorkspaceEntity
import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.SavedBrowserTab
import com.folddesk.os.windowmanager.SavedScratchStroke
import com.folddesk.os.windowmanager.WindowLayoutMode
import com.folddesk.os.windowmanager.WindowPayload
import com.folddesk.os.windowmanager.WindowRectDp
import com.folddesk.os.workspace.WorkspaceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryWorkspaceStore : WorkspaceDao, SavedWindowDao {
    private val workspaces = mutableMapOf<String, WorkspaceEntity>()
    private val windows = mutableMapOf<String, MutableList<SavedWindowEntity>>()
    private val flow = MutableStateFlow<List<WorkspaceEntity>>(emptyList())

    override fun observeAll(): Flow<List<WorkspaceEntity>> = flow
    override suspend fun getAllOnce(): List<WorkspaceEntity> = workspaces.values.toList()
    override suspend fun getById(id: String): WorkspaceEntity? = workspaces[id]

    override suspend fun upsert(workspace: WorkspaceEntity) {
        workspaces[workspace.id] = workspace
        flow.value = workspaces.values.toList()
    }

    override suspend fun insertAllIgnore(workspaces: List<WorkspaceEntity>) {
        workspaces.forEach { this.workspaces.putIfAbsent(it.id, it) }
        flow.value = this.workspaces.values.toList()
    }

    override suspend fun deleteCustom(id: String) {
        val current = workspaces[id]
        if (current != null && !current.isBuiltIn) {
            workspaces.remove(id)
            flow.value = workspaces.values.toList()
        }
    }

    override suspend fun clearWindowsForWorkspace(workspaceId: String) {
        delay(2)
        windows[workspaceId] = mutableListOf()
    }

    override suspend fun insertWindows(windows: List<SavedWindowEntity>) {
        delay(2)
        windows.forEach { w ->
            this.windows.getOrPut(w.workspaceId) { mutableListOf() }.add(w)
        }
    }

    override suspend fun getForWorkspace(workspaceId: String): List<SavedWindowEntity> =
        windows[workspaceId]?.sortedBy { it.zIndex } ?: emptyList()

    override suspend fun getAllSavedWindows(): List<SavedWindowEntity> =
        windows.values.flatten()

    override suspend fun clearWorkspace(workspaceId: String) = clearWindowsForWorkspace(workspaceId)
    override suspend fun insertAll(windows: List<SavedWindowEntity>) = insertWindows(windows)
}

class WorkspacePersistenceTest {

    @Test
    fun restoresLayoutModeRestoreRectBrowserTabsAndScratchpadStrokes() = runTest {
        val store = InMemoryWorkspaceStore()
        val manager = WorkspaceManager(store, store)
        manager.ensureDefaultProfilesSeeded()

        val savedWindows = listOf(
            DesktopWindow(
                id = "browser-1",
                appType = InternalAppType.WEB_BROWSER,
                title = "Web Browser",
                rect = WindowRectDp(0f, 0f, 840f, 700f),
                restoreRect = WindowRectDp(40f, 50f, 420f, 380f),
                zIndex = 15,
                pageIndex = 1,
                isMaximized = true,
                payload = WindowPayload(
                    browserTabs = listOf(
                        SavedBrowserTab("t1", "LifeOS", "https://lifeos.example.com"),
                        SavedBrowserTab("t2", "Docs", "https://docs.example.com")
                    ),
                    activeBrowserTabId = "t2"
                )
            ),
            DesktopWindow(
                id = "sketch-1",
                appType = InternalAppType.SCRATCHPAD,
                title = "Scratchpad",
                rect = WindowRectDp(20f, 20f, 360f, 320f),
                zIndex = 16,
                payload = WindowPayload(
                    scratchpadStrokes = listOf(
                        SavedScratchStroke(listOf(0.1f to 0.1f, 0.5f to 0.6f), 0xFF2563EBL, 0.015f)
                    )
                )
            )
        )

        manager.saveWorkspaceWindows("office_work", savedWindows, WindowLayoutMode.FOUR_GRID, activePage = 1)
        val loaded = manager.loadWorkspaceState("office_work")

        assertEquals(WindowLayoutMode.FOUR_GRID, loaded.layoutMode)
        assertEquals(1, loaded.activePage)
        assertEquals(2, loaded.windows.size)

        val browser = loaded.windows.first { it.id == "browser-1" }
        assertTrue(browser.isMaximized)
        assertNotNull(browser.restoreRect)
        assertEquals(420f, browser.restoreRect!!.width, 0.01f)
        assertEquals(2, browser.payload.browserTabs.size)
        assertEquals("t2", browser.payload.activeBrowserTabId)

        val sketch = loaded.windows.first { it.id == "sketch-1" }
        assertEquals(1, sketch.payload.scratchpadStrokes.size)
    }

    @Test
    fun concurrentWorkspaceSavesRemainSerializedAndNeverCorruptCount() = runTest {
        val store = InMemoryWorkspaceStore()
        val manager = WorkspaceManager(store, store)
        manager.ensureDefaultProfilesSeeded()

        val jobs = (1..20).map { iteration ->
            async(Dispatchers.Default) {
                val wins = (1..3).map { idx ->
                    DesktopWindow(
                        id = "w-$iteration-$idx",
                        appType = InternalAppType.NOTES,
                        title = "Note $iteration-$idx",
                        rect = WindowRectDp(10f * idx, 10f, 300f, 250f),
                        zIndex = idx
                    )
                }
                manager.saveWorkspaceWindows("general_productivity", wins, WindowLayoutMode.SIDE_BY_SIDE)
            }
        }
        jobs.awaitAll()

        val finalState = manager.loadWorkspaceState("general_productivity")
        assertEquals(3, finalState.windows.size)
        assertEquals(WindowLayoutMode.SIDE_BY_SIDE, finalState.layoutMode)
    }
}
