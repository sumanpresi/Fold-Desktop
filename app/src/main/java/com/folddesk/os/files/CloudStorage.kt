package com.folddesk.os.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract

/**
 * A cloud storage app that shares its files through Android's file picker (a "documents provider"):
 * Google Drive, OneDrive, Dropbox, Box, MEGA, pCloud, Samsung's cloud and others.
 *
 * FoldDesk never signs in to these services itself and never sees passwords: the cloud app does the sign-in,
 * and the user picks which folder FoldDesk may open, exactly like phone folders.
 */
data class CloudProvider(
    val name: String,
    val packageName: String,
    val installed: Boolean,
    val brandColor: Long
)

object CloudProviders {
    private data class Known(val name: String, val pkg: String, val color: Long)

    /** Well-known services shown even before they are installed (with a "Get the app" button). */
    private val known = listOf(
        Known("Google Drive", "com.google.android.apps.docs", 0xFF34A853),
        Known("OneDrive", "com.microsoft.skydrive", 0xFF0A84FF),
        Known("Dropbox", "com.dropbox.android", 0xFF0061FF),
        Known("Box", "com.box.android", 0xFF0075C9),
        Known("MEGA", "mega.privacy.android.app", 0xFFD9272E),
        Known("pCloud", "com.pcloud.pcloud", 0xFF17BED0)
    )

    /** Phone-local providers: shown as This PC folders and drives, not as cloud. */
    private val localPackages = setOf(
        "com.android.externalstorage",
        "com.android.providers.downloads",
        "com.android.providers.media",
        "com.android.documentsui",
        "com.google.android.documentsui",
        "com.android.mtp",
        "com.android.shell",
        "com.android.providers.downloads.ui",
        "com.google.android.apps.photos", // photo library, not file storage
        "com.android.bluetooth"
    )

    private val knownByPkg = known.associateBy { it.pkg }

    /**
     * Cloud apps whose picker lets other apps open a whole folder ("Use this folder"). Google Drive and OneDrive
     * don't, so they are signed in directly instead.
     */
    val folderSharingPackages = setOf("com.dropbox.android", "com.box.android", "mega.privacy.android.app", "com.pcloud.pcloud")

    fun isCloudPackage(pkg: String?, ownPackage: String): Boolean =
        pkg != null && pkg != ownPackage && pkg !in localPackages

    /** Installed cloud apps first (known order, then others A-Z), then well-known ones not installed. */
    fun discover(context: Context): List<CloudProvider> {
        val pm = context.packageManager
        val installedPkgs = runCatching {
            pm.queryIntentContentProviders(Intent(DocumentsContract.PROVIDER_INTERFACE), 0)
                .mapNotNull { it.providerInfo?.packageName }
                .distinct()
        }.getOrDefault(emptyList())
            .filter { isCloudPackage(it, context.packageName) }
        return merge(installedPkgs) { pkg ->
            runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
        }
    }

    /** Pure merge used by [discover] (JVM-testable). */
    fun merge(installedPkgs: List<String>, labelOf: (String) -> String?): List<CloudProvider> {
        val installedKnown = known.filter { it.pkg in installedPkgs }
            .map { CloudProvider(it.name, it.pkg, true, it.color) }
        val others = installedPkgs.filter { it !in knownByPkg }
            .map { CloudProvider(labelOf(it) ?: it, it, true, 0xFF90A4AE) }
            .sortedBy { it.name.lowercase() }
        val missing = known.filter { it.pkg !in installedPkgs }
            .map { CloudProvider(it.name, it.pkg, false, it.color) }
        return installedKnown + others + missing
    }

    /** Package of the cloud app behind a granted folder, or null for phone storage. */
    fun cloudPackageForAuthority(context: Context, authority: String?): String? {
        if (authority == null || authority == ExplorerPolicy.EXTERNAL_STORAGE_AUTHORITY) return null
        val pkg = runCatching { context.packageManager.resolveContentProvider(authority, 0)?.packageName }.getOrNull()
            ?: authority.substringBefore(".content").substringBefore(".documents").substringBefore(".storage")
        return pkg.takeIf { isCloudPackage(it, context.packageName) }
    }

    fun labelForAuthority(context: Context, authority: String?): String? {
        if (authority == null) return null
        if (authority == "com.android.providers.downloads.documents") return "Downloads"
        val pkg = runCatching { context.packageManager.resolveContentProvider(authority, 0)?.packageName }.getOrNull() ?: return null
        knownByPkg[pkg]?.let { return it.name }
        return runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrNull()
    }

    /** Opens the cloud app itself (for files it won't share as folders, or to sign in). */
    fun openApp(context: Context, pkg: String): Boolean = runCatching {
        val i = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    /** Play Store page for a cloud app that isn't installed. */
    fun openStore(context: Context, pkg: String): Boolean = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ); true
    }.getOrElse {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ); true
        }.getOrDefault(false)
    }
}
