package com.folddesk.os.onedrive

import android.content.Context
import android.content.SharedPreferences

/** A small key/value store for sign-in tokens. */
interface TokenStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
    fun all(): Map<String, String>
    fun clear()
}

/** Thrown when the phone's encrypted storage can't be opened. FoldDesk then refuses to keep tokens at all. */
class SecureStorageUnavailableException(cause: Throwable? = null) : IllegalStateException(MESSAGE, cause) {
    companion object {
        const val MESSAGE =
            "Your phone's secure storage isn't working right now, so FoldDesk won't save your OneDrive sign-in " +
                "(it never stores sign-ins unencrypted). Restart the phone and try again. If it keeps happening, " +
                "use OneDrive through its own app or in the browser."
    }
}

/**
 * Rules for OneDrive refresh tokens: encrypted storage or nothing. Earlier versions fell back to a plain,
 * unencrypted file when encryption failed; [migrateLegacy] moves those tokens into encrypted storage (or,
 * if that's impossible, deletes them) so no plain copy is ever left behind.
 */
object SecureTokens {
    const val LEGACY_PLAIN_PREFS = "onedrive_tokens_plain"

    /** Opens encrypted storage, or throws [SecureStorageUnavailableException]. Never falls back to plain text. */
    fun open(factory: () -> TokenStore): TokenStore =
        try {
            factory()
        } catch (e: SecureStorageUnavailableException) {
            throw e
        } catch (e: Throwable) {
            throw SecureStorageUnavailableException(e)
        }

    /**
     * Moves tokens from the old unencrypted store into encrypted storage. The plain store is always emptied,
     * even when encryption is unavailable (the account then has to sign in again). Returns how many were moved.
     */
    fun migrateLegacy(legacy: TokenStore, openSecure: () -> TokenStore): Int {
        val old = legacy.all()
        if (old.isEmpty()) return 0
        val moved = runCatching {
            val secure = open(openSecure)
            old.forEach { (k, v) -> secure.put(k, v) }
            old.size
        }.getOrDefault(0)
        legacy.clear()
        return moved
    }
}

/** [TokenStore] over SharedPreferences (encrypted or legacy plain). */
class PrefsTokenStore(private val prefs: SharedPreferences) : TokenStore {
    override fun get(key: String): String? = prefs.getString(key, null)
    // commit(): a sign-in must really be stored before FoldDesk reports success.
    override fun put(key: String, value: String) { prefs.edit().putString(key, value).commit() }
    override fun remove(key: String) { prefs.edit().remove(key).commit() }
    override fun all(): Map<String, String> = prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
    override fun clear() { prefs.edit().clear().commit() }
}

internal object OneDriveSecureStore {
    private const val ENCRYPTED_PREFS = "onedrive_tokens"

    fun openEncrypted(context: Context): TokenStore = SecureTokens.open {
        val key = androidx.security.crypto.MasterKey.Builder(context)
            .setKeyScheme(androidx.security.crypto.MasterKey.KeyScheme.AES256_GCM).build()
        PrefsTokenStore(
            androidx.security.crypto.EncryptedSharedPreferences.create(
                context, ENCRYPTED_PREFS, key,
                androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        )
    }

    /** Runs once per start: no unencrypted OneDrive token stays on the phone. */
    fun migrateLegacy(context: Context) {
        val legacyFile = java.io.File(context.applicationInfo.dataDir, "shared_prefs/${SecureTokens.LEGACY_PLAIN_PREFS}.xml")
        if (!legacyFile.exists()) return
        val legacy = PrefsTokenStore(context.getSharedPreferences(SecureTokens.LEGACY_PLAIN_PREFS, Context.MODE_PRIVATE))
        SecureTokens.migrateLegacy(legacy) { openEncrypted(context) }
        runCatching { context.deleteSharedPreferences(SecureTokens.LEGACY_PLAIN_PREFS) }
    }
}
