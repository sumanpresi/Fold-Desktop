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
}
