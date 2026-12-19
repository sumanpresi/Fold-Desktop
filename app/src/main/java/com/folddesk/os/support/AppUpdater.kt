package com.folddesk.os.support

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.folddesk.os.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One published FoldDesk release on GitHub. */
data class ReleaseInfo(
    val tag: String,
    val version: String,
    val build: Int,
    val apkUrl: String,
    val apkSize: Long,
    val notes: String,
    val pageUrl: String,
    /** URL of the "<apk>.sha256" file published next to the APK (v1.20.1+), if any. */
    val sha256Url: String? = null
) {
    val label: String get() = "$version (build $build)"
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val latest: ReleaseInfo?) : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(val release: ReleaseInfo, val progress: Float) : UpdateState
    data class ReadyToInstall(val release: ReleaseInfo, val file: File) : UpdateState
    data class Error(val message: String, val release: ReleaseInfo? = null) : UpdateState
    /**
     * The release is genuine (its SHA-256 matched) but signed with a different key than this install,
     * so Android can't update in place. [file] is the verified APK, kept so it can be saved to Downloads.
     */
    data class KeyChanged(val release: ReleaseInfo, val file: java.io.File) : UpdateState
}

/**
 * Update: checks the latest GitHub release of FoldDesk, downloads its APK and opens Android's installer.
 * Android always asks the user to confirm an install; no app can skip that.
 */
object AppUpdater {
    const val REPO = "sumanpresi/Fold-Desktop"
    private const val LATEST_API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val PREFS = "folddesk_updater"
    private const val KEY_LAST_CHECK = "last_check_ms"
    private const val KEY_LAST_RELEASE_JSON = "last_release_json"
    private const val AUTO_CHECK_EVERY_MS = 3L * 60 * 60 * 1000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = _state.asStateFlow()

    /** The desktop banner was closed with "Later" for this build number. */
    val dismissedBuild = MutableStateFlow(-1)

    /** CI sets versionCode = run number + 100, and tags each release "v<version>-build<run number>". */
    fun installedBuild(): Int = BuildConfig.VERSION_CODE - 100

    // ---------- Pure helpers (unit-tested) ----------

    fun buildFromTag(tag: String): Int? = Regex("""build(\d+)""").find(tag)?.groupValues?.get(1)?.toIntOrNull()

    fun versionFromTag(tag: String): String = tag.removePrefix("v").substringBefore("-build")

    fun isNewer(release: ReleaseInfo, installedBuild: Int): Boolean = release.build > installedBuild

    /** Reads GitHub's "latest release" JSON. Null if it has no build number or no APK attached. */
    fun parseRelease(json: String): ReleaseInfo? = runCatching {
        val obj = Json.parseToJsonElement(json).jsonObject
        val tag = obj.str("tag_name") ?: return null
        val build = buildFromTag(tag) ?: return null
        val apk = obj["assets"]?.jsonArray
            ?.map { it.jsonObject }
            ?.firstOrNull { (it.str("name") ?: "").endsWith(".apk", ignoreCase = true) }
            ?: return null
        ReleaseInfo(
            tag = tag,
            version = versionFromTag(tag),
            build = build,
            apkUrl = apk.str("browser_download_url") ?: return null,
            apkSize = apk["size"]?.jsonPrimitive?.longOrNull ?: -1L,
            notes = obj.str("body").orEmpty().trim(),
            pageUrl = obj.str("html_url") ?: "https://github.com/$REPO/releases",
            sha256Url = obj["assets"]?.jsonArray?.map { it.jsonObject }
                ?.firstOrNull { (it.str("name") ?: "").endsWith(".apk.sha256", ignoreCase = true) }
                ?.str("browser_download_url")
        )
    }.getOrNull()

    private fun JsonObject.str(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()

    // ---------- Checking ----------

    /** True if the last automatic check is old enough (or the clock went backwards) to ask GitHub again. */
    fun shouldAutoCheck(lastCheckMillis: Long, now: Long): Boolean =
        lastCheckMillis <= 0L || now < lastCheckMillis || now - lastCheckMillis >= AUTO_CHECK_EVERY_MS

    /**
     * At start: asks GitHub at most every few hours. In between, the last answer is reused, so an update found
     * earlier still shows its banner after FoldDesk restarts. Never shows errors.
     */
    fun autoCheck(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (shouldAutoCheck(prefs.getLong(KEY_LAST_CHECK, 0L), System.currentTimeMillis())) {
            check(context, quiet = true)
            return
        }
        if (_state.value !is UpdateState.Idle) return
        val cached = prefs.getString(KEY_LAST_RELEASE_JSON, null)?.let { parseRelease(it) } ?: return
        if (isNewer(cached, installedBuild())) _state.value = UpdateState.Available(cached)
    }

    fun check(context: Context, quiet: Boolean = false) {
        val current = _state.value
        if (current is UpdateState.Checking || current is UpdateState.Downloading) return
        _state.value = UpdateState.Checking
        job = scope.launch {
            val result = runCatching { fetchLatest() }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_LAST_CHECK, System.currentTimeMillis())
                .apply { result.getOrNull()?.let { putString(KEY_LAST_RELEASE_JSON, it.second) } }
                .apply()
            val outcome = result.map { it.first }
            _state.value = outcome.fold(
                onSuccess = { release ->
                    when {
                        release == null -> if (quiet) UpdateState.Idle else UpdateState.Error("No FoldDesk release with an APK was found on GitHub.")
                        isNewer(release, installedBuild()) -> UpdateState.Available(release)
                        else -> UpdateState.UpToDate(release)
                    }
                },
                onFailure = { if (quiet) UpdateState.Idle else UpdateState.Error("Couldn't check for updates: ${friendly(it)}") }
            )
        }
    }

    /** The latest release and GitHub's raw answer (cached for [autoCheck]). */
    private fun fetchLatest(): Pair<ReleaseInfo?, String> {
        val conn = (URL(LATEST_API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "FoldDesk-Updater")
        }
        try {
            val code = conn.responseCode
            if (code == 404) return null to ""
            if (code !in 200..299) error("GitHub answered $code")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            return parseRelease(body) to body
        } finally {
            conn.disconnect()
        }
    }

    // ---------- Download & install ----------

    private fun updateFile(context: Context): File =
        File(File(context.cacheDir, "updates").apply { mkdirs() }, "FoldDeskOS-update.apk")

    /** Downloads the release APK (if not already downloaded) and opens the installer. */
    fun downloadAndInstall(context: Context, release: ReleaseInfo) {
        val current = _state.value
        if (current is UpdateState.Downloading) return
        if (current is UpdateState.KeyChanged && current.release.build == release.build && current.file.exists()) return
        if (current is UpdateState.ReadyToInstall && current.release.build == release.build && current.file.exists()) {
            install(context, current.release, current.file); return
        }
        val appContext = context.applicationContext
        _state.value = UpdateState.Downloading(release, 0f)
        job = scope.launch {
            val file = updateFile(appContext)
            val result = runCatching {
                download(release, file)
                checkSha256(release, file)
                verify(appContext, file, release)
            }
            result.onSuccess {
                _state.value = UpdateState.ReadyToInstall(release, file)
                withContext(Dispatchers.Main) { install(appContext, release, file) }
            }.onFailure {
                if (it is KeyChangedException && file.exists()) {
                    _state.value = UpdateState.KeyChanged(release, file)
                } else {
                    file.delete()
                    _state.value = UpdateState.Error("Download failed: ${friendly(it)}", release)
                }
            }
        }
    }

    private fun download(release: ReleaseInfo, file: File) {
        val tmp = File(file.parentFile, file.name + ".part")
        val conn = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "FoldDesk-Updater")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("GitHub answered $code")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
            var done = 0L
            var lastShown = 0f
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val p = (done.toFloat() / total).coerceIn(0f, 1f)
                            if (p - lastShown >= 0.01f) {
                                lastShown = p
                                _state.value = UpdateState.Downloading(release, p)
                            }
                        }
                    }
                }
            }
            if (release.apkSize > 0 && done != release.apkSize) error("the file was incomplete ($done of ${release.apkSize} bytes)")
            file.delete()
            if (!tmp.renameTo(file)) error("couldn't save the file")
        } finally {
            conn.disconnect()
            tmp.delete()
        }
    }

    /** First 64 hex characters of a "<sha256>  <file name>" line, or null. */
    fun parseSha256(text: String): String? =
        Regex("""\b([0-9a-fA-F]{64})\b""").find(text)?.groupValues?.get(1)?.lowercase()

    fun sha256Of(file: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Every release since v1.20.1 publishes a SHA-256 file; the download must match it exactly, and one without it is refused. */
    private fun checkSha256(release: ReleaseInfo, file: File) {
        val url = release.sha256Url ?: error("the release has no SHA-256 file, so the download can't be checked and wasn't installed")
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 20_000
            setRequestProperty("User-Agent", "FoldDesk-Updater")
        }
        val expected = try {
            if (conn.responseCode !in 200..299) error("couldn't read the release's SHA-256 file")
            parseSha256(conn.inputStream.bufferedReader().use { it.readText() }) ?: error("the release's SHA-256 file is empty")
        } finally { conn.disconnect() }
        if (sha256Of(file) != expected) error("the downloaded APK doesn't match the release's SHA-256, so it wasn't installed")
    }

    /** True only when both sets of signing certificates are known and identical. */
    fun sameSigners(newSigs: Set<String>?, oldSigs: Set<String>?): Boolean =
        !newSigs.isNullOrEmpty() && !oldSigs.isNullOrEmpty() && newSigs == oldSigs

    /** Refuses an APK that isn't FoldDesk, isn't newer, or is signed with a different key (Android would reject it). */
    private fun verify(context: Context, file: File, release: ReleaseInfo) {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive = pm.getPackageArchiveInfo(file.path, flags) ?: error("the downloaded file isn't a valid app")
        if (archive.packageName != context.packageName) error("the downloaded file isn't FoldDesk")
        @Suppress("DEPRECATION")
        val archiveCode = archive.longVersionCode
        if (archiveCode <= BuildConfig.VERSION_CODE) error("build ${release.build} isn't newer than the installed one")
        val installed = pm.getPackageInfo(context.packageName, flags)
        val newSigs = archive.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        val oldSigs = installed.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        if (newSigs.isNullOrEmpty()) error("the downloaded app isn't signed, so it wasn't installed")
        if (oldSigs.isNullOrEmpty()) error("couldn't read this install's signature, so the update can't be checked")
        if (!sameSigners(newSigs, oldSigs)) throw KeyChangedException()
    }

    /** True if FoldDesk may open the installer; otherwise opens the "Install unknown apps" switch for FoldDesk. */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun install(context: Context, release: ReleaseInfo, file: File) {
        if (!file.exists()) {
            _state.value = UpdateState.Available(release); return
        }
        if (!canInstall(context)) {
            _state.value = UpdateState.ReadyToInstall(release, file)
            openInstallPermissionSettings(context)
            android.widget.Toast.makeText(
                context,
                "Turn on \"Allow from this source\" for FoldDesk, then come back and tap Install.",
                android.widget.Toast.LENGTH_LONG
            ).show()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { _state.value = UpdateState.Error("Couldn't open the installer: ${friendly(it)}", release) }
    }

    /**
     * Copies the verified APK into the phone's Download folder (no permission needed on Android 10+),
     * so it survives uninstalling FoldDesk. Returns the file name, or throws.
     */
    fun saveApkToDownloads(context: Context, release: ReleaseInfo, file: File): String {
        val name = "FoldDeskOS-${release.version}-build${release.build}.apk"
        val resolver = context.contentResolver
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
            put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
            put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("couldn't create the file in Downloads")
        try {
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: error("couldn't write to Downloads")
            values.clear()
            values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        return name
    }

    /** The release is signed with another key (FoldDesk moved to a private key in v1.20.1). */
    class KeyChangedException : IllegalStateException(
        "this version is signed with FoldDesk's new private key, so Android can't install it over this one. " +
            "Save a backup (Settings → Backup & restore), uninstall FoldDesk once, then install the new APK from GitHub and restore."
    )

    private fun friendly(t: Throwable): String = when (t) {
        is java.net.UnknownHostException -> "no internet connection"
        is java.net.SocketTimeoutException -> "the connection timed out"
        else -> t.message ?: t.javaClass.simpleName
    }
}
