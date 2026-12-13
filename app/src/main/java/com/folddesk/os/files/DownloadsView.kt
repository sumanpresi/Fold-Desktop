package com.folddesk.os.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A photo, video or song that sits in the phone's Download folder. */
data class DownloadMedia(val uri: Uri, val name: String, val mimeType: String, val sizeBytes: Long, val modifiedMillis: Long, val folder: String)

/** A folder inside Download that the person allowed FoldDesk to open. */
data class DownloadSubfolder(val label: String, val treeUri: String)

/**
 * Pure helpers for the Downloads page. Android 11+ doesn't let any app open the Download folder itself, so FoldDesk
 * shows what Android does allow: folders inside Download the person picked, photos/videos/music in Download (with the
 * media permission), and Android's own picker and Downloads screen for everything else.
 */
object DownloadsPolicy {
    const val PLACE = "folddesk:downloads"
    const val DOWNLOAD_DOC_ID = "primary:Download"
    const val RELATIVE_PATH_PATTERN = "Download/%"

    /** The document ID of a tree URI, e.g. "primary:Download/Work"; null when it isn't a tree URI. */
    fun treeDocId(treeUri: String): String? {
        val raw = treeUri.substringAfter("/tree/", "").substringBefore('/')
        if (raw.isEmpty()) return null
        return runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrNull()
    }

    /** Granted folders that are inside the phone's Download folder, sorted by name. */
    fun subfoldersOf(grantedTrees: List<String>): List<DownloadSubfolder> = grantedTrees.mapNotNull { uri ->
        if (!uri.contains(ExplorerPolicy.EXTERNAL_STORAGE_AUTHORITY)) return@mapNotNull null
        val id = treeDocId(uri) ?: return@mapNotNull null
        if (!id.startsWith("$DOWNLOAD_DOC_ID/")) return@mapNotNull null
        DownloadSubfolder(id.removePrefix("$DOWNLOAD_DOC_ID/").trimEnd('/'), uri)
    }.distinctBy { it.treeUri }.sortedBy { it.label.lowercase() }

    /** "Download/Telegram/" → "Telegram"; "Download/" → "Download". */
    fun folderLabel(relativePath: String?): String {
        val p = relativePath.orEmpty().trimEnd('/')
        return if (p.isEmpty() || p.equals("Download", ignoreCase = true)) "Download" else p.substringAfter('/')
    }
}

object DownloadsMediaStore {
    /** Photos, videos and music in Download and its subfolders, newest first. Needs the media permission. */
    suspend fun list(context: Context, limit: Int = 500): List<DownloadMedia> = withContext(Dispatchers.IO) {
        val out = mutableListOf<DownloadMedia>()
        runCatching {
            val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
            val cols = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.Files.FileColumns.MEDIA_TYPE
            )
            val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?,?,?)"
            val args = arrayOf(
                DownloadsPolicy.RELATIVE_PATH_PATTERN,
                MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
                MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO.toString()
            )
            context.contentResolver.query(collection, cols, selection, args, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getLong(0)
                    val base = when (c.getInt(6)) {
                        MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                        else -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                    }
                    out += DownloadMedia(
                        uri = android.content.ContentUris.withAppendedId(base, id),
                        name = c.getString(1) ?: "File",
                        mimeType = c.getString(2) ?: "application/octet-stream",
                        sizeBytes = c.getLong(3),
                        modifiedMillis = c.getLong(4) * 1000,
                        folder = DownloadsPolicy.folderLabel(c.getString(5))
                    )
                }
            }
        }
        out
    }
}

/** Opens Android's file picker at the Download folder; the picked files are returned. */
private class OpenDownloadsFiles : ActivityResultContracts.OpenMultipleDocuments() {
    override fun createIntent(context: Context, input: Array<String>): Intent = super.createIntent(context, input).apply {
        putExtra(DocumentsContract.EXTRA_INITIAL_URI,
            DocumentsContract.buildDocumentUri(ExplorerPolicy.EXTERNAL_STORAGE_AUTHORITY, DownloadsPolicy.DOWNLOAD_DOC_ID))
    }
}

/**
 * The Downloads page in File Explorer: everything Android lets FoldDesk show from the Download folder, plus clear
 * ways to reach the rest.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DownloadsView(
    grantedTrees: List<String>,
    largeIcons: Boolean,
    onOpenFolder: (String) -> Unit,
    onOpenFile: (Uri, String, String) -> Unit,
    onAddFolder: () -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var mediaAllowed by remember { mutableStateOf(PhoneTrash.hasPermission(context)) }
    var reload by remember { mutableIntStateOf(0) }
    var media by remember { mutableStateOf<List<DownloadMedia>?>(null) }
    val subfolders = remember(grantedTrees) { DownloadsPolicy.subfoldersOf(grantedTrees) }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        mediaAllowed = res.values.any { it } || PhoneTrash.hasPermission(context); reload++
    }
    val pickFiles = rememberLauncherForActivityResult(OpenDownloadsFiles()) { uris ->
        uris.take(5).forEach { u ->
            val (name, mime) = runCatching {
                val doc = androidx.documentfile.provider.DocumentFile.fromSingleUri(context, u)
                (doc?.name ?: "File") to (doc?.type ?: context.contentResolver.getType(u) ?: "application/octet-stream")
            }.getOrDefault("File" to "application/octet-stream")
            onOpenFile(u, name, mime)
        }
        if (uris.size > 5) onStatusMessage("Opened the first 5 files.")
    }
    LaunchedEffect(mediaAllowed, reload) { media = if (mediaAllowed) DownloadsMediaStore.list(context) else emptyList() }

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "intro") {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(12.dp)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Downloads", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    Text(
                        "Android doesn't let any app open the whole Download folder. FoldDesk shows the photos, videos and music " +
                            "in it below. For PDFs, documents, APKs and other files, tap Open a file, or add a folder inside Download.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = {
                            runCatching { pickFiles.launch(arrayOf("*/*")) }
                                .onFailure { onStatusMessage("Android's file picker isn't available.") }
                        }) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp)); Text("Open a file…")
                        }
                        OutlinedButton(onClick = onAddFolder) {
                            Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp)); Text("Add a folder inside Download…")
                        }
                        OutlinedButton(onClick = {
                            val ok = runCatching {
                                context.startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.isSuccess
                            if (!ok) onStatusMessage("This phone has no Downloads screen to open. Use Open a file instead.")
                        }) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp)); Text("Show all in Android")
                        }
                    }
                }
            }
        }

        if (subfolders.isNotEmpty()) {
            item(key = "folders_head") { SectionTitle("Folders you added (${subfolders.size})") }
            item(key = "folders") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    subfolders.forEach { f ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.width(if (largeIcons) 200.dp else 260.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onOpenFolder(f.treeUri) }
                                .padding(8.dp)
                        ) {
                            com.folddesk.os.ui.theme.Win11FolderIcon(if (largeIcons) 40.dp else 24.dp)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(f.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Download", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            item(key = "folders_div") { HorizontalDivider(Modifier.padding(top = 8.dp)) }
        }

        val list = media
        item(key = "media_head") { SectionTitle(if (list.isNullOrEmpty()) "Photos, videos and music" else "Photos, videos and music (${list.size})") }
        when {
            !mediaAllowed -> item(key = "media_allow") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text("FoldDesk needs permission to see photos, videos and music to list them here.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { askPermission.launch(PhoneTrash.permissions()) }) { Text("Allow") }
                }
            }
            list == null -> item(key = "media_loading") { Text("Loading…", modifier = Modifier.padding(16.dp)) }
            list.isEmpty() -> item(key = "media_empty") {
                Text("No photos, videos or music in Download.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            else -> items(list, key = { it.uri.toString() }) { m -> DownloadMediaRow(m) { onOpenFile(m.uri, m.name, m.mimeType) } }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() })
}

@Composable
private fun DownloadMediaRow(m: DownloadMedia, onOpen: () -> Unit) {
    val date = remember(m.modifiedMillis) { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(m.modifiedMillis)) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Icon(
            when { m.mimeType.startsWith("video") -> Icons.Default.Movie; m.mimeType.startsWith("audio") -> Icons.Default.Audiotrack; else -> Icons.Default.Image },
            contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(m.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${m.folder} · ${sizeLabel(m.sizeBytes)} · $date", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun sizeLabel(b: Long): String = when {
    b < 1024 -> "1 KB"
    b < 1024L * 1024 -> "${(b + 1023) / 1024} KB"
    b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / (1024.0 * 1024))
    else -> "%.2f GB".format(b / (1024.0 * 1024 * 1024))
}
