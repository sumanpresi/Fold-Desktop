package com.folddesk.os.windowmanager

/**
 * The size and place each app's window had when it was last closed, as on Windows, so it reopens the same way.
 * Keyed by app (a web app by its name). Pure, so it is unit-tested; the view model saves [encode] to disk.
 */
class WindowSizeMemory(private val maxEntries: Int = 60) {
    data class Saved(val rect: WindowRectDp, val maximized: Boolean)

    private val entries = LinkedHashMap<String, Saved>()

    fun remember(key: String, window: DesktopWindow) {
        // A maximized window reopens maximized, and "Restore" brings back its normal size.
        val rect = if (window.isMaximized) window.restoreRect ?: return rememberOnlyMax(key) else window.rect
        if (!rect.width.isFinite() || !rect.height.isFinite() || rect.width <= 0f || rect.height <= 0f) return
        entries.remove(key)
        entries[key] = Saved(rect, window.isMaximized)
        while (entries.size > maxEntries) entries.remove(entries.keys.first())
    }

    private fun rememberOnlyMax(key: String) {
        val old = entries[key] ?: return
        entries[key] = old.copy(maximized = true)
    }

    fun recall(key: String): Saved? = entries[key]

    /**
     * Gives a newly opened [created] window its remembered size and place. If another window of the same app is
     * already at that place, the new one is shifted a little so both stay visible (Windows cascades the same way).
     * The result is kept inside the desk.
     */
    fun applyTo(
        created: DesktopWindow,
        key: String,
        others: List<DesktopWindow>,
        deskWidthDp: Float,
        deskHeightDp: Float,
        clamp: (List<DesktopWindow>, Float, Float) -> List<DesktopWindow>
    ): DesktopWindow {
        val saved = recall(key) ?: return created
        var r = saved.rect
        var guard = 0
        while (guard++ < 10 && others.any { !it.isMinimized && it.appType == created.appType &&
                kotlin.math.abs(it.rect.x - r.x) < 4f && kotlin.math.abs(it.rect.y - r.y) < 4f }) {
            r = r.copy(x = r.x + 28f, y = r.y + 28f)
        }
        val placed = if (saved.maximized) created.copy(rect = r, restoreRect = r, isMaximized = true)
        else created.copy(rect = r, isMaximized = false, restoreRect = null)
        val clamped = clamp(listOf(placed), deskWidthDp, deskHeightDp).first()
        return if (clamped.isMaximized) clamped.copy(restoreRect = clamp(listOf(placed.copy(isMaximized = false)), deskWidthDp, deskHeightDp).first().rect)
        else clamped
    }

    fun encode(): String = entries.entries.joinToString("\n") { (k, v) ->
        listOf(k.replace("\n", " ").replace("\t", " "), v.rect.x, v.rect.y, v.rect.width, v.rect.height, if (v.maximized) 1 else 0).joinToString("\t")
    }

    fun decode(text: String?) {
        entries.clear()
        text.orEmpty().lineSequence().forEach { line ->
            val p = line.split('\t')
            if (p.size != 6) return@forEach
            val nums = p.subList(1, 5).map { it.toFloatOrNull() ?: return@forEach }
            if (nums.any { !it.isFinite() } || nums[2] <= 0f || nums[3] <= 0f) return@forEach
            entries[p[0]] = Saved(WindowRectDp(nums[0], nums[1], nums[2], nums[3]), p[5] == "1")
        }
    }

    companion object {
        fun keyFor(appType: InternalAppType, customTitle: String?): String =
            if (appType == InternalAppType.CUSTOM_WEB_APP) "web:${customTitle.orEmpty()}" else appType.name
    }
}
