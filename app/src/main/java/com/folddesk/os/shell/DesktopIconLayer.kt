package com.folddesk.os.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback

/** True for the desktop icon being dragged, so its long-press menu closes as soon as the drag starts. */
val LocalDesktopIconDragging = compositionLocalOf { false }

/**
 * Pure placement rules for desktop icons on a grid of cells, testable on the JVM.
 * Saved cells win (when inside the grid and not taken); everything else fills the first free cell
 * top-to-bottom, then left-to-right, like a Windows desktop.
 */
object DesktopIconPlacement {
    /** Where every icon goes, plus the icons that didn't fit (shown in the "More" tile at [moreCell]). */
    data class Layout(val cells: Map<String, Pair<Int, Int>>, val overflow: List<String>, val moreCell: Pair<Int, Int>?)

    /**
     * Like [resolve], but never stacks icons: when there are more icons than cells, the last cell is kept for a
     * "More" tile and the icons that don't fit are listed there. [keepVisible] icons (the Add app tile) are
     * placed before the rest so they never end up hidden.
     */
    fun layout(keys: List<String>, saved: Map<String, Pair<Int, Int>>, cols: Int, rows: Int, keepVisible: Set<String> = emptySet()): Layout {
        val c = cols.coerceAtLeast(1)
        val r = rows.coerceAtLeast(1)
        if (keys.size <= c * r) return Layout(resolve(keys, saved, c, r), emptyList(), null)
        val more = Pair(c - 1, r - 1)
        val capacity = c * r - 1
        val ordered = keys.filter { it in keepVisible } + keys.filter { it !in keepVisible }
        val taken = HashSet<Pair<Int, Int>>().apply { add(more) }
        val out = LinkedHashMap<String, Pair<Int, Int>>()
        // Saved cells first (they win), but only as many icons as fit.
        ordered.forEach { k ->
            val p = saved[k] ?: return@forEach
            if (out.size < capacity && p.first in 0 until c && p.second in 0 until r && taken.add(p)) out[k] = p
        }
        var cursor = 0
        val overflow = mutableListOf<String>()
        ordered.filter { it !in out }.forEach { k ->
            while (cursor < c * r && Pair(cursor / r, cursor % r) in taken) cursor++
            if (out.size < capacity && cursor < c * r) {
                val p = Pair(cursor / r, cursor % r); taken.add(p); out[k] = p
            } else overflow += k
        }
        // Keep the desktop's own order inside the More list.
        return Layout(out, keys.filter { it in overflow }, more)
    }

    fun resolve(
        keys: List<String>,
        saved: Map<String, Pair<Int, Int>>,
        cols: Int,
        rows: Int
    ): Map<String, Pair<Int, Int>> {
        val c = cols.coerceAtLeast(1)
        val r = rows.coerceAtLeast(1)
        val taken = HashSet<Pair<Int, Int>>()
        val out = LinkedHashMap<String, Pair<Int, Int>>()
        keys.forEach { k ->
            val p = saved[k] ?: return@forEach
            if (p.first in 0 until c && p.second in 0 until r && taken.add(p)) out[k] = p
        }
        var cursor = 0
        keys.filter { it !in out }.forEach { k ->
            while (cursor < c * r && Pair(cursor / r, cursor % r) in taken) cursor++
            val p = if (cursor < c * r) Pair(cursor / r, cursor % r) else Pair(c - 1, r - 1)
            taken.add(p)
            out[k] = p
        }
        return out
    }

    /** Moves [key] to [target]; an icon already there swaps into the moved icon's old cell. */
    fun move(
        current: Map<String, Pair<Int, Int>>,
        key: String,
        target: Pair<Int, Int>
    ): Map<String, Pair<Int, Int>> {
        val from = current[key] ?: return current
        if (from == target) return current
        val next = current.toMutableMap()
        val occupant = current.entries.firstOrNull { it.value == target && it.key != key }?.key
        next[key] = target
        if (occupant != null) next[occupant] = from
        return next
    }
}

/**
 * Freely arranged desktop icons. Drag an icon to any cell (icons swap when the cell is taken);
 * drop it on the taskbar to pin it there.
 */
@Composable
fun DesktopIconLayer(
    keys: List<String>,
    savedPositions: Map<String, Pair<Int, Int>>,
    cellWidth: Dp,
    cellHeight: Dp,
    taskbarTopInWindowPx: Float,
    onPositionsChanged: (Map<String, Pair<Int, Int>>) -> Unit,
    onDropOnTaskbar: (key: String) -> Unit,
    onDragOverTaskbar: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    keepVisible: Set<String> = emptySet(),
    /** Shown in the last cell when not every icon fits; lists the hidden ones. */
    moreTile: @Composable (overflow: List<String>) -> Unit = {},
    tile: @Composable (key: String) -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val cellWpx = with(density) { cellWidth.toPx() }
        val cellHpx = with(density) { cellHeight.toPx() }
        val cols = (constraints.maxWidth / cellWpx).toInt().coerceAtLeast(1)
        val rows = (constraints.maxHeight / cellHpx).toInt().coerceAtLeast(1)
        val layout = remember(keys, savedPositions, cols, rows, keepVisible) {
            DesktopIconPlacement.layout(keys, savedPositions, cols, rows, keepVisible)
        }
        val placed = layout.cells
        var origin by remember { mutableStateOf(Offset.Zero) }
        val haptics = LocalHapticFeedback.current
        var dragKey by remember { mutableStateOf<String?>(null) }
        var dragOffset by remember { mutableStateOf(Offset.Zero) }

        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { origin = it.positionInWindow() }
        )

        keys.forEach { key ->
            val cell = placed[key] ?: return@forEach
            val baseX = cell.first * cellWpx
            val baseY = cell.second * cellHpx
            val isDragging = dragKey == key
            val off = if (isDragging) dragOffset else Offset.Zero
            Box(
                Modifier
                    .offset { IntOffset((baseX + off.x).roundToInt(), (baseY + off.y).roundToInt()) }
                    .size(cellWidth, cellHeight)
                    .zIndex(if (isDragging) 10f else 0f)
                    .alpha(if (isDragging) 0.85f else 1f)
                    .pointerInput(key, placed, cols, rows, taskbarTopInWindowPx, layout.moreCell) {
                        // Watches touches before the icon's own tap / long-press handling (Initial pass), so a drag
                        // always wins: move a finger past the touch slop, right away or after a long-press, and the
                        // icon follows it. Taps and a long-press without moving still reach the icon (open / menu).
                        val slack = 24.dp.toPx()
                        var fingerY = 0f
                        fun overTaskbar(): Boolean =
                            taskbarTopInWindowPx > 0f && (
                                origin.y + baseY + dragOffset.y + fingerY >= taskbarTopInWindowPx - slack ||
                                    origin.y + baseY + dragOffset.y + cellHpx * 0.5f >= taskbarTopInWindowPx
                                )
                        fun reset() { onDragOverTaskbar(false); dragKey = null; dragOffset = Offset.Zero }
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            fingerY = down.position.y
                            var dragging = false
                            var finished = false
                            var travelled = Offset.Zero
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (dragging) {
                                            change.consume()
                                            if (overTaskbar()) {
                                                onDropOnTaskbar(key)
                                            } else {
                                                val col = ((baseX + dragOffset.x + cellWpx / 2) / cellWpx).toInt().coerceIn(0, cols - 1)
                                                val row = ((baseY + dragOffset.y + cellHpx / 2) / cellHpx).toInt().coerceIn(0, rows - 1)
                                                val next = DesktopIconPlacement.move(placed, key, col to row)
                                                if (next != placed && (col to row) != layout.moreCell) onPositionsChanged(next)
                                            }
                                            finished = true
                                            reset()
                                        }
                                        break
                                    }
                                    val delta = change.positionChange()
                                    fingerY = change.position.y
                                    if (!dragging) {
                                        travelled += delta
                                        if (travelled.getDistance() > viewConfiguration.touchSlop) {
                                            dragging = true
                                            dragKey = key
                                            dragOffset = travelled
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    } else {
                                        dragOffset += delta
                                    }
                                    if (dragging) {
                                        change.consume()
                                        onDragOverTaskbar(overTaskbar())
                                    }
                                }
                            } finally {
                                if (dragging && !finished) reset()
                            }
                        }
                    }
            ) {
                androidx.compose.runtime.CompositionLocalProvider(LocalDesktopIconDragging provides isDragging) { tile(key) }
            }
        }
        layout.moreCell?.let { cell ->
            Box(
                Modifier
                    .offset { IntOffset((cell.first * cellWpx).roundToInt(), (cell.second * cellHpx).roundToInt()) }
                    .size(cellWidth, cellHeight)
            ) { moreTile(layout.overflow) }
        }
    }
}
