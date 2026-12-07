package com.folddesk.os.shell

import org.junit.Assert.assertEquals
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
}
