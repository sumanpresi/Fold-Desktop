package com.folddesk.os.ui

import androidx.compose.ui.test.onNodeWithTag
import android.graphics.Bitmap
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import com.folddesk.os.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Runs the real app shell (MainActivity + view model + Room + DataStore) on the JVM with Robolectric,
 * taps the taskbar Start button and checks that the Start menu appears. Also writes screenshots to
 * app/build/outputs/screenshots so the look can be compared with the design prototype.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w841dp-h701dp-land-xhdpi")
class ShellScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun settle() {
        repeat(6) {
            Thread.sleep(250)
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
        }
    }

    private fun save(name: String) {
        val dir = File("build/outputs/screenshots").apply { mkdirs() }
        // captureToImage() waits for a frame that never arrives under Robolectric, so draw the window directly.
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bmp)) }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun startButtonOpensStartMenu() {
        settle()
        // The shell style is saved between tests; these check the default FoldDesk look.
        androidx.lifecycle.ViewModelProvider(compose.activity)[com.folddesk.os.shell.FoldDeskViewModel::class.java]
            .let { vm -> compose.runOnUiThread { vm.setShellStyle("folddesk") } }
        settle()
        save("01_desktop")
        compose.onNodeWithContentDescription("Start Menu").performClick()
        settle()
        compose.onNodeWithText("Favourites").assertExists()
        save("02_start_menu")
        compose.onNodeWithText("All apps").performClick()
        settle()
        compose.onNodeWithText("Back").assertExists()
        save("02b_start_all_apps")
    }

    @Test
    fun topBarThemeButtonSwitchesTheme() {
        settle()
        // The shell style is saved between tests; these check the default FoldDesk look.
        androidx.lifecycle.ViewModelProvider(compose.activity)[com.folddesk.os.shell.FoldDeskViewModel::class.java]
            .let { vm -> compose.runOnUiThread { vm.setShellStyle("folddesk") } }
        settle()
        compose.onNodeWithContentDescription("Light mode").performClick()
        settle()
        compose.onNodeWithContentDescription("Dark mode").assertExists()
        save("03_light_mode")
        compose.onNodeWithContentDescription("Dark mode").performClick()
        settle()
        compose.onAllNodesWithContentDescription("Task View")[0].performClick()
        settle()
        compose.onNodeWithContentDescription("Arrange: Grid").performClick()
        settle()
        save("04_after_arrange_grid")
    }

    @Test
    fun taskbarOpensTaskView() {
        settle()
        compose.onAllNodesWithContentDescription("Task View")[0].performClick()
        settle()
        compose.onNodeWithText("New desktop").assertExists()
        save("05_task_view")
    }

    @Test
    fun topBarSearchOpensUniversalSearch() {
        settle()
        compose.onNodeWithContentDescription("Search (Ctrl+Space)").performClick()
        settle()
        compose.onNodeWithText("Search apps, settings, notes, files… or type 12*8").assertExists()
        save("09_universal_search")
    }

    @Test
    fun windows11DarkLook() {
        settle()
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[com.folddesk.os.shell.FoldDeskViewModel::class.java]
        compose.runOnUiThread {
            vm.setShellStyle("windows11")
            vm.windows.value.forEach { vm.closeWindow(it.id) }
        }
        settle()
        save("10_windows11_dark_look")
        compose.onNodeWithText("This PC").assertExists()
        compose.onNodeWithContentDescription("Search").assertExists()
    }

    @Test
    fun windows11FileExplorer() {
        settle()
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[com.folddesk.os.shell.FoldDeskViewModel::class.java]
        compose.runOnUiThread {
            vm.setShellStyle("windows11")
            vm.windows.value.forEach { vm.closeWindow(it.id) }
            vm.openThisPc()
        }
        settle()
        save("11_file_explorer_this_pc")
        compose.onNodeWithContentDescription("Folder Documents").assertExists()
        compose.onNodeWithContentDescription("New").assertExists()
        compose.onNodeWithContentDescription("Sort").assertExists()
        compose.onNodeWithContentDescription("More").assertExists()
        compose.onNodeWithContentDescription("Drive Add cloud account").performScrollTo().assertExists()
        // Add cloud account: only real cloud services, no duplicate Google Drive entries.
        compose.onNodeWithContentDescription("Drive Add cloud account").performClick()
        settle()
        save("16_add_cloud_account")
        compose.onNodeWithContentDescription("Add OneDrive").assertExists()
        compose.onNodeWithContentDescription("Add Google Drive").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        settle()
        // Details view switch now changes This PC too.
        compose.onNodeWithContentDescription("Details view").performClick()
        settle()
        save("17_this_pc_details")
    }

    @Test
    fun windows11StartMenuAndWidgets() {
        settle()
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[com.folddesk.os.shell.FoldDeskViewModel::class.java]
        compose.runOnUiThread {
            vm.setShellStyle("windows11")
            vm.windows.value.forEach { vm.closeWindow(it.id) }
        }
        settle()
        compose.onNodeWithContentDescription("Start Menu").performClick()
        settle()
        save("18_win11_start_menu")
        compose.onNodeWithText("Pinned").assertExists()
        compose.onNodeWithContentDescription("Power").assertExists()
        compose.onNodeWithContentDescription("Start Menu").performClick()
        settle()
        compose.onNodeWithContentDescription("Set weather city", substring = true).performClick()
        settle()
        save("19_win11_widgets")
        compose.onNodeWithText("Widgets").assertExists()
    }

    @Test
    fun windows11QuickSettingsAndNotifications() {
        settle()
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[com.folddesk.os.shell.FoldDeskViewModel::class.java]
        compose.runOnUiThread {
            vm.setShellStyle("windows11")
            vm.windows.value.forEach { vm.closeWindow(it.id) }
        }
        settle()
        compose.onNodeWithContentDescription("Quick settings", substring = true).performClick()
        settle()
        save("12_quick_settings")
        compose.onNodeWithContentDescription("Volume").assertExists()
        compose.onNodeWithContentDescription("Wi-Fi").assertExists()
        compose.onNodeWithContentDescription("Close quick settings").performClick()
        settle()
        compose.onNodeWithContentDescription("Notifications (", substring = true).performClick()
        settle()
        save("13_notifications")
        compose.onNodeWithText("Notifications from other apps").assertExists()
        compose.onNodeWithText("Phone notifications").assertDoesNotExist() // no listener: Play Protect blocks sideloaded apps with one
    }

    @Test
    fun recycleBinOpensInFileExplorer() {
        settle()
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[com.folddesk.os.shell.FoldDeskViewModel::class.java]
        compose.runOnUiThread {
            vm.setShellStyle("windows11")
            vm.windows.value.forEach { vm.closeWindow(it.id) }
            vm.openRecycleBin()
            // Windows open at their normal size now (no auto-tiling); maximize so the whole navigation pane is on screen.
            vm.windows.value.lastOrNull()?.let { vm.toggleMaximizeWindow(it.id) }
        }
        settle()
        save("14_recycle_bin")
        compose.onNodeWithText("Nothing here. Files you delete in File Explorer will appear here first.").assertExists()
        compose.onNodeWithTag(com.folddesk.os.files.RECYCLE_BIN_LIST_TAG).performScrollToNode(androidx.compose.ui.test.hasText("Open Gallery Trash"))
        compose.onNodeWithText("Open Gallery Trash").assertExists()
        compose.onNodeWithContentDescription("Phone storage").performClick()
        settle()
        save("15_phone_storage")
        compose.onNodeWithText("Folders on this phone").assertExists()
    }

    @Test
    fun windows11LightStyle() {
        settle()
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[com.folddesk.os.shell.FoldDeskViewModel::class.java]
        compose.runOnUiThread {
            vm.setShellStyle("win11light")
            vm.pinToTaskbar(com.folddesk.os.launcher.AppRef.Tool(com.folddesk.os.windowmanager.InternalAppType.FILE_MANAGER), 0)
        }
        settle()
        save("06_windows11_light")
        compose.onNodeWithContentDescription("Pinned: File Explorer", substring = true).assertExists()
    }
}

/** The Fold's narrow cover screen: pinned taskbar apps must still be visible. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-port-xhdpi")
class CoverScreenTaskbarTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun pinnedAppsShowOnCoverScreen() {
        repeat(6) { Thread.sleep(250); compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[com.folddesk.os.shell.FoldDeskViewModel::class.java]
        compose.runOnUiThread {
            vm.pinToTaskbar(com.folddesk.os.launcher.AppRef.Tool(com.folddesk.os.windowmanager.InternalAppType.FILE_MANAGER), 0)
        }
        repeat(6) { Thread.sleep(250); compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }
        val dir = File("build/outputs/screenshots").apply { mkdirs() }
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bmp)) }
        File(dir, "07_cover_taskbar.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        compose.onNodeWithContentDescription("Pinned: File Explorer", substring = true).assertExists()
    }

    @Test
    fun manyPinnedAppsGoInMoreAppsPopup() {
        repeat(6) { Thread.sleep(250); compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[com.folddesk.os.shell.FoldDeskViewModel::class.java]
        com.folddesk.os.windowmanager.InternalAppType.values().forEach { t ->
            compose.runOnUiThread { vm.pinToTaskbar(com.folddesk.os.launcher.AppRef.Tool(t)) }
            repeat(2) { Thread.sleep(150); compose.mainClock.advanceTimeBy(300); compose.waitForIdle() }
        }
        repeat(4) { Thread.sleep(250); compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }
        compose.onNodeWithContentDescription("More apps", substring = true).performClick()
        repeat(4) { Thread.sleep(250); compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }
        val dir = File("build/outputs/screenshots").apply { mkdirs() }
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bmp)) }
        File(dir, "08_more_apps.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        compose.onNodeWithText("More apps").assertExists()
    }
}
