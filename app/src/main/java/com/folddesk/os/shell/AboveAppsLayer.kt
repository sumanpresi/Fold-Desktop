package com.folddesk.os.shell

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * "Show menus above pop-up apps".
 *
 * Android draws pop-up view apps (Calculator, Spotify…) above full-screen apps, so FoldDesk's Start menu and
 * taskbar panels, drawn inside FoldDesk's own full-screen window, ended up BEHIND them. With Android's
 * "Display over other apps" permission (which the person turns on, and can turn off, in Android's settings),
 * those panels are shown in a separate overlay window over FoldDesk's desktop area instead, which Android places
 * above pop-ups. Without the permission, everything is drawn inline exactly as before.
 *
 * The overlay covers only the desktop area (never the taskbar or status bar), exists only while a panel is open,
 * and closes on Back / Escape or a tap outside the panel.
 */
data class AboveAppsState(val enabled: Boolean = false, val deskOnScreen: IntRect? = null)

val LocalAboveApps = staticCompositionLocalOf { AboveAppsState() }

object AboveApps {
    fun allowed(context: Context): Boolean = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

    /** Opens Android's "Display over other apps" page for FoldDesk. */
    fun openSettings(context: Context): Boolean {
        val tries = listOf(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        )
        return tries.any { i -> runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }
}

/**
 * Shows [content] above pop-up apps when allowed, otherwise in place. [content] is laid out in a box the size of
 * the desktop area either way, so `Modifier.align(...)` in it works the same in both cases.
 */
@Composable
fun BoxScope.AboveAppsOrInline(onDismiss: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val state = LocalAboveApps.current
    val rect = state.deskOnScreen
    if (state.enabled && rect != null && rect.width > 0 && rect.height > 0) {
        AboveAppsWindow(rect, onDismiss, content)
    } else {
        content(this)
    }
}

@Composable
fun AboveAppsWindow(rect: IntRect, onDismiss: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val view = LocalView.current
    val parent = rememberCompositionContext()
    val currentContent by rememberUpdatedState(content)
    val currentDismiss by rememberUpdatedState(onDismiss)
    DisposableEffect(rect) {
        val ctx = view.context
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val container = object : FrameLayout(ctx) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if ((event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE)) {
                    if (event.action == KeyEvent.ACTION_UP) currentDismiss()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        container.setViewTreeLifecycleOwner(view.findViewTreeLifecycleOwner())
        container.setViewTreeViewModelStoreOwner(view.findViewTreeViewModelStoreOwner())
        container.setViewTreeSavedStateRegistryOwner(view.findViewTreeSavedStateRegistryOwner())
        val compose = ComposeView(ctx).apply {
            setParentCompositionContext(parent)
            setContent { Box(Modifier.fillMaxSize()) { currentContent(this) } }
        }
        container.addView(compose, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val lp = WindowManager.LayoutParams(
            rect.width, rect.height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = rect.left
            y = rect.top
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            title = "FoldDesk menus"
        }
        val added = runCatching { wm.addView(container, lp) }.isSuccess
        if (!added) {
            // Permission revoked a moment ago, or the system refused: close the panel rather than show nothing.
            compose.disposeComposition()
            currentDismiss()
        }
        onDispose {
            if (added) runCatching { wm.removeViewImmediate(container) }
            compose.disposeComposition()
        }
    }
}

/** Settings › Taskbar: explains the option and opens Android's page to turn it on or off. */
@Composable
fun AboveAppsSetting() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val on = LocalAboveApps.current.enabled
    androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
        androidx.compose.material3.Text("Show Start and taskbar menus above pop-up apps",
            style = androidx.compose.material3.MaterialTheme.typography.bodyLarge)
        androidx.compose.material3.Text(
            if (on) "On. Start, the ^ apps panel, notifications and Quick settings open above pop-up apps like Calculator or Spotify."
            else "Off. Android keeps pop-up apps above FoldDesk, so Start and taskbar menus can open behind them. " +
                "Turn on \"Display over other apps\" for FoldDesk to show them on top. FoldDesk uses it only while one of these " +
                "menus is open, only over its desktop area, and you can turn it off again any time.",
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
        )
        androidx.compose.material3.OutlinedButton(onClick = { AboveApps.openSettings(context) }) {
            androidx.compose.material3.Text(if (on) "Turn off in Android settings" else "Turn on in Android settings")
        }
    }
}
