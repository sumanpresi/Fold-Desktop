package com.folddesk.os.files

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File

/** One storage device shown in "Devices and drives", with its capacity. */
data class DriveCapacity(
    val label: String,
    val isInternal: Boolean,
    val isSdCard: Boolean,
    val totalBytes: Long,
    val freeBytes: Long
) {
    val usedFraction: Float get() = if (totalBytes > 0) ((totalBytes - freeBytes).toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    /** File Explorer shows the bar in red once a drive is about 90% full. */
    val nearlyFull: Boolean get() = usedFraction >= 0.9f
}

object DriveCapacities {
    fun read(context: Context): List<DriveCapacity> {
        val result = mutableListOf<DriveCapacity>()
        statOf(Environment.getDataDirectory())?.let { (total, free) ->
            result += DriveCapacity("Phone storage", isInternal = true, isSdCard = false, totalBytes = total, freeBytes = free)
        }
        runCatching {
            val sm = context.getSystemService(StorageManager::class.java)
            sm.storageVolumes
                .filter { it.isRemovable && !it.isPrimary }
                .filter { it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY }
                .forEach { v ->
                    val dir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) v.directory else null
                    val stat = dir?.let { statOf(it) }
                    val label = v.getDescription(context).ifBlank { "USB drive" }
                    result += DriveCapacity(
                        label = label,
                        isInternal = false,
                        isSdCard = label.contains("SD", ignoreCase = true),
                        totalBytes = stat?.first ?: 0L,
                        freeBytes = stat?.second ?: 0L
                    )
                }
        }
        return result
    }

    private fun statOf(dir: File): Pair<Long, Long>? = runCatching {
        val s = StatFs(dir.path)
        s.totalBytes to s.availableBytes
    }.getOrNull()

    fun formatGb(bytes: Long): String {
        val gb = bytes / 1_000_000_000.0
        return if (gb >= 100) "%.0f GB".format(gb) else "%.1f GB".format(gb)
    }
}

/**
 * File Explorer-style "Devices and drives" strip: each drive with a capacity bar
 * ("X GB free of Y GB"), red when nearly full. Tapping a drive opens it in the left pane.
 */
@Composable
fun DevicesAndDrivesSection(onOpenDrive: (DriveCapacity) -> Unit, refreshKey: Any? = null) {
    val context = LocalContext.current
    var drives by remember { mutableStateOf(emptyList<DriveCapacity>()) }
    LaunchedEffect(refreshKey) { drives = DriveCapacities.read(context) }
    if (drives.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Text(
            "Devices and drives",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 2.dp, bottom = 4.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            drives.forEach { d -> DriveCard(d, onClick = { onOpenDrive(d) }) }
        }
    }
}

@Composable
private fun DriveCard(drive: DriveCapacity, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.width(230.dp).clickable(onClick = onClick)
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = when {
                    drive.isInternal -> Icons.Default.PhoneAndroid
                    drive.isSdCard -> Icons.Default.SdStorage
                    else -> Icons.Default.Usb
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(drive.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                if (drive.totalBytes > 0) {
                    LinearProgressIndicator(
                        progress = { drive.usedFraction },
                        color = if (drive.nearlyFull) Color(0xFFD13438) else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                        strokeCap = StrokeCap.Butt,
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "${DriveCapacities.formatGb(drive.freeBytes)} free of ${DriveCapacities.formatGb(drive.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text("Tap to open", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
