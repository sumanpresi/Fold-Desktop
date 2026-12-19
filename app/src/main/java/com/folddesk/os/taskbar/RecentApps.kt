package com.folddesk.os.taskbar

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.folddesk.os.files.StorageAnalyzer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Recently used apps on the taskbar, after farmerbb/Taskbar's "recent apps" (Apache-2.0; idea only, own code).
 *
 * Android doesn't tell apps which other apps are open. Taskbar and FoldDesk both use Usage access
 * (UsageStatsManager, which the person turns on in Android's settings) to list the apps used most recently.
 * Off by default; without Usage access nothing is shown and nothing is read.
 */
object RecentApps {
    private const val PREFS = "taskbar_features"
    private const val KEY_COUNT = "recent_apps_count"
    /** How far back "recent" reaches. */
    const val WINDOW_MS = 24L * 60 * 60 * 1000
    val COUNT_CHOICES = listOf(0, 3, 5, 8)

    private val _count = MutableStateFlow<Int?>(null)
    private val _hidden = MutableStateFlow<Set<String>>(emptySet())
    /** Apps the person removed from the recent list (until FoldDesk restarts). */
    val hidden: StateFlow<Set<String>> = _hidden.asStateFlow()

    fun count(context: Context): StateFlow<Int?> {
        if (_count.value == null) {
            _count.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_COUNT, 0)
        }
        return _count.asStateFlow()
    }

    fun setCount(context: Context, n: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_COUNT, n).apply()
        _count.value = n
    }

    fun hide(pkg: String) = _hidden.update { it + pkg }

    fun hasUsageAccess(context: Context) = StorageAnalyzer.hasUsageAccess(context)

    fun openUsageAccessSettings(context: Context): Boolean = listOf(
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")),
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
    ).any { i -> runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }

    /**
     * Pure selection, unit-tested: newest first, one entry per package, only apps used within [windowMs] that
     * [launchable] accepts and that are not in [exclude], at most [max].
     */
    fun pick(lastUsed: List<Pair<String, Long>>, now: Long, windowMs: Long, max: Int, exclude: Set<String>, launchable: (String) -> Boolean): List<String> {
        if (max <= 0) return emptyList()
        val newest = HashMap<String, Long>()
        for ((pkg, t) in lastUsed) {
            if (t <= 0 || t < now - windowMs || pkg in exclude) continue
            if ((newest[pkg] ?: Long.MIN_VALUE) < t) newest[pkg] = t
        }
        return newest.entries.sortedByDescending { it.value }.map { it.key }.filter(launchable).take(max)
    }

    /** Recently used launchable apps (package names), newest first. Empty without Usage access. Call off the main thread. */
    fun query(context: Context, max: Int, exclude: Set<String>): List<String> {
        if (max <= 0 || !hasUsageAccess(context)) return emptyList()
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - WINDOW_MS, now).orEmpty()
            val pm = context.packageManager
            // Home apps (One UI Home, FoldDesk itself as Home) aren't "apps you used".
            val homes = runCatching {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                    .map { it.activityInfo.packageName }.toSet()
            }.getOrDefault(emptySet())
            pick(
                lastUsed = stats.filter { it.totalTimeInForeground > 0 }.map { it.packageName to it.lastTimeUsed },
                now = now, windowMs = WINDOW_MS, max = max,
                exclude = exclude + homes + context.packageName + "com.android.systemui",
                launchable = { pkg -> pm.getLaunchIntentForPackage(pkg) != null }
            )
        }.getOrDefault(emptyList())
    }
}

/** The recent apps to show on the taskbar, refreshed every 30 s while enabled. */
@Composable
fun rememberRecentApps(): List<String> {
    val context = LocalContext.current
    val count by RecentApps.count(context).collectAsState()
    val hidden by RecentApps.hidden.collectAsState()
    var apps by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(count, hidden) {
        val n = count ?: 0
        if (n <= 0) { apps = emptyList(); return@LaunchedEffect }
        while (true) {
            apps = withContext(Dispatchers.IO) { RecentApps.query(context.applicationContext, n, hidden) }
            delay(30_000)
        }
    }
    return apps
}

/** Settings › Taskbar: how many recent apps to show, and the button to Android's Usage access page. */
@Composable
fun RecentAppsSetting() {
    val context = LocalContext.current
    val count by RecentApps.count(context).collectAsState()
    var access by remember { mutableStateOf(RecentApps.hasUsageAccess(context)) }
    // Re-check when the person comes back from Android's settings.
    LaunchedEffect(Unit) { while (true) { delay(2_000); access = RecentApps.hasUsageAccess(context) } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Show recently used apps on the taskbar", style = MaterialTheme.typography.bodyLarge)
        Text(
            when {
                (count ?: 0) == 0 -> "Off. Shows the Android apps you used in the last 24 hours after your pinned apps, " +
                    "so you can switch back to them in one tap (like Taskbar on Bliss OS)."
                access -> "On. Long-press or right-click a recent app to pin it or remove it from the list."
                else -> "Needs Android's \"Usage access\" for FoldDesk, the only way an app can see which apps you used. " +
                    "FoldDesk reads only app names and times, on this phone."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RecentApps.COUNT_CHOICES.forEach { n ->
                FilterChip(
                    selected = (count ?: 0) == n,
                    onClick = { RecentApps.setCount(context, n) },
                    label = { Text(if (n == 0) "Off" else "$n apps") }
                )
            }
        }
        if ((count ?: 0) > 0 && !access) {
            OutlinedButton(onClick = { RecentApps.openUsageAccessSettings(context) }) { Text("Turn on Usage access") }
        }
    }
}
