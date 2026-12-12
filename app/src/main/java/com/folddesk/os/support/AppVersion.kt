package com.folddesk.os.support

import com.folddesk.os.BuildConfig

/**
 * One place for how FoldDesk names its version, so the top bar, Start, Settings, Update and bug reports agree.
 *
 * - versionName "1.20.2" (debug builds add "-debug")
 * - build number = the GitHub Actions run that built it; it is also in the release tag (v1.20.2-build114)
 * - version code = build number + 100 (Android's internal number, shown for support)
 */
object AppVersion {
    /** "1.20.2" */
    fun shortName(versionName: String): String = versionName.substringBefore('-')

    /** "1.20.2 (build 114 · code 214)"; for local builds "1.20.2-debug (build local · code 100)". */
    fun fullLabel(versionName: String, buildLabel: String, versionCode: Int): String =
        "$versionName ($buildLabel · code $versionCode)"

    val short: String get() = shortName(BuildConfig.VERSION_NAME)
    val full: String get() = fullLabel(BuildConfig.VERSION_NAME, BuildConfig.BUILD_LABEL, BuildConfig.VERSION_CODE)
}
