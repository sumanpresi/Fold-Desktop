package com.folddesk.os.androidintegration

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import android.provider.Settings

/** A removable drive (USB OTG stick, SD card) that is currently attached and mounted. */
data class ExternalDrive(
    val id: String,
    val label: String,
    val readOnly: Boolean,
    val volume: StorageVolume
) {
    val key: String get() = "vol:$id"
}

/** A storage location the user has granted FoldDesk (a SAF tree), shown in the File Manager's location menu. */
data class StorageLocation(
    val uri: String,
    val label: String,
    val isExternalDrive: Boolean,
    /** Granted from a cloud app's document provider (Google Drive, OneDrive, Dropbox...). */
    val isCloud: Boolean = false,
    /** Package of the app that provides this location (cloud locations only). */
    val providerPackage: String? = null
)

/**
 * Finds attached removable drives and the folders FoldDesk may open on them.
 * Android does not let ordinary apps unmount drives, so "Eject" opens the system storage screen.
 */
class ExternalDrives(private val context: Context) {
    private val storageManager = context.getSystemService(StorageManager::class.java)

    fun attachedDrives(): List<ExternalDrive> = runCatching {
        storageManager.storageVolumes
            .filter { it.isRemovable && !it.isPrimary }
            .filter {
                it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY
            }
            .map { v ->
                ExternalDrive(
                    id = v.uuid ?: v.getDescription(context),
                    label = v.getDescription(context).ifBlank { "USB drive" },
                    readOnly = v.state == Environment.MEDIA_MOUNTED_READ_ONLY,
                    volume = v
                )
            }
    }.getOrDefault(emptyList())

    /** A tree the user already granted for this drive, if any (its document id starts with "UUID:"). */
    fun grantedTreeFor(drive: ExternalDrive): String? = context.contentResolver.persistedUriPermissions
        .filter { it.isReadPermission && isTree(it.uri) }
        .firstOrNull { p ->
            runCatching { DocumentsContract.getTreeDocumentId(p.uri) }.getOrNull()
                ?.startsWith("${drive.id}:") == true
        }?.uri?.toString()

    /** System dialog that grants access to the whole drive in one tap (Android 10+). */
    fun accessIntent(drive: ExternalDrive): Intent = drive.volume.createOpenDocumentTreeIntent()

    fun grantedLocations(): List<StorageLocation> {
        val drives = attachedDrives()
        return context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && isTree(it.uri) }
            .map { p ->
                val docId = runCatching { DocumentsContract.getTreeDocumentId(p.uri) }.getOrDefault("")
                val volId = docId.substringBefore(':')
                val drive = drives.firstOrNull { it.id == volId }
                val folder = docId.substringAfter(':', "").substringAfterLast('/')
                val base = when {
                    drive != null -> drive.label
                    volId == "primary" -> "Phone storage"
                    p.uri.authority == "com.android.externalstorage.documents" -> "Drive $volId"
                    else -> com.folddesk.os.files.CloudProviders.labelForAuthority(context, p.uri.authority) ?: p.uri.authority ?: "Location"
                }
                val cloudPkg = com.folddesk.os.files.CloudProviders.cloudPackageForAuthority(context, p.uri.authority)
                // Cloud apps use opaque ids, so show the folder's real name instead of the id.
                val cloudFolder = if (cloudPkg != null) runCatching {
                    androidx.documentfile.provider.DocumentFile.fromTreeUri(context, p.uri)?.name
                }.getOrNull() else null
                val shownFolder = if (cloudPkg != null) cloudFolder.orEmpty() else folder
                StorageLocation(
                    uri = p.uri.toString(),
                    label = if (shownFolder.isBlank() || shownFolder == base) base else "$base / $shownFolder",
                    isExternalDrive = drive != null,
                    isCloud = cloudPkg != null,
                    providerPackage = cloudPkg
                )
            }
            .distinctBy { it.uri }
    }

    /** Opens Android's storage settings, where drives can be safely unmounted. */
    fun openEjectScreen(): Boolean {
        val intents = listOf(
            Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
            Intent("android.settings.MEMORY_CARD_SETTINGS"),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (i in intents) {
            val ok = runCatching {
                context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    private fun isTree(uri: Uri) = uri.pathSegments.firstOrNull() == "tree"
}
