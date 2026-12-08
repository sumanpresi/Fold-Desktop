package com.folddesk.os.windowmanager

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/**
 * Renders an ACTIVE or VISIBLE window frame.
 * Hidden/minimized/suspended windows are unmounted by WindowLifecycleManager (B06 & B07)
 * rather than translated offscreen with alpha=0.
 */
@Composable
fun DesktopWindowFrame(
    window: DesktopWindow,
    isActive: Boolean,
    isTouchMode: Boolean,
    icon: ImageVector? = null,
    onFocus: () -> Unit,
    onMove: (Float, Float) -> Unit,
    onMoveEnd: () -> Unit,
    onResize: (Float, Float) -> Unit,
    onResizeEnd: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val xPx = with(density) { window.rect.x.dp.toPx() }.roundToInt()
    val yPx = with(density) { window.rect.y.dp.toPx() }.roundToInt()

    val borderColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    }

    // Touch Mode enforces 48x48dp minimum touch targets; Desktop Mode retains compact 32dp controls
    val buttonSize = if (isTouchMode) 34.dp else 28.dp
    val titleBarHeight = if (isTouchMode) 40.dp else 36.dp
    val resizeGripSize = if (isTouchMode) 30.dp else 22.dp

    val win11 = com.folddesk.os.ui.theme.isWin11Style(com.folddesk.os.ui.theme.LocalShellStyle.current)
    val corner = if (win11) 8.dp else 12.dp
    Surface(
        modifier = Modifier
            .offset { IntOffset(xPx, yPx) }
            .width(window.rect.width.dp)
            .height(window.rect.height.dp)
            .zIndex(window.zIndex.toFloat())
            .shadow(if (isActive) 12.dp else 4.dp, RoundedCornerShape(corner))
            .semantics {
                contentDescription = "${window.title} window, ${if (isActive) "active" else "visible"}"
            }
            .pointerInput(window.id) {
                // Observe presses in the Initial pass (before children) without consuming them. With the old
                // detectTapGestures(onPress) the press was missed whenever a child (text field, list, WebView)
                // consumed it first, so tapping into a background window didn't bring it to the front.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    onFocus()
                }
            },
        shape = RoundedCornerShape(corner),
        color = MaterialTheme.colorScheme.surface,
        // Windows 11: thin neutral border, no thick accent outline.
        border = BorderStroke(
            if (isActive && !win11) 2.dp else 1.dp,
            if (win11) MaterialTheme.colorScheme.outline else borderColor
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Draggable & Double-Tap-to-Maximize Title Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(titleBarHeight)
                        .background(
                            when {
                                win11 && isActive -> MaterialTheme.colorScheme.surfaceVariant
                                win11 -> MaterialTheme.colorScheme.background
                                isActive -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                        .pointerInput(window.id) {
                            detectTapGestures(
                                onDoubleTap = { onToggleMaximize() },
                                onTap = { onFocus() }
                            )
                        }
                        .pointerInput(window.id) {
                            detectDragGestures(
                                onDragStart = { onFocus() },
                                onDragEnd = { onMoveEnd() },
                                onDragCancel = { onMoveEnd() },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dxDp = with(density) { dragAmount.x.toDp().value }
                                    val dyDp = with(density) { dragAmount.y.toDp().value }
                                    onMove(dxDp, dyDp)
                                }
                            )
                        }
                        .padding(start = 12.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = if (win11 && window.appType == InternalAppType.FILE_MANAGER && window.title == "File Manager") "File Explorer" else window.title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onMinimize, modifier = Modifier.size(buttonSize)) {
                            Icon(
                                imageVector = Icons.Default.Minimize,
                                contentDescription = "Minimize ${window.title}",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onToggleMaximize, modifier = Modifier.size(buttonSize)) {
                            Icon(
                                imageVector = if (window.isMaximized) Icons.Default.FilterNone else Icons.Default.CropSquare,
                                contentDescription = if (window.isMaximized) "Restore ${window.title}" else "Maximize ${window.title}",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onClose, modifier = Modifier.size(buttonSize)) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close ${window.title}",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    content()
                }
            }

            // Enlarged Touch-Friendly Bottom-Right Resize Area
            if (!window.isMaximized) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(resizeGripSize)
                        .semantics { contentDescription = "Resize ${window.title}" }
                        .background(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(topStart = corner)
                        )
                        .pointerInput(window.id) {
                            detectDragGestures(
                                onDragStart = { onFocus() },
                                onDragEnd = { onResizeEnd() },
                                onDragCancel = { onResizeEnd() },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dwDp = with(density) { dragAmount.x.toDp().value }
                                    val dhDp = with(density) { dragAmount.y.toDp().value }
                                    onResize(dwDp, dhDp)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(Color.White.copy(alpha = 0.8f), RoundedCornerShape(2.dp))
                    )
                }
            }
        }
    }
}
