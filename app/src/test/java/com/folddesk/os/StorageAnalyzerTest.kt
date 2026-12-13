package com.folddesk.os

import android.net.Uri
import com.folddesk.os.files.LargeFile
import com.folddesk.os.files.StorageAnalyzer
import com.folddesk.os.files.StorageKind
import com.folddesk.os.files.StorageReport
import com.folddesk.os.files.SuggestionAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class StorageAnalyzerTest {
    private val gb = 1024L * 1024 * 1024
    private val mb = 1024L * 1024

    @Test fun foldersAreShortAndKeepAppMediaFolders() {
        assertEquals("DCIM/Camera", StorageAnalyzer.folderOf("DCIM/Camera/"))
        assertEquals("Pictures/Screenshots", StorageAnalyzer.folderOf("Pictures/Screenshots/2026/"))
        assertEquals("Android/media/com.whatsapp/WhatsApp", StorageAnalyzer.folderOf("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/"))
        assertEquals("Phone storage", StorageAnalyzer.folderOf(null))
        assertEquals("Download/Reports/2026", StorageAnalyzer.folderOf("Download/Reports/2026/Q1", depth = 3))
    }

    @Test fun kindsFromMimeOrExtension() {
        assertEquals(StorageKind.VIDEO, StorageAnalyzer.kindOf("video/mp4", "a.mp4"))
        assertEquals(StorageKind.IMAGE, StorageAnalyzer.kindOf("", "photo.HEIC"))
        assertEquals(StorageKind.AUDIO, StorageAnalyzer.kindOf(null, "song.flac"))
        assertEquals(StorageKind.OTHER, StorageAnalyzer.kindOf("application/pdf", "map.pdf"))
    }

    private fun file(name: String, bytes: Long, kind: StorageKind = StorageKind.VIDEO, folder: String = "DCIM/Camera") =
        LargeFile(name, folder, bytes, 0L, "", Uri.parse("content://media/$name"), kind, isMedia = true)

    @Test fun largestKeepsOnlyTheBiggestAboveTheMinimum() {
        val l = StorageAnalyzer.Largest(keep = 3, minBytes = 10 * mb)
        listOf(5L, 50L, 20L, 80L, 11L, 60L).forEach { l.offer(file("f$it", it * mb)) }
        assertEquals(listOf("f80", "f60", "f50"), l.sortedDesc().map { it.name })
    }

    @Test fun folderTotalsAddUp() {
        val t = StorageAnalyzer.FolderTotals()
        t.add("DCIM/Camera", 3 * gb); t.add("Download", gb); t.add("DCIM/Camera", gb)
        val top = t.top(5)
        assertEquals("DCIM/Camera", top[0].path); assertEquals(4 * gb, top[0].bytes); assertEquals(2, top[0].files)
    }

    @Test fun categoriesNeverExceedUsedSpaceAndTheRestIsSystem() {
        val cats = StorageAnalyzer.categories(totalBytes = 100 * gb, freeBytes = 40 * gb,
            byKind = mapOf(StorageKind.VIDEO to 20 * gb, StorageKind.IMAGE to 10 * gb), appsBytes = 15 * gb)
        assertEquals(60 * gb, cats.sumOf { it.bytes })
        assertEquals(15 * gb, cats.first { it.key == "system" }.bytes)
        // Overlapping counts larger than the used space are scaled down, never drawn past it.
        val over = StorageAnalyzer.categories(100 * gb, 90 * gb, mapOf(StorageKind.VIDEO to 20 * gb), appsBytes = null)
        assertTrue(over.sumOf { it.bytes } <= 10 * gb)
        assertEquals("System, apps & other", over.last().label)
    }

    private fun report(files: List<LargeFile>, media: Boolean = true, usage: Boolean = true, trees: Int = 1) = StorageReport(
        totalBytes = 200 * gb, freeBytes = 100 * gb, categories = emptyList(), largestFiles = files, folders = emptyList(),
        apps = if (usage) emptyList() else null, appsCacheBytes = 0L, hasMediaAccess = media, hasUsageAccess = usage,
        scannedAllowedFolders = trees, scannedFiles = files.size, finishedAtMillis = 0L
    )

    @Test fun suggestionsAskForMissingAccessAndPointAtBigVideos() {
        val none = StorageAnalyzer.suggestions(report(emptyList(), media = false, usage = false, trees = 0)).map { it.action }
        assertTrue(SuggestionAction.ALLOW_MEDIA in none && SuggestionAction.ALLOW_USAGE in none && SuggestionAction.ADD_FOLDERS in none)
        val vids = StorageAnalyzer.suggestions(report(listOf(file("a", 3 * gb), file("b", 2 * gb), file("c", gb))))
        assertTrue(vids.any { it.action == SuggestionAction.SHOW_VIDEOS && "a" in it.detail })
    }

    @Test fun reportTextHasSizesNamesAndNoSurprises() {
        val text = StorageAnalyzer.reportText(report(listOf(file("Trip.mp4", 3 * gb))), "1.20.8")
        assertTrue(text.contains("DCIM/Camera/Trip.mp4"))
        assertTrue(text.contains("100 GB free"))
    }
}
