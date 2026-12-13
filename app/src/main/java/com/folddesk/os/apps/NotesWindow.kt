package com.folddesk.os.apps

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.folddesk.os.storage.NoteDao
import com.folddesk.os.storage.NoteEntity
import com.folddesk.os.windowmanager.WindowPayload
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun NotesWindow(
    windowId: String,
    payload: WindowPayload,
    noteDao: NoteDao,
    saveSignal: SharedFlow<String>,
    onPersistNoteConfirmed: suspend (NoteEntity) -> Boolean,
    onPersistNoteBackground: (NoteEntity) -> Unit,
    onPayloadChange: ((WindowPayload) -> WindowPayload) -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val notes by noteDao.observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedId by remember { mutableStateOf(payload.selectedNoteId) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var currentRevision by remember { mutableLongStateOf(1L) }
    var editGen by remember { mutableLongStateOf(0L) }
    var savedGen by remember { mutableLongStateOf(0L) }
    var statusLabel by remember { mutableStateOf("Saved") }

    var showSidebar by remember { mutableStateOf(false) }
    var distractionFree by remember { mutableStateOf(payload.distractionFree) }
    var fontSizeSp by remember { mutableIntStateOf(payload.editorFontSizeSp.coerceIn(12, 22)) }

    val isDirty = editGen > savedGen

    suspend fun flushNoteConfirmed(): Boolean {
        val id = selectedId ?: return true
        if (!isDirty) return true
        val snapshotGen = editGen
        statusLabel = "Saving..."
        val entity = NoteEntity(
            id = id,
            title = title.ifBlank { "Untitled Note" },
            content = body,
            revision = currentRevision + 1L,
            updatedAt = System.currentTimeMillis()
        )
        val ok = onPersistNoteConfirmed(entity)
        return if (ok) {
            currentRevision = entity.revision
            savedGen = maxOf(savedGen, snapshotGen)
            statusLabel = if (editGen > savedGen) "Unsaved" else "Saved"
            true
        } else {
            statusLabel = "Save Failed (edits kept)"
            false
        }
    }

    fun triggerBgFlush() {
        val id = selectedId ?: return
        if (editGen <= savedGen) return
        onPersistNoteBackground(
            NoteEntity(
                id = id,
                title = title.ifBlank { "Untitled Note" },
                content = body,
                revision = currentRevision + 1L,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    val latestBg by rememberUpdatedState(::triggerBgFlush)

    DisposableEffect(lifecycleOwner, windowId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) latestBg()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            latestBg()
        }
    }

    LaunchedEffect(saveSignal, windowId) {
        saveSignal.collect { target ->
            if (target == windowId) {
                val ok = flushNoteConfirmed()
                if (ok) onStatusMessage("Saved note '${title.ifBlank { "Untitled Note" }}' (Ctrl+S).")
            }
        }
    }

    LaunchedEffect(notes.isEmpty()) {
        // notes starts empty before the database answers: read the database itself in that case. Only add the
        // sample if the database is really empty. (Before, a database that already had notes but hadn't reached
        // `notes` yet made `notes.first()` below crash the app.)
        val known = if (notes.isEmpty()) noteDao.observeAll().first() else notes
        if (known.isEmpty()) {
            val id = noteDao.upsert(
                NoteEntity(
                    title = "Quick Note",
                    content = "Welcome to FoldDesk OS Notes. Everything is stored locally on your device."
                )
            )
            selectedId = id
            title = "Quick Note"
            body = "Welcome to FoldDesk OS Notes. Everything is stored locally on your device."
            currentRevision = 1L
            editGen = 0L; savedGen = 0L; statusLabel = "Saved"
            onPayloadChange { it.copy(selectedNoteId = id) }
        } else {
            val target = known.find { it.id == selectedId } ?: known.first()
            if (selectedId == null || (title.isEmpty() && body.isEmpty())) {
                selectedId = target.id
                title = target.title
                body = target.content
                currentRevision = target.revision
                editGen = 0L; savedGen = 0L; statusLabel = "Saved"
                onPayloadChange { it.copy(selectedNoteId = target.id) }
            }
        }
    }

    LaunchedEffect(selectedId, editGen) {
        if (editGen <= savedGen || selectedId == null) return@LaunchedEffect
        delay(450)
        flushNoteConfirmed()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        val showPane = (showSidebar || maxWidth >= 500.dp) && !distractionFree

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!distractionFree) {
                    IconButton(onClick = { showSidebar = !showSidebar }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Menu, contentDescription = "Toggle notes sidebar")
                    }
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (statusLabel.startsWith("Save Failed")) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    fontSizeSp = (fontSizeSp - 2).coerceAtLeast(12)
                    onPayloadChange { it.copy(editorFontSizeSp = fontSizeSp) }
                }) { Text("A-") }
                TextButton(onClick = {
                    fontSizeSp = (fontSizeSp + 2).coerceAtMost(22)
                    onPayloadChange { it.copy(editorFontSizeSp = fontSizeSp) }
                }) { Text("A+") }
                IconButton(onClick = {
                    distractionFree = !distractionFree
                    onPayloadChange { it.copy(distractionFree = distractionFree) }
                }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = if (distractionFree) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = "Distraction-free mode"
                    )
                }
            }

            Row(modifier = Modifier.fillMaxSize()) {
                if (showPane) {
                    Column(modifier = Modifier.width(145.dp).fillMaxHeight()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Notes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            IconButton(onClick = {
                                scope.launch {
                                    flushNoteConfirmed()
                                    val newTitle = "Note ${notes.size + 1}"
                                    val id = noteDao.upsert(NoteEntity(title = newTitle, content = ""))
                                    selectedId = id
                                    title = newTitle
                                    body = ""
                                    currentRevision = 1L
                                    editGen = 0L; savedGen = 0L; statusLabel = "Saved"
                                    onPayloadChange { it.copy(selectedNoteId = id) }
                                }
                            }) {
                                Icon(Icons.Default.Add, contentDescription = "New note")
                            }
                        }
                        HorizontalDivider()
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(notes, key = { it.id }) { note ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            scope.launch {
                                                flushNoteConfirmed()
                                                selectedId = note.id
                                                title = note.title
                                                body = note.content
                                                currentRevision = note.revision
                                                editGen = 0L; savedGen = 0L; statusLabel = "Saved"
                                                onPayloadChange { it.copy(selectedNoteId = note.id) }
                                            }
                                        }
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = note.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (note.id == selectedId) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    if (notes.size > 1) {
                                        IconButton(onClick = {
                                            scope.launch {
                                                val wasSelected = selectedId == note.id
                                                noteDao.delete(note)
                                                // Open another note. Previously the deleted text stayed on screen with
                                                // no note behind it, so anything typed next was silently lost.
                                                if (wasSelected) {
                                                    notes.firstOrNull { it.id != note.id }?.let { next ->
                                                        selectedId = next.id
                                                        title = next.title
                                                        body = next.content
                                                        currentRevision = next.revision
                                                        editGen = 0L; savedGen = 0L; statusLabel = "Saved"
                                                        onPayloadChange { it.copy(selectedNoteId = next.id) }
                                                    }
                                                }
                                            }
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete note")
                                        }
                                    }
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                    VerticalDivider(modifier = Modifier.padding(horizontal = 6.dp))
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (!distractionFree) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = {
                                title = it
                                editGen++
                                statusLabel = "Unsaved"
                            },
                            label = { Text("Title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    OutlinedTextField(
                        value = body,
                        onValueChange = {
                            body = it
                            editGen++
                            statusLabel = "Unsaved"
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = fontSizeSp.sp),
                        placeholder = { Text("Write your note...") },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
