package com.folddesk.os.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.folddesk.os.androidintegration.DriveRemoval

/** The "Prepare to remove" sheet as a dialog over the desktop. */
@Composable
fun PrepareToRemoveDialog(
    sheet: FoldDeskViewModel.RemovalSheet,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onManual: () -> Unit = {},
    onOpenShizuku: () -> Unit = {},
    onSetupDirect: () -> Unit = {}
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PrepareToRemoveCard(sheet, onConfirm, onDismiss, Modifier.padding(16.dp), onManual, onOpenShizuku, onSetupDirect)
    }
}

/**
 * Content of the sheet (separate from the dialog so it can be screenshot-tested).
 * Confirm phase: drive, live status, what FoldDesk will do. Eject (FoldFiles' way) unmounts the drive through
 * Shizuku when it runs; "Open Android storage settings" is the manual route, also used automatically when
 * Shizuku can't help. Ejecting phase: a progress line. Waiting phase: the result, or what to do on Android's
 * page, and a live "safe to unplug" when Android reports it.
 */
@Composable
fun PrepareToRemoveCard(
    sheet: FoldDeskViewModel.RemovalSheet,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onManual: () -> Unit = {},
    onOpenShizuku: () -> Unit = {},
    onSetupDirect: () -> Unit = {}
) {
    val waiting = sheet.phase == FoldDeskViewModel.RemovalSheet.Phase.WAITING_FOR_ANDROID
    val ejecting = sheet.phase == FoldDeskViewModel.RemovalSheet.Phase.EJECTING
    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 6.dp,
        shadowElevation = 16.dp,
        modifier = modifier.widthIn(min = 280.dp, max = 460.dp)
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Usb, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Prepare to remove",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(sheet.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            StatusChip(sheet.status)

            if (ejecting) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(sheet.message ?: "Ejecting…", style = MaterialTheme.typography.bodyMedium)
                }
                Note(Icons.Default.Info, "If Shizuku asks, allow FoldDesk. Don't unplug the drive yet.")
            } else if (!waiting) {
                Note(Icons.Default.Warning, "Finish copying, moving and saving files on this drive in FoldDesk first.")
                if (sheet.windowsInUse.isNotEmpty()) {
                    Note(
                        Icons.Default.Warning,
                        "Save and close these first: " + sheet.windowsInUse.joinToString(", ") + ".",
                        emphasis = true
                    )
                }
                Note(Icons.Default.Info, "FoldDesk will close its File Explorer windows on this drive and stop using it.")
                Note(
                    Icons.Default.Info,
                    "Eject: FoldDesk unmounts the drive itself when Shizuku is running or \"Eject without Shizuku\" is set up " +
                        "(on Wi-Fi). Otherwise it opens Android's storage page, where you tap Unmount, then unplug the drive when Android says it's safe."
                )
                if (sheet.offerDirectSetup) {
                    TextButton(onClick = onSetupDirect) { Text("Set up eject without Shizuku") }
                }
            } else {
                sheet.message?.let { Note(Icons.Default.Info, it) }
                if (sheet.status.safeToUnplug) {
                    Note(Icons.Default.CheckCircle, "${sheet.label}: ${sheet.status.label.lowercase()}. You can unplug it now.", emphasis = true)
                } else {
                    Note(Icons.Default.Info, "This updates by itself when you come back after tapping Unmount.")
                }
                if (sheet.offerDirectSetup && !sheet.status.safeToUnplug) {
                    TextButton(onClick = onSetupDirect) { Text("Set up eject without Shizuku") }
                }
                if (sheet.offerShizuku && !sheet.status.safeToUnplug) {
                    TextButton(onClick = onOpenShizuku) { Text("Open Shizuku") }
                }
            }

            if (!waiting && !ejecting) {
                // Manual fallback, as before: Android's own page with the Unmount button.
                TextButton(onClick = onManual, enabled = sheet.status.usable) { Text("Open Android storage settings") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (ejecting) {
                    // Nothing to tap while Shizuku works (it gives up by itself after a short wait).
                } else if (!waiting) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onConfirm, enabled = sheet.status.usable) { Text("Eject") }
                } else {
                    if (!sheet.status.safeToUnplug) TextButton(onClick = onManual) { Text("Open settings again") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onDismiss) { Text("Done") }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(status: DriveRemoval.Status) {
    val color = when {
        status.safeToUnplug -> MaterialTheme.colorScheme.primaryContainer
        status.usable -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    Surface(
        color = color,
        shape = RoundedCornerShape(50),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Text(
            "Status: ${status.label}",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun Note(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, emphasis: Boolean = false) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            icon, contentDescription = null,
            tint = if (emphasis) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp).padding(top = 1.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasis) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
