package com.folddesk.os.files

import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.folddesk.os.androidintegration.StorageLocation
import com.folddesk.os.windowmanager.WindowPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A standard phone folder shown in the Explorer's left pane, like Windows' Quick access. */
data class KnownFolder(val label: String, val docId: String, val icon: ImageVector, val tint: Color)

enum class ExplorerSortField { NAME, DATE, TYPE, SIZE }

/** Pure, JVM-testable helpers for the Windows-style File Explorer. */
object ExplorerPolicy {
    const val THIS_PC = "folddesk:thispc"
    const val PHONE = "folddesk:phone"
    const val RECYCLE = "folddesk:recycle"
    const val PRIMARY_ROOT_DOC_ID = "primary:"
    const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    val knownFolders = listOf(
        KnownFolder("Documents", "primary:Documents", Icons.Default.Description, Color(0xFF6CA8FF)),
        KnownFolder("Downloads", "primary:Download", Icons.Default.Download, Color(0xFF4FC3F7)),
        KnownFolder("Pictures", "primary:Pictures", Icons.Default.Image, Color(0xFF81C784)),
        KnownFolder("Camera", "primary:DCIM", Icons.Default.CameraAlt, Color(0xFFFFB74D)),
        KnownFolder("Music", "primary:Music", Icons.Default.MusicNote, Color(0xFFF06292)),
        KnownFolder("Videos", "primary:Movies", Icons.Default.Movie, Color(0xFFBA68C8))
    )

    /** Folders first (like Windows), then by the chosen column. */
    fun sort(items: List<SafFileItem>, field: ExplorerSortField, ascending: Boolean): List<SafFileItem> {
        val cmp: Comparator<SafFileItem> = when (field) {
            ExplorerSortField.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            ExplorerSortField.DATE -> compareBy { it.lastModified }
            ExplorerSortField.TYPE -> compareBy<SafFileItem, String>(String.CASE_INSENSITIVE_ORDER) { typeOf(it) }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            ExplorerSortField.SIZE -> compareBy { it.sizeBytes }
        }
        val ordered = if (ascending) cmp else cmp.reversed()
        return items.sortedWith(compareBy<SafFileItem> { !it.isDirectory }.then(ordered))
    }

    fun typeOf(item: SafFileItem): String {
        if (item.isDirectory) return "File folder"
        val ext = item.name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "" -> "File"
            "txt" -> "Text Document"
            "md" -> "Markdown File"
            "pdf" -> "PDF Document"
            "doc", "docx" -> "Word Document"
            "xls", "xlsx" -> "Excel Worksheet"
            "ppt", "pptx" -> "PowerPoint Presentation"
            "csv" -> "CSV File"
            "jpg", "jpeg", "png", "webp", "heic", "gif" -> "${ext.uppercase()} Image"
            "mp4", "mkv", "mov" -> "Video"
            "mp3", "m4a", "wav", "flac" -> "Audio"
            "zip", "rar", "7z" -> "Compressed Folder"
            "apk" -> "Android App"
            else -> "${ext.uppercase()} File"
        }
    }

    /** Windows-style size: "2 KB", "4.5 MB". Folders show no size. */
    fun formatSize(item: SafFileItem): String {
        if (item.isDirectory) return ""
        val b = item.sizeBytes
        return when {
            b < 1024 -> if (b == 0L) "0 KB" else "1 KB"
            b < 1024L * 1024 -> "${(b + 1023) / 1024} KB"
            b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / (1024.0 * 1024))
            else -> "%.2f GB".format(b / (1024.0 * 1024 * 1024))
        }
    }

    fun formatDate(millis: Long): String =
        if (millis <= 0L) "" else SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault()).format(Date(millis))

    /** The granted tree whose top folder is exactly this known folder, if the user allowed it before. */
    fun grantedTreeFor(docId: String, grantedTreeUris: List<String>): String? = grantedTreeUris.firstOrNull { uri ->
        runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(uri)) }.getOrNull() == docId
    }
}

private data class ExplorerPlace(val rootUri: String, val segments: List<String>)

/**
 * Windows 11-style File Explorer (used in the Windows 11 styles). It runs on FoldDesk's real file manager:
 * Android's folder permissions (SAF), verified copy/move with progress, rename, delete and new folders.
 *
 * Layout like a PC: toolbar (New, Cut, Copy, Paste, Rename, Delete, Sort) with Back/Forward/Up, a breadcrumb
 * and search; a left pane with Quick access folders and This PC drives; and a details list with Name,
 * Date modified, Type and Size columns. Tap selects, double-tap opens, long-press or right-click shows the menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExplorerWindow(
    authorizedTreeUri: String?,
    payload: WindowPayload,
    fileRepository: SafFileRepository,
    onPayloadChange: ((WindowPayload) -> WindowPayload) -> Unit,
    onOpenFile: (Uri, String, String) -> Unit,
    onStatusMessage: (String) -> Unit,
    storageLocations: List<StorageLocation>,
    onRequestFolderGrant: (Uri?) -> Unit,
    onOpenExternalDrive: (DriveCapacity) -> Unit,
    onOpenInNewWindow: (rootUri: String, segments: List<String>) -> Unit = { _, _ -> },
    onOpenRecycleBin: () -> Unit = {},
    /** Android apps that can open a MIME type: (package, label). */
    appsThatOpen: (String) -> List<Pair<String, String>> = { emptyList() },
    /** Opens the file in that Android app as a pop-up window. */
    onOpenInPopup: (Uri, String, String) -> Unit = { _, _, _ -> },
    /** Stops FoldDesk's access to an allowed folder or cloud account ("Disconnect"). */
    onReleaseLocation: (String) -> Unit = {},
    /** Opens the phone's gallery app as a pop-up window. */
    onOpenGallery: () -> Unit = {},
    /** Opens the Files app's own Trash (for files deleted outside FoldDesk). */
    onOpenPhoneTrash: () -> Unit = {},
    /** Google accounts connected directly (Google sign-in inside FoldDesk). */
    driveAccounts: List<String> = emptyList(),
    driveClient: com.folddesk.os.gdrive.GoogleDriveClient? = null,
    onConnectGoogleDrive: () -> Unit = {},
    onDisconnectGoogleDrive: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Every tree the user has allowed (main folder, quick-access folders, drives).
    val grantedTrees = remember(storageLocations, authorizedTreeUri) {
        (listOfNotNull(authorizedTreeUri) + storageLocations.map { it.uri }).distinct()
    }

    val startRoot = payload.leftRootUri ?: authorizedTreeUri ?: ExplorerPolicy.THIS_PC
    var place by remember { mutableStateOf(ExplorerPlace(startRoot, payload.leftPanePath)) }
    LaunchedEffect(payload.leftRootUri) {
        payload.leftRootUri?.let { if (it != place.rootUri) place = ExplorerPlace(it, payload.leftPanePath) }
    }
    var backStack by remember { mutableStateOf(listOf<ExplorerPlace>()) }
    var forwardStack by remember { mutableStateOf(listOf<ExplorerPlace>()) }
    var pendingGrant by remember { mutableStateOf<KnownFolder?>(null) }
    var pendingCloud by remember { mutableStateOf<CloudProvider?>(null) }
    var awaitingGrant by remember { mutableStateOf<KnownFolder?>(null) }
    val cloudProviders = remember(storageLocations) { CloudProviders.discover(context) }
    val cloudLocations = storageLocations.filter { it.isCloud }

    fun go(next: ExplorerPlace, remember: Boolean = true) {
        if (next == place) return
        if (remember) { backStack = backStack + place; forwardStack = emptyList() }
        place = next
        pendingGrant = null
        pendingCloud = null
        onPayloadChange { it.copy(leftRootUri = next.rootUri, leftPanePath = next.segments) }
    }

    val isThisPc = place.rootUri == ExplorerPolicy.THIS_PC
    val isPhone = place.rootUri == ExplorerPolicy.PHONE
    val isRecycle = place.rootUri == ExplorerPolicy.RECYCLE
    val driveEmail = DrivePlaces.emailOf(place.rootUri)
    val isVirtual = place.rootUri.startsWith("folddesk:") || driveEmail != null
    val recycleBin = remember { RecycleBin(context.applicationContext) }
    val rootDoc = remember(place.rootUri) { if (isVirtual) null else runCatching { DocumentFile.fromTreeUri(context, Uri.parse(place.rootUri)) }.getOrNull() }
    val isPicturesRoot = ExplorerPolicy.grantedTreeFor("primary:Pictures", listOf(place.rootUri)) != null ||
        ExplorerPolicy.grantedTreeFor("primary:DCIM", listOf(place.rootUri)) != null
    val stack = remember(rootDoc, place.segments) { fileRepository.resolvePathFromRoot(rootDoc, place.segments) }
    val currentDoc = stack.lastOrNull()
    val rootLabel = remember(place.rootUri, storageLocations) {
        ExplorerPolicy.knownFolders.firstOrNull { ExplorerPolicy.grantedTreeFor(it.docId, listOf(place.rootUri)) != null }?.label
            ?: storageLocations.firstOrNull { it.uri == place.rootUri }?.let { loc ->
                if (loc.isCloud) loc.label.replace(" / ", " › ") else loc.label.substringAfterLast(" / ")
            }
            ?: rootDoc?.name ?: "Folder"
    }

    // As soon as Android grants the folder that was asked for, open it.
    LaunchedEffect(grantedTrees, awaitingGrant) {
        val f = awaitingGrant ?: return@LaunchedEffect
        ExplorerPolicy.grantedTreeFor(f.docId, grantedTrees)?.let { awaitingGrant = null; go(ExplorerPlace(it, emptyList())) }
    }
    var thisPcOpen by remember { mutableStateOf(true) }
    var phoneOpen by remember { mutableStateOf(false) }
    val phoneFolderUris = remember(grantedTrees) {
        grantedTrees.filter { uri ->
            runCatching { Uri.parse(uri).authority == ExplorerPolicy.EXTERNAL_STORAGE_AUTHORITY &&
                DocumentsContract.getTreeDocumentId(Uri.parse(uri)).startsWith("primary:") }.getOrDefault(false)
        }
    }
    fun phoneFolderLabel(uri: String): String =
        ExplorerPolicy.knownFolders.firstOrNull { ExplorerPolicy.grantedTreeFor(it.docId, listOf(uri)) != null }?.label
            ?: runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(uri)).substringAfter(':').substringAfterLast('/').ifBlank { "Phone storage" } }.getOrDefault("Folder")
    // Capacity for the "Phone storage" entry in the navigation pane, like Samsung My Files.
    val phoneDrive = remember(storageLocations) { DriveCapacities.read(context).firstOrNull { it.isInternal } }

    var items by remember { mutableStateOf<List<SafFileItem>>(emptyList()) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var sortField by remember { mutableStateOf(ExplorerSortField.NAME) }
    var sortAsc by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var clipboard by remember { mutableStateOf<Pair<List<SafFileItem>, Boolean>?>(null) } // items, isMove
    var progressLabel by remember { mutableStateOf<String?>(null) }
    var progressCopied by remember { mutableLongStateOf(0L) }
    var progressTotal by remember { mutableLongStateOf(0L) }
    var transferJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    var showNewMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var newItemDialog by remember { mutableStateOf<Boolean?>(null) } // true = folder, false = text file
    var newItemName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<SafFileItem?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteTargets by remember { mutableStateOf<List<SafFileItem>>(emptyList()) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var popupChooserFor by remember { mutableStateOf<SafFileItem?>(null) }
    var largeIcons by remember { mutableStateOf(false) }
    var showDetailsPane by remember { mutableStateOf(false) }
    var tickMode by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var batchRenameItems by remember { mutableStateOf<List<SafFileItem>>(emptyList()) }
    var dupGroups by remember { mutableStateOf<List<List<SafFileItem>>?>(null) }
    var dupStatus by remember { mutableStateOf<String?>(null) }
    var dupTicked by remember { mutableStateOf(setOf<String>()) }
    var dupJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    LaunchedEffect(currentDoc?.uri, reloadKey) {
        selected = emptySet()
        tickMode = false
        if (currentDoc == null) { items = emptyList(); return@LaunchedEffect }
        loading = true
        items = runCatching { fileRepository.listChildrenFromDocument(currentDoc) }.getOrDefault(emptyList())
            .filter { it.name != RecycleBin.BIN_FOLDER }
        loading = false
    }

    val shown = remember(items, search, sortField, sortAsc) {
        ExplorerPolicy.sort(items.filter { search.isBlank() || it.name.contains(search, ignoreCase = true) }, sortField, sortAsc)
    }
    val selectedItems = shown.filter { it.uri.toString() in selected }

    fun open(item: SafFileItem) {
        if (item.isDirectory) go(place.copy(segments = place.segments + item.name))
        else onOpenFile(item.uri, item.name, item.mimeType)
    }

    fun openKnown(folder: KnownFolder) {
        val granted = ExplorerPolicy.grantedTreeFor(folder.docId, grantedTrees)
        if (granted != null) { go(ExplorerPlace(granted, emptyList())); return }
        if (folder.docId == "primary:Download") {
            // Android 11+ refuses the Download folder itself, so explain first.
            go(ExplorerPlace(ExplorerPolicy.THIS_PC, emptyList()))
            pendingGrant = folder
            return
        }
        // One tap: Android's picker opens right at the folder; after "Use this folder" it opens here.
        awaitingGrant = folder
        onStatusMessage("Android asks once: tap \"Use this folder\", then Allow, to open ${folder.label} in File Explorer.")
        onRequestFolderGrant(DocumentsContract.buildDocumentUri(ExplorerPolicy.EXTERNAL_STORAGE_AUTHORITY, folder.docId))
    }

    fun toggle(key: String) { selected = if (key in selected) selected - key else selected + key }

    fun findDuplicates() {
        val root = currentDoc ?: return
        dupGroups = null; dupTicked = emptySet(); dupStatus = "Listing files…"
        dupJob = scope.launch {
            try {
                val files = fileRepository.listFilesRecursive(root)
                val candidates = DuplicateFinder.sameSizeGroups(files).flatten()
                val hashed = mutableListOf<Pair<SafFileItem, String>>()
                candidates.forEachIndexed { i, f ->
                    dupStatus = "Comparing contents… ${i + 1} of ${candidates.size} (${files.size} files in all)"
                    fileRepository.sha256Of(f.uri)?.let { hashed += f to it }
                }
                val groups = DuplicateFinder.groupByHash(hashed)
                dupGroups = groups
                dupTicked = groups.flatMap { it.drop(1) }.map { it.uri.toString() }.toSet()
                dupStatus = if (groups.isEmpty()) "No duplicates found in ${files.size} files." else null
            } catch (_: CancellationException) {
                dupStatus = null
            }
        }
    }

    /** Cloud app: open its connected folder like a drive; otherwise explain how to connect it. */
    fun openCloud(p: CloudProvider) {
        val loc = cloudLocations.firstOrNull { it.providerPackage == p.packageName }
        when {
            loc != null -> go(ExplorerPlace(loc.uri, emptyList()))
            p.installed -> { go(ExplorerPlace(ExplorerPolicy.THIS_PC, emptyList())); pendingGrant = null; pendingCloud = p }
            else -> if (!CloudProviders.openStore(context, p.packageName)) onStatusMessage("Install ${p.name} from the Play Store, then connect it here.")
        }
    }

    fun paste() {
        val (srcItems, isMove) = clipboard ?: return
        val target = currentDoc ?: return
        val files = srcItems.filter { !it.isDirectory }
        if (files.size < srcItems.size) onStatusMessage("Folders can't be copied yet; copying the files only.")
        if (files.isEmpty()) return
        transferJob = scope.launch {
            try {
                files.forEachIndexed { i, item ->
                    progressLabel = "${if (isMove) "Moving" else "Copying"} ${item.name} (${i + 1} of ${files.size})"
                    progressCopied = 0L; progressTotal = item.sizeBytes
                    when (val r = fileRepository.transferFileToFolder(item, target, isMove) { c, t -> progressCopied = c; progressTotal = t }) {
                        is FileTransferResult.Success -> onStatusMessage(r.message)
                        is FileTransferResult.PartialSuccess -> onStatusMessage(r.warning)
                        is FileTransferResult.Failure -> onStatusMessage(r.error)
                    }
                }
                if (isMove) clipboard = null
            } catch (_: CancellationException) {
                onStatusMessage("Transfer cancelled. Unfinished copies were removed; originals are untouched.")
            } finally {
                progressLabel = null
                transferJob = null
                reloadKey++
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val narrow = maxWidth < 620.dp
        val showType = maxWidth >= 760.dp
        Column(Modifier.fillMaxSize()) {
            // ── Toolbar: New ▾ | Cut Copy Paste Rename Delete | Sort ▾ ── breadcrumb ── search
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState())
                ) {
                    Box {
                        ToolbarButton(Icons.Default.Add, "New", enabled = currentDoc != null, showLabel = true) { showNewMenu = true }
                        DropdownMenu(expanded = showNewMenu, onDismissRequest = { showNewMenu = false }) {
                            DropdownMenuItem(text = { Text("Folder") }, leadingIcon = { Icon(Icons.Default.Folder, null, tint = FolderYellow) },
                                onClick = { showNewMenu = false; newItemName = "New folder"; newItemDialog = true })
                            DropdownMenuItem(text = { Text("Text document") }, leadingIcon = { Icon(Icons.Default.Description, null) },
                                onClick = { showNewMenu = false; newItemName = "New Text Document.txt"; newItemDialog = false })
                        }
                    }
                    VerticalDivider(Modifier.height(24.dp).padding(horizontal = 6.dp))
                    ToolbarButton(Icons.Default.ContentCut, "Cut", enabled = selectedItems.isNotEmpty(), showLabel = !narrow) {
                        clipboard = selectedItems to true; onStatusMessage("Cut ${selectedItems.size} item(s). Open a folder and Paste.")
                    }
                    ToolbarButton(Icons.Default.ContentCopy, "Copy", enabled = selectedItems.isNotEmpty(), showLabel = !narrow) {
                        clipboard = selectedItems to false; onStatusMessage("Copied ${selectedItems.size} item(s). Open a folder and Paste.")
                    }
                    ToolbarButton(Icons.Default.ContentPaste, "Paste", enabled = clipboard != null && currentDoc != null && progressLabel == null, showLabel = !narrow) { paste() }
                    ToolbarButton(Icons.Default.DriveFileRenameOutline, "Rename", enabled = selectedItems.size == 1, showLabel = false) {
                        renameTarget = selectedItems.first(); renameInput = selectedItems.first().name
                    }
                    ToolbarButton(Icons.Default.Delete, "Delete", enabled = selectedItems.isNotEmpty(), showLabel = false) {
                        deleteTargets = selectedItems
                    }
                    VerticalDivider(Modifier.height(24.dp).padding(horizontal = 6.dp))
                    Box {
                        ToolbarButton(Icons.Default.SwapVert, "Sort", enabled = !isVirtual, showLabel = true) { showSortMenu = true }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            listOf(ExplorerSortField.NAME to "Name", ExplorerSortField.DATE to "Date modified", ExplorerSortField.TYPE to "Type", ExplorerSortField.SIZE to "Size").forEach { (f, l) ->
                                DropdownMenuItem(text = { Text((if (sortField == f) "• " else "   ") + l) }, onClick = { sortField = f; showSortMenu = false })
                            }
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text((if (sortAsc) "• " else "   ") + "Ascending") }, onClick = { sortAsc = true; showSortMenu = false })
                            DropdownMenuItem(text = { Text((if (!sortAsc) "• " else "   ") + "Descending") }, onClick = { sortAsc = false; showSortMenu = false })
                        }
                    }
                }
                Box {
                    ToolbarButton(Icons.Default.MoreHoriz, "More", enabled = currentDoc != null, showLabel = false) { showMoreMenu = true }
                    DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                        DropdownMenuItem(text = { Text("Select all") }, onClick = { showMoreMenu = false; selected = shown.map { it.uri.toString() }.toSet() })
                        DropdownMenuItem(text = { Text("Select none") }, onClick = { showMoreMenu = false; selected = emptySet() })
                        DropdownMenuItem(text = { Text(if (tickMode) "Stop ticking items" else "Tick items one by one") },
                            onClick = { showMoreMenu = false; tickMode = !tickMode })
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Batch rename…") }, enabled = selectedItems.isNotEmpty(),
                            onClick = { showMoreMenu = false; batchRenameItems = selectedItems })
                        DropdownMenuItem(text = { Text("Find duplicate files here…") }, onClick = { showMoreMenu = false; findDuplicates() })
                        DropdownMenuItem(text = { Text("Open in new window") }, onClick = { showMoreMenu = false; onOpenInNewWindow(place.rootUri, place.segments) })
                    }
                }
                if (isPicturesRoot) ToolbarButton(Icons.Default.PhotoLibrary, "Gallery", enabled = true, showLabel = !narrow) { onOpenGallery() }
                if (!narrow) ToolbarButton(Icons.Outlined.Info, "Details", enabled = !isVirtual, showLabel = true) { showDetailsPane = !showDetailsPane }
                IconButton(onClick = { reloadKey++ }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
                }
            }
            // ── Address row: Back, Forward, Up, breadcrumb, search
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 8.dp, bottom = 6.dp)
            ) {
                IconButton(onClick = {
                    backStack.lastOrNull()?.let { prev -> forwardStack = listOf(place) + forwardStack; backStack = backStack.dropLast(1); go(prev, remember = false) }
                }, enabled = backStack.isNotEmpty(), modifier = Modifier.size(32.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = {
                    forwardStack.firstOrNull()?.let { nxt -> backStack = backStack + place; forwardStack = forwardStack.drop(1); go(nxt, remember = false) }
                }, enabled = forwardStack.isNotEmpty(), modifier = Modifier.size(32.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = {
                    if (place.segments.isNotEmpty()) go(place.copy(segments = place.segments.dropLast(1)))
                    else if (!isThisPc) go(ExplorerPlace(ExplorerPolicy.THIS_PC, emptyList()))
                }, enabled = !isThisPc, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Up", modifier = Modifier.size(18.dp))
                }
                // Breadcrumb: This PC > Documents > Reports (each part clickable)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                ) {
                    Icon(Icons.Default.Laptop, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Crumb("This PC") { go(ExplorerPlace(ExplorerPolicy.THIS_PC, emptyList())) }
                    if (driveEmail != null) {
                        CrumbSep()
                        Crumb("Google Drive ($driveEmail)") { go(place.copy(segments = emptyList())) }
                        place.segments.forEachIndexed { i, seg ->
                            CrumbSep()
                            Crumb(DrivePlaces.nameOf(seg)) { go(place.copy(segments = place.segments.take(i + 1))) }
                        }
                    } else if (isPhone || isRecycle) {
                        CrumbSep()
                        Crumb(if (isPhone) "Phone storage" else "Recycle bin") {}
                    } else if (!isThisPc) {
                        CrumbSep()
                        Crumb(rootLabel) { go(place.copy(segments = emptyList())) }
                        place.segments.forEachIndexed { i, seg ->
                            CrumbSep()
                            Crumb(seg) { go(place.copy(segments = place.segments.take(i + 1))) }
                        }
                    }
                }
                if (!narrow) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .width(200.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.weight(1f)) {
                            if (search.isEmpty()) Text(if (isThisPc) "Search" else "Search $rootLabel", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            BasicTextField(
                                value = search,
                                onValueChange = { search = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
            HorizontalDivider()

            Row(Modifier.weight(1f).fillMaxWidth()) {
                // ── Left navigation pane
                Column(
                    Modifier
                        .width(if (narrow) 56.dp else 210.dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp, horizontal = 6.dp)
                ) {
                    if (!narrow) NavHeader("Quick access", Icons.Default.Star)
                    authorizedTreeUri?.takeIf { main -> ExplorerPolicy.knownFolders.none { ExplorerPolicy.grantedTreeFor(it.docId, listOf(main)) != null } }?.let { main ->
                        NavItem(Icons.Default.Folder, FolderYellow, DocumentFile.fromTreeUri(context, Uri.parse(main))?.name ?: "Main folder", narrow, place.rootUri == main) {
                            go(ExplorerPlace(main, emptyList()))
                        }
                    }
                    ExplorerPolicy.knownFolders.forEach { f ->
                        val granted = ExplorerPolicy.grantedTreeFor(f.docId, grantedTrees)
                        NavItem(f.icon, f.tint, f.label, narrow, granted != null && place.rootUri == granted) { openKnown(f) }
                    }
                    storageLocations.filter { loc -> !loc.isExternalDrive && !loc.isCloud && loc.uri != authorizedTreeUri &&
                        ExplorerPolicy.knownFolders.none { ExplorerPolicy.grantedTreeFor(it.docId, listOf(loc.uri)) != null } }
                        .forEach { loc ->
                            LocationNavItem(Icons.Default.Folder, FolderYellow, loc.label.substringAfterLast(" / "), narrow, place.rootUri == loc.uri,
                                onOpen = { go(ExplorerPlace(loc.uri, emptyList())) },
                                onDisconnect = {
                                    if (place.rootUri == loc.uri) go(ExplorerPlace(ExplorerPolicy.THIS_PC, emptyList()))
                                    onReleaseLocation(loc.uri)
                                })
                        }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    // Expandable tree like the PC: ▸ This PC ▸ Phone storage ▸ folders, then drives
                    NavItem(Icons.Default.Laptop, MaterialTheme.colorScheme.primary, "This PC", narrow, isThisPc, chevron = if (narrow) null else thisPcOpen,
                        onChevron = { thisPcOpen = !thisPcOpen }) {
                        go(ExplorerPlace(ExplorerPolicy.THIS_PC, emptyList()))
                    }
                    if (thisPcOpen) {
                        NavItem(
                            Icons.Default.PhoneAndroid, Color(0xFF4FC3F7), "Phone storage", narrow,
                            isPhone, indent = true, chevron = if (narrow) null else phoneOpen, onChevron = { phoneOpen = !phoneOpen },
                            sub = phoneDrive?.takeIf { it.totalBytes > 0 }?.let { "${formatGb(it.totalBytes - it.freeBytes)} / ${formatGb(it.totalBytes)}" }
                        ) { go(ExplorerPlace(ExplorerPolicy.PHONE, emptyList())) }
                        if (phoneOpen && !narrow) phoneFolderUris.forEach { uri ->
                            NavItem(Icons.Default.Folder, FolderYellow, phoneFolderLabel(uri), narrow, place.rootUri == uri, indent = true, extraIndent = true) {
                                go(ExplorerPlace(uri, emptyList()))
                            }
                        }
                        storageLocations.filter { it.isExternalDrive }.forEach { loc ->
                            NavItem(Icons.Default.Usb, Color(0xFF90A4AE), loc.label, narrow, place.rootUri == loc.uri, indent = true) {
                                go(ExplorerPlace(loc.uri, emptyList()))
                            }
                        }
                    }
                    // Cloud storage, like OneDrive / Google Drive in the PC's navigation pane
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    if (!narrow) NavHeader("Cloud storage", Icons.Default.Cloud)
                    // Google Drive signed in directly (each account separately; long-press: Disconnect)
                    if (driveClient != null) {
                        NavItem(Icons.Default.Cloud, Color(0xFF34A853), "Google Drive", narrow, false) {
                            driveAccounts.firstOrNull()?.let { go(ExplorerPlace(DrivePlaces.rootFor(it), emptyList())) } ?: onConnectGoogleDrive()
                        }
                        driveAccounts.forEach { email ->
                            LocationNavItem(
                                icon = Icons.Default.Cloud, tint = Color(0xFF4285F4),
                                label = email, iconOnly = narrow,
                                selected = driveEmail == email,
                                onOpen = { go(ExplorerPlace(DrivePlaces.rootFor(email), emptyList())) },
                                onDisconnect = {
                                    if (driveEmail == email) go(ExplorerPlace(ExplorerPolicy.THIS_PC, emptyList()))
                                    onDisconnectGoogleDrive(email)
                                },
                                disconnectLabel = "Disconnect (sign out of File Explorer)"
                            )
                        }
                        if (!narrow) NavItem(Icons.Default.Add, MaterialTheme.colorScheme.onSurfaceVariant,
                            if (driveAccounts.isEmpty()) "Sign in to Google Drive…" else "Add another Google account", narrow, false, indent = true) {
                            onConnectGoogleDrive()
                        }
                    }
                    cloudProviders.filter { it.installed }.forEach { p ->
                        val locs = cloudLocations.filter { it.providerPackage == p.packageName }
                        NavItem(Icons.Default.Cloud, Color(p.brandColor), p.name, narrow, false) { openCloud(p) }
                        // Each connected account/folder separately (two Google accounts = two entries). Long-press: Disconnect.
                        locs.forEach { loc ->
                            LocationNavItem(
                                icon = Icons.Default.Folder, tint = FolderYellow,
                                label = loc.label.substringAfter(" / ", loc.label), iconOnly = narrow,
                                selected = place.rootUri == loc.uri,
                                onOpen = { go(ExplorerPlace(loc.uri, emptyList())) },
                                onDisconnect = {
                                    if (place.rootUri == loc.uri) go(ExplorerPlace(ExplorerPolicy.THIS_PC, emptyList()))
                                    onReleaseLocation(loc.uri)
                                    onStatusMessage("Disconnected ${loc.label}. To sign out of the account itself, use the ${p.name} app.")
                                },
                                disconnectLabel = "Disconnect (sign out of File Explorer)"
                            )
                        }
                        if (!narrow) NavItem(Icons.Default.Add, MaterialTheme.colorScheme.onSurfaceVariant,
                            if (locs.isEmpty()) "Connect…" else "Add another account or folder", narrow, false, indent = true) {
                            pendingCloud = p
                            go(ExplorerPlace(ExplorerPolicy.THIS_PC, emptyList()))
                            pendingCloud = p
                        }
                    }
                    NavItem(Icons.Default.Add, MaterialTheme.colorScheme.onSurfaceVariant, "Add cloud folder…", narrow, false) {
                        onRequestFolderGrant(null)
                    }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    NavItem(Icons.Default.Delete, MaterialTheme.colorScheme.onSurfaceVariant, "Recycle bin", narrow, isRecycle) {
                        go(ExplorerPlace(ExplorerPolicy.RECYCLE, emptyList()))
                    }
                }
                VerticalDivider()

                // ── Main area
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (isThisPc) {
                        ThisPcView(
                            pendingGrant = pendingGrant,
                            grantedTrees = grantedTrees,
                            pendingCloud = pendingCloud,
                            cloudProviders = cloudProviders,
                            cloudLocations = cloudLocations,
                            onOpenCloud = { openCloud(it) },
                            onConnectCloud = { onRequestFolderGrant(null) },
                            onOpenCloudApp = { p ->
                                if (!CloudProviders.openApp(context, p.packageName)) onStatusMessage("Couldn't open ${p.name}.")
                            },
                            onOpenKnown = { openKnown(it) },
                            onGrant = { f ->
                                onRequestFolderGrant(DocumentsContract.buildDocumentUri(ExplorerPolicy.EXTERNAL_STORAGE_AUTHORITY, f.docId))
                            },
                            onOpenDrive = { d ->
                                if (d.isInternal) go(ExplorerPlace(ExplorerPolicy.PHONE, emptyList())) else {
                                    val loc = storageLocations.firstOrNull { it.isExternalDrive && it.label.startsWith(d.label, ignoreCase = true) }
                                        ?: storageLocations.firstOrNull { it.isExternalDrive }
                                    if (loc != null) go(ExplorerPlace(loc.uri, emptyList())) else onOpenExternalDrive(d)
                                }
                            },
                            refreshKey = storageLocations
                        )
                    } else if (isPhone) {
                        PhoneStorageView(
                            phoneDrive = phoneDrive,
                            locations = grantedTrees.filter { uri ->
                                runCatching { Uri.parse(uri).authority == ExplorerPolicy.EXTERNAL_STORAGE_AUTHORITY &&
                                    DocumentsContract.getTreeDocumentId(Uri.parse(uri)).startsWith("primary:") }.getOrDefault(false)
                            },
                            labelOf = { uri ->
                                ExplorerPolicy.knownFolders.firstOrNull { ExplorerPolicy.grantedTreeFor(it.docId, listOf(uri)) != null }?.label
                                    ?: runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(uri)).substringAfter(':').ifBlank { "Phone storage" } }.getOrDefault("Folder")
                            },
                            onOpen = { go(ExplorerPlace(it, emptyList())) },
                            onAdd = { onRequestFolderGrant(DocumentsContract.buildDocumentUri(ExplorerPolicy.EXTERNAL_STORAGE_AUTHORITY, ExplorerPolicy.PRIMARY_ROOT_DOC_ID)) },
                            onDisconnect = { onReleaseLocation(it) }
                        )
                    } else if (driveEmail != null && driveClient != null) {
                        DriveFolderView(
                            email = driveEmail,
                            segments = place.segments,
                            client = driveClient,
                            onOpenFolder = { f -> go(place.copy(segments = place.segments + DrivePlaces.segment(f))) },
                            onOpenFile = onOpenFile,
                            onReconnect = onConnectGoogleDrive,
                            onStatusMessage = onStatusMessage
                        )
                    } else if (isRecycle) {
                        RecycleBinView(
                            bin = recycleBin,
                            rootLabelOf = { uri ->
                                ExplorerPolicy.knownFolders.firstOrNull { ExplorerPolicy.grantedTreeFor(it.docId, listOf(uri)) != null }?.label
                                    ?: storageLocations.firstOrNull { it.uri == uri }?.label?.substringAfterLast(" / ")
                                    ?: runCatching { DocumentFile.fromTreeUri(context, Uri.parse(uri))?.name }.getOrNull() ?: "Folder"
                            },
                            onStatusMessage = onStatusMessage,
                            onOpenPhoneTrash = onOpenPhoneTrash
                        )
                    } else if (currentDoc == null) {
                        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("This location is not available.", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "The drive may have been removed, or Android's permission for it has expired. Allow it again to continue.",
                                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = { onRequestFolderGrant(null) }) { Text("Choose folder…") }
                        }
                    } else {
                        Row(Modifier.fillMaxSize()) {
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                        // Shared tap rules: tap selects (or ticks in tick mode), tap again / double-tap opens,
                        // Ctrl+click adds to the selection, long-press or right-click opens the menu.
                        fun Modifier.itemGestures(item: SafFileItem, key: String, isSel: Boolean): Modifier = this
                            .pointerInput(key, isSel) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val e = awaitPointerEvent(PointerEventPass.Initial)
                                        if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) {
                                            e.changes.forEach { it.consume() }
                                            if (!isSel) selected = setOf(key)
                                            menuFor = key
                                        } else if (e.type == PointerEventType.Press && e.keyboardModifiers.isCtrlPressed) {
                                            e.changes.forEach { it.consume() }
                                            toggle(key)
                                        }
                                    }
                                }
                            }
                            .combinedClickable(
                                onClick = {
                                    when {
                                        tickMode -> toggle(key)
                                        isSel && selected.size == 1 -> open(item)
                                        else -> selected = setOf(key)
                                    }
                                },
                                onDoubleClick = { if (tickMode) toggle(key) else open(item) },
                                onLongClick = { if (!isSel) selected = if (tickMode) selected + key else setOf(key); menuFor = key }
                            )

                        @Composable
                        fun ItemMenu(item: SafFileItem, key: String, isSel: Boolean) {
                            DropdownMenu(expanded = menuFor == key, onDismissRequest = { menuFor = null }) {
                                val targets = if (isSel) selectedItems.ifEmpty { listOf(item) } else listOf(item)
                                DropdownMenuItem(text = { Text("Open") }, onClick = { menuFor = null; open(item) })
                                if (!item.isDirectory) DropdownMenuItem(text = { Text("Open in pop-up window…") }, onClick = { menuFor = null; popupChooserFor = item })
                                if (item.isDirectory) DropdownMenuItem(text = { Text("Open in new window") }, onClick = {
                                    menuFor = null; onOpenInNewWindow(place.rootUri, place.segments + item.name)
                                })
                                DropdownMenuItem(text = { Text("Cut") }, onClick = { menuFor = null; clipboard = targets to true })
                                DropdownMenuItem(text = { Text("Copy") }, onClick = { menuFor = null; clipboard = targets to false })
                                if (targets.size == 1) DropdownMenuItem(text = { Text("Rename") }, onClick = { menuFor = null; renameTarget = item; renameInput = item.name })
                                else DropdownMenuItem(text = { Text("Batch rename ${targets.size} items…") }, onClick = { menuFor = null; batchRenameItems = targets })
                                DropdownMenuItem(text = { Text("Delete") }, onClick = { menuFor = null; deleteTargets = targets })
                                if (!narrow) DropdownMenuItem(text = { Text("Properties") }, onClick = { menuFor = null; showDetailsPane = true })
                            }
                        }

                        if (!largeIcons) {
                        // Column headers (click to sort, again to reverse)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            fun header(field: ExplorerSortField) { if (sortField == field) sortAsc = !sortAsc else { sortField = field; sortAsc = true } }
                            if (tickMode) Spacer(Modifier.width(32.dp))
                            HeaderCell("Name", sortField == ExplorerSortField.NAME, sortAsc, Modifier.weight(1f)) { header(ExplorerSortField.NAME) }
                            HeaderCell("Date modified", sortField == ExplorerSortField.DATE, sortAsc, Modifier.width(if (narrow) 112.dp else 150.dp)) { header(ExplorerSortField.DATE) }
                            if (showType && !showDetailsPane) HeaderCell("Type", sortField == ExplorerSortField.TYPE, sortAsc, Modifier.width(130.dp)) { header(ExplorerSortField.TYPE) }
                            HeaderCell("Size", sortField == ExplorerSortField.SIZE, sortAsc, Modifier.width(72.dp), alignEnd = true) { header(ExplorerSortField.SIZE) }
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 8.dp))
                        }
                        if (shown.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    when {
                                        loading -> "Loading…"
                                        search.isNotBlank() -> "No items match your search."
                                        else -> "This folder is empty."
                                    },
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (largeIcons) LazyVerticalGrid(
                            columns = GridCells.Adaptive(116.dp),
                            modifier = Modifier.fillMaxSize().padding(6.dp)
                        ) {
                            items(shown.size, key = { shown[it].uri.toString() }) { idx ->
                                val item = shown[idx]
                                val key = item.uri.toString()
                                val isSel = key in selected
                                Box {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent)
                                            .itemGestures(item, key, isSel)
                                            .padding(6.dp)
                                    ) {
                                        Box {
                                            ItemThumb(item, 84.dp)
                                            if (tickMode) Icon(
                                                if (isSel) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank, contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp).align(Alignment.TopStart)
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(item.name, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                    }
                                    ItemMenu(item, key, isSel)
                                }
                            }
                        } else LazyColumn(Modifier.fillMaxSize()) {
                            items(shown, key = { it.uri.toString() }) { item ->
                                val key = item.uri.toString()
                                val isSel = key in selected
                                Box {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent)
                                            .itemGestures(item, key, isSel)
                                            .padding(horizontal = 6.dp, vertical = 7.dp)
                                    ) {
                                        if (tickMode) Checkbox(checked = isSel, onCheckedChange = { toggle(key) }, modifier = Modifier.size(32.dp))
                                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                            ItemThumb(item, 22.dp)
                                            Spacer(Modifier.width(10.dp))
                                            Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text(ExplorerPolicy.formatDate(item.lastModified), style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                            modifier = Modifier.width(if (narrow) 112.dp else 150.dp))
                                        if (showType && !showDetailsPane) Text(ExplorerPolicy.typeOf(item), style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.width(130.dp))
                                        Text(ExplorerPolicy.formatSize(item), style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End,
                                            modifier = Modifier.width(72.dp))
                                    }
                                    ItemMenu(item, key, isSel)
                                }
                            }
                        }
                        }
                        if (showDetailsPane && !narrow) {
                            VerticalDivider()
                            DetailsPane(
                                selection = selectedItems,
                                folderName = place.segments.lastOrNull() ?: rootLabel,
                                folderItemCount = items.size,
                                location = (listOf("This PC", rootLabel) + place.segments).joinToString(" › "),
                                onClose = { showDetailsPane = false }
                            )
                        }
                        }
                    }
                }
            }

            // ── Status bar: item count, selection, copy/move progress with Cancel
            HorizontalDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 36.dp, top = 4.dp, bottom = 4.dp)
            ) {
                val label = progressLabel
                if (label != null) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            label + if (progressTotal > 0) "  •  ${(progressCopied * 100 / progressTotal).coerceIn(0, 100)}%" else "",
                            style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (progressTotal > 0) {
                            LinearProgressIndicator(progress = { (progressCopied.toFloat() / progressTotal).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        } else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { transferJob?.cancel() }) { Text("Cancel") }
                } else {
                    Text(
                        modifier = Modifier.weight(1f),
                        text = if (driveEmail != null) "Google Drive" else if (isThisPc) "This PC" else if (isPhone) "Phone storage" else if (isRecycle) "Recycle bin" else "${shown.size} item${if (shown.size == 1) "" else "s"}" +
                            (if (selected.isNotEmpty()) "    ${selected.size} selected" else "") +
                            (clipboard?.let { "    ${it.first.size} on clipboard (${if (it.second) "cut" else "copy"})" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // View switch, bottom right like Windows: Details / Large icons
                    ViewSwitchButton(Icons.AutoMirrored.Filled.ViewList, "Details view", !largeIcons) { largeIcons = false }
                    ViewSwitchButton(Icons.Default.GridView, "Large icons view", largeIcons) { largeIcons = true }
                }
            }
        }
    }

    // ── Dialogs
    popupChooserFor?.let { file ->
        val mime = file.mimeType.ifBlank {
            android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.name.substringAfterLast('.', "").lowercase()) ?: "*/*"
        }
        val apps = remember(file) { appsThatOpen(mime) }
        AlertDialog(
            onDismissRequest = { popupChooserFor = null },
            title = { Text("Open in pop-up window") },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    Text(file.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    if (apps.isEmpty()) Text("No installed app can open this type of file.", style = MaterialTheme.typography.bodyMedium)
                    apps.forEach { (pkg, label) ->
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { popupChooserFor = null; onOpenInPopup(file.uri, mime, pkg) }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { popupChooserFor = null }) { Text("Cancel") } }
        )
    }
    if (batchRenameItems.isNotEmpty()) {
        val targets = batchRenameItems
        BatchRenameDialog(
            names = targets.map { it.name },
            otherNames = items.map { it.name },
            onDismiss = { batchRenameItems = emptyList() },
            onApply = { plan ->
                batchRenameItems = emptyList()
                scope.launch {
                    // Two steps (old → temporary → new) so swapped names never collide.
                    val changing = plan.withIndex().filter { it.value.status == RenameStatus.OK }
                    val temp = mutableListOf<Triple<android.net.Uri, String, String>>() // temp uri, old name, new name
                    var failed = 0
                    for ((i, row) in changing) {
                        val t = fileRepository.renameDocument(targets[i].uri, ".fdren_${i}_${System.currentTimeMillis() % 100000}")
                        if (t == null) failed++ else temp += Triple(t, row.oldName, row.newName)
                    }
                    var done = 0
                    for ((uri, old, new) in temp) {
                        if (fileRepository.renameDocument(uri, new) != null) done++
                        else { failed++; fileRepository.renameDocument(uri, old) }
                    }
                    onStatusMessage(if (failed == 0) "Renamed $done item(s)." else "Renamed $done item(s); $failed couldn't be renamed and kept their names.")
                    selected = emptySet()
                    reloadKey++
                }
            }
        )
    }
    if (dupStatus != null || dupGroups != null) {
        val groups = dupGroups.orEmpty()
        AlertDialog(
            onDismissRequest = { dupJob?.cancel(); dupGroups = null; dupStatus = null },
            title = { Text("Find duplicate files") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "Files count as duplicates only when every byte is the same (checked with SHA-256), whatever their names. " +
                            "The oldest copy is kept unticked. Nothing is removed unless you choose it.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    dupStatus?.let { Text(it, style = MaterialTheme.typography.bodyMedium); if (dupGroups == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp)) }
                    groups.forEach { g ->
                        Text("${g.size} copies · ${ExplorerPolicy.formatSize(g.first())} each", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp))
                        g.forEach { f ->
                            val k = f.uri.toString()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = k in dupTicked, onCheckedChange = { dupTicked = if (it) dupTicked + k else dupTicked - k })
                                Column {
                                    Text(f.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(ExplorerPolicy.formatDate(f.lastModified), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (groups.isNotEmpty()) TextButton(enabled = dupTicked.isNotEmpty(), onClick = {
                    deleteTargets = groups.flatten().filter { it.uri.toString() in dupTicked }
                    dupGroups = null; dupStatus = null
                }) { Text("Delete ticked (${dupTicked.size})", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { dupJob?.cancel(); dupGroups = null; dupStatus = null }) { Text("Close") } }
        )
    }
    newItemDialog?.let { isFolder ->
        AlertDialog(
            onDismissRequest = { newItemDialog = null },
            title = { Text(if (isFolder) "New folder" else "New text document") },
            text = { OutlinedTextField(value = newItemName, onValueChange = { newItemName = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val parent = currentDoc
                    val name = newItemName.trim()
                    newItemDialog = null
                    if (parent != null && name.isNotEmpty()) scope.launch {
                        val ok = if (isFolder) fileRepository.createFolder(parent, name)
                        else withContext(Dispatchers.IO) { parent.createFile("text/plain", name.removeSuffix(".txt")) != null }
                        onStatusMessage(if (ok) "Created '$name'." else "Couldn't create '$name' here.")
                        reloadKey++
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { newItemDialog = null }) { Text("Cancel") } }
        )
    }
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename") },
            text = { OutlinedTextField(value = renameInput, onValueChange = { renameInput = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val newName = renameInput.trim()
                    renameTarget = null
                    if (newName.isNotEmpty() && newName != target.name) scope.launch {
                        val ok = fileRepository.renameItem(target.uri, newName)
                        onStatusMessage(if (ok) "Renamed to '$newName'." else "Couldn't rename '${target.name}'.")
                        reloadKey++
                    }
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }
    if (deleteTargets.isNotEmpty()) {
        val targets = deleteTargets
        val parent = currentDoc
        val canRecycle = parent != null && targets.all { t -> items.any { it.uri == t.uri } }
        AlertDialog(
            onDismissRequest = { deleteTargets = emptyList() },
            title = { Text("Delete ${if (targets.size == 1) "'${targets.first().name}'" else "${targets.size} items"}?") },
            text = {
                Text(
                    if (canRecycle) "Move to the Recycle bin (you can restore it later), or delete permanently."
                    else "This deletes permanently and can't be undone."
                )
            },
            confirmButton = {
                Row {
                    if (canRecycle) TextButton(onClick = {
                        deleteTargets = emptyList()
                        scope.launch {
                            var moved = 0
                            targets.forEach { t -> if (recycleBin.recycle(t, place.rootUri, place.segments, parent!!.uri)) moved++ }
                            onStatusMessage(
                                if (moved == targets.size) "Moved $moved item(s) to the Recycle bin."
                                else "Moved $moved of ${targets.size} to the Recycle bin. This folder (often a cloud folder) can't move files; use Delete permanently for the rest."
                            )
                            selected = emptySet()
                            reloadKey++
                        }
                    }) { Text("Recycle bin") }
                    TextButton(onClick = {
                        deleteTargets = emptyList()
                        scope.launch {
                            val done = targets.count { fileRepository.deleteItem(it.uri) }
                            onStatusMessage("Deleted $done of ${targets.size} item(s) permanently.")
                            selected = emptySet()
                            reloadKey++
                        }
                    }) { Text("Delete permanently", color = MaterialTheme.colorScheme.error) }
                }
            },
            dismissButton = { TextButton(onClick = { deleteTargets = emptyList() }) { Text("Cancel") } }
        )
    }
}

internal val FolderYellow = Color(0xFFF2C14E)

private fun formatGb(bytes: Long): String = "%.1f GB".format(bytes / (1024.0 * 1024 * 1024))

private fun hasThumbnail(item: SafFileItem): Boolean = !item.isDirectory &&
    (item.mimeType.startsWith("image/") || item.mimeType.startsWith("video/") ||
        item.name.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "webp", "heic", "gif", "mp4", "mkv", "mov"))

/** Photo/video thumbnail from Android (works for phone, USB and most cloud folders), else the file-type icon. */
@Composable
private fun ItemThumb(item: SafFileItem, size: Dp) {
    val context = LocalContext.current
    var bmp by remember(item.uri) { mutableStateOf<ImageBitmap?>(null) }
    if (hasThumbnail(item)) LaunchedEffect(item.uri, size) {
        val px = (size.value * context.resources.displayMetrics.density).toInt().coerceIn(48, 384)
        bmp = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(item.uri, android.util.Size(px, px), null).asImageBitmap() }.getOrNull()
        }
    }
    val b = bmp
    if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(RoundedCornerShape(4.dp)))
    else {
        val (ic, tint) = iconFor(item)
        Icon(ic, contentDescription = null, tint = tint, modifier = Modifier.size(size))
    }
}

@Composable
private fun ViewSwitchButton(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent)
            .semantics { contentDescription = label }
            .clickable(onClick = onClick)
    ) { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) }
}

/** Windows' Details pane: preview and properties of the selection. */
@Composable
private fun DetailsPane(selection: List<SafFileItem>, folderName: String, folderItemCount: Int, location: String, onClose: () -> Unit) {
    Column(Modifier.width(260.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Details", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Hide") }
        }
        Spacer(Modifier.height(8.dp))
        when (selection.size) {
            0 -> {
                Icon(Icons.Default.Folder, contentDescription = null, tint = FolderYellow, modifier = Modifier.size(96.dp).align(Alignment.CenterHorizontally))
                Text(folderName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                DetailRow("Items", "$folderItemCount")
                DetailRow("Location", location)
            }
            1 -> {
                val item = selection.first()
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { ItemThumb(item, 180.dp) }
                Text(item.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                DetailRow("Type", ExplorerPolicy.typeOf(item))
                if (!item.isDirectory) DetailRow("Size", ExplorerPolicy.formatSize(item) + " (" + "%,d".format(item.sizeBytes) + " bytes)")
                DetailRow("Date modified", ExplorerPolicy.formatDate(item.lastModified))
                DetailRow("Location", location)
            }
            else -> {
                Icon(Icons.Default.InsertDriveFile, contentDescription = null, tint = Color(0xFFB0BEC5), modifier = Modifier.size(96.dp).align(Alignment.CenterHorizontally))
                Text("${selection.size} items selected", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                val files = selection.filter { !it.isDirectory }
                DetailRow("Total size", ExplorerPolicy.formatSize(SafFileItem(selection.first().uri, "", false, "", files.sumOf { it.sizeBytes }, 0)))
                DetailRow("Folders", "${selection.size - files.size}")
                DetailRow("Location", location)
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(Modifier.padding(top = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

/** Batch rename dialog (FoldFiles rules): new base name, find/replace, prefix, suffix, numbering; live preview. */
@Composable
private fun BatchRenameDialog(names: List<String>, otherNames: List<String>, onDismiss: () -> Unit, onApply: (List<PlannedRename>) -> Unit) {
    var rules by remember { mutableStateOf(BatchRenameRules(numbering = names.size > 1)) }
    val plan = remember(rules, names, otherNames) { BatchRenamePlanner.plan(names, otherNames, rules) }
    val problems = plan.count { it.status == RenameStatus.INVALID || it.status == RenameStatus.CLASH }
    val changing = plan.count { it.status == RenameStatus.OK }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename ${names.size} item${if (names.size == 1) "" else "s"}") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(rules.base, { rules = rules.copy(base = it) }, label = { Text("New name (empty = keep each name)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(rules.find, { rules = rules.copy(find = it) }, label = { Text("Find") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(rules.replace, { rules = rules.copy(replace = it) }, label = { Text("Replace with") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(rules.prefix, { rules = rules.copy(prefix = it) }, label = { Text("Add before") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(rules.suffix, { rules = rules.copy(suffix = it) }, label = { Text("Add after") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(rules.numbering, { rules = rules.copy(numbering = it) })
                    Text("Number them, starting at", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(6.dp))
                    OutlinedTextField(rules.start.toString(), { v -> v.toIntOrNull()?.let { rules = rules.copy(start = it.coerceIn(0, 99999)) } },
                        singleLine = true, modifier = Modifier.width(80.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(rules.keepExtension, { rules = rules.copy(keepExtension = it) })
                    Text("Keep the extension (.pdf, .jpg…)", style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Text("Preview", style = MaterialTheme.typography.labelLarge)
                plan.take(12).forEach { r ->
                    Text(
                        "${r.oldName}  →  ${r.newName}" + (r.reason?.let { "   ($it)" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (r.status == RenameStatus.OK || r.status == RenameStatus.SAME) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                    )
                }
                if (plan.size > 12) Text("…and ${plan.size - 12} more", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = {
            TextButton(enabled = problems == 0 && changing > 0, onClick = { onApply(plan) }) {
                Text(if (problems > 0) "$problems problem${if (problems == 1) "" else "s"}" else "Rename $changing")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

internal fun iconFor(item: SafFileItem): Pair<ImageVector, Color> {
    if (item.isDirectory) return Icons.Default.Folder to FolderYellow
    return when (item.name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> Icons.Default.PictureAsPdf to Color(0xFFE5534B)
        "jpg", "jpeg", "png", "webp", "heic", "gif" -> Icons.Default.Image to Color(0xFF81C784)
        "mp4", "mkv", "mov" -> Icons.Default.Movie to Color(0xFFBA68C8)
        "mp3", "m4a", "wav", "flac" -> Icons.Default.MusicNote to Color(0xFFF06292)
        "xls", "xlsx", "csv" -> Icons.Default.TableChart to Color(0xFF4CAF50)
        "doc", "docx", "txt", "md" -> Icons.Default.Description to Color(0xFF6CA8FF)
        "zip", "rar", "7z" -> Icons.Default.FolderZip to Color(0xFFF2C14E)
        else -> Icons.Default.InsertDriveFile to Color(0xFFB0BEC5)
    }
}

@Composable
private fun ToolbarButton(icon: ImageVector, label: String, enabled: Boolean, showLabel: Boolean, onClick: () -> Unit) {
    val alpha = if (enabled) 1f else 0.38f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
        if (showLabel) {
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
        }
    }
}

@Composable
private fun Crumb(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable(onClick = onClick).padding(horizontal = 5.dp, vertical = 2.dp)
    )
}

@Composable
private fun CrumbSep() {
    Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun NavHeader(text: String, icon: ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 4.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF6CA8FF))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NavItem(
    icon: ImageVector, tint: Color, label: String, iconOnly: Boolean, selected: Boolean, indent: Boolean = false, sub: String? = null,
    chevron: Boolean? = null, onChevron: () -> Unit = {}, extraIndent: Boolean = false, onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
            .semantics { contentDescription = label }
            .clickable(onClick = onClick)
            .padding(start = when { iconOnly -> 10.dp; extraIndent -> 40.dp; indent -> 22.dp; else -> 4.dp }, end = 8.dp, top = 8.dp, bottom = 8.dp)
    ) {
        if (!iconOnly) {
            // Tree arrow (▸ / ▾) like the PC's navigation pane; blank space keeps items aligned.
            Box(
                Modifier.size(18.dp).clip(RoundedCornerShape(4.dp)).then(if (chevron != null) Modifier.clickable(onClick = onChevron) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                if (chevron != null) Icon(
                    if (chevron) Icons.Default.ExpandMore else Icons.Default.ChevronRight,
                    contentDescription = if (chevron) "Collapse $label" else "Expand $label",
                    modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(4.dp))
        }
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        if (!iconOnly) {
            Spacer(Modifier.width(10.dp))
            Column {
                Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun HeaderCell(text: String, active: Boolean, asc: Boolean, modifier: Modifier, alignEnd: Boolean = false, onClick: () -> Unit) {
    Text(
        text + if (active) (if (asc) "  ▲" else "  ▼") else "",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
        maxLines = 1,
        modifier = modifier.clickable(onClick = onClick)
    )
}

/** "This PC": Folders (Documents, Downloads, ...) and "Devices and drives" with capacity bars. */
@Composable
private fun ThisPcView(
    pendingGrant: KnownFolder?,
    grantedTrees: List<String>,
    pendingCloud: CloudProvider?,
    cloudProviders: List<CloudProvider>,
    cloudLocations: List<StorageLocation>,
    onOpenCloud: (CloudProvider) -> Unit,
    onConnectCloud: () -> Unit,
    onOpenCloudApp: (CloudProvider) -> Unit,
    onOpenKnown: (KnownFolder) -> Unit,
    onGrant: (KnownFolder) -> Unit,
    onOpenDrive: (DriveCapacity) -> Unit,
    refreshKey: Any?
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
        pendingGrant?.let { f ->
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Allow FoldDesk to open ${f.label}", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (f.docId == "primary:Download")
                            "Android doesn't let any app open the whole Download folder. Tap Allow, open Download and pick a folder inside it " +
                                "(or create one), then tap \"Use this folder\"."
                        else "Android asks once. Tap Allow, check that ${f.label} is open, then tap \"Use this folder\" and Allow.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = { onGrant(f) }) { Text("Allow…") }
                }
            }
        }
        pendingCloud?.let { p ->
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Connect ${p.name}", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Make sure you're signed in to the ${p.name} app. Tap Connect, open the menu (☰) in the picker, choose ${p.name}, " +
                            "open the folder you want (or the top folder) and tap \"Use this folder\". It then opens here like a drive: " +
                            "browse, copy, paste, rename and delete. FoldDesk never sees your password. " +
                            "If ${p.name} doesn't allow choosing a folder, open the app instead." +
                            (if (p.name == "Google Drive") "\n\nTwo Google accounts: each account added to this phone shows as its own Drive in the picker's menu (☰), " +
                                "so connect them one after the other. If the second account is missing, add it in the Google Drive app (tap your photo, then Add another account)." else "") +
                            "\n\nTo disconnect later, long-press the folder in the left pane.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row {
                        TextButton(onClick = onConnectCloud) { Text("Connect…") }
                        TextButton(onClick = { onOpenCloudApp(p) }) { Text("Open ${p.name} app") }
                    }
                }
            }
        }
        // Like Windows "This PC": Devices and drives (with capacity bars) first, then Folders.
        DevicesAndDrivesSection(onOpenDrive = onOpenDrive, refreshKey = refreshKey)
        Spacer(Modifier.height(10.dp))
        Text("Folders", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
        val rows = ExplorerPolicy.knownFolders.chunked(3)
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                row.forEach { f ->
                    val granted = ExplorerPolicy.grantedTreeFor(f.docId, grantedTrees) != null
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                            .semantics { contentDescription = "Folder ${f.label}" }
                            .clickable { onOpenKnown(f) }
                            .padding(10.dp)
                    ) {
                        Icon(Icons.Default.Folder, contentDescription = null, tint = FolderYellow, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(f.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text(if (granted) "Phone storage" else "Tap to allow", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Cloud storage", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
        cloudProviders.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                row.forEach { p ->
                    val n = cloudLocations.count { it.providerPackage == p.packageName }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                            .semantics { contentDescription = "Cloud ${p.name}" }
                            .clickable { onOpenCloud(p) }
                            .padding(10.dp)
                    ) {
                        Icon(
                            if (p.installed) Icons.Default.Cloud else Icons.Default.CloudOff, contentDescription = null,
                            tint = if (p.installed) Color(p.brandColor) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(p.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                when {
                                    n == 1 -> "Connected"
                                    n > 1 -> "$n folders connected"
                                    p.installed -> "Tap to connect"
                                    else -> "Not installed · Get app"
                                },
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1
                            )
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text(
            "Cloud folders open through each app's own sign-in. Copy and paste work between cloud, phone and USB drives.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}



/** Navigation entry for an allowed folder or cloud account, with a long-press / right-click "Disconnect" menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocationNavItem(
    icon: ImageVector, tint: Color, label: String, iconOnly: Boolean, selected: Boolean,
    onOpen: () -> Unit, onDisconnect: () -> Unit, disconnectLabel: String = "Disconnect"
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 1.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                .semantics { contentDescription = label }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) { e.changes.forEach { it.consume() }; menu = true }
                        }
                    }
                }
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
                .padding(start = if (iconOnly) 10.dp else 22.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            if (!iconOnly) {
                Spacer(Modifier.width(10.dp))
                Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Open") }, onClick = { menu = false; onOpen() })
            DropdownMenuItem(text = { Text(disconnectLabel) }, onClick = { menu = false; onDisconnect() })
        }
    }
}

/** "Phone storage": capacity, then every phone folder FoldDesk may open, and a button to add another. */
@Composable
private fun PhoneStorageView(
    phoneDrive: DriveCapacity?,
    locations: List<String>,
    labelOf: (String) -> String,
    onOpen: (String) -> Unit,
    onAdd: () -> Unit,
    onDisconnect: (String) -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = Color(0xFF4FC3F7), modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Phone storage", style = MaterialTheme.typography.titleMedium)
                phoneDrive?.takeIf { it.totalBytes > 0 }?.let { d ->
                    LinearProgressIndicator(progress = { d.usedFraction }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    Text("${formatGb(d.freeBytes)} free of ${formatGb(d.totalBytes)}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Folders on this phone", style = MaterialTheme.typography.titleSmall)
        Text(
            "Android lets File Explorer open phone folders you allow once. Long-press a folder to disconnect it.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        locations.forEach { uri ->
            LocationNavItem(Icons.Default.Folder, FolderYellow, labelOf(uri), false, false, onOpen = { onOpen(uri) }, onDisconnect = { onDisconnect(uri) })
        }
        if (locations.isEmpty()) Text("No phone folders allowed yet.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
        TextButton(onClick = onAdd) { Text("+ Add a folder from phone storage…") }
    }
}

/** FoldDesk's Recycle bin: restore or delete permanently, like Windows. */
@Composable
private fun RecycleBinView(
    bin: RecycleBin,
    rootLabelOf: (String) -> String,
    onStatusMessage: (String) -> Unit,
    onOpenPhoneTrash: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<RecycledEntry>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var sel by remember { mutableStateOf(setOf<String>()) }
    var confirmEmpty by remember { mutableStateOf(false) }
    LaunchedEffect(reload) { entries = bin.list(); sel = sel.filter { k -> entries.orEmpty().any { it.binUri == k } }.toSet() }
    val list = entries.orEmpty()
    val chosen = list.filter { it.binUri in sel }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            ToolbarButton(Icons.Default.RestoreFromTrash, "Restore", enabled = chosen.isNotEmpty(), showLabel = true) {
                scope.launch {
                    val ok = chosen.count { bin.restore(it) }
                    onStatusMessage("Restored $ok of ${chosen.size} item(s) to where they were.")
                    sel = emptySet(); reload++
                }
            }
            ToolbarButton(Icons.Default.Delete, "Delete permanently", enabled = chosen.isNotEmpty(), showLabel = true) {
                scope.launch {
                    val ok = chosen.count { bin.deleteForever(it) }
                    onStatusMessage("Deleted $ok item(s) permanently.")
                    sel = emptySet(); reload++
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { confirmEmpty = true }, enabled = list.isNotEmpty()) { Text("Empty Recycle bin") }
        }
        HorizontalDivider()
        if (entries == null) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Loading…") }
        else if (list.isEmpty()) Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("The Recycle bin is empty.", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            Text("Files you delete in File Explorer come here first.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(list, key = { it.binUri }) { e ->
                val on = e.binUri in sel
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent)
                        .clickable { sel = if (on) sel - e.binUri else sel + e.binUri }
                        .padding(horizontal = 6.dp, vertical = 7.dp)
                ) {
                    Checkbox(checked = on, onCheckedChange = { sel = if (on) sel - e.binUri else sel + e.binUri }, modifier = Modifier.size(32.dp))
                    val fake = SafFileItem(Uri.parse(e.binUri), e.name, e.isDirectory, "", e.sizeBytes, e.deletedAt)
                    val (ic, tint) = iconFor(fake)
                    Icon(ic, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("From ${e.locationLabel(rootLabelOf(e.rootUri))}", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("Deleted " + ExplorerPolicy.formatDate(e.deletedAt), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(170.dp))
                    Text(ExplorerPolicy.formatSize(fake), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End, modifier = Modifier.width(72.dp))
                }
            }
        }
        HorizontalDivider()
        TextButton(onClick = onOpenPhoneTrash, modifier = Modifier.padding(start = 6.dp)) {
            Text("Files deleted in other apps? Open the phone's Trash (My Files)")
        }
    }
    if (confirmEmpty) AlertDialog(
        onDismissRequest = { confirmEmpty = false },
        title = { Text("Empty the Recycle bin?") },
        text = { Text("${list.size} item(s) will be deleted permanently.") },
        confirmButton = {
            TextButton(onClick = {
                confirmEmpty = false
                scope.launch {
                    val ok = list.count { bin.deleteForever(it) }
                    onStatusMessage("Emptied the Recycle bin ($ok item(s) deleted).")
                    reload++
                }
            }) { Text("Empty", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text("Cancel") } }
    )
}
