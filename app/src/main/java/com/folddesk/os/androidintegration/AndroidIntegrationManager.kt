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
                    val options = ActivityOptions.makeBasic()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        options.launchBounds = Rect(120, 120, 960, 1100)
                    }
                    context.startActivity(launchIntent, options.toBundle())
                    LaunchResult(
                        true,
                        "Requested freeform bounds via public ActivityOptions. Samsung One UI enforces pop-up permissions unless DeX or Freeform windowing is active."
                    )
                }
            }
        } catch (e: Exception) {
            LaunchResult(false, "Could not launch app: ${e.message ?: "unknown error"}")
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
