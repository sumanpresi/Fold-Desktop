package com.folddesk.os.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folddesk.os.files.SafFileItem
import com.folddesk.os.launcher.AppRef
import com.folddesk.os.launcher.InstalledAppInfo
import com.folddesk.os.storage.EditorDocumentEntity
import com.folddesk.os.storage.NoteEntity
import com.folddesk.os.windowmanager.InternalAppType

/** Quick actions universal search can run (FoldDesk settings and shell commands). */
enum class SearchAction(val title: String, val subtitle: String, val keywords: String) {
    SETTINGS("Settings", "Open FoldDesk settings", "settings preferences options configure"),
    TASK_VIEW("Task View", "See open windows and desktops", "task view windows switch overview"),
    NEW_DESKTOP("New desktop", "Add another desktop", "new desktop workspace add create"),
    WALLPAPER("Change wallpaper", "Pick a wallpaper or photo", "wallpaper background photo picture"),
    DARK_MODE("Switch light / dark mode", "Change the colour mode", "dark light mode theme night colour color"),
    SIDE_BY_SIDE("Arrange side by side", "Put windows next to each other", "side by side split arrange tile layout"),
    GRID("Arrange in a grid", "Four windows in a 2 x 2 grid", "grid arrange tile layout four"),
    CASCADE("Cascade windows", "Stack windows diagonally", "cascade stack arrange layout overlap"),
    STYLE("Change style", "FoldDesk, Windows 11 or Windows 11 Light", "style theme windows 11 light look appearance"),
    BACKUP("Backup and restore", "Save or restore your settings", "backup restore save export import cloud")
}

sealed class SearchHit {
    abstract val title: String
    abstract val subtitle: String
    data class App(val ref: AppRef, override val title: String, override val subtitle: String) : SearchHit()
    data class Action(val action: SearchAction) : SearchHit() {
        override val title get() = action.title
        override val subtitle get() = action.subtitle
    }
    data class Desktop(val id: String, override val title: String) : SearchHit() {
        override val subtitle get() = "Desktop"
    }
    data class Note(val note: NoteEntity) : SearchHit() {
        override val title get() = note.title.ifBlank { "Untitled note" }
        override val subtitle get() = "Note"
    }
    data class Document(val doc: EditorDocumentEntity) : SearchHit() {
        override val title get() = doc.title
        override val subtitle get() = "Document"
    }
    data class File(val item: SafFileItem) : SearchHit() {
        override val title get() = item.name
        override val subtitle get() = if (item.isDirectory) "Folder" else "File"
    }
    data class Calculation(val expression: String, val result: String) : SearchHit() {
        override val title get() = "= $result"
        override val subtitle get() = "$expression  •  Enter copies the result"
    }
    data class Web(val query: String) : SearchHit() {
        override val title get() = "Search the web for \"$query\""
        override val subtitle get() = "Opens in your browser"
    }
}

/** Pure, JVM-testable ranking for universal search. */
object UniversalSearchEngine {
    /** 3 = starts with query, 2 = a word starts with it, 1 = contains it, 0 = no match. */
    fun score(text: String, q: String): Int {
        if (q.isEmpty()) return 0
        val t = text.lowercase()
        val query = q.lowercase()
        return when {
            t.startsWith(query) -> 3
            t.split(' ', '-', '_', '.', '/').any { it.startsWith(query) } -> 2
            t.contains(query) -> 1
            else -> 0
        }
    }

    fun search(
        query: String,
        installedApps: List<InstalledAppInfo>,
        desktops: List<Pair<String, String>>,
        notes: List<NoteEntity>,
        documents: List<EditorDocumentEntity>,
        files: List<SafFileItem>
    ): List<SearchHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val hits = mutableListOf<Pair<Int, SearchHit>>()
        Calculator.evaluate(q)?.let { hits += 100 to SearchHit.Calculation(q, it) }

        InternalAppType.entries.filter { it != InternalAppType.CUSTOM_WEB_APP }.forEach { t ->
            val s = score(t.defaultTitle, q)
            if (s > 0) hits += (40 + s * 10) to SearchHit.App(AppRef.Tool(t), t.defaultTitle, "FoldDesk app")
        }
        installedApps.forEach { a ->
            val s = maxOf(score(a.label, q), if (a.packageName.contains(q, true)) 1 else 0)
            if (s > 0) hits += (40 + s * 10) to SearchHit.App(AppRef.Android(a.packageName), a.label, "Android app")
        }
        SearchAction.entries.forEach { act ->
            val s = maxOf(score(act.title, q), if (score(act.keywords, q) > 0) 2 else 0)
            if (s > 0) hits += (30 + s * 10) to SearchHit.Action(act)
        }
        desktops.forEach { (id, name) ->
            val s = score(name, q)
            if (s > 0) hits += (25 + s * 10) to SearchHit.Desktop(id, name)
        }
        notes.forEach { n ->
            val s = maxOf(score(n.title, q), if (n.content.contains(q, true)) 1 else 0)
            if (s > 0) hits += (20 + s * 10) to SearchHit.Note(n)
        }
        documents.forEach { d ->
            val s = maxOf(score(d.title, q), if (d.content.contains(q, true)) 1 else 0)
            if (s > 0) hits += (20 + s * 10) to SearchHit.Document(d)
        }
        files.forEach { f ->
            val s = score(f.name, q)
            if (s > 0) hits += (15 + s * 10) to SearchHit.File(f)
        }
        val ranked = hits.sortedByDescending { it.first }.map { it.second }.distinct().take(24)
        return ranked + SearchHit.Web(q)
    }
}

/** Tiny calculator for "12*3+4"-style queries, like Spotlight. Returns null when the text isn't maths. */
object Calculator {
    fun evaluate(input: String): String? {
        val s = input.replace(" ", "").replace('×', '*').replace('÷', '/').replace(',', '.')
        if (s.isEmpty() || s.none { it in "+-*/" } || !s.all { it.isDigit() || it in "+-*/().%" }) return null
        if (!s.any { it.isDigit() }) return null
        return runCatching {
            val p = Parser(s)
            val v = p.expr()
            if (p.pos != s.length || v.isNaN() || v.isInfinite()) null
            else if (v == Math.rint(v) && kotlin.math.abs(v) < 1e15) v.toLong().toString()
            else "%.6f".format(v).trimEnd('0').trimEnd('.')
        }.getOrNull()
    }

    private class Parser(val s: String) {
        var pos = 0
        fun expr(): Double {
            var v = term()
            while (pos < s.length && (s[pos] == '+' || s[pos] == '-')) {
                val op = s[pos++]
                val r = term()
                v = if (op == '+') v + r else v - r
            }
            return v
        }
        fun term(): Double {
            var v = factor()
            while (pos < s.length && (s[pos] == '*' || s[pos] == '/' || s[pos] == '%')) {
                val op = s[pos++]
                val r = factor()
                v = when (op) { '*' -> v * r; '/' -> v / r; else -> v % r }
            }
            return v
        }
        fun factor(): Double {
            if (pos < s.length && s[pos] == '-') { pos++; return -factor() }
            if (pos < s.length && s[pos] == '(') {
                pos++
                val v = expr()
                require(pos < s.length && s[pos] == ')')
                pos++
                return v
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            require(pos > start)
            return s.substring(start, pos).toDouble()
        }
    }
}

/**
 * Spotlight-style universal search (Ctrl+Space, Alt+Space, or the search button in the top bar).
 * Type to find apps, settings, desktops, notes, documents and files; do quick maths; or search the web.
 * Arrow keys move the selection, Enter opens it, Esc closes.
 */
@Composable
fun UniversalSearchOverlay(
    installedApps: List<InstalledAppInfo>,
    desktops: List<Pair<String, String>>,
    notes: List<NoteEntity>,
    documents: List<EditorDocumentEntity>,
    onSearchFiles: suspend (String) -> List<SafFileItem>,
    onOpen: (SearchHit) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var files by remember { mutableStateOf<List<SafFileItem>>(emptyList()) }
    var selected by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(query) {
        selected = 0
        files = if (query.trim().length >= 2) runCatching { onSearchFiles(query.trim()) }.getOrDefault(emptyList()) else emptyList()
    }
    val hits = remember(query, installedApps, desktops, notes, documents, files) {
        UniversalSearchEngine.search(query, installedApps, desktops, notes, documents, files)
    }
    LaunchedEffect(selected) { if (hits.isNotEmpty()) listState.animateScrollToItem(selected.coerceIn(0, hits.lastIndex)) }

    fun openSelected() {
        hits.getOrNull(selected)?.let { onOpen(it); onDismiss() }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 6.dp,
            shadowElevation = 16.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .padding(top = 56.dp, start = 16.dp, end = 16.dp)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionDown -> { if (hits.isNotEmpty()) selected = (selected + 1) % hits.size; true }
                        Key.DirectionUp -> { if (hits.isNotEmpty()) selected = (selected - 1 + hits.size) % hits.size; true }
                        Key.Enter, Key.NumPadEnter -> { openSelected(); true }
                        Key.Escape -> { onDismiss(); true }
                        else -> false
                    }
                }
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                "Search apps, settings, notes, files… or type 12*8",
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { openSelected() }),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus)
                        )
                    }
                }
                if (hits.isNotEmpty()) {
                    HorizontalDivider()
                    LazyColumn(state = listState, modifier = Modifier.heightIn(max = 420.dp)) {
                        itemsIndexed(hits) { index, hit ->
                            SearchHitRow(
                                hit = hit,
                                installedApps = installedApps,
                                selected = index == selected,
                                onClick = { onOpen(hit); onDismiss() }
                            )
                        }
                    }
                } else if (query.isBlank()) {
                    Text(
                        "Tip: Ctrl+Space or Alt+Space opens this from anywhere. ↑ ↓ to choose, Enter to open, Esc to close.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchHitRow(hit: SearchHit, installedApps: List<InstalledAppInfo>, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            if (hit is SearchHit.App) {
                AppRefIcon(hit.ref, installedApps, 28.dp)
            } else {
                Icon(iconFor(hit), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                hit.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (hit is SearchHit.Calculation) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(hit.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Text("Enter ↵", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun iconFor(hit: SearchHit): ImageVector = when (hit) {
    is SearchHit.App -> Icons.Default.Search
    is SearchHit.Action -> Icons.Default.Tune
    is SearchHit.Desktop -> Icons.Default.DesktopWindows
    is SearchHit.Note -> Icons.Default.StickyNote2
    is SearchHit.Document -> Icons.Default.Description
    is SearchHit.File -> if (hit.item.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile
    is SearchHit.Calculation -> Icons.Default.Calculate
    is SearchHit.Web -> Icons.Default.Language
}

