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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Eject
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** One-time set-up of "Eject without Shizuku" (FoldDesk pairs with Android's Wireless debugging). */
@Composable
fun DirectEjectSetupDialog(
    setup: FoldDeskViewModel.DirectEjectSetup,
    onOpenSettings: () -> Unit,
    onPair: (code: String, port: String) -> Unit,
    onForget: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = { if (!setup.busy) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        DirectEjectSetupCard(setup, onOpenSettings, onPair, onForget, onDismiss, Modifier.padding(16.dp))
    }
}

/** Content of the set-up window (separate from the dialog so it can be screenshot-tested). */
@Composable
fun DirectEjectSetupCard(
    setup: FoldDeskViewModel.DirectEjectSetup,
    onOpenSettings: () -> Unit,
    onPair: (code: String, port: String) -> Unit,
    onForget: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var code by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 6.dp,
        shadowElevation = 16.dp,
        modifier = modifier.widthIn(min = 280.dp, max = 480.dp)
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Eject, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(12.dp))
                Text("Eject without Shizuku", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            }
            if (!setup.paired) {
                Text(
                    "Android lets only the system or ADB unmount drives. FoldDesk can use ADB itself after a one-time pairing, " +
                        "the same way Shizuku starts. Afterwards Eject works without Shizuku, also after a restart.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Step("1", "Connect the phone to Wi-Fi (Wireless debugging works only on Wi-Fi).")
                Step("2", "If Developer options are hidden: Settings › About phone › Software information › tap Build number 7 times.")
                Step("3", "Tap Open Wireless debugging. Turn Wireless debugging on, then tap \"Pair device with pairing code\".")
                Step("4", "Keep that code showing, type it here and tap Pair.")
                OutlinedButton(onClick = onOpenSettings, enabled = !setup.busy) { Text("Open Wireless debugging") }
                OutlinedTextField(
                    value = code,
                    onValueChange = { v -> code = v.filter { it.isDigit() }.take(6) },
                    label = { Text("6-digit pairing code") },
                    singleLine = true,
                    enabled = !setup.busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { v -> port = v.filter { it.isDigit() }.take(5) },
                    label = { Text("Port (optional, found automatically)") },
                    singleLine = true,
                    enabled = !setup.busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    if (setup.canSwitch) "Set up. FoldDesk ejects drives itself when you're on Wi-Fi, switching Wireless debugging on only for the eject."
                    else "Paired. Keep Wireless debugging on when you eject (Android didn't let FoldDesk switch it on by itself).",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            setup.status?.let { msg ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    if (setup.busy) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (setup.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (setup.paired) {
                    TextButton(onClick = onForget, enabled = !setup.busy) { Text("Forget pairing") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onDismiss) { Text("Done") }
                } else {
                    TextButton(onClick = onDismiss, enabled = !setup.busy) { Text("Close") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onPair(code, port) }, enabled = !setup.busy && code.length == 6) { Text("Pair") }
                }
            }
        }
    }
}

@Composable
private fun Step(n: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text("$n.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
