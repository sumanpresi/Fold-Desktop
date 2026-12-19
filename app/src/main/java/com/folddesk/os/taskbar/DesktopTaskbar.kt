package com.folddesk.os.taskbar

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Umbrella
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.WbCloudy
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.folddesk.os.launcher.AppRef
import com.folddesk.os.launcher.InstalledAppInfo
import com.folddesk.os.shell.AppRefIcon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.draw.clip
import com.folddesk.os.ui.theme.FoldDeskSuccess
import com.folddesk.os.ui.theme.appIconFor
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folddesk.os.foldable.ScreenFormFactor
import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.WindowLifecycleState

data class TaskbarGroupItem(
    val appType: InternalAppType,
    val windows: List<DesktopWindow>,
    val label: String,
    val hasActive: Boolean,
    val allHidden: Boolean
)

/**
 * Pure JVM-testable taskbar grouping & overflow helper.
 * Prevents taskbar overflow when 6+ windows are open or on narrow cover screens.
 */
object TaskbarLayoutPolicy {
    /**
     * How many pinned/running app icons to show in [widthDp]; the rest go in "^ More". When not all fit, one slot
     * is kept for the "^" button. Always at least one icon.
     */
    fun visibleAppCount(widthDp: Float, slotDp: Float, gapDp: Float, total: Int): Int {
        if (total <= 0) return 0
        val w = if (widthDp.isFinite()) widthDp.coerceAtLeast(0f) else 0f
        val fit = ((w + gapDp) / (slotDp + gapDp)).toInt().coerceAtLeast(1)
        return if (total <= fit) total else (fit - 1).coerceAtLeast(1)
    }

    fun shouldGroupWindows(windowCount: Int, availableWidthDp: Float): Boolean {
        return (availableWidthDp < 540f && windowCount > 3) ||
            (availableWidthDp < 780f && windowCount >= 6) ||
            windowCount >= 8
    }

    fun groupByApplication(windows: List<DesktopWindow>, activeWindowId: String?): List<TaskbarGroupItem> {
        return windows.groupBy { it.appType }.map { (type, list) ->
            val hasActive = list.any { it.id == activeWindowId && it.lifecycleState == WindowLifecycleState.ACTIVE }
            val allHidden = list.all {
                it.lifecycleState == WindowLifecycleState.MINIMIZED ||
                    it.lifecycleState == WindowLifecycleState.SUSPENDED
            }
            val suffix = if (list.size > 1) " (${list.size})" else ""
            val statePrefix = when {
                list.all { it.lifecycleState == WindowLifecycleState.SUSPENDED } -> "[Zz] "
                else -> ""
            }
            TaskbarGroupItem(
                appType = type,
                windows = list,
                label = "$statePrefix${type.defaultTitle}$suffix",
                hasActive = hasActive,
                allHidden = allHidden
            )
        }
    }

    fun formatWindowTabLabel(win: DesktopWindow, totalPages: Int): String {
        val statePrefix = when (win.lifecycleState) {
            WindowLifecycleState.SUSPENDED -> "[Zz] "
            WindowLifecycleState.BACKGROUND -> "P${win.pageIndex + 1} "
            else -> if (totalPages > 1) "P${win.pageIndex + 1} " else ""
        }
        return "$statePrefix${win.title}"
    }
}

@Composable
fun DesktopTaskbar(
    formFactor: ScreenFormFactor,
    availableWidthDp: Float,
    isTouchMode: Boolean,
    pinnedApps: List<AppRef>,
    windows: List<DesktopWindow>,
    activeWindowId: String?,
    totalPages: Int,
    workspaceName: String,
    timeLabel: String,
    dateLabel: String,
    batteryPct: Int,
    isCharging: Boolean,
    notificationCount: Int,
    onToggleStartMenu: () -> Unit,
    onQuickLaunch: (InternalAppType) -> Unit,
    onClickWindowTab: (DesktopWindow) -> Unit,
    onOpenWorkspaceSwitcher: () -> Unit,
    onToggleNotificationPanel: () -> Unit,
    onToggleQuickSettings: (() -> Unit)? = null,
    netKind: com.folddesk.os.system.NetKind = com.folddesk.os.system.NetKind.WIFI,
    volumeMuted: Boolean = false,
    onPreviousDesktop: () -> Unit = {},
    onNextDesktop: () -> Unit = {},
    installedApps: List<InstalledAppInfo> = emptyList(),
    onLaunchPinned: (AppRef) -> Unit = {},
    onNewWindow: (AppRef) -> Unit = onLaunchPinned,
    onUnpin: (AppRef) -> Unit = {},
    onMovePinned: (AppRef, Int) -> Unit = { _, _ -> },
    driveLabels: List<String> = emptyList(),
    onToggleDrives: () -> Unit = {},
    pinDropHover: Boolean = false,
    centered: Boolean = false,
    onOpenTaskView: () -> Unit = {},
    runningApps: List<AppRef> = emptyList(),
    onPin: (AppRef) -> Unit = {},
    onForgetRunning: (AppRef) -> Unit = {},
    onLaunchFullScreen: (AppRef) -> Unit = onLaunchPinned,
    onFillDesktop: (AppRef) -> Unit = {},
    onDefaultSize: (AppRef) -> Unit = {},
    onWindowPreset: (AppRef, com.folddesk.os.androidintegration.PopupPreset) -> Unit = { _, _ -> },
    recentApps: List<AppRef> = emptyList(),
    onHideRecent: (AppRef) -> Unit = {},
    weather: com.folddesk.os.weather.WeatherInfo? = null,
    onWeatherClick: () -> Unit = {},
    onOpenSearch: () -> Unit = {}
) {
    // Windows 11 look (Suman's screenshot): weather on the left, Start + "Search" pill, colourful icons,
    // Wi-Fi / volume / battery and a two-line clock on the right.
    val win11Look = com.folddesk.os.ui.theme.isWin11Style(com.folddesk.os.ui.theme.LocalShellStyle.current)
    // Built-in apps with an open window count as running too (accent bar under the icon, "New window" in its menu).
    val runningKeys = runningApps.map { it.key }.toSet() + windows.map { AppRef.Tool(it.appType).key }
    val unpinnedRunning = runningApps.filter { r -> pinnedApps.none { it.key == r.key } }
    // Recently used Android apps (Settings › Taskbar, like farmerbb/Taskbar): after pinned and open apps, no duplicates.
    val recentOnly = recentApps.filter { r -> pinnedApps.none { it.key == r.key } && unpinnedRunning.none { it.key == r.key } }
    val compact = formFactor == ScreenFormFactor.COVER_COMPACT || availableWidthDp < 540f
    val barHeight = if (isTouchMode) 56.dp else 54.dp
    val iconBtnSize = if (isTouchMode) 36.dp else 30.dp
    val shouldGroup = TaskbarLayoutPolicy.shouldGroupWindows(windows.size, availableWidthDp)

    val chipVPad = if (isTouchMode) 7.dp else 5.dp

    @Composable
    fun WindowChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, active: Boolean, dimmed: Boolean, onClick: () -> Unit) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = when {
                active -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (dimmed) 0.35f else 0.7f)
            },
            border = BorderStroke(
                1.dp,
                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            ),
            modifier = Modifier.clickable(onClick = onClick).semantics { contentDescription = label }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = if (compact) 8.dp else 10.dp, vertical = chipVPad),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (dimmed) 0.6f else 1f)
                )
                // On the narrow (folded) screen the open windows show as icons only, as on Windows, so a
                // half-cut title never runs into the battery and clock.
                if (!compact) Spacer(Modifier.width(6.dp))
                if (!compact) Text(
                    text = label,
                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (dimmed) 0.6f else 1f),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    com.folddesk.os.ui.theme.DarkChromeIf(!pinDropHover && com.folddesk.os.ui.theme.LocalShellStyle.current == "windows11") {
Surface(
        tonalElevation = 8.dp,
        color = if (pinDropHover) MaterialTheme.colorScheme.primaryContainer else when (com.folddesk.os.ui.theme.LocalShellStyle.current) {
            "win11light" -> MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
            "windows11" -> androidx.compose.ui.graphics.Color(0xFF1B2030).copy(alpha = 0.94f)
            else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.97f)
        },
        border = if (pinDropHover) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight)
            // Swipe up on the taskbar opens Task View.
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onVerticalDrag = { change, dy ->
                        total += dy
                        if (total < -40.dp.toPx()) {
                            change.consume()
                            total = 0f
                            onOpenTaskView()
                        }
                    }
                )
            }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = if (compact) 6.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
        ) {
            // Left part: everything except the system tray. It is weighted, so Compose measures the tray first and
            // the tray (quick settings, clock, bell) always keeps its full width at the right edge. Before, on a
            // ~700 dp wide screen (unfolded, portrait) the left part used all the width and pushed the tray off.
            Row(
                modifier = Modifier.weight(1f).clipToBounds(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
            ) {
            if (win11Look) {
                WeatherChip(weather = weather, compact = compact, onClick = onWeatherClick)
            }
            // Start always sits at the far left (Suman's choice), so pinned apps get the rest of the bar.
            // Start button: filled accent pill, as in the design prototype.
            val win11Start = com.folddesk.os.ui.theme.isWin11Style(com.folddesk.os.ui.theme.LocalShellStyle.current)
            Surface(
                shape = RoundedCornerShape(if (win11Start) 6.dp else 10.dp),
                color = if (win11Start) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .semantics { contentDescription = "Start Menu" }
                    .clickable(onClick = onToggleStartMenu)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = if (isTouchMode) 9.dp else 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.GridView,
                        contentDescription = null,
                        tint = if (win11Start) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(if (win11Start) 22.dp else 18.dp)
                    )
                    if (!compact && !win11Start) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Start",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }

            // Bottom-left corner: attached USB drives / SD cards (tap for Open / Prepare to remove).
            if (driveLabels.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .semantics { contentDescription = "External storage: ${driveLabels.joinToString()}" }
                        .clickable(onClick = onToggleDrives)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    if (!compact) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (driveLabels.size == 1) driveLabels.first() else "${driveLabels.size} drives",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 110.dp)
                        )
                    }
                }
            }
            if (pinDropHover) {
                Text(
                    "Drop to pin to taskbar",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }
            if (win11Look) {
                SearchPill(compact = compact, onClick = onOpenSearch)
            }
            IconButton(onClick = onOpenTaskView, modifier = Modifier.size(iconBtnSize)) {
                Icon(Icons.Default.FilterNone, contentDescription = "Task View", modifier = Modifier.size(17.dp))
            }

            // Pinned and open apps. Each icon is a large target (44dp with a finger, 38dp with a mouse).
            // When more are pinned than fit, the rest go in a "More apps" pop-up instead of a hidden scroll.
            if ((pinnedApps.isNotEmpty() || unpinnedRunning.isNotEmpty() || recentOnly.isNotEmpty()) && !pinDropHover) {
                // Room for pinned apps: the space the taskbar really has left (measured), not a fixed share of the
                // screen width. Before, a fixed 34 % on the Windows 11 look sent apps into "^ More" while the
                // taskbar still had empty space. A centred taskbar keeps the share-based width.
                val shareWidth = (availableWidthDp * when {
                    win11Look && compact -> if (windows.isEmpty()) 0.30f else 0.22f
                    win11Look -> if (windows.isEmpty()) 0.34f else 0.26f
                    windows.isEmpty() -> 0.62f
                    else -> 0.45f
                }).dp
                @Composable
                fun PinnedApps(maxRowWidth: androidx.compose.ui.unit.Dp) {
                val slot = if (isTouchMode) 44.dp else 38.dp
                val gap = if (compact) 2.dp else 4.dp
                val allApps = pinnedApps + unpinnedRunning + recentOnly
                val visibleCount = TaskbarLayoutPolicy.visibleAppCount(maxRowWidth.value, slot.value, gap.value, allApps.size)
                val overflow = allApps.drop(visibleCount)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    allApps.take(visibleCount).forEachIndexed { index, ref ->
                        val isPinned = index < pinnedApps.size
                        PinnedTaskbarIcon(
                            ref = ref,
                            installedApps = installedApps,
                            size = slot,
                            canMoveLeft = isPinned && index > 0,
                            canMoveRight = isPinned && index < pinnedApps.size - 1,
                            onLaunch = { onLaunchPinned(ref) },
                            onLaunchFullScreen = { onLaunchFullScreen(ref) },
                            onFillDesktop = { onFillDesktop(ref) },
                            onDefaultSize = { onDefaultSize(ref) },
                            onPreset = { p -> onWindowPreset(ref, p) },
                            onNewWindow = { onNewWindow(ref) },
                            onUnpin = {
                                when {
                                    isPinned -> onUnpin(ref)
                                    recentOnly.any { it.key == ref.key } -> onHideRecent(ref)
                                    else -> onForgetRunning(ref)
                                }
                            },
                            onMove = { delta -> onMovePinned(ref, delta) },
                            running = ref.key in runningKeys,
                            pinned = isPinned,
                            onPin = { onPin(ref) },
                            shortcutNumber = if (isPinned && index < 9) index + 1 else null
                        )
                    }
                    if (overflow.isNotEmpty()) {
                        MoreAppsButton(
                            apps = overflow,
                            installedApps = installedApps,
                            runningKeys = runningKeys,
                            size = slot,
                            onLaunch = onLaunchPinned
                        )
                    }
                }
                }
                if (centered) PinnedApps(shareWidth)
                else androidx.compose.foundation.layout.BoxWithConstraints(
                    // With open windows, pinned apps and window buttons share the free space; without, apps get all of it.
                    if (windows.isEmpty()) Modifier.weight(1f) else Modifier.weight(1f, fill = false),
                    contentAlignment = Alignment.CenterStart
                ) {
                    // When window buttons share the row, the apps may use half the free space, or more if few apps are pinned.
                    PinnedApps(maxWidth)
                }
                if (windows.isNotEmpty()) VerticalDivider(modifier = Modifier.height(28.dp).padding(horizontal = 2.dp))
            }

            // Running windows: icon + title chips; scrolls, and groups at 6+ windows.
            Row(
                modifier = (if (centered || pinDropHover) Modifier.widthIn(max = (availableWidthDp * (if (compact) 0.22f else 0.4f)).dp) else if (windows.isEmpty()) Modifier else Modifier.weight(1f))
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (shouldGroup) {
                    TaskbarLayoutPolicy.groupByApplication(windows, activeWindowId).forEach { grp ->
                        WindowChip(
                            label = grp.label,
                            icon = appIconFor(grp.appType),
                            active = grp.hasActive,
                            dimmed = grp.allHidden
                        ) {
                            val next = grp.windows.firstOrNull { it.isMinimized } ?: grp.windows.first()
                            onClickWindowTab(next)
                        }
                    }
                } else {
                    windows.forEach { win ->
                        val isFocused = win.id == activeWindowId && win.lifecycleState == WindowLifecycleState.ACTIVE
                        val isHiddenState = win.lifecycleState == WindowLifecycleState.MINIMIZED ||
                            win.lifecycleState == WindowLifecycleState.SUSPENDED
                        WindowChip(
                            label = TaskbarLayoutPolicy.formatWindowTabLabel(win, totalPages),
                            icon = appIconFor(win.appType),
                            active = isFocused,
                            dimmed = isHiddenState
                        ) { onClickWindowTab(win) }
                    }
                }
            }

            if (centered && !pinDropHover) Spacer(Modifier.weight(1f))

            // Desktop switcher: arrows flip between desktops; the pill opens the desktop overview.
            // (Hidden in the Windows 11 look; desktops are in Task View.)
            if (!compact && !win11Look) {
                IconButton(onClick = onPreviousDesktop, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Previous desktop", modifier = Modifier.size(16.dp))
                }
                Text(
                    text = workspaceName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 150.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .clickable(onClick = onOpenWorkspaceSwitcher)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
                IconButton(onClick = onNextDesktop, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next desktop", modifier = Modifier.size(16.dp))
                }
            }

            }

            // Windows 11: Wi-Fi / volume / battery open Quick settings (like the PC), the clock opens notifications
            if (win11Look && onToggleQuickSettings != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .semantics { contentDescription = "Quick settings: network, volume, battery $batteryPct percent" }
                        .clickable(onClick = onToggleQuickSettings)
                        .padding(horizontal = 6.dp, vertical = if (isTouchMode) 8.dp else 4.dp)
                ) {
                    if (!compact) {
                        Icon(com.folddesk.os.system.netIcon(netKind), contentDescription = null, modifier = Modifier.size(17.dp))
                        Icon(com.folddesk.os.system.volumeIcon(volumeMuted), contentDescription = null, modifier = Modifier.size(17.dp))
                    }
                    Text(
                        "$batteryPct%",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isCharging) FoldDeskSuccess else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            // System tray: battery, two-line clock, notifications with badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .semantics { contentDescription = "Notifications ($notificationCount), battery $batteryPct percent, time $timeLabel" }
                    .clickable(onClickLabel = "Open or close notifications", role = androidx.compose.ui.semantics.Role.Button, onClick = onToggleNotificationPanel)
                    .padding(horizontal = 6.dp, vertical = if (isTouchMode) 8.dp else 4.dp)
            ) {
                if (win11Look && onToggleQuickSettings != null) {
                    // shown in the Quick settings group
                } else if (win11Look) {
                    if (!compact) {
                        Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(17.dp))
                        Icon(Icons.Default.VolumeUp, contentDescription = null, modifier = Modifier.size(17.dp))
                    }
                    Text(
                        "$batteryPct%",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isCharging) FoldDeskSuccess else MaterialTheme.colorScheme.onSurface
                    )
                } else if (!compact) {
                    Icon(
                        imageVector = if (isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryFull,
                        contentDescription = null,
                        tint = FoldDeskSuccess,
                        modifier = Modifier.size(16.dp)
                    )
                    Text("$batteryPct%", style = MaterialTheme.typography.labelMedium, color = FoldDeskSuccess)
                }
                Column(horizontalAlignment = if (win11Look) Alignment.CenterHorizontally else Alignment.End) {
                    Text(timeLabel, style = MaterialTheme.typography.labelLarge, fontWeight = if (win11Look) FontWeight.Normal else FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    if (!compact || win11Look) {
                        Text(dateLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                    }
                }
                // The bell is always there (as on Windows 11), with a badge only when there is something new.
                BadgedBox(
                    badge = {
                        if (notificationCount > 0) {
                            Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                Text(if (notificationCount > 9) "9+" else "$notificationCount")
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    }
}

private fun pinnedIconFor(app: InternalAppType) = when (app) {
    InternalAppType.FILE_MANAGER -> Icons.Default.Folder
    InternalAppType.WEB_BROWSER -> Icons.Default.Language
    InternalAppType.NOTES, InternalAppType.TEXT_EDITOR -> Icons.Default.EditNote
    InternalAppType.CALCULATOR -> Icons.Default.Calculate
    InternalAppType.DOCUMENT_VIEWER -> Icons.Default.Description
    else -> Icons.Default.Apps
}

internal fun taskbarLabelOf(ref: AppRef, installedApps: List<InstalledAppInfo>): String = when (ref) {
    is AppRef.Tool -> ref.type.defaultTitle
    is AppRef.Android -> installedApps.find { it.packageName == ref.packageName }?.label ?: ref.packageName
}

/**
 * A pinned (or open) app on the taskbar, designed for both finger and mouse:
 * - tap / click opens it; if it's already open it comes forward, and if it's already in front it minimizes
 * - press shows a ripple and a quick shrink, so the tap is felt immediately
 * - mouse hover highlights it and shows the app name above it
 * - long-press (finger) or right-click (mouse) opens the menu: Open, Open full screen, Move, Pin/Unpin
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PinnedTaskbarIcon(
    ref: AppRef,
    installedApps: List<InstalledAppInfo>,
    size: androidx.compose.ui.unit.Dp,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onLaunch: () -> Unit,
    onUnpin: () -> Unit,
    onMove: (Int) -> Unit,
    running: Boolean = false,
    pinned: Boolean = true,
    onPin: () -> Unit = {},
    onLaunchFullScreen: () -> Unit = onLaunch,
    onFillDesktop: () -> Unit = {},
    onDefaultSize: () -> Unit = {},
    onPreset: (com.folddesk.os.androidintegration.PopupPreset) -> Unit = {},
    onNewWindow: () -> Unit = onLaunch,
    shortcutNumber: Int? = null
) {
    var menu by remember { mutableStateOf(false) }
    val label = taskbarLabelOf(ref, installedApps)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 900f),
        label = "taskbarIconPress"
    )
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(contentAlignment = Alignment.Center) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(RoundedCornerShape(10.dp))
                .background(
                    when {
                        menu -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                        hovered -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
                        running -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
                        else -> androidx.compose.ui.graphics.Color.Transparent
                    }
                )
                .semantics { contentDescription = "Pinned: $label" }
                // Right mouse button opens the menu (checked before the click handler sees the press).
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press && e.buttons.isSecondaryPressed) {
                                e.changes.forEach { it.consume() }
                                menu = true
                            }
                        }
                    }
                }
                .hoverable(interaction)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = androidx.compose.material3.ripple(bounded = true),
                    onClick = onLaunch,
                    onLongClick = {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        menu = true
                    },
                    onClickLabel = "Open $label",
                    onLongClickLabel = "Options for $label"
                )
        ) {
            val win11Icons = com.folddesk.os.ui.theme.isWin11Style(com.folddesk.os.ui.theme.LocalShellStyle.current)
            AppRefIcon(ref, installedApps, size * 0.6f, tint = if (win11Icons) com.folddesk.os.shell.win11TintFor(ref.key) else null)
        }
        if (running) {
            // Accent bar under open apps, as on a desktop taskbar.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .size(width = if (hovered) 16.dp else 10.dp, height = 3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
        // Mouse hover: app name above the icon (a finger long-press opens the menu instead).
        if (hovered && !menu) {
            androidx.compose.ui.window.Popup(
                alignment = Alignment.TopCenter,
                offset = androidx.compose.ui.unit.IntOffset(0, with(androidx.compose.ui.platform.LocalDensity.current) { (-(size + 14.dp)).roundToPx() })
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shadowElevation = 4.dp
                ) {
                    Text(
                        if (shortcutNumber != null) "$label   (Win+$shortcutNumber)" else label,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
            DropdownMenuItem(text = { Text(if (running) "Show" else "Open in pop-up") }, onClick = { menu = false; onLaunch() })
            if (ref is AppRef.Tool && running) {
                DropdownMenuItem(text = { Text("New window") }, onClick = { menu = false; onNewWindow() })
            }
            if (ref is AppRef.Android) {
                // Pop-up sized to FoldDesk's desktop area: as big as it gets while the taskbar stays visible.
                DropdownMenuItem(text = { Text("Fill desktop (keep taskbar)") }, onClick = { menu = false; onFillDesktop() })
                // Taskbar-style size presets; the halves follow a half-open fold's hinge.
                com.folddesk.os.androidintegration.PopupPreset.values().forEach { p ->
                    DropdownMenuItem(text = { Text(p.label) }, onClick = { menu = false; onPreset(p) })
                }
                if (running) DropdownMenuItem(text = { Text("Default size") }, onClick = { menu = false; onDefaultSize() })
                DropdownMenuItem(text = { Text("Open full screen (leaves FoldDesk)") }, onClick = { menu = false; onLaunchFullScreen() })
            }
            if (canMoveLeft) DropdownMenuItem(text = { Text("Move left") }, onClick = { menu = false; onMove(-1) })
            if (canMoveRight) DropdownMenuItem(text = { Text("Move right") }, onClick = { menu = false; onMove(1) })
            if (pinned) {
                DropdownMenuItem(text = { Text("Unpin from taskbar") }, onClick = { menu = false; onUnpin() })
            } else {
                DropdownMenuItem(text = { Text("Pin to taskbar") }, onClick = { menu = false; onPin() })
                DropdownMenuItem(text = { Text("Remove from taskbar") }, onClick = { menu = false; onUnpin() })
            }
        }
    }
}

/**
 * Shown when more apps are pinned than fit on the bar: a button with the hidden count that opens a
 * pop-up grid of big, labelled app tiles (easy to hit with a finger or a mouse).
 */
@Composable
private fun MoreAppsButton(
    apps: List<AppRef>,
    installedApps: List<InstalledAppInfo>,
    runningKeys: Set<String>,
    size: androidx.compose.ui.unit.Dp,
    onLaunch: (AppRef) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    var buttonScreenX by remember { mutableStateOf(0) }
    val hostView = androidx.compose.ui.platform.LocalView.current
    Box {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (open) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier
                .onGloballyPositioned { c ->
                    val loc = IntArray(2).also { hostView.getLocationOnScreen(it) }
                    buttonScreenX = loc[0] + c.positionInWindow().x.toInt()
                }
                .size(size)
                .semantics { contentDescription = "More apps (${apps.size})" }
                .clickable { open = !open }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("${apps.size}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
        val above = com.folddesk.os.shell.LocalAboveApps.current
        val desk = above.deskOnScreen
        if (open && above.enabled && desk != null) {
            // Above pop-up apps (see AboveAppsLayer): the panel opens just above this button.
            val density = androidx.compose.ui.platform.LocalDensity.current
            val startDp = with(density) { (buttonScreenX - desk.left).coerceAtLeast(0).toDp() }
            com.folddesk.os.shell.AboveAppsWindow(desk, onDismiss = { open = false }) {
                Box(Modifier.fillMaxSize().clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null, onClickLabel = "Close more apps"
                ) { open = false })
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    tonalElevation = 8.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = startDp, bottom = 8.dp, end = 8.dp)
                ) {
                    Box(Modifier.padding(vertical = 6.dp)) {
                        MoreAppsGrid(apps, installedApps, runningKeys) { ref -> open = false; onLaunch(ref) }
                    }
                }
            }
        } else DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MoreAppsGrid(apps, installedApps, runningKeys) { ref -> open = false; onLaunch(ref) }
        }
    }
}


/** Taskbar weather, Windows 11 style: icon, temperature and a short word. Tap to set or change the city. */
@Composable
private fun WeatherChip(weather: com.folddesk.os.weather.WeatherInfo?, compact: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .semantics { contentDescription = weather?.let { "Weather in ${it.city}: ${it.temperatureC} degrees, ${it.description}" } ?: "Set weather city" }
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        val code = weather?.code ?: -1
        val (icon, tint) = when (code) {
            0, 1 -> Icons.Default.WbSunny to androidx.compose.ui.graphics.Color(0xFFFFC83D)
            2 -> Icons.Default.WbCloudy to androidx.compose.ui.graphics.Color(0xFFFFD36B)
            3, 45, 48 -> Icons.Default.Cloud to androidx.compose.ui.graphics.Color(0xFFB8C4D6)
            in 51..67, in 80..82 -> Icons.Default.Umbrella to androidx.compose.ui.graphics.Color(0xFF6CB8FF)
            in 71..77, 85, 86 -> Icons.Default.AcUnit to androidx.compose.ui.graphics.Color(0xFFDDEBFF)
            95, 96, 99 -> Icons.Default.Thunderstorm to androidx.compose.ui.graphics.Color(0xFFFFC83D)
            else -> Icons.Default.WbCloudy to MaterialTheme.colorScheme.onSurfaceVariant
        }
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
        if (!compact) {
            Spacer(Modifier.width(6.dp))
            Column {
                Text(
                    weather?.let { "${it.temperatureC}°C" } ?: "Weather",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    weather?.description ?: "Tap to set",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Windows 11-style "Search" pill on the taskbar; opens universal search. */
@Composable
private fun SearchPill(compact: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f), RoundedCornerShape(50))
            .semantics { contentDescription = "Search" }
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 9.dp else 14.dp, vertical = 8.dp)
    ) {
        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
        if (!compact) {
            Spacer(Modifier.width(8.dp))
            Text(
                "Search",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(min = 90.dp)
            )
        }
    }
}

/** The apps in the "^ More apps" panel: a header and rows of 4. */
@Composable
private fun MoreAppsGrid(apps: List<AppRef>, installedApps: List<InstalledAppInfo>, runningKeys: Set<String>, onPick: (AppRef) -> Unit) {
    Column {
            Text(
                "More apps",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
            apps.chunked(4).forEach { rowApps ->
                Row(Modifier.padding(horizontal = 8.dp)) {
                    rowApps.forEach { ref ->
                        val label = taskbarLabelOf(ref, installedApps)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(78.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .semantics { contentDescription = "Pinned: $label" }
                                .clickable { onPick(ref) }
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                        ) {
                            Box(contentAlignment = Alignment.BottomCenter) {
                                AppRefIcon(ref, installedApps, 34.dp)
                                if (ref.key in runningKeys) {
                                    Box(
                                        Modifier
                                            .offset(y = 5.dp)
                                            .size(width = 10.dp, height = 3.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
            }
            }
}
