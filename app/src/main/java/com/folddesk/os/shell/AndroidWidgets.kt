package com.folddesk.os.shell

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Real Android home-screen widgets (clock, Google search, calendar, notes, music…) on FoldDesk's Widgets board,
 * like the Dashboard of farmerbb/Taskbar (Apache-2.0; idea only, own code). Uses Android's public AppWidgetHost:
 * Android itself asks the person once whether FoldDesk may show widgets (no manifest permission is needed).
 */
object AndroidWidgets {
    private const val HOST_ID = 0xF01D
    private const val PREFS = "android_widgets"
    private const val KEY_IDS = "ids"

    @Volatile private var host: AppWidgetHost? = null

    fun host(context: Context): AppWidgetHost =
        host ?: synchronized(this) { host ?: AppWidgetHost(context.applicationContext, HOST_ID).also { host = it } }

    /** Widget ids on the board, in order (pure parsing is unit-tested). */
    fun parseIds(csv: String?): List<Int> = csv.orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }.distinct()

    fun ids(context: Context): List<Int> =
        parseIds(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_IDS, ""))

    private fun save(context: Context, ids: List<Int>) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_IDS, ids.joinToString(",")).apply()

    fun add(context: Context, id: Int) = save(context, ids(context) - id + id)

    fun remove(context: Context, id: Int) {
        save(context, ids(context) - id)
        runCatching { host(context).deleteAppWidgetId(id) }
    }

    fun providers(context: Context): List<AppWidgetProviderInfo> = runCatching {
        val pm = context.packageManager
        AppWidgetManager.getInstance(context).installedProviders
            .sortedWith(compareBy({ appLabel(context, it.provider.packageName).lowercase() }, { it.loadLabel(pm).orEmpty().lowercase() }))
    }.getOrDefault(emptyList())

    fun appLabel(context: Context, pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    /** Height for a widget on the board: its own minimum, kept between 72 and 320 dp. */
    fun heightDp(info: AppWidgetProviderInfo?, density: Float): Int {
        val px = info?.minHeight ?: 0
        return if (px <= 0) 120 else (px / density.coerceAtLeast(0.5f)).toInt().coerceIn(72, 320)
    }

    /** True when the widget must be set up in its own screen before it can show anything. */
    fun needsConfigure(info: AppWidgetProviderInfo): Boolean {
        if (info.configure == null) return false
        if (Build.VERSION.SDK_INT >= 31 &&
            (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0) return false
        return true
    }
}

/** "Android widgets" card for the Widgets board: the person's widgets, plus Add / Remove. */
@Composable
fun AndroidWidgetsSection() {
    val context = LocalContext.current
    val manager = remember { AppWidgetManager.getInstance(context) }
    var ids by remember { mutableStateOf(AndroidWidgets.ids(context)) }
    var picking by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<Int, AppWidgetProviderInfo>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    // Widgets update only while the host listens: while the board is open.
    DisposableEffect(Unit) {
        val host = AndroidWidgets.host(context)
        runCatching { host.startListening() }
        onDispose { runCatching { host.stopListening() } }
    }

    fun finish(id: Int, ok: Boolean) {
        if (ok) { AndroidWidgets.add(context, id); ids = AndroidWidgets.ids(context); message = null }
        else { runCatching { AndroidWidgets.host(context).deleteAppWidgetId(id) }; message = "Widget not added." }
        pending = null
    }

    val configureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        pending?.let { (id, _) -> finish(id, r.resultCode == Activity.RESULT_OK) }
    }

    fun configureOrFinish(id: Int, info: AppWidgetProviderInfo) {
        if (!AndroidWidgets.needsConfigure(info)) { finish(id, true); return }
        pending = id to info
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .setComponent(info.configure)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        // Some widgets' set-up screens can only be opened by the phone's own Home app; add them with defaults then.
        if (runCatching { configureLauncher.launch(intent) }.isFailure) finish(id, true)
    }

    val bindLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val p = pending ?: return@rememberLauncherForActivityResult
        if (r.resultCode == Activity.RESULT_OK) configureOrFinish(p.first, p.second)
        else { finish(p.first, false); message = "Android didn't allow FoldDesk to show that widget." }
    }

    fun addWidget(info: AppWidgetProviderInfo) {
        val host = AndroidWidgets.host(context)
        val id = runCatching { host.allocateAppWidgetId() }.getOrElse { message = "Android refused: ${it.message}"; return }
        val bound = runCatching { manager.bindAppWidgetIdIfAllowed(id, info.provider) }.getOrDefault(false)
        if (bound) { configureOrFinish(id, info); return }
        // First time: Android asks the person "Allow FoldDesk to create widgets and access their data?".
        pending = id to info
        val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
        if (runCatching { bindLauncher.launch(ask) }.isFailure) {
            finish(id, false); message = "This phone doesn't let apps other than Home show widgets."
        }
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Android widgets", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = { picking = true }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Add widget")
            }
        }
        if (ids.isEmpty()) {
            Text(
                "Add your phone's own widgets here: clock, calendar, Google search, notes, music and more.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        val density = context.resources.displayMetrics.density
        ids.forEach { id ->
            val info = runCatching { manager.getAppWidgetInfo(id) }.getOrNull()
            if (info == null) {
                // App uninstalled or widget gone: offer to remove the empty slot.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("A widget that is no longer available", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { AndroidWidgets.remove(context, id); ids = AndroidWidgets.ids(context) }) { Text("Remove") }
                }
            } else {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            info.loadLabel(context.packageManager).orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { AndroidWidgets.remove(context, id); ids = AndroidWidgets.ids(context) },
                            modifier = Modifier.size(24.dp).semantics { contentDescription = "Remove widget" }
                        ) { Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(14.dp)) }
                    }
                    androidx.compose.runtime.key(id) {
                        AndroidView(
                            factory = { ctx -> AndroidWidgets.host(ctx).createView(ctx, id, info) },
                            modifier = Modifier.fillMaxWidth().height(AndroidWidgets.heightDp(info, density).dp)
                        )
                    }
                }
            }
        }
    }

    if (picking) {
        val providers = remember { AndroidWidgets.providers(context) }
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Add a widget") },
            text = {
                if (providers.isEmpty()) Text("No widgets found on this phone.")
                else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(providers, key = { it.provider.flattenToString() }) { info ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .clickable { picking = false; addWidget(info) }
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Text(info.loadLabel(context.packageManager).orEmpty(), style = MaterialTheme.typography.bodyMedium)
                            Text(AndroidWidgets.appLabel(context, info.provider.packageName),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = { OutlinedButton(onClick = { picking = false }) { Text("Close") } }
        )
    }
}
