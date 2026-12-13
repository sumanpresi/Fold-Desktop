package com.folddesk.os.files

import android.net.Uri
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// ------------------------------------------------------------------------------------------------
// UI model (stateless content is screenshot-tested)
// ------------------------------------------------------------------------------------------------

data class BinRow(
    val key: String,
    val name: String,
    val isDirectory: Boolean,
    val location: String,
    val deleted: String,
    val size: String,
    val availability: RestoreAvailability,
    /** For "Needs recovery": where the item is now and what didn't finish. */
    val recoveryNote: String? = null
)

data class MediaRow(val key: String, val name: String, val folder: String, val expires: String, val size: String, val mime: String)

data class RecycleBinUiState(
    val loading: Boolean = false,
    val rows: List<BinRow> = emptyList(),
    val selected: Set<String> = emptySet(),
    val retentionDays: Int = 0,
    val mediaSupported: Boolean = true,
    val mediaAllowed: Boolean = false,
    val media: List<MediaRow> = emptyList(),
    val mediaSelected: Set<String> = emptySet()
)

class RecycleBinActions(
    val onToggle: (String) -> Unit = {},
    val onSelectAll: (Boolean) -> Unit = {},
    val onRestore: () -> Unit = {},
    val onDeletePermanently: () -> Unit = {},
    val onEmpty: () -> Unit = {},
    val onRetention: (Int) -> Unit = {},
    val onAllowMedia: () -> Unit = {},
    val onToggleMedia: (String) -> Unit = {},
    val onSelectAllMedia: (Boolean) -> Unit = {},
    val onRestoreMedia: () -> Unit = {},
    val onDeleteMedia: () -> Unit = {},
    val onOpenMyFilesTrash: () -> Unit = {},
    val onOpenGalleryTrash: () -> Unit = {}
)

// ------------------------------------------------------------------------------------------------
// Stateful screen
// ------------------------------------------------------------------------------------------------

/** Test tag of the Recycle Bin's scrolling list (UI tests scroll it). */
const val RECYCLE_BIN_LIST_TAG = "recycle-bin-list"

/**
 * Recycle Bin, in three clearly separate parts:
 *  A. FoldDesk Recycle Bin: files deleted in FoldDesk's File Explorer; fully managed here.
 *  B. Device media trash: photos/videos/music in Android's MediaStore trash; every change goes through Android's
 *     own confirmation.
 *  C. Samsung My Files / Gallery Trash: private to Samsung's apps; shortcuts only. FoldDesk can't read or empty them.
 */
@Composable
fun RecycleBinView(
    bin: RecycleBin,
    rootLabelOf: (String) -> String,
    onStatusMessage: (String) -> Unit,
    onOpenPhoneTrash: () -> Unit,
    onOpenGalleryTrash: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var listed by remember { mutableStateOf<List<ListedEntry>?>(null) }
    var media by remember { mutableStateOf<List<PhoneTrashItem>>(emptyList()) }
    var mediaAllowed by remember { mutableStateOf(PhoneTrash.hasPermission(context)) }
    var reload by remember { mutableIntStateOf(0) }
    var sel by remember { mutableStateOf(setOf<String>()) }
    var mediaSel by remember { mutableStateOf(setOf<String>()) }
    var retention by remember { mutableIntStateOf(bin.retentionDays) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var askWhere by remember { mutableStateOf<List<RecycledEntry>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }

    val systemConfirm = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { reload++ }
    val askPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { res -> mediaAllowed = res.values.any { it } || PhoneTrash.hasPermission(context); reload++ }
    fun confirmWithAndroid(pi: android.app.PendingIntent?) {
        if (pi == null) { onStatusMessage("Android didn't allow that change."); return }
        runCatching { systemConfirm.launch(androidx.activity.result.IntentSenderRequest.Builder(pi.intentSender).build()) }
            .onFailure { onStatusMessage("Couldn't show Android's confirmation: ${it.message}") }
    }

    LaunchedEffect(reload, mediaAllowed) {
        listed = runCatching { bin.list() }.getOrElse { onStatusMessage("Couldn't read the Recycle Bin: ${it.message}"); emptyList() }
        media = if (mediaAllowed) runCatching { PhoneTrash.list(context) }.getOrDefault(emptyList()) else emptyList()
        sel = sel.filter { k -> listed.orEmpty().any { it.entry.binUri == k } }.toSet()
        mediaSel = mediaSel.filter { k -> media.any { it.uri.toString() == k } }.toSet()
    }
    val entries = listed.orEmpty()
    val chosen = entries.filter { it.entry.binUri in sel }

    fun restore(items: List<ListedEntry>, target: RestoreTarget) {
        busy = true
        scope.launch {
            var ok = 0; var renamed = 0; val missing = mutableListOf<RecycledEntry>(); var unavailable = 0
            val kept = mutableListOf<String>(); val recovery = mutableListOf<String>(); val failed = mutableListOf<String>()
            items.forEach { l ->
                when (val r = bin.restore(l.entry, target)) {
                    is RestoreResult.Restored -> { ok++; if (r.renamed) renamed++ }
                    RestoreResult.FolderMissing -> missing += l.entry
                    RestoreResult.LocationUnavailable -> unavailable++
                    RestoreResult.ItemMissing -> failed += "${l.entry.name}: it's no longer in the Recycle Bin"
                    is RestoreResult.KeptInBin -> kept += "${l.entry.name}: ${r.reason}"
                    is RestoreResult.NeedsRecovery -> recovery += "${l.entry.name}: ${r.reason}"
                    is RestoreResult.Failed -> failed += "${l.entry.name}: ${r.reason}"
                }
            }
            // Only verified restores are reported as restored.
            val parts = buildList {
                if (ok > 0) add("Restored $ok item(s)" + if (renamed > 0) " ($renamed renamed so nothing was overwritten)" else "")
                if (unavailable > 0) add("$unavailable on a location that isn't available (plug the drive back in)")
                if (kept.isNotEmpty()) add("Not restored, still in the Recycle Bin: " + kept.joinToString("; "))
                if (recovery.isNotEmpty()) add("Needs recovery (see the item in the Recycle Bin, then tap Restore to try again): " + recovery.joinToString("; "))
                if (failed.isNotEmpty()) add("Not restored: " + failed.joinToString("; "))
            }
            if (parts.isNotEmpty()) onStatusMessage(parts.joinToString(". ") + ".")
            sel = emptySet(); busy = false; reload++
            if (missing.isNotEmpty()) askWhere = missing
        }
    }

    RecycleBinContent(
        state = RecycleBinUiState(
            loading = listed == null || busy,
            rows = entries.map { l ->
                val e = l.entry
                BinRow(
                    key = e.binUri, name = e.name, isDirectory = e.isDirectory,
                    location = e.locationLabel(rootLabelOf(e.rootUri)),
                    deleted = ExplorerPolicy.formatDate(e.deletedAt),
                    size = if (e.isDirectory) "Folder" else formatBytes(e.sizeBytes),
                    availability = l.availability,
                    recoveryNote = e.recovery?.let { r ->
                        "Left in ${folderLabelOf(r.folderUri)} as \"${nameOfUri(r.currentUri)}\" (should be \"${r.intendedName}\"): ${r.error}. Tap Restore to try again."
                    }
                )
            },
            selected = sel,
            retentionDays = retention,
            mediaSupported = PhoneTrash.supported,
            mediaAllowed = mediaAllowed,
            media = media.map { t ->
                MediaRow(t.uri.toString(), t.name, t.folder.ifBlank { "Phone storage" },
                    ExplorerPolicy.formatDate(t.expiresAtMillis).substringBefore(' '), formatBytes(t.sizeBytes), t.mimeType)
            },
            mediaSelected = mediaSel
        ),
        actions = RecycleBinActions(
            onToggle = { k -> sel = if (k in sel) sel - k else sel + k },
            onSelectAll = { all -> sel = if (all) entries.map { it.entry.binUri }.toSet() else emptySet() },
            onRestore = { restore(chosen, RestoreTarget.ORIGINAL) },
            onDeletePermanently = { confirmDelete = true },
            onEmpty = { confirmEmpty = true },
            onRetention = { d -> retention = d; bin.retentionDays = d; reload++ },
            onAllowMedia = { askPermission.launch(PhoneTrash.permissions()) },
            onToggleMedia = { k -> mediaSel = if (k in mediaSel) mediaSel - k else mediaSel + k },
            onSelectAllMedia = { all -> mediaSel = if (all) media.map { it.uri.toString() }.toSet() else emptySet() },
            onRestoreMedia = { confirmWithAndroid(PhoneTrash.restoreRequest(context, mediaSel.map { Uri.parse(it) })); mediaSel = emptySet() },
            onDeleteMedia = { confirmWithAndroid(PhoneTrash.deleteRequest(context, mediaSel.map { Uri.parse(it) })); mediaSel = emptySet() },
            onOpenMyFilesTrash = onOpenPhoneTrash,
            onOpenGalleryTrash = onOpenGalleryTrash
        )
    )

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        icon = { Icon(Icons.Default.DeleteForever, contentDescription = null) },
        title = { Text("Delete ${chosen.size} item(s) permanently?") },
        text = { Text("They will be removed from FoldDesk's Recycle Bin and can't be restored.") },
        confirmButton = {
            TextButton(onClick = {
                confirmDelete = false
                busy = true
                scope.launch {
                    val ok = chosen.count { bin.deleteForever(it.entry) }
                    val left = chosen.size - ok
                    onStatusMessage("Deleted $ok item(s) permanently." + if (left > 0) " $left couldn't be deleted (location unavailable or not allowed)." else "")
                    sel = emptySet(); busy = false; reload++
                }
            }) { Text("Delete permanently", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
    )

    if (confirmEmpty) AlertDialog(
        onDismissRequest = { confirmEmpty = false },
        icon = { Icon(Icons.Default.DeleteForever, contentDescription = null) },
        title = { Text("Empty FoldDesk Recycle Bin?") },
        text = {
            Text(
                "${entries.size} item(s) will be deleted permanently and can't be restored. " +
                    "Device media trash and Samsung's My Files / Gallery Trash are not affected."
            )
        },
        confirmButton = {
            TextButton(onClick = {
                confirmEmpty = false
                busy = true
                scope.launch {
                    val r = bin.emptyAll()
                    onStatusMessage(buildString {
                        append("Emptied FoldDesk Recycle Bin: ${r.deleted} deleted.")
                        if (r.unavailable > 0) append(" ${r.unavailable} kept because their drive or folder isn't available.")
                        if (r.failed > 0) append(" ${r.failed} couldn't be deleted.")
                    })
                    sel = emptySet(); busy = false; reload++
                }
            }) { Text("Empty", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text("Cancel") } }
    )

    if (askWhere.isNotEmpty()) {
        val items = askWhere
        AlertDialog(
            onDismissRequest = { askWhere = emptyList() },
            icon = { Icon(Icons.Default.Warning, contentDescription = null) },
            title = { Text("Original folder is gone") },
            text = {
                Text(
                    (if (items.size == 1) "\"${items[0].name}\" came from ${items[0].locationLabel(rootLabelOf(items[0].rootUri))}"
                    else "${items.size} items came from folders") +
                        ", which no longer exist. Where should FoldDesk restore " + (if (items.size == 1) "it?" else "them?")
                )
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = {
                        askWhere = emptyList()
                        restore(items.map { ListedEntry(it, RestoreAvailability.FOLDER_MISSING) }, RestoreTarget.RECREATE_ORIGINAL)
                    }) { Text("Recreate the original folder") }
                    TextButton(onClick = {
                        askWhere = emptyList()
                        restore(items.map { ListedEntry(it, RestoreAvailability.FOLDER_MISSING) }, RestoreTarget.TOP_OF_LOCATION)
                    }) { Text("Restore to the top of the location") }
                    TextButton(onClick = { askWhere = emptyList() }) { Text("Cancel") }
                }
            }
        )
    }
}

/** Readable folder from a SAF document URI ("primary:Documents/Reports" → "Documents › Reports"). */
private fun folderLabelOf(uri: String): String = runCatching {
    val id = android.provider.DocumentsContract.getDocumentId(Uri.parse(uri))
    id.substringAfter(':').ifBlank { "the top folder" }.replace("/", " › ")
}.getOrDefault("its folder")

private fun nameOfUri(uri: String): String = runCatching {
    android.provider.DocumentsContract.getDocumentId(Uri.parse(uri)).substringAfterLast('/').substringAfter(':')
}.getOrDefault(uri.substringAfterLast('/'))

private fun formatBytes(b: Long): String = when {
    b <= 0 -> "—"
    b < 1024 -> "$b B"
    b < 1024L * 1024 -> "%.1f KB".format(java.util.Locale.US, b / 1024.0)
    b < 1024L * 1024 * 1024 -> "%.1f MB".format(java.util.Locale.US, b / 1024.0 / 1024.0)
    else -> "%.2f GB".format(java.util.Locale.US, b / 1024.0 / 1024.0 / 1024.0)
}

// ------------------------------------------------------------------------------------------------
// Stateless content
// ------------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecycleBinContent(state: RecycleBinUiState, actions: RecycleBinActions, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        LazyColumn(Modifier.fillMaxSize().testTag(RECYCLE_BIN_LIST_TAG), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
            // ---------------- A. FoldDesk Recycle Bin ----------------
            item(key = "a_head") {
                SectionHeader(
                    title = "FoldDesk Recycle Bin",
                    count = state.rows.size,
                    subtitle = "Files you delete in FoldDesk's File Explorer come here first. Restore them or delete them for good."
                )
            }
            // Nothing to select in an empty bin, so the selection tools only show when there are items.
            if (state.rows.isNotEmpty()) item(key = "a_tools") {
                val all = state.rows.isNotEmpty() && state.selected.size == state.rows.size
                val some = state.selected.isNotEmpty()
                FlowRow(
                    verticalArrangement = Arrangement.Center,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                ) {
                    val tri = if (all) ToggleableState.On else if (some) ToggleableState.Indeterminate else ToggleableState.Off
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp))
                            .triStateToggleable(state = tri, enabled = state.rows.isNotEmpty(), role = Role.Checkbox) { actions.onSelectAll(!all) }
                            .padding(end = 8.dp)
                    ) {
                        TriStateCheckbox(state = tri, onClick = null, enabled = state.rows.isNotEmpty())
                        Text(if (some) "${state.selected.size} selected" else "Select all", style = MaterialTheme.typography.labelLarge)
                    }
                    ToolButton(Icons.Default.RestoreFromTrash, "Restore", some && !state.loading, wide, actions.onRestore)
                    ToolButton(Icons.Default.DeleteForever, "Delete permanently", some && !state.loading, wide, actions.onDeletePermanently)
                    ToolButton(Icons.Default.Delete, "Empty FoldDesk bin", state.rows.isNotEmpty() && !state.loading, true, actions.onEmpty)
                }
            }
            item(key = "a_retention") {
                FlowRow(
                    verticalArrangement = Arrangement.Center,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
                ) {
                    Text("Keep deleted items:", style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.CenterVertically))
                    listOf(0 to "Until I empty the bin", 30 to "30 days", 60 to "60 days").forEach { (d, label) ->
                        FilterChip(selected = state.retentionDays == d, onClick = { actions.onRetention(d) }, label = { Text(label) })
                    }
                }
            }
            if (state.loading && state.rows.isEmpty()) {
                item(key = "a_loading") { Text("Loading…", modifier = Modifier.padding(16.dp)) }
            } else if (state.rows.isEmpty()) {
                item(key = "a_empty") {
                    Text(
                        "Nothing here. Files you delete in File Explorer will appear here first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            } else {
                items(state.rows, key = { "a_" + it.key }) { r -> BinItemRow(r, r.key in state.selected, wide) { actions.onToggle(r.key) } }
            }

            // ---------------- B. Device media trash ----------------
            if (state.mediaSupported) {
                item(key = "b_div") { HorizontalDivider(Modifier.padding(top = 12.dp)) }
                item(key = "b_head") {
                    SectionHeader(
                        title = "Device media trash",
                        count = if (state.mediaAllowed) state.media.size else null,
                        subtitle = "Photos, videos and music that apps moved to Android's trash. Android removes them for good after " +
                            "about 30 days and asks you to confirm every change made here."
                    )
                }
                if (!state.mediaAllowed) {
                    item(key = "b_allow") {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            Text("FoldDesk needs permission to see photos, videos and music to list them.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(onClick = actions.onAllowMedia) { Text("Allow") }
                        }
                    }
                } else {
                    if (state.media.isNotEmpty()) item(key = "b_tools") {
                        val all = state.media.isNotEmpty() && state.mediaSelected.size == state.media.size
                        val some = state.mediaSelected.isNotEmpty()
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                            val tri = if (all) ToggleableState.On else if (some) ToggleableState.Indeterminate else ToggleableState.Off
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                    .triStateToggleable(state = tri, enabled = state.media.isNotEmpty(), role = Role.Checkbox) { actions.onSelectAllMedia(!all) }
                                    .padding(end = 8.dp)
                            ) {
                                TriStateCheckbox(state = tri, onClick = null, enabled = state.media.isNotEmpty())
                                Text(if (some) "${state.mediaSelected.size} selected" else "Select all", style = MaterialTheme.typography.labelLarge)
                            }
                            ToolButton(Icons.Default.RestoreFromTrash, "Restore", some, wide, actions.onRestoreMedia, "Restore from device media trash")
                            ToolButton(Icons.Default.DeleteForever, "Delete permanently", some, wide, actions.onDeleteMedia, "Delete permanently from device media trash")
                        }
                    }
                    if (state.media.isEmpty()) item(key = "b_empty") {
                        Text("Android's media trash is empty.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    } else items(state.media, key = { "b_" + it.key }) { m -> MediaItemRow(m, m.key in state.mediaSelected) { actions.onToggleMedia(m.key) } }
                }
            }

            // ---------------- C. Samsung My Files / Gallery Trash ----------------
            item(key = "c_div") { HorizontalDivider(Modifier.padding(top = 12.dp)) }
            item(key = "c_card") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(12.dp)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Samsung My Files and Gallery Trash", style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.semantics { heading() })
                        }
                        Text(
                            "Files deleted in Samsung's My Files or Gallery go to those apps' own Trash. It's private to Samsung's apps: " +
                                "FoldDesk can't see, restore or empty it. Open it in Samsung's app instead.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = actions.onOpenMyFilesTrash) { Text("Open My Files Trash") }
                            OutlinedButton(onClick = actions.onOpenGalleryTrash) { Text("Open Gallery Trash") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int?, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
        Text(
            if (count != null) "$title ($count)" else title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, enabled: Boolean, showLabel: Boolean, onClick: () -> Unit, description: String = label) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = description }
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        if (showLabel) { Spacer(Modifier.width(6.dp)); Text(label, maxLines = 1, softWrap = false) }
    }
}

@Composable
private fun BinItemRow(r: BinRow, selected: Boolean, wide: Boolean, onToggle: () -> Unit) {
    val status = r.availability.takeIf { it != RestoreAvailability.READY }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Checkbox(checked = selected, onCheckedChange = null)
        Icon(
            if (r.isDirectory) Icons.Default.Folder else iconFor(r.name),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(r.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("From ${r.location}", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!wide) Text("Deleted ${r.deleted} · ${r.size}", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            if (status != null) Row(verticalAlignment = Alignment.CenterVertically) {
                val c = if (status == RestoreAvailability.NEEDS_RECOVERY) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                Icon(Icons.Default.Warning, contentDescription = null, tint = c, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (status == RestoreAvailability.NEEDS_RECOVERY) "Needs recovery" else status.label,
                    style = MaterialTheme.typography.labelSmall, color = c, fontWeight = FontWeight.SemiBold)
            }
            r.recoveryNote?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
        }
        if (wide) {
            Text("Deleted ${r.deleted}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.width(190.dp))
            Text(r.size, style = MaterialTheme.typography.bodySmall, maxLines = 1, modifier = Modifier.width(76.dp))
        }
    }
}

@Composable
private fun MediaItemRow(m: MediaRow, selected: Boolean, onToggle: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Checkbox(checked = selected, onCheckedChange = null)
        Icon(
            when { m.mime.startsWith("video") -> Icons.Default.Movie; m.mime.startsWith("audio") -> Icons.Default.Audiotrack; else -> Icons.Default.Image },
            contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(m.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${m.folder} · ${m.size} · removed for good ${m.expires}", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun iconFor(name: String): ImageVector {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "jpg", "jpeg", "png", "gif", "webp", "heic", "bmp" -> Icons.Default.Image
        "mp4", "mkv", "mov", "webm", "avi" -> Icons.Default.Movie
        "mp3", "m4a", "wav", "flac", "ogg", "aac" -> Icons.Default.Audiotrack
        else -> Icons.Default.Description
    }
}
