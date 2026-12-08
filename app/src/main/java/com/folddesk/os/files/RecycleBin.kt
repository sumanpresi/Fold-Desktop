package com.folddesk.os.files

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One deleted item waiting in FoldDesk's Recycle bin. */
data class RecycledEntry(
    val binUri: String,
    val name: String,
    val rootUri: String,
    val segments: List<String>,
    val deletedAt: Long,
    val isDirectory: Boolean,
    val sizeBytes: Long
) {
    /** "Documents › Reports" style original location for the list. */
    fun locationLabel(rootLabel: String): String = (listOf(rootLabel) + segments).joinToString(" › ")
}

/**
 * A Windows-style Recycle bin for File Explorer. Android has no shared Recycle bin for apps, so deleted items are
 * moved (not copied) into a hidden ".FoldDesk Recycle Bin" folder at the top of the same allowed folder, and a small
 * index in FoldDesk's private storage remembers where each came from. Restore moves it back; Empty deletes for good.
 * Some cloud folders don't support moving; those items can only be deleted permanently.
 */
class RecycleBin(private val context: Context) {
    private val indexFile = File(context.filesDir, "recycle_bin.json")

    @Synchronized
    private fun load(): MutableList<RecycledEntry> = runCatching {
        val arr = JSONArray(indexFile.readText())
        MutableList(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val segs = o.optJSONArray("segments")
            RecycledEntry(
                o.getString("binUri"), o.getString("name"), o.getString("rootUri"),
                List(segs?.length() ?: 0) { segs!!.getString(it) },
                o.optLong("deletedAt"), o.optBoolean("dir"), o.optLong("size")
            )
        }
    }.getOrDefault(mutableListOf())

    @Synchronized
    private fun save(list: List<RecycledEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(JSONObject().apply {
                put("binUri", e.binUri); put("name", e.name); put("rootUri", e.rootUri)
                put("segments", JSONArray(e.segments)); put("deletedAt", e.deletedAt)
                put("dir", e.isDirectory); put("size", e.sizeBytes)
            })
        }
        runCatching { indexFile.writeText(arr.toString()) }
    }

    /** Items still present in a bin folder (entries whose file vanished are dropped). */
    suspend fun list(): List<RecycledEntry> = withContext(Dispatchers.IO) {
        val all = load()
        val alive = all.filter { e -> runCatching { DocumentFile.fromSingleUri(context, Uri.parse(e.binUri))?.exists() == true }.getOrDefault(false) }
        if (alive.size != all.size) save(alive)
        alive.sortedByDescending { it.deletedAt }
    }

    /** Moves [item] (inside [parentDocUri], at [segments] under [rootUri]) into the bin. Returns false if this folder can't move files. */
    suspend fun recycle(item: SafFileItem, rootUri: String, segments: List<String>, parentDocUri: Uri): Boolean = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val root = DocumentFile.fromTreeUri(context, Uri.parse(rootUri)) ?: return@withContext false
        val bin = root.findFile(BIN_FOLDER)?.takeIf { it.isDirectory } ?: root.createDirectory(BIN_FOLDER) ?: return@withContext false
        val stamp = System.currentTimeMillis()
        // Unique name first, so two deleted "Report.pdf" files never clash inside the bin.
        val renamed = runCatching { DocumentsContract.renameDocument(cr, item.uri, ".del${stamp}_${item.name}") }.getOrNull() ?: item.uri
        val moved = runCatching { DocumentsContract.moveDocument(cr, renamed, parentDocUri, bin.uri) }.getOrNull()
        if (moved == null) {
            if (renamed != item.uri) runCatching { DocumentsContract.renameDocument(cr, renamed, item.name) }
            return@withContext false
        }
        val list = load()
        list += RecycledEntry(moved.toString(), item.name, rootUri, segments, stamp, item.isDirectory, item.sizeBytes)
        save(list)
        true
    }

    /** Moves an entry back to its folder (or the top folder if that is gone) with its old name. */
    suspend fun restore(entry: RecycledEntry): Boolean = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val root = DocumentFile.fromTreeUri(context, Uri.parse(entry.rootUri)) ?: return@withContext false
        val bin = root.findFile(BIN_FOLDER) ?: return@withContext false
        var target: DocumentFile = root
        for (s in entry.segments) target = target.findFile(s)?.takeIf { it.isDirectory } ?: break
        val moved = runCatching { DocumentsContract.moveDocument(cr, Uri.parse(entry.binUri), bin.uri, target.uri) }.getOrNull()
            ?: return@withContext false
        val finalName = if (target.findFile(entry.name) == null) entry.name else {
            val dot = entry.name.lastIndexOf('.')
            if (dot > 0 && !entry.isDirectory) entry.name.substring(0, dot) + " (restored)" + entry.name.substring(dot) else entry.name + " (restored)"
        }
        runCatching { DocumentsContract.renameDocument(cr, moved, finalName) }
        save(load().filterNot { it.binUri == entry.binUri })
        true
    }

    suspend fun deleteForever(entry: RecycledEntry): Boolean = withContext(Dispatchers.IO) {
        val ok = runCatching { DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(entry.binUri)) }.getOrDefault(false)
        if (ok) save(load().filterNot { it.binUri == entry.binUri })
        ok
    }

    companion object {
        const val BIN_FOLDER = ".FoldDesk Recycle Bin"
    }
}

/** An item in Android's own Trash (MediaStore, Android 11+): files other apps moved to the phone's Trash. */
data class PhoneTrashItem(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val expiresAtMillis: Long,
    val folder: String
)

/**
 * The phone's shared Trash. Android 11+ keeps "trashed" photos, videos, music and files in MediaStore for 30 days;
 * FoldDesk lists them in its Recycle bin and restores / deletes them through Android's own confirmation.
 * Apps that keep a private Trash (Samsung Gallery, Samsung My Files) can't be read by any other app; the
 * Recycle bin offers buttons to open those.
 */
object PhoneTrash {
    val supported: Boolean get() = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R

    fun permissions(): Array<String> = if (android.os.Build.VERSION.SDK_INT >= 33) arrayOf(
        android.Manifest.permission.READ_MEDIA_IMAGES,
        android.Manifest.permission.READ_MEDIA_VIDEO,
        android.Manifest.permission.READ_MEDIA_AUDIO
    ) else arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)

    fun hasPermission(context: Context): Boolean = permissions().any {
        androidx.core.content.ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    suspend fun list(context: Context): List<PhoneTrashItem> = withContext(Dispatchers.IO) {
        if (!supported) return@withContext emptyList()
        val out = mutableListOf<PhoneTrashItem>()
        runCatching {
            val collection = android.provider.MediaStore.Files.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL)
            val cols = arrayOf(
                android.provider.MediaStore.MediaColumns._ID,
                android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                android.provider.MediaStore.MediaColumns.SIZE,
                android.provider.MediaStore.MediaColumns.MIME_TYPE,
                android.provider.MediaStore.MediaColumns.DATE_EXPIRES,
                android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE
            )
            val args = android.os.Bundle().apply {
                putInt(android.provider.MediaStore.QUERY_ARG_MATCH_TRASHED, android.provider.MediaStore.MATCH_ONLY)
                putStringArray(android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(android.provider.MediaStore.MediaColumns.DATE_EXPIRES))
                putInt(android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION, android.content.ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            }
            context.contentResolver.query(collection, cols, args, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val mediaType = c.getInt(6)
                    val base = when (mediaType) {
                        android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> android.provider.MediaStore.Images.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL)
                        android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> android.provider.MediaStore.Video.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL)
                        android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> android.provider.MediaStore.Audio.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL)
                        else -> collection
                    }
                    // Android stores a ".trashed-<time>-" prefix in the name while an item is in the Trash.
                    val raw = c.getString(1).orEmpty()
                    val name = raw.replace(Regex("^\\.trashed-\\d+-"), "")
                    out += PhoneTrashItem(
                        uri = android.content.ContentUris.withAppendedId(base, id),
                        name = name.ifBlank { "Item $id" },
                        sizeBytes = c.getLong(2),
                        mimeType = c.getString(3).orEmpty(),
                        expiresAtMillis = c.getLong(4) * 1000,
                        folder = c.getString(5).orEmpty().trimEnd('/')
                    )
                }
            }
        }
        out
    }

    /** Android shows its own "Restore?" confirmation for these. */
    fun restoreRequest(context: Context, uris: List<Uri>): android.app.PendingIntent? = runCatching {
        if (!supported) null else android.provider.MediaStore.createTrashRequest(context.contentResolver, uris, false)
    }.getOrNull()

    /** Android shows its own "Delete permanently?" confirmation for these. */
    fun deleteRequest(context: Context, uris: List<Uri>): android.app.PendingIntent? = runCatching {
        if (!supported) null else android.provider.MediaStore.createDeleteRequest(context.contentResolver, uris)
    }.getOrNull()
}
