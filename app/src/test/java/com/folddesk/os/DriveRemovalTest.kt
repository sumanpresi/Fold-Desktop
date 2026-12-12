package com.folddesk.os

import com.folddesk.os.androidintegration.DriveRemoval
import com.folddesk.os.androidintegration.DriveRemoval.Outcome
import com.folddesk.os.androidintegration.DriveRemoval.SettingsTarget
import com.folddesk.os.androidintegration.DriveRemoval.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveRemovalTest {

    @Test
    fun volumeStatesMapToUserStatus() {
        assertEquals(Status.CONNECTED, DriveRemoval.statusFor("mounted"))
        assertEquals(Status.CONNECTED_READ_ONLY, DriveRemoval.statusFor("mounted_ro"))
        assertEquals(Status.CHECKING, DriveRemoval.statusFor("checking"))
        assertEquals(Status.UNMOUNTING, DriveRemoval.statusFor("ejecting"))
        assertEquals(Status.UNMOUNTED, DriveRemoval.statusFor("unmounted"))
        assertEquals(Status.REMOVED, DriveRemoval.statusFor("removed"))
        assertEquals(Status.REMOVED, DriveRemoval.statusFor("bad_removal"))
        assertEquals(Status.REMOVED, DriveRemoval.statusFor(null))
        assertEquals(Status.UNREADABLE, DriveRemoval.statusFor("unmountable"))
        assertEquals(Status.UNKNOWN, DriveRemoval.statusFor("something_new"))
    }

    @Test
    fun onlyUnmountedOrRemovedIsSafeToUnplug() {
        assertTrue(Status.UNMOUNTED.safeToUnplug)
        assertTrue(Status.REMOVED.safeToUnplug)
        assertFalse(Status.CONNECTED.safeToUnplug)
        assertFalse(Status.UNMOUNTING.safeToUnplug)
        assertFalse(Status.UNKNOWN.safeToUnplug)
    }

    @Test
    fun rootIdsSkipPhoneStorageAndDuplicates() {
        val ids = DriveRemoval.rootIds("1A2B-3C4D", "1a2b-3c4d", listOf("1A2B-3C4D", "primary", ""))
        assertEquals(listOf("1A2B-3C4D", "1a2b-3c4d"), ids)
    }

    @Test
    fun drivePageIsTriedFirstThenGeneralPages() {
        val targets = DriveRemoval.settingsTargets(listOf("ABCD-1234"))
        assertEquals(SettingsTarget.DriveRoot("ABCD-1234"), targets.first())
        assertEquals(SettingsTarget.Action(DriveRemoval.SETTINGS_MAIN), targets.last())
    }

    @Test
    fun outcomeIsDrivePageWhenTheDrivesOwnPageOpens() {
        val tried = mutableListOf<SettingsTarget>()
        val out = DriveRemoval.openFirst(DriveRemoval.settingsTargets(listOf("A", "B"))) { tried += it; it == SettingsTarget.DriveRoot("B") }
        assertEquals(Outcome.DRIVE_PAGE, out)
        assertEquals(listOf<SettingsTarget>(SettingsTarget.DriveRoot("A"), SettingsTarget.DriveRoot("B")), tried)
    }

    @Test
    fun fallsBackToGeneralSettingsWhenNoDrivePageExists() {
        val out = DriveRemoval.openFirst(DriveRemoval.settingsTargets(listOf("A"))) { it is SettingsTarget.Action }
        assertEquals(Outcome.GENERAL_PAGE, out)
    }

    @Test
    fun launchErrorsAreTreatedAsNotOpenedAndEndInAnExplanation() {
        val out = DriveRemoval.openFirst(DriveRemoval.settingsTargets(listOf("A"))) { throw SecurityException("blocked") }
        assertEquals(Outcome.NOT_AVAILABLE, out)
        assertTrue(DriveRemoval.messageFor(out, "USB drive").contains("Unmount"))
        assertTrue(DriveRemoval.messageFor(out, "USB drive").contains("USB drive"))
    }

    @Test
    fun recognisesFilesAndFoldersOnTheDrive() {
        val ids = listOf("1A2B-3C4D")
        assertTrue(DriveRemoval.uriIsOnVolume("content://com.android.externalstorage.documents/tree/1A2B-3C4D%3A", ids))
        assertTrue(DriveRemoval.uriIsOnVolume("content://com.android.externalstorage.documents/tree/1A2B-3C4D%3APhotos/document/1A2B-3C4D%3APhotos%2Fa.jpg", ids))
        assertFalse(DriveRemoval.uriIsOnVolume("content://com.android.externalstorage.documents/tree/primary%3ADownload", ids))
        assertFalse(DriveRemoval.uriIsOnVolume("content://com.google.android.apps.docs.storage/document/1A2B-3C4D%3Ax", ids))
        assertFalse(DriveRemoval.uriIsOnVolume(null, ids))
    }
}
