package com.folddesk.os.shell

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.folddesk.os.ui.theme.appIconFor
import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.workspace.WorkspacePreviewSnapshot
import kotlin.math.roundToInt

/**
 * Windows 11-style Task View: every window on this desktop as a card (tap to open, x to close),
 * and a strip of desktops along the bottom (tap to switch, long-press to rename or delete,
 * + to add). Drag a window card onto a desktop to move the window there.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TaskViewOverlay(
    windows: List<DesktopWindow>,
    activeWindowId: String?,
    desktops: List<WorkspacePreviewSnapshot>,
    activeDesktopId: String,
    wallpaper: Brush,
    onFocusWindow: (String) -> Unit,
    onCloseWindow: (String) -> Unit,
    onMoveWindowToDesktop: (windowId: String, desktopId: String) -> Unit,
    onSwitchDesktop: (String) -> Unit,
    onNewDesktop: () -> Unit,
    onRenameDesktop: (String, String) -> Unit,
    onDeleteDesktop: (String) -> Unit,
    onDismiss: () -> Unit,
    onMoveDesktop: (String, Int) -> Unit = { _, _ -> },
    onArrange: (com.folddesk.os.windowmanager.WindowLayoutMode, String) -> Unit = { _, _ -> },
    popupApps: List<com.folddesk.os.launcher.AppRef.Android> = emptyList(),
    installedApps: List<com.folddesk.os.launcher.InstalledAppInfo> = emptyList(),
    onFocusPopupApp: (String) -> Unit = {},
    onForgetPopupApp: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    val tileBounds = remember { mutableStateMapOf<String, Rect>() }
    val hoveredDesktop = if (draggingId != null) tileBounds.entries.firstOrNull { it.value.contains(pointer) }?.key else null
    var renameTarget by remember { mutableStateOf<WorkspacePreviewSnapshot?>(null) }

    Box(
        modifier
            .fillMaxSize()
            .background(wallpaper)
            .background(Color.Black.copy(alpha = 0.45f))
            .onGloballyPositioned { origin = it.positionInWindow() }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                // Extra left padding keeps the title clear of Samsung's Edge panel handle.
                modifier = Modifier.fillMaxWidth().padding(start = 48.dp, end = 16.dp, top = 10.dp, bottom = 10.dp)
            ) {
                Text("Task View", style = MaterialTheme.typography.titleMedium, color = Color.White)
                Spacer(Modifier.width(12.dp))
                Text(
                    if (windows.isEmpty() && popupApps.isEmpty()) "No windows open on this desktop."
                    else if (windows.isEmpty()) "Pop-up apps opened from FoldDesk are listed below"
                    else "Tap a window to open it • drag it onto a desktop below to move it",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                // Arrange buttons (moved here from the top bar).
                listOf(
                    Triple(Icons.Default.ViewColumn, "Side by side", com.folddesk.os.windowmanager.WindowLayoutMode.SIDE_BY_SIDE),
                    Triple(Icons.Default.GridView, "Grid", com.folddesk.os.windowmanager.WindowLayoutMode.FOUR_GRID),
                    Triple(Icons.Default.Layers, "Cascade", com.folddesk.os.windowmanager.WindowLayoutMode.CASCADE)
                ).forEach { (icon, label, mode) ->
                    IconButton(onClick = {
                        onArrange(
                            mode,
                            when (mode) {
                                com.folddesk.os.windowmanager.WindowLayoutMode.SIDE_BY_SIDE -> "side by side"
                                com.folddesk.os.windowmanager.WindowLayoutMode.FOUR_GRID -> "in a grid"
                                else -> "in a cascade"
                            }
                        )
                    }) {
                        Icon(icon, contentDescription = "Arrange: $label", tint = Color.White)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close Task View", tint = Color.White)
                }
            }

            if (popupApps.isNotEmpty()) {
                PopupAppsStrip(popupApps, installedApps, onFocus = { onFocusPopupApp(it); onDismiss() }, onForget = onForgetPopupApp)
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 220.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(windows.sortedByDescending { it.zIndex }, key = { it.id }) { win ->
                    var cardPos by remember { mutableStateOf(Offset.Zero) }
                    val isActive = win.id == activeWindowId && !win.isMinimized
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .alpha(if (draggingId == win.id) 0.35f else 1f)
                            .border(
                                if (isActive) 2.dp else 1.dp,
                                if (isActive) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.15f),
                                RoundedCornerShape(10.dp)
                            )
                            .onGloballyPositioned { cardPos = it.positionInWindow() }
                            .pointerInput(win.id) {
                                detectDragGestures(
                                    onDragStart = { local ->
                                        draggingId = win.id
                                        pointer = cardPos + local
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        pointer += amount
                                    },
                                    onDragEnd = {
                                        val target = tileBounds.entries.firstOrNull { it.value.contains(pointer) }?.key
                                        if (target != null && target != activeDesktopId) onMoveWindowToDesktop(win.id, target)
                                        draggingId = null
                                    },
                                    onDragCancel = { draggingId = null }
                                )
                            }
                            .clickable {
                                onFocusWindow(win.id)
                                onDismiss()
                            }
                    ) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp)
                            ) {
                                Icon(appIconFor(win.appType), contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    win.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { onCloseWindow(win.id) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Close ${win.title}", modifier = Modifier.size(16.dp))
                                }
                            }
                            WindowPreview(win)
                        }
                    }
                }
            }

            // Desktops strip: tap to switch; long-press for options; long-press and drag sideways to reorder.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val narrow = maxWidth < 600.dp
                val tileW = if (narrow) 132.dp else 170.dp
                val gap = 12.dp
                val stepPx = with(LocalDensity.current) { (tileW + gap).toPx() }
                val stripScroll = rememberScrollState()
                val activeIndex = desktops.indexOfFirst { it.workspace.id == activeDesktopId }.coerceAtLeast(0)
                LaunchedEffect(activeIndex, desktops.size) {
                    // Show the current desktop instead of leaving it off-screen on the narrow display.
                    stripScroll.scrollTo((activeIndex * stepPx - stepPx).toInt().coerceAtLeast(0))
                }
                var draggingDeskId by remember { mutableStateOf<String?>(null) }
                var deskDragX by remember { mutableStateOf(0f) }
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text(
                            "Desktops • long-press and drag to reorder",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 48.dp, top = 6.dp)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(gap),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(stripScroll)
                                .padding(start = 40.dp, end = 16.dp, top = 4.dp, bottom = 10.dp)
                        ) {
                            desktops.forEachIndexed { index, snap ->
                                val id = snap.workspace.id
                                val isCurrent = id == activeDesktopId
                                val isHovered = hoveredDesktop == id && !isCurrent
                                val isDraggingThis = draggingDeskId == id
                                var menu by remember { mutableStateOf(false) }
                                Column(
                                    modifier = Modifier
                                        .width(tileW)
                                        .zIndex(if (isDraggingThis) 5f else 0f)
                                        .graphicsLayer {
                                            translationX = if (isDraggingThis) deskDragX else 0f
                                            scaleX = if (isDraggingThis) 1.05f else 1f
                                            scaleY = if (isDraggingThis) 1.05f else 1f
                                        }
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            when {
                                                isDraggingThis -> MaterialTheme.colorScheme.primaryContainer
                                                isHovered -> MaterialTheme.colorScheme.primaryContainer
                                                isCurrent -> MaterialTheme.colorScheme.surfaceVariant
                                                else -> Color.Transparent
                                            }
                                        )
                                        .border(
                                            if (isHovered || isDraggingThis) 2.dp else 0.dp,
                                            if (isHovered || isDraggingThis) MaterialTheme.colorScheme.primary else Color.Transparent,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .onGloballyPositioned { tileBounds[id] = it.boundsInWindow() }
                                        .pointerInput(id, index, desktops.size) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = {
                                                    draggingDeskId = id
                                                    deskDragX = 0f
                                                },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    deskDragX += amount.x
                                                },
                                                onDragEnd = {
                                                    val moved = kotlin.math.round(deskDragX / stepPx).toInt()
                                                    if (kotlin.math.abs(deskDragX) < 12.dp.toPx()) menu = true
                                                    else if (moved != 0) onMoveDesktop(id, moved)
                                                    draggingDeskId = null
                                                    deskDragX = 0f
                                                },
                                                onDragCancel = {
                                                    draggingDeskId = null
                                                    deskDragX = 0f
                                                }
                                            )
                                        }
                                        .clickable {
                                            if (!isCurrent) onSwitchDesktop(id)
                                            onDismiss()
                                        }
                                        .padding(8.dp)
                                ) {
                                    Text(
                                        snap.workspace.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    MiniatureWorkspaceCanvas(rects = snap.windows, height = if (narrow) 50.dp else 62.dp)
                                    if (isCurrent) {
                                        Spacer(Modifier.height(4.dp))
                                        Box(
                                            Modifier
                                                .align(Alignment.CenterHorizontally)
                                                .width(28.dp)
                                                .height(3.dp)
                                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                                        )
                                    }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        if (!isCurrent) DropdownMenuItem(text = { Text("Switch to this desktop") }, onClick = {
                                            menu = false; onSwitchDesktop(id); onDismiss()
                                        })
                                        if (index > 0) DropdownMenuItem(text = { Text("Move left") }, onClick = { menu = false; onMoveDesktop(id, -1) })
                                        if (index < desktops.size - 1) DropdownMenuItem(text = { Text("Move right") }, onClick = { menu = false; onMoveDesktop(id, 1) })
                                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renameTarget = snap })
                                        if (desktops.size > 1) DropdownMenuItem(
                                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                            onClick = { menu = false; onDeleteDesktop(id) }
                                        )
                                    }
                                }
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(if (narrow) 110.dp else 150.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onNewDesktop)
                                    .padding(8.dp)
                            ) {
                                Text("New desktop", style = MaterialTheme.typography.labelLarge, modifier = Modifier.fillMaxWidth())
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (narrow) 50.dp else 62.dp)
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "New desktop")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating copy of the card being dragged, drawn above everything.
        val dragged = windows.firstOrNull { it.id == draggingId }
        if (dragged != null) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shadowElevation = 12.dp,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (pointer.x - origin.x - 80.dp.toPx()).roundToInt(),
                            (pointer.y - origin.y - 20.dp.toPx()).roundToInt()
                        )
                    }
                    .widthIn(max = 200.dp)
                    .zIndex(10f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Icon(appIconFor(dragged.appType), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (hoveredDesktop != null && hoveredDesktop != activeDesktopId)
                            "Move to ${desktops.firstOrNull { it.workspace.id == hoveredDesktop }?.workspace?.name}"
                        else dragged.title,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    renameTarget?.let { snap ->
        var name by remember(snap.workspace.id) { mutableStateOf(snap.workspace.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename desktop") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    onRenameDesktop(snap.workspace.id, name)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }
}

/** Card body: a quick look at what the window holds (app, file or page), styled like a window preview. */
@Composable
private fun WindowPreview(win: DesktopWindow) {
    val detail = win.payload.fileName ?: win.payload.url ?: win.appType.defaultTitle
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp)
            .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(
                Brush.linearGradient(
                    listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surfaceVariant)
                )
            )
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(appIconFor(win.appType), contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            Text(
                detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            if (win.isMinimized) {
                Text("Minimised", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
            }
        }
    }
}


/**
 * Android apps opened from FoldDesk as pop-ups. Android keeps those windows itself, so they can't be shown as
 * live thumbnails here; tapping one brings it to the front, and × removes an entry closed elsewhere.
 */
@Composable
private fun PopupAppsStrip(
    apps: List<com.folddesk.os.launcher.AppRef.Android>,
    installedApps: List<com.folddesk.os.launcher.InstalledAppInfo>,
    onFocus: (String) -> Unit,
    onForget: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(start = 48.dp, end = 16.dp, bottom = 10.dp)) {
        Text(
            "Pop-up apps",
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.padding(bottom = 6.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            apps.asReversed().forEach { ref ->
                val label = installedApps.find { it.packageName == ref.packageName }?.label ?: ref.packageName
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.14f),
                    contentColor = Color.White,
                    modifier = Modifier.clickable { onFocus(ref.packageName) }
                ) {
                    Row(Modifier.padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        com.folddesk.os.shell.AppRefIcon(ref, installedApps, 26.dp, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
                        IconButton(onClick = { onForget(ref.packageName) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Remove $label from list", modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}
