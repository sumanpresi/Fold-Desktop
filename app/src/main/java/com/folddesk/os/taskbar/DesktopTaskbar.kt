package com.folddesk.os.taskbar

import androidx.compose.foundation.background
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
                allHidden -> "[Min] "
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
            WindowLifecycleState.MINIMIZED -> "[Min] "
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
    onPreviousDesktop: () -> Unit = {},
    onNextDesktop: () -> Unit = {},
    installedApps: List<InstalledAppInfo> = emptyList(),
    onLaunchPinned: (AppRef) -> Unit = {},
    onUnpin: (AppRef) -> Unit = {},
    onMovePinned: (AppRef, Int) -> Unit = { _, _ -> },
    driveLabels: List<String> = emptyList(),
    onToggleDrives: () -> Unit = {},
    pinDropHover: Boolean = false,
    centered: Boolean = false,
    onOpenTaskView: () -> Unit = {},
    runningApps: List<AppRef> = emptyList(),
    onPin: (AppRef) -> Unit = {},
    onForgetRunning: (AppRef) -> Unit = {}
) {
    val runningKeys = runningApps.map { it.key }.toSet()
    val unpinnedRunning = runningApps.filter { r -> pinnedApps.none { it.key == r.key } }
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
            modifier = Modifier.clickable(onClick = onClick)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = chipVPad),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (dimmed) 0.6f else 1f)
                )
                Spacer(Modifier.width(6.dp))
                Text(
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

    Surface(
        tonalElevation = 8.dp,
        color = if (pinDropHover) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = if (com.folddesk.os.ui.theme.LocalShellStyle.current == "win11light") 0.88f else 0.97f),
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

            // Bottom-left corner: attached USB drives / SD cards (tap for Open / Eject).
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
            IconButton(onClick = onOpenTaskView, modifier = Modifier.size(iconBtnSize)) {
                Icon(Icons.Default.FilterNone, contentDescription = "Task View", modifier = Modifier.size(17.dp))
            }

            // Pinned apps: shown on every screen, including the narrow cover screen. When there are more
            // than fit, the row scrolls sideways.
            if ((pinnedApps.isNotEmpty() || unpinnedRunning.isNotEmpty()) && !pinDropHover) {
                Row(
                    modifier = Modifier
                        .widthIn(max = (availableWidthDp * (if (windows.isEmpty()) 0.62f else 0.45f)).dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    pinnedApps.forEachIndexed { index, ref ->
                        PinnedTaskbarIcon(
                            ref = ref,
                            installedApps = installedApps,
                            size = iconBtnSize,
                            canMoveLeft = index > 0,
                            canMoveRight = index < pinnedApps.size - 1,
                            onLaunch = { onLaunchPinned(ref) },
                            onUnpin = { onUnpin(ref) },
                            onMove = { delta -> onMovePinned(ref, delta) },
                            running = ref.key in runningKeys
                        )
                    }
                    // Apps opened as pop-ups from FoldDesk that aren't pinned (like open apps on a PC taskbar).
                    unpinnedRunning.forEach { ref ->
                        PinnedTaskbarIcon(
                            ref = ref,
                            installedApps = installedApps,
                            size = iconBtnSize,
                            canMoveLeft = false,
                            canMoveRight = false,
                            onLaunch = { onLaunchPinned(ref) },
                            onUnpin = { onForgetRunning(ref) },
                            onMove = {},
                            running = true,
                            pinned = false,
                            onPin = { onPin(ref) }
                        )
                    }
                }
                if (windows.isNotEmpty()) VerticalDivider(modifier = Modifier.height(28.dp).padding(horizontal = 2.dp))
            }

            // Running windows: icon + title chips; scrolls, and groups at 6+ windows.
            Row(
                modifier = (if (centered || pinDropHover) Modifier.widthIn(max = (availableWidthDp * (if (compact) 0.22f else 0.4f)).dp) else Modifier.weight(1f))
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
            if (!compact) {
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

            // System tray: battery, two-line clock, notifications with badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .semantics { contentDescription = "Notifications ($notificationCount), battery $batteryPct percent, time $timeLabel" }
                    .clickable(onClick = onToggleNotificationPanel)
                    .padding(horizontal = 6.dp, vertical = if (isTouchMode) 8.dp else 4.dp)
            ) {
                if (!compact) {
                    Icon(
                        imageVector = if (isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryFull,
                        contentDescription = null,
                        tint = FoldDeskSuccess,
                        modifier = Modifier.size(16.dp)
                    )
                    Text("$batteryPct%", style = MaterialTheme.typography.labelMedium, color = FoldDeskSuccess)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(timeLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    if (!compact) {
                        Text(dateLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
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

private fun pinnedIconFor(app: InternalAppType) = when (app) {
    InternalAppType.FILE_MANAGER -> Icons.Default.Folder
    InternalAppType.WEB_BROWSER -> Icons.Default.Language
    InternalAppType.NOTES, InternalAppType.TEXT_EDITOR -> Icons.Default.EditNote
    InternalAppType.CALCULATOR -> Icons.Default.Calculate
    InternalAppType.DOCUMENT_VIEWER -> Icons.Default.Description
    else -> Icons.Default.Apps
}

/** A pinned app on the taskbar: tap to open, long-press to unpin or move it. */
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
    onPin: () -> Unit = {}
) {
    var menu by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .semantics {
                contentDescription = "Pinned: " + when (ref) {
                    is AppRef.Tool -> ref.type.defaultTitle
                    is AppRef.Android -> installedApps.find { it.packageName == ref.packageName }?.label ?: ref.packageName
                }
            }
            .combinedClickable(onClick = onLaunch, onLongClick = { menu = true }, onLongClickLabel = "Taskbar options")
    ) {
        AppRefIcon(ref, installedApps, if (size >= 36.dp) 22.dp else 20.dp)
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Open") }, onClick = { menu = false; onLaunch() })
            if (canMoveLeft) DropdownMenuItem(text = { Text("Move left") }, onClick = { menu = false; onMove(-1) })
            if (canMoveRight) DropdownMenuItem(text = { Text("Move right") }, onClick = { menu = false; onMove(1) })
            if (pinned) {
                DropdownMenuItem(text = { Text("Unpin from taskbar") }, onClick = { menu = false; onUnpin() })
            } else {
                DropdownMenuItem(text = { Text("Pin to taskbar") }, onClick = { menu = false; onPin() })
                DropdownMenuItem(text = { Text("Remove from taskbar") }, onClick = { menu = false; onUnpin() })
            }
        }
        if (running) {
            // Small accent bar under apps that are open, as on a desktop taskbar.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 1.dp)
                    .size(width = 12.dp, height = 3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}
