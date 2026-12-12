package com.folddesk.os.shell

import androidx.compose.foundation.gestures.detectDragGestures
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
                    .pointerInput(key, placed, cols, rows, taskbarTopInWindowPx) {
                        // Finger position in window coordinates (the tile moves with the finger).
                        var fingerY = 0f
                        val slack = 24.dp.toPx()
                        fun overTaskbar(): Boolean =
                            taskbarTopInWindowPx > 0f && (
                                origin.y + baseY + dragOffset.y + fingerY >= taskbarTopInWindowPx - slack ||
                                    origin.y + baseY + dragOffset.y + cellHpx * 0.5f >= taskbarTopInWindowPx
                                )
                        detectDragGestures(
                            onDragStart = { start ->
                                fingerY = start.y
                                dragKey = key
                                dragOffset = Offset.Zero
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragOffset += amount
                                fingerY = change.position.y
                                onDragOverTaskbar(overTaskbar())
                            },
                            onDragEnd = {
                                if (overTaskbar()) {
                                    onDropOnTaskbar(key)
                                } else {
                                    val col = ((baseX + dragOffset.x + cellWpx / 2) / cellWpx).toInt().coerceIn(0, cols - 1)
                                    val row = ((baseY + dragOffset.y + cellHpx / 2) / cellHpx).toInt().coerceIn(0, rows - 1)
                                    val next = DesktopIconPlacement.move(placed, key, col to row)
                                    if (next != placed && (col to row) != layout.moreCell) onPositionsChanged(next)
                                }
                                onDragOverTaskbar(false)
                                dragKey = null
                                dragOffset = Offset.Zero
                            },
                            onDragCancel = {
                                onDragOverTaskbar(false)
                                dragKey = null
                                dragOffset = Offset.Zero
                            }
                        )
                    }
            ) {
                tile(key)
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
