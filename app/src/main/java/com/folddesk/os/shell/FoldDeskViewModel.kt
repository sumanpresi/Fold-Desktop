package com.folddesk.os.shell

import com.folddesk.os.support.logFailure

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.folddesk.os.androidintegration.AndroidIntegrationManager
import com.folddesk.os.androidintegration.ExternalLaunchMode
import com.folddesk.os.launcher.AppRef
import com.folddesk.os.launcher.DefaultHandler
import com.folddesk.os.launcher.FileCategory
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
import com.folddesk.os.windowmanager.HingeGeometryDp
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
import com.folddesk.os.androidintegration.ExternalDrive
import com.folddesk.os.androidintegration.ExternalDrives
import com.folddesk.os.androidintegration.StorageLocation
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StatusNotification(
    // Unique even for two messages in the same millisecond (the list uses it as a key; duplicates would crash it).
    val id: Long = StatusNotificationIds.next(),
    val message: String,
    val timestamp: String
)

internal object StatusNotificationIds {
    private val counter = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())
    fun next(): Long = counter.incrementAndGet()
}

class FoldDeskViewModel(application: Application) : AndroidViewModel(application) {

    val database = FoldDeskDatabase.getInstance(application)
    val preferencesStore = PreferencesStore(application)
    val securityManager = SecurityManager(application)
    val integrationManager = AndroidIntegrationManager(application)
    val fileRepository = SafFileRepository(application)
    val appLauncherRepository = AppLauncherRepository(application)
    val webAppRepository = WebAppRepository(database.customWebAppDao())
    val externalDrives = ExternalDrives(application)
    val workspaceManager = WorkspaceManager(database.workspaceDao(), database.savedWindowDao())
    val editorSaveCoordinator = EditorSaveCoordinator(database.editorDocumentDao())

    private val windowEngine = WindowManagerEngine()
    val lifecycleManager = WindowLifecycleManager(maxRetainedHeavyWindows = 2)

    val preferences: StateFlow<DesktopPreferences> = preferencesStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, DesktopPreferences())

    // Deleted built-in desktops stay hidden (built-ins are re-seeded on every start).
    val workspaces: StateFlow<List<WorkspaceEntity>> = kotlinx.coroutines.flow.combine(
        workspaceManager.observeWorkspaces(),
        preferencesStore.preferencesFlow
    ) { list, prefs ->
        val hidden = prefs.hiddenDesktopsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        DesktopOrder.apply(list.filter { it.id !in hidden }, prefs.desktopOrderCsv) { it.id }
    }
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
    /** Window sizes from before the desktop shrank (keyboard, split screen), restored when room returns. */
    private val deskFit = com.folddesk.os.windowmanager.DeskFitMemory()
    /** Last size and place of each app's window, saved on this phone only. */
    private val sizeMemory = com.folddesk.os.windowmanager.WindowSizeMemory().also { mem ->
        runCatching { mem.decode(getApplication<Application>().getSharedPreferences("window_sizes", android.content.Context.MODE_PRIVATE).getString("sizes", null)) }.logFailure("FoldDeskViewModel:123")
    }
    private fun saveSizeMemory() {
        runCatching {
            getApplication<Application>().getSharedPreferences("window_sizes", android.content.Context.MODE_PRIVATE)
                .edit().putString("sizes", sizeMemory.encode()).apply()
        }.logFailure("FoldDeskViewModel:126")
    }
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

    /** Top-left of the desktop canvas inside the app window, in dp (below the top bar / status bar). */
    private var deskOriginDp: Pair<Float, Float> = Pair(0f, 0f)

    /** True while a workspace switch is in flight, so stray saves cannot write one workspace's windows into another. */
    private var isSwitchingWorkspace = false
    private var activeWorkspaceId: String = "general_productivity"
    private var preCoverRects: Map<String, Pair<WindowRectDp, Int>> = emptyMap()

    init {
        viewModelScope.launch {
            workspaceManager.ensureDefaultProfilesSeeded()
            // After a reinstall, rebuild desktops from the small Google-backup snapshot (the database itself
            // is kept out of cloud backup for privacy).
            val restored = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.folddesk.os.storage.DesktopCloudSnapshot.restoreIfNeeded(getApplication(), database.workspaceDao())
            }
            if (restored > 0) pushNotification("Restored $restored desktops from your Google backup.")
            launch(kotlinx.coroutines.Dispatchers.IO) {
                database.workspaceDao().observeAll().collect {
                    com.folddesk.os.storage.DesktopCloudSnapshot.write(getApplication(), it)
                }
            }
            webAppRepository.ensureDefaultsSeeded()
            val prefs = preferencesStore.preferencesFlow.first()
            activeWorkspaceId = prefs.activeWorkspaceId
            val loaded = workspaceManager.loadWorkspaceState(activeWorkspaceId)
            _layoutMode.value = loaded.layoutMode
            _splitRatio.value = loaded.splitRatio
            _activePage.value = loaded.activePage
            // FoldDesk starts on a clean desktop, like Windows. The last session's windows come back only when
            // "Reopen my windows when FoldDesk starts" is on (Settings). No sample apps are opened.
            if (loaded.windows.isNotEmpty() && prefs.reopenWindowsAtStart) {
                val (w, h) = _deskSizeDp.value
                val clamped = windowEngine.clampToBounds(loaded.windows, w, h)
                updateWindowsWithLifecycle(clamped)
            } else {
                updateWindowsWithLifecycle(emptyList())
                if (loaded.windows.isNotEmpty()) persistCurrentWorkspace()
            }
            // Earlier versions added a new "Welcome.md" / "Quick Note" every time the editor opened; tidy them up.
            launch(kotlinx.coroutines.Dispatchers.IO) { removeDuplicateSamples() }
            _installedApps.value = runCatching { appLauncherRepository.loadInstalledApps() }.getOrDefault(emptyList())
            refreshWorkspaceSnapshots()
        }
    }

    /** Keeps one copy of the sample "Welcome.md" document and "Quick Note", deleting the identical extras. */
    private suspend fun removeDuplicateSamples() = runCatching {
        val docs = database.editorDocumentDao().observeAll().first()
            .filter {
                it.title == "Welcome.md" && it.linkedUri == null && it.content.substringAfter("\n\n") == "Write plain text or " +
                    "**Markdown** here. Saves use atomic optimistic locking so concurrent windows never silently overwrite each other." &&
                    it.content.startsWith("# FoldDesk OS ") // old samples said "v1.2 Editor", new ones just "Editor"
            }
            .sortedBy { it.updatedAt }
        docs.drop(1).forEach { database.editorDocumentDao().delete(it) }
        val notes = database.noteDao().observeAll().first()
            .filter { it.title == "Quick Note" && it.content == "Welcome to FoldDesk OS Notes. Everything is stored locally on your device." }
            .sortedBy { it.id }
        notes.drop(1).forEach { database.noteDao().delete(it) }
    }

    fun setReopenWindowsAtStart(enabled: Boolean) = viewModelScope.launch { preferencesStore.setReopenWindowsAtStart(enabled) }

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
            val hinge = deskHinge()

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
                    deskFit.fit(current, w, h, windowEngine::clampToBounds)
                }
                else -> {
                    windowEngine.arrangeLayout(current, _layoutMode.value, w, h, hinge, _splitRatio.value)
                }
            }
            updateWindowsWithLifecycle(next)
            persistCurrentWorkspace()
        }
    }

    /**
     * The fold/hinge reported by Jetpack WindowManager is in whole-window coordinates, but windows are laid
     * out inside the desktop canvas, which starts below the top bar (and status bar). Translate the hinge
     * into canvas coordinates so a horizontal (tabletop) fold splits the desktop at the real crease.
     */
    private fun deskHinge(): HingeGeometryDp? {
        val h = _displayState.value.hingeGeometryDp ?: return null
        val (ox, oy) = deskOriginDp
        if (ox == 0f && oy == 0f) return h
        return h.copy(left = h.left - ox, right = h.right - ox, top = h.top - oy, bottom = h.bottom - oy)
    }

    fun updateDeskOriginDp(xDp: Float, yDp: Float) {
        val (px, py) = deskOriginDp
        if (kotlin.math.abs(px - xDp) < 1f && kotlin.math.abs(py - yDp) < 1f) return
        deskOriginDp = Pair(xDp, yDp)
        val hingeGeometry = _displayState.value.hingeGeometryDp ?: return
        if (!hingeGeometry.isSeparating || _layoutMode.value == WindowLayoutMode.FREEFORM) return
        val (w, h) = _deskSizeDp.value
        val arranged = windowEngine.arrangeLayout(_windows.value, _layoutMode.value, w, h, deskHinge(), _splitRatio.value)
        updateWindowsWithLifecycle(arranged)
    }

    fun updateDeskAreaDp(widthDp: Float, heightDp: Float) {
        if (widthDp <= 0f || heightDp <= 0f) return
        val prev = _deskSizeDp.value
        if (kotlin.math.abs(prev.first - widthDp) > 4f || kotlin.math.abs(prev.second - heightDp) > 4f) {
            _deskSizeDp.value = Pair(widthDp, heightDp)
            val hinge = deskHinge()
            val next = if (_layoutMode.value == WindowLayoutMode.FREEFORM) {
                // Keyboard / split screen: fit windows in, and give them their size back when the room returns.
                deskFit.fit(_windows.value, widthDp, heightDp, windowEngine::clampToBounds)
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
        // Calculator opens the phone's own calculator (Samsung, or Google's) as a pop-up. FoldDesk's built-in
        // one is used only on phones without a calculator app.
        if (appType == InternalAppType.CALCULATOR) {
            phoneCalculatorPackage()?.let { launchApp(AppRef.Android(it), popup = true); return }
        }
        explainPopupsStayOnTopOnce()
        val (w, h) = _deskSizeDp.value
        // Opening a window never resizes or moves the windows already open, as on Windows. If this desktop was
        // tiled (Side by side / Grid), it becomes free-form: the tiled windows keep their size and place, and the
        // new one opens on top. Choosing a layout again tiles everything once more.
        val wasTiled = _layoutMode.value != WindowLayoutMode.FREEFORM
        val base = leaveTiledModeForManualEdit()
        val createdList = windowEngine.createWindow(
            existing = base,
            appType = appType,
            deskWidthDp = w,
            deskHeightDp = h,
            customTitle = customTitle,
            payload = payload,
            activePage = if (wasTiled) 0 else _activePage.value
        )
        // Reopen at the size and place this app had when it was last closed.
        val arranged = createdList.lastOrNull()?.let { created ->
            val key = com.folddesk.os.windowmanager.WindowSizeMemory.keyFor(appType, payload.customAppName ?: customTitle)
            createdList.dropLast(1) + sizeMemory.applyTo(created, key, base, w, h, windowEngine::clampToBounds)
        } ?: createdList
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
        // Payload changes arrive in bursts (every keystroke in a search box, every browser page load).
        // Coalesce them instead of rewriting the whole workspace in the database each time.
        payloadPersistJob?.cancel()
        payloadPersistJob = viewModelScope.launch {
            kotlinx.coroutines.delay(400)
            persistCurrentWorkspaceSuspend()
        }
    }

    private var payloadPersistJob: kotlinx.coroutines.Job? = null

    /**
     * B02 Fix: Focus/restore recomputes tiled layout if the window was minimized so it never overlaps!
     */
    fun focusWindow(id: String) {
        val current = _windows.value
        val target = current.find { it.id == id } ?: return
        val alreadyFront = !target.isMinimized &&
            target.pageIndex == _activePage.value &&
            current.filter { it.pageIndex == target.pageIndex && !it.isMinimized }.maxOfOrNull { it.zIndex } == target.zIndex
        // Every tap inside a window calls focus; skip the re-layout and database write when nothing changes.
        if (alreadyFront) return
        val (w, h) = _deskSizeDp.value
        val next = windowEngine.focusWindowWithLayout(
            windows = _windows.value,
            id = id,
            mode = _layoutMode.value,
            deskWidthDp = w,
            deskHeightDp = h,
            hinge = deskHinge(),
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
            hinge = deskHinge(),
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
        _altTab.value = null
        // Remember this app's window size and place, so it reopens the same way (free-form desktops only:
        // a tile's size comes from the layout, not from the person).
        _windows.value.find { it.id == id }?.let { win ->
            if (_layoutMode.value == WindowLayoutMode.FREEFORM) {
                sizeMemory.remember(com.folddesk.os.windowmanager.WindowSizeMemory.keyFor(win.appType, win.payload.customAppName ?: win.title), win)
                saveSizeMemory()
            }
        }
        val (w, h) = _deskSizeDp.value
        val next = windowEngine.closeWindowWithLayout(
            windows = _windows.value,
            id = id,
            mode = _layoutMode.value,
            deskWidthDp = w,
            deskHeightDp = h,
            hinge = deskHinge(),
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
                runCatching { database.noteDao().upsert(note) }.logFailure("FoldDeskViewModel:540")
            }
        }
    }

    // ---------- Snap layouts, Snap Assist, Win+arrow keys, Alt+Tab ----------

    private val _snapAssist = MutableStateFlow<com.folddesk.os.windowmanager.SnapAssistState?>(null)
    /** Snap Assist offering windows for the empty zones of the layout just used (null when not showing). */
    val snapAssist: StateFlow<com.folddesk.os.windowmanager.SnapAssistState?> = _snapAssist.asStateFlow()

    private fun hingeRegions(w: Float, h: Float) = deskHinge()?.takeIf { it.isVertical && it.isSeparating }
        ?.let { windowEngine.computeRegions(w, h, it) }?.takeIf { it.size == 2 } ?: emptyList()

    /** Rectangle of [zone] in [layout] on the current desktop (used for the Snap Assist outlines too). */
    fun snapZoneRect(layout: com.folddesk.os.windowmanager.SnapLayout, zone: Int): WindowRectDp {
        val (w, h) = _deskSizeDp.value
        return com.folddesk.os.windowmanager.SnapLayouts.zoneRect(layout, zone, w, h, hingeRegions(w, h))
    }

    /** Snap layouts: puts window [id] into [zone] of [layout], then offers the other windows for the rest. */
    fun snapWindowToZone(id: String, layout: com.folddesk.os.windowmanager.SnapLayout, zone: Int) {
        if (_windows.value.none { it.id == id }) return
        val base = leaveTiledModeForManualEdit()
        val next = com.folddesk.os.windowmanager.SnapLayouts.snap(base, id, snapZoneRect(layout, zone))
        updateWindowsWithLifecycle(next, targetPage = 0)
        persistCurrentWorkspace()
        val remaining = layout.zones.indices.filter { it != zone }
        val others = com.folddesk.os.windowmanager.SnapLayouts.assistCandidates(next, setOf(id))
        _snapAssist.value = if (remaining.isNotEmpty() && others.isNotEmpty())
            com.folddesk.os.windowmanager.SnapAssistState(layout, remaining, setOf(id)) else null
    }

    /** Snap Assist: the user picked [id] for the next empty zone. */
    fun snapAssistPick(id: String) {
        val st = _snapAssist.value ?: return
        val zone = st.zones.firstOrNull() ?: run { _snapAssist.value = null; return }
        val next = com.folddesk.os.windowmanager.SnapLayouts.snap(_windows.value, id, snapZoneRect(st.layout, zone))
        updateWindowsWithLifecycle(next, targetPage = 0)
        persistCurrentWorkspace()
        val placed = st.placed + id
        val left = st.zones.drop(1)
        val others = com.folddesk.os.windowmanager.SnapLayouts.assistCandidates(next, placed)
        _snapAssist.value = if (left.isNotEmpty() && others.isNotEmpty()) st.copy(zones = left, placed = placed) else null
    }

    fun dismissSnapAssist() { _snapAssist.value = null }

    /** Win+Left / Win+Right / Win+Up / Win+Down on the active window, as on Windows. */
    fun snapActiveWithKey(direction: Int) {
        val id = activeWindowId() ?: return
        val win = _windows.value.find { it.id == id } ?: return
        _snapAssist.value = null
        when (direction) {
            0 -> snapWindowToZone(id, com.folddesk.os.windowmanager.SnapLayout.HALVES, 0)
            1 -> snapWindowToZone(id, com.folddesk.os.windowmanager.SnapLayout.HALVES, 1)
            2 -> if (!win.isMaximized) toggleMaximizeWindow(id)
            else -> if (win.isMaximized) toggleMaximizeWindow(id) else minimizeWindow(id)
        }
    }

    private val _altTab = MutableStateFlow<Pair<List<String>, Int>?>(null)
    /** Alt+Tab switcher: window ids in most-recently-used order and the highlighted index (null when closed). */
    val altTab: StateFlow<Pair<List<String>, Int>?> = _altTab.asStateFlow()

    /** Alt+Tab (forward) / Alt+Shift+Tab (back): opens the switcher or moves the highlight. */
    fun altTabStep(backwards: Boolean) {
        val cur = _altTab.value
        if (cur == null) {
            val order = com.folddesk.os.windowmanager.SnapLayouts.altTabOrder(_windows.value).map { it.id }
            if (order.isEmpty()) return
            _altTab.value = order to (if (order.size == 1) 0 else if (backwards) order.lastIndex else 1)
        } else {
            val n = cur.first.size
            _altTab.value = cur.first to ((cur.second + (if (backwards) -1 else 1) + n) % n)
        }
    }

    fun altTabHighlight(index: Int) { _altTab.value?.let { _altTab.value = it.first to index.coerceIn(0, it.first.lastIndex) } }

    /** Alt released (or a card tapped): switch to the highlighted window. */
    fun altTabCommit() {
        val cur = _altTab.value ?: return
        _altTab.value = null
        cur.first.getOrNull(cur.second)?.let { id -> if (_windows.value.any { it.id == id }) focusWindow(id) }
    }

    fun altTabCancel() { _altTab.value = null }

    fun cycleWindows() {
        val cycled = windowEngine.cycleActiveWindow(_windows.value, _activePage.value)
        updateWindowsWithLifecycle(cycled)
    }

    /**
     * Dragging or resizing a tiled window switches the desktop to free-form. Free-form has no pages, so bring
     * every window onto one page; otherwise windows tiled onto page 2+ would silently vanish mid-drag.
     */
    private fun leaveTiledModeForManualEdit(): List<DesktopWindow> {
        if (_layoutMode.value == WindowLayoutMode.FREEFORM) return _windows.value
        _layoutMode.value = WindowLayoutMode.FREEFORM
        return _windows.value.map { if (it.pageIndex != 0) it.copy(pageIndex = 0) else it }
    }

    /** Title-bar drag started: a maximized window restores to its normal size under the pointer. */
    fun beginMoveWindow(id: String, grabXDp: Float, grabYDp: Float) {
        val win = _windows.value.find { it.id == id } ?: return
        if (!win.isMaximized) return
        val (w, h) = _deskSizeDp.value
        val base = leaveTiledModeForManualEdit()
        updateWindowsWithLifecycle(windowEngine.restoreForDrag(base, id, grabXDp, grabYDp, w, h), targetPage = 0)
    }

    /**
     * Win+D: minimize every window on this desktop page; pressing it again (with nothing reopened in between)
     * brings them back in the same stacking order, as on Windows.
     */
    fun toggleShowDesktop() {
        val page = _activePage.value
        val visible = _windows.value.filter { !it.isMinimized && it.pageIndex == page }
        val saved = shownDesktopFrom
        if (visible.isEmpty() && saved != null) {
            shownDesktopFrom = null
            saved.forEach { id -> if (_windows.value.any { it.id == id && it.isMinimized }) focusWindow(id) }
        } else if (visible.isNotEmpty()) {
            shownDesktopFrom = visible.sortedBy { it.zIndex }.map { it.id }
            visible.forEach { minimizeWindow(it.id) }
        }
    }
    private var shownDesktopFrom: List<String>? = null

    fun moveWindow(id: String, dxDp: Float, dyDp: Float) {
        val (w, h) = _deskSizeDp.value
        val base = leaveTiledModeForManualEdit()
        val moved = windowEngine.moveWindow(base, id, dxDp, dyDp, w, h)
        val target = moved.find { it.id == id }
        _snapPreview.value = target?.let {
            windowEngine.computeSnapPreview(it, w, h, deskHinge())
        }
        updateWindowsWithLifecycle(moved, targetPage = 0)
    }

    fun finishMoveWindow(id: String) {
        val (w, h) = _deskSizeDp.value
        _snapPreview.value = null
        val snapped = windowEngine.applyEdgeSnap(_windows.value, id, w, h, deskHinge())
        updateWindowsWithLifecycle(snapped, targetPage = 0)
        persistCurrentWorkspace()
    }

    /** Resize from any edge or corner ([edges]); dx/dy are how far the pointer moved, in dp. */
    fun resizeWindow(id: String, edges: com.folddesk.os.windowmanager.ResizeEdges, dxDp: Float, dyDp: Float) {
        val (w, h) = _deskSizeDp.value
        val base = leaveTiledModeForManualEdit()
        val resized = windowEngine.resizeWindowEdges(base, id, edges, dxDp, dyDp, w, h)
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
            deskHinge(),
            clamped
        )
        updateWindowsWithLifecycle(arranged)
    }

    fun finishSplitRatioAdjust() {
        persistCurrentWorkspace()
    }

    fun arrangeLayout(mode: WindowLayoutMode) {
        val (w, h) = _deskSizeDp.value
        val hinge = deskHinge()
        _layoutMode.value = mode
        val arranged = windowEngine.arrangeLayout(_windows.value, mode, w, h, hinge, _splitRatio.value)
        updateWindowsWithLifecycle(arranged)
        persistCurrentWorkspace()
    }

    /** Arranges and says what happened, so a tap with no windows open is not silent. */
    fun arrangeLayoutWithFeedback(mode: WindowLayoutMode, description: String) {
        val visible = _windows.value.count { !it.isMinimized }
        arrangeLayout(mode)
        val tiledPopups = if (mode != WindowLayoutMode.FREEFORM && _popupApps.value.isNotEmpty()) tilePopupApps(mode) else 0
        toast(
            when {
                visible == 0 && tiledPopups == 0 ->
                    "Nothing to arrange yet. Open FoldDesk windows, or open apps from FoldDesk's Start or taskbar, then tap this."
                tiledPopups > 0 ->
                    "Arranged ${if (visible > 0) "$visible window(s) and " else ""}$tiledPopups pop-up app(s) $description. " +
                        "If a pop-up didn't move, One UI kept it in place: Android doesn't let other apps move open pop-ups."
                else -> "Arranged $visible window(s) $description."
            }
        )
    }

    fun toast(message: String) {
        com.folddesk.os.support.BugReporter.note(message)
        android.widget.Toast.makeText(getApplication(), message, if (message.length > 90) android.widget.Toast.LENGTH_LONG else android.widget.Toast.LENGTH_SHORT).show()
    }

    fun setActivePage(page: Int) {
        updateWindowsWithLifecycle(_windows.value, targetPage = page)
        persistCurrentWorkspace()
    }

    fun nextPage() = setActivePage(_activePage.value + 1)
    fun previousPage() = setActivePage(_activePage.value - 1)

    fun activeWindowId(): String? = windowEngine.activeWindowId(_windows.value, _activePage.value)

    fun switchWorkspace(workspaceId: String) {
        if (isSwitchingWorkspace) return
        viewModelScope.launch {
            persistCurrentWorkspaceSuspend()
            isSwitchingWorkspace = true
            try {
                // Load first, then swap id + windows together with no suspension point in between, so a save
                // triggered mid-switch can never write the old workspace's windows under the new id.
                val loaded = workspaceManager.loadWorkspaceState(workspaceId)
                val (w, h) = _deskSizeDp.value
                activeWorkspaceId = workspaceId
                _layoutMode.value = loaded.layoutMode
                _splitRatio.value = loaded.splitRatio
                val clamped = windowEngine.clampToBounds(loaded.windows, w, h)
                updateWindowsWithLifecycle(clamped, targetPage = loaded.activePage)

                preferencesStore.setActiveWorkspaceId(workspaceId)
                preferencesStore.setUiScale(loaded.uiScale)
                preferencesStore.setWallpaperPreset(loaded.wallpaperPreset)
                // Always apply (including null) so one workspace's photo wallpaper doesn't leak into another.
                preferencesStore.setCustomWallpaperUri(loaded.customWallpaperUri)
                preferencesStore.setPinnedTaskbarAppsCsv(loaded.pinnedApps.joinToString(",") { it.name })
            } finally {
                isSwitchingWorkspace = false
            }
            refreshWorkspaceSnapshots()
            pushNotification("Switched workspace profile (layout: ${_layoutMode.value.name}).")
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

    // ---------- Desktop icons, favourites, pop-up launching, default apps, multiple desktops ----------

    fun desktopItems(workspace: WorkspaceEntity?): List<AppRef> = workspaceManager.parseDesktopItems(workspace)

    private fun currentDesktopItems(): List<AppRef> =
        desktopItems(workspaces.value.find { it.id == activeWorkspaceId })

    fun addToDesktop(ref: AppRef) {
        val current = currentDesktopItems()
        if (current.any { it.key == ref.key }) {
            pushNotification("${labelFor(ref)} is already on this desktop.")
            return
        }
        viewModelScope.launch {
            workspaceManager.setDesktopItems(activeWorkspaceId, current + ref)
            pushNotification("Added ${labelFor(ref)} to the desktop.")
        }
    }

    fun removeFromDesktop(ref: AppRef) {
        viewModelScope.launch {
            workspaceManager.setDesktopItems(activeWorkspaceId, currentDesktopItems().filterNot { it.key == ref.key })
        }
    }

    fun favoriteRefs(csv: String): List<AppRef> = AppRef.parseCsv(csv)

    fun toggleFavorite(ref: AppRef) {
        val current = favoriteRefs(preferences.value.favoriteAppsCsv)
        val next = if (current.any { it.key == ref.key }) current.filterNot { it.key == ref.key } else current + ref
        viewModelScope.launch {
            preferencesStore.setFavoriteAppsCsv(AppRef.toCsv(next))
        }
    }

    fun labelFor(ref: AppRef): String = when (ref) {
        is AppRef.Tool -> ref.type.defaultTitle
        is AppRef.Android -> _installedApps.value.find { it.packageName == ref.packageName }?.label
            ?: integrationManager.appLabel(ref.packageName)
    }

    /**
     * Opens any app. Built-in tools open as a floating FoldDesk window on the current desktop; Android apps
     * open in Samsung pop-up view (or full screen when [popup] is false or pop-ups are switched off).
     */
    private fun phoneCalculatorPackage(): String? {
        val pm = getApplication<android.app.Application>().packageManager
        return listOf("com.sec.android.app.popupcalculator", "com.google.android.calculator", "com.android.calculator2")
            .firstOrNull { runCatching { pm.getLaunchIntentForPackage(it) != null }.getOrDefault(false) }
    }

    /**
     * Taskbar tap (and Win+number), Windows 11 style. A built-in app that already has windows is not opened again:
     * - if one of its windows is the active one, all its visible windows on this desktop page are minimized;
     * - otherwise its most recent window comes forward (restored if it was minimized).
     * Only when it has no window yet does it open one. "New window" in the icon's menu always opens another.
     */
    fun taskbarActivate(ref: AppRef) {
        val tool = ref as? AppRef.Tool ?: return launchApp(ref, popup = true)
        val all = _windows.value
        val mine = all.filter { it.appType == tool.type }
        if (mine.isEmpty()) return launchApp(ref, popup = true)
        val page = _activePage.value
        val active = all.find { it.id == activeWindowId() }
        if (active != null && active.appType == tool.type && !active.isMinimized && active.pageIndex == page) {
            mine.filter { !it.isMinimized && it.pageIndex == page }.forEach { minimizeWindow(it.id) }
            return
        }
        val target = mine.filter { it.pageIndex == page && !it.isMinimized }.maxByOrNull { it.zIndex }
            ?: mine.filter { it.pageIndex == page }.maxByOrNull { it.zIndex }
            ?: mine.maxByOrNull { it.zIndex }
            ?: return
        focusWindow(target.id)
    }

    fun launchApp(ref: AppRef, popup: Boolean = preferences.value.androidAppsAsPopup) {
        when (ref) {
            is AppRef.Tool -> if (ref.type == InternalAppType.FILE_MANAGER) openFolderApp() else openWindow(ref.type)
            is AppRef.Android -> {
                if (popup && ref.packageName in _popupApps.value) {
                    // Already opened from FoldDesk: bring that pop-up forward instead of opening a second copy.
                    focusPopupApp(ref.packageName)
                    return
                }
                val mode = if (popup) ExternalLaunchMode.FREEFORM_POPUP_ATTEMPT else ExternalLaunchMode.STANDARD
                val result = integrationManager.launchInstalledApp(ref.packageName, mode)
                if (popup && result.launched) trackPopupApp(ref.packageName)
                pushNotification(result.message)
            }
        }
    }

    // Android apps FoldDesk opened as pop-ups. Android doesn't tell other apps which windows are open, so this
    // is FoldDesk's own record; the user can remove an entry that was closed elsewhere.
    private val _popupApps = MutableStateFlow<List<String>>(emptyList())
    val popupApps: StateFlow<List<String>> = _popupApps.asStateFlow()

    private fun trackPopupApp(pkg: String) = _popupApps.update { (it - pkg) + pkg }

    fun forgetPopupApp(pkg: String) = _popupApps.update { it - pkg }

    /** The shell reports where its desktop area is on screen (px), so pop-ups open inside it, not over the taskbar. */
    fun setDeskScreenArea(left: Int, top: Int, right: Int, bottom: Int) {
        if (right > left && bottom > top) integrationManager.deskArea = com.folddesk.os.androidintegration.PxBox(left, top, right, bottom)
    }

    /**
     * "Fill desktop": asks Android to show the app's pop-up over the whole desktop area, keeping the taskbar visible
     * (unlike One UI's own full-screen button, which takes the app out of FoldDesk).
     */
    fun showAndroidAppFillingDesktop(pkg: String) = showAndroidAppAt(pkg, integrationManager.fillDesktopBounds(), "fill the desktop")

    /**
     * Taskbar-style window presets for an Android app: left half, right half (both follow a half-open fold's hinge)
     * or a phone-sized portrait window. Like "Fill desktop", Android applies the size when it creates the window.
     */
    fun showAndroidAppPreset(pkg: String, preset: com.folddesk.os.androidintegration.PopupPreset) {
        val d = getApplication<Application>().resources.displayMetrics.density
        val hinge = _displayState.value.hingeGeometryDp
        integrationManager.hingeScreenX = if (hinge != null && hinge.isVertical && hinge.isSeparating) {
            // Hinge is in window dp; the window's screen offset is where the desk is on screen minus its offset in the window.
            val windowLeftPx = (integrationManager.deskArea?.left ?: 0) - (deskOriginDp.first * d).toInt()
            (windowLeftPx + (hinge.left * d).toInt())..(windowLeftPx + (hinge.right * d).toInt())
        } else null
        showAndroidAppAt(pkg, integrationManager.presetBounds(preset), preset.verb)
    }

    /** "Default size": asks Android for FoldDesk's normal pop-up size again, centred on the desktop. */
    fun showAndroidAppDefaultSize(pkg: String) = showAndroidAppAt(pkg, integrationManager.defaultPopupBounds(), "use the default size")

    private fun showAndroidAppAt(pkg: String, bounds: android.graphics.Rect, what: String) {
        val r = integrationManager.showAppInPopup(pkg, bounds)
        if (r.launched) {
            trackPopupApp(pkg)
            // Android applies a size reliably only when it creates the window; an open pop-up may stay as it is.
            pushNotification("Asked Android to $what for ${integrationManager.appLabel(pkg)}. If its window didn't change, " +
                "close it with the ✕ on its own title bar and open it again from the taskbar.")
        } else { forgetPopupApp(pkg); pushNotification(r.message) }
    }

    /**
     * Android always draws pop-up view windows (Spotify, Calculator…) above full-screen apps, FoldDesk included,
     * and apps can't change that. The first time a FoldDesk window opens while FoldDesk has opened pop-ups, say
     * so once, with what to do, so it doesn't look like a FoldDesk bug.
     */
    fun explainPopupsStayOnTopOnce() {
        if (_popupApps.value.isEmpty()) return
        val prefs = getApplication<Application>().getSharedPreferences("tips", android.content.Context.MODE_PRIVATE)
        if (prefs.getBoolean("popups_on_top_v2", false)) return
        prefs.edit().putBoolean("popups_on_top_v2", true).apply()
        pushNotification("Android keeps pop-up apps (like Spotify or Calculator) above FoldDesk's own windows, and apps " +
            "can't change that. To see a FoldDesk window behind one, tap – on the pop-up's title bar: it shrinks to a " +
            "small icon you can tap to bring it back. To show Start and taskbar menus above pop-ups, turn on " +
            "Settings › Taskbar › Show Start and taskbar menus above pop-up apps.")
    }

    fun focusPopupApp(pkg: String) {
        val r = integrationManager.showAppInPopup(pkg)
        if (r.launched) trackPopupApp(pkg) else { forgetPopupApp(pkg); pushNotification(r.message) }
    }

    /** Asks Android to place the most recent pop-up apps side by side, in a grid, or cascaded. */
    private fun tilePopupApps(mode: WindowLayoutMode): Int {
        val key = when (mode) {
            WindowLayoutMode.SIDE_BY_SIDE -> "side"
            WindowLayoutMode.FOUR_GRID -> "grid"
            else -> "cascade"
        }
        val max = when (key) { "side" -> 2; "grid" -> 4; else -> 6 }
        val apps = _popupApps.value.takeLast(max)
        val rects = integrationManager.tileBounds(apps.size, key)
        apps.zip(rects).forEach { (pkg, rect) -> integrationManager.showAppInPopup(pkg, rect) }
        return apps.size
    }

    fun setAndroidAppsAsPopup(enabled: Boolean) = viewModelScope.launch { preferencesStore.setAndroidAppsAsPopup(enabled) }

    fun defaultHandlers(): Map<FileCategory, String> = DefaultHandler.parseMap(preferences.value.defaultHandlersRaw)

    fun setDefaultHandler(category: FileCategory, handler: String) {
        val next = defaultHandlers().toMutableMap().apply {
            if (handler == DefaultHandler.defaultFor(category)) remove(category) else put(category, handler)
        }
        viewModelScope.launch { preferencesStore.setDefaultHandlersRaw(DefaultHandler.encodeMap(next)) }
    }

    /** Opens a file with the app the user chose for its type in Settings > Default apps. */
    fun openFileWithDefault(uri: Uri, name: String, mimeType: String, preferEditor: Boolean = false) {
        val category = FileCategory.forFile(name, mimeType)
        val handler = defaultHandlers()[category] ?: DefaultHandler.defaultFor(category)
        when {
            handler == DefaultHandler.ASK -> pushNotification(integrationManager.openUriExternally(uri, mimeType).message)
            handler == DefaultHandler.SYSTEM -> {
                // Phone's own app (Gallery, Photos, video player…) as a pop-up window, without leaving FoldDesk.
                val res = integrationManager.openWithPhoneApp(uri, mimeType, popup = preferences.value.androidAppsAsPopup)
                if (res.launched) toast(res.message)
                else if (category == FileCategory.OTHER) pushNotification(res.message)
                else { toast(res.message); openBuiltIn(uri, name, mimeType, preferEditor) }
            }
            handler.startsWith("pkg:") -> {
                val res = integrationManager.openUriInApp(
                    uri, mimeType, handler.removePrefix("pkg:"), popup = preferences.value.androidAppsAsPopup
                )
                pushNotification(res.message)
                if (!res.launched) openBuiltIn(uri, name, mimeType, preferEditor)
            }
            else -> openBuiltIn(uri, name, mimeType, preferEditor)
        }
    }

    private fun openBuiltIn(uri: Uri, name: String, mimeType: String, preferEditor: Boolean) {
        if (preferEditor) openFileInEditor(uri, name) else openFileInViewer(uri, name, mimeType)
    }

    /** Folder handler: built-in File Manager window, or the chosen Android file app. */
    // Taskbar weather (Windows 11 styles). Refreshed every 30 minutes while FoldDesk is open.
    private val _weather = MutableStateFlow<com.folddesk.os.weather.WeatherInfo?>(null)
    val weather: StateFlow<com.folddesk.os.weather.WeatherInfo?> = _weather.asStateFlow()
    private var weatherJob: kotlinx.coroutines.Job? = null

    fun startWeatherUpdates(city: String) {
        weatherJob?.cancel()
        if (city.isBlank()) { _weather.value = null; return }
        weatherJob = viewModelScope.launch {
            while (true) {
                com.folddesk.os.weather.WeatherRepository.fetch(city).onSuccess { _weather.value = it }
                kotlinx.coroutines.delay(30 * 60 * 1000L)
            }
        }
    }

    fun setWeatherCity(city: String) = viewModelScope.launch {
        val r = com.folddesk.os.weather.WeatherRepository.fetch(city)
        r.onSuccess {
            preferencesStore.setWeatherCity(city)
            _weather.value = it
            startWeatherUpdates(city)
        }.onFailure { toast("Couldn't find weather for \"$city\". Check the spelling or the internet connection.") }
    }

    /** Recycle Bin: FoldDesk deletes permanently (Android has no shared bin), so open the phone's Files app, which has a Trash. */
    /** Google Drive for File Explorer (accounts are loaded from FoldDesk's private storage). */
    val driveClient = com.folddesk.os.gdrive.GoogleDriveClient(getApplication<android.app.Application>().also {
        com.folddesk.os.gdrive.DriveAccounts.load(it)
    })

    fun disconnectGoogleDrive(email: String) {
        driveClient.forget(email)
        com.folddesk.os.gdrive.DriveAccounts.remove(getApplication(), email)
        com.folddesk.os.files.OfflineCloudStore.get(getApplication()).removeAccount(email)
        pushNotification("Disconnected Google Drive $email from File Explorer. Its offline copies were removed from this phone.")
    }

    /** OneDrive for File Explorer through Microsoft sign-in (accounts are loaded from FoldDesk's private storage). */
    val oneDriveClient = com.folddesk.os.onedrive.OneDriveClient(getApplication<android.app.Application>().also {
        com.folddesk.os.onedrive.OneDriveAccounts.load(it)
        // v1.20.1: move any token an older version stored unencrypted into encrypted storage (or delete it).
        runCatching { com.folddesk.os.onedrive.OneDriveSecureStore.migrateLegacy(it) }.logFailure("FoldDeskViewModel:1080")
    })

    fun disconnectOneDrive(email: String) {
        com.folddesk.os.onedrive.OneDriveAuth.signOut(getApplication(), email)
        com.folddesk.os.files.OfflineCloudStore.get(getApplication()).removeAccount(email)
        pushNotification("Removed OneDrive $email from File Explorer. Its offline copies were removed from this phone.")
    }

    /** Called when Microsoft's sign-in page returns to FoldDesk. */
    fun completeOneDriveSignIn(redirect: android.net.Uri) {
        viewModelScope.launch {
            com.folddesk.os.onedrive.OneDriveAuth.complete(getApplication(), redirect)
                .onSuccess { pushNotification("OneDrive connected: $it. It's under Cloud storage in File Explorer.") }
                .onFailure { pushNotification("OneDrive sign-in didn't finish: ${it.message}") }
        }
    }

    /** Desktop Recycle Bin: FoldDesk's own Recycle bin in File Explorer (restore / empty). */
    fun openRecycleBin() {
        openWindow(InternalAppType.FILE_MANAGER, customTitle = "Recycle Bin",
            payload = WindowPayload(leftRootUri = com.folddesk.os.files.ExplorerPolicy.RECYCLE))
    }

    /** Stops access to an allowed folder / cloud account. */
    fun releaseLocation(uri: String) {
        val app = getApplication<android.app.Application>()
        runCatching {
            app.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(uri),
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.logFailure("FoldDeskViewModel:1107")
        if (preferences.value.safTreeUri == uri) setSafTreeUri(null)
        bumpStorageLocations()
    }

    /** The phone's gallery (Samsung Gallery / Google Photos) as a pop-up window. */
    fun openGallery() {
        val sel = android.content.Intent.makeMainSelectorActivity(android.content.Intent.ACTION_MAIN, android.content.Intent.CATEGORY_APP_GALLERY)
        if (integrationManager.startInPopup(sel)) return
        val pm = getApplication<android.app.Application>().packageManager
        val pkg = listOf("com.sec.android.gallery3d", "com.google.android.apps.photos").firstOrNull { pm.getLaunchIntentForPackage(it) != null }
        if (pkg != null) launchApp(AppRef.Android(pkg), popup = true) else toast("No gallery app found.")
    }

    /** The Files app's own Trash, for files deleted outside FoldDesk. */
    fun openPhoneTrash() {
        val pm = getApplication<android.app.Application>().packageManager
        val pkg = listOf("com.sec.android.app.myfiles", "com.google.android.apps.nbu.files")
            .firstOrNull { pm.getLaunchIntentForPackage(it) != null }
        if (pkg == null) {
            toast("No Files app with a Trash was found on this phone.")
        } else {
            integrationManager.launchInstalledApp(pkg, ExternalLaunchMode.FREEFORM_POPUP_ATTEMPT)
            toast("In ${integrationManager.appLabel(pkg)}, tap ☰ then Recycle bin / Trash.")
        }
    }

    /** Samsung Gallery (or Google Photos) keeps deleted photos in its own Trash, which only it can open. */
    fun openGalleryTrash() {
        val pm = getApplication<android.app.Application>().packageManager
        val pkg = listOf("com.sec.android.gallery3d", "com.google.android.apps.photos")
            .firstOrNull { pm.getLaunchIntentForPackage(it) != null }
        if (pkg == null) {
            toast("No Gallery app with a Trash was found on this phone.")
        } else {
            integrationManager.launchInstalledApp(pkg, ExternalLaunchMode.FREEFORM_POPUP_ATTEMPT)
            toast("In ${integrationManager.appLabel(pkg)}, tap ☰ (Menu) then Recycle bin / Trash.")
        }
    }

    fun openWebSearch(query: String) {
        val url = "https://www.google.com/search?q=" + android.net.Uri.encode(query)
        pushNotification(integrationManager.openUrlInCustomTab(url).message)
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = getApplication<android.app.Application>().getSystemService(android.content.ClipboardManager::class.java)
        cm?.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
        toast("Copied $text")
    }

    fun openFolderApp() {
        val handler = defaultHandlers()[FileCategory.FOLDER] ?: DefaultHandler.BUILT_IN
        if (handler.startsWith("pkg:")) launchApp(AppRef.Android(handler.removePrefix("pkg:")))
        else openWindow(InternalAppType.FILE_MANAGER)
    }

    /** Desktop "This PC" icon: File Explorer opened on This PC (drives and folders), unless another app handles folders. */
    fun openThisPc() {
        val handler = defaultHandlers()[FileCategory.FOLDER] ?: DefaultHandler.BUILT_IN
        if (handler.startsWith("pkg:")) launchApp(AppRef.Android(handler.removePrefix("pkg:")))
        else openWindow(InternalAppType.FILE_MANAGER, customTitle = "This PC",
            payload = WindowPayload(leftRootUri = com.folddesk.os.files.ExplorerPolicy.THIS_PC))
    }

    /** Multiple desktops: each desktop is a workspace with its own windows, icons and layout. */
    fun createDesktop() {
        val n = workspaces.value.count { !it.isBuiltIn } + 1
        createWorkspace("Desktop $n", "Extra desktop")
    }

    fun switchDesktopBy(step: Int) {
        val list = workspaces.value
        if (list.size < 2) return
        val idx = list.indexOfFirst { it.id == activeWorkspaceId }.coerceAtLeast(0)
        val next = list[((idx + step) % list.size + list.size) % list.size]
        switchWorkspace(next.id)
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
        // A photo wallpaper is drawn on top of the gradient, so picking a preset must remove it to have any effect.
        preferencesStore.setCustomWallpaperUri(null)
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
        com.folddesk.os.support.BugReporter.note(message)
        val now = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
        _notifications.update { list ->
            (listOf(StatusNotification(message = message, timestamp = now)) + list).take(25)
        }
    }

    fun clearNotifications() {
        _notifications.value = emptyList()
    }

    fun dismissNotification(id: Long) {
        _notifications.update { list -> list.filterNot { it.id == id } }
    }

    // ---------- Delete desktops ----------

    fun deleteDesktop(workspaceId: String) {
        val list = workspaces.value
        if (list.size <= 1) {
            pushNotification("You need at least one desktop.")
            return
        }
        val target = list.find { it.id == workspaceId } ?: return
        viewModelScope.launch {
            if (activeWorkspaceId == workspaceId) {
                val other = list.first { it.id != workspaceId }
                switchWorkspace(other.id)
            }
            if (target.isBuiltIn) {
                val prefs = preferencesStore.preferencesFlow.first()
                val hidden = (prefs.hiddenDesktopsCsv.split(",").filter { it.isNotBlank() } + workspaceId).distinct()
                preferencesStore.setHiddenDesktopsCsv(hidden.joinToString(","))
            } else {
                workspaceManager.deleteCustomWorkspace(workspaceId)
            }
            refreshWorkspaceSnapshots()
            pushNotification("Deleted desktop '${target.name}'.")
        }
    }

    /** Moves a desktop [delta] places left (-) or right (+) and saves the order. */
    fun moveDesktop(workspaceId: String, delta: Int) {
        val ids = workspaces.value.map { it.id }
        val next = DesktopOrder.move(ids, workspaceId, delta)
        if (next != ids) viewModelScope.launch { preferencesStore.setDesktopOrderCsv(next.joinToString(",")) }
    }

    fun renameDesktop(workspaceId: String, name: String) {
        viewModelScope.launch {
            workspaceManager.renameWorkspace(workspaceId, name)
            refreshWorkspaceSnapshots()
        }
    }

    /** Task View: drag a window onto another desktop to move it there. */
    fun moveWindowToDesktop(windowId: String, targetWorkspaceId: String) {
        if (targetWorkspaceId == activeWorkspaceId) return
        val win = _windows.value.find { it.id == windowId } ?: return
        val targetName = workspaces.value.find { it.id == targetWorkspaceId }?.name ?: "the other desktop"
        closeWindow(windowId)
        viewModelScope.launch {
            val target = workspaceManager.loadWorkspaceState(targetWorkspaceId)
            val moved = win.copy(
                pageIndex = 0,
                isMinimized = false,
                zIndex = (target.windows.maxOfOrNull { it.zIndex } ?: 0) + 1
            )
            workspaceManager.saveWorkspaceWindows(
                workspaceId = targetWorkspaceId,
                windows = target.windows.filterNot { it.id == moved.id } + moved,
                layoutMode = target.layoutMode,
                activePage = target.activePage,
                splitRatio = target.splitRatio
            )
            refreshWorkspaceSnapshots()
            toast("Moved ${win.title} to $targetName.")
        }
    }

    // ---------- Taskbar pins (tools and Android apps) ----------

    fun taskbarPins(prefs: DesktopPreferences): List<AppRef> =
        prefs.taskbarPinsCsv?.let { AppRef.parseCsv(it) }
            ?: parsePinnedApps(prefs.pinnedTaskbarAppsCsv).map { AppRef.Tool(it) }

    fun pinToTaskbar(ref: AppRef, atIndex: Int? = null) {
        val current = taskbarPins(preferences.value).filterNot { it.key == ref.key }.toMutableList()
        current.add((atIndex ?: current.size).coerceIn(0, current.size), ref)
        viewModelScope.launch {
            preferencesStore.setTaskbarPinsCsv(AppRef.toCsv(current))
            pushNotification("Pinned ${labelFor(ref)} to the taskbar.")
        }
    }

    fun unpinFromTaskbar(ref: AppRef) {
        val next = taskbarPins(preferences.value).filterNot { it.key == ref.key }
        viewModelScope.launch { preferencesStore.setTaskbarPinsCsv(AppRef.toCsv(next)) }
    }

    fun movePinned(ref: AppRef, delta: Int) {
        val list = taskbarPins(preferences.value).toMutableList()
        val i = list.indexOfFirst { it.key == ref.key }
        if (i < 0) return
        val j = (i + delta).coerceIn(0, list.size - 1)
        if (i == j) return
        list.add(j, list.removeAt(i))
        viewModelScope.launch { preferencesStore.setTaskbarPinsCsv(AppRef.toCsv(list)) }
    }

    // ---------- Free icon positions on each desktop ----------

    /** Saved grid cells (col to row) for this desktop's icons, keyed by app key. */
    fun iconPositions(raw: String, workspaceId: String): Map<String, Pair<Int, Int>> =
        raw.lineSequence().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size != 4 || parts[0] != workspaceId) return@mapNotNull null
            val c = parts[2].toIntOrNull() ?: return@mapNotNull null
            val r = parts[3].toIntOrNull() ?: return@mapNotNull null
            parts[1] to (c to r)
        }.toMap()

    fun saveIconPositions(positions: Map<String, Pair<Int, Int>>) {
        val wsId = activeWorkspaceId
        viewModelScope.launch {
            val raw = preferencesStore.preferencesFlow.first().desktopIconPositionsRaw
            val others = raw.lineSequence().filter { it.isNotBlank() && !it.startsWith("$wsId|") }.toList()
            val mine = positions.map { (k, v) -> "$wsId|$k|${v.first}|${v.second}" }
            preferencesStore.setDesktopIconPositionsRaw((others + mine).joinToString("\n"))
        }
    }

    fun setShellStyle(style: String) = viewModelScope.launch {
        preferencesStore.setShellStyle(style)
        // Match the wallpaper to the style unless the user picked their own photo.
        val prefs = preferencesStore.preferencesFlow.first()
        if (prefs.customWallpaperUri == null) {
            val styleWallpapers = setOf("deep_slate", "win11_bloom", "blue_swirl")
            if (prefs.wallpaperPreset in styleWallpapers) {
                preferencesStore.setWallpaperPreset(
                    when (style) {
                        "windows11" -> "win11_bloom"
                        "win11light" -> "blue_swirl"
                        else -> "deep_slate"
                    }
                )
            }
        }
        pushNotification(
            when (style) {
                "windows11" -> "Windows 11 style on."
                "win11light" -> "Windows 11 Light style on."
                else -> "FoldDesk style on."
            }
        )
    }

    // ---------- External drives ----------

    private val _drives = MutableStateFlow<List<ExternalDrive>>(emptyList())
    val drives: StateFlow<List<ExternalDrive>> = _drives.asStateFlow()

    /** Re-reads attached drives; returns true if a drive was attached or removed. */
    fun refreshDrives(): Boolean {
        val now = externalDrives.attachedDrives()
        val before = _drives.value.map { it.id }.toSet()
        now.filter { it.id !in before }.forEach { pushNotification("${it.label} attached.") }
        _drives.value.filter { d -> now.none { it.id == d.id } }.forEach { pushNotification("${it.label} removed.") }
        val changed = now.map { it.id }.toSet() != before
        _drives.value = now
        refreshRemovalSheet()
        return changed
    }

    /**
     * FoldDesk came back to the front (for example from Android's storage page): re-check drives at once.
     * The location list is rebuilt only if drives changed: rebuilding asks cloud apps for folder names on the main
     * thread, which must not happen on every resume.
     */
    fun onAppResumed() {
        if (refreshDrives()) bumpStorageLocations()
    }

    fun storageLocations(): List<StorageLocation> = externalDrives.grantedLocations()

    private val _storageLocationsVersion = MutableStateFlow(0)
    val storageLocationsVersion: StateFlow<Int> = _storageLocationsVersion.asStateFlow()
    fun bumpStorageLocations() { _storageLocationsVersion.value += 1 }

    /** Opens the drive in the File Manager, or returns the access request to show first. */
    fun openDrive(drive: ExternalDrive): android.content.Intent? {
        val tree = externalDrives.grantedTreeFor(drive) ?: return externalDrives.accessIntent(drive)
        openLocationInFileManager(tree, drive.label)
        return null
    }

    fun openLocationInFileManager(treeUri: String, label: String) {
        bumpStorageLocations()
        openWindow(InternalAppType.FILE_MANAGER, customTitle = label, payload = WindowPayload(leftRootUri = treeUri))
    }

    /** The attached drive a This PC tile stands for (matched by volume id, then name). */
    fun driveFor(volumeId: String?, label: String): ExternalDrive? {
        val now = externalDrives.attachedDrives()
        return now.firstOrNull { volumeId != null && it.id.equals(volumeId, ignoreCase = true) }
            ?: now.firstOrNull { it.label.equals(label, ignoreCase = true) }
            ?: now.singleOrNull()
    }

    /** Name to show for a drive folder the user just allowed. */
    fun labelForTree(treeUri: String): String =
        externalDrives.grantedLocations().firstOrNull { it.uri == treeUri }?.label ?: "External drive"

    // ---------- Prepare to remove (USB drives / SD cards) ----------

    /** The "Prepare to remove" sheet: which drive, its live Android status, and how far the user got. */
    data class RemovalSheet(
        val driveId: String,
        val label: String,
        val aliases: Set<String>,
        val status: com.folddesk.os.androidintegration.DriveRemoval.Status,
        val phase: Phase = Phase.CONFIRM,
        val message: String? = null,
        /** Open windows (other than File Explorer) using files on this drive: "report.txt (Text editor)". */
        val windowsInUse: List<String> = emptyList(),
        /** FoldDesk could not eject by itself because Shizuku is missing, stopped or old: offer to open it. */
        val offerShizuku: Boolean = false,
        /** FoldDesk's own eject helper (no Shizuku needed) isn't set up yet: offer its one-time pairing. */
        val offerDirectSetup: Boolean = false
    ) {
        /** CONFIRM: asking first. EJECTING: FoldDesk is unmounting it through Shizuku. WAITING_FOR_ANDROID: done or handed to Android. */
        enum class Phase { CONFIRM, EJECTING, WAITING_FOR_ANDROID }
    }

    private val _removalSheet = MutableStateFlow<RemovalSheet?>(null)
    val removalSheet: StateFlow<RemovalSheet?> = _removalSheet.asStateFlow()

    private fun volumeIdsOf(driveId: String, aliases: Set<String>): Set<String> = aliases + driveId + driveId.uppercase()

    private fun windowsOnDrive(ids: Set<String>): List<DesktopWindow> = windows.value.filter { w ->
        val p = w.payload
        listOf(p.uri, p.leftRootUri, p.rightRootUri).any { com.folddesk.os.androidintegration.DriveRemoval.uriIsOnVolume(it, ids) }
    }

    /** Opens the "Prepare to remove" sheet for [drive]; nothing changes until the user confirms. */
    fun requestPrepareToRemove(drive: ExternalDrive) {
        val ids = volumeIdsOf(drive.id, drive.aliases)
        _removalSheet.value = RemovalSheet(
            driveId = drive.id,
            label = drive.label,
            aliases = drive.aliases,
            status = com.folddesk.os.androidintegration.DriveRemoval.statusFor(externalDrives.stateOf(drive.id, drive.aliases) ?: "mounted"),
            windowsInUse = windowsOnDrive(ids).filter { it.appType != InternalAppType.FILE_MANAGER }.map { "${it.title} (${it.appType.defaultTitle})" },
            offerDirectSetup = !com.folddesk.os.androidintegration.eject.AdbEject.isPaired(getApplication<Application>())
        )
    }

    fun dismissPrepareToRemove() { _removalSheet.value = null }

    /** Tests only: shows the sheet without a real StorageVolume. */
    @androidx.annotation.VisibleForTesting
    internal fun showRemovalSheetForTest(sheet: RemovalSheet) { _removalSheet.value = sheet }

    /**
     * The user tapped Eject. Like FoldFiles: FoldDesk closes its File Explorer windows on the drive, pushes
     * everything written onto it, then unmounts it itself through Shizuku when Shizuku runs. When it can't
     * (no Shizuku, not started, permission refused, error), it falls back to the manual route: Android's
     * storage page, where the user taps Unmount.
     */
    fun confirmPrepareToRemove() {
        val sheet = _removalSheet.value ?: return
        val drive = releaseDrive(sheet) ?: return
        _removalSheet.value = sheet.copy(phase = RemovalSheet.Phase.EJECTING, message = "Ejecting ${drive.label}…", offerShizuku = false)
        viewModelScope.launch {
            val reason = withContext(kotlinx.coroutines.Dispatchers.IO) {
                val app = getApplication<Application>()
                com.folddesk.os.androidintegration.eject.ShizukuEject.flush()
                val viaShizuku = runCatching {
                    com.folddesk.os.androidintegration.eject.ShizukuEject.unmount(app, drive.id)
                }.getOrElse { "failed:" + it.javaClass.simpleName }
                // Shizuku isn't running (or can't help): use FoldDesk's own helper over Wireless debugging.
                if (viaShizuku in com.folddesk.os.androidintegration.eject.ShizukuEject.UNAVAILABLE &&
                    com.folddesk.os.androidintegration.eject.AdbEject.isPaired(app)
                ) {
                    runCatching { com.folddesk.os.androidintegration.eject.AdbEject.unmount(app, drive.id) }
                        .getOrElse { "failed:" + it.javaClass.simpleName }
                } else viaShizuku
            }
            val current = _removalSheet.value
            if (reason == "ok") {
                val msg = "FoldDesk ejected ${drive.label}. You can unplug it now."
                if (current?.driveId == drive.id) {
                    _removalSheet.value = current.copy(
                        phase = RemovalSheet.Phase.WAITING_FOR_ANDROID,
                        status = com.folddesk.os.androidintegration.DriveRemoval.Status.UNMOUNTED,
                        message = msg
                    )
                }
                pushNotification(msg)
                refreshDrives()
                return@launch
            }
            if (current?.driveId != drive.id) return@launch // the sheet was closed meanwhile
            openManualRemoval(
                tip = com.folddesk.os.androidintegration.eject.ShizukuEject.tipFor(reason),
                offerShizuku = com.folddesk.os.androidintegration.eject.ShizukuEject.offersShizuku(reason),
                offerDirectSetup = !com.folddesk.os.androidintegration.eject.AdbEject.isPaired(getApplication<Application>()) ||
                    reason == com.folddesk.os.androidintegration.eject.AdbEject.WIRELESS_DEBUGGING_OFF
            )
        }
    }

    /**
     * Manual fallback (the route FoldDesk always had): stop using the drive, then open Android's storage page,
     * where the user taps Unmount. Also behind the sheet's "Open Android storage settings" button.
     */
    fun openManualRemoval(
        tip: String? = null,
        offerShizuku: Boolean = _removalSheet.value?.offerShizuku ?: false,
        offerDirectSetup: Boolean = _removalSheet.value?.offerDirectSetup ?: false
    ) {
        val sheet = _removalSheet.value ?: return
        val drive = releaseDrive(sheet) ?: return
        val outcome = externalDrives.openRemovalSettings(drive)
        val msg = com.folddesk.os.androidintegration.DriveRemoval.messageFor(outcome, drive.label)
        _removalSheet.value = sheet.copy(
            phase = RemovalSheet.Phase.WAITING_FOR_ANDROID,
            message = if (tip != null) "$msg\n$tip" else msg,
            offerShizuku = offerShizuku,
            offerDirectSetup = offerDirectSetup
        )
        pushNotification("FoldDesk released ${drive.label}. $msg")
    }

    /** The one-time set-up of FoldDesk's own eject helper (pairing with Wireless debugging); null when closed. */
    data class DirectEjectSetup(
        val paired: Boolean,
        val canSwitch: Boolean,
        val busy: Boolean = false,
        val status: String? = null,
        val error: Boolean = false
    )

    private val _directEjectSetup = MutableStateFlow<DirectEjectSetup?>(null)
    val directEjectSetup: StateFlow<DirectEjectSetup?> = _directEjectSetup.asStateFlow()

    fun openDirectEjectSetup() {
        val app = getApplication<Application>()
        _directEjectSetup.value = DirectEjectSetup(
            paired = com.folddesk.os.androidintegration.eject.AdbEject.isPaired(app),
            canSwitch = com.folddesk.os.androidintegration.eject.AdbEject.canSwitchWirelessDebugging(app)
        )
    }

    fun closeDirectEjectSetup() { _directEjectSetup.value = null }

    /**
     * Opens Developer options at Wireless debugging, as a pop-up when possible, so Android's pairing code stays
     * visible next to FoldDesk's set-up window.
     */
    fun openWirelessDebuggingSettings() {
        val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
        if (integrationManager.startInPopup(intent)) return
        runCatching { getApplication<Application>().startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure {
                _directEjectSetup.value = _directEjectSetup.value?.copy(
                    status = "Developer options are off. Turn them on first: Settings › About phone › Software information › tap Build number 7 times.",
                    error = true
                )
            }
    }

    /** Pairs with the 6-digit code from Android's "Pair device with pairing code" dialog; [portText] may be blank (found automatically). */
    fun pairDirectEject(code: String, portText: String) {
        val current = _directEjectSetup.value ?: return
        val digits = code.filter { it.isDigit() }
        if (digits.length != 6) {
            _directEjectSetup.value = current.copy(status = "Type the 6-digit pairing code that Android shows.", error = true)
            return
        }
        val app = getApplication<Application>()
        if (!com.folddesk.os.androidintegration.eject.AdbEject.isOnWifi(app)) {
            _directEjectSetup.value = current.copy(status = "Connect to Wi-Fi first: Android's Wireless debugging works only on Wi-Fi.", error = true)
            return
        }
        _directEjectSetup.value = current.copy(busy = true, status = "Pairing…", error = false)
        viewModelScope.launch {
            val result = withContext(kotlinx.coroutines.Dispatchers.IO) {
                val port = portText.trim().toIntOrNull()
                    ?: com.folddesk.os.androidintegration.eject.AdbEject.discoverPairingPort(app)
                if (port == null) null
                else com.folddesk.os.androidintegration.eject.AdbEject.pair(app, digits, port)
            }
            _directEjectSetup.value = when {
                result == null -> current.copy(
                    busy = false, error = true,
                    status = "FoldDesk couldn't find Android's pairing dialog. Keep \"Pair device with pairing code\" open, then tap Pair again (or type the port shown after the IP address)."
                )
                !result.ok -> current.copy(busy = false, error = true, status = result.error)
                else -> DirectEjectSetup(
                    paired = true, canSwitch = result.canSwitch,
                    status = if (result.canSwitch)
                        "Paired. Eject now works without Shizuku, also after a restart. You can turn Wireless debugging off: FoldDesk switches it on just to eject (on Wi-Fi)."
                    else
                        "Paired, but Android didn't let FoldDesk switch Wireless debugging on by itself. Keep Wireless debugging on when you eject."
                )
            }
            if (result?.ok == true) {
                _removalSheet.value = _removalSheet.value?.copy(offerDirectSetup = false)
                pushNotification("Eject without Shizuku is set up.")
            }
        }
    }

    fun forgetDirectEject() {
        val app = getApplication<Application>()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { com.folddesk.os.androidintegration.eject.AdbEject.forget(app) }
        _directEjectSetup.value = DirectEjectSetup(paired = false, canSwitch = false, status = "FoldDesk forgot the pairing. You can also remove \"FoldDesk\" under Wireless debugging › Paired devices.")
    }

    /** Opens Shizuku (to start it), or its download page when it isn't installed. */
    fun openShizuku() {
        runCatching { com.folddesk.os.androidintegration.eject.ShizukuEject.openShizuku(getApplication<Application>()) }
            .onFailure { pushNotification("Shizuku could not be opened.") }
    }

    /**
     * Closes FoldDesk's File Explorer windows on the sheet's drive (no file is left open there). Null, with the
     * sheet showing "no longer attached", when the drive is already gone.
     */
    private fun releaseDrive(sheet: RemovalSheet): ExternalDrive? {
        val drive = _drives.value.firstOrNull { it.id == sheet.driveId }
        if (drive == null) {
            _removalSheet.value = sheet.copy(
                status = com.folddesk.os.androidintegration.DriveRemoval.Status.REMOVED,
                phase = RemovalSheet.Phase.WAITING_FOR_ANDROID,
                message = "${sheet.label} is no longer attached."
            )
            return null
        }
        val ids = volumeIdsOf(drive.id, drive.aliases)
        val tree = externalDrives.grantedTreeFor(drive)
        windows.value.filter { w ->
            w.appType == InternalAppType.FILE_MANAGER &&
                (w.payload.leftRootUri == tree || windowsOnDrive(ids).any { it.id == w.id })
        }.forEach { closeWindow(it.id) }
        bumpStorageLocations()
        return drive
    }

    /** Re-reads the drive's Android state for the open sheet (on resume and every few seconds). */
    private fun refreshRemovalSheet() {
        val sheet = _removalSheet.value ?: return
        val status = com.folddesk.os.androidintegration.DriveRemoval.statusFor(externalDrives.stateOf(sheet.driveId, sheet.aliases))
        if (status != sheet.status) _removalSheet.value = sheet.copy(status = status)
    }

    /** Kept for callers from older code paths: now asks first. */
    fun ejectDrive(drive: ExternalDrive) = requestPrepareToRemove(drive)

    private fun persistCurrentWorkspace() {
        viewModelScope.launch { persistCurrentWorkspaceSuspend() }
    }

    private suspend fun persistCurrentWorkspaceSuspend() {
        if (isSwitchingWorkspace) return
        val snapshot = _windows.value
        val mode = _layoutMode.value
        val wsId = activeWorkspaceId
        val page = _activePage.value
        val ratio = _splitRatio.value
        // Read straight from DataStore: the `preferences` StateFlow can lag a value written a moment ago
        // (e.g. right after pinning an app or changing wallpaper), which used to save stale settings.
        val prefs = runCatching { preferencesStore.preferencesFlow.first() }.getOrElse { preferences.value }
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
