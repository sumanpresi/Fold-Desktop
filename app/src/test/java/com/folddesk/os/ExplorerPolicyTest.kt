package com.folddesk.os

import android.net.Uri
import com.folddesk.os.files.ExplorerPolicy
import com.folddesk.os.files.ExplorerSortField
import com.folddesk.os.files.SafFileItem
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExplorerPolicyTest {
    private fun item(name: String, dir: Boolean = false, size: Long = 0, date: Long = 0) =
        SafFileItem(Uri.parse("content://x/$name"), name, dir, if (dir) "vnd.android.document/directory" else "text/plain", size, date)

    private val items = listOf(
        item("b.txt", size = 5000, date = 3),
        item("Zeta", dir = true, date = 1),
        item("a.pdf", size = 10, date = 2),
        item("alpha", dir = true, date = 9)
    )

    @Test fun foldersAlwaysFirstThenName() {
        assertEquals(listOf("alpha", "Zeta", "a.pdf", "b.txt"), ExplorerPolicy.sort(items, ExplorerSortField.NAME, true).map { it.name })
        assertEquals(listOf("Zeta", "alpha", "b.txt", "a.pdf"), ExplorerPolicy.sort(items, ExplorerSortField.NAME, false).map { it.name })
    }

    @Test fun sortBySizeAndDate() {
        assertEquals(listOf("a.pdf", "b.txt"), ExplorerPolicy.sort(items, ExplorerSortField.SIZE, true).filter { !it.isDirectory }.map { it.name })
        assertEquals(listOf("alpha", "Zeta"), ExplorerPolicy.sort(items, ExplorerSortField.DATE, false).filter { it.isDirectory }.map { it.name })
    }

    @Test fun windowsStyleSizesAndTypes() {
        assertEquals("1 KB", ExplorerPolicy.formatSize(item("x", size = 10)))
        assertEquals("5 KB", ExplorerPolicy.formatSize(item("x", size = 5000)))
        assertEquals("", ExplorerPolicy.formatSize(item("d", dir = true)))
        assertEquals("PDF Document", ExplorerPolicy.typeOf(item("r.PDF")))
        assertEquals("File folder", ExplorerPolicy.typeOf(item("d", dir = true)))
        assertEquals("Text Document", ExplorerPolicy.typeOf(item("n.txt")))
    }

    @Test fun cloudProvidersInstalledFirstThenGetApp() {
        val list = com.folddesk.os.files.CloudProviders.merge(listOf("com.example.cloud", "com.microsoft.skydrive")) { if (it == "com.example.cloud") "Acme Cloud" else null }
        assertEquals("OneDrive", list[0].name)
        assertEquals("Acme Cloud", list[1].name)
        assertEquals(true, list[1].installed)
        assertEquals("Google Drive", list[2].name)
        assertEquals(false, list[2].installed)
    }
}
