package com.folddesk.os

import com.folddesk.os.support.AppVersion
import org.junit.Assert.assertEquals
import org.junit.Test

class AppVersionTest {
    @Test
    fun shortNameDropsBuildTypeSuffix() {
        assertEquals("1.20.2", AppVersion.shortName("1.20.2"))
        assertEquals("1.20.2", AppVersion.shortName("1.20.2-debug"))
    }

    @Test
    fun fullLabelShowsBuildAndVersionCodeTogether() {
        // Build 114 is the GitHub run (also in the release tag v1.20.2-build114); code = run + 100.
        assertEquals("1.20.2 (build 114 · code 214)", AppVersion.fullLabel("1.20.2", "build 114", 214))
        assertEquals("1.20.2-debug (build local · code 100)", AppVersion.fullLabel("1.20.2-debug", "build local", 100))
    }
}
