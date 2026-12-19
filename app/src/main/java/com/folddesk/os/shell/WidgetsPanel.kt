package com.folddesk.os.shell

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folddesk.os.files.DriveCapacities
import com.folddesk.os.weather.WeatherInfo
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Windows 11 Widgets board, opened from the weather on the taskbar: weather, this phone's battery / memory /
 * storage, a month calendar, and the person's own Android widgets.
 */
@Composable
fun WidgetsPanel(
    weather: WeatherInfo?,
    batteryPct: Int,
    isCharging: Boolean,
    onChangeCity: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 16.dp,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = modifier
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Widgets", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp).semantics { contentDescription = "Close widgets" }) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(10.dp))

            // Weather card
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF2F80ED), Color(0xFF1B4FBF))))
                    .clickable(onClick = onChangeCity)
                    .padding(14.dp)
            ) {
                Text(weather?.city ?: "Weather", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(weather?.let { "${it.temperatureC}°C" } ?: "--", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
                    Text(weatherEmoji(weather?.code ?: -1), fontSize = 36.sp)
                }
                Text(weather?.description ?: "Tap to choose your city", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall)
                Text("Change city", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(10.dp))

            // Device card (battery, memory, storage)
            var ram by remember { mutableStateOf<Pair<Long, Long>?>(null) }
            var store by remember { mutableStateOf<Pair<Long, Long>?>(null) }
            LaunchedEffect(Unit) {
                ram = runCatching {
                    val mi = ActivityManager.MemoryInfo()
                    (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
                    (mi.totalMem - mi.availMem) to mi.totalMem
                }.getOrNull()
                store = DriveCapacities.read(context).firstOrNull { it.isInternal }?.let { (it.totalBytes - it.freeBytes) to it.totalBytes }
            }
            WidgetCard("This phone") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Battery", "$batteryPct%" + if (isCharging) " ⚡" else "", Modifier.weight(1f))
                    StatTile("Memory", ram?.let { "${DriveCapacities.formatGb(it.first)}" } ?: "–", Modifier.weight(1f),
                        sub = ram?.let { "of ${DriveCapacities.formatGb(it.second)}" })
                    StatTile("Storage", store?.let { DriveCapacities.formatGb(it.second - it.first) } ?: "–", Modifier.weight(1f), sub = "free")
                }
            }
            Spacer(Modifier.height(10.dp))

            // Calendar card
            WidgetCard(LocalDate.now().let { "${it.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}, ${it.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${it.dayOfMonth}" }) {
                MonthGrid(LocalDate.now())
            }
            Spacer(Modifier.height(10.dp))

            // The phone's own Android widgets (like the Dashboard in farmerbb/Taskbar).
            AndroidWidgetsSection()
        }
    }
}

@Composable
private fun WidgetCard(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .padding(12.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier, sub: String? = null) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)).padding(vertical = 8.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Month view, week starting on Sunday like the Windows clock flyout; today is a filled circle. */
@Composable
internal fun MonthGrid(today: LocalDate) {
    val first = today.withDayOfMonth(1)
    val lead = first.dayOfWeek.value % 7 // Sunday = 0
    val days = today.lengthOfMonth()
    Row(Modifier.fillMaxWidth()) {
        listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa").forEach {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        }
    }
    val cells = List(lead) { 0 } + (1..days).toList()
    cells.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            week.forEach { d ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (d > 0) {
                        val isToday = d == today.dayOfMonth
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(28.dp).clip(CircleShape)
                                .background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent)
                        ) {
                            Text("$d", style = MaterialTheme.typography.labelMedium,
                                color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private fun weatherEmoji(code: Int): String = when (code) {
    0, 1 -> "☀️"
    2 -> "⛅"
    3, 45, 48 -> "☁️"
    in 51..67, in 80..82 -> "🌧️"
    in 71..77, 85, 86 -> "❄️"
    95, 96, 99 -> "⛈️"
    else -> "🌤️"
}

