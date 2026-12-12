package com.folddesk.os.files

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** One deleted item waiting in FoldDesk's Recycle Bin. */
@Serializable
data class RecycledEntry(
    val binUri: String,
    val name: String,
    val rootUri: String,
    val segments: List<String>,
    val deletedAt: Long,
    val isDirectory: Boolean,
    val sizeBytes: Long
) {
    /** "Phone storage › Documents › Reports" style original location. */
    fun locationLabel(rootLabel: String): String = (listOf(rootLabel) + segments).joinToString(" › ")
}

/** Whether an entry can go back where it came from right now. */
enum class RestoreAvailability(val label: String) {
    READY("Can be restored"),
    FOLDER_MISSING("Original folder no longer exists"),
    LOCATION_UNAVAILABLE("Location not available (drive unplugged or access removed)")
}

/** An entry plus its current restore availability, as shown in the bin. */
data class ListedEntry(val entry: RecycledEntry, val availability: RestoreAvailability)

/** Where to put a restored item. */
enum class RestoreTarget { ORIGINAL, RECREATE_ORIGINAL, TOP_OF_LOCATION }

sealed interface RestoreResult {
    data class Restored(val finalName: String, val renamed: Boolean) : RestoreResult
    data object FolderMissing : RestoreResult
    data object LocationUnavailable : RestoreResult
    data object ItemMissing : RestoreResult
    data class Failed(val reason: String) : RestoreResult
}

data class EmptyResult(val deleted: Int, val failed: Int, val unavailable: Int)

/** A file sitting inside a bin folder (used to recover items whose index entry was lost). */
data class BinFile(val uri: String, val name: String, val isDirectory: Boolean, val sizeBytes: Long)

/** Persists the bin's index; writes must be atomic (all or nothing). */
interface RecycleIndexStore {
    fun read(): String?
    fun write(text: String)
}

/** File operations the bin needs; the Android version uses the Storage Access Framework. */
interface RecycleFileOps {
    fun locationAvailable(rootUri: String): Boolean
    fun itemExists(uri: String): Boolean
    /** The hidden bin folder at the top of [rootUri]; created when [create]. */
    fun binFolder(rootUri: String, create: Boolean): String?
    /** The folder at [segments] under [rootUri]; missing folders are created when [create]. */
    fun folder(rootUri: String, segments: List<String>, create: Boolean): String?
    fun nameTaken(folderUri: String, name: String): Boolean
    /** Renames the item to [binName] and moves it into the bin folder; returns its new URI or null (item unchanged). */
    fun moveIntoBin(itemUri: String, itemName: String, parentUri: String, binFolderUri: String, binName: String): String?
    /** Moves an item out of the bin folder into [destFolderUri] and gives it [finalName]. */
    fun moveOutOfBin(binItemUri: String, binFolderUri: String, destFolderUri: String, finalName: String): Boolean
    fun delete(uri: String): Boolean
    fun listBin(binFolderUri: String): List<BinFile>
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

    // ----- Index file: {"version":2,"roots":[...],"entries":[...]}; version 1 (FoldDesk ≤1.20.2) was a bare array. -----

    data class Index(val roots: Set<String>, val entries: List<RecycledEntry>)

    private val json = Json { ignoreUnknownKeys = true }

    fun decode(text: String?): Index {
        if (text.isNullOrBlank()) return Index(emptySet(), emptyList())
        return runCatching {
            val el = json.parseToJsonElement(text)
            val (roots, arr) = when (el) {
                is JsonArray -> emptySet<String>() to el
                is JsonObject -> (el["roots"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }?.toSet() ?: emptySet()) to
                    (el["entries"]?.jsonArray ?: JsonArray(emptyList()))
                else -> emptySet<String>() to JsonArray(emptyList())
            }
            val entries = arr.mapNotNull { e ->
                runCatching {
                    val o = e.jsonObject
                    RecycledEntry(
                        binUri = o["binUri"]!!.jsonPrimitive.content,
                        name = o["name"]!!.jsonPrimitive.content,
                        rootUri = o["rootUri"]!!.jsonPrimitive.content,
                        segments = o["segments"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                        deletedAt = o["deletedAt"]?.jsonPrimitive?.longOrNull ?: 0L,
                        // v1 wrote "dir"/"size"; v2 writes the same keys.
                        isDirectory = o["dir"]?.jsonPrimitive?.booleanOrNull ?: false,
                        sizeBytes = o["size"]?.jsonPrimitive?.longOrNull ?: 0L
                    )
                }.getOrNull()
            }
            Index(roots + entries.map { it.rootUri }, entries)
        }.getOrDefault(Index(emptySet(), emptyList()))
    }

    fun encode(index: Index): String {
        val obj = kotlinx.serialization.json.buildJsonObject {
            put("version", kotlinx.serialization.json.JsonPrimitive(2))
            put("roots", JsonArray(index.roots.sorted().map { kotlinx.serialization.json.JsonPrimitive(it) }))
            put("entries", JsonArray(index.entries.map { e ->
                kotlinx.serialization.json.buildJsonObject {
                    put("binUri", kotlinx.serialization.json.JsonPrimitive(e.binUri))
                    put("name", kotlinx.serialization.json.JsonPrimitive(e.name))
                    put("rootUri", kotlinx.serialization.json.JsonPrimitive(e.rootUri))
                    put("segments", JsonArray(e.segments.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                    put("deletedAt", kotlinx.serialization.json.JsonPrimitive(e.deletedAt))
                    put("dir", kotlinx.serialization.json.JsonPrimitive(e.isDirectory))
                    put("size", kotlinx.serialization.json.JsonPrimitive(e.sizeBytes))
                }
            }))
        }
        return obj.toString()
    }
}

/**
 * FoldDesk's own Recycle Bin. Deleted items are moved (not copied) into a hidden ".FoldDesk Recycle Bin" folder at the
 * top of the same allowed location, and an index remembers where each came from.
 *
 * Data safety:
 * - The location is recorded in the index *before* the move, so if FoldDesk is killed mid-delete, the next listing
 *   finds the file in the bin folder and adds it back ("recovered", restorable to the top of its location).
 * - Items on a location that is temporarily unavailable (drive unplugged) are kept, never dropped.
 * - Only FoldDesk's own bin is ever emptied here; Android's media trash and Samsung's trash are separate.
 */
class RecycleBinCore(
    private val store: RecycleIndexStore,
    private val ops: RecycleFileOps,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()

    private fun load(): RecyclePolicy.Index = RecyclePolicy.decode(runCatching { store.read() }.getOrNull())
    private fun save(index: RecyclePolicy.Index) = store.write(RecyclePolicy.encode(index))

    fun list(): List<ListedEntry> = synchronized(lock) {
        val index = load()
        val entries = index.entries.toMutableList()
        val available = (index.roots + entries.map { it.rootUri }).associateWith { runCatching { ops.locationAvailable(it) }.getOrDefault(false) }
        // Recover items that are in a bin folder but not in the index (FoldDesk was stopped mid-delete).
        for ((root, ok) in available) {
            if (!ok) continue
            val bin = runCatching { ops.binFolder(root, create = false) }.getOrNull() ?: continue
            val known = entries.map { it.binUri }.toSet()
            runCatching { ops.listBin(bin) }.getOrDefault(emptyList()).forEach { f ->
                if (f.uri in known) return@forEach
                val (stamp, name) = RecyclePolicy.parseBinName(f.name) ?: (now() to f.name)
                entries += RecycledEntry(f.uri, name, root, emptyList(), stamp, f.isDirectory, f.sizeBytes)
            }
        }
        // Drop entries whose file is gone, but only where the location can actually be checked.
        val kept = entries.filter { e -> available[e.rootUri] != true || runCatching { ops.itemExists(e.binUri) }.getOrDefault(true) }
        val updated = RecyclePolicy.Index(index.roots + kept.map { it.rootUri }, kept)
        if (updated != index) save(updated)
        kept.sortedByDescending { it.deletedAt }.map { e ->
            ListedEntry(e, when {
                available[e.rootUri] != true -> RestoreAvailability.LOCATION_UNAVAILABLE
                runCatching { ops.folder(e.rootUri, e.segments, create = false) }.getOrNull() == null -> RestoreAvailability.FOLDER_MISSING
                else -> RestoreAvailability.READY
            })
        }
    }

    /** Moves an item into the bin. Returns false (item untouched) if this location can't move files (some cloud folders). */
    fun recycle(itemUri: String, name: String, isDirectory: Boolean, sizeBytes: Long, rootUri: String, segments: List<String>, parentUri: String): Boolean =
        synchronized(lock) {
            val bin = runCatching { ops.binFolder(rootUri, create = true) }.getOrNull() ?: return false
            val before = load()
            if (rootUri !in before.roots) save(before.copy(roots = before.roots + rootUri))
            val stamp = now()
            val moved = runCatching { ops.moveIntoBin(itemUri, name, parentUri, bin, RecyclePolicy.binName(stamp, name)) }.getOrNull() ?: return false
            val index = load()
            save(index.copy(roots = index.roots + rootUri, entries = index.entries + RecycledEntry(moved, name, rootUri, segments, stamp, isDirectory, sizeBytes)))
            true
        }

    fun restore(entry: RecycledEntry, target: RestoreTarget = RestoreTarget.ORIGINAL): RestoreResult = synchronized(lock) {
        if (!runCatching { ops.locationAvailable(entry.rootUri) }.getOrDefault(false)) return RestoreResult.LocationUnavailable
        if (!runCatching { ops.itemExists(entry.binUri) }.getOrDefault(false)) {
            removeFromIndex(entry); return RestoreResult.ItemMissing
        }
        val dest = runCatching {
            when (target) {
                RestoreTarget.ORIGINAL -> ops.folder(entry.rootUri, entry.segments, create = false)
                RestoreTarget.RECREATE_ORIGINAL -> ops.folder(entry.rootUri, entry.segments, create = true)
                RestoreTarget.TOP_OF_LOCATION -> ops.folder(entry.rootUri, emptyList(), create = false)
            }
        }.getOrNull()
        if (dest == null) {
            return if (target == RestoreTarget.ORIGINAL) RestoreResult.FolderMissing
            else RestoreResult.Failed("couldn't open or create the destination folder")
        }
        val bin = runCatching { ops.binFolder(entry.rootUri, create = false) }.getOrNull()
            ?: return RestoreResult.Failed("the Recycle Bin folder is missing")
        val finalName = RecyclePolicy.restoreName(entry.name, entry.isDirectory) { runCatching { ops.nameTaken(dest, it) }.getOrDefault(true) }
        val ok = runCatching { ops.moveOutOfBin(entry.binUri, bin, dest, finalName) }.getOrDefault(false)
        if (!ok) return RestoreResult.Failed("Android didn't allow moving it back")
        removeFromIndex(entry)
        RestoreResult.Restored(finalName, renamed = finalName != entry.name)
    }

    /** Deletes one item for good. True if it's gone afterwards. */
    fun deleteForever(entry: RecycledEntry): Boolean = synchronized(lock) {
        if (!runCatching { ops.locationAvailable(entry.rootUri) }.getOrDefault(false)) return false
        val gone = runCatching { ops.delete(entry.binUri) }.getOrDefault(false) || !runCatching { ops.itemExists(entry.binUri) }.getOrDefault(true)
        if (gone) removeFromIndex(entry)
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

    /** Deletes items older than [retentionDays] (null or ≤0 = keep everything). Returns how many were deleted. */
    fun purgeExpired(retentionDays: Int?): Int {
        if (retentionDays == null || retentionDays <= 0) return 0
        val t = now()
        return list().filter { RecyclePolicy.isExpired(it.entry.deletedAt, t, retentionDays) && it.availability != RestoreAvailability.LOCATION_UNAVAILABLE }
            .count { deleteForever(it.entry) }
    }

    private fun removeFromIndex(entry: RecycledEntry) {
        val index = load()
        save(index.copy(entries = index.entries.filterNot { it.binUri == entry.binUri }))
    }
}
