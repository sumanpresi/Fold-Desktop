package com.folddesk.os.shell

/** Pure ordering rules for desktops (JVM-testable). */
object DesktopOrder {
    /** Saved ids first, in saved order; anything else keeps its original order after them. */
    fun <T> apply(items: List<T>, orderCsv: String, id: (T) -> String): List<T> {
        val order = orderCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (order.isEmpty()) return items
        val rank = order.withIndex().associate { it.value to it.index }
        return items.withIndex()
            .sortedWith(compareBy({ rank[id(it.value)] ?: Int.MAX_VALUE }, { it.index }))
            .map { it.value }
    }

    fun move(ids: List<String>, target: String, delta: Int): List<String> {
        val i = ids.indexOf(target)
        if (i < 0 || ids.size < 2) return ids
        val j = (i + delta).coerceIn(0, ids.size - 1)
        if (i == j) return ids
        return ids.toMutableList().apply { add(j, removeAt(i)) }
    }
}
