package com.folddesk.os.files

import androidx.compose.material3.IconButton
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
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

    // Offline copies ("Make available offline").
    val offline = remember { OfflineCloudStore.get(context) }
    val service = client.serviceName
    val offlineKeys by offline.offlineKeys.collectAsState()
    val rootKeys by offline.rootKeys.collectAsState()
    val syncs by offline.syncs.collectAsState()
    /** True when the list shown is the copy saved on the phone (no internet / not signed in). */
    var offlineMode by remember(email, folderId) { mutableStateOf(false) }
    var removeTarget by remember { mutableStateOf<OfflineRoot?>(null) }
    fun keyOf(f: DriveFile) = offline.key(service, email, f.id)

    LaunchedEffect(email, folderId, reload, search) {
        error = null; needsSignIn = false
        val text = search.trim().ifBlank { null }
        try {
            val list = client.list(email, folderId, text)
            items = list; offlineMode = false
            if (text == null) offline.rememberListing(service, email, folderId, list)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // No internet (or sign-in can't be checked): show what's saved on the phone, if anything.
            val saved = if (text == null) offline.cachedListing(service, email, folderId)
            else offline.searchCached(service, email, text).takeIf { offlineKeys.isNotEmpty() }
            if (saved != null) {
                items = saved; offlineMode = true
            } else if (e is DriveAuthException) {
                needsSignIn = true; items = emptyList()
            } else {
                error = e.message ?: "Couldn't reach ${client.serviceName}."; items = emptyList()
            }
        }
    }
    LaunchedEffect(email) { quota = client.quota(email) }

    fun openCopy(copy: OfflineCopy) = onOpenFile(offline.uriOf(copy), copy.name, copy.mime)

    fun open(f: DriveFile) {
        val copy = if (f.isFolder) null else offline.copyOf(keyOf(f))
        when {
            f.isFolder -> onOpenFolder(f)
            // Offline: open the copy on the phone, or explain why it can't open.
            offlineMode -> if (copy != null) openCopy(copy)
                else onStatusMessage("${f.name} isn't available offline. Connect to the internet, or use \"Make available offline\" next time.")
            f.isGoogleDoc -> f.webViewLink?.let {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            } ?: copy?.let { openCopy(it) } ?: onStatusMessage("This file has no link to open.")
            // Saved copy is up to date: open it instantly, no download.
            copy != null && copy.modifiedMillis == f.modifiedMillis -> openCopy(copy)
            else -> scope.launch {
                busy = "Downloading ${f.name}…"
                runCatching { client.download(email, f) }
                    .onSuccess { uri ->
                        offline.adoptDownload(service, email, f, uri)
                        onOpenFile(uri, f.name, f.mimeType)
                    }
                    .onFailure { err ->
                        // Download failed (connection dropped?): fall back to an older saved copy.
                        if (copy != null) { openCopy(copy); onStatusMessage("Opened the copy saved on this phone (couldn't download the latest).") }
                        else onStatusMessage("Couldn't download ${f.name}: ${err.message}")
                    }
                busy = null
            }
        }
    }

    fun makeOffline(f: DriveFile) {
        if (f.isGoogleDoc && (client !is com.folddesk.os.gdrive.GoogleDriveClient ||
                com.folddesk.os.gdrive.GoogleDriveClient.exportFormat(f.mimeType) == null)) {
            onStatusMessage("${f.name} is a Google file type that can't be saved offline.")
            return
        }
        onStatusMessage("Making ${f.name} available offline…")
        offline.makeAvailable(client, email, f) { onStatusMessage(it) }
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
            HorizontalDivider()
            val k = keyOf(f)
            when {
                offline.isSyncing(k) || syncs[k]?.running == true -> DropdownMenuItem(
                    text = { Text("Stop making available offline") },
                    leadingIcon = { Icon(Icons.Default.CloudOff, null) },
                    onClick = { menuFor = null; offline.cancel(k) })
                k in rootKeys -> {
                    if (!offlineMode) DropdownMenuItem(text = { Text("Update offline copy") },
                        leadingIcon = { Icon(Icons.Default.Refresh, null) },
                        onClick = { menuFor = null; makeOffline(f) })
                    DropdownMenuItem(
                        text = { Text("Remove offline copy") },
                        leadingIcon = { Icon(Icons.Default.CloudOff, null) },
                        onClick = { menuFor = null; removeTarget = offline.root(k) })
                }
                k in offlineKeys -> DropdownMenuItem(
                    text = { Text("Available offline with \"${offline.rootNameFor(k) ?: "a folder"}\"") },
                    leadingIcon = { Icon(Icons.Default.CheckCircle, null, tint = OfflineGreen) },
                    enabled = false, onClick = {})
                !offlineMode -> DropdownMenuItem(
                    text = { Text("Make available offline") },
                    leadingIcon = { Icon(Icons.Default.CheckCircle, null, tint = OfflineGreen) },
                    onClick = { menuFor = null; makeOffline(f) })
            }
            if (!offlineMode) {
                HorizontalDivider()
                DropdownMenuItem(text = { Text("Rename") }, onClick = { menuFor = null; renameTarget = f; renameText = f.name })
                DropdownMenuItem(text = { Text("Move to ${client.trashName}") }, onClick = {
                    menuFor = null
                    act("Moving ${f.name} to Trash…") { client.trash(email, f.id) }
                    onStatusMessage("Moved ${f.name} to ${client.trashName} (you can restore it from the website for a while).")
                })
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Account bar on ONE line: e-mail with storage under it, then a compact search box, New folder, Refresh.
        // The search box is a slim pill (not a tall Material text field), so the file list keeps the space.
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
        ) {
            val narrow = maxWidth < 620.dp
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(email, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    quota?.let { q ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (q.limitBytes > 0) {
                                LinearProgressIndicator(
                                    progress = { (q.usedBytes.toFloat() / q.limitBytes).coerceIn(0f, 1f) },
                                    modifier = Modifier.width(if (narrow) 28.dp else 56.dp).height(3.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                when {
                                    q.limitBytes <= 0 -> "${gb(q.usedBytes)} used"
                                    narrow -> "${gb(q.limitBytes - q.usedBytes)} free"
                                    else -> "${gb(q.limitBytes - q.usedBytes)} free of ${gb(q.limitBytes)}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                val pill = RoundedCornerShape(6.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = (if (narrow) Modifier.weight(1f) else Modifier.width(240.dp))
                        .height(34.dp)
                        .clip(pill)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), pill)
                        .padding(horizontal = 8.dp)
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (search.isEmpty()) Text("Search ${client.serviceName}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        androidx.compose.foundation.text.BasicTextField(
                            value = search,
                            onValueChange = { search = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search ${client.serviceName}" }
                        )
                    }
                }
                if (!offlineMode) {
                    if (narrow) IconButton(onClick = { newFolderName = "New folder"; newFolder = true }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.CreateNewFolder, "New folder", Modifier.size(18.dp))
                    } else TextButton(onClick = { newFolderName = "New folder"; newFolder = true }) {
                        Icon(Icons.Default.CreateNewFolder, "New folder", Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp)); Text("New folder")
                    }
                }
                IconButton(onClick = { reload++ }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.Refresh, "Refresh", Modifier.size(18.dp))
                }
            }
        }
        busy?.let { Text(it, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 10.dp, top = 4.dp)); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (offlineMode) Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer).padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Icon(Icons.Default.CloudOff, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Spacer(Modifier.width(8.dp))
            Text("You're offline. Showing what's saved on this phone; items with a ✓ open without internet.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.weight(1f))
            TextButton(onClick = { reload++ }) { Text("Retry") }
        }
        // Folders being made available offline in this account.
        syncs.filterKeys { it.startsWith("$service|$email|") }.forEach { (k, sync) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp)) {
                Text(sync.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (sync.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f))
                if (sync.running) TextButton(onClick = { offline.cancel(k) }) { Text("Stop") }
            }
            if (sync.running) {
                if (sync.totalBytes > 0) LinearProgressIndicator(
                    progress = { (sync.doneBytes.toFloat() / sync.totalBytes).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp))
                else if (sync.totalFiles > 0) LinearProgressIndicator(
                    progress = { (sync.doneFiles.toFloat() / sync.totalFiles).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp))
                else LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 10.dp))
            }
        }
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
                    val isOffline = keyOf(f) in offlineKeys
                    Box {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(4.dp)
                                .alpha(if (offlineMode && !isOffline) 0.45f else 1f)
                                .combinedClickable(onClick = { open(f) }, onLongClick = { menuFor = f })
                                .padding(6.dp)
                        ) {
                            Box {
                                FileGlyph(asItem, 64.dp)
                                if (isOffline) OfflineBadge(Modifier.align(Alignment.BottomStart), 18.dp)
                            }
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
                    val isOffline = keyOf(f) in offlineKeys
                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .alpha(if (offlineMode && !isOffline) 0.45f else 1f)
                                .combinedClickable(onClick = { open(f) }, onLongClick = { menuFor = f })
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            FileGlyph(asItem, 22.dp)
                            Spacer(Modifier.width(10.dp))
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Text(f.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                if (isOffline) { Spacer(Modifier.width(6.dp)); OfflineBadge(Modifier, 14.dp) }
                            }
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
    removeTarget?.let { r ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("Remove offline copy?") },
            text = {
                Text("\"${r.name}\" will be removed from this phone and free about ${DriveCapacities.formatGb(r.bytes)}. " +
                    "Nothing is deleted from ${client.serviceName}; you'll need internet to open it again.")
            },
            confirmButton = {
                Button(onClick = {
                    removeTarget = null
                    scope.launch {
                        val freed = offline.remove(r.key)
                        onStatusMessage("Removed the offline copy of ${r.name} (${DriveCapacities.formatGb(freed)} freed). It's still in ${client.serviceName}.")
                        if (offlineMode) reload++
                    }
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removeTarget = null }) { Text("Cancel") } }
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

private val OfflineGreen = Color(0xFF2E9E4F)

/** Windows-style green "available offline" check mark. */
@Composable
private fun OfflineBadge(modifier: Modifier, size: androidx.compose.ui.unit.Dp) {
    Box(modifier.size(size).background(Color.White, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.CheckCircle, contentDescription = "Available offline", tint = OfflineGreen, modifier = Modifier.size(size))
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
