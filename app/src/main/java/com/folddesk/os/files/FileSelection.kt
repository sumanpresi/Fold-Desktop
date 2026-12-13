package com.folddesk.os.files

/**
 * How clicks select files, as in Windows File Explorer. Pure, so it is unit-tested.
 *  - click: just this item
 *  - Ctrl+click: add or remove this item
 *  - Shift+click: everything from the last clicked item (the anchor) to this one; with Ctrl, added to the selection
 *  - tick (check box, or a tap in selection mode): add or remove this item
 */
data class FileSelection(val keys: Set<String> = emptySet(), val anchor: String? = null) {
    fun click(key: String, ordered: List<String>, ctrl: Boolean = false, shift: Boolean = false): FileSelection {
        val a = anchor
        if (shift && a != null) {
            val from = ordered.indexOf(a)
            val to = ordered.indexOf(key)
            if (from >= 0 && to >= 0) {
                val range = ordered.subList(minOf(from, to), maxOf(from, to) + 1).toSet()
                return copy(keys = if (ctrl) keys + range else range)
            }
        }
        if (ctrl) return tick(key)
        return FileSelection(setOf(key), key)
    }

    fun tick(key: String): FileSelection = FileSelection(if (key in keys) keys - key else keys + key, key)

    fun selectAll(ordered: List<String>): FileSelection = FileSelection(ordered.toSet(), ordered.firstOrNull())

    /** Drops keys that are no longer shown (after a search, delete or reload). */
    fun keepOnly(ordered: List<String>): FileSelection {
        val shown = ordered.toSet()
        val kept = keys.filterTo(LinkedHashSet()) { it in shown }
        return if (kept.size == keys.size && (anchor == null || anchor in shown)) this
        else FileSelection(kept, anchor?.takeIf { it in shown })
    }

    companion object {
        val NONE = FileSelection()
    }
}
