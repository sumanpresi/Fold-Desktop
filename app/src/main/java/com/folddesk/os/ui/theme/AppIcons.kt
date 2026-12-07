package com.folddesk.os.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Web
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.folddesk.os.windowmanager.InternalAppType

/** One outlined icon per built-in tool, shared by desktop, Start menu, taskbar and window title bars. */
fun appIconFor(type: InternalAppType): ImageVector = when (type) {
    InternalAppType.NOTES -> Icons.Outlined.Description
    InternalAppType.FILE_MANAGER -> Icons.Outlined.Folder
    InternalAppType.DOCUMENT_VIEWER -> Icons.Outlined.Visibility
    InternalAppType.TEXT_EDITOR -> Icons.Outlined.EditNote
    InternalAppType.WEB_BROWSER -> Icons.Outlined.Language
    InternalAppType.CALCULATOR -> Icons.Outlined.Calculate
    InternalAppType.TASKS -> Icons.Outlined.CheckBox
    InternalAppType.CALENDAR -> Icons.Outlined.CalendarMonth
    InternalAppType.CLIPBOARD -> Icons.Outlined.ContentPaste
    InternalAppType.SCRATCHPAD -> Icons.Outlined.Draw
    InternalAppType.WEB_APP_MANAGER -> Icons.Outlined.DesktopWindows
    InternalAppType.CUSTOM_WEB_APP -> Icons.Outlined.Web
    InternalAppType.APP_LAUNCHER -> Icons.Outlined.Apps
    InternalAppType.SETTINGS -> Icons.Outlined.Settings
}

/** Battery / success green used in the taskbar tray. */
val FoldDeskSuccess = Color(0xFF34D399)
