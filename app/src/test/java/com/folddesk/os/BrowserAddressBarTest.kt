package com.folddesk.os

import com.folddesk.os.apps.BrowserTabStateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrowserAddressBarTest {

    @Test
    fun plainWordsBecomeSearch() {
        assertEquals(
            "https://duckduckgo.com/?q=deccan+traps+basalt",
            BrowserTabStateManager.searchUrlIfQuery("deccan traps basalt")
        )
        assertEquals(
            "https://duckduckgo.com/?q=geology",
            BrowserTabStateManager.searchUrlIfQuery("geology")
        )
    }

    @Test
    fun addressesAreNotSearched() {
        assertNull(BrowserTabStateManager.searchUrlIfQuery("gsi.gov.in"))
        assertNull(BrowserTabStateManager.searchUrlIfQuery("https://example.com/a b"))
        assertNull(BrowserTabStateManager.searchUrlIfQuery("   "))
    }

    @Test
    fun blockedSchemesAreNeverWrappedIntoSearch() {
        assertNull(BrowserTabStateManager.searchUrlIfQuery("javascript:alert(1)"))
        assertNull(BrowserTabStateManager.searchUrlIfQuery("data:text/html,hi there"))
    }
}
