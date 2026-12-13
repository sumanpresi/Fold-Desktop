package com.folddesk.os.windowmanager

import android.content.Context
import android.provider.Settings

/**
 * Subtle window animations, like Windows 11: opening / restoring rises a little from the taskbar and fades in;
 * minimizing shrinks toward the taskbar and fades out. Short (about 0.17 s) so nothing feels slower.
 * Off when Android's animations are turned off (Settings › Accessibility › Remove animations, or the
 * developer "Animator duration scale" set to off). The curves are pure, so they are unit-tested.
 */
object WindowMotion {
    const val OPEN_MS = 170
    const val MINIMIZE_MS = 170

    fun enabled(context: Context): Boolean = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }.getOrDefault(true)

    /** [p] goes from 0 (just opened) to 1 (in place). */
    fun openAlpha(p: Float) = p.coerceIn(0f, 1f)
    fun openScale(p: Float) = 0.94f + 0.06f * p.coerceIn(0f, 1f)
    fun openShiftDp(p: Float) = 16f * (1f - p.coerceIn(0f, 1f))

    /** [p] goes from 0 (in place) to 1 (gone into the taskbar). */
    fun minimizeAlpha(p: Float) = 1f - p.coerceIn(0f, 1f)
    fun minimizeScale(p: Float) = 1f - 0.15f * p.coerceIn(0f, 1f)
    fun minimizeShiftDp(p: Float) = 48f * p.coerceIn(0f, 1f)
}
