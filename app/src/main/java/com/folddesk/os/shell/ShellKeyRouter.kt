package com.folddesk.os.shell

/**
 * Hands hardware-keyboard shortcuts to the desktop shell when no on-screen element has keyboard focus.
 * Compose delivers key events only to a focused element, so with nothing focused (right after start, or after
 * tapping the desktop) the shell's onPreviewKeyEvent never saw Win+arrow, Alt+Tab and the rest. MainActivity
 * calls [handle] only for keys that nothing else used, so a focused text field or app still gets its keys first.
 */
object ShellKeyRouter {
    @Volatile var handler: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)? = null

    fun handle(event: android.view.KeyEvent): Boolean =
        runCatching { handler?.invoke(androidx.compose.ui.input.key.KeyEvent(event)) ?: false }.getOrDefault(false)
}
