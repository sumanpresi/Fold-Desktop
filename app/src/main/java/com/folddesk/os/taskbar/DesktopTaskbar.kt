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
    onToggleNotificationPanel: () -> Unit
) {
    val compact = formFactor == ScreenFormFactor.COVER_COMPACT || availableWidthDp < 540f
    val barHeight = if (isTouchMode) 60.dp else 54.dp
    val iconBtnSize = if (isTouchMode) 48.dp else 36.dp
    val shouldGroup = TaskbarLayoutPolicy.shouldGroupWindows(windows.size, availableWidthDp)

    Surface(
        tonalElevation = 8.dp,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        modifier = Modifier.fillMaxWidth().height(barHeight)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = if (compact) 4.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
        ) {
            // Start Button
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .semantics { contentDescription = "Start Menu" }
                    .clickable(onClick = onToggleStartMenu)
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = if (compact) 12.dp else 12.dp,
                        vertical = if (isTouchMode) 12.dp else 8.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Menu,
                        contentDescription = "Start Menu",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    if (!compact) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Start",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // User-Customizable Pinned Apps (unfolded & external displays)
            if (!compact) {
                pinnedApps.take(5).forEach { app ->
                    IconButton(onClick = { onQuickLaunch(app) }, modifier = Modifier.size(iconBtnSize)) {
                        Icon(
                            imageVector = pinnedIconFor(app),
                            contentDescription = "Launch ${app.defaultTitle}",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Running Window Strip (scrolls smoothly + groups cleanly at 6+ windows)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (shouldGroup) {
                    val groups = TaskbarLayoutPolicy.groupByApplication(windows, activeWindowId)
                    groups.forEach { grp ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = when {
                                grp.hasActive -> MaterialTheme.colorScheme.primary
                                grp.allHidden -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier.clickable {
                                val next = grp.windows.firstOrNull { it.isMinimized } ?: grp.windows.first()
                                onClickWindowTab(next)
                            }
                        ) {
                            Text(
                                text = grp.label,
                                color = if (grp.hasActive) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = if (isTouchMode) 12.dp else 8.dp)
                            )
                        }
                    }
                } else {
                    windows.forEach { win ->
                        val isFocused = win.id == activeWindowId && win.lifecycleState == WindowLifecycleState.ACTIVE
                        val isHiddenState = win.lifecycleState == WindowLifecycleState.MINIMIZED ||
                            win.lifecycleState == WindowLifecycleState.SUSPENDED
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = when {
                                isFocused -> MaterialTheme.colorScheme.primary
                                isHiddenState -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier.clickable { onClickWindowTab(win) }
                        ) {
                            Text(
                                text = TaskbarLayoutPolicy.formatWindowTabLabel(win, totalPages),
                                color = if (isFocused) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = if (isTouchMode) 12.dp else 8.dp)
                            )
                        }
                    }
                }
            }

            // Clickable Workspace Switcher Pill (unfolded & external)
            if (!compact) {
                Text(
                    text = workspaceName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenWorkspaceSwitcher)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }

            // System Tray: Battery + Clock/Date + Notifications
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .semantics { contentDescription = "Notifications ($notificationCount), battery $batteryPct percent, time $timeLabel" }
                    .clickable(onClick = onToggleNotificationPanel)
                    .padding(horizontal = 4.dp, vertical = if (isTouchMode) 10.dp else 6.dp)
            ) {
                Icon(
                    imageVector = if (isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryFull,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Text("$batteryPct%", style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(3.dp))
                Text(
                    text = if (compact) timeLabel else "$timeLabel  $dateLabel",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = Icons.Default.Notifications,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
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
