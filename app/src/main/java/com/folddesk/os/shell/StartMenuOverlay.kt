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
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RestartAlt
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
    fun computeAdaptiveBoundsDp(deskWidthDp: Float, deskHeightDp: Float, win11: Boolean = false): Pair<Float, Float> {
        // Windows 11 look: a PC-like Start (wide Pinned grid). Other styles stay compact (Suman's earlier choice).
        if (win11) return Pair((deskWidthDp - 20f).coerceIn(280f, 560f), (deskHeightDp - 24f).coerceIn(260f, 660f))
        val width = (deskWidthDp - 20f).coerceIn(240f, 320f)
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
    modifier: Modifier = Modifier,
    onReportBug: () -> Unit = {}
) {
    var query by remember { mutableStateOf("") }
    var showAllApps by remember { mutableStateOf(false) }
    var matchedFiles by remember { mutableStateOf<List<SafFileItem>>(emptyList()) }

    LaunchedEffect(query) {
        matchedFiles = if (query.trim().length >= 2) onSearchAuthorizedFiles(query.trim()) else emptyList()
    }

    val win11 = com.folddesk.os.ui.theme.isWin11Style(com.folddesk.os.ui.theme.LocalShellStyle.current)
    val context = androidx.compose.ui.platform.LocalContext.current
    var powerMenu by remember { mutableStateOf(false) }
    val (menuW, menuMaxH) = StartMenuPolicy.computeAdaptiveBoundsDp(deskWidthDp, deskHeightDp, win11)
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
            onAddToDesktop = { onAddToDesktop(ref) },
            win11 = win11
        )
    }
    // Windows 11 Start is never empty: until the user picks favourites, show the usual pinned set.
    val pinnedShown = if (win11 && favoriteApps.isEmpty()) listOf(
        InternalAppType.FILE_MANAGER, InternalAppType.WEB_BROWSER, InternalAppType.NOTES, InternalAppType.TEXT_EDITOR,
        InternalAppType.CALCULATOR, InternalAppType.CALENDAR, InternalAppType.TASKS, InternalAppType.DOCUMENT_VIEWER,
        InternalAppType.SETTINGS
    ).map { AppRef.Tool(it) } else favoriteApps

    com.folddesk.os.ui.theme.DarkChromeIf(win11 && com.folddesk.os.ui.theme.LocalShellStyle.current == "windows11") {
Surface(
        tonalElevation = 0.dp,
        shadowElevation = 16.dp,
        // Fully opaque: a translucent panel let the window text underneath show through.
        color = if (win11 && com.folddesk.os.ui.theme.LocalShellStyle.current == "windows11") androidx.compose.ui.graphics.Color(0xFF202530)
            else MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = if (win11) 0.35f else 0.6f)),
        shape = RoundedCornerShape(if (win11) 10.dp else 12.dp),
        modifier = modifier
            .imePadding()
            .padding(10.dp)
            .width(menuW.dp)
            .height(menuMaxH.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(start = if (win11) 20.dp else 10.dp, end = if (win11) 20.dp else 10.dp, top = if (win11) 18.dp else 12.dp, bottom = 4.dp)) {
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
                            .border(1.dp, if (win11) MaterialTheme.colorScheme.outline.copy(alpha = 0.45f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), RoundedCornerShape(19.dp))
                            .padding(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    if (win11) "Search for apps, settings, and documents" else "Search apps, notes, files",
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
                        columns = if (win11) GridCells.Adaptive(minSize = 80.dp) else GridCells.Adaptive(minSize = 76.dp),
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(if (win11) "Pinned" else "Favourites") {
                                if (win11) Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                        .clickable { showAllApps = true }
                                        .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                                ) {
                                    Text("All apps", style = MaterialTheme.typography.labelMedium)
                                    Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                } else TextButton(onClick = { showAllApps = true }) {
                                    Text("All apps")
                                    Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        if (pinnedShown.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    "Nothing here yet. Open All apps, long-press an app and choose Add to favourites.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        }
                        items(pinnedShown, key = { "fav_${it.key}" }) { ref -> Tile(ref, labelOf(ref)) }

                        // Each document once (several windows of the same file used to list it four times).
                        val recentDocs = documents.distinctBy { it.title }.take(if (win11) 6 else 4)
                        val recentTools = recentApps.take(4)
                        if (recentDocs.isNotEmpty() || recentTools.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(if (win11) 14.dp else 0.dp)) }
                            item(span = { GridItemSpan(maxLineSpan) }) { SectionHeader("Recommended") {} }
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                val rows = recentTools.map { t ->
                                    Triple(iconProvider(t), t.defaultTitle, "Recently used tool") to { onOpenTool(t) }
                                } + recentDocs.map { d ->
                                    Triple(Icons.Default.Description, d.title, "Recent document") to { onOpenDocument(d) }
                                }
                                Column {
                                    rows.chunked(if (win11 && menuW >= 400f) 2 else 1).forEach { pair ->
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
                                                    Icon(info.first, contentDescription = null, modifier = Modifier.size(if (win11) 26.dp else 20.dp),
                                                        tint = if (win11) win11TintFor(info.second.uppercase()) else MaterialTheme.colorScheme.primary)
                                                    Spacer(Modifier.width(10.dp))
                                                    Column {
                                                        Text(info.second, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(info.third, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                            if (pair.size == 1 && win11 && menuW >= 400f) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(Modifier.padding(top = 4.dp))
            // Footer like Windows: account on the left, power button on the right.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = if (win11) 6.dp else 2.dp)) {
                if (win11) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(30.dp).background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape)
                    ) { Text("FD", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    if (win11) Text("Galaxy Z Fold user", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    Text(
                        "FoldDesk ${com.folddesk.os.BuildConfig.VERSION_NAME.substringBefore('-')} • ${com.folddesk.os.BuildConfig.BUILD_LABEL}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onReportBug, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.BugReport, contentDescription = "Report a bug", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onOpenTool(InternalAppType.SETTINGS) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings", modifier = Modifier.size(18.dp))
                }
                if (win11) Box {
                    IconButton(onClick = { powerMenu = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.PowerSettingsNew, contentDescription = "Power", modifier = Modifier.size(18.dp))
                    }
                    androidx.compose.material3.DropdownMenu(expanded = powerMenu, onDismissRequest = { powerMenu = false }) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("Lock (turn screen off)") },
                            onClick = {
                                powerMenu = false
                                // Android lets apps lock only with device-admin rights, so go to the phone's home screen instead.
                                runCatching {
                                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_MAIN)
                                        .addCategory(android.content.Intent.CATEGORY_HOME).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        )
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("Restart FoldDesk") },
                            onClick = { powerMenu = false; (context as? android.app.Activity)?.recreate() },
                            leadingIcon = { Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        )
                    }
                }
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
                columns = GridCells.Adaptive(minSize = 76.dp),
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
    onAddToDesktop: () -> Unit,
    win11: Boolean = false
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
        // Windows 11: colourful icons straight on the panel (no tile box), like the PC's Start.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .then(if (win11) Modifier else Modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(10.dp)))
        ) {
            if (win11 && ref is AppRef.Tool && ref.type == InternalAppType.FILE_MANAGER) com.folddesk.os.ui.theme.Win11FolderIcon(36.dp)
            else AppRefIcon(ref, installedApps, if (win11) 32.dp else 28.dp,
                tint = if (ref is AppRef.Tool) (if (win11) win11TintFor(ref.key) else MaterialTheme.colorScheme.primary) else null)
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
