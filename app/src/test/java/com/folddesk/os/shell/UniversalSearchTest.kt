package com.folddesk.os.shell

import com.folddesk.os.launcher.InstalledAppInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalSearchTest {
    @Test
    fun calculatorEvaluates() {
        assertEquals("100", Calculator.evaluate("12*8+4"))
        assertEquals("2.5", Calculator.evaluate("5/2"))
        assertEquals("14", Calculator.evaluate("2*(3+4)"))
        assertNull(Calculator.evaluate("notes"))
        assertNull(Calculator.evaluate("42"))
    }

    @Test
    fun appsRankAboveActionsAndWebIsLast() {
        val apps = listOf(InstalledAppInfo("com.example.calendar", "Calendar Pro", null))
        val hits = UniversalSearchEngine.search("cal", apps, emptyList(), emptyList(), emptyList(), emptyList())
        assertTrue(hits.first() is SearchHit.App)
        assertTrue(hits.any { it is SearchHit.App && it.title == "Calendar Pro" })
        assertTrue(hits.last() is SearchHit.Web)
    }

    @Test
    fun keywordsFindSettingsActions() {
        val hits = UniversalSearchEngine.search("wallpaper", emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        assertTrue(hits.any { it is SearchHit.Action && it.action == SearchAction.WALLPAPER })
    }
}
