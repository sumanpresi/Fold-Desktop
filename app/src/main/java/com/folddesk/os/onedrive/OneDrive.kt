package com.folddesk.os.onedrive

import com.folddesk.os.support.logFailure

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.FileProvider
import com.folddesk.os.files.CloudDriveApi
import com.folddesk.os.gdrive.DriveAuthException
import com.folddesk.os.gdrive.DriveFile
import com.folddesk.os.gdrive.DriveHttpException
import com.folddesk.os.gdrive.DriveQuota
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * OneDrive through Microsoft's own sign-in page (OAuth 2.0 with PKCE, opened in the browser).
 *
 * Why not the OneDrive app? Like Google Drive, the OneDrive app does not let other apps open whole folders through
 * Android's picker ("Use this folder" is greyed out), so FoldDesk signs in to Microsoft Graph instead. FoldDesk never
 * sees the password. The sign-in needs an "Application (client) ID", which the user creates once in Microsoft Entra
 * (see [OneDriveAuth.SETUP_STEPS]); it is stored on the phone, and so is the refresh token (encrypted).
 */
object OneDriveAuth {
    const val REDIRECT_URI = "folddesk://onedrive-auth"
    private const val AUTHORITY = "https://login.microsoftonline.com/common/oauth2/v2.0"
    private const val SCOPES = "offline_access User.Read Files.ReadWrite.All"
    private const val PREFS = "onedrive_auth"

    val SETUP_STEPS = listOf(
        "Open portal.azure.com in a browser and sign in with your Microsoft account (a free account is enough).",
        "Search for \"App registrations\" and tap New registration.",
        "Name: FoldDesk. Supported account types: \"Accounts in any organizational directory and personal Microsoft accounts\".",
        "Redirect URI: choose \"Public client/native (mobile & desktop)\" and enter  $REDIRECT_URI",
        "Tap Register, then copy the \"Application (client) ID\" and paste it below."
    )

    private fun plain(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Refresh tokens are kept only in encrypted storage (AES-256). If the phone's encrypted storage fails,
     * this throws [SecureStorageUnavailableException] instead of falling back to unencrypted storage.
     */
    private fun secure(context: Context): TokenStore = OneDriveSecureStore.openEncrypted(context)

    /** Null if encrypted storage works; otherwise the explanation to show before sign-in starts. */
    fun secureStorageProblem(context: Context): String? =
        runCatching { secure(context); null }.getOrElse { (it as? SecureStorageUnavailableException)?.message ?: SecureStorageUnavailableException.MESSAGE }

    fun clientId(context: Context): String? = plain(context).getString("client_id", null)?.trim()?.ifBlank { null }

    /** Accepts the GUID shown in Entra (xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx). */
    fun isValidClientId(id: String): Boolean =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$").matches(id.trim())

    fun setClientId(context: Context, id: String) { plain(context).edit().putString("client_id", id.trim()).apply() }

    private fun randomUrlSafe(bytes: Int): String {
        val b = ByteArray(bytes).also { SecureRandom().nextBytes(it) }
        return Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    /** Opens Microsoft's sign-in page. The browser comes back to FoldDesk through [REDIRECT_URI]. */
    fun begin(context: Context, loginHint: String? = null): Boolean {
        val id = clientId(context) ?: return false
        if (secureStorageProblem(context) != null) return false
        val verifier = randomUrlSafe(48)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
        val state = randomUrlSafe(16)
        plain(context).edit().putString("verifier", verifier).putString("state", state).apply()
        val url = Uri.parse("$AUTHORITY/authorize").buildUpon()
            .appendQueryParameter("client_id", id)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_mode", "query")
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("prompt", "select_account")
            .apply { if (loginHint != null) appendQueryParameter("login_hint", loginHint) }
            .build()
        return runCatching {
            val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
            tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            tab.launchUrl(context, url)
            true
        }.getOrElse {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
            }.getOrDefault(false)
        }
    }

    fun isRedirect(uri: Uri?): Boolean = uri != null && uri.scheme == "folddesk" && uri.host == "onedrive-auth"

    /** Finishes sign-in from the redirect: swaps the code for tokens and remembers the account. Returns its e-mail. */
    suspend fun complete(context: Context, redirect: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            redirect.getQueryParameter("error")?.let { err ->
                throw IllegalStateException(redirect.getQueryParameter("error_description")?.take(240) ?: err)
            }
            val p = plain(context)
            val expected = p.getString("state", null)
            require(expected != null && expected == redirect.getQueryParameter("state")) { "The sign-in answer didn't match. Please try again." }
            val code = redirect.getQueryParameter("code") ?: throw IllegalStateException("Microsoft didn't return a sign-in code.")
            val tokenJson = postForm(
                "$AUTHORITY/token",
                mapOf(
                    "client_id" to (clientId(context) ?: error("No client ID")),
                    "grant_type" to "authorization_code",
                    "code" to code,
                    "redirect_uri" to REDIRECT_URI,
                    "code_verifier" to (p.getString("verifier", null) ?: error("Sign-in expired, try again")),
                    "scope" to SCOPES
                )
            )
            p.edit().remove("verifier").remove("state").apply()
            val access = tokenJson.getString("access_token")
            val me = JSONObject(OneDriveClient.httpGet(access, "${OneDriveClient.GRAPH}/me?\$select=mail,userPrincipalName,displayName"))
            val email = me.optString("mail").ifBlank { me.optString("userPrincipalName") }.ifBlank { "OneDrive" }
            // Fails with SecureStorageUnavailableException (shown to the user) rather than saving it unencrypted.
            secure(context).put("rt_$email", tokenJson.optString("refresh_token"))
            OneDriveTokens.put(email, access, tokenJson.optLong("expires_in", 3600))
            OneDriveAccounts.add(context, email)
            email
        }.logFailure("OneDrive:114")
    }

    /** New access token from the stored refresh token (Microsoft rotates it, so the new one is saved). */
    fun refresh(context: Context, email: String): String? {
        val store = runCatching { secure(context) }.getOrNull() ?: return null
        val rt = store.get("rt_$email")?.ifBlank { null } ?: return null
        val id = clientId(context) ?: return null
        val json = runCatching {
            postForm("$AUTHORITY/token", mapOf("client_id" to id, "grant_type" to "refresh_token", "refresh_token" to rt, "scope" to SCOPES))
        }.getOrNull() ?: return null
        json.optString("refresh_token").takeIf { it.isNotBlank() }?.let { store.put("rt_$email", it) }
        val access = json.optString("access_token").ifBlank { null } ?: return null
        OneDriveTokens.put(email, access, json.optLong("expires_in", 3600))
        return access
    }

    fun signOut(context: Context, email: String) {
        runCatching { secure(context).remove("rt_$email") }.logFailure("OneDrive:160")
        OneDriveTokens.forget(email)
        OneDriveAccounts.remove(context, email)
    }

    private fun postForm(url: String, form: Map<String, String>): JSONObject {
        val body = form.entries.joinToString("&") { (k, v) -> URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8") }
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 15000; c.readTimeout = 30000
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.outputStream.use { it.write(body.toByteArray()) }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            val msg = runCatching { JSONObject(text).optString("error_description") }.getOrNull()?.lineSequence()?.firstOrNull()
            throw IllegalStateException(msg?.ifBlank { null } ?: "Microsoft sign-in error $code")
        }
        return JSONObject(text)
    }
}

/** Short-lived access tokens, kept in memory only. */
internal object OneDriveTokens {
    private val map = mutableMapOf<String, Pair<String, Long>>()
    @Synchronized fun put(email: String, token: String, expiresInSec: Long) {
        map[email] = token to (System.currentTimeMillis() + (expiresInSec - 120).coerceAtLeast(60) * 1000)
    }
    @Synchronized fun valid(email: String): String? = map[email]?.takeIf { it.second > System.currentTimeMillis() }?.first
    @Synchronized fun forget(email: String) { map.remove(email) }
}

/** Microsoft accounts connected to File Explorer (e-mail addresses). */
object OneDriveAccounts {
    private const val PREFS = "onedrive_accounts"
    private val _accounts = MutableStateFlow<List<String>>(emptyList())
    val accounts: StateFlow<List<String>> = _accounts.asStateFlow()

    fun load(context: Context) {
        _accounts.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("emails", "").orEmpty().split('\n').filter { it.isNotBlank() }
    }

    fun add(context: Context, email: String) = save(context, (_accounts.value + email).distinct())
    fun remove(context: Context, email: String) = save(context, _accounts.value - email)

    private fun save(context: Context, list: List<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("emails", list.joinToString("\n")).apply()
        _accounts.value = list
    }
}

/** OneDrive files through Microsoft Graph. */
class OneDriveClient(private val context: Context) : CloudDriveApi {
    override val serviceName = "OneDrive"
    override val trashName = "OneDrive's Recycle bin"

    private fun token(email: String, force: Boolean = false): String? {
        if (!force) OneDriveTokens.valid(email)?.let { return it }
        return OneDriveAuth.refresh(context, email)
    }

    private suspend fun <T> call(email: String, block: (String) -> T): T = withContext(Dispatchers.IO) {
        val t = token(email) ?: throw DriveAuthException()
        try { block(t) } catch (e: DriveHttpException) {
            if (e.code != 401) throw e
            val fresh = token(email, force = true) ?: throw DriveAuthException()
            block(fresh)
        }
    }

    override suspend fun list(account: String, folderId: String, search: String?): List<DriveFile> = call(account) { t ->
        val select = "\$select=id,name,size,lastModifiedDateTime,folder,file,webUrl&\$top=200"
        var url: String? = when {
            !search.isNullOrBlank() -> "$GRAPH/me/drive/root/search(q='${URLEncoder.encode(search.replace("'", "''"), "UTF-8")}')?$select"
            folderId == "root" -> "$GRAPH/me/drive/root/children?$select"
            else -> "$GRAPH/me/drive/items/$folderId/children?$select"
        }
        val out = mutableListOf<DriveFile>()
        while (url != null && out.size < 5000) {
            val json = JSONObject(httpGet(t, url))
            val arr = json.optJSONArray("value")
            for (i in 0 until (arr?.length() ?: 0)) {
                val o = arr!!.getJSONObject(i)
                val isFolder = o.has("folder")
                out += DriveFile(
                    id = o.getString("id"),
                    name = o.optString("name"),
                    mimeType = if (isFolder) DriveFile.FOLDER_MIME else o.optJSONObject("file")?.optString("mimeType").orEmpty(),
                    sizeBytes = if (isFolder) 0L else o.optLong("size"),
                    modifiedMillis = runCatching { java.time.Instant.parse(o.optString("lastModifiedDateTime")).toEpochMilli() }.getOrDefault(0L),
                    webViewLink = o.optString("webUrl").ifBlank { null }
                )
            }
            url = json.optString("@odata.nextLink").ifBlank { null }
        }
        out.sortedWith(compareBy<DriveFile>({ !it.isFolder }, { it.name.lowercase() }))
    }

    override suspend fun quota(account: String): DriveQuota? = runCatching {
        call(account) { t ->
            val q = JSONObject(httpGet(t, "$GRAPH/me/drive?\$select=quota")).getJSONObject("quota")
            DriveQuota(q.optLong("used"), q.optLong("total"))
        }
    }.getOrNull()

    override suspend fun download(account: String, file: DriveFile, onProgress: (Long, Long) -> Unit): Uri = call(account) { t ->
        val dir = File(context.cacheDir, "exports/onedrive").apply { mkdirs() }
        val target = File(dir, file.name.replace('/', '_'))
        // Graph answers with a redirect to a pre-signed download address; fetch that without the token.
        val first = URL("$GRAPH/me/drive/items/${file.id}/content").openConnection() as HttpURLConnection
        first.instanceFollowRedirects = false
        first.setRequestProperty("Authorization", "Bearer $t")
        first.connectTimeout = 15000; first.readTimeout = 60000
        val code = first.responseCode
        val conn = when (code) {
            in 300..399 -> (URL(first.getHeaderField("Location")).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000; readTimeout = 60000
            }
            in 200..299 -> first
            else -> throw DriveHttpException(code, "")
        }
        if (conn.responseCode !in 200..299) throw DriveHttpException(conn.responseCode, "")
        conn.inputStream.use { input ->
            target.outputStream().use { out ->
                val buf = ByteArray(64 * 1024); var done = 0L
                while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); done += n; onProgress(done, file.sizeBytes) }
            }
        }
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", target)
    }

    override suspend fun rename(account: String, id: String, newName: String) = call(account) { t ->
        http(t, "PATCH", "$GRAPH/me/drive/items/$id", JSONObject().put("name", newName).toString()); Unit
    }

    /** Deleting in Graph moves the item to OneDrive's own Recycle bin. */
    override suspend fun trash(account: String, id: String) = call(account) { t ->
        http(t, "DELETE", "$GRAPH/me/drive/items/$id", null); Unit
    }

    override suspend fun createFolder(account: String, parentId: String, name: String) = call(account) { t ->
        val parent = if (parentId == "root") "$GRAPH/me/drive/root/children" else "$GRAPH/me/drive/items/$parentId/children"
        http(t, "POST", parent, JSONObject().put("name", name).put("folder", JSONObject())
            .put("@microsoft.graph.conflictBehavior", "rename").toString()); Unit
    }

    companion object {
        const val GRAPH = "https://graph.microsoft.com/v1.0"

        fun httpGet(token: String, url: String): String = http(token, "GET", url, null)

        fun http(token: String, method: String, url: String, body: String?): String {
            val c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = method
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Accept", "application/json")
            c.connectTimeout = 15000; c.readTimeout = 30000
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            if (code !in 200..299) throw DriveHttpException(code, runCatching { c.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty())
            return if (code == 204) "" else c.inputStream.bufferedReader().use { it.readText() }
        }
    }
}
