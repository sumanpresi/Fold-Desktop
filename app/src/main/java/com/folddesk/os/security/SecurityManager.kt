package com.folddesk.os.security

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.net.URI

data class PermissionDisclosure(
    val permissionName: String,
    val scope: String,
    val purpose: String,
    val grantedBySystem: Boolean
)

/**
 * Pure JVM-testable URL & security policy validator.
 */
object UrlSecurityPolicy {
    private val ALLOWED_SCHEMES = setOf("http", "https")
    private val BLOCKED_PREFIXES = listOf(
        "javascript:", "file:", "content:", "data:", "intent:", "blob:", "about:"
    )

    fun normalizeAndValidate(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        if (BLOCKED_PREFIXES.any { lower.startsWith(it) }) {
            return null
        }
        val candidate = if (lower.startsWith("https://")) {
            trimmed
        } else if (lower.startsWith("http://")) {
            // Plain http is blocked by the app's network security policy (usesCleartextTraffic=false),
            // so open the secure https version instead of failing with a confusing error.
            upgradeToHttps(trimmed)
        } else if (trimmed.contains("://")) {
            return null
        } else {
            "https://$trimmed"
        }
        return try {
            val uri = URI(candidate)
            if (uri.scheme?.lowercase() in ALLOWED_SCHEMES && !uri.host.isNullOrBlank()) {
                uri.toString()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** True for a plain-http address, which FoldDesk opens as https (cleartext traffic is not allowed). */
    fun isInsecureHttp(url: String): Boolean = url.trim().lowercase().startsWith("http://")

    fun upgradeToHttps(url: String): String = "https://" + url.trim().substring("http://".length)

    const val HTTP_BLOCKED_MESSAGE =
        "FoldDesk only loads secure https:// pages, so this http:// address was opened as https://. " +
            "If the site has no https version it cannot be opened here."

    fun isAllowedNavigationUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        return normalizeAndValidate(trimmed) != null
    }

    fun isLikelyOAuthUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("accounts.google.com") ||
            lower.contains("login.microsoftonline.com") ||
            lower.contains("appleid.apple.com") ||
            lower.contains("/oauth2/") ||
            lower.contains("/oauth/authorize") ||
            lower.contains("auth0.com/authorize") ||
            lower.contains(".okta.com/oauth2")
    }
}

class SecurityManager(private val context: Context) {

    private val securePrefs: SharedPreferences? by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "folddesk_secure_prefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrNull()
    }

    fun saveSecret(key: String, value: String): Boolean {
        val prefs = securePrefs ?: return false
        prefs.edit().putString(key, value).apply()
        return true
    }

    fun readSecret(key: String): String? = securePrefs?.getString(key, null)

    fun removeSecret(key: String) {
        securePrefs?.edit()?.remove(key)?.apply()
    }

    fun isEncryptedStorageReady(): Boolean = securePrefs != null

    @SuppressLint("SetJavaScriptEnabled")
    fun configureHardenedWebView(webView: WebView, desktopUserAgent: Boolean) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            setSupportMultipleWindows(false)
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            if (desktopUserAgent) {
                userAgentString =
                    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
            }
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
    }

    fun clearWebViewSessionData() {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
            WebStorage.getInstance().deleteAllData()
        }
    }

    fun getWebViewSessionDisclosure(): String =
        "Android's WebView CookieManager is shared across embedded browser windows within the app process (third-party cookies remain blocked). " +
            "True per-window isolated login sessions are not supported inside a single-process WebView. " +
            "For Google OAuth or isolated sessions, open the web app in Chrome Custom Tabs or your external browser."

    fun getPermissionDisclosures(): List<PermissionDisclosure> = listOf(
        PermissionDisclosure(
            permissionName = "INTERNET",
            scope = "Normal Android permission",
            purpose = "Used only by the built-in Web Browser and Custom Web Apps when you open a URL.",
            grantedBySystem = true
        ),
        PermissionDisclosure(
            permissionName = "ACCESS_NETWORK_STATE",
            scope = "Normal Android permission",
            purpose = "Displays online/offline state in the desktop status panel.",
            grantedBySystem = true
        ),
        PermissionDisclosure(
            permissionName = "Storage Access Framework (SAF)",
            scope = "Explicit per-folder user consent",
            purpose = "Grants access strictly to folders you select in the Android folder picker. Persisted permissions are validated on access.",
            grantedBySystem = false
        ),
        PermissionDisclosure(
            permissionName = "Launcher Intent Query (<queries>)",
            scope = "Manifest intent visibility",
            purpose = "Lists launchable installed Android apps without requiring QUERY_ALL_PACKAGES.",
            grantedBySystem = true
        ),
        PermissionDisclosure(
            permissionName = "Google backup: settings only",
            scope = "Manifest & Data Extraction Rules",
            purpose = "Automatic Google backup includes only FoldDesk settings and the desktop list. The database (notes, documents, " +
                "clipboard and browser history, tasks, calendar) and encrypted preferences are excluded. A direct phone-to-phone " +
                "transfer moves everything except encrypted preferences. Full backups are only made when you save a backup file.",
            grantedBySystem = true
        )
    )
}
