package com.folddesk.os

import com.folddesk.os.shell.NotificationPanelLayout
import com.folddesk.os.shell.StatusNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPanelLayoutTest {
    @Test fun widthFitsEveryScreen() {
        assertEquals(400f, NotificationPanelLayout.widthDp(1200f), 0.01f)   // unfolded landscape: capped
        assertEquals(340f, NotificationPanelLayout.widthDp(360f), 0.01f)    // cover screen: full width minus margins
        assertEquals(200f, NotificationPanelLayout.widthDp(220f), 0.01f)    // very narrow resized window: never wider than it
        assertEquals(0f, NotificationPanelLayout.widthDp(10f), 0.01f)
    }

    @Test fun heightNeverExceedsTheDesk() {
        assertEquals(640f, NotificationPanelLayout.maxHeightDp(1000f), 0.01f)
        assertEquals(300f, NotificationPanelLayout.maxHeightDp(320f), 0.01f)
        assertTrue(NotificationPanelLayout.maxHeightDp(5f) >= 0f)
    }

    @Test fun messageIdsAreUniqueEvenInTheSameMillisecond() {
        val ids = (1..1000).map { StatusNotification(message = "m", timestamp = "t").id }
        assertEquals(1000, ids.toSet().size)
    }
}
