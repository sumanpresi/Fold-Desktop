package com.folddesk.os

import com.folddesk.os.launcher.AppRef
import com.folddesk.os.launcher.DefaultHandler
import com.folddesk.os.launcher.FileCategory
import com.folddesk.os.windowmanager.InternalAppType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppRefTest {
    @Test
    fun parsesToolsAndAndroidAppsIncludingLegacyNames() {
        assertEquals(AppRef.Tool(InternalAppType.NOTES), AppRef.parse("NOTES"))
        assertEquals(AppRef.Tool(InternalAppType.NOTES), AppRef.parse("tool:NOTES"))
        assertEquals(AppRef.Android("com.google.android.apps.maps"), AppRef.parse("pkg:com.google.android.apps.maps"))
        assertNull(AppRef.parse("pkg:"))
        assertNull(AppRef.parse("NOT_A_TOOL"))
    }

    @Test
    fun csvRoundTripDropsDuplicates() {
        val refs = AppRef.parseCsv("NOTES,pkg:com.a,tool:NOTES,CALCULATOR")
        assertEquals("tool:NOTES,pkg:com.a,tool:CALCULATOR", AppRef.toCsv(refs))
    }

    @Test
    fun fileCategoriesAndHandlerMap() {
        assertEquals(FileCategory.PDF, FileCategory.forFile("Stratigraphy_Report.pdf", null))
        assertEquals(FileCategory.SPREADSHEET, FileCategory.forFile("NGDR.csv", "text/csv"))
        assertEquals(FileCategory.IMAGE, FileCategory.forFile("outcrop.JPG", null))
        assertEquals(FileCategory.TEXT, FileCategory.forFile("notes.md", "text/markdown"))
        val map = mapOf(FileCategory.PDF to "pkg:com.adobe.reader", FileCategory.IMAGE to DefaultHandler.ASK)
        assertEquals(map, DefaultHandler.parseMap(DefaultHandler.encodeMap(map)))
    }
}
