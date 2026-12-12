package com.folddesk.os.files

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Atomic index file: written to a temporary file, then renamed over the old one. */
private class FileIndexStore(private val file: File) : RecycleIndexStore {
    override fun read(): String? = if (file.exists()) file.readText() else null
    override fun write(text: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) { file.writeText(text); tmp.delete() }
    }
}

/** [RecycleFileOps] through the Storage Access Framework (the folders the user allowed). */
private class SafRecycleOps(private val context: Context) : RecycleFileOps {
    private val cr get() = context.contentResolver

    private fun root(rootUri: String): DocumentFile? = runCatching { DocumentFile.fromTreeUri(context, Uri.parse(rootUri)) }.getOrNull()

    override fun locationAvailable(rootUri: String): Boolean = runCatching {
        val r = root(rootUri) ?: return false
        r.exists() && r.canRead()
    }.getOrDefault(false)

    override fun itemExists(uri: String): Boolean =
        runCatching { DocumentFile.fromSingleUri(context, Uri.parse(uri))?.exists() == true }.getOrDefault(false)

    override fun binFolder(rootUri: String, create: Boolean): String? {
        val r = root(rootUri) ?: return null
        val existing = r.findFile(RecycleBin.BIN_FOLDER)?.takeIf { it.isDirectory }
        return (existing ?: if (create) r.createDirectory(RecycleBin.BIN_FOLDER) else null)?.uri?.toString()
    }

    override fun folder(rootUri: String, segments: List<String>, create: Boolean): String? {
        var dir = root(rootUri)?.takeIf { it.exists() } ?: return null
        for (s in segments) {
            dir = dir.findFile(s)?.takeIf { it.isDirectory } ?: (if (create) dir.createDirectory(s) else null) ?: return null
        }
        return dir.uri.toString()
    }

    private fun children(folderUri: String): List<BinFile> = runCatching {
        val uri = Uri.parse(folderUri)
        val docId = DocumentsContract.getDocumentId(uri)
        val q = DocumentsContract.buildChildDocumentsUriUsingTree(uri, docId)
        val out = mutableListOf<BinFile>()
        cr.query(q, arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE
        ), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                out += BinFile(
                    DocumentsContract.buildDocumentUriUsingTree(uri, c.getString(0)).toString(),
                    c.getString(1).orEmpty(),
                    c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR,
                    if (c.isNull(3)) 0L else c.getLong(3)
                )
            }
        }
        out
    }.getOrDefault(emptyList())

    override fun nameTaken(folderUri: String, name: String): Boolean = children(folderUri).any { it.name == name }

    override fun moveIntoBin(itemUri: String, itemName: String, parentUri: String, binFolderUri: String, binName: String): String? {
        val item = Uri.parse(itemUri)
        val renamed = runCatching { DocumentsContract.renameDocument(cr, item, binName) }.getOrNull() ?: item
        val moved = runCatching { DocumentsContract.moveDocument(cr, renamed, Uri.parse(parentUri), Uri.parse(binFolderUri)) }.getOrNull()
        if (moved == null && renamed != item) runCatching { DocumentsContract.renameDocument(cr, renamed, itemName) }
        return moved?.toString()
    }

    override fun moveOutOfBin(binItemUri: String, binFolderUri: String, destFolderUri: String, finalName: String): Boolean {
        val moved = runCatching { DocumentsContract.moveDocument(cr, Uri.parse(binItemUri), Uri.parse(binFolderUri), Uri.parse(destFolderUri)) }.getOrNull()
            ?: return false
        runCatching { DocumentsContract.renameDocument(cr, moved, finalName) }
        return true
    }

    override fun delete(uri: String): Boolean = runCatching { DocumentsContract.deleteDocument(cr, Uri.parse(uri)) }.getOrDefault(false)

    override fun listBin(binFolderUri: String): List<BinFile> = children(binFolderUri)
}

/**
 * A Windows-style Recycle Bin for File Explorer (see [RecycleBinCore] for the rules). Android has no shared Recycle
 * Bin for apps, so deleted items are moved into a hidden ".FoldDesk Recycle Bin" folder at the top of the same
 * allowed folder. Some cloud folders don't support moving; those items can only be deleted permanently.
 */
class RecycleBin(private val context: Context) {
    private val core = RecycleBinCore(FileIndexStore(File(context.filesDir, "recycle_bin.json")), SafRecycleOps(context))
    private val prefs get() = context.getSharedPreferences("recycle_bin", Context.MODE_PRIVATE)

    /** Days after which items are deleted for good; 0 = keep until the user empties the bin (the default). */
    var retentionDays: Int
        get() = prefs.getInt("retention_days", 0)
        set(v) { prefs.edit().putInt("retention_days", v.coerceAtLeast(0)).apply() }

    suspend fun list(): List<ListedEntry> = withContext(Dispatchers.IO) {
        core.purgeExpired(retentionDays)
        core.list()
    }

    /** Moves [item] (inside [parentDocUri], at [segments] under [rootUri]) into the bin. False if this folder can't move files. */
    suspend fun recycle(item: SafFileItem, rootUri: String, segments: List<String>, parentDocUri: Uri): Boolean = withContext(Dispatchers.IO) {
        core.recycle(item.uri.toString(), item.name, item.isDirectory, item.sizeBytes, rootUri, segments, parentDocUri.toString())
    }

    suspend fun restore(entry: RecycledEntry, target: RestoreTarget = RestoreTarget.ORIGINAL): RestoreResult =
        withContext(Dispatchers.IO) { core.restore(entry, target) }

    suspend fun deleteForever(entry: RecycledEntry): Boolean = withContext(Dispatchers.IO) { core.deleteForever(entry) }

    suspend fun emptyAll(): EmptyResult = withContext(Dispatchers.IO) { core.emptyAll() }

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
