package com.folddesk.os.androidintegration

/**
 * "Prepare to remove" for USB drives and SD cards: the parts that don't need Android, so they are unit-tested.
 *
 * Android lets only system apps unmount storage. FoldDesk ejects through Shizuku when it runs (eject/ShizukuEject);
 * otherwise (the manual fallback) it (1) stops using the drive itself and
 * (2) opens Android's own storage page, where the user taps Unmount. Nothing here unmounts anything.
 */
object DriveRemoval {

    /** What a drive's Android volume state means for the user. */
    enum class Status(val label: String, val safeToUnplug: Boolean, val usable: Boolean) {
        CONNECTED("Connected", false, true),
        CONNECTED_READ_ONLY("Connected (read-only)", false, true),
        CHECKING("Android is checking it", false, false),
        UNMOUNTING("Android is unmounting it", false, false),
        UNMOUNTED("Unmounted: safe to unplug", true, false),
        REMOVED("Removed", true, false),
        UNREADABLE("Android can't read this drive", true, false),
        UNKNOWN("Status unknown", false, false)
    }

    /**
     * Maps android.os.Environment media states ("mounted", "unmounted", ...) to a [Status].
     * `null` means the volume is no longer listed by Android at all.
     */
    fun statusFor(environmentState: String?): Status = when (environmentState) {
        null -> Status.REMOVED
        "mounted" -> Status.CONNECTED
        "mounted_ro" -> Status.CONNECTED_READ_ONLY
        "checking" -> Status.CHECKING
        "ejecting" -> Status.UNMOUNTING
        "unmounted" -> Status.UNMOUNTED
        "removed", "bad_removal" -> Status.REMOVED
        "nofs", "unmountable", "shared" -> Status.UNREADABLE
        else -> Status.UNKNOWN
    }

    /** One place Android might show the drive's Unmount button, most specific first. */
    sealed interface SettingsTarget {
        /** Settings' page for one storage root (has Unmount). */
        data class DriveRoot(val rootId: String) : SettingsTarget
        /** A named Settings screen that lists portable storage. */
        data class Screen(val packageName: String, val className: String) : SettingsTarget
        /** A public Settings action. */
        data class Action(val action: String) : SettingsTarget
    }

    enum class Outcome { DRIVE_PAGE, GENERAL_PAGE, NOT_AVAILABLE }

    /** Volume ids Android may use for the drive's root, without duplicates or the phone's own storage. */
    fun rootIds(grantedTreeVolume: String?, id: String, aliases: Collection<String>): List<String> =
        buildList {
            grantedTreeVolume?.let { add(it) }
            add(id); addAll(aliases); add(id.uppercase())
        }.filter { it.isNotBlank() && !it.equals("primary", ignoreCase = true) && it != "home" }.distinct()

    const val SETTINGS_INTERNAL_STORAGE = "android.settings.INTERNAL_STORAGE_SETTINGS"
    const val SETTINGS_MAIN = "android.settings.SETTINGS"

    /** Ordered list of pages to try: the drive's own page, then general storage pages, then Settings itself. */
    fun settingsTargets(rootIds: List<String>): List<SettingsTarget> =
        rootIds.map { SettingsTarget.DriveRoot(it) } + listOf(
            SettingsTarget.Screen("com.android.settings", "com.android.settings.Settings\$StorageSettingsActivity"),
            SettingsTarget.Screen("com.android.settings", "com.android.settings.Settings\$StorageDashboardActivity"),
            SettingsTarget.Action(SETTINGS_INTERNAL_STORAGE),
            SettingsTarget.Action(SETTINGS_MAIN)
        )

    /** Tries [targets] in order with [tryOpen] (true = a page opened) and reports what kind of page opened. */
    fun openFirst(targets: List<SettingsTarget>, tryOpen: (SettingsTarget) -> Boolean): Outcome {
        for (t in targets) {
            if (runCatching { tryOpen(t) }.getOrDefault(false)) {
                return if (t is SettingsTarget.DriveRoot) Outcome.DRIVE_PAGE else Outcome.GENERAL_PAGE
            }
        }
        return Outcome.NOT_AVAILABLE
    }

    /** Where a Samsung phone keeps the Unmount button, for when no page could be opened. */
    fun samsungPath(label: String) = "Settings › Battery and device care › Storage › ⋮ › Advanced › $label › Unmount"

    /** What the sheet says after FoldDesk tried to open Android's storage page. */
    fun messageFor(outcome: Outcome, label: String): String = when (outcome) {
        Outcome.DRIVE_PAGE -> "On Android's page for $label, tap Unmount. When it says it's safe, unplug the drive."
        Outcome.GENERAL_PAGE -> "Android opened its storage settings. Choose $label there and tap Unmount, then unplug it."
        Outcome.NOT_AVAILABLE -> "This phone didn't let FoldDesk open its storage settings. Open them yourself: ${samsungPath(label)}."
    }

    /**
     * True if a content URI (SAF tree or document) points to a file or folder on one of [volumeIds].
     * External-storage document ids look like "<volume>:<path>", e.g. "1A2B-3C4D:Photos/a.jpg".
     */
    fun uriIsOnVolume(uri: String?, volumeIds: Collection<String>): Boolean {
        if (uri.isNullOrBlank() || !uri.startsWith("content://com.android.externalstorage.documents/")) return false
        val decoded = runCatching { java.net.URLDecoder.decode(uri, "UTF-8") }.getOrDefault(uri)
        return volumeIds.filter { it.isNotBlank() }.any { v ->
            Regex("/(tree|document)/" + Regex.escape(v) + ":", RegexOption.IGNORE_CASE).containsMatchIn(decoded)
        }
    }
}
