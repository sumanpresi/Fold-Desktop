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

    /** Desktop area from the screen size when FoldDesk hasn't measured it yet (top bar / taskbar estimates). */
    fun fallbackArea(screenW: Int, screenH: Int, density: Float): PxBox =
        PxBox(0, (52 * density).toInt(), screenW, (screenH - (60 * density).toInt()).coerceAtLeast((52 * density).toInt() + 1))
}
