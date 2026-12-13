package com.folddesk.os.files

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.PriorityQueue
import kotlin.coroutines.coroutineContext

/** What a file is, for the storage breakdown. */
enum class StorageKind(val label: String) { IMAGE("Images"), VIDEO("Videos"), AUDIO("Audio"), OTHER("Documents & other") }

data class LargeFile(
    val name: String,
    /** Folder as people see it, e.g. "DCIM/Camera". */
    val folder: String,
    val bytes: Long,
    val modifiedMillis: Long,
    val mimeType: String,
    val uri: Uri,
    val kind: StorageKind,
    /** True for photos/videos/audio found through Android's media index (they can go to the phone's Trash). */
    val isMedia: Boolean
)

data class FolderUsage(val path: String, val bytes: Long, val files: Int)

data class AppUsage(val packageName: String, val label: String, val appBytes: Long, val dataBytes: Long, val cacheBytes: Long) {
    val totalBytes: Long get() = appBytes + dataBytes
}

data class StorageCategory(val key: String, val label: String, val bytes: Long)

data class StorageReport(
    val totalBytes: Long,
    val freeBytes: Long,
    val categories: List<StorageCategory>,
    val largestFiles: List<LargeFile>,
    val folders: List<FolderUsage>,
    /** Null when Usage access isn't allowed. */
    val apps: List<AppUsage>?,
    val appsCacheBytes: Long,
    val hasMediaAccess: Boolean,
    val hasUsageAccess: Boolean,
    val scannedAllowedFolders: Int,
    val scannedFiles: Int,
    val finishedAtMillis: Long
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
}

data class StorageSuggestion(val title: String, val detail: String, val action: SuggestionAction)

enum class SuggestionAction { SHOW_VIDEOS, SHOW_IMAGES, SHOW_AUDIO, SHOW_OTHER, SHOW_ALL_LARGE, SHOW_APPS, ALLOW_MEDIA, ALLOW_USAGE, ADD_FOLDERS, NONE }

/**
 * Finds what uses the phone's storage, like Windows' Settings › Storage plus a large-file finder.
 *  - Photos, videos and audio: Android's media index (needs the media permission FoldDesk already asks for).
 *  - Documents, archives, APKs…: the phone folders allowed in File Explorer (Android shows other apps' files
 *    only through those).
 *  - Apps: Android's storage stats (needs "Usage access", switched on once in Android's settings).
 *  - Whatever is left of the used space is "System & other" (Android itself, app files FoldDesk can't see).
 * Read-only: nothing is changed by a scan.
 */
object StorageAnalyzer {
    const val LARGE_FILE_MIN_BYTES = 10L * 1024 * 1024
    private const val KEEP_LARGEST = 300
    private const val MAX_TREE_ENTRIES = 300_000

    fun hasMediaAccess(context: Context): Boolean = PhoneTrash.hasPermission(context)

    fun hasUsageAccess(context: Context): Boolean = runCatching {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** "DCIM/Camera/" → "DCIM/Camera"; deep paths keep their first [depth] parts. */
    fun folderOf(relativePath: String?, depth: Int = 2): String {
        val parts = relativePath.orEmpty().split('/').filter { it.isNotBlank() }
        if (parts.isEmpty()) return "Phone storage"
        // Android/media/<app>/… : keep the app's folder (e.g. WhatsApp media), it's what people recognise.
        val keep = if (parts.size >= 3 && parts[0].equals("Android", true) && parts[1].equals("media", true)) depth + 2 else depth
        return parts.take(keep).joinToString("/")
    }

    fun kindOf(mime: String?, name: String): StorageKind {
        val m = mime.orEmpty().lowercase()
        return when {
            m.startsWith("image/") -> StorageKind.IMAGE
            m.startsWith("video/") -> StorageKind.VIDEO
            m.startsWith("audio/") -> StorageKind.AUDIO
            else -> when (name.substringAfterLast('.', "").lowercase()) {
                "jpg", "jpeg", "png", "heic", "heif", "webp", "gif", "dng", "raw" -> StorageKind.IMAGE
                "mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v" -> StorageKind.VIDEO
                "mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "amr" -> StorageKind.AUDIO
                else -> StorageKind.OTHER
            }
        }
    }

    /** Keeps the N biggest files seen, without holding every file in memory. */
    class Largest(private val keep: Int = KEEP_LARGEST, private val minBytes: Long = LARGE_FILE_MIN_BYTES) {
        private val heap = PriorityQueue<LargeFile>(compareBy { it.bytes })
        fun offer(f: LargeFile) {
            if (f.bytes < minBytes) return
            if (heap.size < keep) heap.add(f)
            else if (f.bytes > (heap.peek()?.bytes ?: 0L)) { heap.poll(); heap.add(f) }
        }
        fun sortedDesc(): List<LargeFile> = heap.sortedByDescending { it.bytes }
    }

    /** Adds bytes to folders, keyed by path. */
    class FolderTotals {
        private val bytes = HashMap<String, Long>()
        private val count = HashMap<String, Int>()
        fun add(path: String, size: Long) {
            bytes[path] = (bytes[path] ?: 0L) + size.coerceAtLeast(0L)
            count[path] = (count[path] ?: 0) + 1
        }
        fun top(n: Int): List<FolderUsage> = bytes.entries.sortedByDescending { it.value }.take(n)
            .map { FolderUsage(it.key, it.value, count[it.key] ?: 0) }
    }

    /** The coloured parts of the storage bar. "System & other" is what's used but not found by the scan. */
    fun categories(totalBytes: Long, freeBytes: Long, byKind: Map<StorageKind, Long>, appsBytes: Long?): List<StorageCategory> {
        val used = (totalBytes - freeBytes).coerceAtLeast(0L)
        val list = mutableListOf<StorageCategory>()
        if (appsBytes != null) list += StorageCategory("apps", "Apps", appsBytes.coerceAtLeast(0L))
        StorageKind.values().forEach { k -> list += StorageCategory(k.name.lowercase(), k.label, (byKind[k] ?: 0L).coerceAtLeast(0L)) }
        val known = list.sumOf { it.bytes }
        // Never draw more than the space that's really used (counts can overlap a little).
        val scale = if (known > used && known > 0) used.toDouble() / known else 1.0
        val scaled = list.map { it.copy(bytes = (it.bytes * scale).toLong()) }
        val other = (used - scaled.sumOf { it.bytes }).coerceAtLeast(0L)
        return scaled + StorageCategory("system", if (appsBytes == null) "System, apps & other" else "System & other", other)
    }

    fun suggestions(r: StorageReport): List<StorageSuggestion> {
        val out = mutableListOf<StorageSuggestion>()
        fun gb(b: Long) = DriveCapacities.formatGb(b)
        if (!r.hasMediaAccess) out += StorageSuggestion("See photos, videos and music",
            "Allow access to media so FoldDesk can measure them and find the biggest ones.", SuggestionAction.ALLOW_MEDIA)
        if (!r.hasUsageAccess) out += StorageSuggestion("See how much each app uses",
            "Turn on Usage access for FoldDesk once in Android's settings.", SuggestionAction.ALLOW_USAGE)
        if (r.scannedAllowedFolders == 0) out += StorageSuggestion("Include Download and Documents",
            "Allow those folders in File Explorer to find large PDFs, archives and APKs too.", SuggestionAction.ADD_FOLDERS)
        val videos = r.largestFiles.filter { it.kind == StorageKind.VIDEO }
        if (videos.size >= 3) {
            val top = videos.take(10)
            out += StorageSuggestion("Large videos: ${gb(top.sumOf { it.bytes })} in ${top.size} files",
                "The biggest is ${videos[0].name} (${gb(videos[0].bytes)}). Move them to Google Drive or delete those you don't need.",
                SuggestionAction.SHOW_VIDEOS)
        }
        val other = r.largestFiles.filter { it.kind == StorageKind.OTHER }
        if (other.isNotEmpty()) out += StorageSuggestion("Large documents, archives and installers: ${gb(other.sumOf { it.bytes })}",
            "Old downloads and .apk installers are often safe to remove.", SuggestionAction.SHOW_OTHER)
        r.folders.firstOrNull { it.path.contains("com.whatsapp", true) }?.let {
            out += StorageSuggestion("WhatsApp media: ${gb(it.bytes)}", "Forwarded videos and photos pile up here (${it.path}).", SuggestionAction.SHOW_ALL_LARGE)
        }
        r.folders.firstOrNull { it.path.contains("Screenshots", true) && it.bytes > 500L * 1024 * 1024 }?.let {
            out += StorageSuggestion("Screenshots: ${gb(it.bytes)}", "${it.files} screenshots in ${it.path}.", SuggestionAction.SHOW_IMAGES)
        }
        if (r.appsCacheBytes > 500L * 1024 * 1024) out += StorageSuggestion("App cache: ${gb(r.appsCacheBytes)}",
            "Apps rebuild their cache when needed. Clear it per app from App info (Storage › Clear cache).", SuggestionAction.SHOW_APPS)
        if (out.none { it.action == SuggestionAction.SHOW_VIDEOS || it.action == SuggestionAction.SHOW_OTHER } && r.largestFiles.isNotEmpty())
            out += StorageSuggestion("Largest files: ${gb(r.largestFiles.take(20).sumOf { it.bytes })} in the top ${minOf(20, r.largestFiles.size)}",
                "Review them and delete what you no longer need.", SuggestionAction.SHOW_ALL_LARGE)
        return out
    }

    /** Plain-text summary to paste into a Claude chat for advice. No file contents, only names, folders and sizes. */
    fun reportText(r: StorageReport, appVersion: String): String = buildString {
        fun gb(b: Long) = DriveCapacities.formatGb(b)
        appendLine("FoldDesk storage report ($appVersion)")
        appendLine("Phone storage: ${gb(r.usedBytes)} used of ${gb(r.totalBytes)} (${gb(r.freeBytes)} free)")
        appendLine()
        appendLine("Breakdown:")
        r.categories.filter { it.bytes > 0 }.sortedByDescending { it.bytes }.forEach { appendLine("  ${it.label}: ${gb(it.bytes)}") }
        if (!r.hasMediaAccess) appendLine("  (photos/videos/audio not measured: media access is off)")
        if (!r.hasUsageAccess) appendLine("  (apps not measured separately: Usage access is off)")
        appendLine()
        appendLine("Biggest folders:")
        r.folders.take(20).forEach { appendLine("  ${it.path}: ${gb(it.bytes)} (${it.files} files)") }
        appendLine()
        appendLine("Largest files:")
        r.largestFiles.take(40).forEach { appendLine("  ${gb(it.bytes)}  ${it.folder}/${it.name}") }
        r.apps?.takeIf { it.isNotEmpty() }?.let { apps ->
            appendLine()
            appendLine("Largest apps (app + data, cache):")
            apps.take(15).forEach { appendLine("  ${it.label}: ${gb(it.totalBytes)} (cache ${gb(it.cacheBytes)})") }
        }
        appendLine()
        append("Please suggest what I can safely clean up or move, and how to organise these folders.")
    }

    /**
     * Scans the phone. [allowedTrees] are the File Explorer folders (SAF tree URIs). Cancellable; reports
     * progress through [onProgress]. Never throws for a single unreadable folder or file.
     */
    suspend fun analyze(context: Context, allowedTrees: List<String>, onProgress: (String) -> Unit): StorageReport = withContext(Dispatchers.IO) {
        val drive = DriveCapacities.read(context).firstOrNull { it.isInternal }
        val total = drive?.totalBytes ?: 0L
        val free = drive?.freeBytes ?: 0L
        val byKind = HashMap<StorageKind, Long>()
        val largest = Largest()
        val folders = FolderTotals()
        var scanned = 0
        val media = hasMediaAccess(context)

        // 1. Photos, videos, audio from Android's media index (phone storage only, not SD cards).
        if (media) {
            val volume = if (Build.VERSION.SDK_INT >= 29) MediaStore.VOLUME_EXTERNAL_PRIMARY else "external"
            val collections = listOf(
                StorageKind.IMAGE to MediaStore.Images.Media.getContentUri(volume),
                StorageKind.VIDEO to MediaStore.Video.Media.getContentUri(volume),
                StorageKind.AUDIO to MediaStore.Audio.Media.getContentUri(volume)
            )
            collections.forEach { (kind, collection) ->
                onProgress("Measuring ${kind.label.lowercase()}…")
                runCatching {
                    context.contentResolver.query(
                        collection,
                        arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE,
                            MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.MIME_TYPE),
                        null, null, null
                    )?.use { c ->
                        val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                        val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                        val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                        val iDate = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                        val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                        val iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                        while (c.moveToNext()) {
                            if (scanned % 500 == 0) coroutineContext.ensureActive()
                            scanned++
                            val size = c.getLong(iSize).coerceAtLeast(0L)
                            byKind[kind] = (byKind[kind] ?: 0L) + size
                            val folder = folderOf(c.getString(iPath))
                            folders.add(folder, size)
                            largest.offer(LargeFile(
                                name = c.getString(iName) ?: "Untitled", folder = folder, bytes = size,
                                modifiedMillis = c.getLong(iDate) * 1000L, mimeType = c.getString(iMime) ?: "",
                                uri = android.content.ContentUris.withAppendedId(collection, c.getLong(iId)), kind = kind, isMedia = true
                            ))
                        }
                    }
                }
            }
        }

        coroutineContext.ensureActive()

        // 2. Other files in the folders allowed in File Explorer (media there is already counted above).
        val seen = HashSet<String>()
        var trees = 0
        allowedTrees.distinct().forEach { tree ->
            val treeUri = runCatching { Uri.parse(tree) }.getOrNull() ?: return@forEach
            val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return@forEach
            if (treeUri.authority != ExplorerPolicy.EXTERNAL_STORAGE_AUTHORITY) return@forEach // phone storage only
            trees++
            val rootLabel = rootId.substringAfter(':').ifBlank { "Phone storage" }
            onProgress("Scanning $rootLabel…")
            val queue = ArrayDeque<Pair<String, String>>().apply { add(rootId to rootLabel) }
            while (queue.isNotEmpty() && seen.size < MAX_TREE_ENTRIES) {
                coroutineContext.ensureActive()
                val (docId, path) = queue.removeFirst()
                if (!seen.add("${treeUri.authority}|$docId|dir")) continue
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                runCatching {
                    context.contentResolver.query(
                        children,
                        arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE,
                            DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                        null, null, null
                    )?.use { c ->
                        while (c.moveToNext()) {
                            val id = c.getString(0) ?: continue
                            val name = c.getString(1) ?: continue
                            val mime = c.getString(2).orEmpty()
                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                if (name != RecycleBin.BIN_FOLDER) queue.add(id to "$path/$name")
                                continue
                            }
                            if (!seen.add("${treeUri.authority}|$id")) continue
                            scanned++
                            val kind = kindOf(mime, name)
                            if (media && kind != StorageKind.OTHER) continue // already counted from the media index
                            val size = if (c.isNull(3)) 0L else c.getLong(3).coerceAtLeast(0L)
                            byKind[kind] = (byKind[kind] ?: 0L) + size
                            val folder = folderOf(path, depth = 3)
                            folders.add(folder, size)
                            largest.offer(LargeFile(name, path, size, if (c.isNull(4)) 0L else c.getLong(4), mime,
                                DocumentsContract.buildDocumentUriUsingTree(treeUri, id), kind, isMedia = false))
                        }
                    }
                }
            }
        }

        // 3. Apps (with Usage access).
        val usage = hasUsageAccess(context)
        var appsTotal: Long? = null
        var cache = 0L
        var apps: List<AppUsage>? = null
        if (usage && Build.VERSION.SDK_INT >= 26) {
            onProgress("Measuring apps…")
            runCatching {
                val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
                val user = Process.myUserHandle()
                val all = ssm.queryStatsForUser(StorageManager.UUID_DEFAULT, user)
                appsTotal = all.appBytes + all.dataBytes
                cache = all.cacheBytes
                val pm = context.packageManager
                apps = pm.getInstalledApplications(0).mapNotNull { ai ->
                    runCatching {
                        val s = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, user)
                        AppUsage(ai.packageName, pm.getApplicationLabel(ai).toString(), s.appBytes, s.dataBytes, s.cacheBytes)
                    }.getOrNull()
                }.sortedByDescending { it.totalBytes }
            }
        }

        StorageReport(
            totalBytes = total, freeBytes = free,
            categories = categories(total, free, byKind, appsTotal),
            largestFiles = largest.sortedDesc(),
            folders = folders.top(40),
            apps = apps, appsCacheBytes = cache,
            hasMediaAccess = media, hasUsageAccess = usage,
            scannedAllowedFolders = trees, scannedFiles = scanned,
            finishedAtMillis = System.currentTimeMillis()
        )
    }
}
