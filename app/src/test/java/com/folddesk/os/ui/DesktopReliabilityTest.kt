package com.folddesk.os.ui

import android.view.KeyEvent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import com.folddesk.os.MainActivity
import com.folddesk.os.shell.FoldDeskViewModel
import com.folddesk.os.shell.NOTIFICATION_PANEL_TAG
import com.folddesk.os.shell.ShellKeyRouter
import com.folddesk.os.windowmanager.InternalAppType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 1 desktop reliability, on the real shell (Robolectric, simulated screens; not a device):
 * keyboard shortcuts with and without focus, Escape, Show desktop, Alt+F4, dragging a maximized window,
 * and windows surviving rotation / activity recreation.
 */
abstract class DesktopReliabilityChecks {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun settle() = repeat(6) { Thread.sleep(200); compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }
    private fun vm() = ViewModelProvider(compose.activity)[FoldDeskViewModel::class.java]

    private fun key(code: Int, meta: Int = 0): Boolean {
        var handled = false
        compose.runOnUiThread {
            val now = android.os.SystemClock.uptimeMillis()
            handled = compose.activity.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta))
            compose.activity.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta))
        }
        settle()
        return handled
    }
    private val win = KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON
    private val alt = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON

    private fun clean() {
        settle()
        compose.runOnUiThread { vm().windows.value.forEach { vm().closeWindow(it.id) }; vm().clearNotifications() }
        settle()
    }

    @Test
    fun shellRegistersItsShortcutsForUnfocusedKeys() {
        clean()
        assertNotNull("the shell must give MainActivity its shortcut handler", ShellKeyRouter.handler)
    }

    @Test
    fun escapeIsLeftForAppsWhenNothingIsOpen() {
        clean()
        var handled = true
        compose.runOnUiThread {
            val now = android.os.SystemClock.uptimeMillis()
            handled = ShellKeyRouter.handle(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE, 0))
        }
        assertFalse("Escape with nothing open must not be swallowed", handled)
    }

    @Test
    fun escapeClosesTheNotificationCenter() {
        clean()
        compose.onNodeWithContentDescription("Notifications (", substring = true).performClick(); settle()
        compose.onAllNodesWithTag(NOTIFICATION_PANEL_TAG).assertCountEquals(1)
        assertTrue(key(KeyEvent.KEYCODE_ESCAPE))
        compose.onAllNodesWithTag(NOTIFICATION_PANEL_TAG).assertCountEquals(0)
    }

    @Test
    fun winDHidesAllWindowsAndBringsThemBackInOrder() {
        clean()
        compose.runOnUiThread { vm().openWindow(InternalAppType.NOTES); vm().openWindow(InternalAppType.TASKS) }
        settle()
        val before = vm().windows.value.filter { !it.isMinimized }.sortedBy { it.zIndex }.map { it.id }
        assertTrue(before.isNotEmpty())
        key(KeyEvent.KEYCODE_D, win)
        assertTrue(vm().windows.value.all { it.isMinimized })
        key(KeyEvent.KEYCODE_D, win)
        val after = vm().windows.value.filter { !it.isMinimized }.sortedBy { it.zIndex }.map { it.id }
        assertEquals(before, after)
    }

    @Test
    fun altF4ClosesTheActiveWindowAndWinEOpensFileExplorer() {
        clean()
        key(KeyEvent.KEYCODE_E, win)
        assertTrue(vm().windows.value.any { it.appType == InternalAppType.FILE_MANAGER })
        val n = vm().windows.value.size
        assertTrue(key(KeyEvent.KEYCODE_F4, alt))
        assertEquals(n - 1, vm().windows.value.size)
        assertFalse("Alt+F4 with no window must not be swallowed", key(KeyEvent.KEYCODE_F4, alt))
    }

    @Test
    fun draggingAMaximizedWindowRestoresItUnderThePointer() {
        clean()
        compose.runOnUiThread { vm().openWindow(InternalAppType.NOTES) }
        settle()
        val id = vm().windows.value.last().id
        compose.runOnUiThread { vm().toggleMaximizeWindow(id) }
        settle()
        val maxed = vm().windows.value.first { it.id == id }
        assertTrue(maxed.isMaximized)
        val grabX = maxed.rect.width * 0.8f
        compose.runOnUiThread { vm().beginMoveWindow(id, grabX, 10f) }
        settle()
        val w = vm().windows.value.first { it.id == id }
        assertFalse(w.isMaximized)
        assertTrue("pointer x $grabX must be over the restored window ${w.rect}", grabX >= w.rect.x && grabX <= w.rect.x + w.rect.width)
    }

    @Test
    fun windowsSurviveRotationAndRecreation() {
        clean()
        compose.runOnUiThread { vm().openWindow(InternalAppType.NOTES); vm().openWindow(InternalAppType.SETTINGS) }
        settle()
        val id = vm().windows.value.last().id
        compose.runOnUiThread { vm().toggleMaximizeWindow(id) }
        settle()
        val before = vm().windows.value.map { it.id to it.isMaximized }.toSet()
        RuntimeEnvironment.setQualifiers(if (compose.activity.resources.configuration.orientation == 2) "port" else "land")
        compose.activityRule.scenario.recreate()
        settle()
        val after = vm().windows.value.map { it.id to it.isMaximized }.toSet()
        assertEquals(before, after)
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w841dp-h701dp-land-xhdpi")
class DesktopReliabilityUnfoldedTest : DesktopReliabilityChecks()

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-port-xhdpi")
class DesktopReliabilityCoverTest : DesktopReliabilityChecks()
