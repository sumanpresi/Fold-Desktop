package com.folddesk.os

import android.content.Intent
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.folddesk.os.foldable.FoldableScreenManager
import com.folddesk.os.shell.DesktopShellScreen
import com.folddesk.os.shell.FoldDeskViewModel
import com.folddesk.os.ui.theme.FoldDeskTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: FoldDeskViewModel by viewModels()
    private val foldableManager = FoldableScreenManager()

    private var pendingExportContent: String = ""

    private val folderTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
            viewModel.setSafTreeUri(uri.toString())
        }
    }

    // Grants access to a whole USB drive / SD card, then opens it in the File Manager.
    private val driveAccessLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
            viewModel.openLocationInFileManager(uri.toString(), "External drive")
        }
    }

    // Adds another storage location for the File Manager's location menu (does not change the main folder).
    private val addLocationLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
            viewModel.pushNotification("Added storage location. Pick it from the location menu in File Manager.")
            viewModel.bumpStorageLocations()
        }
    }

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val mime = contentResolver.getType(uri) ?: "application/octet-stream"
            val name = queryDisplayName(uri) ?: "Document"
            viewModel.openFileInViewer(uri, name, mime)
        }
    }

    private val exportDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val ok = viewModel.fileRepository.writeTextFile(uri, pendingExportContent)
                viewModel.pushNotification(if (ok) "Exported document successfully." else "Export failed.")
            }
        }
    }

    private val wallpaperPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.setCustomWallpaperUri(uri.toString())
            viewModel.pushNotification("Updated custom desktop wallpaper.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android 15+ (targetSdk 35) always draws apps edge-to-edge and ignores setDecorFitsSystemWindows(true),
        // so the status bar and Samsung's taskbar were drawn over FoldDesk's top bar and Start/taskbar.
        // Opt in explicitly and let the Compose shell pad itself with the system-bar insets.
        enableEdgeToEdge()

        lifecycleScope.launch {
            foldableManager.observeDisplayState(this@MainActivity).collect { state ->
                viewModel.updateDisplayState(state)
            }
        }

        setContent {
            val prefs by viewModel.preferences.collectAsState()

            LaunchedEffect(prefs.immersiveMode) {
                applyImmersiveMode(prefs.immersiveMode)
            }

            FoldDeskTheme(themeMode = prefs.themeMode, shellStyle = prefs.shellStyle) {
                DesktopShellScreen(
                    viewModel = viewModel,
                    onRequestAuthorizeFolder = { folderTreeLauncher.launch(null) },
                    onRequestPickFileForViewer = {
                        filePickerLauncher.launch(
                            arrayOf(
                                "application/pdf",
                                "image/*",
                                "text/*",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                "*/*"
                            )
                        )
                    },
                    onRequestExportDocument = { suggestedName, content ->
                        pendingExportContent = content
                        exportDocumentLauncher.launch(suggestedName)
                    },
                    onRequestPickWallpaper = { wallpaperPickerLauncher.launch(arrayOf("image/*")) },
                    onRequestDriveAccess = { intent -> runCatching { driveAccessLauncher.launch(intent) } },
                    onRequestAddLocation = { addLocationLauncher.launch(null) }
                )
            }
        }
    }

    private fun applyImmersiveMode(enabled: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enabled) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun queryDisplayName(uri: android.net.Uri): String? {
        return contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }
}
