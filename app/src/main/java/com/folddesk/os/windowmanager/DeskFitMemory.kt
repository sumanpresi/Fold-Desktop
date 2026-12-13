package com.folddesk.os.windowmanager

/**
 * Remembers the size and place a free-form window had before the desktop got smaller (the on-screen keyboard
 * opening, FoldDesk sharing the screen with another app, the cover screen), so the window gets them back when
 * the room returns instead of staying squeezed.
 *
 * A window is only restored if nobody moved or resized it in between: if its rect is no longer the one this
 * class fitted it to, the person changed it, and the new rect is what counts from then on.
 */
class DeskFitMemory {
    private val intended = mutableMapOf<String, WindowRectDp>()
    private val fittedTo = mutableMapOf<String, WindowRectDp>()

    fun fit(
        windows: List<DesktopWindow>,
        deskWidthDp: Float,
        deskHeightDp: Float,
        clamp: (List<DesktopWindow>, Float, Float) -> List<DesktopWindow>
    ): List<DesktopWindow> {
        if (deskWidthDp <= 0f || deskHeightDp <= 0f) return windows
        val ids = windows.map { it.id }.toSet()
        intended.keys.retainAll(ids)
        fittedTo.keys.retainAll(ids)
        val wanted = windows.map { w ->
            val saved = intended[w.id]
            if (saved != null && !w.isMaximized && fittedTo[w.id] == w.rect) w.copy(rect = saved) else w
        }
        val out = clamp(wanted, deskWidthDp, deskHeightDp)
        out.forEachIndexed { i, w ->
            val want = wanted.getOrNull(i)
            if (want == null || want.id != w.id || w.isMaximized || want.rect == w.rect) {
                intended.remove(w.id); fittedTo.remove(w.id)
            } else {
                intended[w.id] = want.rect
                fittedTo[w.id] = w.rect
            }
        }
        return out
    }

    fun forget() { intended.clear(); fittedTo.clear() }
}
