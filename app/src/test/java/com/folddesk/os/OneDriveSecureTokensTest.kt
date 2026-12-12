package com.folddesk.os

import com.folddesk.os.onedrive.SecureStorageUnavailableException
import com.folddesk.os.onedrive.SecureTokens
import com.folddesk.os.onedrive.TokenStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OneDriveSecureTokensTest {

    private class MemoryStore(initial: Map<String, String> = emptyMap()) : TokenStore {
        val map = initial.toMutableMap()
        override fun get(key: String) = map[key]
        override fun put(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
        override fun all(): Map<String, String> = map.toMap()
        override fun clear() = map.clear()
    }

    @Test
    fun openFailureIsSecureFailureNotPlainFallback() {
        try {
            SecureTokens.open { throw java.security.KeyStoreException("keystore broken") }
            fail("expected SecureStorageUnavailableException")
        } catch (e: SecureStorageUnavailableException) {
            assertTrue(e.message!!.contains("won't save your OneDrive sign-in"))
            assertTrue(e.cause is java.security.KeyStoreException)
        }
    }

    @Test
    fun openSuccessReturnsTheEncryptedStore() {
        val secure = MemoryStore()
        assertTrue(SecureTokens.open { secure } === secure)
    }

    @Test
    fun legacyPlainTokensMoveToEncryptedStoreAndPlainIsEmptied() {
        val legacy = MemoryStore(mapOf("rt_a@x.com" to "token-a", "rt_b@x.com" to "token-b"))
        val secure = MemoryStore()
        val moved = SecureTokens.migrateLegacy(legacy) { secure }
        assertEquals(2, moved)
        assertEquals("token-a", secure.get("rt_a@x.com"))
        assertTrue(legacy.all().isEmpty())
    }

    @Test
    fun legacyPlainTokensAreDeletedEvenWhenEncryptionIsUnavailable() {
        val legacy = MemoryStore(mapOf("rt_a@x.com" to "token-a"))
        val moved = SecureTokens.migrateLegacy(legacy) { throw IllegalStateException("no keystore") }
        assertEquals(0, moved)
        assertTrue("no unencrypted token may remain", legacy.all().isEmpty())
    }

    @Test
    fun nothingToMigrateDoesNotOpenSecureStorage() {
        var opened = false
        assertEquals(0, SecureTokens.migrateLegacy(MemoryStore()) { opened = true; MemoryStore() })
        assertTrue(!opened)
    }
}
