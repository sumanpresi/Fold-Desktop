package com.folddesk.os.system

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One notification from the phone, shown in FoldDesk's notification panel. Kept in memory only, never saved. */
data class PhoneNotification(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    val clearable: Boolean,
    val contentIntent: PendingIntent?
)

/**
 * Reads the phone's notifications after the user allows "Notification access" for FoldDesk.
 * Nothing leaves the device and nothing is written to disk.
 */
class PhoneNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        instance = this
        refresh()
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        _items.value = emptyList()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        val list = runCatching { activeNotifications?.toList() }.getOrNull().orEmpty()
        _items.value = list.mapNotNull { toItem(it) }.sortedByDescending { it.postedAt }.take(60)
    }

    private fun toItem(sbn: StatusBarNotification): PhoneNotification? {
        val n = sbn.notification ?: return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null // the group header repeats its children
        if (sbn.packageName == packageName) return null
        val extras = n.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return null
        val label = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
        return PhoneNotification(sbn.key, sbn.packageName, label, title, text, sbn.postTime, sbn.isClearable, n.contentIntent)
    }

    companion object {
        private val _items = MutableStateFlow<List<PhoneNotification>>(emptyList())
        val items: StateFlow<List<PhoneNotification>> = _items.asStateFlow()
        @Volatile private var instance: PhoneNotificationListener? = null

        /**
         * Whether this build declares the listener service. The standard build doesn't: Google Play Protect blocks
         * sideloaded apps that can read notifications (seen on Suman's phone with v1.14.0).
         */
        fun isAvailable(context: Context): Boolean = runCatching {
            context.packageManager.getServiceInfo(ComponentName(context, PhoneNotificationListener::class.java), 0); true
        }.getOrDefault(false)

        fun hasAccess(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        /** Opens Android's "Notification access" screen (straight to FoldDesk on Android 11+). */
        fun openAccessSettings(context: Context): Boolean {
            val component = ComponentName(context, PhoneNotificationListener::class.java)
            val intents = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) add(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
                )
                add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            return intents.any { i ->
                runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
            }
        }

        /** App info screen, where Android 13+ hides "Allow restricted settings" for apps installed from a file. */
        fun openAppInfo(context: Context): Boolean = runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ); true
        }.getOrDefault(false)

        fun open(context: Context, item: PhoneNotification): Boolean {
            val ok = item.contentIntent?.let { pi ->
                runCatching {
                    if (Build.VERSION.SDK_INT >= 34) {
                        val opts = android.app.ActivityOptions.makeBasic()
                            .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                        pi.send(context, 0, null, null, null, null, opts.toBundle())
                    } else pi.send()
                    true
                }.getOrDefault(false)
            } ?: false
            if (!ok) {
                val launch = context.packageManager.getLaunchIntentForPackage(item.packageName) ?: return false
                return runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
            }
            return true
        }

        fun dismiss(key: String) { runCatching { instance?.cancelNotification(key) } }
        fun dismissAll() { runCatching { instance?.cancelAllNotifications() } }
    }
}
