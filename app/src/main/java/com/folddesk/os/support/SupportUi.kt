package com.folddesk.os.support

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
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
                Text(
                    "Also attached: FoldDesk's version, your phone, the fold state, open windows and recent errors. " +
                        "Choose Claude in the Share menu.",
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
                        val ok = BugReporter.share(context, report(), if (includeScreenshot) draft.screenshot else null)
                        busy = false
                        if (ok) onDismiss()
                        else android.widget.Toast.makeText(context, "No app can receive the report. Use Copy text instead.", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("Send…")
            }
        },
        dismissButton = {
            Row {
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
        is UpdateState.Error -> s.release
        else -> null
    } ?: return
    if (release.build == dismissed) return

    Surface(
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.padding(12.dp).widthIn(max = 420.dp)
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("FoldDesk ${release.label} is ready", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    val sub = when (val s = state) {
                        is UpdateState.Downloading -> "Downloading… ${(s.progress * 100).toInt()}%"
                        is UpdateState.ReadyToInstall -> "Downloaded. Tap Install and confirm."
                        is UpdateState.Error -> s.message
                        else -> releaseSummary(release)
                    }
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            val s = state
            if (s is UpdateState.Downloading) {
                LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { AppUpdater.dismissedBuild.value = release.build }) { Text("Later") }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = { AppUpdater.downloadAndInstall(context, release) }) {
                        Text(if (s is UpdateState.ReadyToInstall) "Install" else if (s is UpdateState.Error) "Try again" else "Update")
                    }
                }
            }
        }
    }
}

private fun releaseSummary(release: ReleaseInfo): String {
    val firstNote = release.notes.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("Built automatically") }
    return firstNote ?: "You have ${com.folddesk.os.BuildConfig.VERSION_NAME.substringBefore('-')} (build ${AppUpdater.installedBuild()})."
}

/** "Updates & bug reports" section for the Settings window. */
@Composable
fun UpdatesSettingsSection(onReportBug: () -> Unit) {
    val context = LocalContext.current
    val state by AppUpdater.state.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Updates & bug reports", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Installed: FoldDesk ${com.folddesk.os.BuildConfig.VERSION_NAME.substringBefore('-')} (build ${AppUpdater.installedBuild()})",
            style = MaterialTheme.typography.bodyMedium
        )
        val status: String? = when (val s = state) {
            UpdateState.Idle -> null
            UpdateState.Checking -> "Checking GitHub…"
            is UpdateState.UpToDate -> "You have the newest version." + (s.latest?.let { " (Latest on GitHub: ${it.label})" } ?: "")
            is UpdateState.Available -> "New version available: ${s.release.label}"
            is UpdateState.Downloading -> "Downloading ${s.release.label}… ${(s.progress * 100).toInt()}%"
            is UpdateState.ReadyToInstall -> "${s.release.label} is downloaded. Tap Install and confirm on the next screen."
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
            if (release != null) {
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
