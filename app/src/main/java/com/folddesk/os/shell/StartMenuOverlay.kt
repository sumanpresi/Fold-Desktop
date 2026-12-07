package com.folddesk.os.shell

import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.clip
import com.folddesk.os.launcher.AppRef
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folddesk.os.files.SafFileItem
import com.folddesk.os.launcher.InstalledAppInfo
import com.folddesk.os.storage.EditorDocumentEntity
import com.folddesk.os.storage.NoteEntity
import com.folddesk.os.windowmanager.InternalAppType

data class UnifiedSearchResults(
    val tools: List<InternalAppType>,
    val installedApps: List<InstalledAppInfo>,
    val notes: List<NoteEntity>,
    val documents: List<EditorDocumentEntity>,
    val files: List<SafFileItem>
)

/**
 * Pure JVM-testable Start Menu sizing & search helper.
 */
object StartMenuPolicy {
    fun computeAdaptiveBoundsDp(deskWidthDp: Float, deskHeightDp: Float): Pair<Float, Float> {
        // Wider and taller than before (Windows 11 Start is ~640dp) but always inside the desk.
        val width = (deskWidthDp - 20f).coerceIn(240f, 620f)
        val maxHeight = (deskHeightDp - 24f).coerceIn(220f, 640f)
        return Pair(width, maxHeight)
    }

    fun filterAll(
        query: String,
        installedApps: List<InstalledAppInfo>,
        notes: List<NoteEntity>,
        documents: List<EditorDocumentEntity>,
        files: List<SafFileItem>
    ): UnifiedSearchResults {
        val allTools = InternalAppType.entries.filter { it != InternalAppType.CUSTOM_WEB_APP }
        val q = query.trim()
        if (q.isEmpty()) {
            return UnifiedSearchResults(
                tools = allTools,
                installedApps = emptyList(),
                notes = emptyList(),
                documents = documents.take(4),
                files = emptyList()
            )
        }
        return UnifiedSearchResults(
            tools = allTools.filter { it.defaultTitle.contains(q, ignoreCase = true) },
            installedApps = installedApps.filter {
                it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
            }.take(6),
            notes = notes.filter {
                it.title.contains(q, ignoreCase = true) || it.content.contains(q, ignoreCase = true)
            }.take(5),
            documents = documents.filter {
                it.title.contains(q, ignoreCase = true) || it.content.contains(q, ignoreCase = true)
            }.take(5),
            files = files.filter { it.name.contains(q, ignoreCase = true) }.take(6)
        )
    }
}

private data class StartEntry(val ref: AppRef, val label: String)

private sealed class AllAppsItem {
    data class Header(val letter: Char) : AllAppsItem()
    data class App(val entry: StartEntry) : AllAppsItem()
}

/**
 * Windows 11-style Start: search on top, Favourites grid with "All apps" button, Recommended items below.
 * "All apps" is an A-Z icon grid with a letter strip for jumping. Every app's options (favourite,
 * taskbar, desktop) are in its long-press menu, so the lists stay clean.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StartMenuOverlay(
    deskWidthDp: Float,
    deskHeightDp: Float,
    recentApps: List<InternalAppType>,
    favoriteApps: List<AppRef>,
    onLaunchApp: (AppRef) -> Unit,
    onToggleFavorite: (AppRef) -> Unit,
    onAddToDesktop: (AppRef) -> Unit,
    pinnedApps: List<AppRef> = emptyList(),
    onTogglePin: (AppRef) -> Unit = {},
    notes: List<NoteEntity>,
    documents: List<EditorDocumentEntity>,
    installedApps: List<InstalledAppInfo>,
    onSearchAuthorizedFiles: suspend (String) -> List<SafFileItem>,
    onOpenTool: (InternalAppType) -> Unit,
    onOpenDocument: (EditorDocumentEntity) -> Unit,
    onOpenNote: (NoteEntity) -> Unit,
    onOpenFile: (Uri, String, String) -> Unit,
    iconProvider: (InternalAppType) -> ImageVector,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var showAllApps by remember { mutableStateOf(false) }
    var matchedFiles by remember { mutableStateOf<List<SafFileItem>>(emptyList()) }

    LaunchedEffect(query) {
        matchedFiles = if (query.trim().length >= 2) onSearchAuthorizedFiles(query.trim()) else emptyList()
    }

    val (menuW, menuMaxH) = StartMenuPolicy.computeAdaptiveBoundsDp(deskWidthDp, deskHeightDp)
    val results = remember(query, installedApps, notes, documents, matchedFiles) {
        StartMenuPolicy.filterAll(query, installedApps, notes, documents, matchedFiles)
    }
    val allEntries = remember(installedApps) {
        (InternalAppType.entries.filter { it != InternalAppType.CUSTOM_WEB_APP }.map { StartEntry(AppRef.Tool(it), it.defaultTitle) } +
            installedApps.map { StartEntry(AppRef.Android(it.packageName), it.label) })
            .distinctBy { it.ref.key }
            .sortedBy { it.label.lowercase() }
    }
    val favKeys = favoriteApps.map { it.key }.toSet()
    val pinKeys = pinnedApps.map { it.key }.toSet()
    val labelOf: (AppRef) -> String = { ref -> allEntries.firstOrNull { it.ref.key == ref.key }?.label ?: favouriteLabel(ref, installedApps) }

    @Composable
    fun Tile(ref: AppRef, label: String) {
        StartAppTile(
            ref = ref,
            label = label,
            installedApps = installedApps,
            isFavorite = ref.key in favKeys,
            isPinned = ref.key in pinKeys,
            onOpen = { onLaunchApp(ref) },
            onToggleFavorite = { onToggleFavorite(ref) },
            onTogglePin = { onTogglePin(ref) },
            onAddToDesktop = { onAddToDesktop(ref) }
        )
    }

    Surface(
        tonalElevation = 0.dp,
        shadowElevation = 16.dp,
        // Fully opaque: a translucent panel let the window text underneath show through.
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .imePadding()
            .padding(10.dp)
            .width(menuW.dp)
            .height(menuMaxH.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp)) {
            // Compact search box (prototype: 34dp tall, 8dp radius, accent border).
            androidx.compose.foundation.text.BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 38.dp)
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f), RoundedCornerShape(19.dp))
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), RoundedCornerShape(19.dp))
                            .padding(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    "Search apps, tools, notes, documents and files",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    maxLines = 1
                                )
                            }
                            inner()
                        }
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            )
            Spacer(Modifier.height(10.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    query.isNotBlank() -> SearchResultsList(
                        results = results,
                        installedApps = installedApps,
                        favKeys = favKeys,
                        pinKeys = pinKeys,
                        onLaunchApp = onLaunchApp,
                        onToggleFavorite = onToggleFavorite,
                        onTogglePin = onTogglePin,
                        onAddToDesktop = onAddToDesktop,
                        onOpenDocument = onOpenDocument,
                        onOpenNote = onOpenNote,
                        onOpenFile = onOpenFile
                    )

                    showAllApps -> AllAppsView(
                        entries = allEntries,
                        onBack = { showAllApps = false },
                        tile = { e -> Tile(e.ref, e.label) }
                    )

                    else -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 84.dp),
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader("Favourites") {
                                TextButton(onClick = { showAllApps = true }) {
                                    Text("All apps")
                                    Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        if (favoriteApps.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    "Nothing here yet. Open All apps, long-press any app and choose Add to favourites.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        }
                        items(favoriteApps, key = { "fav_${it.key}" }) { ref -> Tile(ref, labelOf(ref)) }

                        val recentDocs = documents.take(4)
                        val recentTools = recentApps.take(4)
                        if (recentDocs.isNotEmpty() || recentTools.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) { SectionHeader("Recommended") {} }
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                val rows = recentTools.map { t ->
                                    Triple(iconProvider(t), t.defaultTitle, "Recently used tool") to { onOpenTool(t) }
                                } + recentDocs.map { d ->
                                    Triple(Icons.Default.Description, d.title, "Recent document") to { onOpenDocument(d) }
                                }
                                Column {
                                    rows.chunked(2).forEach { pair ->
                                        Row(Modifier.fillMaxWidth()) {
                                            pair.forEach { (info, open) ->
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable(onClick = open)
                                                        .padding(horizontal = 8.dp, vertical = 8.dp)
                                                ) {
                                                    Icon(info.first, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                                    Spacer(Modifier.width(10.dp))
                                                    Column {
                                                        Text(info.second, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(info.third, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(Modifier.padding(top = 4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                Text(
                    "FoldDesk ${com.folddesk.os.BuildConfig.VERSION_NAME.substringBefore('-')} • ${com.folddesk.os.BuildConfig.BUILD_LABEL}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "Long-press any app for options",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(onClick = { onOpenTool(InternalAppType.SETTINGS) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, trailing: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** All apps: A-Z icon grid with letter headers and a letter strip on the right to jump. */
@Composable
private fun AllAppsView(
    entries: List<StartEntry>,
    onBack: () -> Unit,
    tile: @Composable (StartEntry) -> Unit
) {
    val gridItems = remember(entries) {
        val out = mutableListOf<AllAppsItem>()
        var last: Char? = null
        entries.forEach { e ->
            val c = e.label.firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() } ?: '#'
            if (c != last) { out += AllAppsItem.Header(c); last = c }
            out += AllAppsItem.App(e)
        }
        out.toList()
    }
    val letterIndex = remember(gridItems) {
        gridItems.mapIndexedNotNull { i, it -> (it as? AllAppsItem.Header)?.let { h -> h.letter to i } }.toMap()
    }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        SectionHeader("All apps (${entries.size})") {
            TextButton(onClick = onBack) {
                Icon(Icons.Default.ChevronLeft, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("Back")
            }
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 84.dp),
                state = gridState,
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                gridItems.forEach { gi ->
                    when (gi) {
                        is AllAppsItem.Header -> item(key = "h_${gi.letter}", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                gi.letter.toString(),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp)
                            )
                        }
                        is AllAppsItem.App -> item(key = "a_${gi.entry.ref.key}") { tile(gi.entry) }
                    }
                }
            }
            // Letter strip: tap a letter to jump.
            Column(
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(22.dp).fillMaxHeight()
            ) {
                (listOf('#') + ('A'..'Z')).forEach { c ->
                    val target = letterIndex[c]
                    Text(
                        c.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (target != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(enabled = target != null) {
                                target?.let { scope.launch { gridState.scrollToItem(it) } }
                            }
                            .padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StartAppTile(
    ref: AppRef,
    label: String,
    installedApps: List<InstalledAppInfo>,
    isFavorite: Boolean,
    isPinned: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePin: () -> Unit,
    onAddToDesktop: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onOpen, onLongClick = { menu = true }, onLongClickLabel = "App options")
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
        ) {
            AppRefIcon(ref, installedApps, 28.dp, tint = if (ref is AppRef.Tool) MaterialTheme.colorScheme.primary else null)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        AppActionsMenu(
            expanded = menu,
            onDismiss = { menu = false },
            isFavorite = isFavorite,
            isPinned = isPinned,
            onToggleFavorite = onToggleFavorite,
            onTogglePin = onTogglePin,
            onAddToDesktop = onAddToDesktop
        )
    }
}

@Composable
private fun SearchResultsList(
    results: UnifiedSearchResults,
    installedApps: List<InstalledAppInfo>,
    favKeys: Set<String>,
    pinKeys: Set<String>,
    onLaunchApp: (AppRef) -> Unit,
    onToggleFavorite: (AppRef) -> Unit,
    onTogglePin: (AppRef) -> Unit,
    onAddToDesktop: (AppRef) -> Unit,
    onOpenDocument: (EditorDocumentEntity) -> Unit,
    onOpenNote: (NoteEntity) -> Unit,
    onOpenFile: (Uri, String, String) -> Unit
) {
    val appRefs = results.tools.map { AppRef.Tool(it) to it.defaultTitle } +
        results.installedApps.map { AppRef.Android(it.packageName) to it.label }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (appRefs.isEmpty() && results.documents.isEmpty() && results.notes.isEmpty() && results.files.isEmpty()) {
            item { Text("No matches.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp)) }
        }
        if (appRefs.isNotEmpty()) {
            item { ResultHeader("Apps") }
            items(appRefs, key = { "r_${it.first.key}" }) { (ref, label) ->
                AppResultRow(
                    ref = ref,
                    label = label,
                    installedApps = installedApps,
                    isFavorite = ref.key in favKeys,
                    onOpen = { onLaunchApp(ref) },
                    onToggleFavorite = { onToggleFavorite(ref) },
                    onAddToDesktop = { onAddToDesktop(ref) },
                    isPinned = ref.key in pinKeys,
                    onTogglePin = { onTogglePin(ref) }
                )
            }
        }
        if (results.documents.isNotEmpty()) {
            item { ResultHeader("Documents") }
            items(results.documents, key = { "doc_${it.id}" }) { doc ->
                SimpleResultRow(Icons.Default.Description, doc.title) { onOpenDocument(doc) }
            }
        }
        if (results.notes.isNotEmpty()) {
            item { ResultHeader("Notes") }
            items(results.notes, key = { "note_${it.id}" }) { note ->
                SimpleResultRow(Icons.Default.EditNote, note.title) { onOpenNote(note) }
            }
        }
        if (results.files.isNotEmpty()) {
            item { ResultHeader("Files") }
            items(results.files, key = { "saf_${it.uri}" }) { f ->
                SimpleResultRow(Icons.Default.Folder, f.name) { onOpenFile(f.uri, f.name, f.mimeType) }
            }
        }
    }
}

@Composable
private fun ResultHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 6.dp)
    )
}

@Composable
private fun SimpleResultRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun favouriteLabel(ref: AppRef, installedApps: List<InstalledAppInfo>): String = when (ref) {
    is AppRef.Tool -> ref.type.defaultTitle
    is AppRef.Android -> installedApps.find { it.packageName == ref.packageName }?.label ?: ref.packageName
}

/** Search result: tap to open, long-press for options. A star shows favourites. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppResultRow(
    ref: AppRef,
    label: String,
    installedApps: List<InstalledAppInfo>,
    isFavorite: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToDesktop: () -> Unit,
    isPinned: Boolean = false,
    onTogglePin: () -> Unit = {}
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
            .padding(vertical = 6.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AppRefIcon(ref, installedApps, 24.dp)
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (isFavorite) Icon(Icons.Default.Star, contentDescription = "Favourite", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(14.dp))
        AppActionsMenu(
            expanded = menu,
            onDismiss = { menu = false },
            isFavorite = isFavorite,
            isPinned = isPinned,
            onToggleFavorite = onToggleFavorite,
            onTogglePin = onTogglePin,
            onAddToDesktop = onAddToDesktop
        )
    }
}

/** Long-press options for an app in Start. */
@Composable
private fun AppActionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    isFavorite: Boolean,
    isPinned: Boolean,
    onToggleFavorite: () -> Unit,
    onTogglePin: () -> Unit,
    onAddToDesktop: () -> Unit
) {
    androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        androidx.compose.material3.DropdownMenuItem(
            text = { Text(if (isFavorite) "Remove from favourites" else "Add to favourites") },
            onClick = { onDismiss(); onToggleFavorite() }
        )
        androidx.compose.material3.DropdownMenuItem(
            text = { Text(if (isPinned) "Unpin from taskbar" else "Pin to taskbar") },
            onClick = { onDismiss(); onTogglePin() }
        )
        androidx.compose.material3.DropdownMenuItem(
            text = { Text("Add to desktop") },
            onClick = { onDismiss(); onAddToDesktop() }
        )
    }
}
