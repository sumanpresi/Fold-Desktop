package com.folddesk.os.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.folddesk.os.androidintegration.AndroidIntegrationManager
import com.folddesk.os.foldable.FoldableDisplayState
import com.folddesk.os.security.SecurityManager
import com.folddesk.os.storage.DesktopPreferences
import com.folddesk.os.storage.WorkspaceEntity
import com.folddesk.os.ui.theme.ThemeMode
import com.folddesk.os.windowmanager.InputUiMode
import com.folddesk.os.windowmanager.InternalAppType

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsWindow(
    preferences: DesktopPreferences,
    displayState: FoldableDisplayState,
    workspaces: List<WorkspaceEntity>,
    pinnedApps: List<InternalAppType>,
    securityManager: SecurityManager,
    integrationManager: AndroidIntegrationManager,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetWallpaperPreset: (String) -> Unit,
    onPickCustomWallpaper: () -> Unit,
    onSetImmersiveMode: (Boolean) -> Unit,
    onSetShowDesktopIcons: (Boolean) -> Unit,
    onSetAutoHideShortcuts: (Boolean) -> Unit,
    onSetCompactShortcuts: (Boolean) -> Unit,
    onSetShortcutIconSize: (Int) -> Unit,
    onSetInputUiMode: (InputUiMode) -> Unit,
    onSetUiScale: (Float) -> Unit,
    onSetAutoHideTaskbar: (Boolean) -> Unit,
    onSetReopenWindowsAtStart: (Boolean) -> Unit = {},
    onTogglePinnedApp: (InternalAppType) -> Unit,
    onSelectWorkspace: (String) -> Unit,
    onCreateWorkspace: (String, String) -> Unit,
    onDeleteWorkspace: (String) -> Unit,
    onStatusMessage: (String) -> Unit,
    onOpenDefaultApps: () -> Unit = {},
    onOpenAddApps: () -> Unit = {},
    onSetShellStyle: (String) -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onReportBug: () -> Unit = {}
) {
    var newProfileName by remember { mutableStateOf("") }
    var newProfileDesc by remember { mutableStateOf("") }
    var launcherModeEnabled by remember { mutableStateOf(integrationManager.isLauncherModeEnabled()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "FoldDesk OS ${com.folddesk.os.support.AppVersion.full}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        com.folddesk.os.support.UpdatesSettingsSection(onReportBug = onReportBug)

        HorizontalDivider()

        Text("Input Mode & Accessibility Scaling", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            text = "Effective mode right now: ${displayState.resolveEffectiveInputMode(preferences.inputUiMode).name} (Touch enforces 48dp minimum targets).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InputUiMode.entries.forEach { mode ->
                FilterChip(
                    selected = preferences.inputUiMode == mode,
                    onClick = { onSetInputUiMode(mode) },
                    label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                )
            }
        }

        Text("Text & Interface Scaling", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.85f to "85%", 1.0f to "100%", 1.15f to "115%", 1.3f to "130%").forEach { (sc, lbl) ->
                FilterChip(
                    selected = kotlin.math.abs(preferences.uiScale - sc) < 0.03f,
                    onClick = { onSetUiScale(sc) },
                    label = { Text(lbl) }
                )
            }
        }

        HorizontalDivider()

        Text("Apps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenDefaultApps) { Text("Default apps") }
            OutlinedButton(onClick = onOpenAddApps) { Text("Add apps to desktop") }
        }

        HorizontalDivider()

        Text("Backup & restore", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        run {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val last = remember { com.folddesk.os.storage.SettingsBackup.lastExportMillis(ctx) }
            val days = if (last > 0) ((System.currentTimeMillis() - last) / 86_400_000L) else -1
            Text(
                if (last <= 0) "Last full backup file: never. Your notes and documents exist only on this phone."
                else "Last full backup file: " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                    .format(java.util.Date(last)) + if (days >= 30) " ($days days ago, consider saving a new one)" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = if (last <= 0 || days >= 30) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            "Moving to a new phone with Samsung Smart Switch copies everything, including notes and documents. " +
                "Automatic Google backup (about once a day on Wi-Fi while charging) keeps only your settings and desktop " +
                "list: icon layout, favourites, taskbar pins, theme, wallpaper choice and default apps. Your notes, documents, " +
                "clipboard and browser history are NOT sent to Google; they stay on this phone. To keep everything, " +
                "including notes and documents, save a backup file. That file holds your private data, so store it " +
                "somewhere only you can open.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.Button(onClick = onExportBackup) { Text("Save backup file…") }
            OutlinedButton(onClick = onImportBackup) { Text("Restore from file…") }
        }
        Text(
            "Restoring checks the file first, then replaces your current data and FoldDesk closes so you can reopen it. " +
                "If anything goes wrong while restoring, your previous data is put back. " +
                "Folder access and gallery wallpapers must be granted again after a reinstall.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()
        Text("Desktop Appearance & Shortcuts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Style", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("folddesk" to "FoldDesk", "windows11" to "Windows 11", "win11light" to "Windows 11 Light").forEach { (key, label) ->
                FilterChip(
                    selected = preferences.shellStyle == key,
                    onClick = { onSetShellStyle(key) },
                    label = { Text(label) }
                )
            }
        }
        Text("Colour mode", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = preferences.themeMode == mode,
                    onClick = { onSetThemeMode(mode) },
                    label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                )
            }
        }

        Text("Wallpaper", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.folddesk.os.shell.WallpaperPresets.forEach { (key, label) ->
                FilterChip(
                    selected = preferences.customWallpaperUri == null && preferences.wallpaperPreset == key,
                    onClick = { onSetWallpaperPreset(key) },
                    label = { Text(label) }
                )
            }
            OutlinedButton(onClick = onPickCustomWallpaper) {
                Text("Gallery Image")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Immersive Full-Screen Mode")
            Switch(checked = preferences.immersiveMode, onCheckedChange = onSetImmersiveMode)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Show Desktop Shortcuts")
            Switch(checked = preferences.showDesktopIcons, onCheckedChange = onSetShowDesktopIcons)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Auto-Hide Shortcuts When Tiled")
            Switch(checked = preferences.autoHideShortcutsWhenTiled, onCheckedChange = onSetAutoHideShortcuts)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Compact Shortcut Grid")
            Switch(checked = preferences.compactShortcutGrid, onCheckedChange = onSetCompactShortcuts)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Icon Size:", style = MaterialTheme.typography.labelMedium)
            listOf(22 to "Small", 28 to "Medium", 36 to "Large").forEach { (sz, lbl) ->
                FilterChip(
                    selected = preferences.shortcutIconSizeDp == sz,
                    onClick = { onSetShortcutIconSize(sz) },
                    label = { Text(lbl) }
                )
            }
        }

        HorizontalDivider()

        Text("Taskbar & Pinned Applications", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        com.folddesk.os.shell.AboveAppsSetting()
        com.folddesk.os.taskbar.RecentAppsSetting()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Auto-Hide Taskbar (tap desktop to reveal)")
            Switch(checked = preferences.autoHideTaskbar, onCheckedChange = onSetAutoHideTaskbar)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Reopen my windows when FoldDesk starts", modifier = Modifier.weight(1f))
            Switch(checked = preferences.reopenWindowsAtStart, onCheckedChange = onSetReopenWindowsAtStart)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                InternalAppType.FILE_MANAGER,
                InternalAppType.TEXT_EDITOR,
                InternalAppType.DOCUMENT_VIEWER,
                InternalAppType.WEB_BROWSER,
                InternalAppType.NOTES,
                InternalAppType.TASKS,
                InternalAppType.CALCULATOR,
                InternalAppType.SCRATCHPAD,
                InternalAppType.APP_LAUNCHER
            ).forEach { app ->
                FilterChip(
                    selected = app in pinnedApps,
                    onClick = { onTogglePinnedApp(app) },
                    label = { Text(app.defaultTitle) }
                )
            }
        }

        HorizontalDivider()

        Text("Optional Android Home / Launcher Mode (No Root)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Register as selectable Home App", modifier = Modifier.weight(1f))
                    Switch(
                        checked = launcherModeEnabled,
                        onCheckedChange = { enabled ->
                            val res = integrationManager.setLauncherModeEnabled(enabled)
                            launcherModeEnabled = integrationManager.isLauncherModeEnabled()
                            onStatusMessage(res.message)
                        }
                    )
                }
                Text(
                    text = "Disabled by default so your Samsung One UI Home remains unchanged. Enable to make FoldDesk OS selectable in Android Default Home App settings.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (launcherModeEnabled) {
                    OutlinedButton(onClick = {
                        val res = integrationManager.openDefaultHomeSettings()
                        onStatusMessage(res.message)
                    }) {
                        Text("Open Default Home App Settings")
                    }
                }
            }
        }

        HorizontalDivider()

        Text("Workspace Profiles", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        workspaces.forEach { ws ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ws.name + if (ws.id == preferences.activeWorkspaceId) " (Active)" else "",
                            fontWeight = FontWeight.SemiBold
                        )
                        Text("${ws.description} • Layout: ${ws.layoutMode}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (ws.id != preferences.activeWorkspaceId) {
                        TextButton(onClick = { onSelectWorkspace(ws.id) }) { Text("Switch") }
                    }
                    if (!ws.isBuiltIn) {
                        TextButton(onClick = { onDeleteWorkspace(ws.id) }) { Text("Delete") }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newProfileName,
                onValueChange = { newProfileName = it },
                label = { Text("New Profile Name") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = newProfileDesc,
                onValueChange = { newProfileDesc = it },
                label = { Text("Description") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = {
                if (newProfileName.isNotBlank()) {
                    onCreateWorkspace(newProfileName, newProfileDesc)
                    newProfileName = ""
                    newProfileDesc = ""
                }
            }) { Text("Create") }
        }

        HorizontalDivider()

        Text("Browser & WebView Privacy", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(securityManager.getWebViewSessionDisclosure(), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = {
                    securityManager.clearWebViewSessionData()
                    onStatusMessage("Cleared embedded WebView cookies and site storage.")
                }) {
                    Text("Clear WebView Cookies & Site Data")
                }
            }
        }

        HorizontalDivider()

        Text("Foldable & Display Diagnostics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Runtime Size: ${displayState.widthDp.toInt()}dp x ${displayState.heightDp.toInt()}dp")
                Text("Form Factor: ${displayState.formFactor.name}")
                Text("Fold Posture: ${displayState.posture.name}")
                val hingeSummary = displayState.hingeGeometryDp?.let {
                    val orient = if (it.isVertical) "Vertical" else "Horizontal"
                    "$orient (separating=${it.isSeparating}) [${it.left.toInt()},${it.top.toInt()}..${it.right.toInt()},${it.bottom.toInt()}]"
                } ?: "None / Flat"
                Text("Hinge Geometry: $hingeSummary")
                Text("External Mouse/Keyboard: ${if (displayState.hasExternalPointerOrKeyboard) "Detected" else "Not detected"}")
                Text("Samsung DeX / Desk Mode: ${if (displayState.isDexLikely || integrationManager.isSamsungDexActive()) "Detected" else "Standard Mobile/Foldable"}")
                Text("Encrypted Keystore Storage: ${if (securityManager.isEncryptedStorageReady()) "Active (AES-256-GCM)" else "Unavailable"}")
            }
        }

        HorizontalDivider()

        Text("Android & Samsung One UI Capabilities", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        integrationManager.getPlatformCapabilitiesMatrix().forEach { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("${item.capability} — ${item.apiStatus}", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    Text(item.explanation, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        HorizontalDivider()

        Text("Security & Permissions Disclosure", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        securityManager.getPermissionDisclosures().forEach { p ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("${p.permissionName} (${p.scope})", fontWeight = FontWeight.SemiBold)
                    Text(p.purpose, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
