package com.folddesk.os

import com.folddesk.os.apps.BrowserTabStateManager
import com.folddesk.os.security.UrlSecurityPolicy
import com.folddesk.os.windowmanager.SavedBrowserTab
import com.folddesk.os.windowmanager.WindowPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityManagerTest {

    @Test
    fun blocksDangerousSchemesAndValidatesNavigationRedirects() {
        assertNull(UrlSecurityPolicy.normalizeAndValidate("javascript:alert(1)"))
        assertNull(UrlSecurityPolicy.normalizeAndValidate("file:///etc/passwd"))
        assertNull(UrlSecurityPolicy.normalizeAndValidate("content://media/external/images/1"))
        assertNull(UrlSecurityPolicy.normalizeAndValidate("data:text/html,<h1>Hi</h1>"))
        assertNull(UrlSecurityPolicy.normalizeAndValidate("intent://scan/#Intent;end"))
        assertFalse(UrlSecurityPolicy.isAllowedNavigationUrl("javascript:void(0)"))
        assertFalse(UrlSecurityPolicy.isAllowedNavigationUrl("file:///sdcard/secret.txt"))
        assertTrue(UrlSecurityPolicy.isAllowedNavigationUrl("https://lifeos.example.com/dashboard"))
        assertEquals("https://example.com", UrlSecurityPolicy.normalizeAndValidate("example.com"))
    }

    @Test
    fun detectsExternalOAuthEndpoints() {
        assertTrue(UrlSecurityPolicy.isLikelyOAuthUrl("https://accounts.google.com/o/oauth2/v2/auth"))
        assertTrue(UrlSecurityPolicy.isLikelyOAuthUrl("https://login.microsoftonline.com/common/oauth2/v2.0/authorize"))
        assertFalse(UrlSecurityPolicy.isLikelyOAuthUrl("https://duckduckgo.com"))
    }

    @Test
    fun browserTabStateRestoresValidTabsAndFiltersUnsafeOnes() {
        val payload = WindowPayload(
            browserTabs = listOf(
                SavedBrowserTab("t1", "Safe", "https://example.com"),
                SavedBrowserTab("t2", "Bad", "javascript:alert(1)"),
                SavedBrowserTab("t3", "LifeOS", "https://lifeos.example.com")
            ),
            activeBrowserTabId = "t3"
        )
        val (tabs, activeId) = BrowserTabStateManager.restoreTabs(payload)
        assertEquals(2, tabs.size)
        assertEquals("t3", activeId)

        val (afterClose, nextActive) = BrowserTabStateManager.closeTab(tabs, activeId, "t3")
        assertEquals(1, afterClose.size)
        assertEquals("t1", nextActive)
    }

    @Test
    fun plainHttpIsUpgradedToHttpsToMatchTheNetworkPolicy() {
        assertEquals("https://example.com/page", UrlSecurityPolicy.normalizeAndValidate("http://example.com/page"))
        assertTrue(UrlSecurityPolicy.isInsecureHttp("http://example.com"))
        assertEquals("https://example.com", UrlSecurityPolicy.upgradeToHttps("http://example.com"))
    }
}
