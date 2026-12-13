package com.folddesk.os

import com.folddesk.os.windowmanager.WindowMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowMotionTest {
    @Test fun openEndsExactlyInPlace() {
        assertEquals(1f, WindowMotion.openAlpha(1f), 0f); assertEquals(1f, WindowMotion.openScale(1f), 0f); assertEquals(0f, WindowMotion.openShiftDp(1f), 0f)
        assertEquals(0f, WindowMotion.openAlpha(0f), 0f); assertTrue(WindowMotion.openScale(0f) in 0.9f..0.99f)
    }

    @Test fun minimizeStartsInPlaceAndEndsGone() {
        assertEquals(1f, WindowMotion.minimizeAlpha(0f), 0f); assertEquals(1f, WindowMotion.minimizeScale(0f), 0f); assertEquals(0f, WindowMotion.minimizeShiftDp(0f), 0f)
        assertEquals(0f, WindowMotion.minimizeAlpha(1f), 0f); assertTrue(WindowMotion.minimizeShiftDp(1f) > 0f)
    }

    @Test fun subtleAndShortAndSafeOutsideRange() {
        assertTrue(WindowMotion.OPEN_MS in 120..250 && WindowMotion.MINIMIZE_MS in 120..250)
        assertEquals(1f, WindowMotion.openAlpha(5f), 0f); assertEquals(0f, WindowMotion.openAlpha(-1f), 0f)
    }
}
