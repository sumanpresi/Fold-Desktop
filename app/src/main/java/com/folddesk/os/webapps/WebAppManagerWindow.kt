package com.folddesk.os.webapps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folddesk.os.androidintegration.AndroidIntegrationManager
import com.folddesk.os.security.SecurityManager
import com.folddesk.os.security.UrlSecurityPolicy
import com.folddesk.os.storage.CustomWebAppDao
import com.folddesk.os.storage.CustomWebAppEntity
import kotlinx.coroutines.launch

class WebAppRepository(private val dao: CustomWebAppDao) {
    fun observeAll() = dao.observeAll()

    suspend fun ensureDefaultsSeeded() {
        if (dao.count() == 0) {
            dao.insertAll(
                listOf(
                    CustomWebAppEntity(name = "LifeOS", url = "https://lifeos.example.com", iconLabel = "LO"),
                    CustomWebAppEntity(name = "LifePilot", url = "https://lifepilot.example.com", iconLabel = "LP"),
                    CustomWebAppEntity(name = "DriveSync", url = "https://drivesync.example.com", iconLabel = "DS"),
                    CustomWebAppEntity(name = "FoldFiles", url = "https://foldfiles.example.com", iconLabel = "FF"),
                    CustomWebAppEntity(name = "Speakwell", url = "https://speakwell.example.com", iconLabel = "SW")
                )
            )
        }
    }

    suspend fun save(app: CustomWebAppEntity) = dao.upsert(app)
    suspend fun delete(app: CustomWebAppEntity) = dao.delete(app)
}

@Composable
fun WebAppManagerWindow(
    repository: WebAppRepository,
    securityManager: SecurityManager,
    integrationManager: AndroidIntegrationManager,
    onLaunchWebAppWindow: (CustomWebAppEntity) -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val webApps by repository.observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var editingApp by remember { mutableStateOf<CustomWebAppEntity?>(null) }
    var showEditorDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Personal Web Applications", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Add or edit your URLs without rebuilding the APK. Settings (Desktop UA, Custom Tab) are persisted per app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(onClick = {
                editingApp = null
                showEditorDialog = true
            }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text("Add")
            }
        }
        Spacer(Modifier.height(6.dp))
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = securityManager.getWebViewSessionDisclosure(),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(8.dp)
            )
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(webApps, key = { it.id }) { app ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "[${app.iconLabel.take(3)}]",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${app.url} • ${if (app.desktopMode) "Desktop UA" else "Mobile UA"}${if (app.preferExternalBrowser) " • Custom Tab" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = {
                            if (app.preferExternalBrowser) {
                                val res = integrationManager.openUrlInCustomTab(app.url)
                                onStatusMessage(res.message)
                            } else {
                                onLaunchWebAppWindow(app)
                            }
                        }) {
                            Text("Launch")
                        }
                        IconButton(onClick = {
                            val res = integrationManager.openUrlInCustomTab(app.url)
                            onStatusMessage(res.message)
                        }) {
                            Icon(Icons.Default.OpenInNew, contentDescription = "Open in Custom Tab")
                        }
                        IconButton(onClick = {
                            editingApp = app
                            showEditorDialog = true
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit")
                        }
                        IconButton(onClick = {
                            scope.launch {
                                repository.delete(app)
                                onStatusMessage("Removed ${app.name}.")
                            }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                }
            }
        }
    }

    if (showEditorDialog) {
        WebAppEditorDialog(
            initial = editingApp,
            onDismiss = { showEditorDialog = false },
            onSave = { entity ->
                showEditorDialog = false
                scope.launch {
                    repository.save(entity)
                    onStatusMessage("Saved web app ${entity.name}.")
                }
            }
        )
    }
}

@Composable
private fun WebAppEditorDialog(
    initial: CustomWebAppEntity?,
    onDismiss: () -> Unit,
    onSave: (CustomWebAppEntity) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: "https://") }
    var iconLabel by remember { mutableStateOf(initial?.iconLabel ?: "WA") }
    var desktopMode by remember { mutableStateOf(initial?.desktopMode ?: true) }
    var preferExternal by remember { mutableStateOf(initial?.preferExternalBrowser ?: false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Web Application" else "Edit Web Application") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Application Name") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; validationError = null },
                    label = { Text("URL (https://...)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = iconLabel,
                    onValueChange = { iconLabel = it.take(3) },
                    label = { Text("Short Badge (2-3 chars)") },
                    singleLine = true
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = desktopMode, onCheckedChange = { desktopMode = it })
                    Text("Request Desktop Site")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = preferExternal, onCheckedChange = { preferExternal = it })
                    Text("Always open in Chrome Custom Tab (recommended for OAuth)")
                }
                if (validationError != null) {
                    Text(validationError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val validatedUrl = UrlSecurityPolicy.normalizeAndValidate(url)
                if (name.isBlank()) {
                    validationError = "Enter an application name."
                } else if (validatedUrl == null) {
                    validationError = "Enter a valid web address, e.g. https://example.com (http:// is opened as https://)."
                } else {
                    onSave(
                        CustomWebAppEntity(
                            id = initial?.id ?: 0,
                            name = name.trim(),
                            url = validatedUrl,
                            iconLabel = iconLabel.trim().ifBlank { name.take(2).uppercase() },
                            desktopMode = desktopMode,
                            preferExternalBrowser = preferExternal
                        )
                    )
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
