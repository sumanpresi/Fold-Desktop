package com.folddesk.os.support

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.core.content.FileProvider
import com.folddesk.os.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/** A bug report being written: the screenshot taken when "Report bug" was tapped, and what FoldDesk looked like then. */
data class BugReportDraft(val screenshot: Bitmap?, val screenState: String)

/**
 * Report bug: one tap captures FoldDesk's screen, its state and recent messages/errors, and hands
 * them to Android's Share menu (pick Claude). Also catches crashes so the next start can offer to send them.
 */
object BugReporter {
    /** Non-null while the "Report a bug" dialog is open. */
    val draft = MutableStateFlow<BugReportDraft?>(null)

    private const val MAX_MESSAGES = 40
    private val recentMessages = ArrayDeque<String>()
    private const val CRASH_DIR = "bugreports"
    private const val CRASH_FILE = "last_crash.txt"

    /** Remembers a message FoldDesk showed (notification or toast); the last few go into every report. */
    fun note(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        synchronized(recentMessages) {
            recentMessages.addLast("$time  $message")
            while (recentMessages.size > MAX_MESSAGES) recentMessages.removeFirst()
        }
    }

    private fun messagesText(): String = synchronized(recentMessages) {
        if (recentMessages.isEmpty()) "(none)" else recentMessages.joinToString("\n")
    }

    private const val MAX_ERRORS = 40
    private val recentErrors = ArrayDeque<String>()

    /** Remembers an error FoldDesk caught and recovered from (see [logFailure]); the last few go into every report. */
    fun noteError(where: String, error: Throwable) {
        ErrorLog.warn(where, error)
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = "$time  $where  ${error.javaClass.simpleName}: ${error.message?.take(200) ?: "(no message)"}"
        synchronized(recentErrors) {
            recentErrors.addLast(line)
            while (recentErrors.size > MAX_ERRORS) recentErrors.removeFirst()
        }
    }

    internal fun errorsText(): String = synchronized(recentErrors) {
        if (recentErrors.isEmpty()) "(none)" else recentErrors.joinToString("\n")
    }

    // ---------------- Crashes ----------------

    /** Saves any crash to a file before Android closes the app, so the next start can offer to send it. */
    fun installCrashHandler(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val dir = File(appContext.filesDir, CRASH_DIR).apply { mkdirs() }
                File(dir, CRASH_FILE).writeText(
                    buildString {
                        appendLine("FoldDesk crash report")
                        appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
                        appendLine(deviceInfo())
                        appendLine("Thread: ${thread.name}")
                        appendLine()
                        appendLine("Error:")
                        appendLine(error.stackTraceToString().take(12_000))
                        appendLine()
                        appendLine("Messages FoldDesk showed just before:")
                        appendLine(messagesText())
                        appendLine()
                        appendLine("Errors FoldDesk caught just before:")
                        appendLine(errorsText())
                    }
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The crash saved last time FoldDesk closed unexpectedly, or null. */
    fun pendingCrash(context: Context): String? =
        File(File(context.filesDir, CRASH_DIR), CRASH_FILE).takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }

    fun clearCrash(context: Context) {
        runCatching { File(File(context.filesDir, CRASH_DIR), CRASH_FILE).delete() }
    }

    // ---------------- Screenshot ----------------

    /** Copies exactly what FoldDesk's window shows right now (no permission needed). */
    suspend fun captureScreen(activity: Activity): Bitmap? = suspendCancellableCoroutine { cont ->
        val view = activity.window?.decorView
        if (view == null || view.width <= 0 || view.height <= 0) {
            cont.resume(null); return@suspendCancellableCoroutine
        }
        val bitmap = runCatching { Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888) }.getOrNull()
        if (bitmap == null) {
            cont.resume(null); return@suspendCancellableCoroutine
        }
        runCatching {
            PixelCopy.request(activity.window, bitmap, { result ->
                if (cont.isActive) cont.resume(if (result == PixelCopy.SUCCESS) bitmap else null)
            }, Handler(Looper.getMainLooper()))
        }.onFailure { if (cont.isActive) cont.resume(null) }
    }

    // ---------------- Report text ----------------

    fun deviceInfo(): String = buildString {
        appendLine("App: FoldDesk ${AppVersion.full}")
        appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        append("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    }

    /** FoldDesk's own recent warnings and errors from the system log (an app may read its own log without permission). */
    private fun recentLog(): String = runCatching {
        val pid = android.os.Process.myPid()
        val process = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "400", "--pid=$pid", "*:W"))
        val text = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor()
        text.lines().takeLast(150).joinToString("\n").ifBlank { "(no warnings or errors)" }
    }.getOrElse { "(could not read: ${it.message})" }

    fun buildReport(description: String, screenState: String, includeLog: Boolean = true): String = buildString {
        appendLine("FoldDesk bug report")
        appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        appendLine()
        appendLine("What went wrong:")
        appendLine(description.trim().ifBlank { "(not described — see the screenshot)" })
        appendLine()
        appendLine(deviceInfo())
        appendLine()
        appendLine("Screen and windows when reported:")
        appendLine(screenState.trim())
        appendLine()
        appendLine("Messages FoldDesk showed recently:")
        appendLine(messagesText())
        appendLine()
        appendLine("Errors FoldDesk caught recently:")
        appendLine(errorsText())
        if (includeLog) {
            appendLine()
            appendLine("FoldDesk warnings/errors from the system log:")
            appendLine(recentLog())
        }
    }

    // ---------------- Sharing ----------------

    private fun exportsDir(context: Context): File =
        File(context.cacheDir, "exports").apply { mkdirs() }

    /**
     * Opens Android's Share menu with the report as a text file plus the screenshot (if any).
     * Returns false if no app could receive it.
     */
    /** Most photos a report carries, so a share doesn't fail or take ages on a slow connection. */
    const val MAX_PHOTOS = 5

    /** File name for an attached photo: the report's stamp, its place and an extension from its type. */
    fun photoFileName(stamp: String, index: Int, mimeType: String?): String {
        val ext = when (mimeType?.lowercase()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/heic", "image/heif" -> "heic"
            else -> "jpg"
        }
        return "FoldDesk-bug-$stamp-photo${index + 1}.$ext"
    }

    suspend fun share(context: Context, report: String, screenshot: Bitmap?, photos: List<android.net.Uri> = emptyList()): Boolean {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val authority = "${context.packageName}.fileprovider"
        val uris = withContext(Dispatchers.IO) {
            val dir = exportsDir(context)
            // Old reports are no longer needed once shared.
            dir.listFiles { f -> f.name.startsWith("FoldDesk-bug-") }?.forEach { it.delete() }
            val list = mutableListOf<android.net.Uri>()
            val txt = File(dir, "FoldDesk-bug-$stamp.txt").apply { writeText(report) }
            list += FileProvider.getUriForFile(context, authority, txt)
            if (screenshot != null) {
                val png = File(dir, "FoldDesk-bug-$stamp.png")
                png.outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                list.add(0, FileProvider.getUriForFile(context, authority, png))
            }
            // Photos the person picked are copied in, so the receiving app can read them like the report.
            photos.take(MAX_PHOTOS).forEachIndexed { i, src ->
                runCatching {
                    val out = File(dir, photoFileName(stamp, i, context.contentResolver.getType(src)))
                    context.contentResolver.openInputStream(src)?.use { input -> out.outputStream().use { input.copyTo(it) } }
                        ?: error("unreadable")
                    list += FileProvider.getUriForFile(context, authority, out)
                }
            }
            list
        }
        val subject = "FoldDesk bug report (${AppVersion.full})"
        val base = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        val intent = base.apply {
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TITLE, subject)
            putExtra(Intent.EXTRA_TEXT, "Bug in FoldDesk. Details are in the attached report" +
                if (uris.size > 1) " and pictures." else ".")
            val clip = ClipData.newRawUri(subject, uris[0])
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(
                Intent.createChooser(intent, "Send bug report to…").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
    }

    fun copyToClipboard(context: Context, report: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("FoldDesk bug report", report))
    }
}
