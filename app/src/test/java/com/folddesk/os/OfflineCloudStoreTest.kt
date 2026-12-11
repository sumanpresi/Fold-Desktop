package com.folddesk.os

import android.content.Context
import android.net.Uri
import com.folddesk.os.files.CloudDriveApi
import com.folddesk.os.files.OfflineCloudStore
import com.folddesk.os.gdrive.DriveFile
import com.folddesk.os.gdrive.DriveQuota
import com.folddesk.os.gdrive.GoogleDriveClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** "Make available offline" for cloud folders: download, browse offline, update, remove. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineCloudStoreTest {
    private val ctx: Context = RuntimeEnvironment.getApplication()

    /** A tiny fake cloud: folder "P" holds a.txt and sub-folder "S" with b.txt. */
    private class FakeCloud(private val ctx: Context) : CloudDriveApi {
        override val serviceName = "FakeCloud"
        override val trashName = "Trash"
        val tree = mutableMapOf<String, MutableList<DriveFile>>()
        val content = mutableMapOf<String, String>()
        var downloads = 0
        override suspend fun list(account: String, folderId: String, search: String?) = tree[folderId].orEmpty().toList()
        override suspend fun quota(account: String): DriveQuota? = null
        override suspend fun download(account: String, file: DriveFile, onProgress: (Long, Long) -> Unit): Uri {
            downloads++
            val f = File(ctx.cacheDir, "fake-${file.id}").apply { writeText(content.getValue(file.id)) }
            return Uri.fromFile(f)
        }
        override suspend fun rename(account: String, id: String, newName: String) {}
        override suspend fun trash(account: String, id: String) {}
        override suspend fun createFolder(account: String, parentId: String, name: String) {}
    }

    private fun file(id: String, name: String, text: String, modified: Long = 1L) =
        DriveFile(id, name, "text/plain", text.length.toLong(), modified, null)

    private fun folder(id: String, name: String) = DriveFile(id, name, DriveFile.FOLDER_MIME, 0, 1, null)

    private fun syncAndWait(store: OfflineCloudStore, cloud: FakeCloud, item: DriveFile): String {
        val latch = CountDownLatch(1)
        var msg = ""
        store.makeAvailable(cloud, "me@example.com", item) { msg = it; latch.countDown() }
        assertTrue("offline sync timed out", latch.await(20, TimeUnit.SECONDS))
        return msg
    }

    @Test
    fun folderGoesOfflineUpdatesAndIsRemoved() = runBlocking {
        val store = OfflineCloudStore.get(ctx)
        val cloud = FakeCloud(ctx)
        val p = folder("P", "Projects"); val s = folder("S", "Sub")
        cloud.tree["P"] = mutableListOf(s, file("a", "a.txt", "alpha"))
        cloud.tree["S"] = mutableListOf(file("b", "b.txt", "bravo"))
        cloud.content["a"] = "alpha"; cloud.content["b"] = "bravo"

        val msg = syncAndWait(store, cloud, p)
        assertTrue(msg, msg.contains("available offline"))
        val key = { id: String -> store.key("FakeCloud", "me@example.com", id) }

        // Both files (including the one in the sub-folder) are on the phone with the right content.
        assertEquals("alpha", store.copyOf(key("a"))!!.file.readText())
        assertEquals("bravo", store.copyOf(key("b"))!!.file.readText())
        // Folder listings are saved, so the folder can be browsed with no internet.
        assertEquals(listOf("Sub", "a.txt"), store.cachedListing("FakeCloud", "me@example.com", "P")!!.map { it.name })
        assertEquals(listOf("b.txt"), store.cachedListing("FakeCloud", "me@example.com", "S")!!.map { it.name })
        assertTrue(store.offlineKeys.value.containsAll(listOf(key("P"), key("S"), key("a"), key("b"))))
        assertTrue(key("P") in store.rootKeys.value)
        assertEquals("Projects", store.rootNameFor(key("b")))
        assertEquals(listOf("b.txt"), store.searchCached("FakeCloud", "me@example.com", "b.t").map { it.name })

        // Update: unchanged files are not downloaded again; changed ones are; deleted ones disappear.
        val before = cloud.downloads
        cloud.tree["S"] = mutableListOf()                       // b.txt deleted online
        cloud.tree["P"] = mutableListOf(s, file("a", "a.txt", "ALPHA2", modified = 2L))
        cloud.content["a"] = "ALPHA2"
        syncAndWait(store, cloud, p)
        assertEquals(before + 1, cloud.downloads)
        assertEquals("ALPHA2", store.copyOf(key("a"))!!.file.readText())
        assertNull(store.copyOf(key("b")))
        assertTrue(store.root(key("P"))!!.complete)

        // Remove offline copy: files leave the phone, nothing is left marked offline.
        val path = store.copyOf(key("a"))!!.file
        val freed = store.remove(key("P"))
        assertTrue(freed > 0)
        assertFalse(path.exists())
        assertNull(store.copyOf(key("a")))
        assertFalse(key("P") in store.rootKeys.value)
        assertFalse(key("a") in store.offlineKeys.value)
    }

    @Test
    fun safeNamesAndGoogleExportFormats() {
        assertEquals("a_b_c.txt", OfflineCloudStore.safe("a/b:c.txt"))
        assertEquals("file", OfflineCloudStore.safe("   "))
        assertEquals("docx", GoogleDriveClient.exportFormat("application/vnd.google-apps.document")!!.first)
        assertEquals("xlsx", GoogleDriveClient.exportFormat("application/vnd.google-apps.spreadsheet")!!.first)
        assertEquals("pptx", GoogleDriveClient.exportFormat("application/vnd.google-apps.presentation")!!.first)
        assertNull(GoogleDriveClient.exportFormat("application/vnd.google-apps.form"))
        val files = listOf(file("x", "x.txt", "hi", 5L))
        assertEquals(files, OfflineCloudStore.filesOf(OfflineCloudStore.jsonOf(files)))
        assertNotNull(OfflineCloudStore.get(ctx))
    }
}
