package com.folddesk.os

import com.folddesk.os.gdrive.GoogleSignInErrors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GoogleSignInErrorsTest {

    private val sha1 = "29:98:C5:DE:02:E7:7E:91:9C:DE:9A:7A:73:5E:FF:FF:12:36:22:60"

    @Test
    fun developerErrorNamesTheSigningKeyAndTheExactSha1() {
        val m = GoogleSignInErrors.message("a@gmail.com", 10, userCancelled = false, appSha1 = sha1)
        assertTrue(m.contains("DEVELOPER_ERROR 10"))
        assertTrue(m.contains("com.folddesk.os"))
        assertTrue(m.contains(sha1))
        assertFalse(m.contains("cancelled"))
    }

    @Test
    fun aRefusalIsNeverReportedAsCancelled() {
        assertFalse(GoogleSignInErrors.message("a@gmail.com", 8, false, sha1).contains("cancelled"))
        assertFalse(GoogleSignInErrors.message("a@gmail.com", null, false, sha1).contains("cancelled"))
        assertTrue(GoogleSignInErrors.message("a@gmail.com", 8, false, sha1).contains("status code 8"))
    }

    @Test
    fun onlyARealCancelSaysCancelled() {
        assertEquals("Google Drive sign-in for a@gmail.com was cancelled.", GoogleSignInErrors.message("a@gmail.com", 16, false, sha1))
        assertEquals("Google Drive sign-in for a@gmail.com was cancelled.", GoogleSignInErrors.message("a@gmail.com", null, true, sha1))
        assertTrue(GoogleSignInErrors.message("a@gmail.com", 7, false, sha1).contains("network"))
    }

    @Test
    fun fingerprintFormatMatchesGoogleCloud() {
        assertEquals("00:0A:FF", GoogleSignInErrors.fingerprint(byteArrayOf(0, 10, -1)))
    }

    /** FoldDesk must not reach hidden Android APIs by reflection (Android blocks it for apps anyway). */
    @Test
    fun noReflectionIntoAndroidInternals() {
        val src = File("src/main/java")
        assertTrue("run from the app module", src.isDirectory)
        val offenders = src.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, line ->
                if (Regex("""getMethod\(|getDeclaredMethod\(|getDeclaredField\(|Class\.forName\(|setLaunchWindowingMode""").containsMatchIn(line))
                    "${f.name}:${i + 1}: ${line.trim()}" else null
            }
        }.toList()
        assertTrue("Hidden-API reflection found:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }
}
