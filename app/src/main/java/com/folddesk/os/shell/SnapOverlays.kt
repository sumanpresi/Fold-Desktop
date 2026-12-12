package com.folddesk.os.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folddesk.os.windowmanager.DesktopWindow
import com.folddesk.os.windowmanager.InternalAppType
import com.folddesk.os.windowmanager.SnapAssistState
import com.folddesk.os.windowmanager.SnapLayouts
import com.folddesk.os.windowmanager.WindowRectDp

/**
 * Snap Assist: after snapping a window with Snap layouts, the empty areas are outlined and the next one lists
 * the other open windows. Tapping one snaps it there; tapping outside (or Esc) stops, as on Windows 11.
 */
@Composable
fun SnapAssistOverlay(
    state: SnapAssistState,
    windows: List<DesktopWindow>,
    zoneRect: (Int) -> WindowRectDp,
    iconFor: (InternalAppType) -> ImageVector,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val candidates = remember(windows, state) { SnapLayouts.assistCandidates(windows, state.placed) }
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.28f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
    ) {
        state.zones.forEachIndexed { i, zone ->
            val r = zoneRect(zone)
            val next = i == 0
            Surface(
                modifier = Modifier
                    .offset(x = r.x.dp, y = r.y.dp)
                    .size(width = r.width.dp, height = r.height.dp)
                    // Taps inside an area don't count as "tap outside to stop".
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = if (next) 0.92f else 0.35f),
                border = BorderStroke(if (next) 2.dp else 1.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (next) 1f else 0.6f))
            ) {
                if (next) Column(Modifier.padding(10.dp)) {
                    Text(
                        "Choose a window for this area",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        items(candidates, key = { it.id }) { w ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick(w.id) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                                    .semantics { contentDescription = "Snap ${w.title} here" }
                            ) {
                                Icon(iconFor(w.appType), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(w.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
            }
        }
    }
}

/** The Alt+Tab switcher: one card per window, most recently used first; releasing Alt switches. */
@Composable
fun AltTabOverlay(
    windows: List<DesktopWindow>,
    highlighted: Int,
    iconFor: (InternalAppType) -> ImageVector,
    onHighlight: (Int) -> Unit,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            shadowElevation = 12.dp,
            modifier = Modifier.widthIn(max = 900.dp).padding(16.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(14.dp)
            ) {
                windows.forEachIndexed { i, w ->
                    val on = i == highlighted
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .size(width = 150.dp, height = 110.dp)
                            .alpha(if (w.isMinimized && !on) 0.6f else 1f)
                            .clickable { onPick(i) }
                            .semantics { contentDescription = "Switch to ${w.title}" }
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(8.dp)
                        ) {
                            Icon(iconFor(w.appType), null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                w.title, style = MaterialTheme.typography.labelLarge, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                            )
                            if (w.isMinimized) Text("Minimized", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
