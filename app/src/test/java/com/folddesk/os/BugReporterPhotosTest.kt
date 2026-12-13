package com.folddesk.os

import com.folddesk.os.support.BugReporter
import org.junit.Assert.assertEquals
import org.junit.Test

class BugReporterPhotosTest {
    @Test fun photoNamesKeepTheirType() {
        assertEquals("FoldDesk-bug-S-photo1.png", BugReporter.photoFileName("S", 0, "image/png"))
        assertEquals("FoldDesk-bug-S-photo2.jpg", BugReporter.photoFileName("S", 1, "image/jpeg"))
        assertEquals("FoldDesk-bug-S-photo3.jpg", BugReporter.photoFileName("S", 2, null))
        assertEquals("FoldDesk-bug-S-photo4.heic", BugReporter.photoFileName("S", 3, "IMAGE/HEIC"))
    }

    @Test fun atMostFivePhotos() = assertEquals(5, BugReporter.MAX_PHOTOS)
}
