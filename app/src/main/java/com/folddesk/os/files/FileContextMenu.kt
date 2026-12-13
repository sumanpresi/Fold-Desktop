package com.folddesk.os.files

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** A button in the icon row at the top of the menu (Cut, Copy, Rename, Share, Delete), as in Windows 11. */
data class MenuQuickAction(val icon: ImageVector, val label: String, val enabled: Boolean = true, val onClick: () -> Unit)

/** A line in the menu. [shortcut] is shown on the right when a mouse/keyboard is used. */
data class MenuEntry(
    val icon: ImageVector?,
    val label: String,
    val shortcut: String? = null,
    val enabled: Boolean = true,
    val dividerBefore: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Windows 11 style right-click menu for files and folders: an icon row on top, then the commands.
 * Every command closes the menu first, then runs.
 */
@Composable
fun FileContextMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    title: String?,
    quickActions: List<MenuQuickAction>,
    entries: List<MenuEntry>,
    showShortcuts: Boolean
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp).width(260.dp)
            )
        }
        if (quickActions.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                quickActions.forEach { a ->
                    val alpha = if (a.enabled) 1f else 0.38f
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(56.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = a.enabled, role = Role.Button, onClickLabel = a.label) { onDismiss(); a.onClick() }
                            .semantics { contentDescription = a.label }
                            .padding(vertical = 6.dp)
                    ) {
                        Icon(a.icon, contentDescription = null, modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
                        Spacer(Modifier.height(2.dp))
                        Text(a.label, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
                    }
                }
            }
            HorizontalDivider()
        }
        entries.forEach { e ->
            if (e.dividerBefore) HorizontalDivider()
            DropdownMenuItem(
                text = { Text(e.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = e.icon?.let { icon -> { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) } },
                trailingIcon = if (showShortcuts && e.shortcut != null) {
                    { Text(e.shortcut, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                } else null,
                enabled = e.enabled,
                onClick = { onDismiss(); e.onClick() }
            )
        }
    }
}

/**
 * The check box at the start of a file row (Windows 11 "item check boxes"). Shown on mouse hover, on selected
 * items and in selection mode; a click on it adds or removes just that item, so a mouse alone can select many.
 * The space is always kept, so rows don't jump when it appears.
 */
@Composable
fun FileSelectBox(visible: Boolean, checked: Boolean, label: String, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(28.dp)
            .clip(RoundedCornerShape(4.dp))
            .then(
                if (visible) Modifier
                    .clickable(role = Role.Checkbox, onClickLabel = if (checked) "Unselect $label" else "Select $label") { onToggle() }
                    .semantics { contentDescription = if (checked) "Selected: $label" else "Not selected: $label" }
                else Modifier
            )
    ) {
        if (visible) Icon(
            if (checked) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
            contentDescription = null,
            tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

/** One fact in the Properties dialog. */
data class PropertyLine(val label: String, val value: String)

@Composable
fun FilePropertiesDialog(title: String, lines: List<PropertyLine>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lines.forEach { l ->
                    Row {
                        Text(l.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(96.dp))
                        Text(l.value, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

/** Shared helpers for the file menus. */
object FileActions {
    /** Android's Share menu with the given files (folders can't be shared). Returns false if nothing could take them. */
    fun share(context: Context, files: List<Pair<Uri, String?>>): Boolean {
        if (files.isEmpty()) return false
        val uris = files.map { it.first }
        val types = files.map { it.second?.takeIf { t -> t.contains('/') } ?: "*/*" }.distinct()
        val type = types.singleOrNull() ?: types.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).setType(type).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        val clip = ClipData.newRawUri("Files", uris[0])
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        intent.clipData = clip
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return runCatching {
            context.startActivity(Intent.createChooser(intent, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }

    /** Shares plain text (e.g. a cloud file's link). */
    fun shareText(context: Context, subject: String, text: String): Boolean = runCatching {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    fun copyText(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
    }

    /** "Copy as path": the place as FoldDesk shows it, one path per line, e.g. "Download/Reports/Map.pdf". */
    fun pathText(folderParts: List<String>, names: List<String>): String =
        names.joinToString("\n") { (folderParts + it).filter { p -> p.isNotBlank() }.joinToString("/") }
}
