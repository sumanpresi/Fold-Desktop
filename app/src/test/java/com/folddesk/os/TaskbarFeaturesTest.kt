package com.folddesk.os

import com.folddesk.os.androidintegration.PopupBounds
import com.folddesk.os.androidintegration.PxBox
import com.folddesk.os.shell.AndroidWidgets
import com.folddesk.os.taskbar.RecentApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Features ported in spirit from farmerbb/Taskbar: window presets, recent apps, Android widgets. */
class TaskbarFeaturesTest {
    private val desk = PxBox(0, 100, 2200, 1660)
    private fun inside(b: PxBox, a: PxBox) = b.left >= a.left && b.top >= a.top && b.right <= a.right && b.bottom <= a.bottom

    @Test fun halvesSplitTheDesktopInTheMiddle() {
        val l = PopupBounds.half(desk, true, 12)
        val r = PopupBounds.half(desk, false, 12)
        assertTrue(inside(l, desk)); assertTrue(inside(r, desk))
        assertTrue(l.right <= 1100 && r.left >= 1100)
        assertEquals(l.height, r.height)
    }

    @Test fun halvesFollowAHalfOpenHinge() {
        val l = PopupBounds.half(desk, true, 12, hingeLeft = 1080, hingeRight = 1120)
        val r = PopupBounds.half(desk, false, 12, hingeLeft = 1080, hingeRight = 1120)
        assertTrue(l.right <= 1080)
        assertTrue(r.left >= 1120)
    }

    @Test fun hingeNearTheEdgeIsIgnored() {
        val l = PopupBounds.half(desk, true, 12, hingeLeft = 50, hingeRight = 60)
        assertTrue(l.right > 1000)
    }

    @Test fun phoneSizeIsPortraitAndFits() {
        val p = PopupBounds.phone(desk, 2.6f)
        assertTrue(inside(p, desk))
        assertTrue(p.height > p.width * 1.8)
        val cover = PxBox(0, 80, 900, 2100)
        assertTrue(inside(PopupBounds.phone(cover, 2.6f), cover))
    }

    @Test fun recentAppsAreNewestFirstWithinTheWindowAndFiltered() {
        val now = 10_000_000L
        val picked = RecentApps.pick(
            lastUsed = listOf("a" to now - 10, "b" to now - 5, "a" to now - 1, "old" to now - 9_000_000, "me" to now, "nolaunch" to now - 2),
            now = now, windowMs = 1_000_000, max = 5, exclude = setOf("me"), launchable = { it != "nolaunch" }
        )
        assertEquals(listOf("a", "b"), picked)
        assertEquals(emptyList<String>(), RecentApps.pick(listOf("a" to now), now, 1000, 0, emptySet()) { true })
        assertEquals(listOf("c"), RecentApps.pick(listOf("c" to now, "d" to now - 1), now, 1000, 1, emptySet()) { true })
    }

    @Test fun widgetIdsParseSafely() {
        assertEquals(listOf(3, 7), AndroidWidgets.parseIds("3, 7,x,3"))
        assertEquals(emptyList<Int>(), AndroidWidgets.parseIds(null))
        assertEquals(emptyList<Int>(), AndroidWidgets.parseIds(""))
    }
}
