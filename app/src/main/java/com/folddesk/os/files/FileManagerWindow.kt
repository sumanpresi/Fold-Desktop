package com.folddesk.os.files

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.key
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Usb
import com.folddesk.os.androidintegration.StorageLocation
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.folddesk.os.androidintegration.AndroidIntegrationManager
import com.folddesk.os.windowmanager.WindowPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class FileTransferBuffer(
    val item: SafFileItem,
    val isMove: Boolean
)

@Composable
fun FileManagerWindow(
    authorizedTreeUri: String?,
    payload: WindowPayload,
    fileRepository: SafFileRepository,
    integrationManager: AndroidIntegrationManager,
    onPayloadChange: ((WindowPayload) -> WindowPayload) -> Unit,
    onRequestAuthorizeFolder: () -> Unit,
    onOpenInViewer: (Uri, String, String) -> Unit,
    onOpenInEditor: (Uri, String) -> Unit,
    onStatusMessage: (String) -> Unit,
    storageLocations: List<StorageLocation> = emptyList(),
    onRequestAddLocation: () -> Unit = {}
) {
    var dualPane by remember { mutableStateOf(payload.dualPane) }
    var transferBuffer by remember { mutableStateOf<FileTransferBuffer?>(null) }
    var activeTransferJob by remember { mutableStateOf<Job?>(null) }
    var transferLabel by remember { mutableStateOf<String?>(null) }
    var transferCopiedBytes by remember { mutableLongStateOf(0L) }
    var transferTotalBytes by remember { mutableLongStateOf(0L) }

    // Each pane can show a different location (main folder, USB drive, SD card, other granted folders),
    // so files can be copied or moved between them with the progress bar below.
    val leftRoot = payload.leftRootUri?.takeIf { it != ExplorerPolicy.THIS_PC } ?: authorizedTreeUri
    val rightRoot = payload.rightRootUri ?: authorizedTreeUri
    val hasValidPermission = remember(leftRoot) {
        fileRepository.hasPersistedTreePermission(leftRoot)
    }
    val locationOptions = remember(storageLocations, authorizedTreeUri) {
        val main = authorizedTreeUri?.let { listOf(StorageLocation(it, "Main folder", false)) } ?: emptyList()
        (main + storageLocations.filter { it.uri != authorizedTreeUri }).distinctBy { it.uri }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        val allowDualPane = maxWidth >= 520.dp
        val effectiveDualPane = dualPane && allowDualPane

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = onRequestAuthorizeFolder) {
                    Text(
                        when {
                            authorizedTreeUri == null -> "Authorize Folder"
                            !hasValidPermission -> "Re-authorize"
                            else -> "Change Root"
                        }
                    )
                }
                if (allowDualPane) {
                    OutlinedButton(onClick = {
                        dualPane = !dualPane
                        onPayloadChange { it.copy(dualPane = dualPane) }
                    }) {
                        Icon(Icons.Default.ViewColumn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (dualPane) "Single Pane" else "Dual Pane")
                    }
                }
                if (transferBuffer != null) {
                    Text(
                        text = "${if (transferBuffer!!.isMove) "Move" else "Copy"}: ${transferBuffer!!.item.name}",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            DevicesAndDrivesSection(
                refreshKey = storageLocations,
                onOpenDrive = { drive ->
                    val target = if (drive.isInternal) authorizedTreeUri
                    else drive.treeUri
                        ?: storageLocations.firstOrNull { it.isExternalDrive && it.label.equals(drive.label, ignoreCase = true) }?.uri
                        ?: storageLocations.firstOrNull { it.isExternalDrive }?.uri
                    if (target != null) {
                        onPayloadChange { it.copy(leftRootUri = target, leftPanePath = emptyList()) }
                    } else if (drive.isInternal) {
                        onRequestAuthorizeFolder()
                    } else {
                        onRequestAddLocation()
                    }
                }
            )

            // Live Verified Transfer Progress Bar with Safe Cancellation
            if (transferLabel != null) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val pct = if (transferTotalBytes > 0L) " • ${(transferCopiedBytes * 100 / transferTotalBytes).coerceIn(0, 100)}%" else ""
                            Text(
                                text = "$transferLabel (${formatBytes(transferCopiedBytes)}" +
                                    (if (transferTotalBytes > 0L) " of ${formatBytes(transferTotalBytes)}" else "") + ")$pct",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                activeTransferJob?.cancel()
                                activeTransferJob = null
                                transferLabel = null
                                onStatusMessage("File transfer cancelled cleanly; partial copy removed.")
                            }) {
                                Text("Cancel")
                            }
                        }
                        if (transferTotalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { (transferCopiedBytes.toFloat() / transferTotalBytes.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            if (leftRoot == null || !hasValidPermission) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (authorizedTreeUri == null) "No folder authorized yet."
                        else "Previously authorized folder permission expired or folder is unavailable.",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "FoldDesk OS uses Android Storage Access Framework (SAF). Only the folder you explicitly approve is accessible.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val rootUri = remember(leftRoot) { Uri.parse(leftRoot) }
                val rightRootUri = remember(rightRoot, leftRoot) { Uri.parse(rightRoot ?: leftRoot) }
                Row(modifier = Modifier.fillMaxSize()) {
                  Column(Modifier.weight(1f).fillMaxHeight()) {
                    LocationPicker(
                        current = leftRoot,
                        options = locationOptions,
                        onSelect = { uri -> onPayloadChange { it.copy(leftRootUri = uri, leftPanePath = emptyList()) } },
                        onAdd = onRequestAddLocation
                    )
                    key(rootUri) {
                    FilePane(
                        rootUri = rootUri,
                        initialRelativeSegments = payload.leftPanePath,
                        initialSearch = payload.fileSearchQuery,
                        fileRepository = fileRepository,
                        integrationManager = integrationManager,
                        transferBuffer = transferBuffer,
                        onSetTransferBuffer = { transferBuffer = it },
                        onStartTransfer = { job, label ->
                            activeTransferJob = job
                            transferLabel = label
                        },
                        onTransferProgress = { copied, total ->
                            transferCopiedBytes = copied
                            transferTotalBytes = total
                        },
                        onTransferFinished = {
                            activeTransferJob = null
                            transferLabel = null
                        },
                        onPathChanged = { segs -> onPayloadChange { it.copy(leftPanePath = segs) } },
                        onSearchChanged = { q -> onPayloadChange { it.copy(fileSearchQuery = q) } },
                        onOpenInViewer = onOpenInViewer,
                        onOpenInEditor = onOpenInEditor,
                        onStatusMessage = onStatusMessage,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                    }
                  }
                    if (effectiveDualPane) {
                        VerticalDivider(modifier = Modifier.padding(horizontal = 6.dp))
                      Column(Modifier.weight(1f).fillMaxHeight()) {
                        LocationPicker(
                            current = rightRoot,
                            options = locationOptions,
                            onSelect = { uri -> onPayloadChange { it.copy(rightRootUri = uri, rightPanePath = emptyList()) } },
                            onAdd = onRequestAddLocation
                        )
                        key(rightRootUri) {
                        FilePane(
                            rootUri = rightRootUri,
                            initialRelativeSegments = payload.rightPanePath,
                            initialSearch = "",
                            fileRepository = fileRepository,
                            integrationManager = integrationManager,
                            transferBuffer = transferBuffer,
                            onSetTransferBuffer = { transferBuffer = it },
                            onStartTransfer = { job, label ->
                                activeTransferJob = job
                                transferLabel = label
                            },
                            onTransferProgress = { copied, total ->
                                transferCopiedBytes = copied
                                transferTotalBytes = total
                            },
                            onTransferFinished = {
                                activeTransferJob = null
                                transferLabel = null
                            },
                            onPathChanged = { segs -> onPayloadChange { it.copy(rightPanePath = segs) } },
                            onSearchChanged = {},
                            onOpenInViewer = onOpenInViewer,
                            onOpenInEditor = onOpenInEditor,
                            onStatusMessage = onStatusMessage,
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                        }
                      }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilePane(
    rootUri: Uri,
    initialRelativeSegments: List<String>,
    initialSearch: String,
    fileRepository: SafFileRepository,
    integrationManager: AndroidIntegrationManager,
    transferBuffer: FileTransferBuffer?,
    onSetTransferBuffer: (FileTransferBuffer?) -> Unit,
    onStartTransfer: (Job, String) -> Unit,
    onTransferProgress: (Long, Long) -> Unit,
    onTransferFinished: () -> Unit,
    onPathChanged: (List<String>) -> Unit,
    onSearchChanged: (String) -> Unit,
    onOpenInViewer: (Uri, String, String) -> Unit,
    onOpenInEditor: (Uri, String) -> Unit,
    onStatusMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootDoc = remember(rootUri) { DocumentFile.fromTreeUri(context, rootUri) }
    var pathStack by remember(rootUri) {
        mutableStateOf(fileRepository.resolvePathFromRoot(rootDoc, initialRelativeSegments))
    }
    var items by remember { mutableStateOf<List<SafFileItem>>(emptyList()) }
    var search by remember { mutableStateOf(initialSearch) }
    var reloadKey by remember { mutableStateOf(0) }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<SafFileItem?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<SafFileItem?>(null) }

    val currentDoc = pathStack.lastOrNull()

    LaunchedEffect(currentDoc, reloadKey) {
        if (currentDoc != null) {
            items = fileRepository.listChildrenFromDocument(currentDoc)
        }
    }

    fun updateStack(newStack: List<DocumentFile>) {
        pathStack = newStack
        val relSegments = newStack.drop(1).mapNotNull { it.name }
        onPathChanged(relSegments)
    }

    val filtered = remember(items, search) {
        if (search.isBlank()) items
        else items.filter { it.name.contains(search, ignoreCase = true) }
    }

    Column(modifier = modifier) {
        // Clickable Breadcrumb Navigation Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(
                onClick = { if (pathStack.size > 1) updateStack(pathStack.dropLast(1)) },
                enabled = pathStack.size > 1,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Up folder", modifier = Modifier.size(18.dp))
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pathStack.forEachIndexed { idx, doc ->
                    Text(
                        text = doc.name ?: "Root",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (idx == pathStack.lastIndex) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clickable { updateStack(pathStack.take(idx + 1)) }
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                    if (idx < pathStack.lastIndex) {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            IconButton(onClick = { showNewFolderDialog = true }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.CreateNewFolder, contentDescription = "New folder", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { reloadKey++ }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
            }
            if (transferBuffer != null && currentDoc != null) {
                TextButton(
                    onClick = {
                        val buffer = transferBuffer
                        val verb = if (buffer.isMove) "Moving & Verifying" else "Copying & Verifying"
                        val job = scope.launch {
                            try {
                                val result = fileRepository.transferFileToFolder(
                                    sourceItem = buffer.item,
                                    targetFolder = currentDoc,
                                    isMove = buffer.isMove,
                                    onProgress = { copied, total -> onTransferProgress(copied, total) }
                                )
                                when (result) {
                                    is FileTransferResult.Success -> {
                                        onSetTransferBuffer(null)
                                        onStatusMessage(result.message)
                                    }
                                    is FileTransferResult.PartialSuccess -> {
                                        onSetTransferBuffer(null)
                                        onStatusMessage(result.warning)
                                    }
                                    is FileTransferResult.Failure -> {
                                        onStatusMessage(result.error)
                                    }
                                }
                                reloadKey++
                            } catch (_: CancellationException) {
                                reloadKey++
                            } finally {
                                onTransferFinished()
                            }
                        }
                        onStartTransfer(job, "$verb ${buffer.item.name}")
                    }
                ) {
                    Text("Paste")
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = {
                search = it
                onSearchChanged(it)
            },
            placeholder = { Text("Filter files...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        )

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(filtered, key = { it.uri.toString() }) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (item.isDirectory) {
                                val nextDoc = currentDoc?.findFile(item.name)
                                if (nextDoc != null && nextDoc.isDirectory) {
                                    updateStack(pathStack + nextDoc)
                                }
                            } else {
                                val lower = item.name.lowercase()
                                if (lower.endsWith(".txt") || lower.endsWith(".md")) {
                                    onOpenInEditor(item.uri, item.name)
                                } else {
                                    onOpenInViewer(item.uri, item.name, item.mimeType)
                                }
                            }
                        }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (item.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = if (item.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        if (!item.isDirectory) {
                            Text(
                                text = "${formatBytes(item.sizeBytes)} • ${item.mimeType}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (!item.isDirectory) {
                        IconButton(
                            onClick = { onSetTransferBuffer(FileTransferBuffer(item, isMove = false)) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = { onSetTransferBuffer(FileTransferBuffer(item, isMove = true)) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.DriveFileMove, contentDescription = "Move", modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                val res = integrationManager.openUriExternally(item.uri, item.mimeType)
                                onStatusMessage(res.message)
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.OpenInNew, contentDescription = "Open externally", modifier = Modifier.size(16.dp))
                        }
                    }
                    IconButton(
                        onClick = {
                            renameTarget = item
                            renameInput = item.name
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Rename", modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = { deleteTarget = item },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                    }
                }
                HorizontalDivider()
            }
        }
    }

    if (showNewFolderDialog && currentDoc != null) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = newFolderName
                    showNewFolderDialog = false
                    newFolderName = ""
                    scope.launch {
                        val ok = fileRepository.createFolder(currentDoc, name)
                        reloadKey++
                        onStatusMessage(if (ok) "Created folder $name." else "Folder already exists or could not be created.")
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") } }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("New name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val newName = renameInput
                    renameTarget = null
                    scope.launch {
                        val ok = fileRepository.renameItem(target.uri, newName)
                        reloadKey++
                        onStatusMessage(if (ok) "Renamed to $newName." else "Rename failed.")
                    }
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Confirm Delete") },
            text = { Text("Permanently delete '${target.name}'? This requires your explicit confirmation and cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch {
                        val ok = fileRepository.deleteItem(target.uri)
                        reloadKey++
                        onStatusMessage(if (ok) "Deleted ${target.name}." else "Delete failed.")
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 0L) return "Unknown size"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format("%.1f MB", mb)
}

/** Location menu above a pane: main folder, attached drives and other granted folders. */
@Composable
private fun LocationPicker(
    current: String?,
    options: List<StorageLocation>,
    onSelect: (String) -> Unit,
    onAdd: () -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.uri == current }?.label ?: "Main folder"
    Box {
        TextButton(onClick = { open = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
            Icon(
                if (options.firstOrNull { it.uri == current }?.isExternalDrive == true) Icons.Default.Usb else Icons.Default.Folder,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ArrowDropDown, contentDescription = "Change location", modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { loc ->
                DropdownMenuItem(
                    text = { Text(loc.label) },
                    leadingIcon = { Icon(if (loc.isExternalDrive) Icons.Default.Usb else Icons.Default.Folder, contentDescription = null) },
                    onClick = { open = false; onSelect(loc.uri) }
                )
            }
            DropdownMenuItem(
                text = { Text("Add a folder or drive…") },
                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                onClick = { open = false; onAdd() }
            )
        }
    }
}
