package com.folddesk.os.androidintegration

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.browser.customtabs.CustomTabsIntent

enum class ExternalLaunchMode {
    STANDARD,
    SPLIT_SCREEN_ADJACENT,
    FREEFORM_POPUP_ATTEMPT
}

data class LaunchResult(
    val launched: Boolean,
    val message: String
)

data class PlatformCapabilityItem(
    val capability: String,
    val apiStatus: String,
    val explanation: String
)

class AndroidIntegrationManager(private val context: Context) {

    private val launcherAliasComponent: ComponentName
        get() = ComponentName(context.packageName, "com.folddesk.os.LauncherAlias")

    fun isLauncherModeEnabled(): Boolean {
        val state = runCatching {
            context.packageManager.getComponentEnabledSetting(launcherAliasComponent)
        }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
        return state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }

    fun setLauncherModeEnabled(enabled: Boolean): LaunchResult {
        return try {
            val newState = if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            context.packageManager.setComponentEnabledSetting(
                launcherAliasComponent,
                newState,
                PackageManager.DONT_KILL_APP
            )
            LaunchResult(
                true,
                if (enabled) "Optional Android Home / Launcher mode enabled. Choose FoldDesk OS in Default Home App settings whenever you wish."
                else "Optional Android Home / Launcher mode disabled. Standard Samsung One UI Home remains untouched."
            )
        } catch (e: Exception) {
            LaunchResult(false, "Could not toggle launcher mode: ${e.message}")
        }
    }

    fun openDefaultHomeSettings(): LaunchResult {
        return try {
            val intent = Intent(Settings.ACTION_HOME_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            LaunchResult(true, "Opened Android Default Home App settings.")
        } catch (e: Exception) {
            LaunchResult(false, "Could not open Home settings: ${e.message}")
        }
    }

    fun launchInstalledApp(packageName: String, mode: ExternalLaunchMode): LaunchResult {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return LaunchResult(false, "Application is not directly launchable.")

        return try {
            when (mode) {
                ExternalLaunchMode.STANDARD -> {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                    LaunchResult(true, "Launched $packageName.")
                }
                ExternalLaunchMode.SPLIT_SCREEN_ADJACENT -> {
                    launchIntent.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                            Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                    )
                    context.startActivity(launchIntent)
                    LaunchResult(
                        true,
                        "Requested split-screen adjacent launch. On Samsung One UI, adjacent launch takes effect when already in split-screen or multi-window mode."
                    )
                }
                ExternalLaunchMode.FREEFORM_POPUP_ATTEMPT -> {
                    launchIntent.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                    )
                    context.startActivity(launchIntent, popupOptions().toBundle())
                    LaunchResult(
                        true,
                        "Opening ${appLabel(packageName)} in pop-up view. If it opened full screen, this app or One UI " +
                            "doesn't allow pop-ups from other apps: drag down from its top corner to make it a pop-up."
                    )
                }
            }
        } catch (e: Exception) {
            LaunchResult(false, "Could not launch app: ${e.message ?: "unknown error"}")
        }
    }

    /**
     * Pop-up (freeform) launch bounds: a centred window about 60% x 70% of the screen. The old fixed
     * 840x980 px rectangle was tiny on a Fold's ~2200 px wide inner screen. Launch bounds are a public API;
     * One UI honours them when pop-up view / multi-window is allowed for the target app.
     */
    private fun popupOptions(bounds: Rect? = null): ActivityOptions {
        return ActivityOptions.makeBasic().apply {
            // Public API only. Earlier versions also asked for a hidden "windowing mode" by reflection; Android
            // blocks that for apps, so it never worked and has been removed (see CHANGELOG 1.20.4).
            launchBounds = bounds ?: defaultPopupBounds()
        }
    }

    /**
     * FoldDesk's desktop area on screen (px), measured by the shell: below the status bar and above the
     * taskbar. Pop-ups are placed inside it, so they don't open over the taskbar.
     */
    @Volatile var deskArea: PxBox? = null

    private fun area(): PxBox {
        deskArea?.takeIf { it.width > 0 && it.height > 0 }?.let { return it }
        val dm = context.resources.displayMetrics
        return PopupBounds.fallbackArea(dm.widthPixels, dm.heightPixels, dm.density)
    }

    private fun PxBox.toRect() = Rect(left, top, right, bottom)

    fun defaultPopupBounds(): Rect = PopupBounds.default(area()).toRect()

    fun fillDesktopBounds(): Rect = PopupBounds.fill(area(), (6 * context.resources.displayMetrics.density).toInt()).toRect()

    /** Screen x range (px) of a half-open fold's hinge, set by the shell; null when flat or no fold. */
    @Volatile var hingeScreenX: IntRange? = null

    fun presetBounds(preset: PopupPreset): Rect {
        val d = context.resources.displayMetrics.density
        val gap = (6 * d).toInt()
        val h = hingeScreenX
        return when (preset) {
            PopupPreset.LEFT_HALF -> PopupBounds.half(area(), true, gap, h?.first, h?.last)
            PopupPreset.RIGHT_HALF -> PopupBounds.half(area(), false, gap, h?.first, h?.last)
            PopupPreset.PHONE -> PopupBounds.phone(area(), d)
        }.toRect()
    }

    /** Starts any activity (for example an Android settings screen) as a pop-up window over the desktop. */
    fun startInPopup(intent: Intent): Boolean = runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), popupOptions().toBundle()); true
    }.getOrDefault(false)

    /**
     * Brings an app's existing window to the front (or opens it as a pop-up if it is not running), asking for
     * the given bounds. Android applies bounds reliably only when it creates a new window; One UI may keep an
     * already-open pop-up where the user left it, because apps can't move other apps' windows.
     */
    fun showAppInPopup(packageName: String, bounds: Rect? = null, newWindow: Boolean = false): LaunchResult {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return LaunchResult(false, "Application is not directly launchable.")
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (newWindow) intent.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            context.startActivity(intent, popupOptions(bounds).toBundle())
            LaunchResult(true, "Showing ${appLabel(packageName)}.")
        } catch (e: Exception) {
            LaunchResult(false, "Could not open ${appLabel(packageName)}: ${e.message ?: "unknown error"}")
        }
    }

    /** Screen rectangles for tiling pop-ups: two halves, a 2 x 2 grid, or a cascade, below the top bar and above the taskbar. */
    fun tileBounds(count: Int, mode: String): List<Rect> {
        val dm = context.resources.displayMetrics
        val a = area()
        val top = a.top
        val bottom = a.bottom
        val w = a.width
        val h = bottom - top
        val gap = (6 * dm.density).toInt()
        return when (mode) {
            "side" -> List(count.coerceAtMost(2)) { i ->
                val cw = w / 2
                Rect(a.left + i * cw + gap, top + gap, a.left + (i + 1) * cw - gap, bottom - gap)
            }
            "grid" -> List(count.coerceAtMost(4)) { i ->
                val cw = w / 2
                val ch = h / 2
                val c = i % 2
                val r = i / 2
                Rect(a.left + c * cw + gap, top + r * ch + gap, a.left + (c + 1) * cw - gap, top + (r + 1) * ch - gap)
            }
            else -> List(count.coerceAtMost(6)) { i ->
                val step = (36 * dm.density).toInt()
                val cw = (w * 0.6f).toInt()
                val ch = (h * 0.7f).toInt()
                Rect(a.left + gap + i * step, top + gap + i * step, a.left + gap + i * step + cw, top + gap + i * step + ch)
            }
        }
    }

    fun appLabel(packageName: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    /** Installed apps that can open this MIME type (used by the default-apps chooser). */
    fun appsThatOpen(mimeType: String): List<Pair<String, String>> {
        if (mimeType.isBlank()) return emptyList()
        val pm = context.packageManager
        val probe = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("content://com.folddesk.probe/file"), mimeType)
        }
        return runCatching {
            pm.queryIntentActivities(probe, 0)
                .map { it.activityInfo.packageName }
                .filter { it != context.packageName }
                .distinct()
                .map { it to appLabel(it) }
                .sortedBy { it.second.lowercase() }
        }.getOrDefault(emptyList())
    }

    /** Opens a file in a specific Android app, optionally as a pop-up window. */
    fun openUriInApp(uri: Uri, mimeType: String?, packageName: String, popup: Boolean): LaunchResult {
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType ?: "*/*")
                setPackage(packageName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                if (popup) addFlags(FILE_POPUP_FLAGS)
            }
            if (popup) context.startActivity(intent, popupOptions().toBundle()) else context.startActivity(intent)
            LaunchResult(true, "Opened in ${appLabel(packageName)}.")
        } catch (e: Exception) {
            LaunchResult(false, "${appLabel(packageName)} could not open this file. Change it in Settings > Default apps.")
        }
    }

    /**
     * Opens a file in the phone's own app for its type (Samsung Gallery for photos, the video player for videos…)
     * as a pop-up window over FoldDesk. When no default app is set, a known gallery / player is used for media,
     * otherwise Android's "Open with" list appears.
     */
    fun openWithPhoneApp(uri: Uri, mimeType: String?, popup: Boolean): LaunchResult {
        val mime = mimeType?.takeIf { it.isNotBlank() && it != "application/octet-stream" } ?: "*/*"
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val pm = context.packageManager
        val chosenDefault = runCatching { pm.resolveActivity(view, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
            ?.activityInfo?.packageName
            ?.takeIf { it != "android" && !it.contains("resolver", ignoreCase = true) && it != context.packageName }
        val handles = { pkg: String ->
            runCatching { pm.queryIntentActivities(Intent(view).setPackage(pkg), 0).isNotEmpty() }.getOrDefault(false)
        }
        val preferred = when {
            mime.startsWith("image/") || mime.startsWith("video/") ->
                listOf("com.sec.android.gallery3d", "com.google.android.apps.photos", "com.google.android.apps.photosgo")
            mime.startsWith("audio/") -> listOf("com.sec.android.app.music", "com.google.android.apps.youtube.music")
            else -> emptyList()
        }
        val pkg = chosenDefault ?: preferred.firstOrNull(handles)
            ?: return openUriExternally(uri, mimeType)
        return try {
            val intent = Intent(view).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (popup) {
                intent.addFlags(FILE_POPUP_FLAGS)
                context.startActivity(intent, popupOptions().toBundle())
            } else context.startActivity(intent)
            LaunchResult(true, "Opened in ${appLabel(pkg)}.")
        } catch (e: Exception) {
            LaunchResult(false, "${appLabel(pkg)} couldn't open this file, so FoldDesk's viewer is used.")
        }
    }

    fun openUrlInCustomTab(url: String): LaunchResult {
        return try {
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            customTabsIntent.launchUrl(context, Uri.parse(url))
            LaunchResult(true, "Opened in Chrome Custom Tabs.")
        } catch (_: Exception) {
            openUrlInExternalBrowser(url)
        }
    }

    fun openUrlInExternalBrowser(url: String): LaunchResult {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            LaunchResult(true, "Opened in default external browser.")
        } catch (e: Exception) {
            LaunchResult(false, "No external browser found: ${e.message}")
        }
    }

    fun openUriExternally(uri: Uri, mimeType: String?): LaunchResult {
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType ?: "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open with").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            LaunchResult(true, "Opened with external app chooser.")
        } catch (e: Exception) {
            LaunchResult(false, "Unable to open externally: ${e.message}")
        }
    }

    fun shareText(title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share $title").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    fun isSamsungDexActive(): Boolean {
        val config = context.resources.configuration
        return (config.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_DESK
    }

    fun getPlatformCapabilitiesMatrix(): List<PlatformCapabilityItem> = listOf(
        PlatformCapabilityItem(
            capability = "Internal Multi-Window Workspace",
            apiStatus = "Fully Native (FoldDesk Engine)",
            explanation = "Move, resize, snap, tile, paginate, minimize, and persist all FoldDesk built-in tools and custom web apps independently."
        ),
        PlatformCapabilityItem(
            capability = "Launch Installed Android Apps",
            apiStatus = "Public Android API",
            explanation = "Supported via PackageManager + <queries> launcher intent filter without needing QUERY_ALL_PACKAGES."
        ),
        PlatformCapabilityItem(
            capability = "Optional Android Home / Launcher Mode",
            apiStatus = "Public Android API (No Root)",
            explanation = "Disabled by default via a toggleable <activity-alias>. Enable in Settings to register FoldDesk OS as a selectable Home app."
        ),
        PlatformCapabilityItem(
            capability = "Adjacent Split-Screen Launch",
            apiStatus = "Public Android API (Conditional)",
            explanation = "Uses FLAG_ACTIVITY_LAUNCH_ADJACENT. Takes effect when Samsung One UI has placed FoldDesk in split-screen mode."
        ),
        PlatformCapabilityItem(
            capability = "Pop-up / Freeform Third-Party Windows",
            apiStatus = "Restricted by Samsung One UI",
            explanation = "Public ActivityOptions.setLaunchBounds() is honoured in Samsung DeX or Android Freeform mode, while One UI controls pop-up windowing on phones."
        ),
        PlatformCapabilityItem(
            capability = "Samsung Edge Panel App Pairs & Controlling External Windows",
            apiStatus = "One UI System-Only (Not Permitted)",
            explanation = "Overlay or Accessibility permissions do not allow resizing or managing third-party app windows. Workspace Profiles are FoldDesk's native alternative."
        )
    )
}


/**
 * A file opened in another app as a pop-up gets its own "document" window. Unlike the old MULTIPLE_TASK windows,
 * Android removes a document window from Recent apps when it is closed, and opening the same file again
 * reuses its window instead of stacking another copy.
 */
private const val FILE_POPUP_FLAGS = Intent.FLAG_ACTIVITY_NEW_DOCUMENT
