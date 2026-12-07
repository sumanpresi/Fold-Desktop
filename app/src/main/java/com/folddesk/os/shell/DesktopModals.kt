package com.folddesk.os.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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

@Composable
fun VisualWorkspaceSwitcherDialog(
    activeWorkspaceId: String,
    snapshots: List<WorkspacePreviewSnapshot>,
    onSelectWorkspace: (String) -> Unit,
    onCreateDesktop: () -> Unit = {},
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Desktops") },
        dismissButton = {
            TextButton(onClick = onCreateDesktop) { Text("+ New desktop") }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(snapshots, key = { it.workspace.id }) { snap ->
                    val isActive = snap.workspace.id == activeWorkspaceId
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (isActive) 2.dp else 1.dp,
                                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = RoundedCornerShape(10.dp)
                            )
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = snap.workspace.name + if (isActive) " (Active)" else "",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!isActive) {
                                    TextButton(onClick = {
                                        onSelectWorkspace(snap.workspace.id)
                                        onDismiss()
                                    }) { Text("Switch") }
                                }
                            }
                            Text(
                                text = "${snap.windowCount} window(s) • ${snap.workspace.layoutMode}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(6.dp))
                            MiniatureWorkspaceCanvas(rects = snap.windows)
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
private fun MiniatureWorkspaceCanvas(rects: List<WindowRectDp>) {
    val bgColor = Color(0xFF0F172A)
    val tileColor = Color(0xFF60A5FA)
    val borderColor = Color(0xFFDBEAFE)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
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
