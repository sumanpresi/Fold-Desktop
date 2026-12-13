package com.folddesk.os.windowmanager

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.roundToInt

/**
 * Renders an ACTIVE or VISIBLE window frame.
 * Hidden/minimized/suspended windows are unmounted by WindowLifecycleManager (B06 & B07)
 * rather than translated offscreen with alpha=0.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DesktopWindowFrame(
    window: DesktopWindow,
    isActive: Boolean,
    isTouchMode: Boolean,
    icon: ImageVector? = null,
    onFocus: () -> Unit,
    onMove: (Float, Float) -> Unit,
    /** A title-bar drag starts at (x, y) dp from the window's top-left (a maximized window restores under it). */
    onMoveStart: (Float, Float) -> Unit = { _, _ -> },
    onMoveEnd: () -> Unit,
    /** Resize drag: which edges move, and how far the pointer moved (dp). */
    onResize: (ResizeEdges, Float, Float) -> Unit,
    onResizeEnd: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
    /** Snap layouts: long-press (or right-click) the maximize button to choose a layout and zone. */
    onSnapToZone: ((SnapLayout, Int) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    var showSnapLayouts by remember { mutableStateOf(false) }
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
    // Resize from every edge and corner, as on Windows: an invisible band just outside the window (so the
    // window's own content keeps its taps) plus a few dp inside it (so an edge at the screen border can still
    // be grabbed). Bigger for a finger than for a mouse.
    val bandOut = if (isTouchMode) 12.dp else 6.dp
    val bandIn = if (isTouchMode) 6.dp else 3.dp
    val bandOutPx = with(density) { bandOut.toPx() }.roundToInt()
    // Opening / restoring: rise a little from the taskbar and fade in (see WindowMotion). Minimized windows are
    // unmounted, so restoring one plays this again.
    val context = androidx.compose.ui.platform.LocalContext.current
    val motionOn = remember { WindowMotion.enabled(context) }
    val appear = remember(window.id) { androidx.compose.animation.core.Animatable(if (motionOn) 0f else 1f) }
    androidx.compose.runtime.LaunchedEffect(window.id) {
        if (appear.value < 1f) appear.animateTo(
            1f, androidx.compose.animation.core.tween(WindowMotion.OPEN_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing)
        )
    }
    Box(
        modifier = Modifier
            .offset { IntOffset(xPx - bandOutPx, yPx - bandOutPx) }
            .width(window.rect.width.dp + bandOut * 2)
            .height(window.rect.height.dp + bandOut * 2)
            .zIndex(window.zIndex.toFloat())
            .graphicsLayer {
                val p = appear.value
                if (p < 1f) {
                    alpha = WindowMotion.openAlpha(p)
                    scaleX = WindowMotion.openScale(p); scaleY = scaleX
                    translationY = WindowMotion.openShiftDp(p).dp.toPx()
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                }
            }
    ) {
        Surface(
            modifier = Modifier
                .padding(bandOut)
                .fillMaxSize()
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
                                    onDragStart = { start ->
                                        onFocus()
                                        onMoveStart(with(density) { start.x.toDp().value }, with(density) { start.y.toDp().value })
                                    },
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
                            text = if (window.appType == InternalAppType.FILE_MANAGER) {
                                // The folder it shows, as on Windows (it used to stay "This PC").
                                com.folddesk.os.files.ExplorerPolicy.windowTitle(window.payload.leftRootUri, window.payload.leftPanePath)
                                    ?: if (window.title == "File Manager") "File Explorer" else window.title
                            } else window.title,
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
                            Box {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(buttonSize)
                                        .clip(RoundedCornerShape(50))
                                        .combinedClickable(
                                            onClick = onToggleMaximize,
                                            onLongClick = if (onSnapToZone != null) ({ onFocus(); showSnapLayouts = true }) else null,
                                            onLongClickLabel = "Snap layouts"
                                        )
                                        .semantics { contentDescription = if (window.isMaximized) "Restore ${window.title}" else "Maximize ${window.title}. Long-press for snap layouts" }
                                ) {
                                    Icon(
                                        imageVector = if (window.isMaximized) Icons.Default.FilterNone else Icons.Default.CropSquare,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (onSnapToZone != null) SnapLayoutsFlyout(
                                    expanded = showSnapLayouts,
                                    onDismiss = { showSnapLayouts = false },
                                    onPick = { layout, zone -> showSnapLayouts = false; onSnapToZone(layout, zone) }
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
                                        onResize(ResizeEdges.BOTTOM_RIGHT, dwDp, dhDp)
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
        if (!window.isMaximized) {
            WindowResizeBands(
                windowId = window.id,
                widthDp = window.rect.width,
                heightDp = window.rect.height,
                bandOut = bandOut,
                bandIn = bandIn,
                titleBarHeight = titleBarHeight,
                bottomCorner = resizeGripSize,
                onStart = onFocus,
                onResize = onResize,
                onEnd = onResizeEnd
            )
        }
    }
}

/**
 * The invisible resize areas around a window, inside its outer box (window size + [bandOut] on every side).
 * Edges are laid out first and corners last, so a corner wins where they overlap. Beside the title bar the
 * side bands stay outside the window, so they never cover the minimize / maximize / close buttons.
 */
@Composable
private fun WindowResizeBands(
    windowId: String,
    widthDp: Float,
    heightDp: Float,
    bandOut: androidx.compose.ui.unit.Dp,
    bandIn: androidx.compose.ui.unit.Dp,
    titleBarHeight: androidx.compose.ui.unit.Dp,
    bottomCorner: androidx.compose.ui.unit.Dp,
    onStart: () -> Unit,
    onResize: (ResizeEdges, Float, Float) -> Unit,
    onEnd: () -> Unit
) {
    val density = LocalDensity.current
    val w = widthDp.dp
    val h = heightDp.dp
    val topIn = 2.dp
    val sideInHeight = (h - titleBarHeight).coerceAtLeast(0.dp)
    val cornerIn = (bottomCorner - bandOut).coerceAtLeast(bandIn)
    // Latest callbacks, so a drag that is already running never calls a stale lambda.
    val start by androidx.compose.runtime.rememberUpdatedState(onStart)
    val resize by androidx.compose.runtime.rememberUpdatedState(onResize)
    val end by androidx.compose.runtime.rememberUpdatedState(onEnd)

    @Composable
    fun Band(edges: ResizeEdges, x: androidx.compose.ui.unit.Dp, y: androidx.compose.ui.unit.Dp,
             bw: androidx.compose.ui.unit.Dp, bh: androidx.compose.ui.unit.Dp, label: String) {
        if (bw <= 0.dp || bh <= 0.dp) return
        Box(
            Modifier
                .offset(x, y)
                .size(bw, bh)
                .semantics { contentDescription = label }
                .pointerInput(windowId, edges) {
                    detectDragGestures(
                        onDragStart = { start() },
                        onDragEnd = { end() },
                        onDragCancel = { end() },
                        onDrag = { change, amount ->
                            change.consume()
                            resize(edges, with(density) { amount.x.toDp().value }, with(density) { amount.y.toDp().value })
                        }
                    )
                }
        )
    }

    val o = bandOut
    // Edges: outside band along the whole side, plus a strip inside (below the title bar for the sides).
    Band(ResizeEdges.TOP, 0.dp, 0.dp, w + o * 2, o + topIn, "Resize from top edge")
    Band(ResizeEdges.LEFT, 0.dp, 0.dp, o, h + o * 2, "Resize from left edge")
    Band(ResizeEdges.LEFT, o, o + titleBarHeight, bandIn, sideInHeight, "Resize from left edge")
    Band(ResizeEdges.RIGHT, o + w, 0.dp, o, h + o * 2, "Resize from right edge")
    Band(ResizeEdges.RIGHT, o + w - bandIn, o + titleBarHeight, bandIn, sideInHeight, "Resize from right edge")
    Band(ResizeEdges.BOTTOM, 0.dp, o + h - bandIn, w + o * 2, o + bandIn, "Resize from bottom edge")
    // Corners.
    Band(ResizeEdges.TOP_LEFT, 0.dp, 0.dp, o + topIn, o + topIn, "Resize from top-left corner")
    Band(ResizeEdges.TOP_RIGHT, o + w - topIn, 0.dp, o + topIn, o + topIn, "Resize from top-right corner")
    Band(ResizeEdges.BOTTOM_LEFT, 0.dp, o + h - cornerIn, o + cornerIn, o + cornerIn, "Resize from bottom-left corner")
    Band(ResizeEdges.BOTTOM_RIGHT, o + w - cornerIn, o + h - cornerIn, o + cornerIn, o + cornerIn, "Resize from bottom-right corner")
}

/** The Windows 11 snap layouts grid: each mini layout's zones are tap targets. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun SnapLayoutsFlyout(expanded: Boolean, onDismiss: () -> Unit, onPick: (SnapLayout, Int) -> Unit) {
    androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Text(
            "Snap layouts",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
        )
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            maxItemsInEachRow = 3,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).width(300.dp)
        ) {
            SnapLayout.entries.forEach { layout ->
                androidx.compose.foundation.layout.BoxWithConstraints(
                    Modifier
                        .size(width = 86.dp, height = 56.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                        .padding(3.dp)
                        .semantics { contentDescription = layout.label }
                ) {
                    val bw = maxWidth
                    val bh = maxHeight
                    layout.zones.forEachIndexed { i, z ->
                        Box(
                            Modifier
                                .offset(x = bw * z[0], y = bh * z[1])
                                .size(width = bw * z[2], height = bh * z[3])
                                .padding(1.5.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                                .combinedClickable(onClick = { onPick(layout, i) })
                                .semantics { contentDescription = "${layout.label}, area ${i + 1}" }
                        )
                    }
                }
            }
        }
    }
}
