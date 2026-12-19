package com.folddesk.os

import com.folddesk.os.support.logFailure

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

    /**
     * Desktop shortcuts when nothing on screen has keyboard focus (see ShellKeyRouter). Android calls these only
     * for keys that no view, text field or the shell's own handler used, so apps still get their keys first.
     */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean =
        com.folddesk.os.shell.ShellKeyRouter.handle(event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean =
        com.folddesk.os.shell.ShellKeyRouter.handle(event) || super.onKeyUp(keyCode, event)

    private var pendingExportContent: String = ""

    private val folderTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { contentResolver.takePersistableUriPermission(uri, flags) }.logFailure("MainActivity:46")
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
            runCatching { contentResolver.takePersistableUriPermission(uri, flags) }.logFailure("MainActivity:58")
            viewModel.refreshDrives()
            viewModel.openLocationInFileManager(uri.toString(), viewModel.labelForTree(uri.toString()))
        }
    }

    // Google Drive: pick a Google account on the phone, then Google's consent screen (once per account).
    private var pendingDriveEmail: String? = null
    private val chooseGoogleAccountLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { r ->
        val email = r.data?.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME)
        if (email != null) authorizeGoogleDrive(email)
    }
    private val driveConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { r ->
        val email = pendingDriveEmail ?: return@registerForActivityResult
        // Keep Google's real status code: a refused signing key (DEVELOPER_ERROR 10) must not look like "cancelled".
        var status: Int? = null
        val result = try {
            com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(r.data)
        } catch (e: com.google.android.gms.common.api.ApiException) {
            status = e.statusCode; null
        } catch (e: Exception) {
            null
        }
        val token = result?.accessToken
        if (token != null) googleDriveConnected(email, token)
        else viewModel.pushNotification(
            com.folddesk.os.gdrive.GoogleSignInErrors.message(email, status, r.resultCode == RESULT_CANCELED && status == null, appSha1())
        )
    }

    /** This install's signing-certificate SHA-1, as Google Cloud shows it. */
    private fun appSha1(): String? = runCatching {
        val info = packageManager.getPackageInfo(packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
        val cert = info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray() ?: return null
        com.folddesk.os.gdrive.GoogleSignInErrors.fingerprint(java.security.MessageDigest.getInstance("SHA-1").digest(cert))
    }.getOrNull()

    fun connectGoogleDrive() {
        runCatching {
            chooseGoogleAccountLauncher.launch(
                android.accounts.AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null)
            )
        }.onFailure { viewModel.pushNotification("Couldn't open the Google account picker: ${it.message}") }
    }

    private fun authorizeGoogleDrive(email: String) {
        pendingDriveEmail = email
        com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(this)
            .authorize(viewModel.driveClient.request(email))
            .addOnSuccessListener { res ->
                val pi = res.pendingIntent
                if (res.hasResolution() && pi != null) {
                    runCatching { driveConsentLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(pi.intentSender).build()) }.logFailure("MainActivity:114")
                } else res.accessToken?.let { googleDriveConnected(email, it) }
            }
            .addOnFailureListener { e ->
                val status = (e as? com.google.android.gms.common.api.ApiException)?.statusCode
                viewModel.pushNotification(com.folddesk.os.gdrive.GoogleSignInErrors.message(email, status, false, appSha1()))
            }
    }

    private fun googleDriveConnected(email: String, token: String) {
        viewModel.driveClient.remember(email, token)
        com.folddesk.os.gdrive.DriveAccounts.add(this, email)
        viewModel.pushNotification("Google Drive connected: $email. It's under Cloud storage in File Explorer.")
    }

    // Adds another storage location for the File Manager's location menu (does not change the main folder).
    private val addLocationLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { contentResolver.takePersistableUriPermission(uri, flags) }.logFailure("MainActivity:135")
            viewModel.pushNotification("Folder added. It now appears in File Explorer.")
            viewModel.bumpStorageLocations()
        }
    }

    // Settings backup file: save anywhere the picker offers, including Google Drive.
    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.folddesk.os.storage.SettingsBackup.export(applicationContext, uri)
                }
                viewModel.toast(
                    res.fold(
                        onSuccess = { "Backup saved. Your desktops and settings are in that file." },
                        onFailure = { "Backup failed: ${it.message}" }
                    )
                )
            }
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.folddesk.os.storage.SettingsBackup.stageImport(applicationContext, uri)
                }
                res.onSuccess {
                    android.widget.Toast.makeText(
                        this@MainActivity,
                        "Backup loaded. FoldDesk will close now. Open it again to see your restored desktops.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    kotlinx.coroutines.delay(1800)
                    finishAffinity()
                    kotlin.system.exitProcess(0)
                }.onFailure { viewModel.toast("Could not restore: ${it.message}") }
            }
        }
    }

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.logFailure("MainActivity:186")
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
            }.logFailure("MainActivity:210")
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
        handleSignInRedirect(intent)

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
                    onRequestAddLocation = { addLocationLauncher.launch(null) },
                    onRequestFolderGrant = { uri -> runCatching { addLocationLauncher.launch(uri) } },
                    onConnectGoogleDrive = { connectGoogleDrive() },
                    onExportBackup = {
                        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                        exportBackupLauncher.launch("FoldDesk-backup-$stamp.zip")
                    },
                    onImportBackup = { importBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Drives may have been unmounted, removed or attached while FoldDesk was in the background.
        viewModel.onAppResumed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSignInRedirect(intent)
    }

    /** Microsoft's sign-in page comes back as folddesk://onedrive-auth?code=... */
    private fun handleSignInRedirect(intent: Intent?) {
        val data = intent?.data
        if (com.folddesk.os.onedrive.OneDriveAuth.isRedirect(data)) {
            viewModel.completeOneDriveSignIn(data!!)
            intent.data = null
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
