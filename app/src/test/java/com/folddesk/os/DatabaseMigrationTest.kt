package com.folddesk.os

import com.folddesk.os.storage.DatabaseMigrationSql
import com.folddesk.os.storage.SavedWindowDao
import com.folddesk.os.storage.SavedWindowEntity
import com.folddesk.os.storage.WorkspaceDao
import com.folddesk.os.storage.WorkspaceEntity
import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.WindowLayoutMode
import com.folddesk.os.windowmanager.WindowRectDp
import com.folddesk.os.workspace.WorkspaceManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryV3WorkspaceStore : WorkspaceDao, SavedWindowDao {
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
        val cur = workspaces[id]
        if (cur != null && !cur.isBuiltIn) workspaces.remove(id)
    }
    override suspend fun clearWindowsForWorkspace(workspaceId: String) {
        windows[workspaceId] = mutableListOf()
    }
    override suspend fun insertWindows(windows: List<SavedWindowEntity>) {
        windows.forEach { w -> this.windows.getOrPut(w.workspaceId) { mutableListOf() }.add(w) }
    }
    override suspend fun getForWorkspace(workspaceId: String): List<SavedWindowEntity> =
        windows[workspaceId]?.sortedBy { it.zIndex } ?: emptyList()
    override suspend fun getAllSavedWindows(): List<SavedWindowEntity> =
        windows.values.flatten()
    override suspend fun clearWorkspace(workspaceId: String) = clearWindowsForWorkspace(workspaceId)
    override suspend fun insertAll(windows: List<SavedWindowEntity>) = insertWindows(windows)
}

class DatabaseMigrationTest {

    @Test
    fun migrationSqlCoversAllV1ToV2AndV2ToV3SchemaColumns() {
        val v1v2 = DatabaseMigrationSql.V1_TO_V2.joinToString("\n")
        assertTrue(v1v2.contains("restoreXDp"))
        assertTrue(v1v2.contains("pageIndex"))
        assertTrue(v1v2.contains("revision"))

        val v2v3 = DatabaseMigrationSql.V2_TO_V3.joinToString("\n")
        assertTrue(v2v3.contains("activePage"))
        assertTrue(v2v3.contains("splitRatio"))
        assertTrue(v2v3.contains("pinnedAppsJson"))
        assertTrue(v2v3.contains("uiScale"))
        assertTrue(v2v3.contains("wallpaperPreset"))
        assertTrue(v2v3.contains("ALTER TABLE notes ADD COLUMN revision"))
    }

    @Test
    fun seedsAllEightProfilesIncludingNgdrAndPersistsFullWorkspaceState() = runTest {
        val store = InMemoryV3WorkspaceStore()
        val manager = WorkspaceManager(store, store)
        manager.ensureDefaultProfilesSeeded()

        val all = store.getAllOnce()
        assertEquals(8, all.size)
        assertTrue(all.any { it.name == "NGDR Project Management" })

        val win = DesktopWindow(
            id = "ngdr-win-1",
            appType = InternalAppType.DOCUMENT_VIEWER,
            title = "NGDR-Report.pdf",
            rect = WindowRectDp(10f, 10f, 400f, 500f),
            zIndex = 12,
            pageIndex = 1
        )
        manager.saveWorkspaceWindows(
            workspaceId = "ngdr_project_management",
            windows = listOf(win),
            layoutMode = WindowLayoutMode.FOUR_GRID,
            activePage = 1,
            splitRatio = 0.62f,
            pinnedApps = listOf(InternalAppType.DOCUMENT_VIEWER, InternalAppType.TEXT_EDITOR),
            uiScale = 1.15f,
            wallpaperPreset = "ocean_blue",
            customWallpaperUri = null
        )

        val loaded = manager.loadWorkspaceState("ngdr_project_management")
        assertEquals(WindowLayoutMode.FOUR_GRID, loaded.layoutMode)
        assertEquals(1, loaded.activePage)
        assertEquals(0.62f, loaded.splitRatio, 0.01f)
        assertEquals(1.15f, loaded.uiScale, 0.01f)
        assertEquals("ocean_blue", loaded.wallpaperPreset)
        assertEquals(listOf(InternalAppType.DOCUMENT_VIEWER, InternalAppType.TEXT_EDITOR), loaded.pinnedApps)
        assertEquals(1, loaded.windows.size)

        val previews = manager.loadPreviewSnapshots()
        assertEquals(1, previews.first { it.workspace.id == "ngdr_project_management" }.windowCount)
    }
}
