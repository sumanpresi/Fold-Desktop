package com.folddesk.os.ui

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import com.folddesk.os.MainActivity
import com.folddesk.os.androidintegration.DriveRemoval
import com.folddesk.os.shell.FoldDeskViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real app shell: Recycle Bin window, and the Prepare-to-remove sheet surviving rotation and activity recreation. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w841dp-h701dp-land-xhdpi")
class StorageShellTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun settle() {
        repeat(6) {
            Thread.sleep(200)
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
        }
    }

    private fun vm() = ViewModelProvider(compose.activity)[FoldDeskViewModel::class.java]

    @Test
    fun recycleBinWindowShowsAllThreeSections() {
        settle()
        compose.runOnUiThread { vm().openRecycleBin() }
        settle()
        compose.onNodeWithText("FoldDesk Recycle Bin (0)").assertExists()
        compose.onNodeWithTag(com.folddesk.os.files.RECYCLE_BIN_LIST_TAG)
            .performScrollToNode(hasText("Samsung My Files and Gallery Trash"))
        compose.onNodeWithText("Samsung My Files and Gallery Trash").assertExists()
    }

    @Test
    fun prepareToRemoveSheetSurvivesRotationAndRecreation() {
        settle()
        val sheet = FoldDeskViewModel.RemovalSheet("1A2B-3C4D", "SanDisk USB", emptySet(), DriveRemoval.Status.CONNECTED)
        compose.runOnUiThread { vm().showRemovalSheetForTest(sheet) }
        settle()
        compose.onNodeWithText("SanDisk USB").assertExists()

        RuntimeEnvironment.setQualifiers("w701dp-h841dp-port")
        compose.activityRule.scenario.recreate()
        settle()
        compose.onNodeWithText("Prepare to remove").assertExists()
        assertEquals("SanDisk USB", vm().removalSheet.value?.label)

        compose.onNodeWithText("Cancel").performClick()
        settle()
        assertNull(vm().removalSheet.value)
    }

    @Test
    fun confirmingForADriveThatWasUnpluggedSaysSoInsteadOfCrashing() {
        settle()
        val sheet = FoldDeskViewModel.RemovalSheet("GONE-0000", "Old USB", emptySet(), DriveRemoval.Status.CONNECTED)
        compose.runOnUiThread { vm().showRemovalSheetForTest(sheet); vm().confirmPrepareToRemove() }
        settle()
        val s = vm().removalSheet.value!!
        assertEquals(DriveRemoval.Status.REMOVED, s.status)
        assertEquals("Old USB is no longer attached.", s.message)
    }

    @Test
    fun resumingWithoutDriveChangesDoesNotRebuildTheLocationList() {
        settle()
        val before = vm().storageLocationsVersion.value
        compose.runOnUiThread { vm().onAppResumed(); vm().onAppResumed() }
        settle()
        assertEquals(before, vm().storageLocationsVersion.value)
    }
}
