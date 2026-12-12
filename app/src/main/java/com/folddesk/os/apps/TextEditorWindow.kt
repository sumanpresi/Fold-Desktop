package com.folddesk.os.apps

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.folddesk.os.androidintegration.AndroidIntegrationManager
import com.folddesk.os.files.SafFileRepository
import com.folddesk.os.storage.EditorDocumentDao
import com.folddesk.os.storage.EditorDocumentEntity
import com.folddesk.os.viewer.MarkdownPreviewView
import com.folddesk.os.windowmanager.WindowPayload
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun TextEditorWindow(
    windowId: String,
    payload: WindowPayload,
    dao: EditorDocumentDao,
    saveCoordinator: EditorSaveCoordinator,
    fileRepository: SafFileRepository,
    integrationManager: AndroidIntegrationManager,
    saveSignal: SharedFlow<String>,
    onPersistAtomically: suspend (EditorDocumentEntity, Long?, Long) -> DocumentSaveResult,
    onLaunchBackgroundFlush: (EditorDocumentEntity, Long?, Long) -> Unit,
    onPayloadChange: ((WindowPayload) -> WindowPayload) -> Unit,
    onExportDocument: (String, String) -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val savedDocs by dao.observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val dirtyTracker = remember(windowId) { EditorDirtyTracker() }
    var activeDocId by remember { mutableStateOf(payload.activeEditorDocId) }
    var titleDraft by remember { mutableStateOf("") }
    var bodyDraft by remember { mutableStateOf("") }
    var saveStatus by remember { mutableStateOf(EditorSaveStatus(SaveStatusKind.SAVED, "Saved")) }
    var previewMarkdown by remember { mutableStateOf(payload.previewMarkdown) }
    var fontSizeSp by remember { mutableIntStateOf(payload.editorFontSizeSp.coerceIn(12, 22)) }
    var distractionFree by remember { mutableStateOf(payload.distractionFree) }
    var showSidebar by remember { mutableStateOf(false) }

    var safConflictDiskContent by remember { mutableStateOf<String?>(null) }
    var linkedWriteConflict by remember { mutableStateOf(false) }
    var conflictRemoteDoc by remember { mutableStateOf<EditorDocumentEntity?>(null) }
    var loadedFileTruncated by remember { mutableStateOf(false) }

    fun buildDraftEntity(markDiskSynced: Boolean = false): EditorDocumentEntity? {
        val id = activeDocId ?: return null
        val existing = savedDocs.find { it.id == id }
        return EditorDocumentEntity(
            id = id,
            title = titleDraft.ifBlank { "Untitled.md" },
            content = bodyDraft,
            isMarkdown = true,
            linkedUri = existing?.linkedUri,
            hasUnsavedChanges = if (markDiskSynced) false else (existing?.linkedUri != null || dirtyTracker.isDirty),
            lastSyncedDiskHash = if (markDiskSynced) bodyDraft.hashCode() else (existing?.lastSyncedDiskHash ?: 0),
            revision = dirtyTracker.baseRevision,
            updatedAt = System.currentTimeMillis()
        )
    }

    /**
     * B03 & B04 Fix: Never clears dirty state prematurely!
     * Captures editGeneration before async DB write, awaits confirmed result, and keeps dirty=true
     * if write failed OR if user continued typing while write was in-flight.
     */
    suspend fun commitSaveSuspend(forceBaseRevision: Long? = null): DocumentSaveResult? {
        if (!dirtyTracker.isDirty && forceBaseRevision == null) return null
        val draft = buildDraftEntity() ?: return null
        val gen = dirtyTracker.beginSave()
        saveStatus = EditorSaveStatus(SaveStatusKind.SAVING, "Saving...")
        val expectedRev = forceBaseRevision ?: dirtyTracker.baseRevision
        val result = onPersistAtomically(draft, expectedRev, gen)
        saveStatus = dirtyTracker.onSaveResult(result)
        when (result) {
            is DocumentSaveResult.Conflict -> {
                conflictRemoteDoc = result.latestRemote
                onStatusMessage("Save conflict detected on '${draft.title}' (Rev ${result.latestRemote.revision}).")
            }
            is DocumentSaveResult.Failure -> {
                onStatusMessage("Save failed: ${result.reason}. Your unsaved edits remain safely in memory.")
            }
            is DocumentSaveResult.Saved -> {
                conflictRemoteDoc = null
            }
        }
        return result
    }

    fun triggerNonCancellableBackgroundFlush() {
        if (!dirtyTracker.isDirty) return
        val draft = buildDraftEntity() ?: return
        val gen = dirtyTracker.editGeneration
        onLaunchBackgroundFlush(draft, dirtyTracker.baseRevision, gen)
    }

    val latestBgFlush by rememberUpdatedState(::triggerNonCancellableBackgroundFlush)

    /**
     * After the text was written to the real file on disk, record that the database copy matches the disk.
     * Without this, every linked file stayed flagged "unsaved", so reopening it always showed the
     * "Local draft differs from disk" warning even when nothing had changed.
     */
    suspend fun markLinkedFileSynced() {
        val draft = buildDraftEntity(markDiskSynced = true) ?: return
        val gen = dirtyTracker.beginSave()
        val result = onPersistAtomically(draft, dirtyTracker.baseRevision, gen)
        saveStatus = dirtyTracker.onSaveResult(result)
    }

    /** Writes the current text to the linked SAF file (if any). Returns null when the document has no linked file. */
    suspend fun writeLinkedFile(force: Boolean = false): Boolean? {
        val doc = savedDocs.find { it.id == activeDocId }
        val linked = doc?.linkedUri ?: return null
        if (loadedFileTruncated) return false
        if (!force && doc.lastSyncedDiskHash != 0) {
            // Never silently overwrite a newer version: if another app changed the file since FoldDesk last
            // read or wrote it, stop and let the user choose (Keep my version / Reload disk).
            val disk = runCatching { fileRepository.readTextFileBounded(Uri.parse(linked)) }.getOrNull()
            if (disk != null && !disk.truncated && disk.text.hashCode() != doc.lastSyncedDiskHash && disk.text != bodyDraft) {
                safConflictDiskContent = disk.text
                linkedWriteConflict = true
                return false
            }
        }
        linkedWriteConflict = false
        val ok = fileRepository.writeTextFile(Uri.parse(linked), bodyDraft)
        if (ok) markLinkedFileSynced()
        return ok
    }

    fun switchToDocument(doc: EditorDocumentEntity) {
        activeDocId = doc.id
        titleDraft = doc.title
        bodyDraft = doc.content
        dirtyTracker.resetLoaded(doc.revision)
        conflictRemoteDoc = null
        safConflictDiskContent = null
        saveStatus = EditorSaveStatus(SaveStatusKind.SAVED, "Saved (Rev ${doc.revision})")
        onPayloadChange { it.copy(activeEditorDocId = doc.id) }
    }

    DisposableEffect(lifecycleOwner, windowId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                latestBgFlush()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            latestBgFlush()
        }
    }

    // Ctrl+S shortcut
    LaunchedEffect(saveSignal, windowId) {
        saveSignal.collect { targetId ->
            if (targetId == windowId) {
                // commitSaveSuspend() returns null when auto-save already stored everything. That is still a
                // successful save; previously Ctrl+S then skipped writing the linked file on disk entirely.
                val res = commitSaveSuspend()
                if (res == null || res is DocumentSaveResult.Saved) {
                    when (writeLinkedFile()) {
                        true -> onStatusMessage("Saved '${titleDraft}' to file & database (Ctrl+S).")
                        false -> onStatusMessage(
                            if (linkedWriteConflict) "Saved in FoldDesk. The file was changed by another app: choose Keep my version or Reload disk."
                            else "Saved locally; writing to the file failed. Use Export."
                        )
                        null -> onStatusMessage("Saved '${titleDraft}' (Ctrl+S).")
                    }
                }
            }
        }
    }

    // Safe SAF open
    LaunchedEffect(payload.uri) {
        val uriStr = payload.uri
        if (!uriStr.isNullOrBlank()) {
            val readResult = runCatching { fileRepository.readTextFileBounded(Uri.parse(uriStr)) }.getOrNull()
            if (readResult != null) {
                loadedFileTruncated = readResult.truncated
                val docId = "saf_${uriStr.hashCode()}"
                val existing = dao.getById(docId)
                when (EditorConflictResolver.evaluateSafOpen(existing, readResult.text)) {
                    OpenSafAction.CREATE_FRESH_FROM_DISK -> {
                        val fresh = EditorDocumentEntity(
                            id = docId,
                            title = payload.fileName ?: "Opened Document.md",
                            content = readResult.text,
                            isMarkdown = true,
                            linkedUri = uriStr,
                            hasUnsavedChanges = false,
                            lastSyncedDiskHash = readResult.text.hashCode(),
                            revision = 1L
                        )
                        val r = saveCoordinator.saveDocumentAtomically(fresh, null, 0L)
                        if (r is DocumentSaveResult.Saved) {
                            activeDocId = r.entity.id
                            titleDraft = r.entity.title
                            bodyDraft = r.entity.content
                            dirtyTracker.resetLoaded(r.entity.revision)
                            saveStatus = EditorSaveStatus(SaveStatusKind.SAVED, "Saved (Rev ${r.entity.revision})")
                        }
                    }
                    OpenSafAction.LOAD_EXISTING_IN_SYNC -> {
                        val doc = existing!!
                        activeDocId = doc.id
                        titleDraft = doc.title
                        bodyDraft = doc.content
                        dirtyTracker.resetLoaded(doc.revision)
                        saveStatus = EditorSaveStatus(SaveStatusKind.SAVED, "Saved (Rev ${doc.revision})")
                    }
                    OpenSafAction.PROMPT_DRAFT_CONFLICT -> {
                        val doc = existing!!
                        activeDocId = doc.id
                        titleDraft = doc.title
                        bodyDraft = doc.content
                        dirtyTracker.resetLoaded(doc.revision)
                        safConflictDiskContent = readResult.text
                        saveStatus = EditorSaveStatus(SaveStatusKind.CONFLICT, "Draft differs from disk")
                        onStatusMessage("Preserved your unsaved local draft for '${doc.title}'.")
                    }
                }
                onPayloadChange { it.copy(activeEditorDocId = activeDocId) }
            }
        }
    }

    // Seed or restore active document
    LaunchedEffect(savedDocs.isEmpty()) {
        if (!payload.uri.isNullOrBlank()) return@LaunchedEffect
        if (savedDocs.isEmpty()) {
            // savedDocs starts empty before the database answers: only add the sample if the database is really empty.
            if (dao.observeAll().first().isNotEmpty()) return@LaunchedEffect
            val defaultDoc = EditorDocumentEntity(
                id = UUID.randomUUID().toString(),
                title = "Welcome.md",
                content = "# FoldDesk OS v1.2 Editor\n\nWrite plain text or **Markdown** here. Saves use atomic optimistic locking so concurrent windows never silently overwrite each other.",
                isMarkdown = true,
                revision = 1L
            )
            val r = saveCoordinator.saveDocumentAtomically(defaultDoc, null, 0L)
            if (r is DocumentSaveResult.Saved) {
                activeDocId = r.entity.id
                titleDraft = r.entity.title
                bodyDraft = r.entity.content
                dirtyTracker.resetLoaded(r.entity.revision)
                saveStatus = EditorSaveStatus(SaveStatusKind.SAVED, "Saved (Rev ${r.entity.revision})")
                onPayloadChange { it.copy(activeEditorDocId = r.entity.id) }
            }
        } else if (activeDocId == null || (titleDraft.isEmpty() && bodyDraft.isEmpty())) {
            val target = savedDocs.find { it.id == activeDocId } ?: savedDocs.first()
            activeDocId = target.id
            titleDraft = target.title
            bodyDraft = target.content
            dirtyTracker.resetLoaded(target.revision)
            saveStatus = EditorSaveStatus(SaveStatusKind.SAVED, "Saved (Rev ${target.revision})")
            onPayloadChange { it.copy(activeEditorDocId = target.id) }
        }
    }

    // Multi-window live sync
    LaunchedEffect(savedDocs, activeDocId) {
        val currentId = activeDocId ?: return@LaunchedEffect
        val remote = savedDocs.find { it.id == currentId } ?: return@LaunchedEffect
        when (
            EditorConflictResolver.evaluateExternalRevision(
                localRevision = dirtyTracker.baseRevision,
                incomingRevision = remote.revision,
                localBufferDirty = dirtyTracker.isDirty,
                localContent = bodyDraft,
                incomingContent = remote.content
            )
        ) {
            MultiWindowSyncAction.NO_CHANGE -> Unit
            MultiWindowSyncAction.AUTO_PULL_LATEST -> {
                titleDraft = remote.title
                bodyDraft = remote.content
                dirtyTracker.resetLoaded(remote.revision)
                conflictRemoteDoc = null
                saveStatus = EditorSaveStatus(SaveStatusKind.SAVED, "Synced (Rev ${remote.revision})")
            }
            MultiWindowSyncAction.PROMPT_CONCURRENT_CONFLICT -> {
                conflictRemoteDoc = remote
                saveStatus = EditorSaveStatus(SaveStatusKind.CONFLICT, "Updated in another window")
            }
        }
    }

    // Debounced auto-save watching editGeneration
    val currentGen = dirtyTracker.editGeneration
    LaunchedEffect(activeDocId, currentGen) {
        if (!dirtyTracker.isDirty || activeDocId == null || conflictRemoteDoc != null) return@LaunchedEffect
        delay(450)
        commitSaveSuspend()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        val isWide = maxWidth >= 560.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Banners
            if (loadedFileTruncated) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                ) {
                    Text(
                        text = "Large file truncated to 512 KB for memory safety. Direct overwrite disabled; use Export.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(6.dp)
                    )
                }
            }

            safConflictDiskContent?.let { diskText ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (linkedWriteConflict) "This file was changed outside FoldDesk." else "Local draft differs from disk.",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            val overwrite = linkedWriteConflict
                            safConflictDiskContent = null
                            linkedWriteConflict = false
                            if (overwrite) scope.launch {
                                if (writeLinkedFile(force = true) == true) onStatusMessage("Saved your version to the file.")
                            }
                        }) { Text(if (linkedWriteConflict) "Keep my version" else "Keep Draft") }
                        TextButton(onClick = {
                            bodyDraft = diskText
                            dirtyTracker.onUserEdit()
                            safConflictDiskContent = null
                            linkedWriteConflict = false
                            scope.launch {
                                commitSaveSuspend()
                                markLinkedFileSynced()
                            }
                        }) { Text("Reload Disk") }
                    }
                }
            }

            conflictRemoteDoc?.let { remote ->
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Conflict: edited elsewhere (Rev ${remote.revision}).", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            titleDraft = remote.title
                            bodyDraft = remote.content
                            dirtyTracker.resetLoaded(remote.revision)
                            conflictRemoteDoc = null
                            saveStatus = EditorSaveStatus(SaveStatusKind.SAVED, "Loaded Rev ${remote.revision}")
                        }) { Text("Load Latest") }
                        TextButton(onClick = {
                            scope.launch {
                                conflictRemoteDoc = null
                                commitSaveSuspend(forceBaseRevision = remote.revision)
                            }
                        }) { Text("Keep Mine") }
                        TextButton(onClick = {
                            scope.launch {
                                val res = saveCoordinator.createRecoveryCopy(titleDraft, bodyDraft, true)
                                if (res is DocumentSaveResult.Saved) {
                                    activeDocId = res.entity.id
                                    titleDraft = res.entity.title
                                    dirtyTracker.resetLoaded(res.entity.revision)
                                    conflictRemoteDoc = null
                                    saveStatus = EditorSaveStatus(SaveStatusKind.SAVED, "Recovery copy saved")
                                    onPayloadChange { it.copy(activeEditorDocId = res.entity.id) }
                                    onStatusMessage("Created recovery copy '${res.entity.title}'.")
                                }
                            }
                        }) { Text("Save Copy") }
                    }
                }
            }

            // Document Tabs (hidden in distraction-free mode)
            if (!distractionFree) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { showSidebar = !showSidebar }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Menu, contentDescription = "Toggle document sidebar")
                    }
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(savedDocs, key = { it.id }) { doc ->
                            FilterChip(
                                selected = doc.id == activeDocId,
                                onClick = {
                                    scope.launch {
                                        commitSaveSuspend()
                                        switchToDocument(savedDocs.find { it.id == doc.id } ?: doc)
                                    }
                                },
                                label = {
                                    val mark = if (doc.id == activeDocId && dirtyTracker.isDirty) " *" else ""
                                    Text("${doc.title}$mark", maxLines = 1)
                                },
                                trailingIcon = if (savedDocs.size > 1) {
                                    {
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    val wasActive = activeDocId == doc.id
                                                    dao.delete(doc)
                                                    // Move to another document. Previously the editor kept showing the
                                                    // deleted text with no document behind it, and anything typed
                                                    // afterwards was silently never saved.
                                                    if (wasActive) {
                                                        savedDocs.firstOrNull { it.id != doc.id }?.let { switchToDocument(it) }
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(18.dp)
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Close tab", modifier = Modifier.size(14.dp))
                                        }
                                    }
                                } else null
                            )
                        }
                    }
                    IconButton(onClick = {
                        scope.launch {
                            commitSaveSuspend()
                            val newDoc = EditorDocumentEntity(
                                id = UUID.randomUUID().toString(),
                                title = "Document ${savedDocs.size + 1}.md",
                                content = "",
                                revision = 1L
                            )
                            val r = saveCoordinator.saveDocumentAtomically(newDoc, null, 0L)
                            if (r is DocumentSaveResult.Saved) {
                                activeDocId = r.entity.id
                                titleDraft = r.entity.title
                                bodyDraft = ""
                                dirtyTracker.resetLoaded(r.entity.revision)
                                saveStatus = EditorSaveStatus(SaveStatusKind.SAVED, "New document")
                                onPayloadChange { it.copy(activeEditorDocId = r.entity.id) }
                            }
                        }
                    }) {
                        Icon(Icons.Default.Add, contentDescription = "New document")
                    }
                }
            }

            // Toolbar + Explicit Icon+Text Save Status Indicator (Accessibility: never color-only).
            // In narrow windows the file name gets its own row; squeezing it beside the buttons
            // used to wrap the label one letter per line.
            val titleField: @Composable (Modifier) -> Unit = { titleModifier ->
                if (!distractionFree) {
                    OutlinedTextField(
                        value = titleDraft,
                        onValueChange = {
                            titleDraft = it
                            dirtyTracker.onUserEdit()
                            saveStatus = EditorSaveStatus(SaveStatusKind.UNSAVED, "Unsaved")
                        },
                        singleLine = true,
                        label = { Text("File Name") },
                        modifier = titleModifier
                    )
                } else {
                    Text(
                        text = titleDraft.ifBlank { "Untitled.md" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = titleModifier,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

            }
            val toolbarButtons: @Composable () -> Unit = {
                // Font Size A- / A+
                TextButton(onClick = {
                    fontSizeSp = (fontSizeSp - 2).coerceAtLeast(12)
                    onPayloadChange { it.copy(editorFontSizeSp = fontSizeSp) }
                }) { Text("A-") }
                TextButton(onClick = {
                    fontSizeSp = (fontSizeSp + 2).coerceAtMost(22)
                    onPayloadChange { it.copy(editorFontSizeSp = fontSizeSp) }
                }) { Text("A+") }

                TextButton(onClick = {
                    previewMarkdown = !previewMarkdown
                    onPayloadChange { it.copy(previewMarkdown = previewMarkdown) }
                }) {
                    Text(if (previewMarkdown) "Edit" else "Preview")
                }

                IconButton(onClick = {
                    distractionFree = !distractionFree
                    onPayloadChange { it.copy(distractionFree = distractionFree) }
                }) {
                    Icon(
                        imageVector = if (distractionFree) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = if (distractionFree) "Exit distraction-free mode" else "Distraction-free writing mode"
                    )
                }

                IconButton(onClick = {
                    scope.launch {
                        val res = commitSaveSuspend()
                        if (res is DocumentSaveResult.Saved || res == null) {
                            when (writeLinkedFile()) {
                                true -> onStatusMessage("Saved to linked file.")
                                false -> if (linkedWriteConflict) {
                                    onStatusMessage("The file was changed by another app. Choose Keep my version or Reload disk.")
                                } else {
                                    onStatusMessage("Could not write to the original file. Choose where to save a copy.")
                                    onExportDocument(titleDraft.ifBlank { "note.md" }, bodyDraft)
                                }
                                null -> onExportDocument(titleDraft.ifBlank { "note.md" }, bodyDraft)
                            }
                        }
                    }
                }) {
                    Icon(Icons.Default.Save, contentDescription = "Save or export document")
                }

                IconButton(onClick = {
                    scope.launch {
                        commitSaveSuspend()
                        integrationManager.shareText(titleDraft.ifBlank { "FoldDesk Document" }, bodyDraft)
                    }
                }) {
                    Icon(Icons.Default.Share, contentDescription = "Share document")
                }
            }
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 560.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        titleField(Modifier.fillMaxWidth())
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) { toolbarButtons() }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(Modifier.weight(1f)) { titleField(Modifier.fillMaxWidth()) }
                        toolbarButtons()
                    }
                }
            }

            // Accessible Save Status Bar (Icon + Text label)
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val (statusIcon, statusTint) = when (saveStatus.kind) {
                    SaveStatusKind.SAVED -> Icons.Default.CheckCircle to MaterialTheme.colorScheme.primary
                    SaveStatusKind.SAVING -> Icons.Default.Sync to MaterialTheme.colorScheme.secondary
                    SaveStatusKind.UNSAVED -> Icons.Default.Edit to MaterialTheme.colorScheme.tertiary
                    SaveStatusKind.CONFLICT -> Icons.Default.Warning to MaterialTheme.colorScheme.error
                    SaveStatusKind.FAILED -> Icons.Default.Error to MaterialTheme.colorScheme.error
                }
                Icon(statusIcon, contentDescription = saveStatus.kind.name, tint = statusTint, modifier = Modifier.size(14.dp))
                Text(
                    text = "${saveStatus.kind.name}: ${saveStatus.detail}",
                    style = MaterialTheme.typography.labelSmall,
                    color = statusTint
                )
            }

            HorizontalDivider()
            Spacer(Modifier.height(6.dp))

            Row(modifier = Modifier.fillMaxSize()) {
                if ((showSidebar || isWide) && !distractionFree) {
                    LazyColumn(modifier = Modifier.width(150.dp).fillMaxHeight()) {
                        items(savedDocs, key = { "side_${it.id}" }) { doc ->
                            Text(
                                text = doc.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (doc.id == activeDocId) FontWeight.Bold else FontWeight.Normal,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        scope.launch {
                                            commitSaveSuspend()
                                            switchToDocument(savedDocs.find { it.id == doc.id } ?: doc)
                                        }
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp)
                            )
                            HorizontalDivider()
                        }
                    }
                    VerticalDivider(modifier = Modifier.padding(horizontal = 6.dp))
                }

                if (previewMarkdown) {
                    MarkdownPreviewView(bodyDraft, modifier = Modifier.weight(1f).fillMaxHeight())
                } else {
                    OutlinedTextField(
                        value = bodyDraft,
                        onValueChange = {
                            bodyDraft = it
                            dirtyTracker.onUserEdit()
                            saveStatus = EditorSaveStatus(SaveStatusKind.UNSAVED, "Unsaved edits")
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSizeSp.sp
                        ),
                        placeholder = { Text("Start writing... (optimistic-lock save, Ctrl+S to commit)") }
                    )
                }
            }
        }
    }
}
