package com.folddesk.os.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopIconPlacementTest {
    @Test
    fun unsavedIconsFillColumnsTopToBottom() {
        val p = DesktopIconPlacement.resolve(listOf("a", "b", "c", "d"), emptyMap(), cols = 3, rows = 3)
        assertEquals(0 to 0, p["a"]); assertEquals(0 to 1, p["b"]); assertEquals(0 to 2, p["c"]); assertEquals(1 to 0, p["d"])
    }

    @Test
    fun savedCellsAreKeptAndOthersSkipThem() {
        val p = DesktopIconPlacement.resolve(listOf("a", "b"), mapOf("b" to (0 to 0)), cols = 2, rows = 2)
        assertEquals(0 to 0, p["b"]); assertEquals(0 to 1, p["a"])
    }

    @Test
    fun savedCellOutsideGridIsReplaced() {
        val p = DesktopIconPlacement.resolve(listOf("a"), mapOf("a" to (9 to 9)), cols = 2, rows = 2)
        assertEquals(0 to 0, p["a"])
    }

    @Test
    fun movingOntoAnIconSwapsThem() {
        val start = mapOf("a" to (0 to 0), "b" to (0 to 1))
        val moved = DesktopIconPlacement.move(start, "a", 0 to 1)
        assertEquals(0 to 1, moved["a"]); assertEquals(0 to 0, moved["b"])
    }

    @Test
    fun movingToFreeCell() {
        val moved = DesktopIconPlacement.move(mapOf("a" to (0 to 0)), "a", 3 to 2)
        assertEquals(3 to 2, moved["a"])
    }

    @Test
    fun moreIconsThanCellsNeverOverlap() {
        // 4 x 5 desktop with 21 icons (the bug: the extra icons were stacked on the last cell).
        val keys = (1..20).map { "app$it" } + "add_app_tile"
        val l = DesktopIconPlacement.layout(keys, emptyMap(), cols = 4, rows = 5, keepVisible = setOf("add_app_tile"))
        assertEquals(3 to 4, l.moreCell)
        assertEquals(19, l.cells.size)                                   // 20 cells, one kept for "More"
        assertEquals(l.cells.size, l.cells.values.toSet().size)          // no two icons share a cell
        assertTrue(l.moreCell !in l.cells.values)
        assertTrue("add_app_tile" in l.cells)                            // Add app always stays visible
        assertEquals(listOf("app19", "app20"), l.overflow)
        assertEquals(keys.toSet(), l.cells.keys + l.overflow)            // nothing lost
    }

    @Test
    fun savedCellOnTheMoreSpotMovesAside() {
        val keys = (1..6).map { "k$it" }
        val l = DesktopIconPlacement.layout(keys, mapOf("k1" to (1 to 1)), cols = 2, rows = 2)
        assertEquals(1 to 1, l.moreCell)
        assertTrue(l.cells["k1"] != (1 to 1))
        assertEquals(3, l.cells.size); assertEquals(3, l.overflow.size)
    }

    @Test
    fun fitsWithoutMoreTile() {
        val l = DesktopIconPlacement.layout(listOf("a", "b"), emptyMap(), cols = 2, rows = 2)
        assertEquals(null, l.moreCell); assertTrue(l.overflow.isEmpty())
    }
}
