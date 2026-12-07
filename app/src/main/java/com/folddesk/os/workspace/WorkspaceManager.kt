package com.folddesk.os.workspace

import com.folddesk.os.storage.SavedWindowDao
import com.folddesk.os.storage.SavedWindowEntity
import com.folddesk.os.storage.WorkspaceDao
import com.folddesk.os.storage.WorkspaceEntity
import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.WindowLayoutMode
import com.folddesk.os.windowmanager.WindowPayload
import com.folddesk.os.windowmanager.WindowRectDp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.folddesk.os.launcher.AppRef
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

data class LoadedWorkspaceState(
    val workspaceId: String,
    val layoutMode: WindowLayoutMode,
    val activePage: Int,
    val splitRatio: Float,
    val pinnedApps: List<InternalAppType>,
    val uiScale: Float,
    val wallpaperPreset: String,
    val customWallpaperUri: String?,
    val windows: List<DesktopWindow>
)

data class WorkspacePreviewSnapshot(
    val workspace: WorkspaceEntity,
    val windows: List<WindowRectDp>,
    val windowCount: Int
)

class WorkspaceManager(
    private val workspaceDao: WorkspaceDao,
    private val savedWindowDao: SavedWindowDao
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val saveMutex = Mutex()

    fun observeWorkspaces(): Flow<List<WorkspaceEntity>> = workspaceDao.observeAll()

    suspend fun ensureDefaultProfilesSeeded() {
        val defaults = listOf(
            WorkspaceEntity(
                id = "general_productivity",
                name = "General Productivity",
                description = "Daily notes, tasks, calculator, and web browsing.",
                shortcutsJson = json.encodeToString(listOf("NOTES", "TASKS", "FILE_MANAGER", "WEB_BROWSER", "CALCULATOR")),
                layoutMode = WindowLayoutMode.SIDE_BY_SIDE.name,
                isBuiltIn = true
            ),
            WorkspaceEntity(
                id = "office_work",
                name = "Office Work",
                description = "Text editor, file manager, document viewer, and calendar.",
                shortcutsJson = json.encodeToString(listOf("TEXT_EDITOR", "FILE_MANAGER", "DOCUMENT_VIEWER", "CALENDAR", "CLIPBOARD")),
                layoutMode = WindowLayoutMode.SIDE_BY_SIDE.name,
                isBuiltIn = true
            ),
            WorkspaceEntity(
                id = "ngdr_project_management",
                name = "NGDR Project Management",
                description = "Exploration report scrutiny, portal planning, CSV/PDF review, tasks, and notes.",
                shortcutsJson = json.encodeToString(listOf("DOCUMENT_VIEWER", "FILE_MANAGER", "TEXT_EDITOR", "TASKS", "CALENDAR")),
                layoutMode = WindowLayoutMode.SIDE_BY_SIDE.name,
                isBuiltIn = true,
                pinnedAppsJson = json.encodeToString(listOf("DOCUMENT_VIEWER", "FILE_MANAGER", "TEXT_EDITOR", "TASKS", "NOTES"))
            ),
            WorkspaceEntity(
                id = "geological_research",
                name = "Geological Research",
                description = "Field notes, CSV & PDF document viewer, scratchpad, and web references.",
                shortcutsJson = json.encodeToString(listOf("DOCUMENT_VIEWER", "NOTES", "SCRATCHPAD", "FILE_MANAGER", "WEB_BROWSER")),
                layoutMode = WindowLayoutMode.FOUR_GRID.name,
                isBuiltIn = true
            ),
            WorkspaceEntity(
                id = "document_management",
                name = "Document Management",
                description = "Dual-pane file manager paired with PDF and text viewer.",
                shortcutsJson = json.encodeToString(listOf("FILE_MANAGER", "DOCUMENT_VIEWER", "TEXT_EDITOR", "CLIPBOARD")),
                layoutMode = WindowLayoutMode.SIDE_BY_SIDE.name,
                isBuiltIn = true
            ),
            WorkspaceEntity(
                id = "ai_and_research",
                name = "AI and Research",
                description = "Web applications, browser tabs, markdown editor, and clipboard workspace.",
                shortcutsJson = json.encodeToString(listOf("WEB_APP_MANAGER", "WEB_BROWSER", "TEXT_EDITOR", "NOTES", "CLIPBOARD")),
                layoutMode = WindowLayoutMode.SIDE_BY_SIDE.name,
                isBuiltIn = true
            ),
            WorkspaceEntity(
                id = "personal_planning",
                name = "Personal Planning",
                description = "Calendar, to-do list, LifeOS / LifePilot web apps, and notes.",
                shortcutsJson = json.encodeToString(listOf("CALENDAR", "TASKS", "NOTES", "WEB_APP_MANAGER")),
                layoutMode = WindowLayoutMode.FOUR_GRID.name,
                isBuiltIn = true
            ),
            WorkspaceEntity(
                id = "photography",
                name = "Photography",
                description = "Local image browsing, viewer, and visual scratchpad.",
                shortcutsJson = json.encodeToString(listOf("FILE_MANAGER", "DOCUMENT_VIEWER", "NOTES", "APP_LAUNCHER")),
                layoutMode = WindowLayoutMode.SIDE_BY_SIDE.name,
                isBuiltIn = true
            )
        )
        workspaceDao.insertAllIgnore(defaults)
    }

    suspend fun createCustomWorkspace(name: String, description: String): WorkspaceEntity {
        val entity = WorkspaceEntity(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = name.trim().ifBlank { "New Workspace" },
            description = description.trim().ifBlank { "User-defined desktop profile." },
            shortcutsJson = json.encodeToString(listOf("FILE_MANAGER", "NOTES", "WEB_BROWSER", "TASKS")),
            layoutMode = WindowLayoutMode.FREEFORM.name,
            isBuiltIn = false
        )
        workspaceDao.upsert(entity)
        return entity
    }

    suspend fun renameWorkspace(workspaceId: String, name: String) = saveMutex.withLock {
        val ws = workspaceDao.getById(workspaceId) ?: return@withLock
        workspaceDao.upsert(ws.copy(name = name.trim().ifBlank { ws.name }, updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteCustomWorkspace(workspaceId: String) = saveMutex.withLock {
        savedWindowDao.clearWorkspace(workspaceId)
        workspaceDao.deleteCustom(workspaceId)
    }

    suspend fun saveWorkspaceWindows(
        workspaceId: String,
        windows: List<DesktopWindow>,
        layoutMode: WindowLayoutMode,
        activePage: Int = 0,
        splitRatio: Float = 0.5f,
        pinnedApps: List<InternalAppType>? = null,
        uiScale: Float? = null,
        wallpaperPreset: String? = null,
        customWallpaperUri: String? = null
    ) = saveMutex.withLock {
        val entities = windows.map { w ->
            SavedWindowEntity(
                id = w.id,
                workspaceId = workspaceId,
                appType = w.appType.name,
                title = w.title,
                xDp = w.rect.x,
                yDp = w.rect.y,
                widthDp = w.rect.width,
                heightDp = w.rect.height,
                restoreXDp = w.restoreRect?.x,
                restoreYDp = w.restoreRect?.y,
                restoreWidthDp = w.restoreRect?.width,
                restoreHeightDp = w.restoreRect?.height,
                pageIndex = w.pageIndex,
                zIndex = w.zIndex,
                isMinimized = w.isMinimized,
                isMaximized = w.isMaximized,
                payloadJson = json.encodeToString(w.payload)
            )
        }
        workspaceDao.saveWorkspaceAtomically(
            workspaceId = workspaceId,
            layoutMode = layoutMode.name,
            activePage = activePage.coerceAtLeast(0),
            splitRatio = splitRatio.coerceIn(0.25f, 0.75f),
            pinnedAppsJson = pinnedApps?.let { json.encodeToString(it.map { app -> app.name }) },
            uiScale = uiScale,
            wallpaperPreset = wallpaperPreset,
            customWallpaperUri = customWallpaperUri,
            windows = entities
        )
    }

    suspend fun loadWorkspaceState(workspaceId: String): LoadedWorkspaceState = saveMutex.withLock {
        val ws = workspaceDao.getById(workspaceId)
        val layoutMode = ws?.layoutMode
            ?.let { runCatching { WindowLayoutMode.valueOf(it) }.getOrNull() }
            ?: WindowLayoutMode.SIDE_BY_SIDE

        val pinnedApps = ws?.pinnedAppsJson
            ?.let { raw ->
                runCatching { json.decodeFromString<List<String>>(raw) }
                    .getOrDefault(emptyList())
                    .mapNotNull { name -> runCatching { InternalAppType.valueOf(name) }.getOrNull() }
            }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf(
                InternalAppType.FILE_MANAGER,
                InternalAppType.TEXT_EDITOR,
                InternalAppType.WEB_BROWSER,
                InternalAppType.NOTES,
                InternalAppType.CALCULATOR
            )

        val windows = savedWindowDao.getForWorkspace(workspaceId).mapNotNull { e ->
            val type = runCatching { InternalAppType.valueOf(e.appType) }.getOrNull() ?: return@mapNotNull null
            val payload = runCatching { json.decodeFromString<WindowPayload>(e.payloadJson) }
                .getOrDefault(WindowPayload())
            val restoreRect = if (
                e.restoreXDp != null && e.restoreYDp != null &&
                e.restoreWidthDp != null && e.restoreHeightDp != null
            ) {
                WindowRectDp(e.restoreXDp, e.restoreYDp, e.restoreWidthDp, e.restoreHeightDp)
            } else null

            DesktopWindow(
                id = e.id,
                appType = type,
                title = e.title,
                rect = WindowRectDp(e.xDp, e.yDp, e.widthDp, e.heightDp),
                restoreRect = restoreRect,
                zIndex = e.zIndex,
                pageIndex = e.pageIndex.coerceAtLeast(0),
                isMinimized = e.isMinimized,
                isMaximized = e.isMaximized,
                payload = payload
            )
        }

        LoadedWorkspaceState(
            workspaceId = workspaceId,
            layoutMode = layoutMode,
            activePage = (ws?.activePage ?: 0).coerceAtLeast(0),
            splitRatio = (ws?.splitRatio ?: 0.5f).coerceIn(0.25f, 0.75f),
            pinnedApps = pinnedApps,
            uiScale = (ws?.uiScale ?: 1.0f).coerceIn(0.85f, 1.35f),
            wallpaperPreset = ws?.wallpaperPreset ?: "deep_slate",
            customWallpaperUri = ws?.customWallpaperUri,
            windows = windows
        )
    }

    suspend fun loadPreviewSnapshots(): List<WorkspacePreviewSnapshot> = saveMutex.withLock {
        val allWorkspaces = workspaceDao.getAllOnce()
        val allWindows = savedWindowDao.getAllSavedWindows().groupBy { it.workspaceId }
        allWorkspaces.map { ws ->
            val wsWins = allWindows[ws.id].orEmpty()
            val rects = wsWins.filter { !it.isMinimized }.map {
                WindowRectDp(it.xDp, it.yDp, it.widthDp, it.heightDp)
            }
            WorkspacePreviewSnapshot(
                workspace = ws,
                windows = rects,
                windowCount = wsWins.size
            )
        }
    }

    fun parseShortcuts(workspace: WorkspaceEntity?): List<InternalAppType> {
        if (workspace == null) {
            return listOf(
                InternalAppType.FILE_MANAGER,
                InternalAppType.NOTES,
                InternalAppType.WEB_BROWSER,
                InternalAppType.TASKS,
                InternalAppType.CALCULATOR
            )
        }
        val names = runCatching { json.decodeFromString<List<String>>(workspace.shortcutsJson) }
            .getOrDefault(emptyList())
        return names.mapNotNull { runCatching { InternalAppType.valueOf(it.removePrefix("tool:")) }.getOrNull() }
    }

    /** Desktop icons of a desktop (workspace): built-in tools and Android apps, in the user's order. */
    fun parseDesktopItems(workspace: WorkspaceEntity?): List<AppRef> {
        if (workspace == null) return parseShortcuts(null).map { AppRef.Tool(it) }
        val names = runCatching { json.decodeFromString<List<String>>(workspace.shortcutsJson) }
            .getOrDefault(emptyList())
        return AppRef.parseList(names)
    }

    suspend fun setDesktopItems(workspaceId: String, items: List<AppRef>) = saveMutex.withLock {
        val ws = workspaceDao.getById(workspaceId) ?: return@withLock
        val encoded = json.encodeToString(items.distinctBy { it.key }.map { it.key })
        workspaceDao.upsert(ws.copy(shortcutsJson = encoded, updatedAt = System.currentTimeMillis()))
    }
}
