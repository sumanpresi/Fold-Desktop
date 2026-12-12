package com.folddesk.os

import com.folddesk.os.files.AtomicIndexFile
import com.folddesk.os.files.BinFile
import com.folddesk.os.files.RecycleBinCore
import com.folddesk.os.files.RecycleFileOps
import com.folddesk.os.files.RecycleIndexStore
import com.folddesk.os.files.RecycleOutcome
import com.folddesk.os.files.RecyclePolicy
import com.folddesk.os.files.RestoreAvailability
import com.folddesk.os.files.RestoreResult
import com.folddesk.os.files.RestoreTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Recycle Bin behaviour against an in-memory file system: paths like "phone/Docs/a.txt"; the bin folder is
 * "phone/.FoldDesk Recycle Bin". Any single step (rename, move, move back, delete, index write) can be made to fail.
 */
class RecycleBinCoreTest {

    private class MemoryStore : RecycleIndexStore {
        var text: String? = null
        var failWrites = false
        override fun read() = text
        override fun write(text: String) { if (failWrites) throw java.io.IOException("disk full"); this.text = text }
    }

    private class MemoryFs : RecycleFileOps {
        val files = sortedSetOf<String>()
        val dirs = mutableSetOf<String>()
        val unavailableRoots = mutableSetOf<String>()
        var failMoves = false
        var failMovesIntoBin = false
        var failRenames = false
        var renameThrows = false
        var failDeletes = false
        /** Throws right after a successful move (simulates FoldDesk being stopped). */
        var dieAfterMove = false

        fun addFile(path: String) { files += path; var p = path.substringBeforeLast('/', ""); while (p.isNotEmpty()) { dirs += p; files += p; p = p.substringBeforeLast('/', "") } }
        fun addDir(path: String) { addFile(path); dirs += path }
        private fun rootOf(path: String) = path.substringBefore('/')

        override fun locationAvailable(rootUri: String) = rootUri !in unavailableRoots && rootUri in dirs
        override fun itemExists(uri: String) = uri in files && rootOf(uri) !in unavailableRoots
        override fun binFolder(rootUri: String, create: Boolean): String? {
            val p = "$rootUri/$BIN"
            if (p in dirs) return p
            if (!create) return null
            addDir(p); return p
        }
        override fun folder(rootUri: String, segments: List<String>, create: Boolean): String? {
            var p = rootUri
            if (p !in dirs) return null
            for (s in segments) { p = "$p/$s"; if (p !in dirs) { if (create) addDir(p) else return null } }
            return p
        }
        override fun findChild(folderUri: String, name: String) = "$folderUri/$name".takeIf { it in files }
        override fun nameOf(uri: String) = if (uri in files) uri.substringAfterLast('/') else null
        override fun rename(uri: String, newName: String): String? {
            if (failRenames) { if (renameThrows) throw IllegalStateException("provider refused") else return null }
            if (uri !in files) return null
            val to = uri.substringBeforeLast('/') + "/" + newName
            movePath(uri, to); return to
        }
        override fun move(uri: String, fromFolderUri: String, toFolderUri: String): String? {
            if (failMoves || uri !in files) return null
            if (failMovesIntoBin && toFolderUri.endsWith(BIN)) return null
            val to = "$toFolderUri/${uri.substringAfterLast('/')}"
            movePath(uri, to)
            if (dieAfterMove) throw IllegalStateException("process killed")
            return to
        }
        override fun delete(uri: String): Boolean {
            if (failDeletes) return false
            val removed = files.filter { it == uri || it.startsWith("$uri/") }
            files.removeAll(removed.toSet()); dirs.removeAll(removed.toSet())
            return removed.isNotEmpty()
        }
        override fun listChildren(folderUri: String) = files.filter { it.startsWith("$folderUri/") && !it.removePrefix("$folderUri/").contains('/') }
            .map { BinFile(it, it.substringAfterLast('/'), it in dirs, 10) }
        override fun knownRoots() = dirs.filter { !it.contains('/') }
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
    /** A new FoldDesk process: fresh core over the same index and files. */
    private fun restarted() = RecycleBinCore(store, fs) { clock }

    private fun recycle(path: String, core: RecycleBinCore = bin()): Boolean {
        val segs = path.substringAfter('/').split('/').dropLast(1)
        return core.recycle(path, path.substringAfterLast('/'), false, 10, "phone", segs, path.substringBeforeLast('/')) == RecycleOutcome.MOVED
    }

    // ------------------------------------------------------------------ basic flows

    @Test
    fun deleteGoesToTheBinAndRestoreBringsItBack() {
        val core = bin()
        assertTrue(recycle("phone/Docs/a.txt", core))
        assertFalse("phone/Docs/a.txt" in fs.files)
        val listed = core.list().single()
        assertEquals("a.txt", listed.entry.name)
        assertEquals(listOf("Docs"), listed.entry.segments)
        assertEquals(RestoreAvailability.READY, listed.availability)
        assertEquals(RestoreResult.Restored("a.txt", renamed = false), core.restore(listed.entry))
        assertTrue("phone/Docs/a.txt" in fs.files)
        assertTrue(core.list().isEmpty())
        assertTrue(RecyclePolicy.decode(store.text).pending.isEmpty())
    }

    @Test
    fun restoreNeverOverwritesAFileWithTheSameName() {
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        fs.addFile("phone/Docs/a.txt")
        assertEquals(RestoreResult.Restored("a (restored).txt", renamed = true), core.restore(core.list()[0].entry))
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
        assertEquals(RestoreResult.Restored("a.txt", false), core.restore(l.entry, RestoreTarget.RECREATE_ORIGINAL))
        assertTrue("phone/Docs/a.txt" in fs.files)
    }

    @Test
    fun missingOriginalFolderCanRestoreToTheTopOfTheLocation() {
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        fs.delete("phone/Docs")
        assertEquals(RestoreResult.Restored("a.txt", false), core.restore(core.list().single().entry, RestoreTarget.TOP_OF_LOCATION))
        assertTrue("phone/a.txt" in fs.files)
    }

    @Test
    fun deletePermanentlyRemovesOnlyThatItem() {
        val core = bin()
        recycle("phone/Docs/a.txt", core); clock += 1; recycle("phone/Docs/b.txt", core)
        assertTrue(core.deleteForever(core.list().first { it.entry.name == "a.txt" }.entry))
        assertEquals(listOf("b.txt"), core.list().map { it.entry.name })
        assertFalse(fs.files.any { it.endsWith("_a.txt") })
    }

    @Test
    fun emptyBinDeletesFoldDeskItemsAndKeepsUnreachableOnes() {
        fs.addDir("usb"); fs.addFile("usb/x.jpg")
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        core.recycle("usb/x.jpg", "x.jpg", false, 10, "usb", emptyList(), "usb")
        fs.unavailableRoots += "usb"
        val r = core.emptyAll()
        assertEquals(1, r.deleted); assertEquals(0, r.failed); assertEquals(1, r.unavailable)
        val left = core.list().single()
        assertEquals("x.jpg", left.entry.name)
        assertEquals(RestoreAvailability.LOCATION_UNAVAILABLE, left.availability)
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
        assertEquals(1, core.purgeExpired(30))
        assertEquals(listOf("b.txt"), core.list().map { it.entry.name })
    }

    @Test
    fun failedMoveOrDeleteLeavesEverythingAsItWas() {
        val core = bin()
        fs.failMoves = true
        assertFalse(recycle("phone/Docs/a.txt", core))
        assertTrue("phone/Docs/a.txt" in fs.files)
        assertTrue(core.list().isEmpty())
        fs.failMoves = false
        recycle("phone/Docs/a.txt", core)
        val e = core.list().single().entry
        fs.failMoves = true
        assertTrue(core.restore(e) is RestoreResult.KeptInBin)
        fs.failDeletes = true
        assertFalse(core.deleteForever(e))
        assertEquals(RestoreAvailability.READY, core.list().single().availability)
    }

    // ------------------------------------------------------------------ review defect: move succeeds, rename fails

    @Test
    fun moveSucceedsRenameFails_rollbackSucceeds_itemStaysInBin_noFalseRestored() {
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        val e = core.list().single().entry
        fs.failRenames = true

        val r = core.restore(e)
        assertTrue("must not report Restored: $r", r is RestoreResult.KeptInBin)
        assertFalse("no hidden .del file left in the folder", fs.files.any { it.startsWith("phone/Docs/.del") })
        assertFalse("phone/Docs/a.txt" in fs.files)
        val again = core.list().single()
        assertEquals(RestoreAvailability.READY, again.availability)
        assertTrue(fs.itemExists(again.entry.binUri))

        fs.failRenames = false
        assertEquals(RestoreResult.Restored("a.txt", false), core.restore(again.entry))
        assertTrue("phone/Docs/a.txt" in fs.files)
    }

    @Test
    fun renameThatThrowsIsHandledLikeARefusal() {
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        fs.failRenames = true; fs.renameThrows = true
        assertTrue(core.restore(core.list().single().entry) is RestoreResult.KeptInBin)
        assertEquals(RestoreAvailability.READY, core.list().single().availability)
    }

    @Test
    fun moveSucceedsRenameFails_rollbackFails_tracksNeedsRecovery_noFalseRestored() {
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        val e = core.list().single().entry
        fs.failRenames = true; fs.failMovesIntoBin = true

        val r = core.restore(e)
        assertTrue("must not report Restored: $r", r is RestoreResult.NeedsRecovery)
        r as RestoreResult.NeedsRecovery
        assertTrue(r.recovery.currentUri.startsWith("phone/Docs/.del"))
        assertEquals("phone/Docs", r.recovery.folderUri)
        assertEquals("a.txt", r.recovery.intendedName)
        assertTrue(r.recovery.error.isNotBlank())

        val listed = core.list().single()
        assertEquals(RestoreAvailability.NEEDS_RECOVERY, listed.availability)
        assertNotNull(listed.entry.recovery)

        fs.failRenames = false; fs.failMovesIntoBin = false
        assertEquals(RestoreResult.Restored("a.txt", false), core.restore(listed.entry))
        assertTrue("phone/Docs/a.txt" in fs.files)
        assertTrue(core.list().isEmpty())
    }

    @Test
    fun needsRecoveryRetryCanFallBackToPuttingItBackInTheBin() {
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        fs.failRenames = true; fs.failMovesIntoBin = true
        core.restore(core.list().single().entry)
        fs.failMovesIntoBin = false // renames still refused; moving back now works
        assertTrue(core.restore(core.list().single().entry) is RestoreResult.KeptInBin)
        val l = core.list().single()
        assertEquals(RestoreAvailability.READY, l.availability)
        assertNull(l.entry.recovery)
        assertTrue(l.entry.binUri.startsWith("phone/.FoldDesk Recycle Bin/"))
    }

    @Test
    fun partialRestoreWithRollback_survivesAppRestart() {
        recycle("phone/Docs/a.txt")
        fs.failRenames = true
        bin().restore(bin().list().single().entry)
        fs.failRenames = false
        val l = restarted().list().single()
        assertEquals(RestoreAvailability.READY, l.availability)
        assertTrue(fs.itemExists(l.entry.binUri))
        assertEquals(RestoreResult.Restored("a.txt", false), restarted().restore(l.entry))
    }

    @Test
    fun partialRestoreNeedingRecovery_survivesAppRestart() {
        recycle("phone/Docs/a.txt")
        fs.failRenames = true; fs.failMovesIntoBin = true
        bin().restore(bin().list().single().entry)
        val l = restarted().list().single()
        assertEquals(RestoreAvailability.NEEDS_RECOVERY, l.availability)
        assertTrue(l.entry.recovery!!.currentUri in fs.files)
        fs.failRenames = false; fs.failMovesIntoBin = false
        assertEquals(RestoreResult.Restored("a.txt", false), restarted().restore(l.entry))
    }

    /** Leaves the index and files exactly as a FoldDesk process killed right after the restore's move would. */
    private fun simulateKillAfterRestoreMove(e: com.folddesk.os.files.RecycledEntry) {
        val tempName = e.binUri.substringAfterLast('/')
        val idx = RecyclePolicy.decode(store.text)
        store.text = RecyclePolicy.encode(idx.copy(pending = idx.pending + com.folddesk.os.files.PendingOp(
            "restore", e.binUri, "phone/.FoldDesk Recycle Bin", "phone/Docs", tempName, "a.txt", "phone", listOf("Docs"))))
        fs.move(e.binUri, "phone/.FoldDesk Recycle Bin", "phone/Docs")
    }

    @Test
    fun appStoppedBetweenMoveAndRename_isFoundAsNeedsRecoveryOnNextStart() {
        recycle("phone/Docs/a.txt")
        simulateKillAfterRestoreMove(bin().list().single().entry)
        assertEquals(1, RecyclePolicy.decode(store.text).pending.size)

        val l = restarted().list().single()
        assertEquals(RestoreAvailability.NEEDS_RECOVERY, l.availability)
        assertTrue(l.entry.recovery!!.currentUri.startsWith("phone/Docs/.del"))
        assertTrue(RecyclePolicy.decode(store.text).pending.isEmpty())
        assertEquals(RestoreResult.Restored("a.txt", false), restarted().restore(l.entry))
        assertTrue("phone/Docs/a.txt" in fs.files)
    }

    @Test
    fun indexEntryIsRemovedOnlyAfterTheFinalNameIsVerified() {
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        fs.failRenames = true
        core.restore(core.list().single().entry)
        assertEquals(1, RecyclePolicy.decode(store.text).entries.size)
        fs.failMovesIntoBin = true
        core.restore(core.list().single().entry)
        assertEquals(1, RecyclePolicy.decode(store.text).entries.size)
        fs.failRenames = false; fs.failMovesIntoBin = false
        assertTrue(core.restore(core.list().single().entry) is RestoreResult.Restored)
        assertTrue("phone/Docs/a.txt" in fs.files)
        assertEquals(0, RecyclePolicy.decode(store.text).entries.size)
    }

    @Test
    fun indexWriteFailureBeforeRestoreChangesNothing() {
        val core = bin()
        recycle("phone/Docs/a.txt", core)
        val e = core.list().single().entry
        store.failWrites = true
        assertTrue(core.restore(e) is RestoreResult.KeptInBin)
        assertTrue(fs.itemExists(e.binUri))
        assertFalse("phone/Docs/a.txt" in fs.files)
    }

    // ------------------------------------------------------------------ delete side: rename for the bin, then move

    @Test
    fun deleteWhereMoveFailsAndRenameBackFails_isTrackedNotLost() {
        fs.failMoves = true
        var renames = 0
        val flaky = object : RecycleFileOps by fs {
            override fun rename(uri: String, newName: String): String? = if (++renames == 1) fs.rename(uri, newName) else null
        }
        val c = RecycleBinCore(store, flaky) { clock }
        assertEquals(RecycleOutcome.NEEDS_RECOVERY, c.recycle("phone/Docs/a.txt", "a.txt", false, 10, "phone", listOf("Docs"), "phone/Docs"))
        val l = c.list().single()
        assertEquals(RestoreAvailability.NEEDS_RECOVERY, l.availability)
        assertTrue(l.entry.currentUri.startsWith("phone/Docs/.del"))
        fs.failMoves = false
        assertEquals(RestoreResult.Restored("a.txt", false), restarted().restore(l.entry))
        assertTrue("phone/Docs/a.txt" in fs.files)
    }

    @Test
    fun appStoppedAfterTheBinRenameBeforeTheMove_isTrackedAsNeedsRecovery() {
        val binName = RecyclePolicy.binName(clock, "a.txt")
        store.text = RecyclePolicy.encode(RecyclePolicy.Index(roots = setOf("phone"), pending = listOf(com.folddesk.os.files.PendingOp(
            "recycle", "phone/Docs/a.txt", "phone/Docs", "phone/.FoldDesk Recycle Bin", binName, "a.txt", "phone", listOf("Docs"), at = clock))))
        fs.binFolder("phone", create = true)
        fs.rename("phone/Docs/a.txt", binName)
        val l = restarted().list().single()
        assertEquals(RestoreAvailability.NEEDS_RECOVERY, l.availability)
        assertEquals(RestoreResult.Restored("a.txt", false), restarted().restore(l.entry))
        assertTrue("phone/Docs/a.txt" in fs.files)
    }

    @Test
    fun moveReportedAsFailedButActuallyDone_isVerifiedNotGuessed() {
        val core = bin()
        fs.dieAfterMove = true // move happens, then the call throws
        assertTrue(recycle("phone/Docs/a.txt", core)) // found in the bin, so it IS recycled
        val e = core.list().single().entry
        assertEquals(RestoreResult.Restored("a.txt", false), core.restore(e)) // found in Docs, renamed, verified
        fs.dieAfterMove = false
        assertTrue("phone/Docs/a.txt" in fs.files)
        assertTrue(core.list().isEmpty())
    }

    @Test
    fun appStoppedAfterRestoreRenameBeforeIndexUpdate_isTreatedAsRestored() {
        recycle("phone/Docs/a.txt")
        val e = bin().list().single().entry
        simulateKillAfterRestoreMove(e)
        fs.rename("phone/Docs/" + e.binUri.substringAfterLast('/'), "a.txt") // the rename also happened
        assertTrue(restarted().list().isEmpty())
        assertTrue("phone/Docs/a.txt" in fs.files)
    }

    @Test
    fun appStoppedAfterMoveIntoBinBeforeIndexUpdate_isRecoveredWithItsFolder() {
        // State a process killed during delete leaves: pending op written, file renamed and moved, no entry yet.
        val binName = RecyclePolicy.binName(clock, "a.txt")
        bin().list() // creates nothing; just a normal start
        fs.binFolder("phone", create = true)
        store.text = RecyclePolicy.encode(RecyclePolicy.Index(roots = setOf("phone"), pending = listOf(com.folddesk.os.files.PendingOp(
            "recycle", "phone/Docs/a.txt", "phone/Docs", "phone/.FoldDesk Recycle Bin", binName, "a.txt", "phone", listOf("Docs"), at = clock))))
        fs.rename("phone/Docs/a.txt", binName)
        fs.move("phone/Docs/$binName", "phone/Docs", "phone/.FoldDesk Recycle Bin")
        val l = restarted().list().single()
        assertEquals("a.txt", l.entry.name)
        assertEquals(listOf("Docs"), l.entry.segments)
        assertEquals(RestoreResult.Restored("a.txt", false), restarted().restore(l.entry))
        assertTrue("phone/Docs/a.txt" in fs.files)
    }

    // ------------------------------------------------------------------ index file

    @Test
    fun interruptedIndexWriteKeepsThePreviousIndex() {
        val dir = java.nio.file.Files.createTempDirectory("folddesk").toFile()
        try {
            val f = File(dir, "recycle_bin.json")
            AtomicIndexFile(f).write("""{"version":3,"entries":[]}""")
            val crashing = AtomicIndexFile(f) { throw IllegalStateException("power lost before commit") }
            assertTrue(runCatching { crashing.write("""{"version":3,"entries":[{"broken":""") }.isFailure)
            assertEquals("""{"version":3,"entries":[]}""", AtomicIndexFile(f).read())
            File(dir, "recycle_bin.json.new").writeText("""{"partial""") // leftover from a crash
            assertEquals("""{"version":3,"entries":[]}""", AtomicIndexFile(f).read())
            AtomicIndexFile(f).write("""{"version":3,"roots":["phone"]}""")
            assertEquals("""{"version":3,"roots":["phone"]}""", f.readText())
            assertFalse(File(dir, "recycle_bin.json.new").exists())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun corruptIndexNeverCrashesAndBinFilesAreStillFound() {
        recycle("phone/Docs/a.txt")
        store.text = "{not json"
        val l = bin().list()
        assertEquals(1, l.size)
        assertEquals("a.txt", l[0].entry.name)
    }

    @Test
    fun indexFromFoldDesk1202IsReadAfterUpgrade() {
        fs.delete("phone/Docs/a.txt") // 1.20.2 had moved it into the bin
        store.text = """[{"binUri":"phone/.FoldDesk Recycle Bin/.del5_a.txt","name":"a.txt","rootUri":"phone","segments":["Docs"],"deletedAt":5,"dir":false,"size":10}]"""
        fs.addFile("phone/.FoldDesk Recycle Bin/.del5_a.txt")
        val l = bin().list().single()
        assertEquals("a.txt", l.entry.name)
        assertEquals(listOf("Docs"), l.entry.segments)
        assertEquals(5L, l.entry.deletedAt)
        assertEquals(10L, l.entry.sizeBytes)
        val idx = RecyclePolicy.decode(store.text)
        assertEquals(idx, RecyclePolicy.decode(RecyclePolicy.encode(idx)))
        assertEquals(RestoreResult.Restored("a.txt", false), bin().restore(l.entry))
    }

    @Test
    fun binNamesRoundTrip() {
        assertEquals(123L to "My file_1.txt", RecyclePolicy.parseBinName(RecyclePolicy.binName(123, "My file_1.txt")))
        assertEquals(null, RecyclePolicy.parseBinName("normal.txt"))
    }

    @Test
    fun deleteReportsWhatReallyHappened() {
        val core = bin()
        assertEquals(RecycleOutcome.MOVED, core.recycle("phone/Docs/a.txt", "a.txt", false, 10, "phone", listOf("Docs"), "phone/Docs"))
        fs.failMoves = true
        assertEquals(RecycleOutcome.NOT_SUPPORTED, core.recycle("phone/Docs/b.txt", "b.txt", false, 10, "phone", listOf("Docs"), "phone/Docs"))
        assertTrue("phone/Docs/b.txt" in fs.files) // untouched, name restored
    }

    @Test
    fun explorerMessageNamesNeedsRecoveryInsteadOfBlamingCloudFolders() {
        val msg = com.folddesk.os.files.recycleMessage(listOf(RecycleOutcome.MOVED, RecycleOutcome.NEEDS_RECOVERY, RecycleOutcome.NOT_SUPPORTED))
        assertTrue(msg.startsWith("Moved 1 of 3 to the Recycle Bin."))
        assertTrue(msg.contains("1 weren't changed"))
        assertTrue(msg.contains("\"Needs recovery\""))
        assertEquals("Moved 2 item(s) to the Recycle Bin.", com.folddesk.os.files.recycleMessage(listOf(RecycleOutcome.MOVED, RecycleOutcome.MOVED)))
    }
}
