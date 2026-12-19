package com.folddesk.os.storage

import com.folddesk.os.support.logFailure

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * One-file backup of everything that makes FoldDesk "yours": settings (DataStore) and the database
 * (desktops, window layouts, desktop icons, notes, documents). Saved through the system file picker,
 * so it can go straight to Google Drive. Restoring is staged and applied on the next start, before
 * the database or settings are opened.
 */
object SettingsBackup {
    private const val DB = "folddesk_os.db"
    private const val PREFS = "folddesk_prefs.preferences_pb"
    private val dbFiles = listOf(DB, "$DB-wal", "$DB-shm")
    private const val STAGING = "restore_pending"

    private fun prefsFile(ctx: Context) = File(ctx.filesDir, "datastore/$PREFS")

    /** When the last backup file was saved (0 = never), shown in Settings. */
    fun lastExportMillis(ctx: Context): Long =
        ctx.getSharedPreferences("backup_status", Context.MODE_PRIVATE).getLong("last_export", 0L)

    fun export(ctx: Context, target: Uri): Result<Int> = exportInternal(ctx, target).onSuccess {
        ctx.getSharedPreferences("backup_status", Context.MODE_PRIVATE).edit().putLong("last_export", System.currentTimeMillis()).apply()
    }

    private fun exportInternal(ctx: Context, target: Uri): Result<Int> = runCatching {
        // Fold the write-ahead log into the main file so the copy is complete.
        runCatching {
            FoldDeskDatabase.getInstance(ctx).openHelper.writableDatabase
                .query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        }.logFailure("SettingsBackup:34")
        var count = 0
        ctx.contentResolver.openOutputStream(target, "w")!!.use { raw ->
            ZipOutputStream(raw).use { zip ->
                zip.putNextEntry(ZipEntry("folddesk-backup.txt"))
                zip.write("FoldDesk OS backup v1\n".toByteArray())
                zip.closeEntry()
                dbFiles.map { ctx.getDatabasePath(it) }.filter { it.exists() }.forEach { f ->
                    zip.putNextEntry(ZipEntry("db/${f.name}"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    count++
                }
                prefsFile(ctx).takeIf { it.exists() }?.let { f ->
                    zip.putNextEntry(ZipEntry("datastore/$PREFS"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    count++
                }
            }
        }
        if (count == 0) error("Nothing to back up yet.")
        count
    }

    /** Largest single file accepted from a backup (guards against corrupt or hostile archives). */
    private const val MAX_ENTRY_BYTES = 1L shl 30 // 1 GB
    private const val PREVIOUS = "restore_previous"

    /**
     * Reads a backup file into a staging folder and checks it before anything is replaced:
     * the marker file must be present, only known file names are accepted (no paths), each file is size-limited,
     * and a database must be a readable SQLite file that passes an integrity check and is not from a newer
     * FoldDesk version. Your current data is untouched until the restore is applied on the next start.
     */
    fun stageImport(ctx: Context, source: Uri): Result<Unit> = runCatching {
        val dir = File(ctx.filesDir, STAGING).apply { deleteRecursively(); mkdirs() }
        try {
            var marker = false
            var files = 0
            ctx.contentResolver.openInputStream(source)!!.use { raw ->
                ZipInputStream(raw).use { zip ->
                    while (true) {
                        val e = zip.nextEntry ?: break
                        val name = e.name
                        when {
                            name == "folddesk-backup.txt" -> marker = true
                            name.startsWith("db/") && name.removePrefix("db/") in dbFiles ||
                                name == "datastore/$PREFS" -> {
                                val out = File(dir, name.substringAfter('/'))
                                out.outputStream().use { copyLimited(zip, it) }
                                files++
                            }
                        }
                        zip.closeEntry()
                    }
                }
            }
            if (!marker || files == 0) error("This is not a FoldDesk backup file.")
            File(dir, DB).takeIf { it.exists() }?.let { validateDatabase(it) }
        } catch (t: Throwable) {
            dir.deleteRecursively()
            throw t
        }
    }

    private fun copyLimited(input: java.io.InputStream, output: java.io.OutputStream) {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_ENTRY_BYTES) error("A file in this backup is too large.")
            output.write(buf, 0, n)
        }
    }

    /** Opens the staged database read-only and checks it is intact and not newer than this app. */
    private fun validateDatabase(file: File) {
        val header = file.inputStream().use { s -> ByteArray(16).also { s.read(it) } }
        if (String(header, Charsets.US_ASCII) != "SQLite format 3\u0000") error("The database in this backup is damaged.")
        val db = android.database.sqlite.SQLiteDatabase.openDatabase(
            file.path, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY
        )
        try {
            val ok = db.rawQuery("PRAGMA quick_check", null).use { c -> c.moveToFirst() && c.getString(0) == "ok" }
            if (!ok) error("The database in this backup is damaged.")
            if (db.version > CURRENT_DB_VERSION) {
                error("This backup was made by a newer FoldDesk. Update FoldDesk first, then restore.")
            }
        } finally {
            db.close()
        }
    }

    /** Must match FoldDeskDatabase's version. */
    const val CURRENT_DB_VERSION = 3

    /** Call first thing at app start, before Room or DataStore are touched. */
    fun applyPendingRestore(ctx: Context) {
        val dir = File(ctx.filesDir, STAGING)
        if (!dir.isDirectory) return
        // Keep the current data aside first, so a failed copy can be rolled back instead of losing everything.
        val previous = File(ctx.filesDir, PREVIOUS).apply { deleteRecursively(); mkdirs() }
        val current = dbFiles.map { ctx.getDatabasePath(it) } + prefsFile(ctx)
        val ok = runCatching {
            current.filter { it.exists() }.forEach { it.copyTo(File(previous, it.name), overwrite = true) }
            val stagedDb = File(dir, DB)
            if (stagedDb.exists()) {
                dbFiles.forEach { ctx.getDatabasePath(it).delete() }
                dbFiles.forEach { n ->
                    val s = File(dir, n)
                    if (s.exists()) s.copyTo(ctx.getDatabasePath(n).apply { parentFile?.mkdirs() }, overwrite = true)
                }
            }
            val stagedPrefs = File(dir, PREFS)
            if (stagedPrefs.exists()) {
                stagedPrefs.copyTo(prefsFile(ctx).apply { parentFile?.mkdirs() }, overwrite = true)
            }
        }.isSuccess
        if (!ok) {
            // Roll back to exactly what was there before.
            runCatching {
                dbFiles.forEach { ctx.getDatabasePath(it).delete() }
                previous.listFiles()?.forEach { f ->
                    val target = if (f.name == PREFS) prefsFile(ctx) else ctx.getDatabasePath(f.name)
                    f.copyTo(target.apply { parentFile?.mkdirs() }, overwrite = true)
                }
            }.logFailure("SettingsBackup:160")
        }
        dir.deleteRecursively()
        // The previous copy is kept until the next restore, as a last-resort safety net.
    }
}
