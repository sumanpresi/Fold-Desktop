package com.folddesk.os.shell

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
        val width = (deskWidthDp - 20f).coerceIn(240f, 380f)
        val maxHeight = (deskHeightDp - 24f).coerceIn(220f, 480f)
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
    var matchedFiles by remember { mutableStateOf<List<SafFileItem>>(emptyList()) }

    LaunchedEffect(query) {
        matchedFiles = if (query.trim().length >= 2) onSearchAuthorizedFiles(query.trim()) else emptyList()
    }

    val (menuW, menuMaxH) = StartMenuPolicy.computeAdaptiveBoundsDp(deskWidthDp, deskHeightDp)
    val results = remember(query, installedApps, notes, documents, matchedFiles) {
        StartMenuPolicy.filterAll(query, installedApps, notes, documents, matchedFiles)
    }

    Surface(
        tonalElevation = 0.dp,
        shadowElevation = 16.dp,
        // Fully opaque: a translucent panel let the window text underneath show through.
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .imePadding()
            .padding(10.dp)
            .width(menuW.dp)
            .heightIn(max = menuMaxH.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "FoldDesk Start",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "v${com.folddesk.os.BuildConfig.VERSION_NAME.substringBefore('-')}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            // Compact search box (prototype: 32dp tall, 8dp radius, accent border).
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
                            .heightIn(min = 34.dp)
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    "Search tools, apps, notes, files...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    maxLines = 1
                                )
                            }
                            inner()
                        }
                    }
                }
            )
            Spacer(Modifier.height(8.dp))

            if (query.isBlank()) {
                if (favoriteApps.isNotEmpty()) {
                    // Favourites: built-in tools and Android apps. Android apps open in pop-up view.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Favourites", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Tap ☆ next to any app below to add it here • long-press to remove",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    favoriteApps.take(12).chunked(4).forEach { row ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            row.forEach { ref ->
                                var favMenu by remember { mutableStateOf(false) }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .combinedClickable(onClick = { onLaunchApp(ref) }, onLongClick = { favMenu = true })
                                        .padding(vertical = 6.dp)
                                ) {
                                    AppActionsMenu(
                                        expanded = favMenu,
                                        onDismiss = { favMenu = false },
                                        isFavorite = true,
                                        isPinned = pinnedApps.any { it.key == ref.key },
                                        onToggleFavorite = { onToggleFavorite(ref) },
                                        onTogglePin = { onTogglePin(ref) },
                                        onAddToDesktop = { onAddToDesktop(ref) }
                                    )
                                    AppRefIcon(ref, installedApps, 28.dp)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        favouriteLabel(ref, installedApps),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                if (recentApps.isNotEmpty()) {
                    Text("Recent Tools", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(recentApps) { app ->
                            AssistChip(
                                onClick = { onOpenTool(app) },
                                label = { Text(app.defaultTitle) },
                                leadingIcon = { Icon(iconProvider(app), contentDescription = null, modifier = Modifier.size(16.dp)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                if (documents.isNotEmpty()) {
                    Text("Recent Documents", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(documents.take(5), key = { it.id }) { doc ->
                            AssistChip(
                                onClick = { onOpenDocument(doc) },
                                label = { Text(doc.title, maxLines = 1) }
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                HorizontalDivider()
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (query.isBlank() && results.tools.isNotEmpty()) {
                    // Prototype-style two-column grid of every built-in tool.
                    item {
                        Text(
                            "All Built-in Tools (${results.tools.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                        )
                    }
                    items(results.tools.chunked(2)) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { tool ->
                                val toolRef = AppRef.Tool(tool)
                                val isFav = favoriteApps.any { it.key == toolRef.key }
                                var toolMenu by remember { mutableStateOf(false) }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = 3.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                        .combinedClickable(onClick = { onOpenTool(tool) }, onLongClick = { toolMenu = true })
                                        .heightIn(min = 34.dp)
                                        .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                                ) {
                                    Icon(iconProvider(tool), contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        tool.defaultTitle,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { onToggleFavorite(toolRef) }, modifier = Modifier.size(30.dp)) {
                                        Icon(
                                            imageVector = if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                                            contentDescription = if (isFav) "Remove ${tool.defaultTitle} from favourites" else "Add ${tool.defaultTitle} to favourites",
                                            tint = if (isFav) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    AppActionsMenu(
                                        expanded = toolMenu,
                                        onDismiss = { toolMenu = false },
                                        isFavorite = isFav,
                                        isPinned = pinnedApps.any { it.key == toolRef.key },
                                        onToggleFavorite = { onToggleFavorite(toolRef) },
                                        onTogglePin = { onTogglePin(toolRef) },
                                        onAddToDesktop = { onAddToDesktop(toolRef) }
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else if (results.tools.isNotEmpty()) {
                    item {
                        Text(
                            "Internal Applications",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                        )
                    }
                    items(results.tools) { tool ->
                        val ref = AppRef.Tool(tool)
                        AppResultRow(
                            ref = ref,
                            label = tool.defaultTitle,
                            installedApps = installedApps,
                            isFavorite = favoriteApps.any { it.key == ref.key },
                            onOpen = { onOpenTool(tool) },
                            onToggleFavorite = { onToggleFavorite(ref) },
                            onAddToDesktop = { onAddToDesktop(ref) },
                            isPinned = pinnedApps.any { it.key == ref.key },
                            onTogglePin = { onTogglePin(ref) }
                        )
                    }
                }

                if (query.isNotBlank() && results.documents.isNotEmpty()) {
                    item {
                        Text(
                            "Documents",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                        )
                    }
                    items(results.documents, key = { "doc_${it.id}" }) { doc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenDocument(doc) }
                                .padding(vertical = 7.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (query.isNotBlank() && results.notes.isNotEmpty()) {
                    item {
                        Text(
                            "Notes",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                        )
                    }
                    items(results.notes, key = { "note_${it.id}" }) { note ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenNote(note) }
                                .padding(vertical = 7.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(note.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (query.isNotBlank() && results.files.isNotEmpty()) {
                    item {
                        Text(
                            "Authorised Local Files",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                        )
                    }
                    items(results.files, key = { "saf_${it.uri}" }) { f ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenFile(f.uri, f.name, f.mimeType) }
                                .padding(vertical = 7.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (query.isBlank() && installedApps.isNotEmpty()) {
                    item {
                        Text(
                            "All Apps (${installedApps.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                        )
                    }
                    items(installedApps, key = { "all_${it.packageName}" }) { app ->
                        val ref = AppRef.Android(app.packageName)
                        AppResultRow(
                            ref = ref,
                            label = app.label,
                            installedApps = installedApps,
                            isFavorite = favoriteApps.any { it.key == ref.key },
                            onOpen = { onLaunchApp(ref) },
                            onToggleFavorite = { onToggleFavorite(ref) },
                            onAddToDesktop = { onAddToDesktop(ref) },
                            isPinned = pinnedApps.any { it.key == ref.key },
                            onTogglePin = { onTogglePin(ref) }
                        )
                    }
                }

                if (query.isNotBlank() && results.installedApps.isNotEmpty()) {
                    item {
                        Text(
                            "Installed Android Apps",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                        )
                    }
                    items(results.installedApps, key = { "apk_${it.packageName}" }) { app ->
                        val ref = AppRef.Android(app.packageName)
                        AppResultRow(
                            ref = ref,
                            label = app.label,
                            installedApps = installedApps,
                            isFavorite = favoriteApps.any { it.key == ref.key },
                            onOpen = { onLaunchApp(ref) },
                            onToggleFavorite = { onToggleFavorite(ref) },
                            onAddToDesktop = { onAddToDesktop(ref) },
                            isPinned = pinnedApps.any { it.key == ref.key },
                            onTogglePin = { onTogglePin(ref) }
                        )
                    }
                }
            }
        }
    }
}

private fun favouriteLabel(ref: AppRef, installedApps: List<InstalledAppInfo>): String = when (ref) {
    is AppRef.Tool -> ref.type.defaultTitle
    is AppRef.Android -> installedApps.find { it.packageName == ref.packageName }?.label ?: ref.packageName
}

/** Search result row: tap to open (Android apps as pop-ups); star = favourite; + = add to desktop. */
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onOpen)
            .padding(vertical = 2.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AppRefIcon(ref, installedApps, 22.dp)
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = if (isFavorite) "Remove $label from favourites" else "Add $label to favourites",
                tint = if (isFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(onClick = onTogglePin, modifier = Modifier.size(36.dp)) {
            Icon(
                if (isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                contentDescription = if (isPinned) "Unpin $label from taskbar" else "Pin $label to taskbar",
                tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
        }
        IconButton(onClick = onAddToDesktop, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.AddToHomeScreen, contentDescription = "Add $label to desktop", modifier = Modifier.size(18.dp))
        }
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
