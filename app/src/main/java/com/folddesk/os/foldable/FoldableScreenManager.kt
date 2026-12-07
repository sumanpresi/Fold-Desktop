package com.folddesk.os.foldable

import android.app.Activity
import android.content.res.Configuration
import android.view.InputDevice
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowMetricsCalculator
import com.folddesk.os.windowmanager.HingeGeometryDp
import com.folddesk.os.windowmanager.InputUiMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ScreenFormFactor {
    COVER_COMPACT,      // Narrow cover display (< 600dp width)
    UNFOLDED_INNER,     // Galaxy Z Fold unfolded inner display (>= 600dp width)
    DESKTOP_EXTERNAL    // Large external display / Samsung DeX (>= 960dp width)
}

enum class FoldPosture {
    FLAT,
    HALF_OPENED_BOOK,     // Vertical hinge, half-opened
    HALF_OPENED_TABLETOP, // Horizontal hinge, half-opened
    UNKNOWN
}

data class FoldableDisplayState(
    val widthDp: Float = 840f,
    val heightDp: Float = 720f,
    val isLandscape: Boolean = true,
    val formFactor: ScreenFormFactor = ScreenFormFactor.UNFOLDED_INNER,
    val posture: FoldPosture = FoldPosture.FLAT,
    val hingeGeometryDp: HingeGeometryDp? = null,
    val isDexLikely: Boolean = false,
    val hasExternalPointerOrKeyboard: Boolean = false
) {
    fun resolveEffectiveInputMode(preferred: InputUiMode): InputUiMode {
        return when (preferred) {
            InputUiMode.DESKTOP -> InputUiMode.DESKTOP
            InputUiMode.TOUCH -> InputUiMode.TOUCH
            InputUiMode.AUTO -> {
                if (isDexLikely || hasExternalPointerOrKeyboard || formFactor == ScreenFormFactor.DESKTOP_EXTERNAL) {
                    InputUiMode.DESKTOP
                } else {
                    InputUiMode.TOUCH
                }
            }
        }
    }
}

class FoldableScreenManager {

    private fun detectExternalPeripherals(): Boolean {
        return runCatching {
            InputDevice.getDeviceIds().any { id ->
                val dev = InputDevice.getDevice(id) ?: return@any false
                if (dev.isVirtual) return@any false
                val src = dev.sources
                val isMouse = (src and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE
                val isFullKb = dev.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
                isMouse || isFullKb
            }
        }.getOrDefault(false)
    }

    fun observeDisplayState(activity: Activity): Flow<FoldableDisplayState> {
        return WindowInfoTracker.getOrCreate(activity)
            .windowLayoutInfo(activity)
            .map { layoutInfo ->
                val metrics = WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(activity)
                val density = activity.resources.displayMetrics.density.coerceAtLeast(1f)
                val widthDp = metrics.bounds.width() / density
                val heightDp = metrics.bounds.height() / density
                val isLandscape = widthDp >= heightDp

                val foldingFeature = layoutInfo.displayFeatures
                    .filterIsInstance<FoldingFeature>()
                    .firstOrNull()

                val posture = when {
                    foldingFeature == null -> FoldPosture.FLAT
                    foldingFeature.state == FoldingFeature.State.FLAT -> FoldPosture.FLAT
                    foldingFeature.state == FoldingFeature.State.HALF_OPENED &&
                        foldingFeature.orientation == FoldingFeature.Orientation.VERTICAL ->
                        FoldPosture.HALF_OPENED_BOOK
                    foldingFeature.state == FoldingFeature.State.HALF_OPENED &&
                        foldingFeature.orientation == FoldingFeature.Orientation.HORIZONTAL ->
                        FoldPosture.HALF_OPENED_TABLETOP
                    else -> FoldPosture.UNKNOWN
                }

                // B01: Preserve actual FoldingFeature.isSeparating so flat non-separating displays
                // are NOT unnecessarily divided!
                val hingeGeometry = foldingFeature?.let { feature ->
                    val rect = feature.bounds
                    val leftDp = rect.left / density
                    val topDp = rect.top / density
                    val rightDp = rect.right / density
                    val bottomDp = rect.bottom / density
                    val isVertical = feature.orientation == FoldingFeature.Orientation.VERTICAL
                    val separating = feature.isSeparating ||
                        feature.state == FoldingFeature.State.HALF_OPENED

                    if (isVertical) {
                        val center = (leftDp + rightDp) / 2f
                        val half = maxOf((rightDp - leftDp) / 2f, if (separating) 6f else 0f)
                        HingeGeometryDp(
                            left = (center - half).coerceAtLeast(0f),
                            top = topDp,
                            right = (center + half).coerceAtMost(widthDp),
                            bottom = bottomDp,
                            isVertical = true,
                            isSeparating = separating
                        )
                    } else {
                        val center = (topDp + bottomDp) / 2f
                        val half = maxOf((bottomDp - topDp) / 2f, if (separating) 6f else 0f)
                        HingeGeometryDp(
                            left = leftDp,
                            top = (center - half).coerceAtLeast(0f),
                            right = rightDp,
                            bottom = (center + half).coerceAtMost(heightDp),
                            isVertical = false,
                            isSeparating = separating
                        )
                    }
                }

                val uiMode = activity.resources.configuration.uiMode
                val isDeskType = (uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_DESK
                val isDexLikely = isDeskType || (widthDp >= 1000f && foldingFeature == null)

                val formFactor = when {
                    isDexLikely || widthDp >= 960f -> ScreenFormFactor.DESKTOP_EXTERNAL
                    widthDp >= 600f -> ScreenFormFactor.UNFOLDED_INNER
                    else -> ScreenFormFactor.COVER_COMPACT
                }

                FoldableDisplayState(
                    widthDp = widthDp,
                    heightDp = heightDp,
                    isLandscape = isLandscape,
                    formFactor = formFactor,
                    posture = posture,
                    hingeGeometryDp = hingeGeometry,
                    isDexLikely = isDexLikely,
                    hasExternalPointerOrKeyboard = detectExternalPeripherals()
                )
            }
    }
}
