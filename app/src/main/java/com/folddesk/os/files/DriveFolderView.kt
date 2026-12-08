package com.folddesk.os.files

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folddesk.os.gdrive.DriveAuthException
import com.folddesk.os.gdrive.DriveFile
import com.folddesk.os.gdrive.DriveQuota
import kotlinx.coroutines.launch

/** Explorer place for a Google account: rootUri "gdrive:<email>", segments "folderId|Folder name". */
object DrivePlaces {
    const val PREFIX = "gdrive:"
    fun rootFor(email: String) = PREFIX + email
    fun emailOf(rootUri: String): String? = if (rootUri.startsWith(PREFIX)) rootUri.removePrefix(PREFIX) else null
    fun segment(f: DriveFile) = "${f.id}|${f.name}"
    fun nameOf(segment: String) = segment.substringAfter('|', segment)
    fun idOf(segment: String) = segment.substringBefore('|')
}

/** Contents of one cloud folder (Google Drive or OneDrive), listed straight from the service (no app needed). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DriveFolderView(
    email: String,
    segments: List<String>,
    client: CloudDriveApi,
    onOpenFolder: (DriveFile) -> Unit,
    onOpenFile: (Uri, String, String) -> Unit,
    onReconnect: () -> Unit,
    onStatusMessage: (String) -> Unit,
    largeIcons: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val folderId = segments.lastOrNull()?.let { DrivePlaces.idOf(it) } ?: "root"
    var reload by remember { mutableIntStateOf(0) }
    var items by remember(email, folderId) { mutableStateOf<List<DriveFile>?>(null) }
    var error by remember(email, folderId) { mutableStateOf<String?>(null) }
    var needsSignIn by remember(email, folderId) { mutableStateOf(false) }
    var quota by remember(email) { mutableStateOf<DriveQuota?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var search by remember(email) { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<DriveFile?>(null) }
    var renameTarget by remember { mutableStateOf<DriveFile?>(null) }
    var renameText by remember { mutableStateOf("") }
    var newFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("New folder") }

    LaunchedEffect(email, folderId, reload, search) {
        error = null; needsSignIn = false
        try {
            items = client.list(email, folderId, search.trim().ifBlank { null })
        } catch (e: DriveAuthException) {
            needsSignIn = true; items = emptyList()
        } catch (e: Exception) {
            error = e.message ?: "Couldn't reach ${client.serviceName}."; items = emptyList()
        }
    }
    LaunchedEffect(email) { quota = client.quota(email) }

    fun open(f: DriveFile) {
        when {
            f.isFolder -> onOpenFolder(f)
            f.isGoogleDoc -> f.webViewLink?.let {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            } ?: onStatusMessage("This file has no link to open.")
            else -> scope.launch {
                busy = "Downloading ${f.name}…"
                runCatching { client.download(email, f) }
                    .onSuccess { onOpenFile(it, f.name, f.mimeType) }
                    .onFailure { onStatusMessage("Couldn't download ${f.name}: ${it.message}") }
                busy = null
            }
        }
    }

    fun act(label: String, block: suspend () -> Unit) = scope.launch {
        busy = label
        runCatching { block() }.onSuccess { reload++ }.onFailure { onStatusMessage("${client.serviceName}: ${it.message}") }
        busy = null
    }

    @Composable
    fun ItemMenu(f: DriveFile) {
        DropdownMenu(expanded = menuFor == f, onDismissRequest = { menuFor = null }) {
            DropdownMenuItem(text = { Text("Open") }, onClick = { menuFor = null; open(f) })
            f.webViewLink?.let { link ->
                DropdownMenuItem(text = { Text("Open in browser") }, onClick = {
                    menuFor = null
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                })
            }
            DropdownMenuItem(text = { Text("Rename") }, onClick = { menuFor = null; renameTarget = f; renameText = f.name })
            DropdownMenuItem(text = { Text("Move to ${client.trashName}") }, onClick = {
                menuFor = null
                act("Moving ${f.name} to Trash…") { client.trash(email, f.id) }
                onStatusMessage("Moved ${f.name} to ${client.trashName} (you can restore it from the website for a while).")
            })
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Account bar: email, storage used, New folder, Search, Refresh
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f)).padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(email, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                quota?.let { q ->
                    if (q.limitBytes > 0) {
                        LinearProgressIndicator(progress = { (q.usedBytes.toFloat() / q.limitBytes).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(0.6f).padding(vertical = 3.dp))
                        Text("${gb(q.limitBytes - q.usedBytes)} free of ${gb(q.limitBytes)}", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else Text("${gb(q.usedBytes)} used", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedTextField(
                value = search, onValueChange = { search = it }, singleLine = true,
                placeholder = { Text("Search ${client.serviceName}", style = MaterialTheme.typography.bodySmall) },
                leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(16.dp)) },
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.width(200.dp).height(48.dp)
            )
            TextButton(onClick = { newFolderName = "New folder"; newFolder = true }) {
                Icon(Icons.Default.CreateNewFolder, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("New folder")
            }
            TextButton(onClick = { reload++ }) { Icon(Icons.Default.Refresh, "Refresh", Modifier.size(18.dp)) }
        }
        busy?.let { Text(it, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 10.dp, top = 4.dp)); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        HorizontalDivider()

        when {
            needsSignIn -> Message(
                "Sign in to ${client.serviceName} again",
                "${client.serviceName} needs you to confirm access for $email.",
                "Sign in…", onReconnect
            )
            error != null -> Message(
                "Couldn't open ${client.serviceName}", error!!,
                "Try again", { reload++ }
            )
            items == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items!!.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (search.isBlank()) "This folder is empty." else "Nothing matches \"$search\".", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            largeIcons -> androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(112.dp),
                modifier = Modifier.fillMaxSize().padding(6.dp)
            ) {
                items(items!!.size, key = { items!![it].id }) { idx ->
                    val f = items!![idx]
                    val asItem = SafFileItem(Uri.EMPTY, f.name, f.isFolder, f.mimeType, f.sizeBytes, f.modifiedMillis)
                    Box {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(4.dp)
                                .combinedClickable(onClick = { open(f) }, onLongClick = { menuFor = f })
                                .padding(6.dp)
                        ) {
                            FileGlyph(asItem, 64.dp)
                            Spacer(Modifier.height(4.dp))
                            Text(f.name, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                        ItemMenu(f)
                    }
                }
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(items!!, key = { it.id }) { f ->
                    val asItem = SafFileItem(Uri.EMPTY, f.name, f.isFolder, f.mimeType, f.sizeBytes, f.modifiedMillis)
                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .combinedClickable(onClick = { open(f) }, onLongClick = { menuFor = f })
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            FileGlyph(asItem, 22.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(f.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(ExplorerPolicy.formatDate(f.modifiedMillis), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(130.dp))
                            Text(
                                if (f.isFolder) "" else if (f.isGoogleDoc) "Google file" else ExplorerPolicy.formatSize(asItem),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End, modifier = Modifier.width(80.dp)
                            )
                        }
                        ItemMenu(f)
                    }
                }
            }
        }
    }

    renameTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename") },
            text = { OutlinedTextField(renameText, { renameText = it }, singleLine = true) },
            confirmButton = { Button(onClick = { renameTarget = null; act("Renaming…") { client.rename(email, t.id, renameText.trim()) } },
                enabled = renameText.isNotBlank()) { Text("Rename") } },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }
    if (newFolder) {
        AlertDialog(
            onDismissRequest = { newFolder = false },
            title = { Text("New folder") },
            text = { OutlinedTextField(newFolderName, { newFolderName = it }, singleLine = true) },
            confirmButton = { Button(onClick = { newFolder = false; act("Creating folder…") { client.createFolder(email, folderId, newFolderName.trim()) } },
                enabled = newFolderName.isNotBlank()) { Text("Create") } },
            dismissButton = { TextButton(onClick = { newFolder = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun Message(title: String, body: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onAction) { Text(action) }
    }
}

private fun gb(b: Long): String = if (b >= 1024L * 1024 * 1024) "%.1f GB".format(b / (1024.0 * 1024 * 1024)) else "%.0f MB".format(b / (1024.0 * 1024))
