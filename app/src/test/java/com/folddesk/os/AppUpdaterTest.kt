package com.folddesk.os

import com.folddesk.os.support.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    private val sample = """
        {
          "tag_name": "v1.20.0-build105",
          "html_url": "https://github.com/sumanpresi/Fold-Desktop/releases/tag/v1.20.0-build105",
          "body": "Report bug and Update buttons\n\nBuilt automatically from abc.",
          "assets": [
            { "name": "notes.txt", "size": 10, "browser_download_url": "https://example.com/notes.txt" },
            { "name": "FoldDeskOS-1.20.0.apk", "size": 12345678,
              "browser_download_url": "https://github.com/sumanpresi/Fold-Desktop/releases/download/v1.20.0-build105/FoldDeskOS-1.20.0.apk" }
          ]
        }
    """.trimIndent()

    @Test
    fun parsesLatestReleaseAndPicksTheApk() {
        val r = AppUpdater.parseRelease(sample)
        assertNotNull(r)
        r!!
        assertEquals("1.20.0", r.version)
        assertEquals(105, r.build)
        assertEquals(12345678L, r.apkSize)
        assertTrue(r.apkUrl.endsWith("FoldDeskOS-1.20.0.apk"))
        assertEquals("1.20.0 (build 105)", r.label)
    }

    @Test
    fun releaseWithoutApkOrBuildNumberIsIgnored() {
        assertNull(AppUpdater.parseRelease("""{"tag_name":"v1.20.0-build105","assets":[]}"""))
        assertNull(AppUpdater.parseRelease("""{"tag_name":"ci-screenshots","assets":[{"name":"a.apk","browser_download_url":"x"}]}"""))
        assertNull(AppUpdater.parseRelease("not json"))
    }

    @Test
    fun newerMeansHigherBuildNumber() {
        val r = AppUpdater.parseRelease(sample)!!
        assertTrue(AppUpdater.isNewer(r, 104))
        assertFalse(AppUpdater.isNewer(r, 105))
        assertFalse(AppUpdater.isNewer(r, 110))
    }

    @Test
    fun tagHelpers() {
        assertEquals(104, AppUpdater.buildFromTag("v1.19.3-build104"))
        assertEquals("1.19.3", AppUpdater.versionFromTag("v1.19.3-build104"))
        assertNull(AppUpdater.buildFromTag("v1.19.3"))
    }

    @Test
    fun sha256FileIsFoundAndParsed() {
        val json = sample.replace("\"assets\": [", "\"assets\": [ { \"name\": \"FoldDeskOS-1.20.0.apk.sha256\", \"size\": 90, \"browser_download_url\": \"https://x/FoldDeskOS-1.20.0.apk.sha256\" },")
        val r = AppUpdater.parseRelease(json)!!
        assertTrue(r.apkUrl.endsWith(".apk"))
        assertEquals("https://x/FoldDeskOS-1.20.0.apk.sha256", r.sha256Url)
        val hex = "A".repeat(64)
        assertEquals("a".repeat(64), AppUpdater.parseSha256("$hex  FoldDeskOS-1.20.0.apk\n"))
        assertNull(AppUpdater.parseSha256("not a hash"))
    }

    @Test
    fun sha256OfFile() {
        val f = java.io.File.createTempFile("folddesk", ".bin").apply { writeText("abc"); deleteOnExit() }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", AppUpdater.sha256Of(f))
    }

    @Test
    fun autoCheckAsksGitHubAtMostEveryFewHours() {
        val h = 60L * 60 * 1000
        assertTrue(AppUpdater.shouldAutoCheck(0L, 10 * h))           // never checked
        assertFalse(AppUpdater.shouldAutoCheck(10 * h, 11 * h))      // 1 hour ago: reuse the last answer
        assertTrue(AppUpdater.shouldAutoCheck(10 * h, 13 * h))       // 3 hours ago: ask again
        assertTrue(AppUpdater.shouldAutoCheck(10 * h, 9 * h))        // clock went backwards: ask again
    }

    @Test
    fun signersMustBeKnownAndIdentical() {
        assertTrue(AppUpdater.sameSigners(setOf("a"), setOf("a")))
        assertFalse(AppUpdater.sameSigners(setOf("a"), setOf("b")))
        // Fail closed: an unreadable or missing signature is never treated as a match.
        assertFalse(AppUpdater.sameSigners(null, setOf("a")))
        assertFalse(AppUpdater.sameSigners(setOf("a"), emptySet()))
        assertFalse(AppUpdater.sameSigners(null, null))
    }
}
