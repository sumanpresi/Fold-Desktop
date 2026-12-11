package com.folddesk.os.files

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.folddesk.os.gdrive.DriveFile
import com.folddesk.os.gdrive.GoogleDriveClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Progress of making one folder / file available offline. */
data class OfflineSync(
    val name: String,
    val running: Boolean,
    val doneFiles: Int = 0,
    val totalFiles: Int = 0,
    val doneBytes: Long = 0,
    val totalBytes: Long = 0,
    val error: String? = null,
    val waiting: Boolean = false
) {
    val label: String get() = when {
        waiting -> "Waiting to make $name available offline…"
        totalFiles == 0 && running -> "Finding files in $name…"
        running -> "Making $name available offline: $doneFiles of $totalFiles files"
        error != null -> "$name: $error"
        else -> "$name is available offline"
    }
}

/** One folder or file the user chose to keep offline. */
data class OfflineRoot(
    val key: String,
    val name: String,
    val isFolder: Boolean,
    val complete: Boolean,
    val bytes: Long,
    val files: Int,
    val updatedMillis: Long
)

/** A downloaded copy on the phone. */
data class OfflineCopy(val file: File, val name: String, val mime: String, val modifiedMillis: Long)

/**
 * "Make available offline" for cloud drives (Google Drive, OneDrive), like Windows' "Always keep on this device".
 *
 * Copies live in FoldDesk's private storage (files/offline/, never backed up to the cloud). Folder listings are
 * saved too, so the folder can be browsed with no internet. Google Docs / Sheets / Slides are saved as Word /
 * Excel / PowerPoint files. Everything is keyed by "service|account|id", so the same id in two accounts never mixes.
 */
class OfflineCloudStore private constructor(private val context: Context) {
    private val dir = File(context.filesDir, "offline").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val lock = Mutex()
    /** One download job at a time, so the phone and network aren't swamped. */
    private val worker = Semaphore(1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = mutableMapOf<String, Job>()

    // ---- index (in memory, saved as JSON) ----
    private val roots = LinkedHashMap<String, JSONObject>()
    private val files = HashMap<String, JSONObject>()      // key -> {path, name, mime, modified, size, roots[]}
    private val folders = LinkedHashMap<String, JSONObject>() // key -> {items[], roots[], seen}

    private val _offlineKeys = MutableStateFlow<Set<String>>(emptySet())
    /** Keys of everything stored offline (files, folders inside offline folders, and the chosen roots). */
    val offlineKeys: StateFlow<Set<String>> = _offlineKeys.asStateFlow()
    private val _rootKeys = MutableStateFlow<Set<String>>(emptySet())
    /** Keys of the folders / files the user chose ("Remove offline copy" works on these). */
    val rootKeys: StateFlow<Set<String>> = _rootKeys.asStateFlow()
    private val _syncs = MutableStateFlow<Map<String, OfflineSync>>(emptyMap())
    val syncs: StateFlow<Map<String, OfflineSync>> = _syncs.asStateFlow()

    init { load() }

    fun key(service: String, account: String, id: String) = "$service|$account|$id"

    // ---------- reading ----------

    fun root(key: String): OfflineRoot? = synchronized(roots) { roots[key] }?.let { toRoot(key, it) }

    fun roots(): List<OfflineRoot> = synchronized(roots) { roots.map { (k, v) -> toRoot(k, v) } }

    /** Which chosen folder an item is offline because of (for "Offline with …"). */
    fun rootNameFor(key: String): String? {
        val tags = synchronized(roots) { (files[key] ?: folders[key])?.optJSONArray("roots") } ?: return null
        val first = (0 until tags.length()).map { tags.getString(it) }.firstOrNull() ?: return null
        return synchronized(roots) { roots[first]?.optString("name") }
    }

    /** The saved copy of a file, if it is on the phone. */
    fun copyOf(key: String): OfflineCopy? {
        val e = synchronized(roots) { files[key] } ?: return null
        val f = File(dir, e.optString("path"))
        if (!f.isFile) return null
        return OfflineCopy(f, e.optString("name"), e.optString("mime"), e.optLong("modified"))
    }

    /** A content:// address other apps can open for a saved copy. */
    fun uriOf(copy: OfflineCopy): Uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", copy.file)

    /** The last listing of a folder seen online (null if never seen). */
    fun cachedListing(service: String, account: String, folderId: String): List<DriveFile>? =
        synchronized(roots) { folders[key(service, account, folderId)] }?.optJSONArray("items")?.let(::filesOf)

    /** Searches every saved listing of the account by name (for searching while offline). */
    fun searchCached(service: String, account: String, text: String): List<DriveFile> {
        val prefix = "$service|$account|"
        val all = synchronized(roots) { folders.filterKeys { it.startsWith(prefix) }.values.toList() }
        return all.flatMap { filesOf(it.optJSONArray("items") ?: JSONArray()) }
            .filter { it.name.contains(text, ignoreCase = true) }
            .distinctBy { it.id }
            .sortedWith(compareByDescending<DriveFile> { it.isFolder }.thenBy { it.name.lowercase() })
    }

    /** Remembers a folder listing seen online so it can be browsed later with no internet. */
    fun rememberListing(service: String, account: String, folderId: String, items: List<DriveFile>) {
        scope.launch {
            lock.withLock {
                val k = key(service, account, folderId)
                val old = synchronized(roots) { folders[k] }
                val o = JSONObject().put("items", jsonOf(items)).put("seen", System.currentTimeMillis())
                    .put("roots", old?.optJSONArray("roots") ?: JSONArray())
                synchronized(roots) {
                    folders.remove(k); folders[k] = o
                    // Keep at most 300 listings that no offline folder needs (most recently seen kept).
                    val loose = folders.filter { (_, v) -> (v.optJSONArray("roots")?.length() ?: 0) == 0 }.keys.toList()
                    if (loose.size > 300) loose.take(loose.size - 300).forEach { folders.remove(it) }
                }
                save()
            }
        }
    }

    fun totalBytes(): Long = synchronized(roots) { files.values.sumOf { it.optLong("size") } }

    // ---------- make available offline / update ----------

    /**
     * Downloads [item] (a folder with everything inside, or one file) and keeps it on the phone.
     * Running it again updates the copy: changed files are downloaded again, deleted ones removed.
     */
    fun makeAvailable(client: CloudDriveApi, account: String, item: DriveFile, onDone: (String) -> Unit) {
        val service = client.serviceName
        val rootKey = key(service, account, item.id)
        synchronized(jobs) { if (jobs[rootKey]?.isCompleted == false) return }
        setSync(rootKey, OfflineSync(item.name, running = true, waiting = true))
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            worker.withPermit {
                setSync(rootKey, OfflineSync(item.name, running = true))
                val me = kotlin.coroutines.coroutineContext[Job]
                // Finished jobs leave the list before reporting, so "Update" can be tapped again straight away.
                fun finished() = synchronized(jobs) { if (jobs[rootKey] === me) jobs.remove(rootKey) }
                try {
                    val summary = sync(client, service, account, item, rootKey)
                    setSync(rootKey, null); finished()
                    onDone(summary)
                } catch (e: CancellationException) {
                    markIncomplete(rootKey); setSync(rootKey, null); finished()
                    throw e
                } catch (e: Exception) {
                    markIncomplete(rootKey)
                    val msg = friendly(e)
                    setSync(rootKey, OfflineSync(item.name, running = false, error = msg)); finished()
                    onDone("${item.name} is only partly available offline: $msg. Use \"Update offline copy\" to finish.")
                }
            }
        }
        synchronized(jobs) { jobs[rootKey] = job }
        job.invokeOnCompletion { synchronized(jobs) { if (jobs[rootKey] === job) jobs.remove(rootKey) } }
        job.start()
    }

    fun isSyncing(key: String) = synchronized(jobs) { jobs[key]?.isActive == true }

    fun cancel(key: String) { synchronized(jobs) { jobs[key] }?.cancel() }

    /** "Remove offline copy": deletes the phone copies (the files stay in the cloud). Returns bytes freed. */
    suspend fun remove(key: String): Long {
        synchronized(jobs) { jobs[key] }?.let { it.cancel(); it.join() }
        setSync(key, null)
        return lock.withLock {
            withContext(Dispatchers.IO) {
                var freed = 0L
                synchronized(roots) {
                    roots.remove(key)
                    freed += untag(files, key) { e -> File(dir, e.optString("path")).let { f -> val s = f.length(); f.delete(); f.parentFile?.delete(); s } }
                    untag(folders, key) { 0L }
                }
                save()
                freed
            }
        }
    }

    /** Removes every offline copy of an account (when it is disconnected from FoldDesk). */
    fun removeAccount(account: String) {
        scope.launch {
            val keys = synchronized(roots) { roots.keys.filter { it.split('|').getOrNull(1) == account } }
            keys.forEach { remove(it) }
            lock.withLock {
                synchronized(roots) { folders.keys.filter { it.split('|').getOrNull(1) == account }.forEach { folders.remove(it) } }
                save()
            }
        }
    }

    /**
     * Opening an offline file that changed online downloads it anyway; this puts the fresh download
     * into the offline copy too, so it stays current.
     */
    fun adoptDownload(service: String, account: String, f: DriveFile, downloaded: Uri) {
        val k = key(service, account, f.id)
        if (synchronized(roots) { files[k] } == null) return
        scope.launch {
            lock.withLock {
                val e = synchronized(roots) { files[k] } ?: return@withLock
                val target = File(dir, e.optString("path"))
                val tmp = File(target.parentFile, target.name + ".part")
                val ok = runCatching {
                    context.contentResolver.openInputStream(downloaded)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                    if (!tmp.renameTo(target)) { target.delete(); check(tmp.renameTo(target)) }
                }.isSuccess
                tmp.delete()
                if (ok) { e.put("modified", f.modifiedMillis).put("size", target.length()); save() }
            }
        }
    }

    // ---------- internals ----------

    private suspend fun sync(client: CloudDriveApi, service: String, account: String, item: DriveFile, rootKey: String): String {
        // 1. Find everything (folders are walked breadth-first; listings are saved for offline browsing).
        val found = mutableListOf<DriveFile>()
        val listings = mutableMapOf<String, List<DriveFile>>()
        if (item.isFolder) {
            val queue = ArrayDeque(listOf(item.id))
            while (queue.isNotEmpty()) {
                val id = queue.removeFirst()
                val children = client.list(account, id, null)
                listings[id] = children
                children.forEach { c -> if (c.isFolder) { if (c.id !in listings && c.id !in queue) queue.addLast(c.id) } else found += c }
                setSync(rootKey, OfflineSync(item.name, running = true, totalFiles = 0))
                if (found.size > 20000) throw IllegalStateException("the folder has more than 20,000 files")
            }
        } else found += item

        val wanted = found.filter { !it.isGoogleDoc || exportFormat(client, it) != null }
        val skipped = found.size - wanted.size
        val totalBytes = wanted.sumOf { it.sizeBytes }

        // 2. Room on the phone? (Keep 500 MB free for Android.)
        val existingBytes = synchronized(roots) { wanted.sumOf { files[key(service, account, it.id)]?.optLong("size") ?: 0L } }
        val needed = totalBytes - existingBytes
        val free = dir.usableSpace
        if (needed > 0 && needed + 500L * 1024 * 1024 > free) {
            throw IllegalStateException("not enough space on the phone (needs ${DriveCapacities.formatGb(needed)}, ${DriveCapacities.formatGb(free)} free)")
        }

        // 3. Save listings and tag them with this root.
        lock.withLock {
            synchronized(roots) {
                roots[rootKey] = JSONObject().put("name", item.name).put("folder", item.isFolder).put("complete", false)
                    .put("updated", System.currentTimeMillis()).put("bytes", totalBytes).put("files", wanted.size)
                listings.forEach { (id, children) ->
                    val k = key(service, account, id)
                    val o = JSONObject().put("items", jsonOf(children)).put("seen", System.currentTimeMillis())
                        .put("roots", folders[k]?.optJSONArray("roots") ?: JSONArray())
                    tag(o, rootKey); folders[k] = o
                }
            }
            save()
        }

        // 4. Download what is new or changed.
        var done = 0; var doneBytes = 0L
        setSync(rootKey, OfflineSync(item.name, running = true, totalFiles = wanted.size, totalBytes = totalBytes))
        val accountDir = File(dir, "${safe(service)}/${account.hashCode().toUInt().toString(16)}").apply { mkdirs() }
        for (f in wanted) {
            val k = key(service, account, f.id)
            val existing = synchronized(roots) { files[k] }
            val current = existing != null && existing.optLong("modified") == f.modifiedMillis &&
                File(dir, existing.optString("path")).isFile
            if (!current) {
                val fileDir = File(accountDir, safe(f.id)).apply { mkdirs() }
                val (name, mime) = exportFormat(client, f)?.let { (ext, m) -> "${f.name}.$ext" to m } ?: (f.name to f.mimeType)
                val target = File(fileDir, safe(name))
                val tmp = File(fileDir, safe(name) + ".part")
                try {
                    fetch(client, account, f, tmp)
                    fileDir.listFiles()?.filter { it != tmp }?.forEach { it.delete() }
                    if (!tmp.renameTo(target)) throw java.io.IOException("couldn't save ${f.name}")
                } finally { tmp.delete() }
                lock.withLock {
                    synchronized(roots) {
                        val e = JSONObject().put("path", target.relativeTo(dir).path).put("name", name).put("mime", mime)
                            .put("modified", f.modifiedMillis).put("size", target.length())
                            .put("roots", existing?.optJSONArray("roots") ?: JSONArray())
                        tag(e, rootKey); files[k] = e
                    }
                    if (done % 10 == 0) save()
                }
            } else lock.withLock { synchronized(roots) { tag(existing!!, rootKey) } }
            done++; doneBytes += f.sizeBytes
            setSync(rootKey, OfflineSync(item.name, running = true, doneFiles = done, totalFiles = wanted.size, doneBytes = doneBytes, totalBytes = totalBytes))
        }

        // 5. Forget files and folders that were deleted or moved out since the last update.
        val keepFiles = wanted.map { key(service, account, it.id) }.toSet()
        val keepFolders = listings.keys.map { key(service, account, it) }.toSet()
        lock.withLock {
            synchronized(roots) {
                files.filter { (k, e) -> k !in keepFiles && tagged(e, rootKey) }.keys.toList().forEach { k ->
                    val e = files[k]!!; untagOne(e, rootKey)
                    if ((e.optJSONArray("roots")?.length() ?: 0) == 0) { File(dir, e.optString("path")).let { it.delete(); it.parentFile?.delete() }; files.remove(k) }
                }
                folders.filter { (k, e) -> k !in keepFolders && tagged(e, rootKey) }.values.forEach { untagOne(it, rootKey) }
                roots[rootKey]?.put("complete", true)?.put("updated", System.currentTimeMillis())
                    ?.put("bytes", wanted.sumOf { files[key(service, account, it.id)]?.optLong("size") ?: 0L })
            }
            save()
        }
        val size = DriveCapacities.formatGb(synchronized(roots) { roots[rootKey]?.optLong("bytes") } ?: totalBytes)
        return buildString {
            append("${item.name} is available offline (${wanted.size} file${if (wanted.size == 1) "" else "s"}, $size).")
            if (skipped > 0) append(" $skipped Google file${if (skipped == 1) "" else "s"} (Forms, Sites, shortcuts…) can't be saved offline.")
        }
    }

    private suspend fun fetch(client: CloudDriveApi, account: String, f: DriveFile, target: File) {
        if (client is GoogleDriveClient) { client.downloadToFile(account, f, target); return }
        val uri = client.download(account, f)
        withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)!!.use { i -> target.outputStream().use { i.copyTo(it) } }
        }
    }

    /** Google files become Office files offline. Null for Google files that can't be exported. */
    private fun exportFormat(client: CloudDriveApi, f: DriveFile): Pair<String, String>? =
        if (!f.isGoogleDoc) null else if (client is GoogleDriveClient) GoogleDriveClient.exportFormat(f.mimeType) else null

    private fun friendly(e: Exception): String = when (e) {
        is com.folddesk.os.gdrive.DriveAuthException -> "sign in again"
        is java.net.UnknownHostException, is java.net.SocketTimeoutException, is java.net.ConnectException -> "no internet connection"
        else -> e.message ?: "something went wrong"
    }

    private suspend fun markIncomplete(rootKey: String) = withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
        lock.withLock { synchronized(roots) { roots[rootKey]?.put("complete", false) }; save() }
    }

    private fun setSync(k: String, s: OfflineSync?) {
        _syncs.value = if (s == null) _syncs.value - k else _syncs.value + (k to s)
    }

    private fun tag(o: JSONObject, root: String) {
        val a = o.optJSONArray("roots") ?: JSONArray().also { o.put("roots", it) }
        if ((0 until a.length()).none { a.getString(it) == root }) a.put(root)
        publish()
    }
    private fun tagged(o: JSONObject, root: String) = o.optJSONArray("roots")?.let { a -> (0 until a.length()).any { a.getString(it) == root } } == true
    private fun untagOne(o: JSONObject, root: String) {
        val a = o.optJSONArray("roots") ?: return
        val left = JSONArray(); for (i in 0 until a.length()) if (a.getString(i) != root) left.put(a.getString(i))
        o.put("roots", left)
    }
    /** Removes the root's tag from every entry; entries nobody needs any more are deleted (files via [deleteFile]). */
    private fun untag(map: MutableMap<String, JSONObject>, root: String, deleteFile: (JSONObject) -> Long): Long {
        var freed = 0L
        map.entries.filter { tagged(it.value, root) }.forEach { (k, e) ->
            untagOne(e, root)
            if ((e.optJSONArray("roots")?.length() ?: 0) == 0) {
                if (map === files) { freed += deleteFile(e); map.remove(k) }
            }
        }
        return freed
    }

    private fun publish() {
        val keys = HashSet<String>()
        synchronized(roots) {
            keys += roots.keys
            files.forEach { (k, e) -> if ((e.optJSONArray("roots")?.length() ?: 0) > 0) keys += k }
            folders.forEach { (k, e) -> if ((e.optJSONArray("roots")?.length() ?: 0) > 0) keys += k }
            _rootKeys.value = roots.keys.toSet()
        }
        _offlineKeys.value = keys
    }

    private fun load() {
        runCatching {
            if (!indexFile.isFile) return@runCatching
            val o = JSONObject(indexFile.readText())
            synchronized(roots) {
                o.optJSONObject("roots")?.let { r -> r.keys().forEach { roots[it] = r.getJSONObject(it) } }
                o.optJSONObject("files")?.let { r -> r.keys().forEach { files[it] = r.getJSONObject(it) } }
                o.optJSONObject("folders")?.let { r -> r.keys().forEach { folders[it] = r.getJSONObject(it) } }
            }
        }
        publish()
    }

    private suspend fun save() = withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
        val text = synchronized(roots) {
            JSONObject()
                .put("roots", JSONObject().also { o -> roots.forEach { (k, v) -> o.put(k, v) } })
                .put("files", JSONObject().also { o -> files.forEach { (k, v) -> o.put(k, v) } })
                .put("folders", JSONObject().also { o -> folders.forEach { (k, v) -> o.put(k, v) } })
                .toString()
        }
        val tmp = File(dir, "index.json.tmp")
        runCatching { tmp.writeText(text); if (!tmp.renameTo(indexFile)) { indexFile.delete(); tmp.renameTo(indexFile) } }
        publish()
    }

    private fun toRoot(k: String, v: JSONObject) = OfflineRoot(
        k, v.optString("name"), v.optBoolean("folder"), v.optBoolean("complete"),
        v.optLong("bytes"), v.optInt("files"), v.optLong("updated")
    )

    companion object {
        @Volatile private var instance: OfflineCloudStore? = null
        fun get(context: Context): OfflineCloudStore =
            instance ?: synchronized(this) { instance ?: OfflineCloudStore(context.applicationContext).also { instance = it } }

        /** File-system safe name (Drive allows characters Android file names don't). */
        fun safe(name: String): String = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().ifBlank { "file" }.take(150)

        fun jsonOf(items: List<DriveFile>): JSONArray = JSONArray().also { a ->
            items.forEach { f ->
                a.put(JSONObject().put("id", f.id).put("name", f.name).put("mime", f.mimeType).put("size", f.sizeBytes)
                    .put("modified", f.modifiedMillis).put("link", f.webViewLink ?: ""))
            }
        }

        fun filesOf(a: JSONArray): List<DriveFile> = (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            DriveFile(o.getString("id"), o.optString("name"), o.optString("mime"), o.optLong("size"), o.optLong("modified"),
                o.optString("link").ifBlank { null })
        }
    }
}
