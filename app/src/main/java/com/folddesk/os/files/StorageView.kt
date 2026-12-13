package com.folddesk.os.files

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The last scan, kept while FoldDesk runs so reopening the page is instant. */
private object StorageScanCache {
    @Volatile var report: StorageReport? = null
}

private fun colorFor(key: String): Color = when (key) {
    "apps" -> Color(0xFF0078D4)
    "image" -> Color(0xFFE3008C)
    "video" -> Color(0xFF8764B8)
    "audio" -> Color(0xFF00B294)
    "other" -> Color(0xFFFFB900)
    else -> Color(0xFF7A7574)
}

private fun kindForKey(key: String): StorageKind? = StorageKind.values().firstOrNull { it.name.lowercase() == key }

/**
 * Storage page (This PC › Phone storage › Storage details): what uses the space, the biggest folders and
 * files, apps, and suggestions, like Windows' Settings › Storage. Media files can be moved to the phone's
 * Trash (Android asks to confirm, and they can be restored for 30 days).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StorageView(
    allowedTrees: List<String>,
    onOpenFile: (Uri, String, String) -> Unit,
    onStatusMessage: (String) -> Unit,
    onAddFolders: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf(StorageScanCache.report) }
    var progress by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var filter by remember { mutableStateOf<StorageKind?>(null) }
    var showAllFiles by remember { mutableStateOf(false) }
    var ticked by remember { mutableStateOf(setOf<Uri>()) }
    var menuFor by remember { mutableStateOf<LargeFile?>(null) }
    var pendingTrash by remember { mutableStateOf<List<LargeFile>>(emptyList()) }

    fun scan() {
        job?.cancel()
        job = scope.launch {
            progress = "Starting…"
            try {
                val r = StorageAnalyzer.analyze(context, allowedTrees) { msg -> progress = msg }
                StorageScanCache.report = r
                report = r
                ticked = emptySet()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onStatusMessage("Couldn't measure storage: ${e.message}")
            } finally {
                progress = null
            }
        }
    }
    LaunchedEffect(Unit) { if (report == null) scan() }

    val askMedia = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { scan() }
    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val gone = pendingTrash
        pendingTrash = emptyList()
        if (result.resultCode == android.app.Activity.RESULT_OK && gone.isNotEmpty()) {
            val uris = gone.map { it.uri }.toSet()
            report = report?.let { r -> r.copy(largestFiles = r.largestFiles.filterNot { it.uri in uris }) }
            StorageScanCache.report = report
            ticked = ticked - uris
            onStatusMessage("Moved ${gone.size} file(s) (${DriveCapacities.formatGb(gone.sumOf { it.bytes })}) to the phone's Trash. " +
                "They can be restored from FoldDesk's Recycle bin for 30 days. Scan again to update the totals.")
        }
    }

    fun moveToTrash(files: List<LargeFile>) {
        val media = files.filter { it.isMedia }
        if (media.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            onStatusMessage("Only photos, videos and audio can be moved to the phone's Trash from here. Open the folder in File Explorer to delete other files.")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) runCatching {
            val req = MediaStore.createTrashRequest(context.contentResolver, media.map { it.uri }, true)
            pendingTrash = media
            trashLauncher.launch(IntentSenderRequest.Builder(req.intentSender).build())
        }.onFailure { pendingTrash = emptyList(); onStatusMessage("Android refused: ${it.message}") }
    }

    fun openUsageAccess() {
        val tries = listOf(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}")),
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        )
        val ok = tries.any { i -> runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
        if (ok) onStatusMessage("Find FoldDesk OS, turn on \"Permit usage access\", then come back and tap Scan again.")
        else onStatusMessage("Couldn't open Usage access settings.")
    }

    fun openAppInfo(pkg: String) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { onStatusMessage("Couldn't open App info.") }
    }

    fun sendToClaude(r: StorageReport) {
        val text = StorageAnalyzer.reportText(r, com.folddesk.os.support.AppVersion.full)
        val link = com.folddesk.os.support.BugReportChat.url.value
        if (link != null) {
            FileActions.copyText(context, "FoldDesk storage report", text)
            if (com.folddesk.os.support.BugReportChat.openLink(context, link)) {
                onStatusMessage("Storage report copied. In your Claude chat, long-press the message box and Paste.")
                return
            }
        }
        if (!FileActions.shareText(context, "FoldDesk storage report", text)) onStatusMessage("No app can receive the report.")
    }

    fun act(a: SuggestionAction) {
        when (a) {
            SuggestionAction.SHOW_VIDEOS -> filter = StorageKind.VIDEO
            SuggestionAction.SHOW_IMAGES -> filter = StorageKind.IMAGE
            SuggestionAction.SHOW_AUDIO -> filter = StorageKind.AUDIO
            SuggestionAction.SHOW_OTHER -> filter = StorageKind.OTHER
            SuggestionAction.SHOW_ALL_LARGE -> filter = null
            SuggestionAction.SHOW_APPS -> {}
            SuggestionAction.ALLOW_MEDIA -> askMedia.launch(PhoneTrash.permissions())
            SuggestionAction.ALLOW_USAGE -> openUsageAccess()
            SuggestionAction.ADD_FOLDERS -> onAddFolders()
            SuggestionAction.NONE -> {}
        }
    }

    val r = report
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        item(key = "head") {
            Column(Modifier.padding(top = 12.dp, bottom = 8.dp)) {
                Text("Storage", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (r != null) Text(
                    "${DriveCapacities.formatGb(r.usedBytes)} used of ${DriveCapacities.formatGb(r.totalBytes)} · ${DriveCapacities.formatGb(r.freeBytes)} free",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (progress != null) OutlinedButton(onClick = { job?.cancel() }) { Text("Stop") }
                    else OutlinedButton(onClick = { scan() }) { Text("Scan again") }
                    if (r != null) Button(onClick = { sendToClaude(r) }) { Text("Ask Claude about it") }
                }
                progress?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
                }
            }
        }
        if (r == null) return@LazyColumn

        // ── Stacked bar + legend
        item(key = "bar") {
            val parts = r.categories.filter { it.bytes > 0 }
            val total = r.totalBytes.coerceAtLeast(1L).toFloat()
            Row(
                Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .semantics { contentDescription = "Storage used by category" }
            ) {
                parts.forEach { c ->
                    val w = (c.bytes / total).coerceIn(0f, 1f)
                    if (w > 0.002f) Box(Modifier.weight(w).height(18.dp).background(colorFor(c.key)))
                }
                val freeW = (r.freeBytes / total).coerceIn(0f, 1f)
                if (freeW > 0.002f) Spacer(Modifier.weight(freeW))
            }
            Spacer(Modifier.height(8.dp))
        }
        items(r.categories.filter { it.bytes > 0 }.sortedByDescending { it.bytes }.size) { i ->
            val c = r.categories.filter { it.bytes > 0 }.sortedByDescending { it.bytes }[i]
            val kind = kindForKey(c.key)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
                    .combinedClickable(enabled = kind != null, onClick = { filter = kind; showAllFiles = false })
                    .padding(vertical = 6.dp)
            ) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(colorFor(c.key)))
                Spacer(Modifier.width(10.dp))
                Text(c.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(DriveCapacities.formatGb(c.bytes), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "${(c.bytes * 100.0 / r.totalBytes.coerceAtLeast(1L)).let { if (it < 1) "<1" else it.toInt().toString() }}%",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End, modifier = Modifier.width(44.dp)
                )
            }
        }

        // ── Suggestions
        val tips = StorageAnalyzer.suggestions(r)
        if (tips.isNotEmpty()) {
            item(key = "tips_h") { SectionTitle("Suggestions") }
            items(tips.size) { i ->
                val t = tips[i]
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.07f),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(t.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(t.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (t.action != SuggestionAction.NONE && t.action != SuggestionAction.SHOW_APPS) TextButton(onClick = { act(t.action) }) {
                            Text(when (t.action) {
                                SuggestionAction.ALLOW_MEDIA, SuggestionAction.ALLOW_USAGE -> "Allow"
                                SuggestionAction.ADD_FOLDERS -> "Add"
                                else -> "Show"
                            })
                        }
                    }
                }
            }
        }

        // ── Largest files
        item(key = "files_h") {
            SectionTitle("Largest files")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("All") })
                StorageKind.values().forEach { k ->
                    FilterChip(selected = filter == k, onClick = { filter = k; showAllFiles = false }, label = { Text(k.label) })
                }
            }
            Text(
                "Files of ${DriveCapacities.formatGb(StorageAnalyzer.LARGE_FILE_MIN_BYTES)} or more. Tap to open; tick photos, videos or audio to move them to the phone's Trash.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
        val files = r.largestFiles.filter { filter == null || it.kind == filter }
        val visible = if (showAllFiles) files else files.take(50)
        if (files.isEmpty()) item(key = "files_none") {
            Text("No large files found here.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
        }
        items(visible.size, key = { "f_" + visible[it].uri.toString() }) { i ->
            val f = visible[i]
            Box {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
                        .background(if (f.uri in ticked) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent)
                        .combinedClickable(onClick = { onOpenFile(f.uri, f.name, f.mimeType) }, onLongClick = { menuFor = f })
                        .padding(vertical = 2.dp)
                ) {
                    Checkbox(
                        checked = f.uri in ticked,
                        enabled = f.isMedia,
                        onCheckedChange = { on -> ticked = if (on) ticked + f.uri else ticked - f.uri }
                    )
                    Box(Modifier.size(10.dp).clip(CircleShape).background(colorFor(f.kind.name.lowercase())))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            f.folder + if (f.modifiedMillis > 0) " · " + ExplorerPolicy.formatDate(f.modifiedMillis) else "",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(DriveCapacities.formatGb(f.bytes), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 8.dp))
                }
                FileContextMenu(
                    expanded = menuFor == f,
                    onDismiss = { menuFor = null },
                    title = null,
                    quickActions = listOf(
                        MenuQuickAction(Icons.Default.Share, "Share") {
                            if (!FileActions.share(context, listOf(f.uri to f.mimeType))) onStatusMessage("No app can receive this file.")
                        },
                        MenuQuickAction(Icons.Default.Delete, "Trash", enabled = f.isMedia) { moveToTrash(listOf(f)) }
                    ),
                    entries = listOf(
                        MenuEntry(Icons.AutoMirrored.Filled.OpenInNew, "Open") { onOpenFile(f.uri, f.name, f.mimeType) },
                        MenuEntry(Icons.Default.Link, "Copy as path") {
                            FileActions.copyText(context, "Path", "${f.folder}/${f.name}"); onStatusMessage("Copied the path of ${f.name}.")
                        }
                    ),
                    showShortcuts = false
                )
            }
        }
        if (!showAllFiles && files.size > visible.size) item(key = "files_more") {
            TextButton(onClick = { showAllFiles = true }) { Text("Show all ${files.size}") }
        }
        if (ticked.isNotEmpty()) item(key = "files_trash") {
            val sel = r.largestFiles.filter { it.uri in ticked }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                Button(onClick = { moveToTrash(sel) }) { Text("Move ${sel.size} to Trash (${DriveCapacities.formatGb(sel.sumOf { it.bytes })})") }
                TextButton(onClick = { ticked = emptySet() }) { Text("Clear") }
            }
        }

        // ── Biggest folders
        if (r.folders.isNotEmpty()) {
            item(key = "folders_h") { SectionTitle("Biggest folders") }
            val maxF = r.folders.first().bytes.coerceAtLeast(1L).toFloat()
            items(r.folders.take(15).size) { i ->
                val fo = r.folders[i]
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fo.path, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("${fo.files} files · ${DriveCapacities.formatGb(fo.bytes)}", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box(Modifier.fillMaxWidth().padding(top = 3.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        Box(Modifier.fillMaxWidth((fo.bytes / maxF).coerceIn(0.01f, 1f)).height(4.dp).background(MaterialTheme.colorScheme.primary))
                    }
                }
            }
        }

        // ── Apps
        item(key = "apps_h") { SectionTitle("Apps") }
        val apps = r.apps
        if (apps == null) item(key = "apps_off") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Turn on Usage access to see how much space each app uses.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = { openUsageAccess() }) { Text("Allow") }
            }
        } else {
            items(apps.take(20).size) { i ->
                val a = apps[i]
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
                        .combinedClickable(onClick = { openAppInfo(a.packageName) }).padding(vertical = 6.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(a.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("App ${DriveCapacities.formatGb(a.appBytes)} · data ${DriveCapacities.formatGb(a.dataBytes)} · cache ${DriveCapacities.formatGb(a.cacheBytes)}",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(DriveCapacities.formatGb(a.totalBytes), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }
            }
            item(key = "apps_note") {
                Text("Tap an app to open App info, where you can clear its cache or uninstall it.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item(key = "foot") {
            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            Text(
                "Measured: ${r.scannedFiles} files" + (if (r.scannedAllowedFolders > 0) " (including ${r.scannedAllowedFolders} allowed folder(s))" else "") +
                    ". \"System & other\" is Android itself and app files no other app can see.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 16.dp)
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
}
