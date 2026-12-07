package com.folddesk.os.storage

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

    fun export(ctx: Context, target: Uri): Result<Int> = runCatching {
        // Fold the write-ahead log into the main file so the copy is complete.
        runCatching {
            FoldDeskDatabase.getInstance(ctx).openHelper.writableDatabase
                .query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        }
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

    /** Reads a backup file into a staging folder. Only known file names are accepted. */
    fun stageImport(ctx: Context, source: Uri): Result<Unit> = runCatching {
        val dir = File(ctx.filesDir, STAGING).apply { deleteRecursively(); mkdirs() }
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
                            out.outputStream().use { zip.copyTo(it) }
                            files++
                        }
                    }
                    zip.closeEntry()
                }
            }
        }
        if (!marker || files == 0) {
            dir.deleteRecursively()
            error("This is not a FoldDesk backup file.")
        }
    }

    /** Call first thing at app start, before Room or DataStore are touched. */
    fun applyPendingRestore(ctx: Context) {
        val dir = File(ctx.filesDir, STAGING)
        if (!dir.isDirectory) return
        runCatching {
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
        }
        dir.deleteRecursively()
    }
}
