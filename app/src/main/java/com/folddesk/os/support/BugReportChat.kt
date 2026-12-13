package com.folddesk.os.support

import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "Bug report chat": a Claude chat link saved in Settings. When it is set, Report a bug sends the report to that
 * chat instead of Android's Share menu (which always starts a new chat):
 *  1. the pictures (screenshot + added photos) are saved to Pictures/FoldDesk bug reports (no permission needed),
 *  2. the report text is copied,
 *  3. the chat opens. The person pastes the report there and attaches the pictures with +.
 * Android gives no way for another app to post into a particular Claude chat, so paste + attach is the last step.
 * If the link can't be opened, FoldDesk falls back to the Share menu, so a report is never lost.
 */
object BugReportChat {
    private const val PREFS = "bug_report_chat"
    private const val KEY_URL = "chat_url"
    /** Where the pictures go, as MediaStore stores it (with the trailing slash). */
    const val PICTURES_PATH = "Pictures/FoldDesk bug reports/"
    /** Pictures FoldDesk saved there are removed after this many days. */
    private const val KEEP_DAYS = 7L
    /** Clipboard text is sent through Android's binder; stay far below its 1 MB limit. */
    const val MAX_CLIP_CHARS = 200_000

    private val allowedHosts = setOf("claude.ai", "www.claude.ai", "claude.com", "www.claude.com")

    private val _url = MutableStateFlow<String?>(null)
    /** The saved chat link, or null when reports should use the Share menu. Call [load] once first. */
    val url: StateFlow<String?> = _url.asStateFlow()
    @Volatile private var loaded = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context) {
        if (loaded) return
        _url.value = normalize(prefs(context).getString(KEY_URL, null))
        loaded = true
    }

    /** Saves [raw] if it is a Claude chat link. Returns false (and changes nothing) if it isn't. */
    fun save(context: Context, raw: String): Boolean {
        val link = normalize(raw) ?: return false
        prefs(context).edit().putString(KEY_URL, link).apply()
        _url.value = link
        loaded = true
        return true
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_URL).apply()
        _url.value = null
        loaded = true
    }

    /**
     * A clean https link to a page on claude.ai / claude.com, or null if [raw] isn't one.
     * Accepts a link pasted without "https://"; drops any #fragment; rejects the bare home page.
     */
    fun normalize(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text.length > 2000) return null
        val withScheme = if (text.contains("://")) text else "https://$text"
        val uri = runCatching { java.net.URI(withScheme) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        val host = uri.host?.lowercase() ?: return null
        if (host !in allowedHosts) return null
        if (uri.rawUserInfo != null || uri.port != -1) return null
        val path = uri.rawPath.orEmpty()
        if (path.isEmpty() || path == "/") return null
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return "https://$host$path$query"
    }

    /** Text for the toast after a report went to the chat. */
    fun afterSendMessage(savedPictures: Int, wantedPictures: Int): String = buildString {
        append("Report copied. In the chat, long-press the message box and Paste.")
        when {
            savedPictures == 1 -> append(" Attach the picture with + (it's in Pictures › FoldDesk bug reports).")
            savedPictures > 1 -> append(" Attach the $savedPictures pictures with + (they're in Pictures › FoldDesk bug reports).")
        }
        if (savedPictures < wantedPictures) append(" Some pictures couldn't be saved.")
    }

    enum class Route { CHAT, SHARE_MENU, FAILED }
    data class Outcome(val route: Route, val savedPictures: Int = 0, val wantedPictures: Int = 0)

    /**
     * Sends a report the way the person chose: to the saved chat if there is one, otherwise (or if the chat link
     * can't be opened) through Android's Share menu.
     */
    suspend fun send(context: Context, report: String, screenshot: Bitmap?, photos: List<Uri> = emptyList()): Outcome {
        load(context)
        val link = _url.value
        if (link != null) {
            val wanted = (if (screenshot != null) 1 else 0) + photos.take(BugReporter.MAX_PHOTOS).size
            val saved = withContext(Dispatchers.IO) { savePictures(context, screenshot, photos) }
            val opened = withContext(Dispatchers.Main) {
                BugReporter.copyToClipboard(context, report.take(MAX_CLIP_CHARS))
                openLink(context, link)
            }
            if (opened) return Outcome(Route.CHAT, saved, wanted)
        }
        val shared = BugReporter.share(context, report, screenshot, photos)
        return Outcome(if (shared) Route.SHARE_MENU else Route.FAILED)
    }

    /** Opens the chat (the Claude app if it handles the link, otherwise the browser). */
    fun openLink(context: Context, link: String): Boolean = try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(link))
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    /** Saves the screenshot and photos to Pictures/FoldDesk bug reports. Returns how many were saved. */
    private fun savePictures(context: Context, screenshot: Bitmap?, photos: List<Uri>): Int {
        val resolver = context.contentResolver
        removeOldPictures(context)
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        var saved = 0
        if (screenshot != null && saveOne(context, "FoldDesk-bug-$stamp.png", "image/png") { out ->
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, out)
            }) saved++
        photos.take(BugReporter.MAX_PHOTOS).forEachIndexed { i, src ->
            val type = runCatching { resolver.getType(src) }.getOrNull()?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
            if (saveOne(context, BugReporter.photoFileName(stamp, i, type), type) { out ->
                    val input = resolver.openInputStream(src) ?: return@saveOne false
                    input.use { it.copyTo(out) }
                    true
                }) saved++
        }
        return saved
    }

    /** Writes one picture through MediaStore; a half-written one is removed again. */
    private fun saveOne(context: Context, name: String, mimeType: String, write: (java.io.OutputStream) -> Boolean): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, PICTURES_PATH.trimEnd('/'))
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val item = runCatching { resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull()
            ?: return false
        val ok = runCatching {
            resolver.openOutputStream(item)?.use { write(it) } ?: false
        }.getOrDefault(false)
        if (!ok) {
            runCatching { resolver.delete(item, null, null) }
            return false
        }
        return runCatching {
            resolver.update(item, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            true
        }.getOrDefault(false)
    }

    /** Removes FoldDesk's own bug-report pictures older than [KEEP_DAYS] days, so they don't pile up in the gallery. */
    private fun removeOldPictures(context: Context) {
        val resolver = context.contentResolver
        val cutoffSeconds = System.currentTimeMillis() / 1000 - KEEP_DAYS * 24 * 3600
        val ids = mutableListOf<Long>()
        runCatching {
            resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID),
                "${MediaStore.Images.Media.RELATIVE_PATH} = ? AND ${MediaStore.Images.Media.DATE_ADDED} < ? AND " +
                    "${MediaStore.Images.Media.DISPLAY_NAME} LIKE 'FoldDesk-bug-%'",
                arrayOf(PICTURES_PATH, cutoffSeconds.toString()),
                null
            )?.use { c -> while (c.moveToNext()) ids += c.getLong(0) }
        }
        // Only pictures FoldDesk itself saved can be removed without asking; anything else is left alone.
        ids.forEach { id ->
            runCatching { resolver.delete(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), null, null) }
        }
    }
}
