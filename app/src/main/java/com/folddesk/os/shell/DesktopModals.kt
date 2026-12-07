package com.folddesk.os.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.WindowRectDp
import com.folddesk.os.workspace.WorkspacePreviewSnapshot

/**
 * Desktop switcher: a compact vertical list. Tap a row to switch, the bin to delete (asks once).
 */
@Composable
fun VisualWorkspaceSwitcherDialog(
    activeWorkspaceId: String,
    snapshots: List<WorkspacePreviewSnapshot>,
    onSelectWorkspace: (String) -> Unit,
    onCreateDesktop: () -> Unit = {},
    onDeleteDesktop: (String) -> Unit = {},
    onMoveDesktop: (String, Int) -> Unit = { _, _ -> },
    onDismiss: () -> Unit
) {
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Desktops", style = MaterialTheme.typography.titleMedium) },
        dismissButton = {
            TextButton(onClick = onCreateDesktop) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("New desktop")
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(snapshots, key = { it.workspace.id }) { snap ->
                    val id = snap.workspace.id
                    val isActive = id == activeWorkspaceId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isActive) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                            .border(
                                1.dp,
                                if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                if (!isActive) onSelectWorkspace(id)
                                onDismiss()
                            }
                            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                    ) {
                        Icon(
                            Icons.Default.DesktopWindows,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                snap.workspace.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (isActive) "Current desktop • ${snap.windowCount} window(s)" else "${snap.windowCount} window(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val index = snapshots.indexOfFirst { it.workspace.id == id }
                        if (confirmDeleteId != id && snapshots.size > 1) {
                            IconButton(onClick = { onMoveDesktop(id, -1) }, enabled = index > 0, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move ${snap.workspace.name} up", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onMoveDesktop(id, 1) }, enabled = index < snapshots.size - 1, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move ${snap.workspace.name} down", modifier = Modifier.size(18.dp))
                            }
                        }
                        if (confirmDeleteId == id) {
                            TextButton(onClick = { confirmDeleteId = null }) { Text("Keep") }
                            TextButton(onClick = {
                                confirmDeleteId = null
                                onDeleteDesktop(id)
                            }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                        } else if (snapshots.size > 1) {
                            IconButton(onClick = { confirmDeleteId = id }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete ${snap.workspace.name}", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
internal fun MiniatureWorkspaceCanvas(rects: List<WindowRectDp>, height: androidx.compose.ui.unit.Dp = 54.dp) {
    val bgColor = Color(0xFF0F172A)
    val tileColor = Color(0xFF60A5FA)
    val borderColor = Color(0xFFDBEAFE)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .background(bgColor, RoundedCornerShape(6.dp))
    ) {
        if (rects.isEmpty()) return@Canvas
        val maxX = rects.maxOf { it.x + it.width }.coerceAtLeast(800f)
        val maxY = rects.maxOf { it.y + it.height }.coerceAtLeast(500f)
        rects.forEach { r ->
            val left = (r.x / maxX) * size.width
            val top = (r.y / maxY) * size.height
            val w = ((r.width / maxX) * size.width).coerceAtLeast(8f)
            val h = ((r.height / maxY) * size.height).coerceAtLeast(8f)
            drawRect(
                color = tileColor.copy(alpha = 0.45f),
                topLeft = Offset(left + 2f, top + 2f),
                size = Size((w - 4f).coerceAtLeast(4f), (h - 4f).coerceAtLeast(4f))
            )
            drawRect(
                color = borderColor,
                topLeft = Offset(left + 2f, top + 2f),
                size = Size((w - 4f).coerceAtLeast(4f), (h - 4f).coerceAtLeast(4f)),
                alpha = 0.7f
            )
        }
    }
}

@Composable
fun WindowOverviewDialog(
    windows: List<DesktopWindow>,
    onFocusWindow: (String) -> Unit,
    onCloseWindow: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Window Overview (${windows.size})") },
        text = {
            if (windows.isEmpty()) {
                Text("No windows are currently open.")
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(windows, key = { it.id }) { win ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = win.title,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "State: ${win.lifecycleState.badgeLabel} • Page ${win.pageIndex + 1} • ${win.rect.width.toInt()}×${win.rect.height.toInt()}dp",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = {
                                    onFocusWindow(win.id)
                                    onDismiss()
                                }) {
                                    Text(if (win.isMinimized) "Restore" else "Focus")
                                }
                                TextButton(onClick = { onCloseWindow(win.id) }) {
                                    Text("Close")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
