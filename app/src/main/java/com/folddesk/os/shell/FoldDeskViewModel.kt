package com.folddesk.os.shell

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.folddesk.os.androidintegration.AndroidIntegrationManager
import com.folddesk.os.apps.DocumentSaveResult
import com.folddesk.os.apps.EditorSaveCoordinator
import com.folddesk.os.files.SafFileItem
import com.folddesk.os.files.SafFileRepository
import com.folddesk.os.foldable.FoldableDisplayState
import com.folddesk.os.foldable.ScreenFormFactor
import com.folddesk.os.launcher.AppLauncherRepository
import com.folddesk.os.launcher.InstalledAppInfo
import com.folddesk.os.security.SecurityManager
import com.folddesk.os.storage.CustomWebAppEntity
import com.folddesk.os.storage.DesktopPreferences
import com.folddesk.os.storage.EditorDocumentEntity
import com.folddesk.os.storage.FoldDeskDatabase
import com.folddesk.os.storage.NoteEntity
import com.folddesk.os.storage.PreferencesStore
import com.folddesk.os.storage.WorkspaceEntity
import com.folddesk.os.ui.theme.ThemeMode
import com.folddesk.os.webapps.WebAppRepository
import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.InputUiMode
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.SnapTargetPreview
import com.folddesk.os.windowmanager.WindowLayoutMode
import com.folddesk.os.windowmanager.WindowLifecycleManager
import com.folddesk.os.windowmanager.WindowManagerEngine
import com.folddesk.os.windowmanager.WindowPayload
import com.folddesk.os.windowmanager.WindowRectDp
import com.folddesk.os.workspace.WorkspaceManager
import com.folddesk.os.workspace.WorkspacePreviewSnapshot
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StatusNotification(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val timestamp: String
)

class FoldDeskViewModel(application: Application) : AndroidViewModel(application) {

    val database = FoldDeskDatabase.getInstance(application)
    val preferencesStore = PreferencesStore(application)
    val securityManager = SecurityManager(application)
    val integrationManager = AndroidIntegrationManager(application)
    val fileRepository = SafFileRepository(application)
    val appLauncherRepository = AppLauncherRepository(application)
    val webAppRepository = WebAppRepository(database.customWebAppDao())
    val workspaceManager = WorkspaceManager(database.workspaceDao(), database.savedWindowDao())
    val editorSaveCoordinator = EditorSaveCoordinator(database.editorDocumentDao())

    private val windowEngine = WindowManagerEngine()
    val lifecycleManager = WindowLifecycleManager(maxRetainedHeavyWindows = 2)

    val preferences: StateFlow<DesktopPreferences> = preferencesStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, DesktopPreferences())

    val workspaces: StateFlow<List<WorkspaceEntity>> = workspaceManager.observeWorkspaces()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allNotes: StateFlow<List<NoteEntity>> = database.noteDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val allDocuments: StateFlow<List<EditorDocumentEntity>> = database.editorDocumentDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _workspaceSnapshots = MutableStateFlow<List<WorkspacePreviewSnapshot>>(emptyList())
    val workspaceSnapshots: StateFlow<List<WorkspacePreviewSnapshot>> = _workspaceSnapshots.asStateFlow()

    private val _windows = MutableStateFlow<List<DesktopWindow>>(emptyList())
    val windows: StateFlow<List<DesktopWindow>> = _windows.asStateFlow()

    private val _layoutMode = MutableStateFlow(WindowLayoutMode.SIDE_BY_SIDE)
    val layoutMode: StateFlow<WindowLayoutMode> = _layoutMode.asStateFlow()

    private val _activePage = MutableStateFlow(0)
    val activePage: StateFlow<Int> = _activePage.asStateFlow()

    private val _totalPages = MutableStateFlow(1)
    val totalPages: StateFlow<Int> = _totalPages.asStateFlow()

    private val _splitRatio = MutableStateFlow(0.5f)
    val splitRatio: StateFlow<Float> = _splitRatio.asStateFlow()

    private val _snapPreview = MutableStateFlow<SnapTargetPreview?>(null)
    val snapPreview: StateFlow<SnapTargetPreview?> = _snapPreview.asStateFlow()

    private val _displayState = MutableStateFlow(FoldableDisplayState())
    val displayState: StateFlow<FoldableDisplayState> = _displayState.asStateFlow()

    private val _recentApps = MutableStateFlow<List<InternalAppType>>(emptyList())
    val recentApps: StateFlow<List<InternalAppType>> = _recentApps.asStateFlow()

    private val _notifications = MutableStateFlow<List<StatusNotification>>(emptyList())
    val notifications: StateFlow<List<StatusNotification>> = _notifications.asStateFlow()

    private val _saveSignal = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val saveSignal: SharedFlow<String> = _saveSignal.asSharedFlow()

    private val _deskSizeDp = MutableStateFlow(Pair(840f, 620f))
    private var activeWorkspaceId: String = "general_productivity"
    private var preCoverRects: Map<String, Pair<WindowRectDp, Int>> = emptyMap()

    init {
        viewModelScope.launch {
            workspaceManager.ensureDefaultProfilesSeeded()
            webAppRepository.ensureDefaultsSeeded()
            val prefs = preferencesStore.preferencesFlow.first()
            activeWorkspaceId = prefs.activeWorkspaceId
            val loaded = workspaceManager.loadWorkspaceState(activeWorkspaceId)
            _layoutMode.value = loaded.layoutMode
            _splitRatio.value = loaded.splitRatio
            _activePage.value = loaded.activePage
            if (loaded.windows.isNotEmpty()) {
                val (w, h) = _deskSizeDp.value
                val clamped = windowEngine.clampToBounds(loaded.windows, w, h)
                updateWindowsWithLifecycle(clamped)
            } else {
                val (w, h) = _deskSizeDp.value
                var list = windowEngine.createWindow(emptyList(), InternalAppType.NOTES, w, h)
                list = windowEngine.createWindow(list, InternalAppType.TEXT_EDITOR, w, h)
                val arranged = windowEngine.arrangeLayout(list, _layoutMode.value, w, h, _displayState.value.hingeGeometryDp, _splitRatio.value)
                updateWindowsWithLifecycle(arranged)
                persistCurrentWorkspace()
            }
            _installedApps.value = runCatching { appLauncherRepository.loadInstalledApps() }.getOrDefault(emptyList())
            refreshWorkspaceSnapshots()
        }
    }

    private fun updateWindowsWithLifecycle(updated: List<DesktopWindow>, targetPage: Int? = null) {
        val total = windowEngine.totalPages(updated)
        _totalPages.value = total
        val nextPage = (targetPage ?: _activePage.value).coerceIn(0, (total - 1).coerceAtLeast(0))
        _activePage.value = nextPage
        val activeId = windowEngine.activeWindowId(updated, nextPage)
        _windows.value = lifecycleManager.reconcileLifecycle(updated, nextPage, activeId)
    }

    fun refreshWorkspaceSnapshots() {
        viewModelScope.launch {
            _workspaceSnapshots.value = workspaceManager.loadPreviewSnapshots()
        }
    }

    suspend fun searchAuthorizedFiles(query: String): List<SafFileItem> {
        return fileRepository.searchAuthorizedFiles(preferences.value.safTreeUri, query)
    }

    fun updateDisplayState(state: FoldableDisplayState) {
        val prev = _displayState.value
        _displayState.value = state
        val formChanged = prev.formFactor != state.formFactor
        val orientationChanged = prev.isLandscape != state.isLandscape
        val postureChanged = prev.posture != state.posture || prev.hingeGeometryDp != state.hingeGeometryDp

        if (formChanged || orientationChanged || postureChanged) {
            val (w, h) = _deskSizeDp.value
            val hinge = state.hingeGeometryDp

            if (prev.formFactor != ScreenFormFactor.COVER_COMPACT &&
                state.formFactor == ScreenFormFactor.COVER_COMPACT
            ) {
                preCoverRects = _windows.value.associate { it.id to Pair(it.rect, it.pageIndex) }
            }

            val current = _windows.value
            val next = when {
                prev.formFactor == ScreenFormFactor.COVER_COMPACT &&
                    state.formFactor != ScreenFormFactor.COVER_COMPACT &&
                    _layoutMode.value == WindowLayoutMode.FREEFORM &&
                    preCoverRects.isNotEmpty() -> {
                    val restored = current.map { win ->
                        val saved = preCoverRects[win.id]
                        if (saved != null) win.copy(rect = saved.first, pageIndex = saved.second) else win
                    }
                    windowEngine.clampToBounds(restored, w, h)
                }
                _layoutMode.value == WindowLayoutMode.FREEFORM -> {
                    windowEngine.clampToBounds(current, w, h)
                }
                else -> {
                    windowEngine.arrangeLayout(current, _layoutMode.value, w, h, hinge, _splitRatio.value)
                }
            }
            updateWindowsWithLifecycle(next)
            persistCurrentWorkspace()
        }
    }

    fun updateDeskAreaDp(widthDp: Float, heightDp: Float) {
        if (widthDp <= 0f || heightDp <= 0f) return
        val prev = _deskSizeDp.value
        if (kotlin.math.abs(prev.first - widthDp) > 4f || kotlin.math.abs(prev.second - heightDp) > 4f) {
            _deskSizeDp.value = Pair(widthDp, heightDp)
            val hinge = _displayState.value.hingeGeometryDp
            val next = if (_layoutMode.value == WindowLayoutMode.FREEFORM) {
                windowEngine.clampToBounds(_windows.value, widthDp, heightDp)
            } else {
                windowEngine.arrangeLayout(_windows.value, _layoutMode.value, widthDp, heightDp, hinge, _splitRatio.value)
            }
            updateWindowsWithLifecycle(next)
        }
    }

    fun openWindow(
        appType: InternalAppType,
        customTitle: String? = null,
        payload: WindowPayload = WindowPayload()
    ) {
        val (w, h) = _deskSizeDp.value
        val created = windowEngine.createWindow(
            existing = _windows.value,
            appType = appType,
            deskWidthDp = w,
            deskHeightDp = h,
            customTitle = customTitle,
            payload = payload,
            activePage = _activePage.value
        )
        val arranged = if (_layoutMode.value == WindowLayoutMode.FREEFORM) {
            created
        } else {
            windowEngine.arrangeLayout(created, _layoutMode.value, w, h, _displayState.value.hingeGeometryDp, _splitRatio.value)
        }
        val newPage = arranged.lastOrNull()?.pageIndex ?: 0
        updateWindowsWithLifecycle(arranged, targetPage = newPage)
        _recentApps.update { list -> (listOf(appType) + list.filterNot { it == appType }).take(6) }
        persistCurrentWorkspace()
    }

    fun openCustomWebApp(app: CustomWebAppEntity) {
        openWindow(
            appType = InternalAppType.CUSTOM_WEB_APP,
            customTitle = app.name,
            payload = WindowPayload(
                url = app.url,
                customAppName = app.name,
                desktopUserAgent = app.desktopMode,
                preferExternalBrowser = app.preferExternalBrowser
            )
        )
    }

    fun openFileInViewer(uri: Uri, name: String, mimeType: String) {
        openWindow(
            appType = InternalAppType.DOCUMENT_VIEWER,
            customTitle = "Viewer: $name",
            payload = WindowPayload(uri = uri.toString(), fileName = name, mimeType = mimeType)
        )
    }

    fun openFileInEditor(uri: Uri, name: String) {
        openWindow(
            appType = InternalAppType.TEXT_EDITOR,
            customTitle = "Editor: $name",
            payload = WindowPayload(uri = uri.toString(), fileName = name)
        )
    }

    fun openSavedDocument(doc: EditorDocumentEntity) {
        openWindow(
            appType = InternalAppType.TEXT_EDITOR,
            customTitle = "Editor: ${doc.title}",
            payload = WindowPayload(activeEditorDocId = doc.id)
        )
    }

    fun openSavedNote(note: NoteEntity) {
        openWindow(
            appType = InternalAppType.NOTES,
            customTitle = "Notes: ${note.title}",
            payload = WindowPayload(selectedNoteId = note.id)
        )
    }

    fun updateWindowPayload(id: String, transform: (WindowPayload) -> WindowPayload) {
        _windows.update { windowEngine.updateWindowPayload(it, id, transform) }
        persistCurrentWorkspace()
    }

    /**
     * B02 Fix: Focus/restore recomputes tiled layout if the window was minimized so it never overlaps!
     */
    fun focusWindow(id: String) {
        val (w, h) = _deskSizeDp.value
        val next = windowEngine.focusWindowWithLayout(
            windows = _windows.value,
            id = id,
            mode = _layoutMode.value,
            deskWidthDp = w,
            deskHeightDp = h,
            hinge = _displayState.value.hingeGeometryDp,
            splitRatio = _splitRatio.value
        )
        val targetPage = next.find { it.id == id }?.pageIndex ?: _activePage.value
        updateWindowsWithLifecycle(next, targetPage = targetPage)
        persistCurrentWorkspace()
    }

    /**
     * B02 Fix: Minimizing in tiled mode reflows remaining windows cleanly.
     */
    fun minimizeWindow(id: String) {
        val (w, h) = _deskSizeDp.value
        val next = windowEngine.minimizeWindowWithLayout(
            windows = _windows.value,
            id = id,
            mode = _layoutMode.value,
            deskWidthDp = w,
            deskHeightDp = h,
            hinge = _displayState.value.hingeGeometryDp,
            splitRatio = _splitRatio.value
        )
        updateWindowsWithLifecycle(next)
        persistCurrentWorkspace()
    }

    fun toggleMaximizeWindow(id: String) {
        val (w, h) = _deskSizeDp.value
        val next = windowEngine.toggleMaximize(_windows.value, id, w, h)
        updateWindowsWithLifecycle(next)
        persistCurrentWorkspace()
    }

    /**
     * B02 Fix: Closing in tiled mode reflows remaining windows cleanly.
     */
    fun closeWindow(id: String) {
        val (w, h) = _deskSizeDp.value
        val next = windowEngine.closeWindowWithLayout(
            windows = _windows.value,
            id = id,
            mode = _layoutMode.value,
            deskWidthDp = w,
            deskHeightDp = h,
            hinge = _displayState.value.hingeGeometryDp,
            splitRatio = _splitRatio.value
        )
        updateWindowsWithLifecycle(next)
        persistCurrentWorkspace()
    }

    fun closeActiveWindow() {
        val activeId = activeWindowId() ?: return
        closeWindow(activeId)
    }

    fun triggerSaveActiveWindow() {
        val activeId = activeWindowId() ?: return
        _saveSignal.tryEmit(activeId)
    }

    /**
     * B03 & B04 Fix: Returns confirmed DocumentSaveResult synchronously to the editor caller.
     */
    suspend fun persistEditorDraftAtomically(
        doc: EditorDocumentEntity,
        expectedRevision: Long?,
        editGeneration: Long
    ): DocumentSaveResult {
        return withContext(NonCancellable) {
            editorSaveCoordinator.saveDocumentAtomically(doc, expectedRevision, editGeneration)
        }
    }

    fun launchEditorBackgroundFlush(
        doc: EditorDocumentEntity,
        expectedRevision: Long?,
        editGeneration: Long
    ) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                editorSaveCoordinator.saveDocumentAtomically(doc, expectedRevision, editGeneration)
            }
        }
    }

    suspend fun persistNoteConfirmed(note: NoteEntity): Boolean {
        return withContext(NonCancellable) {
            runCatching {
                database.noteDao().upsert(note)
                true
            }.getOrDefault(false)
        }
    }

    fun persistNoteBackground(note: NoteEntity) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                runCatching { database.noteDao().upsert(note) }
            }
        }
    }

    fun cycleWindows() {
        val cycled = windowEngine.cycleActiveWindow(_windows.value, _activePage.value)
        updateWindowsWithLifecycle(cycled)
    }

    fun moveWindow(id: String, dxDp: Float, dyDp: Float) {
        val (w, h) = _deskSizeDp.value
        _layoutMode.value = WindowLayoutMode.FREEFORM
        val moved = windowEngine.moveWindow(_windows.value, id, dxDp, dyDp, w, h)
        val target = moved.find { it.id == id }
        _snapPreview.value = target?.let {
            windowEngine.computeSnapPreview(it, w, h, _displayState.value.hingeGeometryDp)
        }
        updateWindowsWithLifecycle(moved, targetPage = 0)
    }

    fun finishMoveWindow(id: String) {
        val (w, h) = _deskSizeDp.value
        _snapPreview.value = null
        val snapped = windowEngine.applyEdgeSnap(_windows.value, id, w, h, _displayState.value.hingeGeometryDp)
        updateWindowsWithLifecycle(snapped, targetPage = 0)
        persistCurrentWorkspace()
    }

    fun resizeWindow(id: String, dwDp: Float, dhDp: Float) {
        val (w, h) = _deskSizeDp.value
        _layoutMode.value = WindowLayoutMode.FREEFORM
        val resized = windowEngine.resizeWindow(_windows.value, id, dwDp, dhDp, w, h)
        updateWindowsWithLifecycle(resized, targetPage = 0)
    }

    fun finishResizeWindow(id: String) {
        val (w, h) = _deskSizeDp.value
        val clamped = windowEngine.clampToBounds(_windows.value, w, h)
        updateWindowsWithLifecycle(clamped, targetPage = 0)
        persistCurrentWorkspace()
    }

    fun updateSplitRatio(newRatio: Float) {
        val clamped = newRatio.coerceIn(0.25f, 0.75f)
        _splitRatio.value = clamped
        val (w, h) = _deskSizeDp.value
        val arranged = windowEngine.arrangeLayout(
            _windows.value,
            _layoutMode.value,
            w,
            h,
            _displayState.value.hingeGeometryDp,
            clamped
        )
        updateWindowsWithLifecycle(arranged)
    }

    fun finishSplitRatioAdjust() {
        persistCurrentWorkspace()
    }

    fun arrangeLayout(mode: WindowLayoutMode) {
        val (w, h) = _deskSizeDp.value
        val hinge = _displayState.value.hingeGeometryDp
        _layoutMode.value = mode
        val arranged = windowEngine.arrangeLayout(_windows.value, mode, w, h, hinge, _splitRatio.value)
        updateWindowsWithLifecycle(arranged)
        persistCurrentWorkspace()
    }

    fun setActivePage(page: Int) {
        updateWindowsWithLifecycle(_windows.value, targetPage = page)
        persistCurrentWorkspace()
    }

    fun nextPage() = setActivePage(_activePage.value + 1)
    fun previousPage() = setActivePage(_activePage.value - 1)

    fun activeWindowId(): String? = windowEngine.activeWindowId(_windows.value, _activePage.value)

    fun switchWorkspace(workspaceId: String) {
        viewModelScope.launch {
            persistCurrentWorkspaceSuspend()
            activeWorkspaceId = workspaceId
            preferencesStore.setActiveWorkspaceId(workspaceId)
            val loaded = workspaceManager.loadWorkspaceState(workspaceId)
            val (w, h) = _deskSizeDp.value
            _layoutMode.value = loaded.layoutMode
            _splitRatio.value = loaded.splitRatio
            preferencesStore.setUiScale(loaded.uiScale)
            preferencesStore.setWallpaperPreset(loaded.wallpaperPreset)
            if (loaded.customWallpaperUri != null) {
                preferencesStore.setCustomWallpaperUri(loaded.customWallpaperUri)
            }
            preferencesStore.setPinnedTaskbarAppsCsv(loaded.pinnedApps.joinToString(",") { it.name })
            val clamped = windowEngine.clampToBounds(loaded.windows, w, h)
            updateWindowsWithLifecycle(clamped, targetPage = loaded.activePage)
            refreshWorkspaceSnapshots()
            pushNotification("Switched workspace profile (layout: ${loaded.layoutMode.name}).")
        }
    }

    fun createWorkspace(name: String, description: String) {
        viewModelScope.launch {
            val created = workspaceManager.createCustomWorkspace(name, description)
            switchWorkspace(created.id)
            pushNotification("Created workspace '${created.name}'.")
        }
    }

    fun deleteWorkspace(workspaceId: String) {
        viewModelScope.launch {
            workspaceManager.deleteCustomWorkspace(workspaceId)
            if (activeWorkspaceId == workspaceId) {
                switchWorkspace("general_productivity")
            }
            refreshWorkspaceSnapshots()
            pushNotification("Deleted custom workspace.")
        }
    }

    fun togglePinnedTaskbarApp(appType: InternalAppType) {
        val current = parsePinnedApps(preferences.value.pinnedTaskbarAppsCsv).toMutableList()
        if (appType in current) current.remove(appType) else current.add(appType)
        viewModelScope.launch {
            preferencesStore.setPinnedTaskbarAppsCsv(current.joinToString(",") { it.name })
            persistCurrentWorkspaceSuspend()
        }
    }

    fun parsePinnedApps(csv: String): List<InternalAppType> {
        return csv.split(",")
            .mapNotNull { runCatching { InternalAppType.valueOf(it.trim()) }.getOrNull() }
            .ifEmpty {
                listOf(
                    InternalAppType.FILE_MANAGER,
                    InternalAppType.TEXT_EDITOR,
                    InternalAppType.WEB_BROWSER,
                    InternalAppType.NOTES,
                    InternalAppType.CALCULATOR
                )
            }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { preferencesStore.setThemeMode(mode) }
    fun setWallpaperPreset(preset: String) = viewModelScope.launch {
        preferencesStore.setWallpaperPreset(preset)
        persistCurrentWorkspaceSuspend()
    }
    fun setCustomWallpaperUri(uri: String?) = viewModelScope.launch {
        preferencesStore.setCustomWallpaperUri(uri)
        persistCurrentWorkspaceSuspend()
    }
    fun setImmersiveMode(enabled: Boolean) = viewModelScope.launch { preferencesStore.setImmersiveMode(enabled) }
    fun setShowDesktopIcons(show: Boolean) = viewModelScope.launch { preferencesStore.setShowDesktopIcons(show) }
    fun setAutoHideShortcuts(enabled: Boolean) = viewModelScope.launch { preferencesStore.setAutoHideShortcuts(enabled) }
    fun setCompactShortcuts(compact: Boolean) = viewModelScope.launch { preferencesStore.setCompactShortcuts(compact) }
    fun setShortcutIconSize(sizeDp: Int) = viewModelScope.launch { preferencesStore.setShortcutIconSize(sizeDp) }
    fun setInputUiMode(mode: InputUiMode) = viewModelScope.launch { preferencesStore.setInputUiMode(mode) }
    fun setUiScale(scale: Float) = viewModelScope.launch {
        preferencesStore.setUiScale(scale)
        persistCurrentWorkspaceSuspend()
    }
    fun setAutoHideTaskbar(enabled: Boolean) = viewModelScope.launch { preferencesStore.setAutoHideTaskbar(enabled) }
    fun setSafTreeUri(uri: String?) = viewModelScope.launch {
        preferencesStore.setSafTreeUri(uri)
        if (uri != null) pushNotification("Authorized folder via Storage Access Framework.")
    }

    fun pushNotification(message: String) {
        val now = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
        _notifications.update { list ->
            (listOf(StatusNotification(message = message, timestamp = now)) + list).take(25)
        }
    }

    fun clearNotifications() {
        _notifications.value = emptyList()
    }

    private fun persistCurrentWorkspace() {
        viewModelScope.launch { persistCurrentWorkspaceSuspend() }
    }

    private suspend fun persistCurrentWorkspaceSuspend() {
        val snapshot = _windows.value
        val mode = _layoutMode.value
        val wsId = activeWorkspaceId
        val page = _activePage.value
        val ratio = _splitRatio.value
        val prefs = preferences.value
        val pinned = parsePinnedApps(prefs.pinnedTaskbarAppsCsv)
        withContext(NonCancellable) {
            workspaceManager.saveWorkspaceWindows(
                workspaceId = wsId,
                windows = snapshot,
                layoutMode = mode,
                activePage = page,
                splitRatio = ratio,
                pinnedApps = pinned,
                uiScale = prefs.uiScale,
                wallpaperPreset = prefs.wallpaperPreset,
                customWallpaperUri = prefs.customWallpaperUri
            )
        }
    }
}
