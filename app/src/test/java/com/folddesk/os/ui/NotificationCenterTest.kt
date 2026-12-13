package com.folddesk.os.ui

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.folddesk.os.MainActivity
import com.folddesk.os.shell.FoldDeskViewModel
import com.folddesk.os.shell.NOTIFICATION_PANEL_TAG
import com.folddesk.os.shell.NOTIFICATION_SCRIM_TAG
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The taskbar bell's notification center, in the real app shell (Robolectric, simulated screens; not a device).
 * The same checks run on several screen sizes and in right-to-left layout (subclasses below).
 */
abstract class NotificationCenterChecks(private val screenName: String) {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun settle() = repeat(6) { Thread.sleep(200); compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }
    private fun vm() = ViewModelProvider(compose.activity)[FoldDeskViewModel::class.java]
    private fun tray(): SemanticsNodeInteraction = compose.onNodeWithContentDescription("Notifications (", substring = true)
    private fun panelCount() = compose.onAllNodesWithTag(NOTIFICATION_PANEL_TAG)

    private fun save(name: String) {
        val dir = File("build/outputs/screenshots").apply { mkdirs() }
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bmp)) }
        File(dir, "notif_${screenName}_$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun startClean() {
        settle()
        compose.runOnUiThread { vm().windows.value.forEach { vm().closeWindow(it.id) } }
        settle()
        // The bell must be fully on screen to be tapped.
        val root = compose.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().boundsInRoot
        val b = tray().fetchSemanticsNode().boundsInRoot
        assertTrue("tray $b must be inside the screen $root", b.left >= root.left - 1f && b.right <= root.right + 1f && b.bottom <= root.bottom + 1f)
    }

    @Test
    fun diagnosticSemanticClickOpensPanel() {
        startClean()
        val root = compose.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().boundsInRoot
        val b = tray().fetchSemanticsNode().boundsInRoot
        val c = b.center
        val over = compose.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()
            .filter { it.boundsInRoot.contains(c) }
            .map { n -> (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString()
                ?: n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString() ?: "?") + "@" + n.boundsInRoot }
        assertTrue("clickables at the tray's centre: $over", over.size == 1)
        tray().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle()
        val n = panelCount().fetchSemanticsNodes().size
        assertTrue("semantic click: panels=$n tray=$b root=$root", n == 1)
    }

    @Test
    fun bellOpensAndClosesThePanel() {
        startClean()
        panelCount().assertCountEquals(0)
        tray().performClick(); settle()
        compose.onNodeWithTag(NOTIFICATION_PANEL_TAG).assertExists()
        save("open")
        tray().performClick(); settle()
        panelCount().assertCountEquals(0)
    }

    @Test
    fun panelSitsAtThePhysicalBottomRightAboveTheTaskbar() {
        startClean()
        tray().performClick(); settle()
        val root = compose.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().boundsInRoot
        val panel = compose.onNodeWithTag(NOTIFICATION_PANEL_TAG).fetchSemanticsNode().boundsInRoot
        val trayTop = tray().fetchSemanticsNode().boundsInRoot.top
        val slack = with(compose.density) { 24.dp.toPx() }
        assertTrue("panel right edge ${panel.right} should be at the screen's right ${root.right}", panel.right >= root.right - slack)
        assertTrue("panel should be in the right half (left ${panel.left}, width ${root.width})", panel.center.x > root.center.x || panel.width > root.width * 0.8f)
        assertTrue("panel bottom ${panel.bottom} should be above the taskbar (tray top $trayTop)", panel.bottom <= trayTop + 1f)
        assertTrue("panel top ${panel.top} should be on screen", panel.top >= root.top)
    }

    @Test
    fun outsideTapAndBackClose() {
        startClean()
        tray().performClick(); settle()
        compose.onNodeWithTag(NOTIFICATION_SCRIM_TAG).performTouchInput { click(Offset(4f, 4f)) }
        settle()
        panelCount().assertCountEquals(0)

        tray().performClick(); settle()
        compose.onNodeWithTag(NOTIFICATION_PANEL_TAG).assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        panelCount().assertCountEquals(0)
    }

    @Test
    fun badgeFollowsMessagesAndDismissAndClearAllWork() {
        startClean()
        compose.runOnUiThread { vm().clearNotifications(); vm().pushNotification("Test message one") }
        settle()
        tray().assertExists()
        compose.onNodeWithContentDescription("Notifications (${vm().notifications.value.size})", substring = true).assertExists()
        tray().performClick(); settle()
        compose.onNodeWithText("Test message one").assertExists()
        compose.onNodeWithContentDescription("Dismiss: Test message one").performClick(); settle()
        assertTrue(vm().notifications.value.none { it.message == "Test message one" })
        compose.onNodeWithContentDescription("Notifications (${vm().notifications.value.size})", substring = true).assertExists()

        compose.runOnUiThread { vm().pushNotification("Second"); vm().pushNotification("Third") }
        settle()
        compose.onNodeWithText("Clear all").performClick(); settle()
        assertTrue(vm().notifications.value.isEmpty())
        compose.onNodeWithContentDescription("Notifications (0)", substring = true).assertExists()
        compose.onNodeWithText("No new messages.").assertExists()
    }

    @Test
    fun explainsWherePhoneNotificationsAre() {
        startClean()
        compose.runOnUiThread { vm().clearNotifications() }
        tray().performClick(); settle()
        compose.onNodeWithText("Notifications from other apps").assertExists()
        compose.onNodeWithText("swipe down from the top edge", substring = true).assertExists()
        save("empty")
    }

    @Test
    fun manyMessagesScrollInsteadOfLeavingTheScreen() {
        startClean()
        compose.runOnUiThread { repeat(25) { i -> vm().pushNotification("Message number $i with some longer text to wrap") } }
        settle()
        tray().performClick(); settle()
        val root = compose.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().boundsInRoot
        val panel = compose.onNodeWithTag(NOTIFICATION_PANEL_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("panel must stay on screen with many messages", panel.top >= root.top && panel.bottom <= root.bottom)
        save("many")
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w841dp-h701dp-land-xhdpi")
class NotificationCenterUnfoldedLandscapeTest : NotificationCenterChecks("unfolded_land")

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w701dp-h841dp-port-xhdpi")
class NotificationCenterUnfoldedPortraitTest : NotificationCenterChecks("unfolded_port")

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-port-xhdpi")
class NotificationCenterCoverScreenTest : NotificationCenterChecks("cover")

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ldrtl-w841dp-h701dp-land-xhdpi")
class NotificationCenterRtlTest : NotificationCenterChecks("rtl")
