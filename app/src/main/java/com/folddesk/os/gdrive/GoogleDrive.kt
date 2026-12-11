package com.folddesk.os.gdrive

import android.accounts.Account
import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A file or folder in Google Drive. */
data class DriveFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    val webViewLink: String?
) {
    val isFolder: Boolean get() = mimeType == FOLDER_MIME
    /** Google Docs / Sheets / Slides have no file bytes; they open in the browser or are exported. */
    val isGoogleDoc: Boolean get() = mimeType.startsWith("application/vnd.google-apps.") && !isFolder

    companion object { const val FOLDER_MIME = "application/vnd.google-apps.folder" }
}

data class DriveQuota(val usedBytes: Long, val limitBytes: Long)

/** Google accounts connected to File Explorer (email addresses only; tokens are never stored by FoldDesk). */
object DriveAccounts {
    private const val PREFS = "gdrive_accounts"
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

/**
 * Google Drive through Google's own sign-in on the phone (Google Identity Services). FoldDesk never sees the
 * password; Android hands it a short-lived access token for the Drive scope, which is used for these REST calls
 * and kept only in memory.
 */
class GoogleDriveClient(private val context: Context) : com.folddesk.os.files.CloudDriveApi {
    override val serviceName = "Google Drive"
    override val trashName = "Google Drive's Trash"
    private val tokens = mutableMapOf<String, String>()

    fun request(email: String): AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
        .setAccount(Account(email, "com.google"))
        .build()

    /** Silent authorization (works after the user agreed once). Null means the consent screen is needed again. */
    suspend fun token(email: String, forceRefresh: Boolean = false): String? {
        if (!forceRefresh) tokens[email]?.let { return it }
        val result: AuthorizationResult = runCatching { Identity.getAuthorizationClient(context).authorize(request(email)).await() }.getOrNull()
            ?: return null
        if (result.hasResolution()) return null
        return result.accessToken?.also { tokens[email] = it }
    }

    fun remember(email: String, token: String) { tokens[email] = token }
    fun forget(email: String) { tokens.remove(email) }

    private suspend fun <T> call(email: String, block: (String) -> T): T = withContext(Dispatchers.IO) {
        val t = token(email) ?: throw DriveAuthException()
        try { block(t) } catch (e: DriveHttpException) {
            if (e.code != 401) throw e
            val fresh = token(email, forceRefresh = true) ?: throw DriveAuthException()
            block(fresh)
        }
    }

    private fun http(token: String, method: String, url: String, body: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.setRequestProperty("Authorization", "Bearer $token")
        c.connectTimeout = 15000; c.readTimeout = 30000
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        if (code !in 200..299) throw DriveHttpException(code, runCatching { c.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty())
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    override suspend fun list(email: String, folderId: String, search: String?): List<DriveFile> = call(email) { t ->
        val q = if (search.isNullOrBlank()) "'$folderId' in parents and trashed = false"
        else "name contains '${search.replace("'", "\\'")}' and trashed = false"
        val out = mutableListOf<DriveFile>()
        var pageToken: String? = null
        do {
            val url = "https://www.googleapis.com/drive/v3/files?pageSize=1000&orderBy=folder,name_natural" +
                "&fields=nextPageToken,files(id,name,mimeType,size,modifiedTime,webViewLink)" +
                "&q=" + URLEncoder.encode(q, "UTF-8") + (pageToken?.let { "&pageToken=$it" } ?: "")
            val json = JSONObject(http(t, "GET", url))
            val arr = json.optJSONArray("files")
            for (i in 0 until (arr?.length() ?: 0)) {
                val o = arr!!.getJSONObject(i)
                out += DriveFile(
                    o.getString("id"), o.optString("name"), o.optString("mimeType"),
                    o.optString("size", "0").toLongOrNull() ?: 0L,
                    parseTime(o.optString("modifiedTime")), o.optString("webViewLink").ifBlank { null }
                )
            }
            pageToken = json.optString("nextPageToken").ifBlank { null }
        } while (pageToken != null && out.size < 5000)
        out
    }

    override suspend fun quota(email: String): DriveQuota? = runCatching {
        call(email) { t ->
            val o = JSONObject(http(t, "GET", "https://www.googleapis.com/drive/v3/about?fields=storageQuota")).getJSONObject("storageQuota")
            DriveQuota(o.optString("usage", "0").toLong(), o.optString("limit", "0").toLongOrNull() ?: 0L)
        }
    }.getOrNull()

    /** Downloads a file into FoldDesk's cache and returns a shareable content:// address for opening it. */
    override suspend fun download(email: String, file: DriveFile, onProgress: (Long, Long) -> Unit): Uri = call(email) { t ->
        val dir = File(context.cacheDir, "exports/drive").apply { mkdirs() }
        val target = File(dir, file.name.replace('/', '_'))
        val c = URL("https://www.googleapis.com/drive/v3/files/${file.id}?alt=media").openConnection() as HttpURLConnection
        c.setRequestProperty("Authorization", "Bearer $t")
        c.connectTimeout = 15000; c.readTimeout = 60000
        if (c.responseCode !in 200..299) throw DriveHttpException(c.responseCode, "")
        c.inputStream.use { input ->
            target.outputStream().use { out ->
                val buf = ByteArray(64 * 1024); var done = 0L
                while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); done += n; onProgress(done, file.sizeBytes) }
            }
        }
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", target)
    }

    /**
     * Downloads straight into [target] (offline copies). Google Docs / Sheets / Slides / Drawings are exported
     * as Word / Excel / PowerPoint / PDF. Throws on any failure, leaving [target] for the caller to clean up.
     */
    suspend fun downloadToFile(email: String, file: DriveFile, target: File) = call(email) { t ->
        val url = if (file.isGoogleDoc) {
            val (_, mime) = exportFormat(file.mimeType) ?: throw DriveHttpException(415, "This Google file type can't be exported")
            "https://www.googleapis.com/drive/v3/files/${file.id}/export?mimeType=" + URLEncoder.encode(mime, "UTF-8")
        } else "https://www.googleapis.com/drive/v3/files/${file.id}?alt=media&supportsAllDrives=true"
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("Authorization", "Bearer $t")
        c.connectTimeout = 15000; c.readTimeout = 60000
        try {
            val code = c.responseCode
            if (code !in 200..299) throw DriveHttpException(code, runCatching { c.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty())
            c.inputStream.use { input -> target.outputStream().use { out -> input.copyTo(out, 64 * 1024) } }
        } finally { c.disconnect() }
        Unit
    }

    override suspend fun rename(email: String, id: String, newName: String) = call(email) { t ->
        http(t, "PATCH", "https://www.googleapis.com/drive/v3/files/$id", JSONObject().put("name", newName).toString()); Unit
    }

    /** Moves to Google Drive's own Trash (restorable for 30 days). */
    override suspend fun trash(email: String, id: String) = call(email) { t ->
        http(t, "PATCH", "https://www.googleapis.com/drive/v3/files/$id", JSONObject().put("trashed", true).toString()); Unit
    }

    override suspend fun createFolder(email: String, parentId: String, name: String) = call(email) { t ->
        http(t, "POST", "https://www.googleapis.com/drive/v3/files",
            JSONObject().put("name", name).put("mimeType", DriveFile.FOLDER_MIME).put("parents", org.json.JSONArray().put(parentId)).toString()); Unit
    }

    private fun parseTime(s: String): Long = runCatching { java.time.Instant.parse(s).toEpochMilli() }.getOrDefault(0L)

    companion object {
        const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive"

        /** Offline format for a Google file: (extension, MIME type), or null if it can't be exported. */
        fun exportFormat(googleMime: String): Pair<String, String>? = when (googleMime) {
            "application/vnd.google-apps.document" -> "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "application/vnd.google-apps.spreadsheet" -> "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "application/vnd.google-apps.presentation" -> "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "application/vnd.google-apps.drawing" -> "pdf" to "application/pdf"
            else -> null
        }
    }
}

class DriveAuthException : Exception("Sign in again")
class DriveHttpException(val code: Int, body: String) : Exception("Cloud error $code ${body.take(200)}")
