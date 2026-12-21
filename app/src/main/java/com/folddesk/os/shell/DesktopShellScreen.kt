package com.folddesk.os.shell

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.BatteryManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Eject
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.folddesk.os.androidintegration.ExternalLaunchMode
import com.folddesk.os.apps.BrowserWindow
import com.folddesk.os.apps.CalculatorWindow
import com.folddesk.os.apps.CalendarWindow
import com.folddesk.os.apps.ClipboardWindow
import com.folddesk.os.apps.NotesWindow
import com.folddesk.os.apps.ScratchpadWindow
import com.folddesk.os.apps.TasksWindow
import com.folddesk.os.apps.TextEditorWindow
import com.folddesk.os.foldable.ScreenFormFactor
import com.folddesk.os.launcher.AppLauncherWindow
import com.folddesk.os.settings.SettingsWindow
import com.folddesk.os.taskbar.DesktopTaskbar
import com.folddesk.os.ui.theme.ThemeMode
import com.folddesk.os.ui.theme.appIconFor
import com.folddesk.os.launcher.AppRef
import com.folddesk.os.workspace.WorkspacePreviewSnapshot
import com.folddesk.os.launcher.FileCategory
import com.folddesk.os.launcher.InstalledAppInfo
import androidx.compose.material.icons.filled.Add
import com.folddesk.os.viewer.DocumentViewerWindow
import com.folddesk.os.webapps.WebAppManagerWindow
import com.folddesk.os.windowmanager.DesktopWindowFrame
import com.folddesk.os.windowmanager.InputUiMode
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.WindowLayoutMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DesktopShellScreen(
    viewModel: FoldDeskViewModel,
    onRequestAuthorizeFolder: () -> Unit,
    onRequestPickFileForViewer: () -> Unit,
    onRequestExportDocument: (String, String) -> Unit,
    onRequestPickWallpaper: () -> Unit,
    onRequestDriveAccess: (android.content.Intent) -> Unit = {},
    onRequestAddLocation: () -> Unit = {},
    onRequestFolderGrant: (android.net.Uri?) -> Unit = { onRequestAddLocation() },
    onConnectGoogleDrive: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {}
) {
    val context = LocalContext.current
    val rootView = androidx.compose.ui.platform.LocalView.current
    // "Show menus above pop-up apps": allowed when Android's "Display over other apps" is on for FoldDesk.
    // Re-checked every time FoldDesk comes back to the front (the person may have just changed it).
    var aboveAppsAllowed by remember { mutableStateOf(AboveApps.allowed(context)) }
    var deskOnScreen by remember { mutableStateOf<androidx.compose.ui.unit.IntRect?>(null) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) aboveAppsAllowed = AboveApps.allowed(context)
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    val baseDensity = LocalDensity.current
    val systemIsDark = isSystemInDarkTheme()
    val preferences by viewModel.preferences.collectAsState()
    val workspaces by viewModel.workspaces.collectAsState()
    val workspaceSnapshots by viewModel.workspaceSnapshots.collectAsState()
    val windows by viewModel.windows.collectAsState()
    val layoutMode by viewModel.layoutMode.collectAsState()
    val activePage by viewModel.activePage.collectAsState()
    val totalPages by viewModel.totalPages.collectAsState()
    val snapPreview by viewModel.snapPreview.collectAsState()
    val snapAssist by viewModel.snapAssist.collectAsState()
    val altTab by viewModel.altTab.collectAsState()
    val displayState by viewModel.displayState.collectAsState()
    val recentApps by viewModel.recentApps.collectAsState()
    val notifications by viewModel.notifications.collectAsState()
    val allNotes by viewModel.allNotes.collectAsState()
    val allDocuments by viewModel.allDocuments.collectAsState()
    val installedApps by viewModel.installedApps.collectAsState()

    var showStartMenu by remember { mutableStateOf(false) }
    var showNotifications by remember { mutableStateOf(false) }
    var showQuickSettings by remember { mutableStateOf(false) }
    val driveAccounts by com.folddesk.os.gdrive.DriveAccounts.accounts.collectAsState()
    val oneDriveAccounts by com.folddesk.os.onedrive.OneDriveAccounts.accounts.collectAsState()
    val systemStatus = com.folddesk.os.system.rememberSystemStatus()
    val phoneNotifications by com.folddesk.os.system.PhoneNotificationListener.items.collectAsState()
    var showDesktopContextMenu by remember { mutableStateOf(false) }
    var showWorkspaceSwitcher by remember { mutableStateOf(false) }
    var showWindowOverview by remember { mutableStateOf(false) }
    var showTaskView by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showAddAppDialog by remember { mutableStateOf(false) }
    var showDefaultApps by remember { mutableStateOf(false) }
    var taskbarRevealed by remember { mutableStateOf(true) }
    var showWallpaperPicker by remember { mutableStateOf(false) }
    var showDrivesPanel by remember { mutableStateOf(false) }
    var taskbarTopPx by remember { mutableStateOf(0f) }
    val popupPackages by viewModel.popupApps.collectAsState()
    val recentPackages = com.folddesk.os.taskbar.rememberRecentApps()
    var pinDropHover by remember { mutableStateOf(false) }
    val drives by viewModel.drives.collectAsState()
    val storageLocationsVersion by viewModel.storageLocationsVersion.collectAsState()

    // ---- Report bug & Update ----
    val supportScope = androidx.compose.runtime.rememberCoroutineScope()
    val bugDraft by com.folddesk.os.support.BugReporter.draft.collectAsState()
    var pendingCrash by remember { mutableStateOf(com.folddesk.os.support.BugReporter.pendingCrash(context)) }
    // Check GitHub for a newer FoldDesk once per start (quietly; the banner appears only if there is one).
    LaunchedEffect(Unit) { com.folddesk.os.support.AppUpdater.autoCheck(context) }
    fun describeScreenForReport(): String = buildString {
        val d = viewModel.displayState.value
        val p = viewModel.preferences.value
        appendLine("Screen: ${d.widthDp.toInt()} x ${d.heightDp.toInt()} dp, ${if (d.isLandscape) "landscape" else "portrait"}, ${d.formFactor.name}, posture ${d.posture.name}")
        appendLine("Hinge: ${d.hingeGeometryDp ?: "none"}; DeX: ${d.isDexLikely}; mouse/keyboard: ${d.hasExternalPointerOrKeyboard}")
        appendLine("Style: ${p.shellStyle}, theme ${p.themeMode}, input ${p.inputUiMode} (effective ${d.resolveEffectiveInputMode(p.inputUiMode)}), UI scale ${p.uiScale}, immersive ${p.immersiveMode}")
        appendLine("Desktop: page ${viewModel.activePage.value + 1} of ${viewModel.totalPages.value}, layout ${viewModel.layoutMode.value}")
        val ws = viewModel.windows.value
        appendLine("Open windows (${ws.size}), front first:")
        if (ws.isEmpty()) appendLine("  (none)")
        ws.sortedByDescending { it.zIndex }.forEach { w ->
            val r = w.rect
            val flags = listOfNotNull(
                "minimized".takeIf { w.isMinimized }, "maximized".takeIf { w.isMaximized },
                "page ${w.pageIndex + 1}", w.lifecycleState.name.lowercase()
            ).joinToString(", ")
            appendLine("  - ${w.title} [${w.appType}] at $r ($flags)")
        }
    }
    fun startBugReport() {
        showStartMenu = false
        showDesktopContextMenu = false
        supportScope.launch {
            // Let the menu close first so the screenshot shows the problem, not the menu.
            delay(450)
            val shot = (context as? android.app.Activity)?.let { com.folddesk.os.support.BugReporter.captureScreen(it) }
            com.folddesk.os.support.BugReporter.draft.value = com.folddesk.os.support.BugReportDraft(shot, describeScreenForReport())
        }
    }

    // Attached USB drives / SD cards: check every few seconds (cheap; no broadcast permission needed).
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.refreshDrives()
            delay(3_000)
        }
    }

    var timeLabel by remember { mutableStateOf("") }
    var dateLabel by remember { mutableStateOf("") }
    var batteryPct by remember { mutableIntStateOf(100) }
    var isCharging by remember { mutableStateOf(false) }
    var customWallpaperBmp by remember { mutableStateOf<Bitmap?>(null) }

    val effectiveInputMode = displayState.resolveEffectiveInputMode(preferences.inputUiMode)
    val isTouchMode = effectiveInputMode == InputUiMode.TOUCH
    val compactScreen = displayState.formFactor == ScreenFormFactor.COVER_COMPACT

    // Apply user-configured UI & font scaling across the entire workspace
    val scaledDensity = remember(baseDensity, preferences.uiScale) {
        Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * preferences.uiScale.coerceIn(0.85f, 1.35f)
        )
    }

    val win11Shell = com.folddesk.os.ui.theme.isWin11Style(preferences.shellStyle)
    val weather by viewModel.weather.collectAsState()
    var showWeatherDialog by remember { mutableStateOf(false) }
    var showWidgets by remember { mutableStateOf(false) }
    LaunchedEffect(win11Shell, preferences.weatherCity) {
        if (win11Shell) viewModel.startWeatherUpdates(preferences.weatherCity)
    }

    LaunchedEffect(win11Shell) {
        // Windows 11 look: "07:26 am" over "08-12-2026".
        val timeFmt = SimpleDateFormat(if (win11Shell) "hh:mm a" else "HH:mm", Locale.getDefault())
        val dateFmt = SimpleDateFormat(if (win11Shell) "dd-MM-yyyy" else "dd MMM", Locale.getDefault())
        while (true) {
            val now = Date()
            timeLabel = timeFmt.format(now).let { if (win11Shell) it.lowercase() else it }
            dateLabel = dateFmt.format(now)
            val batteryStatus = readBatteryInfo(context)
            batteryPct = batteryStatus.first
            isCharging = batteryStatus.second
            delay(15_000)
        }
    }

    LaunchedEffect(preferences.customWallpaperUri) {
        customWallpaperBmp = preferences.customWallpaperUri?.let { uriStr ->
            withContext(Dispatchers.IO) {
                runCatching { decodeWallpaperSampled(context, Uri.parse(uriStr)) }.getOrNull()
            }
        }
    }

    val activeWorkspace = workspaces.find { it.id == preferences.activeWorkspaceId }
    val desktopShortcuts = remember(activeWorkspace) {
        viewModel.workspaceManager.parseShortcuts(activeWorkspace)
    }
    val pinnedApps = remember(preferences.pinnedTaskbarAppsCsv) {
        viewModel.parsePinnedApps(preferences.pinnedTaskbarAppsCsv)
    }
    val pinnedRefs = remember(preferences.taskbarPinsCsv, preferences.pinnedTaskbarAppsCsv) {
        viewModel.taskbarPins(preferences)
    }
    val favoriteRefs = remember(preferences.favoriteAppsCsv) {
        viewModel.favoriteRefs(preferences.favoriteAppsCsv)
    }
    val desktopItems = remember(activeWorkspace) { viewModel.desktopItems(activeWorkspace) }

    // B06 & B07: Only ACTIVE & VISIBLE windows are mounted into Compose UI!
    val mountedWindows = remember(windows) {
        viewModel.lifecycleManager.getMountedWindows(windows)
    }

    val wallpaperBrush = remember(preferences.wallpaperPreset) {
        wallpaperBrushFor(preferences.wallpaperPreset)
    }

    // Desktop keyboard shortcuts. Used by the root's onPreviewKeyEvent, and by MainActivity when no element has
    // keyboard focus (Compose only sends keys to a focused element, so without this they could get lost).
    val shellKeys: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = shellKeys@{ keyEvent ->
                    // Alt+Tab: releasing Alt switches to the highlighted window, as on Windows.
                    if (keyEvent.type == KeyEventType.KeyUp && altTab != null &&
                        (keyEvent.key == Key.AltLeft || keyEvent.key == Key.AltRight)) {
                        viewModel.altTabCommit()
                        return@shellKeys true
                    }
                    if (keyEvent.type != KeyEventType.KeyDown) return@shellKeys false
                    when {
                        keyEvent.isAltPressed && keyEvent.key == Key.Tab -> {
                            viewModel.altTabStep(backwards = keyEvent.isShiftPressed)
                            true
                        }
                        altTab != null && (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter) -> {
                            viewModel.altTabCommit(); true
                        }
                        altTab != null && keyEvent.key == Key.DirectionRight -> { viewModel.altTabStep(false); true }
                        altTab != null && keyEvent.key == Key.DirectionLeft -> { viewModel.altTabStep(true); true }
                        keyEvent.isMetaPressed && keyEvent.key == Key.DirectionLeft -> { viewModel.snapActiveWithKey(0); true }
                        keyEvent.isMetaPressed && keyEvent.key == Key.DirectionRight -> { viewModel.snapActiveWithKey(1); true }
                        keyEvent.isMetaPressed && keyEvent.key == Key.DirectionUp -> { viewModel.snapActiveWithKey(2); true }
                        keyEvent.isMetaPressed && keyEvent.key == Key.DirectionDown -> { viewModel.snapActiveWithKey(3); true }
                        keyEvent.key == Key.Escape -> {
                            // Only take Escape when it closes something; otherwise the app in the window gets it.
                            val anyOpen = altTab != null || snapAssist != null || showStartMenu || showNotifications ||
                                showQuickSettings || showSearch || showDesktopContextMenu || showWorkspaceSwitcher ||
                                showWindowOverview || showTaskView || showWidgets
                            viewModel.altTabCancel()
                            viewModel.dismissSnapAssist()
                            showStartMenu = false
                            showNotifications = false
                            showQuickSettings = false
                            showSearch = false
                            showDesktopContextMenu = false
                            showWorkspaceSwitcher = false
                            showWindowOverview = false
                            showTaskView = false
                            showWidgets = false
                            anyOpen
                        }
                        // Windows shortcuts (checked against the ones above: no clashes).
                        keyEvent.isAltPressed && keyEvent.key == Key.F4 -> {
                            if (viewModel.activeWindowId() != null) { viewModel.closeActiveWindow(); true } else false
                        }
                        keyEvent.isMetaPressed && keyEvent.key == Key.D -> { viewModel.toggleShowDesktop(); true }
                        keyEvent.isMetaPressed && keyEvent.key == Key.E -> { viewModel.openFolderApp(); true }
                        keyEvent.isMetaPressed && keyEvent.key == Key.I -> { viewModel.openWindow(InternalAppType.SETTINGS); true }
                        keyEvent.isMetaPressed && keyEvent.key == Key.W -> {
                            // Win+W: Widgets board (weather, calendar, the phone's own Android widgets), in every style.
                            showWidgets = !showWidgets; showQuickSettings = false; showNotifications = false; showStartMenu = false; true
                        }
                        keyEvent.isMetaPressed && keyEvent.key == Key.A -> {
                            showQuickSettings = !showQuickSettings; showNotifications = false; showStartMenu = false; true
                        }
                        keyEvent.isMetaPressed && keyEvent.key == Key.N -> {
                            showNotifications = !showNotifications; showQuickSettings = false; showStartMenu = false; true
                        }
                        keyEvent.isCtrlPressed && keyEvent.key == Key.N -> {
                            viewModel.openWindow(InternalAppType.NOTES)
                            true
                        }
                        keyEvent.isCtrlPressed && keyEvent.key == Key.S -> {
                            viewModel.triggerSaveActiveWindow()
                            true
                        }
                        keyEvent.isCtrlPressed && keyEvent.key == Key.W -> {
                            viewModel.closeActiveWindow()
                            true
                        }
                        // Universal search, like Spotlight. Samsung keyboards may use Ctrl+Space to switch
                        // language before FoldDesk sees it, so Alt+Space and Win+S work too.
                        (keyEvent.isCtrlPressed || keyEvent.isAltPressed) && keyEvent.key == Key.Spacebar ||
                            keyEvent.isMetaPressed && keyEvent.key == Key.S -> {
                            showSearch = !showSearch
                            showStartMenu = false
                            true
                        }
                        // Win+1 ... Win+9 open the 1st ... 9th pinned taskbar app, as on Windows.
                        keyEvent.isMetaPressed && keyEvent.key in pinnedNumberKeys -> {
                            val idx = pinnedNumberKeys.indexOf(keyEvent.key)
                            val pins = viewModel.taskbarPins(preferences)
                            pins.getOrNull(idx)?.let { viewModel.taskbarActivate(it) }
                            true
                        }
                        keyEvent.isMetaPressed && keyEvent.key == Key.Tab -> {
                            viewModel.refreshWorkspaceSnapshots()
                            showTaskView = !showTaskView
                            true
                        }
                        keyEvent.isCtrlPressed && keyEvent.key == Key.Tab -> {
                            viewModel.cycleWindows()
                            true
                        }
                        keyEvent.isCtrlPressed && keyEvent.key == Key.F -> {
                            showStartMenu = true
                            true
                        }
                        keyEvent.isCtrlPressed && keyEvent.key == Key.PageUp -> {
                            viewModel.previousPage()
                            true
                        }
                        keyEvent.isCtrlPressed && keyEvent.key == Key.PageDown -> {
                            viewModel.nextPage()
                            true
                        }
                        else -> false
                    }
                }
    SideEffect { ShellKeyRouter.handler = shellKeys }
    DisposableEffect(Unit) { onDispose { if (ShellKeyRouter.handler === shellKeys) ShellKeyRouter.handler = null } }

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalAboveApps provides AboveAppsState(aboveAppsAllowed, deskOnScreen)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                // Keep the top bar, desktop and taskbar clear of the status bar, display cutout, Samsung's
                // taskbar / navigation bar and the keyboard. In immersive mode the system bars are hidden,
                // these insets become zero, and FoldDesk uses the full screen.
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .onPreviewKeyEvent(shellKeys)
        ) {
            // Top Desktop Bar (hidden in the Windows 11 look: search, theme and full screen move to the
            // taskbar search pill, Settings and the desktop's long-press menu).
            val topBtnSize = if (isTouchMode) 36.dp else 32.dp
            if (!win11Shell) Surface(
                tonalElevation = 4.dp,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                // A translucent colour is not a theme colour, so Surface could not pick a content colour and the
                // icons fell back to black. Set it explicitly so they follow the theme.
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().height(if (isTouchMode) 46.dp else 44.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = if (compactScreen) 4.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ViewInAr,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (compactScreen) "FoldDesk" else "FoldDesk OS",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = com.folddesk.os.support.AppVersion.short,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (totalPages > 1) {
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = { viewModel.previousPage() },
                            enabled = activePage > 0,
                            modifier = Modifier.size(topBtnSize)
                        ) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = "Previous page")
                        }
                        Text(
                            text = "${activePage + 1}/$totalPages",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        IconButton(
                            onClick = { viewModel.nextPage() },
                            enabled = activePage < totalPages - 1,
                            modifier = Modifier.size(topBtnSize)
                        ) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "Next page")
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    TopBarButton(Icons.Default.Search, "Search (Ctrl+Space)", topBtnSize, showSearch) {
                        showSearch = true
                        showStartMenu = false
                    }
                    // Layout buttons moved off the top bar (Suman's request): arrange windows from Task View,
                    // a long-press on the desktop, or universal search.
                    // Resolve "follow system" too; otherwise the first tap did nothing visible in system dark mode.
                    val isDarkNow = preferences.themeMode == ThemeMode.DARK ||
                        (preferences.themeMode == ThemeMode.SYSTEM && systemIsDark)
                    TopBarButton(
                        if (isDarkNow) Icons.Default.LightMode else Icons.Default.DarkMode,
                        if (isDarkNow) "Light mode" else "Dark mode",
                        topBtnSize
                    ) {
                        viewModel.setThemeMode(if (isDarkNow) ThemeMode.LIGHT else ThemeMode.DARK)
                    }
                    TopBarButton(
                        if (preferences.immersiveMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        if (preferences.immersiveMode) "Exit full screen" else "Full screen",
                        topBtnSize
                    ) {
                        viewModel.setImmersiveMode(!preferences.immersiveMode)
                    }
                }
            }

            // Main Desktop Canvas
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(wallpaperBrush)
                    .wallpaperDecor(preferences.wallpaperPreset)
                    .onGloballyPositioned { coords ->
                        // Lets the view model translate the fold/hinge position into desktop-canvas coordinates.
                        val origin = coords.positionInWindow()
                        viewModel.updateDeskOriginDp(origin.x / baseDensity.density, origin.y / baseDensity.density)
                        // Where the desktop area is on the SCREEN (px), so Android pop-ups open inside it.
                        val onScreen = IntArray(2).also { rootView.getLocationOnScreen(it) }
                        val l = onScreen[0] + origin.x.toInt()
                        val t = onScreen[1] + origin.y.toInt()
                        viewModel.setDeskScreenArea(l, t, l + coords.size.width, t + coords.size.height)
                        val r = androidx.compose.ui.unit.IntRect(l, t, l + coords.size.width, t + coords.size.height)
                        if (deskOnScreen != r) deskOnScreen = r
                    }
            ) {
                val deskW = maxWidth.value
                val deskH = maxHeight.value
                LaunchedEffect(deskW, deskH) {
                    viewModel.updateDeskAreaDp(deskW, deskH)
                }

                customWallpaperBmp?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Desktop background gesture layer. It sits BEHIND shortcuts and windows, so taps, long-presses
                // and right-clicks inside a window no longer open the desktop menu or toggle the taskbar
                // (previously these handlers were on the parent and saw every pointer event, even inside windows).
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                        showDesktopContextMenu = true
                                    }
                                }
                            }
                        }
                        .combinedClickable(
                            onClick = {
                                showStartMenu = false
                                showNotifications = false
                                if (preferences.autoHideTaskbar) taskbarRevealed = !taskbarRevealed
                            },
                            onLongClick = { showDesktopContextMenu = true },
                            onLongClickLabel = "Open desktop menu"
                        )
                )

                // Desktop Shortcuts (auto-hide while tiled windows are active when enabled)
                val hideShortcutsForTiling = preferences.autoHideShortcutsWhenTiled &&
                    mountedWindows.isNotEmpty() &&
                    (layoutMode == WindowLayoutMode.SIDE_BY_SIDE || layoutMode == WindowLayoutMode.FOUR_GRID)

                if (preferences.showDesktopIcons && !hideShortcutsForTiling) {
                    // Freely arranged icons: drag to any spot (saved per desktop), drop on the taskbar to pin.
                    // Long-press an icon for options. Attached USB drives / SD cards appear here too.
                    // Windows 11 styles use PC-sized desktop icons (about 1.5x) on a wider grid.
                    val deskIconDp = if (win11Shell) (preferences.shortcutIconSizeDp * 1.5f).toInt() else preferences.shortcutIconSizeDp
                    val tileW = when {
                        win11Shell -> if (preferences.compactShortcutGrid) 92.dp else 104.dp
                        preferences.compactShortcutGrid -> 76.dp
                        else -> 84.dp
                    }
                    val tileH = (deskIconDp + 66).dp
                    // The built-in Calculator opens the phone's calculator; when that app is on the desktop too,
                    // showing both looks like a duplicate, so the built-in one is hidden.
                    val calculatorPkgs = setOf("com.sec.android.app.popupcalculator", "com.google.android.calculator", "com.android.calculator2")
                    val hasPhoneCalc = desktopItems.any { it is AppRef.Android && it.packageName in calculatorPkgs }
                    val shownDesktopItems = desktopItems.filterNot {
                        hasPhoneCalc && it is AppRef.Tool && it.type == InternalAppType.CALCULATOR
                    }
                    val appByKey = shownDesktopItems.associateBy { it.key }
                    val driveByKey = drives.associateBy { it.key }
                    val systemIcons = if (win11Shell) listOf(THIS_PC_KEY, RECYCLE_BIN_KEY) else emptyList()
                    val iconKeys = systemIcons + shownDesktopItems.map { it.key } + drives.map { it.key } + "add_app_tile"
                    val savedPositions = remember(preferences.desktopIconPositionsRaw, preferences.activeWorkspaceId) {
                        viewModel.iconPositions(preferences.desktopIconPositionsRaw, preferences.activeWorkspaceId)
                    }
                    DesktopIconLayer(
                        keys = iconKeys,
                        savedPositions = savedPositions,
                        cellWidth = tileW,
                        cellHeight = tileH,
                        taskbarTopInWindowPx = taskbarTopPx,
                        onPositionsChanged = { viewModel.saveIconPositions(it) },
                        onDropOnTaskbar = { key ->
                            val ref = appByKey[key]
                            if (ref != null) viewModel.pinToTaskbar(ref)
                            else viewModel.pushNotification("Only apps can be pinned to the taskbar.")
                        },
                        onDragOverTaskbar = { pinDropHover = it },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        keepVisible = setOf("add_app_tile"),
                        moreTile = { overflow ->
                            DesktopMoreTile(
                                count = overflow.size,
                                iconSizeDp = deskIconDp,
                                items = overflow.mapNotNull { key ->
                                    val ref = appByKey[key]
                                    val drive = driveByKey[key]
                                    when {
                                        ref != null -> viewModel.labelFor(ref) to { viewModel.launchApp(ref) }
                                        key == THIS_PC_KEY -> "This PC" to { viewModel.openThisPc() }
                                        key == RECYCLE_BIN_KEY -> "Recycle Bin" to { viewModel.openRecycleBin() }
                                        drive != null -> drive.label to { viewModel.openDrive(drive)?.let(onRequestDriveAccess); Unit }
                                        else -> null
                                    }
                                }
                            )
                        }
                    ) { key ->
                        val ref = appByKey[key]
                        val drive = driveByKey[key]
                        when {
                            ref != null -> DesktopAppTile(
                                ref = ref,
                                label = viewModel.labelFor(ref),
                                installedApps = installedApps,
                                iconSizeDp = deskIconDp,
                                isFavorite = favoriteRefs.any { it.key == ref.key },
                                isPinned = pinnedRefs.any { it.key == ref.key },
                                onOpen = { viewModel.launchApp(ref) },
                                onOpenFullScreen = { viewModel.launchApp(ref, popup = false) },
                                onToggleFavorite = { viewModel.toggleFavorite(ref) },
                                onTogglePin = {
                                    if (pinnedRefs.any { it.key == ref.key }) viewModel.unpinFromTaskbar(ref)
                                    else viewModel.pinToTaskbar(ref)
                                },
                                onRemove = { viewModel.removeFromDesktop(ref) }
                            )
                            key == THIS_PC_KEY -> DesktopSystemTile(
                                label = "This PC",
                                icon = Icons.Default.Computer,
                                tint = Color(0xFF8FD0FF),
                                iconSizeDp = deskIconDp,
                                onOpen = { viewModel.openThisPc() }
                            )
                            key == RECYCLE_BIN_KEY -> DesktopSystemTile(
                                label = "Recycle Bin",
                                icon = Icons.Outlined.Delete,
                                tint = Color(0xFFD6DDE8),
                                iconSizeDp = deskIconDp,
                                onOpen = { viewModel.openRecycleBin() }
                            )
                            drive != null -> DesktopDriveTile(
                                label = drive.label,
                                iconSizeDp = deskIconDp,
                                onOpen = { viewModel.openDrive(drive)?.let(onRequestDriveAccess) },
                                onEject = { viewModel.requestPrepareToRemove(drive) }
                            )
                            else -> DesktopAddTile(iconSizeDp = deskIconDp) { showAddAppDialog = true }
                        }
                    }
                }

                // Right-Click / Long-Press Context Menu
                DropdownMenu(
                    expanded = showDesktopContextMenu,
                    onDismissRequest = { showDesktopContextMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("New Note Window (Ctrl+N)") },
                        onClick = { showDesktopContextMenu = false; viewModel.openWindow(InternalAppType.NOTES) }
                    )
                    DropdownMenuItem(
                        text = { Text("Arrange Side-by-Side") },
                        onClick = { showDesktopContextMenu = false; viewModel.arrangeLayout(WindowLayoutMode.SIDE_BY_SIDE) }
                    )
                    DropdownMenuItem(
                        text = { Text("Arrange Adaptive Grid") },
                        onClick = { showDesktopContextMenu = false; viewModel.arrangeLayout(WindowLayoutMode.FOUR_GRID) }
                    )
                    DropdownMenuItem(
                        text = { Text("Cascade Windows") },
                        onClick = { showDesktopContextMenu = false; viewModel.arrangeLayout(WindowLayoutMode.CASCADE) }
                    )
                    DropdownMenuItem(
                        text = { Text("Window Overview") },
                        onClick = { showDesktopContextMenu = false; viewModel.refreshWorkspaceSnapshots(); showTaskView = true }
                    )
                    DropdownMenuItem(
                        text = { Text("Switch Workspace") },
                        onClick = {
                            showDesktopContextMenu = false
                            viewModel.refreshWorkspaceSnapshots()
                            showWorkspaceSwitcher = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add apps to this desktop") },
                        onClick = { showDesktopContextMenu = false; showAddAppDialog = true }
                    )
                    DropdownMenuItem(
                        text = { Text("New desktop") },
                        onClick = { showDesktopContextMenu = false; viewModel.createDesktop() }
                    )
                    DropdownMenuItem(
                        text = { Text("Change wallpaper") },
                        onClick = { showDesktopContextMenu = false; showWallpaperPicker = true }
                    )
                    DropdownMenuItem(
                        text = { Text("Default apps") },
                        onClick = { showDesktopContextMenu = false; showDefaultApps = true }
                    )
                    DropdownMenuItem(
                        text = { Text("Report a bug") },
                        onClick = { startBugReport() }
                    )
                    DropdownMenuItem(
                        text = { Text("Desktop Settings") },
                        onClick = { showDesktopContextMenu = false; viewModel.openWindow(InternalAppType.SETTINGS) }
                    )
                    DropdownMenuItem(
                        text = { Text(if (preferences.immersiveMode) "Exit full screen" else "Full screen") },
                        onClick = { showDesktopContextMenu = false; viewModel.setImmersiveMode(!preferences.immersiveMode) }
                    )
                }

                // Adjustable Split-Screen Divider when 2 windows are tiled side-by-side on a flat screen
                val hinge = displayState.hingeGeometryDp
                val showSplitDivider = (hinge == null || !hinge.isSeparating) &&
                    (layoutMode == WindowLayoutMode.SIDE_BY_SIDE || layoutMode == WindowLayoutMode.FOUR_GRID) &&
                    mountedWindows.size == 2 &&
                    deskW >= 500f

                if (showSplitDivider) {
                    val leftWin = mountedWindows.minByOrNull { it.rect.x }!!
                    val dividerXDp = leftWin.rect.x + leftWin.rect.width
                    val dividerXPx = with(LocalDensity.current) { dividerXDp.dp.toPx() }.roundToInt()
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(dividerXPx - 4, 8) }
                            .width(12.dp)
                            .height((deskH - 16f).coerceAtLeast(40f).dp)
                            .zIndex(OVERLAY_Z)
                            .semantics { contentDescription = "Resize split screen divider" }
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                RoundedCornerShape(6.dp)
                            )
                            .pointerInput(deskW) {
                                detectHorizontalDragGestures(
                                    onDragEnd = { viewModel.finishSplitRatioAdjust() },
                                    onDragCancel = { viewModel.finishSplitRatioAdjust() },
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        val dxDp = dragAmount / density
                                        val deltaRatio = dxDp / deskW.coerceAtLeast(1f)
                                        viewModel.updateSplitRatio(viewModel.splitRatio.value + deltaRatio)
                                    }
                                )
                            }
                    )
                }

                // Snap Preview Overlay while Dragging Near Edges
                snapPreview?.let { preview ->
                    val px = with(LocalDensity.current) { preview.rect.x.dp.toPx() }.roundToInt()
                    val py = with(LocalDensity.current) { preview.rect.y.dp.toPx() }.roundToInt()
                    Surface(
                        modifier = Modifier
                            .offset { IntOffset(px, py) }
                            .width(preview.rect.width.dp)
                            .height(preview.rect.height.dp)
                            .zIndex(OVERLAY_Z + 1f),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = preview.label,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                snapAssist?.let { st ->
                    SnapAssistOverlay(
                        state = st,
                        windows = windows,
                        zoneRect = { z -> viewModel.snapZoneRect(st.layout, z) },
                        iconFor = { appIconFor(it) },
                        onPick = { viewModel.snapAssistPick(it) },
                        onDismiss = { viewModel.dismissSnapAssist() },
                        modifier = Modifier.zIndex(OVERLAY_Z + 4f)
                    )
                }
                // Minimize animation: a window that was on screen and is now minimized is unmounted at once (its
                // content is released), so a light "ghost" of its frame shrinks toward the taskbar in its place.
                val motionOn = remember { com.folddesk.os.windowmanager.WindowMotion.enabled(context) }
                var lastMounted by remember { mutableStateOf<List<com.folddesk.os.windowmanager.DesktopWindow>>(emptyList()) }
                val minimizing = remember { androidx.compose.runtime.mutableStateMapOf<String, com.folddesk.os.windowmanager.DesktopWindow>() }
                LaunchedEffect(mountedWindows) {
                    val nowIds = mountedWindows.map { it.id }.toSet()
                    if (motionOn) lastMounted.filter { old ->
                        old.id !in nowIds && windows.any { it.id == old.id && it.isMinimized }
                    }.forEach { minimizing[it.id] = it }
                    lastMounted = mountedWindows
                }
                minimizing.values.toList().forEach { ghost ->
                    key("minimize-" + ghost.id) {
                        MinimizeGhost(ghost, onDone = { minimizing.remove(ghost.id) })
                    }
                }
                // B06 & B07 Fix: Mount ONLY ACTIVE & VISIBLE windows with stable key(win.id)!
                val activeId = viewModel.activeWindowId()
                mountedWindows.forEach { win ->
                    key(win.id) {
                        DesktopWindowFrame(
                            window = win,
                            isActive = win.id == activeId,
                            icon = appIconFor(win.appType),
                            isTouchMode = isTouchMode,
                            onFocus = { viewModel.focusWindow(win.id) },
                            onMove = { dx, dy -> viewModel.moveWindow(win.id, dx, dy) },
                            onMoveStart = { gx, gy -> viewModel.beginMoveWindow(win.id, gx, gy) },
                            onMoveEnd = { viewModel.finishMoveWindow(win.id) },
                            onResize = { edges, dx, dy -> viewModel.resizeWindow(win.id, edges, dx, dy) },
                            onResizeEnd = { viewModel.finishResizeWindow(win.id) },
                            onMinimize = { viewModel.minimizeWindow(win.id) },
                            onToggleMaximize = { viewModel.toggleMaximizeWindow(win.id) },
                            onClose = { viewModel.closeWindow(win.id) },
                            onSnapToZone = { layout, zone -> viewModel.snapWindowToZone(win.id, layout, zone) }
                        ) {
                            when (win.appType) {
                                InternalAppType.FILE_MANAGER -> com.folddesk.os.files.ExplorerWindow(
                                    authorizedTreeUri = preferences.safTreeUri,
                                    payload = win.payload,
                                    fileRepository = viewModel.fileRepository,
                                    onPayloadChange = { t -> viewModel.updateWindowPayload(win.id, t) },
                                    onOpenFile = { uri, name, mime -> viewModel.openFileWithDefault(uri, name, mime) },
                                    onStatusMessage = { viewModel.pushNotification(it) },
                                    storageLocations = remember(storageLocationsVersion, drives) { viewModel.storageLocations() },
                                    onRequestFolderGrant = onRequestFolderGrant,
                                    onOpenExternalDrive = { cap ->
                                        val d = viewModel.driveFor(cap.volumeId, cap.label)
                                        val intent = d?.let { viewModel.openDrive(it) }
                                        if (intent != null) onRequestDriveAccess(intent) else if (d == null) onRequestAddLocation()
                                    },
                                    onEjectDrive = { cap ->
                                        viewModel.driveFor(cap.volumeId, cap.label)?.let { viewModel.requestPrepareToRemove(it) }
                                            ?: viewModel.pushNotification("${cap.label} is no longer attached.")
                                    },
                                    onOpenInNewWindow = { root, segs ->
                                        viewModel.openWindow(InternalAppType.FILE_MANAGER,
                                            payload = com.folddesk.os.windowmanager.WindowPayload(leftRootUri = root, leftPanePath = segs))
                                    },
                                    onReleaseLocation = { viewModel.releaseLocation(it) },
                                    driveAccounts = driveAccounts,
                                    driveClient = viewModel.driveClient,
                                    onConnectGoogleDrive = onConnectGoogleDrive,
                                    onDisconnectGoogleDrive = { viewModel.disconnectGoogleDrive(it) },
                                    oneDriveAccounts = oneDriveAccounts,
                                    oneDriveClient = viewModel.oneDriveClient,
                                    onDisconnectOneDrive = { viewModel.disconnectOneDrive(it) },
                                    onOpenGallery = { viewModel.openGallery() },
                                    onOpenPhoneTrash = { viewModel.openPhoneTrash() },
                                    onOpenGalleryTrash = { viewModel.openGalleryTrash() },
                                    appsThatOpen = { viewModel.integrationManager.appsThatOpen(it) },
                                    onOpenInPopup = { uri, mime, pkg ->
                                        val r = viewModel.integrationManager.openUriInApp(uri, mime, pkg, popup = true)
                                        viewModel.pushNotification(r.message)
                                    }
                                )
                                InternalAppType.DOCUMENT_VIEWER -> DocumentViewerWindow(
                                    payload = win.payload,
                                    fileRepository = viewModel.fileRepository,
                                    integrationManager = viewModel.integrationManager,
                                    onPayloadChange = { t -> viewModel.updateWindowPayload(win.id, t) },
                                    onRequestPickFile = onRequestPickFileForViewer,
                                    onStatusMessage = { viewModel.pushNotification(it) }
                                )
                                InternalAppType.TEXT_EDITOR -> TextEditorWindow(
                                    windowId = win.id,
                                    payload = win.payload,
                                    dao = viewModel.database.editorDocumentDao(),
                                    saveCoordinator = viewModel.editorSaveCoordinator,
                                    fileRepository = viewModel.fileRepository,
                                    integrationManager = viewModel.integrationManager,
                                    saveSignal = viewModel.saveSignal,
                                    onPersistAtomically = { doc, expRev, gen ->
                                        viewModel.persistEditorDraftAtomically(doc, expRev, gen)
                                    },
                                    onLaunchBackgroundFlush = { doc, expRev, gen ->
                                        viewModel.launchEditorBackgroundFlush(doc, expRev, gen)
                                    },
                                    onPayloadChange = { t -> viewModel.updateWindowPayload(win.id, t) },
                                    onExportDocument = onRequestExportDocument,
                                    onStatusMessage = { viewModel.pushNotification(it) }
                                )
                                InternalAppType.WEB_BROWSER,
                                InternalAppType.CUSTOM_WEB_APP -> BrowserWindow(
                                    payload = win.payload,
                                    isWindowVisible = true,
                                    browserDao = viewModel.database.browserDao(),
                                    securityManager = viewModel.securityManager,
                                    integrationManager = viewModel.integrationManager,
                                    onPayloadChange = { t -> viewModel.updateWindowPayload(win.id, t) },
                                    onStatusMessage = { viewModel.pushNotification(it) }
                                )
                                InternalAppType.CALCULATOR -> CalculatorWindow(
                                    payload = win.payload,
                                    onPayloadChange = { t -> viewModel.updateWindowPayload(win.id, t) },
                                    onStatusMessage = { viewModel.pushNotification(it) }
                                )
                                InternalAppType.NOTES -> NotesWindow(
                                    windowId = win.id,
                                    payload = win.payload,
                                    noteDao = viewModel.database.noteDao(),
                                    saveSignal = viewModel.saveSignal,
                                    onPersistNoteConfirmed = { note -> viewModel.persistNoteConfirmed(note) },
                                    onPersistNoteBackground = { note -> viewModel.persistNoteBackground(note) },
                                    onPayloadChange = { t -> viewModel.updateWindowPayload(win.id, t) },
                                    onStatusMessage = { viewModel.pushNotification(it) }
                                )
                                InternalAppType.TASKS -> TasksWindow(viewModel.database.taskDao())
                                InternalAppType.CALENDAR -> CalendarWindow(viewModel.database.calendarEventDao())
                                InternalAppType.CLIPBOARD -> ClipboardWindow(
                                    clipboardDao = viewModel.database.clipboardDao(),
                                    onStatusMessage = { viewModel.pushNotification(it) }
                                )
                                InternalAppType.SCRATCHPAD -> ScratchpadWindow(
                                    payload = win.payload,
                                    onPayloadChange = { t -> viewModel.updateWindowPayload(win.id, t) }
                                )
                                InternalAppType.APP_LAUNCHER -> AppLauncherWindow(
                                    repository = viewModel.appLauncherRepository,
                                    integrationManager = viewModel.integrationManager,
                                    onStatusMessage = { viewModel.pushNotification(it) }
                                )
                                InternalAppType.WEB_APP_MANAGER -> WebAppManagerWindow(
                                    repository = viewModel.webAppRepository,
                                    securityManager = viewModel.securityManager,
                                    integrationManager = viewModel.integrationManager,
                                    onLaunchWebAppWindow = { app -> viewModel.openCustomWebApp(app) },
                                    onStatusMessage = { viewModel.pushNotification(it) }
                                )
                                InternalAppType.SETTINGS -> SettingsWindow(
                                    preferences = preferences,
                                    displayState = displayState,
                                    workspaces = workspaces,
                                    pinnedApps = pinnedRefs.mapNotNull { (it as? AppRef.Tool)?.type },
                                    securityManager = viewModel.securityManager,
                                    integrationManager = viewModel.integrationManager,
                                    onSetThemeMode = { viewModel.setThemeMode(it) },
                                    onSetWallpaperPreset = { viewModel.setWallpaperPreset(it) },
                                    onPickCustomWallpaper = onRequestPickWallpaper,
                                    onSetImmersiveMode = { viewModel.setImmersiveMode(it) },
                                    onSetShowDesktopIcons = { viewModel.setShowDesktopIcons(it) },
                                    onSetAutoHideShortcuts = { viewModel.setAutoHideShortcuts(it) },
                                    onSetCompactShortcuts = { viewModel.setCompactShortcuts(it) },
                                    onSetShortcutIconSize = { viewModel.setShortcutIconSize(it) },
                                    onSetInputUiMode = { viewModel.setInputUiMode(it) },
                                    onSetUiScale = { viewModel.setUiScale(it) },
                                    onSetAutoHideTaskbar = { viewModel.setAutoHideTaskbar(it) },
                                    onSetReopenWindowsAtStart = { viewModel.setReopenWindowsAtStart(it) },
                                    onTogglePinnedApp = { type ->
                                        val ref = AppRef.Tool(type)
                                        if (pinnedRefs.any { it.key == ref.key }) viewModel.unpinFromTaskbar(ref) else viewModel.pinToTaskbar(ref)
                                    },
                                    onSelectWorkspace = { viewModel.switchWorkspace(it) },
                                    onCreateWorkspace = { name, desc -> viewModel.createWorkspace(name, desc) },
                                    onDeleteWorkspace = { viewModel.deleteWorkspace(it) },
                                    onStatusMessage = { viewModel.pushNotification(it) },
                                    onOpenDefaultApps = { showDefaultApps = true },
                                    onOpenAddApps = { showAddAppDialog = true },
                                    onSetShellStyle = { viewModel.setShellStyle(it) },
                                    onExportBackup = onExportBackup,
                                    onImportBackup = onImportBackup,
                                    onReportBug = { startBugReport() }
                                )
                            }
                        }
                    }
                }

                // Adaptive Start Menu Overlay (Unified Search + IME-safe)
                if (showStartMenu) AboveAppsOrInline(onDismiss = { showStartMenu = false }) {
                    // Tap outside Start to close it, like Windows.
                    Box(Modifier.fillMaxSize().zIndex(OVERLAY_Z + 1f).clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) { showStartMenu = false })
                    StartMenuOverlay(
                        deskWidthDp = deskW,
                        deskHeightDp = deskH,
                        recentApps = recentApps,
                        favoriteApps = favoriteRefs,
                        onLaunchApp = { ref ->
                            viewModel.launchApp(ref)
                            showStartMenu = false
                        },
                        onToggleFavorite = { viewModel.toggleFavorite(it) },
                        onAddToDesktop = { viewModel.addToDesktop(it) },
                        pinnedApps = pinnedRefs,
                        onTogglePin = { ref ->
                            if (pinnedRefs.any { it.key == ref.key }) viewModel.unpinFromTaskbar(ref) else viewModel.pinToTaskbar(ref)
                        },
                        notes = allNotes,
                        documents = allDocuments,
                        installedApps = installedApps,
                        onSearchAuthorizedFiles = { q -> viewModel.searchAuthorizedFiles(q) },
                        onOpenTool = { app ->
                            viewModel.openWindow(app)
                            showStartMenu = false
                        },
                        onOpenDocument = { doc ->
                            viewModel.openSavedDocument(doc)
                            showStartMenu = false
                        },
                        onOpenNote = { note ->
                            viewModel.openSavedNote(note)
                            showStartMenu = false
                        },
                        onOpenFile = { uri, name, mime ->
                            viewModel.openFileWithDefault(uri, name, mime)
                            showStartMenu = false
                        },
                        iconProvider = ::appIconFor,
                        modifier = Modifier.align(Alignment.BottomStart).zIndex(OVERLAY_Z + 2f),
                        onReportBug = { startBugReport() }
                    )
                }

                com.folddesk.os.support.UpdateBanner(Modifier.align(Alignment.TopCenter).zIndex(OVERLAY_Z + 3f))

                if (showWidgets) {
                    // Tap outside to close, like Windows.
                    Box(Modifier.fillMaxSize().zIndex(OVERLAY_Z + 1f).clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) { showWidgets = false })
                    WidgetsPanel(
                        weather = weather,
                        batteryPct = batteryPct,
                        isCharging = isCharging,
                        onChangeCity = { showWidgets = false; showWeatherDialog = true },
                        onClose = { showWidgets = false },
                        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                            .width((deskW - 20f).coerceIn(260f, 380f).dp)
                            .heightIn(max = (deskH - 20f).coerceAtLeast(240f).dp)
                            .zIndex(OVERLAY_Z + 2f)
                    )
                }

                if (showWeatherDialog) {
                    WeatherCityDialog(
                        current = preferences.weatherCity,
                        onSave = { viewModel.setWeatherCity(it); showWeatherDialog = false },
                        onDismiss = { showWeatherDialog = false }
                    )
                }

                if (showSearch) {
                    UniversalSearchOverlay(
                        installedApps = installedApps,
                        desktops = workspaces.map { it.id to it.name },
                        notes = allNotes,
                        documents = allDocuments,
                        onSearchFiles = { q -> viewModel.searchAuthorizedFiles(q) },
                        onOpen = { hit ->
                            when (hit) {
                                is SearchHit.App -> viewModel.launchApp(hit.ref)
                                is SearchHit.Note -> viewModel.openSavedNote(hit.note)
                                is SearchHit.Document -> viewModel.openSavedDocument(hit.doc)
                                is SearchHit.File ->
                                    if (hit.item.isDirectory) viewModel.openFolderApp()
                                    else viewModel.openFileWithDefault(hit.item.uri, hit.item.name, hit.item.mimeType)
                                is SearchHit.Desktop -> viewModel.switchWorkspace(hit.id)
                                is SearchHit.Calculation -> viewModel.copyToClipboard("Result", hit.result)
                                is SearchHit.Web -> viewModel.openWebSearch(hit.query)
                                is SearchHit.Action -> when (hit.action) {
                                    SearchAction.SETTINGS, SearchAction.STYLE, SearchAction.BACKUP ->
                                        viewModel.openWindow(InternalAppType.SETTINGS)
                                    SearchAction.TASK_VIEW -> {
                                        viewModel.refreshWorkspaceSnapshots()
                                        showTaskView = true
                                    }
                                    SearchAction.NEW_DESKTOP -> viewModel.createDesktop()
                                    SearchAction.WALLPAPER -> showWallpaperPicker = true
                                    SearchAction.DARK_MODE -> {
                                        val dark = preferences.themeMode == ThemeMode.DARK ||
                                            (preferences.themeMode == ThemeMode.SYSTEM && systemIsDark)
                                        viewModel.setThemeMode(if (dark) ThemeMode.LIGHT else ThemeMode.DARK)
                                    }
                                    SearchAction.SIDE_BY_SIDE ->
                                        viewModel.arrangeLayoutWithFeedback(WindowLayoutMode.SIDE_BY_SIDE, "side by side")
                                    SearchAction.GRID ->
                                        viewModel.arrangeLayoutWithFeedback(WindowLayoutMode.FOUR_GRID, "in a grid")
                                    SearchAction.CASCADE ->
                                        viewModel.arrangeLayoutWithFeedback(WindowLayoutMode.CASCADE, "in a cascade")
                                }
                            }
                        },
                        onDismiss = { showSearch = false },
                        modifier = Modifier.zIndex(OVERLAY_Z + 6f)
                    )
                }

                altTab?.let { (ids, index) ->
                    AltTabOverlay(
                        windows = ids.mapNotNull { id -> windows.find { it.id == id } },
                        highlighted = index,
                        iconFor = { appIconFor(it) },
                        onHighlight = { viewModel.altTabHighlight(it) },
                        onPick = { viewModel.altTabHighlight(it); viewModel.altTabCommit() },
                        onDismiss = { viewModel.altTabCancel() },
                        modifier = Modifier.zIndex(OVERLAY_Z + 7f)
                    )
                }

                if (showTaskView) {
                    TaskViewOverlay(
                        windows = windows,
                        activeWindowId = viewModel.activeWindowId(),
                        desktops = workspaces.mapNotNull { w -> workspaceSnapshots.find { it.workspace.id == w.id }?.copy(workspace = w) ?: WorkspacePreviewSnapshot(w, emptyList(), 0) },
                        activeDesktopId = preferences.activeWorkspaceId,
                        wallpaper = wallpaperBrush,
                        onFocusWindow = { viewModel.focusWindow(it) },
                        onCloseWindow = { viewModel.closeWindow(it) },
                        onMoveWindowToDesktop = { w, d -> viewModel.moveWindowToDesktop(w, d) },
                        onSwitchDesktop = { viewModel.switchWorkspace(it) },
                        onNewDesktop = {
                            viewModel.createDesktop()
                            showTaskView = false
                        },
                        onRenameDesktop = { id, name -> viewModel.renameDesktop(id, name) },
                        onMoveDesktop = { id, d -> viewModel.moveDesktop(id, d) },
                        onDeleteDesktop = { viewModel.deleteDesktop(it) },
                        onDismiss = { showTaskView = false },
                        onArrange = { mode, label -> viewModel.arrangeLayoutWithFeedback(mode, label); showTaskView = false },
                        popupApps = popupPackages.map { AppRef.Android(it) },
                        installedApps = installedApps,
                        onFocusPopupApp = { viewModel.focusPopupApp(it) },
                        onForgetPopupApp = { viewModel.forgetPopupApp(it) },
                        modifier = Modifier.zIndex(OVERLAY_Z + 5f)
                    )
                }

                // External storage panel (bottom-left): open or eject attached drives.
                if (showDrivesPanel && drives.isNotEmpty()) {
                    Surface(
                        tonalElevation = 12.dp,
                        shadowElevation = 12.dp,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                            .width(320.dp)
                            .zIndex(OVERLAY_Z + 2f)
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("External storage", style = MaterialTheme.typography.titleSmall)
                            drives.forEach { d ->
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(8.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(d.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(if (d.readOnly) "Connected (read-only)" else "Connected", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(
                                            onClick = {
                                                showDrivesPanel = false
                                                viewModel.openDrive(d)?.let(onRequestDriveAccess)
                                            },
                                            modifier = Modifier.semantics { contentDescription = "Open ${d.label}" }
                                        ) { Text("Open") }
                                        TextButton(
                                            onClick = {
                                                showDrivesPanel = false
                                                viewModel.requestPrepareToRemove(d)
                                            },
                                            modifier = Modifier.semantics { contentDescription = "Prepare to remove ${d.label}" }
                                        ) {
                                            Icon(Icons.Default.Eject, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Prepare to remove")
                                        }
                                    }
                                }
                            }
                            Text(
                                "FoldDesk stops using the drive and ejects it itself when Shizuku runs; otherwise Android unmounts it on its storage page.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Notification center: anchored to the PHYSICAL bottom-right of the desktop area, which already ends
                // above the taskbar and inside the system bars, display cutout and keyboard (also in right-to-left
                // languages, as requested). A transparent layer behind it closes it on an outside tap; the taskbar
                // stays usable, so the bell closes it too. Back and Escape close it as well.
                if (showNotifications) AboveAppsOrInline(onDismiss = { showNotifications = false }) {
                    androidx.activity.compose.BackHandler { showNotifications = false }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .zIndex(OVERLAY_Z + 1.5f)
                            .testTag(NOTIFICATION_SCRIM_TAG)
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClickLabel = "Close notifications"
                            ) { showNotifications = false }
                    )
                    val phoneListener = remember { com.folddesk.os.system.PhoneNotificationListener.isAvailable(context) }
                    NotificationCenterPanel(
                        messages = notifications,
                        widthDp = NotificationPanelLayout.widthDp(deskW),
                        maxHeightDp = NotificationPanelLayout.maxHeightDp(deskH),
                        onDismiss = { viewModel.dismissNotification(it) },
                        onClearAll = { viewModel.clearNotifications() },
                        onClose = { showNotifications = false },
                        phoneSection = if (phoneListener) ({ com.folddesk.os.system.PhoneNotificationsSection() }) else null,
                        modifier = Modifier
                            .align(androidx.compose.ui.AbsoluteAlignment.BottomRight)
                            .padding(NotificationPanelLayout.MARGIN.dp)
                            .zIndex(OVERLAY_Z + 2f)
                    )
                }

                // Quick settings (Wi-Fi, volume, brightness...), opened from the tray icons
                if (showQuickSettings) AboveAppsOrInline(onDismiss = { showQuickSettings = false }) {
                    if (LocalAboveApps.current.enabled) Box(Modifier.fillMaxSize().clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null, onClickLabel = "Close quick settings"
                    ) { showQuickSettings = false })
                    Surface(
                        tonalElevation = 12.dp,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                            .width((deskW - 20f).coerceIn(260f, 380f).dp)
                            .zIndex(OVERLAY_Z + 2f)
                    ) {
                        com.folddesk.os.system.QuickSettingsPanel(
                            status = systemStatus,
                            batteryPct = batteryPct,
                            isCharging = isCharging,
                            onClose = { showQuickSettings = false },
                            launchInPopup = { viewModel.integrationManager.startInPopup(it) },
                            isDark = preferences.themeMode == ThemeMode.DARK || (preferences.themeMode == ThemeMode.SYSTEM && systemIsDark),
                            onToggleDark = {
                                val dark = preferences.themeMode == ThemeMode.DARK || (preferences.themeMode == ThemeMode.SYSTEM && systemIsDark)
                                viewModel.setThemeMode(if (dark) ThemeMode.LIGHT else ThemeMode.DARK)
                            }
                        )
                    }
                }
            }

            // Bottom Adaptive Taskbar (supports optional auto-hide)
            if (!preferences.autoHideTaskbar || taskbarRevealed) Box(
                Modifier.onGloballyPositioned { taskbarTopPx = it.positionInWindow().y }
            ) {
                DesktopTaskbar(
                    formFactor = displayState.formFactor,
                    availableWidthDp = displayState.widthDp,
                    isTouchMode = isTouchMode,
                    pinnedApps = pinnedRefs,
                    runningApps = popupPackages.map { AppRef.Android(it) },
                    onPin = { viewModel.pinToTaskbar(it) },
                    onForgetRunning = { (it as? AppRef.Android)?.let { a -> viewModel.forgetPopupApp(a.packageName) } },
                    installedApps = installedApps,
                    onLaunchPinned = { viewModel.taskbarActivate(it) },
                    onNewWindow = { viewModel.launchApp(it, popup = true) },
                    onLaunchFullScreen = { viewModel.launchApp(it, popup = false) },
                    onFillDesktop = { (it as? AppRef.Android)?.let { a -> viewModel.showAndroidAppFillingDesktop(a.packageName) } },
                    onDefaultSize = { (it as? AppRef.Android)?.let { a -> viewModel.showAndroidAppDefaultSize(a.packageName) } },
                    onWindowPreset = { ref, p -> (ref as? AppRef.Android)?.let { a -> viewModel.showAndroidAppPreset(a.packageName, p) } },
                    recentApps = recentPackages.map { AppRef.Android(it) },
                    onHideRecent = { (it as? AppRef.Android)?.let { a -> com.folddesk.os.taskbar.RecentApps.hide(a.packageName) } },
                    onUnpin = { viewModel.unpinFromTaskbar(it) },
                    onMovePinned = { ref, d -> viewModel.movePinned(ref, d) },
                    driveLabels = drives.map { it.label },
                    onToggleDrives = {
                        showDrivesPanel = !showDrivesPanel
                        showStartMenu = false
                        showNotifications = false
                    },
                    pinDropHover = pinDropHover,
                    onOpenTaskView = {
                        viewModel.refreshWorkspaceSnapshots()
                        showTaskView = !showTaskView
                        showStartMenu = false
                    },
                    centered = false,
                    weather = weather,
                    onWeatherClick = {
                        showWidgets = !showWidgets
                        showStartMenu = false
                        showNotifications = false
                        showQuickSettings = false
                    },
                    onOpenSearch = { showSearch = true; showStartMenu = false },
                    windows = windows,
                    activeWindowId = viewModel.activeWindowId(),
                    totalPages = totalPages,
                    workspaceName = activeWorkspace?.name ?: "Workspace",
                    timeLabel = timeLabel,
                    dateLabel = dateLabel,
                    batteryPct = batteryPct,
                    isCharging = isCharging,
                    notificationCount = notifications.size + phoneNotifications.size,
                    netKind = systemStatus.net,
                    volumeMuted = systemStatus.muted,
                    onToggleQuickSettings = {
                        showQuickSettings = !showQuickSettings
                        showNotifications = false
                        showStartMenu = false
                    },
                    onToggleStartMenu = {
                        if (!showStartMenu && !aboveAppsAllowed) viewModel.explainPopupsStayOnTopOnce()
                        showStartMenu = !showStartMenu
                        showNotifications = false
                    },
                    onQuickLaunch = { viewModel.openWindow(it) },
                    onClickWindowTab = { win ->
                        if (!win.isMinimized && win.pageIndex == activePage && win.id == viewModel.activeWindowId()) {
                            viewModel.minimizeWindow(win.id)
                        } else {
                            viewModel.focusWindow(win.id)
                        }
                    },
                    onOpenWorkspaceSwitcher = {
                        viewModel.refreshWorkspaceSnapshots()
                        showWorkspaceSwitcher = true
                    },
                    onPreviousDesktop = { viewModel.switchDesktopBy(-1) },
                    onNextDesktop = { viewModel.switchDesktopBy(1) },
                    onToggleNotificationPanel = {
                        showNotifications = !showNotifications
                        showQuickSettings = false
                        showStartMenu = false
                    }
                )
            }
        }

        if (showWorkspaceSwitcher) {
            VisualWorkspaceSwitcherDialog(
                activeWorkspaceId = preferences.activeWorkspaceId,
                snapshots = workspaces.mapNotNull { w -> workspaceSnapshots.find { it.workspace.id == w.id }?.copy(workspace = w) ?: WorkspacePreviewSnapshot(w, emptyList(), 0) },
                onSelectWorkspace = { viewModel.switchWorkspace(it) },
                onDeleteDesktop = { viewModel.deleteDesktop(it) },
                onMoveDesktop = { id, d -> viewModel.moveDesktop(id, d) },
                onCreateDesktop = {
                    viewModel.createDesktop()
                    showWorkspaceSwitcher = false
                },
                onDismiss = { showWorkspaceSwitcher = false }
            )
        }

        if (showWallpaperPicker) {
            WallpaperPickerDialog(
                currentPreset = preferences.wallpaperPreset,
                hasCustomPhoto = preferences.customWallpaperUri != null,
                onPickPreset = { viewModel.setWallpaperPreset(it) },
                onPickPhoto = {
                    showWallpaperPicker = false
                    onRequestPickWallpaper()
                },
                onDismiss = { showWallpaperPicker = false }
            )
        }

        if (showAddAppDialog) {
            AddAppToDesktopDialog(
                installedApps = installedApps,
                onDesktop = desktopItems,
                labelFor = { viewModel.labelFor(it) },
                onAdd = { viewModel.addToDesktop(it) },
                onRemove = { viewModel.removeFromDesktop(it) },
                onDismiss = { showAddAppDialog = false }
            )
        }

        if (showDefaultApps) {
            DefaultAppsDialog(
                handlers = remember(preferences.defaultHandlersRaw) { viewModel.defaultHandlers() },
                appsFor = { category ->
                    if (category == FileCategory.FOLDER) installedApps.map { it.packageName to it.label }
                    else viewModel.integrationManager.appsThatOpen(category.sampleMime)
                },
                androidAppsAsPopup = preferences.androidAppsAsPopup,
                onSetPopup = { viewModel.setAndroidAppsAsPopup(it) },
                onSetHandler = { cat, handler -> viewModel.setDefaultHandler(cat, handler) },
                onDismiss = { showDefaultApps = false }
            )
        }

        val removalSheet by viewModel.removalSheet.collectAsState()
        removalSheet?.let { sheet ->
            PrepareToRemoveDialog(
                sheet = sheet,
                onConfirm = { viewModel.confirmPrepareToRemove() },
                onDismiss = { viewModel.dismissPrepareToRemove() },
                onManual = { viewModel.openManualRemoval() },
                onOpenShizuku = { viewModel.openShizuku() },
                onSetupDirect = { viewModel.openDirectEjectSetup() }
            )
        }
        val directSetup by viewModel.directEjectSetup.collectAsState()
        directSetup?.let { setup ->
            DirectEjectSetupDialog(
                setup = setup,
                onOpenSettings = { viewModel.openWirelessDebuggingSettings() },
                onPair = { code, port -> viewModel.pairDirectEject(code, port) },
                onForget = { viewModel.forgetDirectEject() },
                onDismiss = { viewModel.closeDirectEjectSetup() }
            )
        }

        val keyGuideOpen by com.folddesk.os.support.KeyChangeGuide.open.collectAsState()
        if (keyGuideOpen) {
            com.folddesk.os.support.KeyChangeDialog(
                onSaveBackup = onExportBackup,
                onDismiss = { com.folddesk.os.support.KeyChangeGuide.open.value = false }
            )
        }

        bugDraft?.let { d ->
            com.folddesk.os.support.BugReportDialog(d) { com.folddesk.os.support.BugReporter.draft.value = null }
        }

        pendingCrash?.let { crash ->
            com.folddesk.os.support.CrashReportDialog(
                crashReport = crash,
                onSend = {
                    com.folddesk.os.support.BugReporter.clearCrash(context)
                    pendingCrash = null
                    supportScope.launch {
                        val r = runCatching { com.folddesk.os.support.BugReportChat.send(context, crash, null) }.getOrNull()
                        if (r?.route == com.folddesk.os.support.BugReportChat.Route.CHAT) {
                            android.widget.Toast.makeText(context, com.folddesk.os.support.BugReportChat.afterSendMessage(0, 0), android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                },
                onDismiss = {
                    com.folddesk.os.support.BugReporter.clearCrash(context)
                    pendingCrash = null
                }
            )
        }

        if (showWindowOverview) {
            WindowOverviewDialog(
                windows = windows,
                onFocusWindow = { viewModel.focusWindow(it) },
                onCloseWindow = { viewModel.closeWindow(it) },
                onDismiss = { showWindowOverview = false }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DesktopAppTile(
    ref: AppRef,
    label: String,
    installedApps: List<InstalledAppInfo>,
    iconSizeDp: Int,
    isFavorite: Boolean,
    isPinned: Boolean,
    onOpen: () -> Unit,
    onOpenFullScreen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePin: () -> Unit,
    onRemove: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    // Dragging the icon closes its long-press menu (like a phone home screen).
    val dragging = LocalDesktopIconDragging.current
    LaunchedEffect(dragging) { if (dragging) menuOpen = false }
    val win11Tile = com.folddesk.os.ui.theme.isWin11Style(com.folddesk.os.ui.theme.LocalShellStyle.current)
    Box {
        DesktopTileFrame(
            label = label,
            iconSizeDp = iconSizeDp,
            onClick = onOpen,
            onLongClick = { menuOpen = true }
        ) {
            AppRefIcon(
                ref, installedApps,
                (iconSizeDp * (if (win11Tile) 0.95f else 0.75f)).dp,
                tint = if (win11Tile) win11TintFor(ref.key) else Color(0xFFE2E8F0)
            )
        }
        DropdownMenu(expanded = menuOpen && !dragging, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(if (ref is AppRef.Android) "Open in pop-up view" else "Open") },
                onClick = { menuOpen = false; onOpen() }
            )
            if (ref is AppRef.Android) {
                DropdownMenuItem(text = { Text("Open full screen") }, onClick = { menuOpen = false; onOpenFullScreen() })
            }
            DropdownMenuItem(
                text = { Text(if (isFavorite) "Remove from Start favourites" else "Add to Start favourites") },
                onClick = { menuOpen = false; onToggleFavorite() }
            )
            DropdownMenuItem(
                text = { Text(if (isPinned) "Unpin from taskbar" else "Pin to taskbar") },
                onClick = { menuOpen = false; onTogglePin() }
            )
            DropdownMenuItem(text = { Text("Remove from desktop") }, onClick = { menuOpen = false; onRemove() })
        }
    }
}

@Composable
private fun DesktopDriveTile(label: String, iconSizeDp: Int, onOpen: () -> Unit, onEject: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    // Dragging the icon closes its long-press menu (like a phone home screen).
    val dragging = LocalDesktopIconDragging.current
    LaunchedEffect(dragging) { if (dragging) menuOpen = false }
    Box {
        DesktopTileFrame(label = label, iconSizeDp = iconSizeDp, onClick = onOpen, onLongClick = { menuOpen = true }) {
            Icon(Icons.Default.Usb, contentDescription = null, tint = Color(0xFF93C5FD), modifier = Modifier.size((iconSizeDp * 0.75f).dp))
        }
        DropdownMenu(expanded = menuOpen && !dragging, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(text = { Text("Open") }, onClick = { menuOpen = false; onOpen() })
            DropdownMenuItem(text = { Text("Prepare to remove…") }, onClick = { menuOpen = false; onEject() })
        }
    }
}

@Composable
private fun DesktopAddTile(iconSizeDp: Int, onClick: () -> Unit) {
    DesktopTileFrame(label = "Add app", iconSizeDp = iconSizeDp, onClick = onClick, onLongClick = onClick, dashed = true) {
        Icon(Icons.Default.Add, contentDescription = null, tint = Color(0xFFE2E8F0), modifier = Modifier.size((iconSizeDp * 0.75f).dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DesktopTileFrame(
    label: String,
    iconSizeDp: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    dashed: Boolean = false,
    icon: @Composable () -> Unit
) {
    val boxSize = (iconSizeDp + 18).dp
    val win11 = com.folddesk.os.ui.theme.isWin11Style(com.folddesk.os.ui.theme.LocalShellStyle.current)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "App options")
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(boxSize)
                .then(
                    if (win11 && !dashed) Modifier
                    else Modifier
                        .background(Color(0xFF0F172A).copy(alpha = if (dashed) 0.25f else 0.55f), RoundedCornerShape(12.dp))
                        .border(1.dp, Color.White.copy(alpha = if (dashed) 0.35f else 0.18f), RoundedCornerShape(12.dp))
                ),
            contentAlignment = Alignment.Center
        ) {
            icon()
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = label,
            color = Color.White,
            style = if (win11) MaterialTheme.typography.labelSmall.copy(
                shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.75f), androidx.compose.ui.geometry.Offset(0f, 1.5f), 4f)
            ) else MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Decodes a gallery wallpaper at roughly screen resolution. Decoding a 50-200 MP camera photo at full size
 * needs hundreds of MB and crashed the app with OutOfMemoryError.
 */
private fun decodeWallpaperSampled(context: Context, uri: Uri): Bitmap? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val metrics = context.resources.displayMetrics
    val target = maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1080)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
}

private fun readBatteryInfo(context: Context): Pair<Int, Boolean> {
    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
    return Pair(pct, charging)
}

/**
 * Window z-order grows by one on every focus and is saved between sessions, so after enough use windows
 * reached the old fixed overlay values (8500-9999) and covered the Start menu and notification panel.
 * Keep overlays far above any realistic window z-index.
 */
private const val OVERLAY_Z = 1_000_000f

/** Top-bar action: icon that follows the theme, highlighted when active; long-press or hover shows its name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopBarButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    size: androidx.compose.ui.unit.Dp,
    active: Boolean = false,
    onClick: () -> Unit
) {
    androidx.compose.material3.TooltipBox(
        positionProvider = androidx.compose.material3.TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = androidx.compose.material3.rememberTooltipState()
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(size)
                .background(
                    if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    RoundedCornerShape(8.dp)
                )
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}


/** Colourful per-app tints for built-in tool icons in the Windows 11 styles (FoldDesk's own palette). */
internal fun win11TintFor(key: String): Color = when {
    key.contains("FILE", true) -> Color(0xFFF2B33D)
    key.contains("NOTE", true) -> Color(0xFF3B82F6)
    key.contains("BROWSER", true) || key.contains("WEB", true) -> Color(0xFF0EA5E9)
    key.contains("TERMINAL", true) -> Color(0xFFCBD5E1)
    key.contains("SETTING", true) -> Color(0xFF94A3B8)
    key.contains("CALC", true) -> Color(0xFF22C55E)
    else -> listOf(Color(0xFF60A5FA), Color(0xFFF472B6), Color(0xFF34D399), Color(0xFFFBBF24), Color(0xFFA78BFA))[Math.floorMod(key.hashCode(), 5)]
}

private val pinnedNumberKeys = listOf(
    Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine
)

private const val THIS_PC_KEY = "sys:this_pc"
private const val RECYCLE_BIN_KEY = "sys:recycle_bin"

/** The last desktop cell when not every icon fits: opens a list of the icons that didn't fit. */
@Composable
private fun DesktopMoreTile(count: Int, iconSizeDp: Int, items: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        DesktopTileFrame(label = "More ($count)", iconSizeDp = iconSizeDp, onClick = { open = true }, onLongClick = { open = true }) {
            Icon(Icons.Default.Apps, contentDescription = null, tint = Color.White, modifier = Modifier.size((iconSizeDp * 0.9f).dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { (label, action) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; action() })
            }
            HorizontalDivider()
            Text(
                "Tip: remove icons you don't use (long-press) to bring these back.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).then(Modifier.width(260.dp))
            )
        }
    }
}

@Composable
private fun DesktopSystemTile(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    iconSizeDp: Int,
    onOpen: () -> Unit
) {
    DesktopTileFrame(label = label, iconSizeDp = iconSizeDp, onClick = onOpen, onLongClick = onOpen) {
        // Windows 11 styles: the PC's own colour icons for This PC and Recycle Bin.
        val win11 = com.folddesk.os.ui.theme.isWin11Style(com.folddesk.os.ui.theme.LocalShellStyle.current)
        when {
            win11 && label == "This PC" -> com.folddesk.os.ui.theme.Win11ThisPcIcon((iconSizeDp * 1.05f).dp)
            win11 && label == "Recycle Bin" -> com.folddesk.os.ui.theme.Win11RecycleBinIcon((iconSizeDp * 1.05f).dp)
            else -> Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size((iconSizeDp * 0.95f).dp))
        }
    }
}

@Composable
private fun WeatherCityDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var city by remember { mutableStateOf(current) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Weather on the taskbar") },
        text = {
            Column {
                Text(
                    "Type your city. FoldDesk gets the weather from Open-Meteo using only this city name, not your location.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = city,
                    onValueChange = { city = it },
                    singleLine = true,
                    label = { Text("City, e.g. Kolkata") }
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { if (city.isNotBlank()) onSave(city) }) { Text("Save") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Light stand-in for a window being minimized: its frame and title shrink toward the taskbar and fade (WindowMotion). */
@Composable
private fun MinimizeGhost(window: com.folddesk.os.windowmanager.DesktopWindow, onDone: () -> Unit) {
    val p = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        p.animateTo(1f, androidx.compose.animation.core.tween(com.folddesk.os.windowmanager.WindowMotion.MINIMIZE_MS,
            easing = androidx.compose.animation.core.FastOutLinearInEasing))
        onDone()
    }
    val density = LocalDensity.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .offset { IntOffset(with(density) { window.rect.x.dp.roundToPx() }, with(density) { window.rect.y.dp.roundToPx() }) }
            .size(window.rect.width.dp, window.rect.height.dp)
            .zIndex(window.zIndex.toFloat())
            .graphicsLayer {
                val v = p.value
                alpha = com.folddesk.os.windowmanager.WindowMotion.minimizeAlpha(v)
                scaleX = com.folddesk.os.windowmanager.WindowMotion.minimizeScale(v); scaleY = scaleX
                translationY = com.folddesk.os.windowmanager.WindowMotion.minimizeShiftDp(v).dp.toPx()
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
            }
            .clearAndSetSemantics { }
    ) {
        Text(
            window.title, style = MaterialTheme.typography.labelLarge, maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}
