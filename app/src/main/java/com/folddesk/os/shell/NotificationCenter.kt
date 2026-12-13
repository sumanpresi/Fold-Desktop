package com.folddesk.os.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Test tags of the notification center (UI tests find them). */
const val NOTIFICATION_PANEL_TAG = "notification-panel"
const val NOTIFICATION_SCRIM_TAG = "notification-scrim"

/**
 * Size of the notification panel for the desktop area it opens in (all in dp). Pure, so it is unit-tested.
 * The desktop area already ends above the taskbar and inside the system bars, cutouts and keyboard, so a panel
 * of this size, placed [MARGIN] from its bottom-right corner, always stays on screen.
 */
object NotificationPanelLayout {
    const val MARGIN = 10f
    private const val MIN_WIDTH = 260f
    private const val MAX_WIDTH = 400f
    private const val MAX_HEIGHT = 640f

    fun widthDp(deskWidthDp: Float): Float {
        val room = (deskWidthDp - 2 * MARGIN).coerceAtLeast(0f)
        return if (room < MIN_WIDTH) room else room.coerceAtMost(MAX_WIDTH)
    }

    fun maxHeightDp(deskHeightDp: Float): Float = (deskHeightDp - 2 * MARGIN).coerceIn(0f, MAX_HEIGHT)
}

/**
 * Windows-style notification center, shown above the taskbar's bottom-right corner.
 * Lists FoldDesk's own messages (each can be dismissed, or all cleared). Notifications from other apps stay in
 * Android's own panel: this build has no notification access (see the note shown in the panel and
 * AndroidManifest.xml), so it never reads, stores or sends them.
 */
@Composable
fun NotificationCenterPanel(
    messages: List<StatusNotification>,
    widthDp: Float,
    maxHeightDp: Float,
    onDismiss: (Long) -> Unit,
    onClearAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** Only for a build that declares the notification listener; the release build doesn't. */
    phoneSection: (@Composable () -> Unit)? = null
) {
    val today = remember { java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(java.util.Date()) }
    Surface(
        tonalElevation = 12.dp,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .width(widthDp.dp)
            .heightIn(max = maxHeightDp.dp)
            .testTag(NOTIFICATION_PANEL_TAG)
            .semantics { paneTitle = "Notifications" }
    ) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Notifications", fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                    Text(today, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (messages.isNotEmpty()) TextButton(onClick = onClearAll) { Text("Clear all") }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close notifications") }
            }
            HorizontalDivider(Modifier.padding(top = 4.dp, end = 8.dp))
            // One scrolling list, so long lists never push the panel off screen.
            LazyColumn(Modifier.padding(end = 8.dp)) {
                item(key = "phone") {
                    if (phoneSection != null) {
                        phoneSection()
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    } else {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.07f),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                        ) {
                            Row(Modifier.padding(10.dp)) {
                                Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text("Notifications from other apps", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        "WhatsApp, messages and other apps' notifications are in Android's own panel: " +
                                            "swipe down from the top edge of the screen.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        "FoldDesk doesn't read them. On this phone Google Play Protect blocks installing an app " +
                                            "from a file if it can read notifications, so your notifications stay with Android.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "fd_head") {
                    Text("FoldDesk", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp).semantics { heading() })
                }
                if (messages.isEmpty()) item(key = "fd_empty") {
                    Text("No new messages.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
                }
                items(messages, key = { it.id }) { item ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                            Text(item.message, style = MaterialTheme.typography.bodySmall)
                            Text(item.timestamp, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDismiss(item.id) }) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss: ${item.message.take(60)}", modifier = Modifier.size(16.dp))
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
