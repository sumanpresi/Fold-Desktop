package com.folddesk.os

import com.folddesk.os.viewer.CsvParser
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvParserTest {

    @Test
    fun parsesStandardAndQuotedCsv() {
        val sample = "Sample,Lithology,Depth_m\r\nG-01,\"Quartz, fine\",12.5\r\nG-02,\"Shale \"\"dark\"\"\",24.0"
        val rows = CsvParser.parse(sample)
        assertEquals(3, rows.size)
        assertEquals(listOf("Sample", "Lithology", "Depth_m"), rows[0])
        assertEquals(listOf("G-01", "Quartz, fine", "12.5"), rows[1])
        assertEquals(listOf("G-02", "Shale \"dark\"", "24.0"), rows[2])
    }
}
