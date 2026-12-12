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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Eject
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.folddesk.os.ui.theme.Win11DriveIcon

/** One storage device shown in "Devices and drives", with its capacity. */
data class DriveCapacity(
    val label: String,
    val isInternal: Boolean,
    val isSdCard: Boolean,
    val totalBytes: Long,
    val freeBytes: Long,
    /** The drive's volume id (UUID), for removable drives. */
    val volumeId: String? = null,
    /** The folder tree FoldDesk was allowed to open on this drive, if any — tapping opens it straight away. */
    val treeUri: String? = null
) {
    val usedFraction: Float get() = if (totalBytes > 0) ((totalBytes - freeBytes).toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    /** File Explorer shows the bar in red once a drive is about 90% full. */
    val nearlyFull: Boolean get() = usedFraction >= 0.9f
}

object DriveCapacities {
    /** Reads every drive's size. Touches the disk, so call it off the main thread. */
    fun read(context: Context): List<DriveCapacity> {
        val result = mutableListOf<DriveCapacity>()
        statOf(Environment.getDataDirectory())?.let { (total, free) ->
            result += DriveCapacity("Phone storage", isInternal = true, isSdCard = false, totalBytes = total, freeBytes = free)
        }
        runCatching {
            val drives = com.folddesk.os.androidintegration.ExternalDrives(context)
            drives.attachedDrives().forEach { d ->
                val v = d.volume
                val tree = runCatching { drives.grantedTreeFor(d) }.getOrNull()
                val stat = statOfVolume(context, v, d.id, tree)
                result += DriveCapacity(
                    label = d.label,
                    isInternal = false,
                    isSdCard = d.label.contains("SD", ignoreCase = true),
                    totalBytes = stat?.first ?: 0L,
                    freeBytes = stat?.second ?: 0L,
                    volumeId = d.id,
                    treeUri = tree
                )
            }
        }
        return result
    }

    /**
     * Size of a USB drive / SD card. Android often hides the drive's folder from apps (so StatFs on it fails),
     * so this falls back to the drive's real mount points and finally to a file on the drive FoldDesk was
     * allowed to open, whose file system reports the drive's size.
     */
    private fun statOfVolume(context: Context, v: android.os.storage.StorageVolume, id: String, treeUri: String?): Pair<Long, Long>? {
        val dirs = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) v.directory?.let { add(it) }
            add(File("/storage/$id"))
            add(File("/mnt/media_rw/$id"))
        }
        for (d in dirs) statOf(d)?.takeIf { it.first > 0 }?.let { return it }
        return treeUri?.let { statOfTree(context, android.net.Uri.parse(it)) }
    }

    /** Opens one file inside the allowed folder and asks its file system for total / free space. */
    private fun statOfTree(context: Context, tree: android.net.Uri): Pair<Long, Long>? = runCatching {
        val resolver = context.contentResolver
        val authority = tree.authority ?: return null
        val rootId = android.provider.DocumentsContract.getTreeDocumentId(tree)
        // Walk a few folders breadth-first looking for any file.
        val queue = ArrayDeque(listOf(rootId))
        var visited = 0
        while (queue.isNotEmpty() && visited < 25) {
            val parent = queue.removeFirst(); visited++
            val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            resolver.query(children, arrayOf(
                android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE
            ), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0) ?: continue
                    val mime = c.getString(1)
                    if (mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) { queue.addLast(docId); continue }
                    val docUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, docId)
                    val st = runCatching {
                        resolver.openFileDescriptor(docUri, "r")?.use { pfd -> android.system.Os.fstatvfs(pfd.fileDescriptor) }
                    }.getOrNull() ?: continue
                    val total = st.f_blocks * st.f_frsize
                    val free = st.f_bavail * st.f_frsize
                    if (total > 0) return@runCatching total to free
                }
            }
        }
        null
    }.getOrNull()

    private fun statOf(dir: File): Pair<Long, Long>? = runCatching {
        val s = StatFs(dir.path)
        s.totalBytes to s.availableBytes
    }.getOrNull()

    /**
     * Sizes the way Windows File Explorer shows them: binary units, three significant figures
     * ("20.6 GB free of 220 GB", "2.77 TB free of 4.54 TB").
     */
    fun formatGb(bytes: Long): String {
        val gb = bytes / (1024.0 * 1024 * 1024)
        if (gb >= 1000) {
            val tb = gb / 1024
            return if (tb >= 100) "%.0f TB".format(tb) else if (tb >= 10) "%.1f TB".format(tb) else "%.2f TB".format(tb)
        }
        if (gb < 1) return "%.0f MB".format(bytes / (1024.0 * 1024))
        return if (gb >= 100) "%.0f GB".format(gb) else if (gb >= 10) "%.1f GB".format(gb) else "%.2f GB".format(gb)
    }

    fun freeOf(free: Long, total: Long) = "${formatGb(free)} free of ${formatGb(total)}"
}

/**
 * File Explorer-style "Devices and drives": each drive as a Windows tile (drive icon, name with a drive letter,
 * thick capacity bar, "X GB free of Y GB"), red when nearly full. Tapping a drive opens it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DevicesAndDrivesSection(
    onOpenDrive: (DriveCapacity) -> Unit,
    refreshKey: Any? = null,
    tiles: Boolean = true,
    /** Shows an eject button on USB drives / SD cards. */
    onEjectDrive: ((DriveCapacity) -> Unit)? = null
) {
    val context = LocalContext.current
    var drives by remember { mutableStateOf(emptyList<DriveCapacity>()) }
    LaunchedEffect(refreshKey) {
        drives = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DriveCapacities.read(context) }
    }
    if (drives.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Win11SectionHeader("Devices and drives")
        if (tiles) FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            drives.forEachIndexed { i, d -> Win11DriveTile(
                glyph = { Win11DriveIcon(44.dp, system = d.isInternal, removable = !d.isInternal && !d.isSdCard) },
                title = "${d.label} (${driveLetter(i)}:)",
                freeBytes = d.freeBytes, totalBytes = d.totalBytes,
                onClick = { onOpenDrive(d) },
                subtitle = if (!d.isInternal && d.totalBytes <= 0) (if (d.treeUri != null) "Tap to open" else "Tap to allow access") else null,
                onEject = if (!d.isInternal && onEjectDrive != null) ({ onEjectDrive(d) }) else null
            ) }
        } else drives.forEachIndexed { i, d ->
            Win11DetailsRow(
                glyph = { Win11DriveIcon(22.dp, system = d.isInternal, removable = !d.isInternal && !d.isSdCard) },
                name = "${d.label} (${driveLetter(i)}:)",
                type = if (d.isInternal) "Local disk" else if (d.isSdCard) "SD card" else "USB drive",
                total = if (d.totalBytes > 0) DriveCapacities.formatGb(d.totalBytes) else "",
                free = if (d.totalBytes > 0) DriveCapacities.formatGb(d.freeBytes) else "",
                onClick = { onOpenDrive(d) },
                onLongClick = if (!d.isInternal && onEjectDrive != null) ({ onEjectDrive(d) }) else null
            )
        }
    }
}

/** Phone storage is C:, then D:, E: ... like a PC. */
fun driveLetter(index: Int): Char = 'C' + index.coerceIn(0, 23)

@Composable
fun Win11SectionHeader(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 2.dp, top = 4.dp, bottom = 8.dp)) {
        Icon(Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}

/** Windows 11 drive tile: icon on the left, name, a thick capacity bar and "free of" text. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Win11DriveTile(
    glyph: @Composable () -> Unit,
    title: String,
    freeBytes: Long,
    totalBytes: Long,
    onClick: () -> Unit,
    subtitle: String? = null,
    onLongClick: (() -> Unit)? = null,
    width: Dp = 270.dp,
    /** When set, an eject button is shown at the right of the tile (removable drives). */
    onEject: (() -> Unit)? = null
) {
    val used = if (totalBytes > 0) ((totalBytes - freeBytes).toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .width(width)
            .clip(RoundedCornerShape(6.dp))
            .semantics { contentDescription = "Drive $title" }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { glyph() }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            if (totalBytes > 0) {
                Box(
                    Modifier.fillMaxWidth().height(12.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f))
                ) {
                    Box(
                        Modifier.fillMaxHeight().fillMaxWidth(used)
                            .background(if (used >= 0.9f) Color(0xFFDA2626) else Color(0xFF26A0DA))
                    )
                }
                Spacer(Modifier.height(3.dp))
            }
            Text(
                subtitle ?: if (totalBytes > 0) DriveCapacities.freeOf(freeBytes, totalBytes) else "Tap to open",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (onEject != null) {
            Spacer(Modifier.width(4.dp))
            androidx.compose.material3.IconButton(
                onClick = onEject,
                modifier = Modifier.size(48.dp).semantics { contentDescription = "Prepare to remove $title" }
            ) {
                Icon(Icons.Default.Eject, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** One line in the "Details" view of This PC: Name, Type, Total size, Free space (like Windows). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Win11DetailsRow(
    glyph: @Composable () -> Unit, name: String, type: String, total: String, free: String,
    onClick: () -> Unit, onLongClick: (() -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
            .semantics { contentDescription = name }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 8.dp, vertical = 7.dp)
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { glyph() }
        Spacer(Modifier.width(10.dp))
        Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(type, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.width(110.dp))
        Text(total, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
        Text(free, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
    }
}
