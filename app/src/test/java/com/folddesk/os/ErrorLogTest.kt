package com.folddesk.os

import com.folddesk.os.support.BugReporter
import com.folddesk.os.support.logFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorLogTest {

    @Test
    fun caughtFailuresAreRecordedAndKeepTheirResult() {
        val failed = runCatching<Int> { throw IllegalStateException("disk full") }.logFailure("ErrorLogTest:save")
        assertTrue(failed.isFailure)
        assertTrue(BugReporter.errorsText().contains("ErrorLogTest:save  IllegalStateException: disk full"))
    }

    @Test
    fun successesAreNotRecorded() {
        val ok = runCatching { 42 }.logFailure("ErrorLogTest:never")
        assertEquals(42, ok.getOrNull())
        assertTrue(!BugReporter.errorsText().contains("ErrorLogTest:never"))
    }
}
