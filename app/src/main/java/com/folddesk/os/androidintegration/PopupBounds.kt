package com.folddesk.os.androidintegration

/** A screen rectangle in pixels (pure, so the pop-up geometry is unit-tested without Android). */
data class PxBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Where FoldDesk asks Android to put an app's pop-up window: inside FoldDesk's desktop area (below the status
 * bar, above the taskbar), never over the taskbar. Android/One UI may still adjust it: an app can only suggest
 * a window's size and place when it opens it ("launch bounds"), it can't control another app's window later.
 */
object PopupBounds {
    /** Normal pop-up: about 60 % x 70 % of the desktop area, centred in it. */
    fun default(area: PxBox): PxBox {
        val w = (area.width * 0.6f).toInt().coerceAtLeast(1)
        val h = (area.height * 0.7f).toInt().coerceAtLeast(1)
        val l = area.left + (area.width - w) / 2
        val t = area.top + (area.height - h) / 2
        return PxBox(l, t, l + w, t + h)
    }

    /** "Fill desktop": the whole desktop area with a small gap, so the taskbar stays visible and usable. */
    fun fill(area: PxBox, gapPx: Int): PxBox {
        val g = gapPx.coerceIn(0, minOf(area.width, area.height) / 4)
        return PxBox(area.left + g, area.top + g, area.right - g, area.bottom - g)
    }

    /**
     * "Left half" / "Right half" (Taskbar's half-screen presets): one side of the desktop area with a small gap.
     * When the fold is half-open (a separating vertical hinge inside the area, [hingeLeft]..[hingeRight] in screen
     * px), the split follows the hinge so the window never sits across the crease.
     */
    fun half(area: PxBox, left: Boolean, gapPx: Int, hingeLeft: Int? = null, hingeRight: Int? = null): PxBox {
        val g = gapPx.coerceIn(0, minOf(area.width, area.height) / 8)
        val hingeInside = hingeLeft != null && hingeRight != null && hingeRight >= hingeLeft &&
            hingeLeft > area.left + area.width / 5 && hingeRight < area.right - area.width / 5
        val splitL = if (hingeInside) hingeLeft!! else area.left + area.width / 2
        val splitR = if (hingeInside) hingeRight!! else splitL
        val box = if (left) PxBox(area.left + g, area.top + g, splitL - g / 2, area.bottom - g)
        else PxBox(splitR + g / 2, area.top + g, area.right - g, area.bottom - g)
        return if (box.width < 1 || box.height < 1) default(area) else box
    }

    /**
     * "Phone size": a portrait phone-shaped window (about 400 x 820 dp, ratio ~1 : 2.05) for apps that only look
     * right in portrait, centred in the desktop area and shrunk to fit it.
     */
    fun phone(area: PxBox, density: Float): PxBox {
        val d = density.coerceAtLeast(0.5f)
        val maxH = (area.height * 0.94f).toInt().coerceAtLeast(1)
        val h = minOf((820 * d).toInt(), maxH).coerceAtLeast(1)
        val w = minOf((h / 2.05f).toInt(), (area.width * 0.94f).toInt()).coerceAtLeast(1)
        val l = area.left + (area.width - w) / 2
        val t = area.top + (area.height - h) / 2
        return PxBox(l, t, l + w, t + h)
    }

    /** Desktop area from the screen size when FoldDesk hasn't measured it yet (top bar / taskbar estimates). */
    fun fallbackArea(screenW: Int, screenH: Int, density: Float): PxBox =
        PxBox(0, (52 * density).toInt(), screenW, (screenH - (60 * density).toInt()).coerceAtLeast((52 * density).toInt() + 1))
}

/** Window-size presets offered in an Android app's taskbar menu (after farmerbb/Taskbar's launch presets). */
enum class PopupPreset(val label: String, val verb: String) {
    LEFT_HALF("Left half", "put it on the left half"),
    RIGHT_HALF("Right half", "put it on the right half"),
    PHONE("Phone size", "show it phone-sized")
}
