package com.folddesk.os.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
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
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun startButtonOpensStartMenu() {
        settle()
        save("01_desktop")
        compose.onNodeWithContentDescription("Start Menu").performClick()
        settle()
        save("02_start_menu")
        compose.onNodeWithText("FoldDesk Start").assertExists()
    }
}
