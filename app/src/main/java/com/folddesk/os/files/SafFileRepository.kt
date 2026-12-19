package com.folddesk.os.files

import com.folddesk.os.support.logFailure

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

data class SafFileItem(
    val uri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long
)

data class BoundedReadResult(
    val text: String,
    val bytesRead: Int,
    val truncated: Boolean
)

data class StreamCopyMetrics(
    val bytesCopied: Long,
    val sha256Hex: String
)

data class VerificationMetrics(
    val readableBytes: Long,
    val sha256Hex: String
)

sealed class FileTransferResult {
    data class Success(val message: String, val targetName: String, val bytesCopied: Long, val sha256Hex: String) : FileTransferResult()
    data class PartialSuccess(val warning: String, val targetName: String, val bytesCopied: Long) : FileTransferResult()
    data class Failure(val error: String) : FileTransferResult()
}

/**
 * Pure JVM-testable bounded stream reader and SHA-256 copy/verify engine (fixes B05).
 */
object BoundedStreamReader {
    fun readTextBounded(input: InputStream, maxBytes: Int = 512 * 1024): BoundedReadResult {
        val safeMax = maxBytes.coerceAtLeast(1)
        val out = ByteArrayOutputStream(minOf(safeMax, 32 * 1024))
        val buffer = ByteArray(8192)
        var total = 0
        var truncated = false

        while (total < safeMax) {
            val toRead = minOf(buffer.size, safeMax - total)
            val n = input.read(buffer, 0, toRead)
            if (n <= 0) break
            out.write(buffer, 0, n)
            total += n
        }
        if (total == safeMax) {
            val extra = input.read()
            if (extra != -1) truncated = true
        }
        return BoundedReadResult(
            text = out.toString(Charsets.UTF_8.name()),
            bytesRead = total,
            truncated = truncated
        )
    }

    suspend fun copyStreamWithChecksum(
        input: InputStream,
        output: OutputStream,
        onProgress: ((Long) -> Unit)? = null
    ): StreamCopyMetrics {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n <= 0) break
            output.write(buffer, 0, n)
            digest.update(buffer, 0, n)
            total += n
            onProgress?.invoke(total)
        }
        output.flush()
        return StreamCopyMetrics(total, digest.digest().toHexString())
    }

    suspend fun verifyStreamChecksum(input: InputStream): VerificationMetrics {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n <= 0) break
            digest.update(buffer, 0, n)
            total += n
        }
        return VerificationMetrics(total, digest.digest().toHexString())
    }

    private fun ByteArray.toHexString(): String =
        joinToString("") { "%02x".format(it) }
}

/**
 * Pure JVM-testable transfer verification policy (fixes B05).
 */
object FileTransferPolicy {
    fun resolveUniqueFileName(desiredName: String, existingNames: Set<String>): String {
        val lowerExisting = existingNames.map { it.lowercase() }.toSet()
        if (desiredName.lowercase() !in lowerExisting) return desiredName

        val dotIdx = desiredName.lastIndexOf('.')
        val base = if (dotIdx > 0) desiredName.substring(0, dotIdx) else desiredName
        val ext = if (dotIdx > 0) desiredName.substring(dotIdx) else ""

        var counter = 1
        while (counter <= 999) {
            val candidate = "$base (copy $counter)$ext"
            if (candidate.lowercase() !in lowerExisting) return candidate
            counter++
        }
        return "${base}_${System.currentTimeMillis()}$ext"
    }

    /**
     * Independent verification checks BEFORE any move source deletion is allowed:
     * 1. Handles unknown source metadata size (expectedSourceBytes <= 0, common on cloud SAF providers).
     * 2. Detects source modification during transfer (sourcePostModified == true).
     * 3. Requires independently reopened destination length == bytesCopied AND destination SHA-256 == source SHA-256.
     */
    fun verifyDestinationBeforeDelete(
        expectedSourceBytes: Long,
        copiedBytes: Long,
        sourceSha256: String,
        destReopenedBytes: Long,
        destSha256: String,
        sourceModifiedDuringTransfer: Boolean
    ): String? {
        if (sourceModifiedDuringTransfer) {
            return "Source file was modified during transfer. Aborted to protect original data."
        }
        if (expectedSourceBytes > 0L && copiedBytes != expectedSourceBytes) {
            return "Stream length mismatch: wrote $copiedBytes of $expectedSourceBytes expected bytes."
        }
        if (destReopenedBytes != copiedBytes) {
            return "Destination verification failed: reopened file has $destReopenedBytes bytes instead of $copiedBytes."
        }
        if (destSha256 != sourceSha256) {
            return "Destination SHA-256 checksum mismatch. Destination file removed and source kept intact."
        }
        return null
    }

    fun evaluateVerifiedTransfer(
        isMove: Boolean,
        copiedBytes: Long,
        sha256Hex: String,
        targetName: String,
        sourceDeleted: Boolean,
        renamedFromConflict: Boolean
    ): FileTransferResult {
        val conflictNote = if (renamedFromConflict) " (saved as '$targetName' to prevent overwrite)" else ""
        if (!isMove) {
            return FileTransferResult.Success(
                message = "Copied & SHA-256 verified '$targetName' ($copiedBytes B)$conflictNote.",
                targetName = targetName,
                bytesCopied = copiedBytes,
                sha256Hex = sha256Hex
            )
        }
        return if (sourceDeleted) {
            FileTransferResult.Success(
                message = "Moved & SHA-256 verified '$targetName' ($copiedBytes B)$conflictNote.",
                targetName = targetName,
                bytesCopied = copiedBytes,
                sha256Hex = sha256Hex
            )
        } else {
            FileTransferResult.PartialSuccess(
                warning = "Verified copy saved as '$targetName' ($copiedBytes B)$conflictNote, but source deletion was declined by the storage provider.",
                targetName = targetName,
                bytesCopied = copiedBytes
            )
        }
    }
}

class SafFileRepository(private val context: Context) {

    fun hasPersistedTreePermission(treeUriString: String?): Boolean {
        if (treeUriString.isNullOrBlank()) return false
        val target = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return false
        val persisted = context.contentResolver.persistedUriPermissions
        val hasPerm = persisted.any { it.uri == target && it.isReadPermission }
        if (!hasPerm) return false
        val doc = DocumentFile.fromTreeUri(context, target)
        return doc != null && doc.exists() && doc.isDirectory
    }

    suspend fun listChildrenFromDocument(doc: DocumentFile): List<SafFileItem> = withContext(Dispatchers.IO) {
        if (!doc.exists() || !doc.isDirectory) return@withContext emptyList()
        doc.listFiles().mapNotNull { child ->
            val name = child.name ?: return@mapNotNull null
            SafFileItem(
                uri = child.uri,
                name = name,
                isDirectory = child.isDirectory,
                mimeType = child.type ?: guessMime(name),
                sizeBytes = child.length(),
                lastModified = child.lastModified()
            )
        }.sortedWith(compareByDescending<SafFileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    suspend fun searchAuthorizedFiles(treeUriString: String?, query: String, limit: Int = 25): List<SafFileItem> =
        withContext(Dispatchers.IO) {
            if (treeUriString.isNullOrBlank() || query.isBlank()) return@withContext emptyList()
            val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUriString)) ?: return@withContext emptyList()
            val results = mutableListOf<SafFileItem>()
            val queue = ArrayDeque<Pair<DocumentFile, Int>>()
            queue.add(root to 0)
            while (queue.isNotEmpty() && results.size < limit) {
                val (dir, depth) = queue.removeFirst()
                if (depth > 3) continue
                for (child in dir.listFiles()) {
                    val name = child.name ?: continue
                    if (name.contains(query, ignoreCase = true)) {
                        results.add(
                            SafFileItem(
                                uri = child.uri,
                                name = name,
                                isDirectory = child.isDirectory,
                                mimeType = child.type ?: guessMime(name),
                                sizeBytes = child.length(),
                                lastModified = child.lastModified()
                            )
                        )
                        if (results.size >= limit) break
                    }
                    if (child.isDirectory && depth < 3) {
                        queue.add(child to depth + 1)
                    }
                }
            }
            results
        }

    fun resolvePathFromRoot(rootDoc: DocumentFile?, segments: List<String>): List<DocumentFile> {
        if (rootDoc == null || !rootDoc.exists()) return emptyList()
        val stack = mutableListOf<DocumentFile>(rootDoc)
        var current: DocumentFile = rootDoc
        for (segment in segments) {
            val child = current.findFile(segment)
            if (child != null && child.isDirectory) {
                stack.add(child)
                current = child
            } else {
                break
            }
        }
        return stack
    }

    suspend fun createFolder(parent: DocumentFile, folderName: String): Boolean = withContext(Dispatchers.IO) {
        val clean = folderName.trim()
        if (clean.isEmpty()) return@withContext false
        if (parent.findFile(clean) != null) return@withContext false
        parent.createDirectory(clean) != null
    }

    suspend fun renameItem(itemUri: Uri, newName: String): Boolean = renameDocument(itemUri, newName) != null

    /**
     * Renames through DocumentsContract and returns the item's new address (phone storage changes it on rename).
     * DocumentFile.fromSingleUri(...).renameTo() always throws, so the old rename never worked.
     */
    suspend fun renameDocument(itemUri: Uri, newName: String): Uri? = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.isEmpty() || clean.contains('/')) return@withContext null
        runCatching { android.provider.DocumentsContract.renameDocument(context.contentResolver, itemUri, clean) }.getOrNull()
    }

    /** SHA-256 of a file's contents (for finding exact duplicates), or null if it can't be read. */
    suspend fun sha256Of(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
        }.getOrNull()
    }

    /** Files in a folder and its subfolders (for the duplicate finder), up to [limit]. */
    suspend fun listFilesRecursive(doc: DocumentFile, limit: Int = 5000): List<SafFileItem> = withContext(Dispatchers.IO) {
        val out = mutableListOf<SafFileItem>()
        val queue = ArrayDeque(listOf(doc))
        while (queue.isNotEmpty() && out.size < limit) {
            val d = queue.removeFirst()
            runCatching { d.listFiles() }.getOrDefault(emptyArray()).forEach { c ->
                if (c.isDirectory) queue.addLast(c)
                else if (out.size < limit) out += SafFileItem(c.uri, c.name ?: "", false, c.type ?: "", c.length(), c.lastModified())
            }
        }
        out
    }

    /** How many files are inside a folder (all levels), to show "file 12 of 340" while copying. */
    suspend fun countFiles(folderUri: Uri, limit: Int = 100_000): Int = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, folderUri) ?: return@withContext 0
        var n = 0
        val queue = ArrayDeque(listOf(root))
        while (queue.isNotEmpty() && n < limit) {
            currentCoroutineContext().ensureActive()
            runCatching { queue.removeFirst().listFiles() }.getOrDefault(emptyArray()).forEach { c ->
                if (c.isDirectory) queue.addLast(c) else n++
            }
        }
        n
    }

    /** True when [target] is [source] itself or a folder inside it (copying a folder into itself never ends). */
    fun isSameOrInside(source: Uri, target: Uri): Boolean {
        val s = runCatching { android.provider.DocumentsContract.getDocumentId(source) }.getOrNull() ?: return false
        val t = runCatching { android.provider.DocumentsContract.getDocumentId(target) }.getOrNull() ?: return false
        return source.authority == target.authority && (t == s || t.startsWith(s.trimEnd('/') + "/"))
    }

    /**
     * Copies or moves a whole folder (all subfolders and files) into [targetFolder], like Windows.
     * Every file goes through [transferFileToFolder], so it is verified (SHA-256) and, for a move, the original is
     * deleted only after its copy checks out. Emptied source folders are removed after a move; anything that failed
     * stays where it was. Cancelling stops between and inside files; finished files are kept.
     */
    suspend fun transferFolderToFolder(
        source: SafFileItem,
        targetFolder: DocumentFile,
        isMove: Boolean,
        onFileStart: (name: String) -> Unit,
        onProgress: ((bytesCopied: Long, totalBytes: Long) -> Unit)? = null
    ): FolderTransferSummary = withContext(Dispatchers.IO) {
        val src = DocumentFile.fromTreeUri(context, source.uri)
            ?: return@withContext FolderTransferSummary(0, 0, 1, listOf("${source.name}: can't open the folder"))
        if (isSameOrInside(source.uri, targetFolder.uri))
            return@withContext FolderTransferSummary(0, 0, 1, listOf("${source.name}: can't copy a folder into itself"))
        val summary = FolderTransferAccumulator()

        suspend fun copyDir(from: DocumentFile, into: DocumentFile, name: String) {
            currentCoroutineContext().ensureActive()
            val existing = runCatching { into.listFiles().mapNotNull { it.name }.toSet() }.getOrDefault(emptySet())
            val destName = FileTransferPolicy.resolveUniqueFileName(name, existing)
            val dest = into.createDirectory(destName)
            if (dest == null) { summary.fail("$name: couldn't create the folder"); return }
            summary.folders++
            runCatching { from.listFiles() }.getOrDefault(emptyArray()).forEach { child ->
                currentCoroutineContext().ensureActive()
                val childName = child.name ?: return@forEach
                if (child.isDirectory) copyDir(child, dest, childName)
                else {
                    onFileStart(childName)
                    val item = SafFileItem(child.uri, childName, false, child.type ?: "", child.length(), child.lastModified())
                    when (val r = transferFileToFolder(item, dest, isMove, onProgress)) {
                        is FileTransferResult.Success -> summary.files++
                        is FileTransferResult.PartialSuccess -> { summary.files++; summary.warn("$childName: ${r.warning}") }
                        is FileTransferResult.Failure -> summary.fail("$childName: ${r.error}")
                    }
                }
            }
            // Move: remove the source folder only once everything in it has moved.
            if (isMove && runCatching { from.listFiles().isEmpty() }.getOrDefault(false)) runCatching { from.delete() }
        }

        copyDir(src, targetFolder, source.name)
        summary.result()
    }

    suspend fun deleteItem(itemUri: Uri): Boolean = withContext(Dispatchers.IO) {
        val doc = DocumentFile.fromSingleUri(context, itemUri) ?: return@withContext false
        doc.delete()
    }

    /**
     * B05 Fix: Verified copy/move with independent destination reopen + SHA-256 verification.
     * Supports unknown cloud SAF source lengths, source-modification detection, progress reporting,
     * and safe cancellation. NEVER deletes source unless independent verification passes.
     */
    suspend fun transferFileToFolder(
        sourceItem: SafFileItem,
        targetFolder: DocumentFile,
        isMove: Boolean,
        onProgress: ((bytesCopied: Long, totalBytes: Long) -> Unit)? = null
    ): FileTransferResult = withContext(Dispatchers.IO) {
        if (!targetFolder.exists() || !targetFolder.isDirectory) {
            return@withContext FileTransferResult.Failure("Destination folder is not accessible.")
        }
        val sourceDocBefore = DocumentFile.fromSingleUri(context, sourceItem.uri)
        val initialLastModified = sourceDocBefore?.lastModified() ?: sourceItem.lastModified
        val expectedSourceBytes = sourceDocBefore?.length()?.takeIf { it > 0L } ?: sourceItem.sizeBytes

        val existingNames = targetFolder.listFiles().mapNotNull { it.name }.toSet()
        val resolvedName = FileTransferPolicy.resolveUniqueFileName(sourceItem.name, existingNames)
        val renamedFromConflict = resolvedName != sourceItem.name

        val created = targetFolder.createFile(
            sourceItem.mimeType.ifBlank { "application/octet-stream" },
            resolvedName
        ) ?: return@withContext FileTransferResult.Failure("Could not create destination file '$resolvedName'.")

        // Step 1: Stream source -> destination while computing SHA-256, then flush & close
        val copyMetrics = try {
            context.contentResolver.openInputStream(sourceItem.uri)?.use { input ->
                context.contentResolver.openOutputStream(created.uri)?.use { output ->
                    BoundedStreamReader.copyStreamWithChecksum(input, output) { bytes ->
                        onProgress?.invoke(bytes, expectedSourceBytes)
                    }
                } ?: run {
                    runCatching { created.delete() }.logFailure("SafFileRepository:433")
                    return@withContext FileTransferResult.Failure("Could not open destination output stream.")
                }
            } ?: run {
                runCatching { created.delete() }.logFailure("SafFileRepository:437")
                return@withContext FileTransferResult.Failure("Could not open source file for reading.")
            }
        } catch (ce: CancellationException) {
            runCatching { created.delete() }.logFailure("SafFileRepository:441")
            throw ce
        } catch (e: Exception) {
            runCatching { created.delete() }.logFailure("SafFileRepository:444")
            return@withContext FileTransferResult.Failure("Transfer failed: ${e.message ?: "I/O error"}")
        }

        // Step 2: Independently reopen destination stream and compute readable length + SHA-256
        val destVerification = try {
            context.contentResolver.openInputStream(created.uri)?.use { verifyStream ->
                BoundedStreamReader.verifyStreamChecksum(verifyStream)
            } ?: run {
                runCatching { created.delete() }.logFailure("SafFileRepository:453")
                return@withContext FileTransferResult.Failure("Could not reopen destination file to verify integrity.")
            }
        } catch (ce: CancellationException) {
            runCatching { created.delete() }.logFailure("SafFileRepository:457")
            throw ce
        } catch (e: Exception) {
            runCatching { created.delete() }.logFailure("SafFileRepository:460")
            return@withContext FileTransferResult.Failure("Destination verification read failed: ${e.message}")
        }

        // Step 3: Check whether source was modified mid-transfer (when metadata is supported)
        val postLastModified = runCatching {
            DocumentFile.fromSingleUri(context, sourceItem.uri)?.lastModified() ?: initialLastModified
        }.getOrDefault(initialLastModified)
        val sourceModified = initialLastModified > 0L && postLastModified > 0L && postLastModified != initialLastModified

        val verifyError = FileTransferPolicy.verifyDestinationBeforeDelete(
            expectedSourceBytes = expectedSourceBytes,
            copiedBytes = copyMetrics.bytesCopied,
            sourceSha256 = copyMetrics.sha256Hex,
            destReopenedBytes = destVerification.readableBytes,
            destSha256 = destVerification.sha256Hex,
            sourceModifiedDuringTransfer = sourceModified
        )

        if (verifyError != null) {
            runCatching { created.delete() }.logFailure("SafFileRepository:480")
            return@withContext FileTransferResult.Failure(verifyError)
        }

        // Step 4: Only AFTER verified SHA-256 match, attempt source delete for Move
        val sourceDeleted = if (isMove) {
            runCatching {
                DocumentFile.fromSingleUri(context, sourceItem.uri)?.delete() ?: false
            }.getOrDefault(false)
        } else {
            false
        }

        FileTransferPolicy.evaluateVerifiedTransfer(
            isMove = isMove,
            copiedBytes = copyMetrics.bytesCopied,
            sha256Hex = destVerification.sha256Hex,
            targetName = resolvedName,
            sourceDeleted = sourceDeleted,
            renamedFromConflict = renamedFromConflict
        )
    }

    suspend fun readTextFileBounded(uri: Uri, maxBytes: Int = 512 * 1024): BoundedReadResult =
        withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BoundedStreamReader.readTextBounded(stream, maxBytes)
            } ?: BoundedReadResult("", 0, false)
        }

    suspend fun writeTextFile(uri: Uri, content: String): Boolean = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return@withContext false
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun guessMime(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".md") -> "text/markdown"
            lower.endsWith(".csv") -> "text/csv"
            lower.endsWith(".txt") || lower.endsWith(".log") || lower.endsWith(".json") -> "text/plain"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            lower.endsWith(".xlsx") -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            lower.endsWith(".pptx") -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            else -> "application/octet-stream"
        }
    }
}

/** Outcome of copying / moving folders: what made it and what didn't, for one clear message at the end. */
data class FolderTransferSummary(val files: Int, val folders: Int, val failed: Int, val problems: List<String>)

private class FolderTransferAccumulator {
    var files = 0
    var folders = 0
    private var failed = 0
    private val problems = mutableListOf<String>()
    fun fail(msg: String) { failed++; if (problems.size < 20) problems += msg }
    fun warn(msg: String) { if (problems.size < 20) problems += msg }
    fun result() = FolderTransferSummary(files, folders, failed, problems.toList())
}
