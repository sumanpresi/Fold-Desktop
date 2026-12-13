package com.folddesk.os

import com.folddesk.os.files.ExplorerPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** File Explorer's window title follows the folder it shows (it used to stay "This PC"). */
class ExplorerWindowTitleTest {
    private val docs = "content://com.android.externalstorage.documents/tree/primary%3ADocuments"

    @Test fun phoneFolders() {
        assertEquals("Documents", ExplorerPolicy.windowTitle(docs, emptyList()))
        assertEquals("Imobile", ExplorerPolicy.windowTitle(docs, listOf("Imobile")))
        assertEquals("Reports", ExplorerPolicy.windowTitle(docs, listOf("Imobile", "Reports")))
        assertEquals("Camera", ExplorerPolicy.windowTitle("content://com.android.externalstorage.documents/tree/primary%3ADCIM%2FCamera", emptyList()))
    }

    @Test fun placesInFoldDesk() {
        assertEquals("This PC", ExplorerPolicy.windowTitle(ExplorerPolicy.THIS_PC, emptyList()))
        assertEquals("Phone storage", ExplorerPolicy.windowTitle(ExplorerPolicy.PHONE, emptyList()))
        assertEquals("Recycle Bin", ExplorerPolicy.windowTitle(ExplorerPolicy.RECYCLE, emptyList()))
        assertEquals("Storage", ExplorerPolicy.windowTitle(ExplorerPolicy.STORAGE, emptyList()))
        assertEquals("Downloads", ExplorerPolicy.windowTitle("folddesk:downloads", emptyList()))
    }

    @Test fun cloudFoldersShowNamesNotIds() {
        assertEquals("Google Drive", ExplorerPolicy.windowTitle("gdrive:me@gmail.com", emptyList()))
        assertEquals("Maps 2026", ExplorerPolicy.windowTitle("gdrive:me@gmail.com", listOf("1AbC|Projects", "9xYz|Maps 2026")))
        assertEquals("OneDrive", ExplorerPolicy.windowTitle("onedrive:me@outlook.com", emptyList()))
    }

    @Test fun notNavigatedYetKeepsTheOldTitle() {
        assertNull(ExplorerPolicy.windowTitle(null, emptyList()))
        assertNull(ExplorerPolicy.windowTitle("folddesk:somethingnew", emptyList()))
    }
}
