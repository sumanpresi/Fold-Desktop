package com.folddesk.os

import com.folddesk.os.files.BinFile
import com.folddesk.os.files.RecycleBinCore
import com.folddesk.os.files.RecycleFileOps
import com.folddesk.os.files.RecycleIndexStore
import com.folddesk.os.files.RecyclePolicy
import com.folddesk.os.files.RestoreAvailability
import com.folddesk.os.files.RestoreResult
import com.folddesk.os.files.RestoreTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Recycle Bin behaviour against an in-memory file system: paths like "root/Docs/a.txt", the bin folder is
 * "root/.FoldDesk Recycle Bin". Locations can be made unavailable (drive unplugged) and operations made to fail.
 */
class RecycleBinCoreTest {

    private class MemoryStore : RecycleIndexStore {
        var text: String? = null
        override fun read() = text
        override fun write(text: String) { this.text = text }
    }

    private class MemoryFs : RecycleFileOps {
        val files = sortedSetOf<String>()          // full paths of files and folders
        val dirs = mutableSetOf<String>()
        val unavailableRoots = mutableSetOf<String>()
        var failMoves = false
        var failDeletes = false
        var crashAfterMoveIntoBin = false

        fun addFile(path: String) { files += path; var p = path.substringBeforeLast('/', ""); while (p.isNotEmpty()) { dirs += p; files += p; p = p.substringBeforeLast('/', "") } }
        fun addDir(path: String) { addFile(path); dirs += path }
        private fun rootOf(path: String) = path.substringBefore('/')

        override fun locationAvailable(rootUri: String) = rootUri !in unavailableRoots && rootUri in dirs
        override fun itemExists(uri: String) = uri in files && rootOf(uri) !in unavailableRoots
        override fun binFolder(rootUri: String, create: Boolean): String? {
            val p = "$rootUri/${BIN}"
            if (p in dirs) return p
            if (!create) return null
            addDir(p); return p
        }
        override fun folder(rootUri: String, segments: List<String>, create: Boolean): String? {
            var p = rootUri
            if (p !in dirs) return null
            for (s in segments) {
                p = "$p/$s"
                if (p !in dirs) { if (create) addDir(p) else return null }
            }
            return p
        }
        override fun nameTaken(folderUri: String, name: String) = "$folderUri/$name" in files
        override fun moveIntoBin(itemUri: String, itemName: String, parentUri: String, binFolderUri: String, binName: String): String? {
            if (failMoves || itemUri !in files) return null
            val dest = "$binFolderUri/$binName"
            movePath(itemUri, dest)
            if (crashAfterMoveIntoBin) throw IllegalStateException("process killed")
            return dest
        }
        override fun moveOutOfBin(binItemUri: String, binFolderUri: String, destFolderUri: String, finalName: String): Boolean {
            if (failMoves || binItemUri !in files) return false
            movePath(binItemUri, "$destFolderUri/$finalName"); return true
        }
        override fun delete(uri: String): Boolean {
            if (failDeletes) return false
            val removed = files.filter { it == uri || it.startsWith("$uri/") }
            files.removeAll(removed.toSet()); dirs.removeAll(removed.toSet())
            return removed.isNotEmpty()
        }
        override fun listBin(binFolderUri: String) = files.filter { it.startsWith("$binFolderUri/") && !it.removePrefix("$binFolderUri/").contains('/') }
            .map { BinFile(it, it.substringAfterLast('/'), it in dirs, 10) }
        private fun movePath(from: String, to: String) {
            val moving = files.filter { it == from || it.startsWith("$from/") }
            moving.forEach { old -> val nw = to + old.removePrefix(from); files -= old; files += nw; if (old in dirs) { dirs -= old; dirs += nw } }
        }
        companion object { const val BIN = ".FoldDesk Recycle Bin" }
    }

    private var clock = 1_000_000L
    private val fs = MemoryFs().apply { addDir("phone"); addFile("phone/Docs/a.txt"); addFile("phone/Docs/b.txt") }
    private val store = MemoryStore()
    private fun bin() = RecycleBinCore(store, fs) { clock }

    private fun recycle(path: String, core: RecycleBinCore = bin()): Boolean {
        val segs = path.substringAfter('/').split('/').dropLast(1)
        return core.recycle(path, path.substringAfterLast('/'), false, 10, "phone", segs, path.substringBeforeLast('/'))
    }

    @Test
    fun deleteGoesToTheBinAndRestoreBringsItBack() {
        val core = bin()
        assertTrue(recycle("phone/Docs/a.txt", core))
        assertFalse("phone/Docs/a.txt" in fs.files)
        val listed = core.list()
        assertEquals(1, listed.size)
        assertEquals("a.txt", listed[0].entry.name)
        assertEquals(listOf("Docs"), listed[0].entry.segments)
        assertEquals(RestoreAvailability.READY, listed[0].availability)

        val r = core.restore(listed[0].entry)
        assertEquals(RestoreResult.Restored("a.txt", renamed = false), r)
        assertTrue("phone/Docs/a.txt" in fs.files)
        assertTrue(core.list().isEmpty())
    }

    @Test
    fun restoreNeverOverwritesAFileWithTheSameName() {
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        fs.addFile("phone/Docs/a.txt") // a new a.txt was created meanwhile
        val r = core.restore(core.list()[0].entry)
        assertEquals(RestoreResult.Restored("a (restored).txt", renamed = true), r)
        assertTrue("phone/Docs/a.txt" in fs.files && "phone/Docs/a (restored).txt" in fs.files)
    }

    @Test
    fun restoreNamesKeepCountingAndFoldersKeepDots() {
        val taken = setOf("Report.pdf", "Report (restored).pdf")
        assertEquals("Report (restored 2).pdf", RecyclePolicy.restoreName("Report.pdf", false) { it in taken })
        assertEquals("v1.2 (restored)", RecyclePolicy.restoreName("v1.2", true) { it == "v1.2" })
    }

    @Test
    fun missingOriginalFolderAsksWhereToRestore() {
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        fs.delete("phone/Docs")
        val l = core.list().single()
        assertEquals(RestoreAvailability.FOLDER_MISSING, l.availability)
        assertEquals(RestoreResult.FolderMissing, core.restore(l.entry))
        // Option 1: recreate the folder.
        assertEquals(RestoreResult.Restored("a.txt", false), core.restore(l.entry, RestoreTarget.RECREATE_ORIGINAL))
        assertTrue("phone/Docs/a.txt" in fs.files)
    }

    @Test
    fun missingOriginalFolderCanRestoreToTheTopOfTheLocation() {
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        fs.delete("phone/Docs")
        val e = core.list().single().entry
        assertEquals(RestoreResult.Restored("a.txt", false), core.restore(e, RestoreTarget.TOP_OF_LOCATION))
        assertTrue("phone/a.txt" in fs.files)
    }

    @Test
    fun deletePermanentlyRemovesOnlyThatItem() {
        val core = bin()
        recycle("phone/Docs/a.txt", core); clock += 1; recycle("phone/Docs/b.txt", core)
        val a = core.list().first { it.entry.name == "a.txt" }.entry
        assertTrue(core.deleteForever(a))
        assertEquals(listOf("b.txt"), core.list().map { it.entry.name })
        assertFalse(fs.files.any { it.endsWith("_a.txt") })
    }

    @Test
    fun emptyBinDeletesFoldDeskItemsAndKeepsUnreachableOnes() {
        fs.addDir("usb"); fs.addFile("usb/x.jpg")
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        core.recycle("usb/x.jpg", "x.jpg", false, 10, "usb", emptyList(), "usb")
        fs.unavailableRoots += "usb" // drive unplugged
        val r = core.emptyAll()
        assertEquals(1, r.deleted); assertEquals(0, r.failed); assertEquals(1, r.unavailable)
        val left = core.list()
        assertEquals(listOf("x.jpg"), left.map { it.entry.name })
        assertEquals(RestoreAvailability.LOCATION_UNAVAILABLE, left[0].availability)
    }

    @Test
    fun unpluggedDriveItemsAreKeptAndComeBackWhenItReturns() {
        fs.addDir("usb"); fs.addFile("usb/x.jpg")
        val core = bin()
        core.recycle("usb/x.jpg", "x.jpg", false, 10, "usb", emptyList(), "usb")
        fs.unavailableRoots += "usb"
        assertEquals(RestoreAvailability.LOCATION_UNAVAILABLE, core.list().single().availability)
        assertEquals(RestoreResult.LocationUnavailable, core.restore(core.list().single().entry))
        assertFalse(core.deleteForever(core.list().single().entry))
        fs.unavailableRoots -= "usb"
        assertEquals(RestoreAvailability.READY, core.list().single().availability)
    }

    @Test
    fun expiredItemsAreCleanedUpOnlyWhenARetentionIsSet() {
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        clock += 31 * RecyclePolicy.DAY_MS
        recycle("phone/Docs/b.txt", core)
        assertEquals(0, core.purgeExpired(null))
        assertEquals(0, core.purgeExpired(0))
        assertEquals(2, core.list().size)
        assertEquals(1, core.purgeExpired(30))
        assertEquals(listOf("b.txt"), core.list().map { it.entry.name })
    }

    @Test
    fun failuresLeaveEverythingAsItWas() {
        val core = bin()
        fs.failMoves = true
        assertFalse(recycle("phone/Docs/a.txt", core))
        assertTrue("phone/Docs/a.txt" in fs.files)
        assertTrue(core.list().isEmpty())
        fs.failMoves = false
        recycle("phone/Docs/a.txt", core)
        val e = core.list().single().entry
        fs.failMoves = true
        assertTrue(core.restore(e) is RestoreResult.Failed)
        fs.failDeletes = true
        assertFalse(core.deleteForever(e))
        assertEquals(1, core.list().size) // still listed, still restorable later
    }

    @Test
    fun itemMovedButNotIndexedBeforeAProcessDeathIsRecovered() {
        fs.crashAfterMoveIntoBin = true
        runCatching { recycle("phone/Docs/a.txt") }
        fs.crashAfterMoveIntoBin = false
        // A fresh bin (new process) reading the same index finds the file in the bin folder.
        val listed = RecycleBinCore(store, fs) { clock }.list()
        assertEquals(1, listed.size)
        assertEquals("a.txt", listed[0].entry.name)
        assertEquals(clock, listed[0].entry.deletedAt)
        assertTrue(RecycleBinCore(store, fs) { clock }.restore(listed[0].entry, RestoreTarget.TOP_OF_LOCATION) is RestoreResult.Restored)
    }

    @Test
    fun indexFromFoldDesk1202IsReadAfterUpgrade() {
        // v1.20.2 wrote a bare JSON array with these keys.
        store.text = """[{"binUri":"phone/.FoldDesk Recycle Bin/.del5_a.txt","name":"a.txt","rootUri":"phone","segments":["Docs"],"deletedAt":5,"dir":false,"size":10}]"""
        fs.addFile("phone/.FoldDesk Recycle Bin/.del5_a.txt"); fs.dirs += "phone/.FoldDesk Recycle Bin"
        val l = bin().list().single()
        assertEquals("a.txt", l.entry.name)
        assertEquals(listOf("Docs"), l.entry.segments)
        assertEquals(5L, l.entry.deletedAt)
        // The new format reads back the same entries.
        val roundTrip = RecyclePolicy.decode(RecyclePolicy.encode(RecyclePolicy.decode(store.text)))
        assertEquals(RecyclePolicy.decode(store.text), roundTrip)
    }

    @Test
    fun binNamesRoundTrip() {
        assertEquals(123L to "My file_1.txt", RecyclePolicy.parseBinName(RecyclePolicy.binName(123, "My file_1.txt")))
        assertEquals(null, RecyclePolicy.parseBinName("normal.txt"))
    }
}
