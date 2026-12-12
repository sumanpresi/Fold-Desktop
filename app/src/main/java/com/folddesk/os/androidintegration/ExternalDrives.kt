package com.folddesk.os.androidintegration

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract

/** A removable drive (USB OTG stick, SD card) that is currently attached and mounted. */
data class ExternalDrive(
    val id: String,
    val label: String,
    val readOnly: Boolean,
    val volume: StorageVolume,
    /** Other ids the same volume can appear under (mount folder name, MediaStore name). */
    val aliases: Set<String> = emptySet()
) {
    val key: String get() = "vol:$id"
    fun matches(volId: String): Boolean =
        id.equals(volId, ignoreCase = true) || aliases.any { it.equals(volId, ignoreCase = true) }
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
 * Android does not let ordinary apps unmount drives, so "Prepare to remove" ends on Android's own storage page.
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
                    volume = v,
                    aliases = buildSet {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                            runCatching { v.directory?.name }.getOrNull()?.let { add(it) }
                            runCatching { v.mediaStoreVolumeName }.getOrNull()?.let { add(it) }
                        }
                    }
                )
            }
    }.getOrDefault(emptyList())

    /**
     * A tree the user already granted for this drive, if any (its document id starts with "UUID:").
     * Prefers the drive's root over a sub-folder. When only one drive is attached and no id matches (some
     * phones report the UUID in a different case or format), a granted non-phone tree that opens right now is used.
     */
    fun grantedTreeFor(drive: ExternalDrive): String? = grantedTreeFor(drive, attachedDrives())

    private fun grantedTreeFor(drive: ExternalDrive, drives: List<ExternalDrive>): String? {
        val trees = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && isTree(it.uri) && it.uri.authority == EXTERNAL_STORAGE_AUTHORITY }
            .mapNotNull { p -> runCatching { DocumentsContract.getTreeDocumentId(p.uri) }.getOrNull()?.let { p.uri to it } }
            .filter { (_, docId) -> !docId.startsWith("primary:") && !docId.startsWith("home:") }
        val exact = trees.filter { (_, docId) -> drive.matches(docId.substringBefore(':')) }
        val candidates = exact.ifEmpty {
            if (drives.size == 1) trees.filter { (uri, _) -> isReachable(uri) } else emptyList()
        }
        return candidates.minByOrNull { (_, docId) -> docId.substringAfter(':', "").length }?.first?.toString()
    }

    /** Which attached drive a granted tree's volume id belongs to. */
    private fun driveForVolume(tree: Uri, volId: String, drives: List<ExternalDrive>): ExternalDrive? {
        if (tree.authority != EXTERNAL_STORAGE_AUTHORITY || volId == "primary" || volId == "home" || volId.isBlank()) return null
        return drives.firstOrNull { it.matches(volId) }
            ?: drives.singleOrNull()?.takeIf { isReachable(tree) }
    }

    /** True when the granted folder can actually be listed right now (its drive is plugged in). */
    private fun isReachable(tree: Uri): Boolean = runCatching {
        val docId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
            ?.use { true } ?: false
    }.getOrDefault(false)

    /** System dialog that grants access to the whole drive in one tap (Android 10+). */
    fun accessIntent(drive: ExternalDrive): Intent = drive.volume.createOpenDocumentTreeIntent()

    fun grantedLocations(): List<StorageLocation> {
        val drives = attachedDrives()
        return context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && isTree(it.uri) }
            .mapNotNull { p ->
                val docId = runCatching { DocumentsContract.getTreeDocumentId(p.uri) }.getOrDefault("")
                val volId = docId.substringBefore(':')
                val drive = driveForVolume(p.uri, volId, drives)
                val folder = docId.substringAfter(':', "").substringAfterLast('/')
                val base = when {
                    drive != null -> drive.label
                    volId == "primary" || volId == "home" -> "Phone storage"
                    else -> com.folddesk.os.files.CloudProviders.labelForAuthority(context, p.uri.authority) ?: p.uri.authority ?: "Location"
                }
                val cloudPkg = com.folddesk.os.files.CloudProviders.cloudPackageForAuthority(context, p.uri.authority)
                // Cloud apps use opaque ids, so show the folder's real name instead of the id.
                val cloudFolder = if (cloudPkg != null) runCatching {
                    androidx.documentfile.provider.DocumentFile.fromTreeUri(context, p.uri)?.name
                }.getOrNull() else null
                val shownFolder = if (cloudPkg != null) cloudFolder.orEmpty() else folder
                // A USB drive / SD card that isn't plugged in: its access is kept (so it opens straight away next
                // time), but it isn't listed, because it can't be opened now.
                val unplugged = drive == null && p.uri.authority == EXTERNAL_STORAGE_AUTHORITY &&
                    volId.isNotBlank() && volId != "primary" && volId != "home"
                if (unplugged) return@mapNotNull null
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

    /**
     * The drive's current Android state ("mounted", "unmounted", ...), or null once Android no longer lists it.
     * Reads all volumes (not only mounted ones), so an unmounted drive is still found.
     */
    fun stateOf(driveId: String, aliases: Set<String> = emptySet()): String? = runCatching {
        storageManager.storageVolumes.firstOrNull { v ->
            v.isRemovable && !v.isPrimary && run {
                val id = v.uuid ?: v.getDescription(context)
                id.equals(driveId, ignoreCase = true) || aliases.any { it.equals(id, ignoreCase = true) }
            }
        }?.state
    }.getOrNull()

    /**
     * Opens the page with the drive's Unmount button. Normal apps are not allowed to unmount drives themselves
     * (that needs a system-only permission), so this is the closest route. Android's Settings app answers
     * DOCUMENT_ROOT_SETTINGS for a storage root with that volume's own page; general storage pages are fallbacks.
     */
    fun openRemovalSettings(drive: ExternalDrive): DriveRemoval.Outcome {
        val granted = grantedTreeFor(drive)?.let { t ->
            runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(t)).substringBefore(':') }.getOrNull()
        }
        val targets = DriveRemoval.settingsTargets(DriveRemoval.rootIds(granted, drive.id, drive.aliases))
        return DriveRemoval.openFirst(targets) { t ->
            val intent = when (t) {
                is DriveRemoval.SettingsTarget.DriveRoot -> Intent(ACTION_DOCUMENT_ROOT_SETTINGS)
                    .setDataAndType(DocumentsContract.buildRootUri(EXTERNAL_STORAGE_AUTHORITY, t.rootId), DocumentsContract.Root.MIME_TYPE_ITEM)
                is DriveRemoval.SettingsTarget.Screen -> Intent().setClassName(t.packageName, t.className)
                is DriveRemoval.SettingsTarget.Action -> Intent(t.action)
            }
            launch(intent)
        }
    }

    private fun launch(i: Intent): Boolean = runCatching {
        context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    private fun isTree(uri: Uri) = uri.pathSegments.firstOrNull() == "tree"

    companion object {
        const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
        /** DocumentsContract.ACTION_DOCUMENT_ROOT_SETTINGS (hidden constant; handled by the Settings app). */
        const val ACTION_DOCUMENT_ROOT_SETTINGS = "android.provider.action.DOCUMENT_ROOT_SETTINGS"
    }
}
