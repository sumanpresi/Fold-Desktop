package com.folddesk.os

import android.content.Context
import android.net.Uri
import org.robolectric.RuntimeEnvironment
import com.folddesk.os.storage.DesktopCloudSnapshot
import com.folddesk.os.storage.SettingsBackup
import com.folddesk.os.storage.WorkspaceEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupSafetyTest {
    private val ctx: Context = RuntimeEnvironment.getApplication()

    private fun zipOf(vararg entries: Pair<String, ByteArray>): Uri {
        val f = File(ctx.cacheDir, "test-${System.nanoTime()}.zip")
        ZipOutputStream(f.outputStream()).use { z ->
            entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }
        }
        return Uri.fromFile(f)
    }

    @Test
    fun rejectsFileWithoutMarker() {
        val r = SettingsBackup.stageImport(ctx, zipOf("db/folddesk_os.db" to ByteArray(10)))
        assertTrue(r.isFailure)
        assertFalse(File(ctx.filesDir, "restore_pending").exists())
    }

    @Test
    fun rejectsDamagedDatabase() {
        val r = SettingsBackup.stageImport(
            ctx,
            zipOf("folddesk-backup.txt" to "FoldDesk OS backup v1\n".toByteArray(), "db/folddesk_os.db" to "not a database".toByteArray())
        )
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.contains("damaged"))
        assertFalse(File(ctx.filesDir, "restore_pending").exists())
    }

    @Test
    fun ignoresPathTraversalEntries() {
        val r = SettingsBackup.stageImport(
            ctx,
            zipOf(
                "folddesk-backup.txt" to "x".toByteArray(),
                "../../evil.txt" to "x".toByteArray(),
                "datastore/folddesk_prefs.preferences_pb" to ByteArray(4)
            )
        )
        assertTrue(r.isSuccess)
        assertFalse(File(ctx.filesDir.parentFile, "evil.txt").exists())
        File(ctx.filesDir, "restore_pending").deleteRecursively()
    }

    @Test
    fun desktopSnapshotRoundTripsWithoutPrivateData() {
        val w = WorkspaceEntity(
            id = "d1", name = "Field work", description = "", shortcutsJson = "[\"tool:NOTES\"]",
            layoutMode = "FREEFORM", customWallpaperUri = "content://private/photo"
        )
        val json = DesktopCloudSnapshot.toJson(listOf(w))
        assertFalse(json.contains("content://"))
        val back = DesktopCloudSnapshot.fromJson(json).single()
        assertEquals("Field work", back.name)
        assertEquals("[\"tool:NOTES\"]", back.shortcutsJson)
    }

    @Test
    fun backupRulesKeepDatabaseOutOfCloud() {
        val rules = File("src/main/res/xml/data_extraction_rules.xml").readText()
        val cloud = rules.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        assertFalse(cloud.contains("domain=\"database\""))
        val legacy = File("src/main/res/xml/backup_rules.xml").readText()
        assertFalse(legacy.contains("domain=\"database\""))
    }
}
