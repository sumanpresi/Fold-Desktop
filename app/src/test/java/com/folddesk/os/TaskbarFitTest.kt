package com.folddesk.os

import com.folddesk.os.taskbar.TaskbarLayoutPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pinned apps fill the space the taskbar really has; "^ More" only when they don't fit. */
class TaskbarFitTest {
    @Test fun allFitNoMoreButton() {
        // 5 apps x 44 dp + 4 gaps of 4 dp = 236 dp.
        assertEquals(5, TaskbarLayoutPolicy.visibleAppCount(236f, 44f, 4f, 5))
        assertEquals(5, TaskbarLayoutPolicy.visibleAppCount(300f, 44f, 4f, 5))
    }

    @Test fun tooManyKeepsASlotForMore() {
        // 236 dp fits 5 slots: 4 apps + the "^" button.
        assertEquals(4, TaskbarLayoutPolicy.visibleAppCount(236f, 44f, 4f, 8))
    }

    @Test fun tinyOrBadWidthStillShowsOne() {
        assertEquals(1, TaskbarLayoutPolicy.visibleAppCount(10f, 44f, 4f, 3))
        assertEquals(1, TaskbarLayoutPolicy.visibleAppCount(Float.NaN, 44f, 4f, 3))
        assertEquals(0, TaskbarLayoutPolicy.visibleAppCount(300f, 44f, 4f, 0))
    }
}
