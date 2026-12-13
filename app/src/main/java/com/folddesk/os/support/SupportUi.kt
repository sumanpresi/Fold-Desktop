package com.folddesk.os.support

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Report a bug": screenshot preview, an optional one-line description, then Android's Share menu. */
@Composable
fun BugReportDialog(draft: BugReportDraft, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var description by remember { mutableStateOf("") }
    var includeScreenshot by remember { mutableStateOf(draft.screenshot != null) }
    var busy by remember { mutableStateOf(false) }
    var photos by remember { mutableStateOf(listOf<android.net.Uri>()) }
    remember { BugReportChat.load(context) }
    val chatLink by BugReportChat.url.collectAsState()
    // Android's photo picker: no storage permission needed, and only the chosen photos are shared with FoldDesk.
    val pickPhotos = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(BugReporter.MAX_PHOTOS)
    ) { picked -> photos = (photos + picked).distinct().take(BugReporter.MAX_PHOTOS) }

    suspend fun report() = withContext(Dispatchers.IO) { BugReporter.buildReport(description, draft.screenState) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = { Icon(Icons.Default.BugReport, contentDescription = null) },
        title = { Text("Report a bug") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("What went wrong? (optional)") },
                    placeholder = { Text("e.g. the window jumped when I dragged it") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                val shot = draft.screenshot
                if (shot != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = includeScreenshot, onCheckedChange = { includeScreenshot = it })
                        Text("Include this screenshot", style = MaterialTheme.typography.bodyMedium)
                    }
                    val bmp = remember(shot) { shot.asImageBitmap() }
                    Image(
                        bitmap = bmp,
                        contentDescription = "Screenshot of FoldDesk",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                    )
                } else {
                    Text("The screenshot couldn't be taken, so only the details will be sent.", style = MaterialTheme.typography.bodySmall)
                }
                BugPhotosRow(
                    photos = photos,
                    enabled = !busy,
                    onAdd = {
                        pickPhotos.launch(androidx.activity.result.PickVisualMediaRequest(
                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onRemove = { u -> photos = photos - u }
                )
                Text(
                    "Also included: FoldDesk's version, your phone, the fold state, open windows and recent errors. " +
                        if (chatLink != null) {
                            "Send to my chat copies the report, saves the pictures to Pictures › FoldDesk bug reports and " +
                                "opens your Claude chat. There, paste the report and attach the pictures with +."
                        } else {
                            "Choose Claude in the Share menu. Tip: save your Claude chat in Settings › Updates & bug reports " +
                                "to send reports to the same chat every time."
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        val shot = if (includeScreenshot) draft.screenshot else null
                        val result = runCatching { BugReportChat.send(context, report(), shot, photos) }
                            .getOrElse { BugReportChat.Outcome(BugReportChat.Route.FAILED) }
                        busy = false
                        when (result.route) {
                            BugReportChat.Route.CHAT -> {
                                android.widget.Toast.makeText(context, BugReportChat.afterSendMessage(result.savedPictures, result.wantedPictures), android.widget.Toast.LENGTH_LONG).show()
                                onDismiss()
                            }
                            BugReportChat.Route.SHARE_MENU -> onDismiss()
                            BugReportChat.Route.FAILED -> android.widget.Toast.makeText(context, "No app can receive the report. Use Copy text instead.", android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text(if (chatLink != null) "Send to my chat" else "Send…")
            }
        },
        dismissButton = {
            Row {
                if (chatLink != null) TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        val ok = runCatching {
                            BugReporter.share(context, report(), if (includeScreenshot) draft.screenshot else null, photos)
                        }.getOrDefault(false)
                        busy = false
                        if (ok) onDismiss()
                        else android.widget.Toast.makeText(context, "No app can receive the report. Use Copy text instead.", android.widget.Toast.LENGTH_LONG).show()
                    }
                }) { Text("Share…") }
                TextButton(enabled = !busy, onClick = {
                    scope.launch {
                        BugReporter.copyToClipboard(context, report())
                        android.widget.Toast.makeText(context, "Report copied. Paste it into Claude.", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Copy text") }
                TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

/** Shown at start-up after FoldDesk closed because of a crash. */
@Composable
fun CrashReportDialog(crashReport: String, onSend: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.BugReport, contentDescription = null) },
        title = { Text("FoldDesk closed unexpectedly") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("FoldDesk saved what went wrong. Send the crash report so it can be fixed?")
                Text(
                    crashReport.lineSequence().firstOrNull { it.contains("Exception") || it.contains("Error") }?.trim()
                        ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        confirmButton = { Button(onClick = onSend) { Text("Send crash report…") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } }
    )
}

/** Opens the one-time reinstall guide (signing-key change) from the banner or Settings. */
object KeyChangeGuide {
    val open = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/** Small card on the desktop when a newer FoldDesk is on GitHub; shows download progress after "Update". */
@Composable
fun UpdateBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val state by AppUpdater.state.collectAsState()
    val dismissed by AppUpdater.dismissedBuild.collectAsState()
    val release = when (val s = state) {
        is UpdateState.Available -> s.release
        is UpdateState.Downloading -> s.release
        is UpdateState.ReadyToInstall -> s.release
        is UpdateState.KeyChanged -> s.release
        is UpdateState.Error -> s.release
        else -> null
    } ?: return
    if (release.build == dismissed) return
    val keyChanged = state is UpdateState.KeyChanged

    Surface(
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.padding(12.dp).widthIn(max = 440.dp)
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (keyChanged) "FoldDesk ${release.version} needs a one-time reinstall" else "FoldDesk ${release.label} is ready",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    val sub = when (val s = state) {
                        is UpdateState.Downloading -> "Downloading… ${(s.progress * 100).toInt()}%"
                        is UpdateState.ReadyToInstall -> "Downloaded. Tap Install and confirm."
                        is UpdateState.KeyChanged -> "It uses a new signing key, so Android can't update in place. About 3 minutes; your desktops come back from a backup."
                        is UpdateState.Error -> s.message
                        else -> releaseSummary(release)
                    }
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
            val s = state
            if (s is UpdateState.Downloading) {
                LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { AppUpdater.dismissedBuild.value = release.build }) { Text("Later") }
                    Spacer(Modifier.width(6.dp))
                    if (keyChanged) {
                        Button(onClick = { KeyChangeGuide.open.value = true }) { Text("Show me how") }
                    } else {
                        Button(onClick = { AppUpdater.downloadAndInstall(context, release) }) {
                            Text(if (s is UpdateState.ReadyToInstall) "Install" else if (s is UpdateState.Error) "Try again" else "Update")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Step-by-step guide for an update signed with a different key: back up, keep the new APK, uninstall, install,
 * restore. Each step has its own button and turns green when done.
 */
@Composable
fun KeyChangeDialog(onSaveBackup: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state by AppUpdater.state.collectAsState()
    val s = state as? UpdateState.KeyChanged
    if (s == null) {
        androidx.compose.runtime.LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val release = s.release
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var lastBackup by remember { mutableStateOf(com.folddesk.os.storage.SettingsBackup.lastExportMillis(context)) }
    // The backup is saved through the system file picker; refresh when FoldDesk comes back to the front.
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) lastBackup = com.folddesk.os.storage.SettingsBackup.lastExportMillis(context)
        }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }
    val backupFresh = lastBackup > System.currentTimeMillis() - 60 * 60 * 1000L
    var savedApk by remember { mutableStateOf<String?>(null) }
    var apkError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.SystemUpdate, contentDescription = null) },
        title = { Text("Update to FoldDesk ${release.version}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "This version is signed with FoldDesk's new private key. Android only updates an app in place when the key " +
                        "is the same, so this one time FoldDesk must be uninstalled and installed again. Your desktops, icons, " +
                        "notes, documents and settings come back from the backup.",
                    style = MaterialTheme.typography.bodyMedium
                )
                GuideStep(1, "Save a backup", if (backupFresh) "Backup saved ${relativeTime(lastBackup)}." else "Save it to Downloads or Google Drive.", done = backupFresh) {
                    OutlinedButton(onClick = onSaveBackup) { Text(if (backupFresh) "Save again" else "Save backup…") }
                }
                GuideStep(
                    2, "Keep the new version",
                    savedApk?.let { "Saved to Download/$it" } ?: apkError ?: "FoldDesk has downloaded it and checked it against the release's SHA-256.",
                    done = savedApk != null
                ) {
                    OutlinedButton(onClick = {
                        runCatching { AppUpdater.saveApkToDownloads(context, release, s.file) }
                            .onSuccess { savedApk = it; apkError = null }
                            .onFailure { apkError = "Couldn't save it (${it.message}). Use the download page instead." }
                    }) { Text("Save to Downloads") }
                    TextButton(onClick = {
                        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(release.pageUrl)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Text("Download page") }
                }
                GuideStep(3, "Uninstall FoldDesk", "Open App info → Uninstall. This erases FoldDesk's data, so do steps 1 and 2 first.", done = false) {
                    OutlinedButton(
                        enabled = backupFresh && savedApk != null,
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    ) { Text("Open App info") }
                }
                GuideStep(
                    4, "Install and restore",
                    "Open the APK from My Files → Download and tap Install. Then in FoldDesk: Settings → Backup & restore → Restore from file. " +
                        "Afterwards, add your folders and cloud accounts again.",
                    done = false
                ) {}
                Text(
                    "Only do this for FoldDesk releases from github.com/${AppUpdater.REPO}. If you didn't expect a new key, don't install it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun GuideStep(number: Int, title: String, detail: String, done: Boolean, actions: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        androidx.compose.foundation.layout.Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(26.dp)
                .androidxBackground(if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Text(
                if (done) "✓" else number.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = if (done) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { actions() }
        }
    }
}

private fun Modifier.androidxBackground(color: androidx.compose.ui.graphics.Color): Modifier =
    this.then(Modifier.background(color, androidx.compose.foundation.shape.CircleShape))

private fun relativeTime(millis: Long): String {
    val min = ((System.currentTimeMillis() - millis) / 60_000L).coerceAtLeast(0)
    return when {
        min < 1 -> "just now"
        min == 1L -> "1 minute ago"
        else -> "$min minutes ago"
    }
}

private fun releaseSummary(release: ReleaseInfo): String {
    val firstNote = release.notes.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("Built automatically") }
    return firstNote ?: "You have FoldDesk ${AppVersion.full}."
}

/** "Updates & bug reports" section for the Settings window. */
@Composable
fun UpdatesSettingsSection(onReportBug: () -> Unit) {
    val context = LocalContext.current
    val state by AppUpdater.state.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Updates & bug reports", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Installed: FoldDesk ${AppVersion.full}", style = MaterialTheme.typography.bodyMedium)
        val status: String? = when (val s = state) {
            UpdateState.Idle -> null
            UpdateState.Checking -> "Checking GitHub…"
            is UpdateState.UpToDate -> "You have the newest version." + (s.latest?.let { " (Latest on GitHub: ${it.label})" } ?: "")
            is UpdateState.Available -> "New version available: ${s.release.label}"
            is UpdateState.Downloading -> "Downloading ${s.release.label}… ${(s.progress * 100).toInt()}%"
            is UpdateState.ReadyToInstall -> "${s.release.label} is downloaded. Tap Install and confirm on the next screen."
            is UpdateState.KeyChanged -> "${s.release.label} uses a new signing key and needs a one-time reinstall."
            is UpdateState.Error -> s.message
        }
        if (status != null) Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val s = state
        if (s is UpdateState.Downloading) LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
        val release = when (s) {
            is UpdateState.Available -> s.release
            is UpdateState.ReadyToInstall -> s.release
            is UpdateState.Error -> s.release
            else -> null
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s is UpdateState.KeyChanged) {
                Button(onClick = { KeyChangeGuide.open.value = true }) { Text("Show me how") }
            } else if (release != null) {
                Button(onClick = { AppUpdater.downloadAndInstall(context, release) }) {
                    Text(if (s is UpdateState.ReadyToInstall) "Install" else "Download & install")
                }
            }
            OutlinedButton(
                enabled = s !is UpdateState.Checking && s !is UpdateState.Downloading,
                onClick = { AppUpdater.check(context) }
            ) { Text("Check for updates") }
        }
        if (!AppUpdater.canInstall(context)) {
            Text(
                "The first time, Android will ask you to allow FoldDesk to install apps. Turn it on once, then come back.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        BugReportChatSetting()
        OutlinedButton(onClick = onReportBug) {
            Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Report a bug")
        }
        Text(
            "Tip: Report bug is also in Start (bug icon) and in the desktop's long-press menu.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}


/** Settings: the Claude chat bug reports go to. Empty = Android's Share menu, as before. */
@Composable
private fun BugReportChatSetting() {
    val context = LocalContext.current
    remember { BugReportChat.load(context) }
    val saved by BugReportChat.url.collectAsState()
    var text by remember(saved) { mutableStateOf(saved.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Bug report chat", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            if (saved != null) "Reports go to this Claude chat. Clear it to use the Share menu again."
            else "Paste the link of your Claude chat to send every report to that same chat. " +
                "To get it, open the chat at claude.ai in your browser and copy the address (it starts with https://claude.ai/).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val shownError = error
        OutlinedTextField(
            value = text,
            onValueChange = { text = it; error = null },
            label = { Text("Claude chat link") },
            placeholder = { Text("https://claude.ai/…") },
            singleLine = true,
            isError = error != null,
            supportingText = if (shownError != null) { { Text(shownError) } } else null,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                imeAction = androidx.compose.ui.text.input.ImeAction.Done
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val changed = BugReportChat.normalize(text) != saved
            Button(enabled = text.isNotBlank() && changed, onClick = {
                if (BugReportChat.save(context, text)) {
                    error = null
                    android.widget.Toast.makeText(context, "Saved. Bug reports will go to this chat.", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    error = "That isn't a Claude chat link. It should start with https://claude.ai/"
                }
            }) { Text("Save") }
            val link = saved
            if (link != null) {
                OutlinedButton(onClick = {
                    if (!BugReportChat.openLink(context, link)) {
                        android.widget.Toast.makeText(context, "No app could open the link.", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Open") }
                TextButton(onClick = { BugReportChat.clear(context); text = ""; error = null }) { Text("Clear") }
            }
        }
    }
}

/** "Add photos" for a bug report: small previews of the chosen photos, each with a remove button. */
@Composable
fun BugPhotosRow(photos: List<android.net.Uri>, enabled: Boolean, onAdd: () -> Unit, onRemove: (android.net.Uri) -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.OutlinedButton(
                enabled = enabled && photos.size < BugReporter.MAX_PHOTOS,
                onClick = onAdd
            ) {
                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (photos.isEmpty()) "Add photos" else "Add more")
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (photos.isEmpty()) "Screenshots or photos from your gallery (up to ${BugReporter.MAX_PHOTOS})"
                else "${photos.size} photo${if (photos.size == 1) "" else "s"} added",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (photos.isNotEmpty()) Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            photos.forEachIndexed { i, u ->
                val thumb by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, u) {
                    value = withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.loadThumbnail(u, android.util.Size(160, 160), null).asImageBitmap() }.getOrNull()
                    }
                }
                androidx.compose.foundation.layout.Box(Modifier.size(64.dp)) {
                    val t = thumb
                    if (t != null) Image(t, contentDescription = "Photo ${i + 1}", contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)))
                    else androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxSize()) {}
                    androidx.compose.material3.IconButton(
                        onClick = { onRemove(u) },
                        enabled = enabled,
                        modifier = Modifier.align(Alignment.TopEnd).size(26.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Remove photo ${i + 1}",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(50)))
                    }
                }
            }
        }
    }
}
