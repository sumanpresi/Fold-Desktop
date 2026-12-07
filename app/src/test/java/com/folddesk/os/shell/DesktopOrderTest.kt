package com.folddesk.os.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopOrderTest {
    @Test
    fun savedOrderWinsAndNewDesktopsGoLast() {
        val r = DesktopOrder.apply(listOf("a", "b", "c", "d"), "c,a") { it }
        assertEquals(listOf("c", "a", "b", "d"), r)
    }

    @Test
    fun moveLeftRightAndClamp() {
        assertEquals(listOf("b", "a", "c"), DesktopOrder.move(listOf("a", "b", "c"), "b", -1))
        assertEquals(listOf("a", "c", "b"), DesktopOrder.move(listOf("a", "b", "c"), "b", 5))
        assertEquals(listOf("a", "b", "c"), DesktopOrder.move(listOf("a", "b", "c"), "a", -1))
    }
}
