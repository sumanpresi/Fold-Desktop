package com.folddesk.os.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.folddesk.os.androidintegration.DriveRemoval
import com.folddesk.os.files.BinRow
import com.folddesk.os.files.MediaRow
import com.folddesk.os.files.RecycleBinActions
import com.folddesk.os.files.RecycleBinContent
import com.folddesk.os.files.RecycleBinUiState
import com.folddesk.os.files.RestoreAvailability
import com.folddesk.os.shell.FoldDeskViewModel
import com.folddesk.os.shell.DirectEjectSetupCard
import com.folddesk.os.shell.PrepareToRemoveCard
import com.folddesk.os.ui.theme.FoldDeskTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Screenshots and behaviour of the "Prepare to remove" sheet and the Recycle Bin at phone (narrow) and
 * unfolded Fold (wide) sizes. Screenshots go to app/build/outputs/screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StorageScreensTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun save(name: String) {
        compose.waitForIdle()
        val dir = File("build/outputs/screenshots").apply { mkdirs() }
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bmp)) }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val confirmSheet = FoldDeskViewModel.RemovalSheet(
        driveId = "1A2B-3C4D", label = "SanDisk USB", aliases = emptySet(),
        status = DriveRemoval.Status.CONNECTED,
        windowsInUse = listOf("Notes.txt (Text Editor)")
    )

    private fun showCard(
        sheet: FoldDeskViewModel.RemovalSheet,
        onConfirm: () -> Unit = {},
        onDismiss: () -> Unit = {},
        onManual: () -> Unit = {},
        onOpenShizuku: () -> Unit = {},
        onSetupDirect: () -> Unit = {}
    ) {
        compose.setContent {
            FoldDeskTheme {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
                    PrepareToRemoveCard(sheet, onConfirm, onDismiss, onManual = onManual, onOpenShizuku = onOpenShizuku, onSetupDirect = onSetupDirect)
                }
            }
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun prepareToRemove_confirm_phone() {
        var confirmed = 0; var cancelled = 0; var manual = 0
        showCard(confirmSheet, { confirmed++ }, { cancelled++ }, onManual = { manual++ })
        compose.onNodeWithText("Prepare to remove").assertExists()
        compose.onNodeWithText("Status: Connected").assertExists()
        compose.onNodeWithText("Save and close these first: Notes.txt (Text Editor).").assertExists()
        save("20_prepare_to_remove_phone")
        compose.onNodeWithText("Eject").assertIsEnabled().performClick()
        compose.onNodeWithText("Open Android storage settings").assertIsEnabled().performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, confirmed); assertEquals(1, cancelled); assertEquals(1, manual)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun directEjectSetup_pairsWithTheTypedCode() {
        var paired: Pair<String, String>? = null; var opened = 0
        compose.setContent {
            FoldDeskTheme {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
                    DirectEjectSetupCard(
                        FoldDeskViewModel.DirectEjectSetup(paired = false, canSwitch = false),
                        onOpenSettings = { opened++ }, onPair = { c, p -> paired = c to p }, onForget = {}, onDismiss = {}
                    )
                }
            }
        }
        compose.onNodeWithText("Pair").assertIsNotEnabled()
        compose.onNodeWithText("6-digit pairing code").performTextInput("12a3456")
        save("26_direct_eject_setup")
        compose.onNodeWithText("Open Wireless debugging").performClick()
        compose.onNodeWithText("Pair").assertIsEnabled().performClick()
        assertEquals(1, opened)
        assertEquals("123456" to "", paired)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun prepareToRemove_offersDirectSetup() {
        var setups = 0
        showCard(confirmSheet.copy(offerDirectSetup = true), onSetupDirect = { setups++ })
        compose.onNodeWithText("Set up eject without Shizuku").performClick()
        assertEquals(1, setups)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun prepareToRemove_ejecting_showsProgressAndNoButtons() {
        showCard(confirmSheet.copy(phase = FoldDeskViewModel.RemovalSheet.Phase.EJECTING, message = "Ejecting SanDisk USB…"))
        compose.onNodeWithText("Ejecting SanDisk USB…").assertExists()
        compose.onNodeWithText("Eject").assertDoesNotExist()
        compose.onNodeWithText("Open Android storage settings").assertDoesNotExist()
        save("24_prepare_to_remove_ejecting")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun prepareToRemove_fallback_offersShizukuAndSettingsAgain() {
        var shizuku = 0; var manual = 0
        showCard(
            confirmSheet.copy(
                phase = FoldDeskViewModel.RemovalSheet.Phase.WAITING_FOR_ANDROID,
                message = DriveRemoval.messageFor(DriveRemoval.Outcome.DRIVE_PAGE, "SanDisk USB"),
                offerShizuku = true
            ),
            onManual = { manual++ }, onOpenShizuku = { shizuku++ }
        )
        compose.onNodeWithText("Open Shizuku").performClick()
        compose.onNodeWithText("Open settings again").performClick()
        assertEquals(1, shizuku); assertEquals(1, manual)
        save("25_prepare_to_remove_fallback")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w841dp-h701dp-land-xhdpi")
    fun prepareToRemove_confirm_unfolded() {
        showCard(confirmSheet.copy(windowsInUse = emptyList()))
        compose.onNodeWithText("Open Android storage settings").assertExists()
        save("21_prepare_to_remove_unfolded")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun prepareToRemove_afterSettings_safeToUnplug() {
        showCard(confirmSheet.copy(
            phase = FoldDeskViewModel.RemovalSheet.Phase.WAITING_FOR_ANDROID,
            status = DriveRemoval.Status.UNMOUNTED,
            message = DriveRemoval.messageFor(DriveRemoval.Outcome.DRIVE_PAGE, "SanDisk USB"),
            windowsInUse = emptyList()
        ))
        compose.onNodeWithText("Status: Unmounted: safe to unplug").assertExists()
        compose.onNodeWithText("SanDisk USB: unmounted: safe to unplug. You can unplug it now.").assertExists()
        compose.onNodeWithText("Done").assertExists()
        save("22_prepare_to_remove_safe_to_unplug")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun prepareToRemove_settingsUnavailable_explainsManualPath() {
        showCard(confirmSheet.copy(
            phase = FoldDeskViewModel.RemovalSheet.Phase.WAITING_FOR_ANDROID,
            message = DriveRemoval.messageFor(DriveRemoval.Outcome.NOT_AVAILABLE, "SanDisk USB"),
            windowsInUse = emptyList()
        ))
        compose.onNodeWithText(DriveRemoval.messageFor(DriveRemoval.Outcome.NOT_AVAILABLE, "SanDisk USB")).assertExists()
        compose.onNodeWithText("Open settings again").assertExists()
        save("23_prepare_to_remove_no_settings")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun prepareToRemove_whileAndroidChecks_buttonIsDisabled() {
        showCard(confirmSheet.copy(status = DriveRemoval.Status.CHECKING))
        compose.onNodeWithText("Open Android storage settings").assertIsNotEnabled()
        compose.onNodeWithText("Eject").assertIsNotEnabled()
    }

    private val binState = RecycleBinUiState(
        rows = listOf(
            BinRow("1", "Budget 2026.xlsx", false, "Phone storage › Documents › Finance", "12 Dec 2026, 21:40", "48.0 KB", RestoreAvailability.READY),
            BinRow("2", "Holiday photos", true, "Phone storage › Pictures", "11 Dec 2026, 18:02", "Folder", RestoreAvailability.FOLDER_MISSING),
            BinRow("3", "Survey map.pdf", false, "SanDisk USB › Reports", "10 Dec 2026, 09:15", "3.2 MB", RestoreAvailability.LOCATION_UNAVAILABLE)
        ),
        selected = setOf("1"),
        retentionDays = 0,
        mediaSupported = true,
        mediaAllowed = true,
        media = listOf(
            MediaRow("m1", "IMG_2041.jpg", "DCIM/Camera", "9 Jan 2027", "2.4 MB", "image/jpeg"),
            MediaRow("m2", "Voice 014.m4a", "Recordings", "2 Jan 2027", "812 KB", "audio/mp4")
        )
    )

    private fun showBin(state: RecycleBinUiState, actions: RecycleBinActions = RecycleBinActions()) {
        compose.setContent { FoldDeskTheme { androidx.compose.material3.Surface { RecycleBinContent(state, actions) } } }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun recycleBin_threeSeparateSections_phone() {
        var emptied = 0; var deleted = 0
        showBin(binState, RecycleBinActions(onEmpty = { emptied++ }, onDeletePermanently = { deleted++ }))
        compose.onNodeWithText("FoldDesk Recycle Bin (3)").assertExists()
        // Each item is exactly one toggle target (TalkBack/keyboard), with its selected state.
        compose.onAllNodes(isToggleable() and hasText("Budget 2026.xlsx", substring = true)).assertCountEquals(1)
        compose.onNode(isToggleable() and hasText("Budget 2026.xlsx", substring = true)).assertIsOn()
        compose.onNode(isToggleable() and hasText("Survey map.pdf", substring = true)).assertIsOff()
        compose.onNodeWithText("Original folder no longer exists").assertExists()
        compose.onNodeWithText("Location not available (drive unplugged or access removed)").assertExists()
        compose.onNodeWithText("1 selected").assertExists()
        save("30_recycle_bin_phone")
        compose.onNodeWithContentDescription("Delete permanently").performClick()
        compose.onNodeWithText("Empty FoldDesk bin").performClick()
        assertEquals(1, deleted); assertEquals(1, emptied)
        val list = compose.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasText("Device media trash (2)"))
        compose.onNodeWithText("Device media trash (2)").assertExists()
        list.performScrollToNode(hasText("Samsung My Files and Gallery Trash"))
        compose.onNodeWithText("Samsung My Files and Gallery Trash").assertExists()
        compose.onNodeWithText("Open My Files Trash").assertExists()
        save("33_recycle_bin_phone_scrolled")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w841dp-h701dp-land-xhdpi")
    fun recycleBin_unfolded() {
        showBin(binState.copy(retentionDays = 30))
        compose.onNodeWithText("Deleted 12 Dec 2026, 21:40").assertExists()
        save("31_recycle_bin_unfolded")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun recycleBin_emptyAndNoMediaPermission() {
        showBin(RecycleBinUiState(mediaAllowed = false))
        compose.onNodeWithText("Nothing here. Files you delete in File Explorer will appear here first.").assertExists()
        compose.onNodeWithText("Allow").assertExists()
        // An empty bin shows no "Select all" or other selection tools that could look tappable but do nothing.
        compose.onNodeWithText("Empty FoldDesk bin").assertDoesNotExist()
        compose.onNodeWithText("Select all").assertDoesNotExist()
        save("32_recycle_bin_empty_phone")
    }
}
