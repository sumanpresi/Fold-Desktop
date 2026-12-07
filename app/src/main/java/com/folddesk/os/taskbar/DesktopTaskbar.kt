package com.folddesk.os.taskbar

import androidx.compose.foundation.background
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
    pinnedApps: List<InternalAppType>,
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
    onNextDesktop: () -> Unit = {}
) {
    val compact = formFactor == ScreenFormFactor.COVER_COMPACT || availableWidthDp < 540f
    val barHeight = if (isTouchMode) 60.dp else 54.dp
    val iconBtnSize = if (isTouchMode) 48.dp else 36.dp
    val shouldGroup = TaskbarLayoutPolicy.shouldGroupWindows(windows.size, availableWidthDp)

    val chipVPad = if (isTouchMode) 10.dp else 6.dp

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
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        modifier = Modifier.fillMaxWidth().height(barHeight)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = if (compact) 6.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
        ) {
            // Start button: filled accent pill, as in the design prototype.
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .semantics { contentDescription = "Start Menu" }
                    .clickable(onClick = onToggleStartMenu)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = if (isTouchMode) 12.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.GridView,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    if (!compact) {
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

            // Pinned apps (unfolded & external displays)
            if (!compact) {
                pinnedApps.take(5).forEach { app ->
                    IconButton(onClick = { onQuickLaunch(app) }, modifier = Modifier.size(iconBtnSize)) {
                        Icon(
                            imageVector = appIconFor(app),
                            contentDescription = "Launch ${app.defaultTitle}",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                VerticalDivider(modifier = Modifier.height(28.dp).padding(horizontal = 2.dp))
            }

            // Running windows: icon + title chips; scrolls, and groups at 6+ windows.
            Row(
                modifier = Modifier
                    .weight(1f)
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

            // Desktop switcher: arrows flip between desktops; the pill opens the desktop overview.
            if (!compact) {
                IconButton(onClick = onPreviousDesktop, modifier = Modifier.size(iconBtnSize)) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Previous desktop", modifier = Modifier.size(18.dp))
                }
                Text(
                    text = workspaceName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 180.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .clickable(onClick = onOpenWorkspaceSwitcher)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
                IconButton(onClick = onNextDesktop, modifier = Modifier.size(iconBtnSize)) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next desktop", modifier = Modifier.size(18.dp))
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
