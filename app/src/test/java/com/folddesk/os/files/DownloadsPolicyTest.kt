package com.folddesk.os.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadsPolicyTest {
    private val sub = "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FDownload_Windows"
    private val nested = "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FWork%2FPDFs"
    private val docs = "content://com.android.externalstorage.documents/tree/primary%3ADocuments"
    private val sd = "content://com.android.externalstorage.documents/tree/1234-ABCD%3ADownload%2FX"
    private val other = "content://com.google.android.apps.docs.storage/tree/primary%3ADownload%2FY"

    @Test fun treeDocIdDecodes() {
        assertEquals("primary:Download/Download_Windows", DownloadsPolicy.treeDocId(sub))
        assertNull(DownloadsPolicy.treeDocId("folddesk:thispc"))
    }

    @Test fun onlyFoldersInsidePhoneDownloadAreListed() {
        val list = DownloadsPolicy.subfoldersOf(listOf(docs, sub, nested, sd, other, sub))
        assertEquals(listOf("Download_Windows", "Work/PDFs"), list.map { it.label })
        assertEquals(sub, list.first().treeUri)
    }

    @Test fun folderLabels() {
        assertEquals("Download", DownloadsPolicy.folderLabel("Download/"))
        assertEquals("Download", DownloadsPolicy.folderLabel(null))
        assertEquals("Telegram", DownloadsPolicy.folderLabel("Download/Telegram/"))
    }
}
