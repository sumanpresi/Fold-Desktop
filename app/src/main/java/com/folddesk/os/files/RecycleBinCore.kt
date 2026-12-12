package com.folddesk.os.files

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Where an item ended up when a restore or delete only half-worked and couldn't be undone.
 * Kept in the index so FoldDesk never loses track of it; shown in the bin as "Needs recovery".
 */
@Serializable
data class Recovery(
    /** Where the item is right now. */
    val currentUri: String,
    /** Folder it is in, and the name it should get there to finish the operation. */
    val folderUri: String,
    val intendedName: String,
    val error: String,
    val at: Long
)

/** One deleted item in FoldDesk's Recycle Bin. JSON keys match FoldDesk 1.20.2's index ("dir", "size"). */
@Serializable
data class RecycledEntry(
    val binUri: String,
    val name: String,
    val rootUri: String,
    val segments: List<String> = emptyList(),
    val deletedAt: Long = 0L,
    @SerialName("dir") val isDirectory: Boolean = false,
    @SerialName("size") val sizeBytes: Long = 0L,
    val recovery: Recovery? = null
) {
    /** "Phone storage › Documents › Reports" style original location. */
    fun locationLabel(rootLabel: String): String = (listOf(rootLabel) + segments).joinToString(" › ")

    /** Where the item physically is now (its bin location, or where a half-finished operation left it). */
    val currentUri: String get() = recovery?.currentUri ?: binUri
}

/**
 * A file operation that was started. Written to the index *before* any file is touched and removed when the
 * operation finished, so if FoldDesk is stopped in the middle, the next start can tell what happened.
 */
@Serializable
data class PendingOp(
    /** "recycle" or "restore". */
    val kind: String,
    /** Restore: the entry's binUri. Recycle: the original item URI. */
    val itemUri: String,
    val fromFolderUri: String,
    val toFolderUri: String,
    /** Name the item has while in flight (its bin name). */
    val tempName: String,
    /** Name it must end with (original name for recycle undo, restore name for restore). */
    val finalName: String,
    val rootUri: String,
    val segments: List<String> = emptyList(),
    val isDirectory: Boolean = false,
    val sizeBytes: Long = 0L,
    val at: Long = 0L
)

/** Whether an entry can go back where it came from right now. */
enum class RestoreAvailability(val label: String) {
    READY("Can be restored"),
    FOLDER_MISSING("Original folder no longer exists"),
    LOCATION_UNAVAILABLE("Location not available (drive unplugged or access removed)"),
    NEEDS_RECOVERY("Needs recovery: a restore or delete didn't finish")
}

/** An entry plus its current restore availability, as shown in the bin. */
data class ListedEntry(val entry: RecycledEntry, val availability: RestoreAvailability)

/** Where to put a restored item. */
enum class RestoreTarget { ORIGINAL, RECREATE_ORIGINAL, TOP_OF_LOCATION }

sealed interface RestoreResult {
    /** Verified: the item is in the destination folder with [finalName]. */
    data class Restored(val finalName: String, val renamed: Boolean) : RestoreResult
    data object FolderMissing : RestoreResult
    data object LocationUnavailable : RestoreResult
    data object ItemMissing : RestoreResult
    /** Nothing changed, or the change was undone: the item is still safely in the Recycle Bin. */
    data class KeptInBin(val reason: String) : RestoreResult
    /** Half-finished and couldn't be undone; tracked as "Needs recovery" with where the item is now. */
    data class NeedsRecovery(val reason: String, val recovery: Recovery) : RestoreResult
    data class Failed(val reason: String) : RestoreResult
}

/** What happened when an item was deleted into the bin. */
enum class RecycleOutcome {
    /** In the bin and tracked. */
    MOVED,
    /** Untouched: this location can't move files (some cloud folders). Only "delete permanently" is possible. */
    NOT_SUPPORTED,
    /** Half-done and couldn't be undone; tracked as "Needs recovery" in the bin. */
    NEEDS_RECOVERY
}

data class EmptyResult(val deleted: Int, val failed: Int, val unavailable: Int)

/** A child of a folder. */
data class BinFile(val uri: String, val name: String, val isDirectory: Boolean, val sizeBytes: Long)

/** Persists the bin's index. [write] must be crash-safe: afterwards the file holds either the old or the new text. */
interface RecycleIndexStore {
    fun read(): String?
    fun write(text: String)
}

/**
 * File primitives the bin needs; the Android version uses the Storage Access Framework. Any of them may
 * return null/false or throw; the bin treats both the same way.
 */
interface RecycleFileOps {
    fun locationAvailable(rootUri: String): Boolean
    fun itemExists(uri: String): Boolean
    /** The hidden bin folder at the top of [rootUri]; created when [create]. */
    fun binFolder(rootUri: String, create: Boolean): String?
    /** The folder at [segments] under [rootUri]; missing folders are created when [create]. */
    fun folder(rootUri: String, segments: List<String>, create: Boolean): String?
    /** URI of the child of [folderUri] named exactly [name], or null. */
    fun findChild(folderUri: String, name: String): String?
    /** Display name of [uri], or null if it doesn't exist. */
    fun nameOf(uri: String): String?
    /** Renames; returns the (possibly new) URI, or null if Android refused. */
    fun rename(uri: String, newName: String): String?
    /** Moves [uri] from [fromFolderUri] into [toFolderUri]; returns the new URI, or null if Android refused. */
    fun move(uri: String, fromFolderUri: String, toFolderUri: String): String?
    fun delete(uri: String): Boolean
    fun listChildren(folderUri: String): List<BinFile>
    /** Locations FoldDesk may use (allowed folders); searched for bin folders only if the index is empty or unreadable. */
    fun knownRoots(): Collection<String> = emptyList()
}

/**
 * Crash-safe index file: the new text is written to "<name>.new", flushed to disk (fsync), then renamed over the
 * old file in one atomic step. If FoldDesk dies at any point, the file holds either the complete old text or the
 * complete new text; a leftover ".new" file is ignored. There is no non-atomic fallback.
 */
class AtomicIndexFile(
    private val file: File,
    /** Tests only: runs after the new text is on disk and before it replaces the old file. */
    private val beforeCommit: (() -> Unit)? = null
) : RecycleIndexStore {
    private val pending = File(file.path + ".new")

    override fun read(): String? = if (file.exists()) file.readText() else null

    override fun write(text: String) {
        file.parentFile?.mkdirs()
        try {
            FileOutputStream(pending).use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            beforeCommit?.invoke()
            Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (t: Throwable) {
            pending.delete()
            throw t
        }
    }
}

/** Pure rules of the Recycle Bin. */
object RecyclePolicy {
    const val DAY_MS = 24L * 60 * 60 * 1000

    /** Name an item gets inside the bin, so two deleted "Report.pdf" never clash: ".del<time>_Report.pdf". */
    fun binName(stamp: Long, name: String) = ".del${stamp}_$name"

    /** Reads (time, original name) back from a bin name, or null if it isn't one. */
    fun parseBinName(binName: String): Pair<Long, String>? =
        Regex("""^\.del(\d+)_(.+)$""").find(binName)?.let { m -> m.groupValues[1].toLongOrNull()?.let { it to m.groupValues[2] } }

    /** "Report.pdf", else "Report (restored).pdf", "Report (restored 2).pdf", ... */
    fun restoreName(name: String, isDirectory: Boolean, taken: (String) -> Boolean): String {
        if (!taken(name)) return name
        val dot = name.lastIndexOf('.')
        val (base, ext) = if (!isDirectory && dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        var n = 1
        while (true) {
            val candidate = if (n == 1) "$base (restored)$ext" else "$base (restored $n)$ext"
            if (!taken(candidate)) return candidate
            n++
        }
    }

    /** With [retentionDays] null or ≤0, items stay until the user empties the bin. */
    fun isExpired(deletedAt: Long, now: Long, retentionDays: Int?): Boolean =
        retentionDays != null && retentionDays > 0 && now - deletedAt >= retentionDays * DAY_MS

    // ----- Index: {"version":3,"roots":[...],"entries":[...],"pending":[...]}; 1.20.2 wrote a bare entries array. -----

    @Serializable
    data class Index(
        val version: Int = 3,
        val roots: Set<String> = emptySet(),
        val entries: List<RecycledEntry> = emptyList(),
        val pending: List<PendingOp> = emptyList()
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun decode(text: String?): Index {
        if (text.isNullOrBlank()) return Index()
        return runCatching {
            val t = text.trimStart()
            val idx = if (t.startsWith("[")) Index(entries = json.decodeFromString(ListSerializer(RecycledEntry.serializer()), t))
            else json.decodeFromString(Index.serializer(), t)
            idx.copy(version = 3, roots = idx.roots + idx.entries.map { it.rootUri })
        }.getOrDefault(Index())
    }

    fun encode(index: Index): String = json.encodeToString(Index.serializer(), index.copy(version = 3))
}

/**
 * FoldDesk's own Recycle Bin. Deleted items are moved (not copied) into a hidden ".FoldDesk Recycle Bin" folder at the
 * top of the same allowed location, and an index remembers where each came from.
 *
 * Every operation is a small transaction:
 *  1. the intent is written to the index (nothing touched if that fails);
 *  2. files are moved/renamed;
 *  3. the result is verified (restore: the item is in the destination with its final name);
 *  4. on failure, the change is undone; if undoing also fails, a "Needs recovery" record says where the item is.
 * Only a verified restore removes an entry. If FoldDesk is stopped mid-operation, the next listing resolves it.
 */
class RecycleBinCore(
    private val store: RecycleIndexStore,
    private val ops: RecycleFileOps,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()

    private fun load(): RecyclePolicy.Index = RecyclePolicy.decode(runCatching { store.read() }.getOrNull())
    /** Throws if the index can't be written. */
    private fun save(index: RecyclePolicy.Index) = store.write(RecyclePolicy.encode(index))
    /** For writes after files already changed: if this fails, the pending record written earlier lets the next start fix things. */
    private fun trySave(index: RecyclePolicy.Index) { runCatching { save(index) } }

    private inline fun <T> attempt(block: () -> T?): T? = try { block() } catch (_: Throwable) { null }

    // ---------------------------------------------------------------- listing

    fun list(): List<ListedEntry> = synchronized(lock) {
        var index = load()
        // An empty or unreadable index can't say where bin folders are, so look in every allowed location.
        val fallbackRoots = if (index.roots.isEmpty() && index.entries.isEmpty()) attempt { ops.knownRoots() } ?: emptyList() else emptyList()
        val available = (index.roots + index.entries.map { it.rootUri } + index.pending.map { it.rootUri } + fallbackRoots)
            .associateWith { attempt { ops.locationAvailable(it) } ?: false }

        // 1. Finish the story of operations that were interrupted (FoldDesk stopped mid-way).
        index = resolvePending(index, available)

        // 2. Recover items sitting in a bin folder that the index doesn't know (older interruptions).
        val entries = index.entries.toMutableList()
        for ((root, ok) in available) {
            if (!ok) continue
            val bin = attempt { ops.binFolder(root, create = false) } ?: continue
            val known = entries.map { it.currentUri }.toSet() + entries.map { it.binUri }
            (attempt { ops.listChildren(bin) } ?: emptyList()).forEach { f ->
                if (f.uri in known) return@forEach
                val (stamp, name) = RecyclePolicy.parseBinName(f.name) ?: (now() to f.name)
                entries += RecycledEntry(f.uri, name, root, emptyList(), stamp, f.isDirectory, f.sizeBytes)
            }
        }

        // 3. Drop entries whose file is gone, but only where the location can be checked, and never a recovery record.
        val kept = entries.filter { e ->
            e.recovery != null || available[e.rootUri] != true || (attempt { ops.itemExists(e.binUri) } ?: true)
        }
        val updated = index.copy(roots = index.roots + kept.map { it.rootUri }, entries = kept)
        if (updated != load()) trySave(updated)

        kept.sortedByDescending { it.deletedAt }.map { e ->
            ListedEntry(e, when {
                e.recovery != null -> RestoreAvailability.NEEDS_RECOVERY
                available[e.rootUri] != true -> RestoreAvailability.LOCATION_UNAVAILABLE
                attempt { ops.folder(e.rootUri, e.segments, create = false) } == null -> RestoreAvailability.FOLDER_MISSING
                else -> RestoreAvailability.READY
            })
        }
    }

    private fun resolvePending(index: RecyclePolicy.Index, available: Map<String, Boolean>): RecyclePolicy.Index {
        if (index.pending.isEmpty()) return index
        var entries = index.entries
        val stillPending = mutableListOf<PendingOp>()
        for (p in index.pending) {
            if (available[p.rootUri] != true) { stillPending += p; continue }
            when (p.kind) {
                "restore" -> {
                    val entry = entries.firstOrNull { it.binUri == p.itemUri } ?: continue
                    val inBin = attempt { ops.itemExists(p.itemUri) } ?: false
                    val done = attempt { ops.findChild(p.toFolderUri, p.finalName) }
                    val halfway = if (p.tempName != p.finalName) attempt { ops.findChild(p.toFolderUri, p.tempName) } else null
                    entries = when {
                        inBin -> entries // nothing happened
                        halfway != null -> entries.map {
                            if (it === entry) it.copy(recovery = Recovery(halfway, p.toFolderUri, p.finalName,
                                "FoldDesk was stopped while restoring; the item was moved but not renamed", now())) else it
                        }
                        done != null -> entries - entry // the restore completed before FoldDesk stopped
                        else -> entries.map {
                            if (it === entry) it.copy(recovery = Recovery(p.itemUri, p.toFolderUri, p.finalName,
                                "FoldDesk was stopped while restoring and couldn't find the item afterwards", now())) else it
                        }
                    }
                }
                "recycle" -> {
                    val bin = attempt { ops.binFolder(p.rootUri, create = false) }
                    val inBin = bin?.let { b -> attempt { ops.findChild(b, p.tempName) } ?: attempt { ops.findChild(b, p.finalName) } }
                    val renamedInPlace = attempt { ops.findChild(p.fromFolderUri, p.tempName) }
                    when {
                        inBin != null && entries.none { it.binUri == inBin } ->
                            entries = entries + RecycledEntry(inBin, p.finalName, p.rootUri, p.segments, p.at, p.isDirectory, p.sizeBytes)
                        renamedInPlace != null && entries.none { it.binUri == renamedInPlace } ->
                            entries = entries + RecycledEntry(renamedInPlace, p.finalName, p.rootUri, p.segments, p.at, p.isDirectory, p.sizeBytes,
                                Recovery(renamedInPlace, p.fromFolderUri, p.finalName,
                                    "FoldDesk was stopped while deleting; the item was renamed but not moved to the Recycle Bin", now()))
                        // else: nothing happened, the item is where it was.
                    }
                }
            }
        }
        return index.copy(entries = entries, pending = stillPending)
    }

    // ---------------------------------------------------------------- delete → bin

    /**
     * Moves an item into the bin. Returns false if it isn't in the bin afterwards (some cloud folders can't move files).
     * If the item was renamed for the bin but couldn't be moved or renamed back, it is tracked as "Needs recovery".
     */
    fun recycle(itemUri: String, name: String, isDirectory: Boolean, sizeBytes: Long, rootUri: String, segments: List<String>, parentUri: String): RecycleOutcome =
        synchronized(lock) {
            val bin = attempt { ops.binFolder(rootUri, create = true) } ?: return RecycleOutcome.NOT_SUPPORTED
            val stamp = now()
            val binName = RecyclePolicy.binName(stamp, name)
            val op = PendingOp("recycle", itemUri, parentUri, bin, binName, name, rootUri, segments, isDirectory, sizeBytes, stamp)
            val start = load()
            try { save(start.copy(roots = start.roots + rootUri, pending = start.pending + op)) } catch (_: Throwable) { return RecycleOutcome.NOT_SUPPORTED }

            val renamed = attempt { ops.rename(itemUri, binName) }
            val source = renamed ?: itemUri
            var moved = attempt { ops.move(source, parentUri, bin) }
            // Don't trust a reported failure blindly: check where the item really is.
            val sourceStillThere = moved != null || attempt { ops.itemExists(source) } != false
            if (moved == null && !sourceStillThere) moved = attempt { ops.findChild(bin, if (renamed != null) binName else name) }
            val after = load()
            val withoutOp = after.copy(pending = after.pending - op)
            if (moved != null) {
                trySave(withoutOp.copy(entries = withoutOp.entries + RecycledEntry(moved, name, rootUri, segments, stamp, isDirectory, sizeBytes)))
                return RecycleOutcome.MOVED
            }
            if (!sourceStillThere) {
                trySave(withoutOp.copy(entries = withoutOp.entries + RecycledEntry(source, name, rootUri, segments, stamp, isDirectory, sizeBytes,
                    Recovery(source, parentUri, name, "Android reported the move into the Recycle Bin as failed, and the item can't be found", now()))))
                return RecycleOutcome.NEEDS_RECOVERY
            }
            if (renamed != null && attempt { ops.rename(renamed, name) } == null) {
                // Renamed to its hidden bin name but not moved, and the rename couldn't be undone: keep track of it.
                trySave(withoutOp.copy(entries = withoutOp.entries + RecycledEntry(renamed, name, rootUri, segments, stamp, isDirectory, sizeBytes,
                    Recovery(renamed, parentUri, name, "couldn't move it into the Recycle Bin or give it its name back", now()))))
                return RecycleOutcome.NEEDS_RECOVERY
            }
            trySave(withoutOp)
            RecycleOutcome.NOT_SUPPORTED
        }

    // ---------------------------------------------------------------- bin → back

    fun restore(entry: RecycledEntry, target: RestoreTarget = RestoreTarget.ORIGINAL): RestoreResult = synchronized(lock) {
        val current = load().entries.firstOrNull { it.binUri == entry.binUri } ?: entry
        if (current.recovery != null) return finishRecovery(current)
        if (attempt { ops.locationAvailable(current.rootUri) } != true) return RestoreResult.LocationUnavailable
        if (attempt { ops.itemExists(current.binUri) } != true) {
            val idx = load(); trySave(idx.copy(entries = idx.entries.filterNot { it.binUri == current.binUri }))
            return RestoreResult.ItemMissing
        }
        val dest = attempt {
            when (target) {
                RestoreTarget.ORIGINAL -> ops.folder(current.rootUri, current.segments, create = false)
                RestoreTarget.RECREATE_ORIGINAL -> ops.folder(current.rootUri, current.segments, create = true)
                RestoreTarget.TOP_OF_LOCATION -> ops.folder(current.rootUri, emptyList(), create = false)
            }
        } ?: return if (target == RestoreTarget.ORIGINAL) RestoreResult.FolderMissing
            else RestoreResult.Failed("couldn't open or create the destination folder; the item is still in the Recycle Bin")
        val bin = attempt { ops.binFolder(current.rootUri, create = false) }
            ?: return RestoreResult.Failed("the Recycle Bin folder is missing")
        val tempName = attempt { ops.nameOf(current.binUri) } ?: return RestoreResult.Failed("couldn't read the item in the Recycle Bin")
        val finalName = RecyclePolicy.restoreName(current.name, current.isDirectory) { attempt { ops.findChild(dest, it) } != null }

        val op = PendingOp("restore", current.binUri, bin, dest, tempName, finalName, current.rootUri, current.segments,
            current.isDirectory, current.sizeBytes, now())
        val start = load()
        try { save(start.copy(pending = start.pending + op)) }
        catch (_: Throwable) { return RestoreResult.KeptInBin("couldn't update the Recycle Bin list, so nothing was changed") }

        var moved = attempt { ops.move(current.binUri, bin, dest) }
        if (moved == null) {
            // Don't trust a reported failure blindly: check where the item really is.
            if (attempt { ops.itemExists(current.binUri) } != false) {
                val idx = load(); trySave(idx.copy(pending = idx.pending - op))
                return RestoreResult.KeptInBin("Android didn't allow moving it out of the Recycle Bin")
            }
            moved = attempt { ops.findChild(dest, tempName) }
            if (moved == null) {
                val rec = Recovery(current.binUri, dest, finalName,
                    "Android reported the move as failed, and the item is no longer in the Recycle Bin or the destination", now())
                val idx = load().let { it.copy(pending = it.pending - op) }
                trySave(idx.copy(entries = idx.entries.map { if (it.binUri == current.binUri) it.copy(recovery = rec) else it }))
                return RestoreResult.NeedsRecovery(rec.error, rec)
            }
        }
        val renamed = if (tempName == finalName) moved else attempt { ops.rename(moved, finalName) }
        val atDestination = attempt { ops.findChild(dest, finalName) }
        val idx = load().let { it.copy(pending = it.pending - op) }

        if (renamed != null && atDestination != null) {
            trySave(idx.copy(entries = idx.entries.filterNot { it.binUri == current.binUri }))
            return RestoreResult.Restored(finalName, renamed = finalName != current.name)
        }

        // Moved but not (verifiably) renamed: undo the move so the item stays in the bin.
        val stray = renamed ?: moved
        val back = attempt { ops.move(stray, dest, bin) }
        if (back != null) {
            trySave(idx.copy(entries = idx.entries.map { if (it.binUri == current.binUri) it.copy(binUri = back) else it }))
            return RestoreResult.KeptInBin("Android didn't allow renaming it to \"$finalName\"; it was put back in the Recycle Bin")
        }
        val rec = Recovery(stray, dest, finalName, "moved out of the Recycle Bin but couldn't be renamed to \"$finalName\" or moved back", now())
        trySave(idx.copy(entries = idx.entries.map { if (it.binUri == current.binUri) it.copy(recovery = rec) else it }))
        return RestoreResult.NeedsRecovery(rec.error, rec)
    }

    /** "Restore" on a Needs-recovery item: give it its intended name; else put it back in the bin; else keep the record. */
    private fun finishRecovery(entry: RecycledEntry): RestoreResult {
        val rec = entry.recovery!!
        if (attempt { ops.locationAvailable(entry.rootUri) } != true) return RestoreResult.LocationUnavailable
        fun drop() { val i = load(); trySave(i.copy(entries = i.entries.filterNot { it.binUri == entry.binUri })) }
        fun update(e: RecycledEntry) { val i = load(); trySave(i.copy(entries = i.entries.map { if (it.binUri == entry.binUri) e else it })) }

        val exists = attempt { ops.itemExists(rec.currentUri) } == true
        if (!exists) {
            if (attempt { ops.findChild(rec.folderUri, rec.intendedName) } != null) { drop(); return RestoreResult.Restored(rec.intendedName, rec.intendedName != entry.name) }
            val r = rec.copy(error = "the item can't be found where it was left", at = now())
            update(entry.copy(recovery = r)); return RestoreResult.NeedsRecovery(r.error, r)
        }
        val currentName = attempt { ops.nameOf(rec.currentUri) }
        val renamed = if (currentName == rec.intendedName) rec.currentUri else attempt { ops.rename(rec.currentUri, rec.intendedName) }
        if (renamed != null && attempt { ops.findChild(rec.folderUri, rec.intendedName) } != null) {
            drop(); return RestoreResult.Restored(rec.intendedName, rec.intendedName != entry.name)
        }
        val bin = attempt { ops.binFolder(entry.rootUri, create = true) }
        val back = bin?.let { attempt { ops.move(renamed ?: rec.currentUri, rec.folderUri, it) } }
        if (back != null) {
            update(entry.copy(binUri = back, recovery = null))
            return RestoreResult.KeptInBin("couldn't give it the name \"${rec.intendedName}\"; it was put back in the Recycle Bin")
        }
        val r = rec.copy(currentUri = renamed ?: rec.currentUri, error = "still couldn't rename it or move it back to the Recycle Bin", at = now())
        update(entry.copy(recovery = r))
        return RestoreResult.NeedsRecovery(r.error, r)
    }

    // ---------------------------------------------------------------- permanent deletion

    /** Deletes one item for good. True if it's gone afterwards; only then is it removed from the index. */
    fun deleteForever(entry: RecycledEntry): Boolean = synchronized(lock) {
        if (attempt { ops.locationAvailable(entry.rootUri) } != true) return false
        val target = load().entries.firstOrNull { it.binUri == entry.binUri }?.currentUri ?: entry.currentUri
        val deleted = attempt { ops.delete(target) } == true
        val gone = deleted || attempt { ops.itemExists(target) } == false
        if (gone) { val i = load(); trySave(i.copy(entries = i.entries.filterNot { it.binUri == entry.binUri })) }
        gone
    }

    /** Empties FoldDesk's Recycle Bin only. Items on unavailable locations are kept and counted. */
    fun emptyAll(): EmptyResult {
        val entries = list()
        var deleted = 0; var failed = 0; var unavailable = 0
        entries.forEach { l ->
            when {
                l.availability == RestoreAvailability.LOCATION_UNAVAILABLE -> unavailable++
                deleteForever(l.entry) -> deleted++
                else -> failed++
            }
        }
        return EmptyResult(deleted, failed, unavailable)
    }

    /** Deletes items older than [retentionDays] (null or ≤0 = keep everything). Never touches Needs-recovery items. */
    fun purgeExpired(retentionDays: Int?): Int {
        if (retentionDays == null || retentionDays <= 0) return 0
        val t = now()
        return list().filter {
            it.availability == RestoreAvailability.READY || it.availability == RestoreAvailability.FOLDER_MISSING
        }.filter { RecyclePolicy.isExpired(it.entry.deletedAt, t, retentionDays) }.count { deleteForever(it.entry) }
    }
}
