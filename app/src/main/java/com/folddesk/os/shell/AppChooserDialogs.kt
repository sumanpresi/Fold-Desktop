package com.folddesk.os.shell

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.folddesk.os.launcher.AppRef
import com.folddesk.os.launcher.DefaultHandler
import com.folddesk.os.launcher.FileCategory
import com.folddesk.os.launcher.InstalledAppInfo
import com.folddesk.os.ui.theme.appIconFor
import com.folddesk.os.windowmanager.InternalAppType

/** Icon for a built-in tool (vector) or an Android app (its launcher icon). */
@Composable
fun AppRefIcon(ref: AppRef, installedApps: List<InstalledAppInfo>, size: Dp, tint: androidx.compose.ui.graphics.Color? = null) {
    // Windows 11 styles: File Explorer gets the PC's yellow folder.
    if (ref is AppRef.Tool && ref.type == InternalAppType.FILE_MANAGER &&
        com.folddesk.os.ui.theme.isWin11Style(com.folddesk.os.ui.theme.LocalShellStyle.current)) {
        com.folddesk.os.ui.theme.Win11FolderIcon(size); return
    }
    when (ref) {
        is AppRef.Tool -> Icon(
            imageVector = appIconFor(ref.type),
            contentDescription = null,
            tint = tint ?: MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(size)
        )
        is AppRef.Android -> {
            val bmp = installedApps.find { it.packageName == ref.packageName }?.iconBitmap
            if (bmp != null) {
                Image(bitmap = bmp.asImageBitmap(), contentDescription = null, modifier = Modifier.size(size))
            } else {
                Icon(
                    imageVector = appIconFor(InternalAppType.APP_LAUNCHER),
                    contentDescription = null,
                    tint = tint ?: MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(size)
                )
            }
        }
    }
}

fun allBuiltInTools(): List<AppRef> =
    InternalAppType.entries.filter { it != InternalAppType.CUSTOM_WEB_APP }.map { AppRef.Tool(it) }

/** Pick built-in tools or installed Android apps to put on the current desktop. */
@Composable
fun AddAppToDesktopDialog(
    installedApps: List<InstalledAppInfo>,
    onDesktop: List<AppRef>,
    labelFor: (AppRef) -> String,
    onAdd: (AppRef) -> Unit,
    onRemove: (AppRef) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val candidates = remember(installedApps) {
        allBuiltInTools() + installedApps.map { AppRef.Android(it.packageName) }
    }
    val filtered = candidates.filter { query.isBlank() || labelFor(it).contains(query.trim(), ignoreCase = true) }
    val onDesktopKeys = onDesktop.map { it.key }.toSet()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add apps to this desktop") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search FoldDesk tools and Android apps") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                    items(filtered, key = { it.key }) { ref ->
                        val added = ref.key in onDesktopKeys
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AppRefIcon(ref, installedApps, 24.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(labelFor(ref), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (ref is AppRef.Tool) "FoldDesk tool" else "Android app",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (added) {
                                TextButton(onClick = { onRemove(ref) }) { Text("Remove") }
                            } else {
                                OutlinedButton(onClick = { onAdd(ref) }) { Text("Add") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

/** Settings for which app opens each kind of file, and whether Android apps open as pop-ups. */
@Composable
fun DefaultAppsDialog(
    handlers: Map<FileCategory, String>,
    appsFor: (FileCategory) -> List<Pair<String, String>>,
    androidAppsAsPopup: Boolean,
    onSetPopup: (Boolean) -> Unit,
    onSetHandler: (FileCategory, String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Default apps") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 440.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Open Android apps in pop-up view", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Uses Samsung's floating pop-up windows. Some apps always open full screen.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = androidAppsAsPopup, onCheckedChange = onSetPopup)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                }
                items(FileCategory.entries.toList()) { category ->
                    val options = remember(category) {
                        val builtInLabel = if (category == FileCategory.FOLDER) "FoldDesk File Explorer" else "FoldDesk (built-in)"
                        val apps = appsFor(category)
                        buildList {
                            if (category != FileCategory.FOLDER) add(DefaultHandler.SYSTEM to "Phone's app (Gallery, player…) as a pop-up")
                            if (category != FileCategory.OTHER) add(DefaultHandler.BUILT_IN to builtInLabel)
                            if (category != FileCategory.FOLDER) add(DefaultHandler.ASK to "Ask every time")
                            apps.forEach { (pkg, label) -> add("pkg:$pkg" to label) }
                        }
                    }
                    val current = handlers[category] ?: DefaultHandler.defaultFor(category)
                    val currentLabel = options.find { it.first == current }?.second ?: current.removePrefix("pkg:")
                    var open by remember { mutableStateOf(false) }
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(category.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(currentLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            options.forEach { (value, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    leadingIcon = {
                                        if (value == current) Icon(Icons.Default.Check, contentDescription = null)
                                        else Spacer(Modifier.width(24.dp))
                                    },
                                    onClick = {
                                        onSetHandler(category, value)
                                        open = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}
