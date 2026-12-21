package com.folddesk.os

import com.folddesk.os.androidintegration.eject.ShizukuEject
import com.folddesk.os.androidintegration.eject.SmVolumes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The automatic eject ported from FoldFiles: reading "sm list-volumes" and the fallback wording. */
class ShizukuEjectTest {
    private val list = "public:8,1 mounted 1A2B-3C4D\npublic:179,1 mounted 9F00-ABCD\n"

    @Test
    fun findsTheDriveByUuid() {
        assertEquals("public:8,1", SmVolumes.findId(list, "1a2b-3c4d"))
        assertEquals("public:179,1", SmVolumes.findId(list, "9F00-ABCD"))
        assertNull(SmVolumes.findId(list, "0000-0000"))
        assertNull(SmVolumes.findId("", "1A2B-3C4D"))
        assertNull(SmVolumes.findId(list, ""))
    }

    @Test
    fun readsTheState() {
        assertEquals("mounted", SmVolumes.stateOf(list, "public:8,1"))
        assertEquals("unmounted", SmVolumes.stateOf("public:8,1 unmounted null\n", "public:8,1"))
        assertNull(SmVolumes.stateOf(list, "public:8,9"))
        assertFalse(SmVolumes.isOff("mounted"))
        assertFalse(SmVolumes.isOff("checking"))
        assertTrue(SmVolumes.isOff("unmounted"))
        assertTrue(SmVolumes.isOff("ejecting"))
        assertTrue(SmVolumes.isOff(null))
    }

    @Test
    fun fallbackExplainsWhyAndOffersShizukuOnlyWhenItHelps() {
        assertNotNull(ShizukuEject.tipFor(ShizukuEject.NOT_INSTALLED))
        assertNotNull(ShizukuEject.tipFor(ShizukuEject.NOT_RUNNING))
        assertEquals("FoldDesk could not eject it (busy).", ShizukuEject.tipFor("failed:busy"))
        assertNull(ShizukuEject.tipFor("ok"))
        assertTrue(ShizukuEject.offersShizuku(ShizukuEject.NOT_INSTALLED))
        assertTrue(ShizukuEject.offersShizuku(ShizukuEject.NOT_RUNNING))
        assertFalse(ShizukuEject.offersShizuku(ShizukuEject.DENIED))
        assertFalse(ShizukuEject.offersShizuku("failed:busy"))
    }

    @Test
    fun unmountRunsSmAndWaitsForAndroid() {
        val calls = mutableListOf<String>()
        var mounted = true
        val result = SmVolumes.unmountWith("1A2B-3C4D") { cmd ->
            val c = cmd.joinToString(" ")
            calls += c
            when (c) {
                "sm list-volumes public" -> if (mounted) list else "public:8,1 unmounted 1A2B-3C4D\n"
                "sm unmount public:8,1" -> { mounted = false; "" }
                else -> error("unexpected $c")
            }
        }
        assertEquals("ok", result)
        assertEquals(listOf("sm list-volumes public", "sm unmount public:8,1", "sm list-volumes public"), calls)
        assertEquals("notfound", SmVolumes.unmountWith("0000-0000") { list })
    }

    @Test
    fun ownHelperAnswersExplainTheFallback() {
        assertTrue(ShizukuEject.UNAVAILABLE.contains(ShizukuEject.NOT_RUNNING))
        assertFalse(ShizukuEject.UNAVAILABLE.contains("ok"))
        assertNotNull(ShizukuEject.tipFor(com.folddesk.os.androidintegration.eject.AdbEject.NO_WIFI))
        assertNotNull(ShizukuEject.tipFor(com.folddesk.os.androidintegration.eject.AdbEject.WIRELESS_DEBUGGING_OFF))
        assertNotNull(ShizukuEject.tipFor(com.folddesk.os.androidintegration.eject.AdbEject.NOT_PAIRED))
    }
}
