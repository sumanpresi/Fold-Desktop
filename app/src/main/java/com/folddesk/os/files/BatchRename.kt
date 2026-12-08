package com.folddesk.os.files

/**
 * Batch rename (ported from FoldFiles' batchRename.ts): build new names for several items from one set of rules,
 * check them all before anything changes, then rename in two steps so swaps (a→b, b→a) never collide.
 * Phone storage and USB drives ignore capital letters when comparing names, so every clash check does too.
 */
data class BatchRenameRules(
    /** New base name for every item; empty keeps each item's own name. */
    val base: String = "",
    val find: String = "",
    val replace: String = "",
    val prefix: String = "",
    val suffix: String = "",
    val numbering: Boolean = false,
    val start: Int = 1,
    val digits: Int = 2,
    val keepExtension: Boolean = true
)

enum class RenameStatus { OK, SAME, INVALID, CLASH }

data class PlannedRename(val oldName: String, val newName: String, val status: RenameStatus, val reason: String? = null)

object BatchRenamePlanner {
    private val badChars = Regex("[\\\\/:*?\"<>|]")

    fun plan(names: List<String>, otherNamesInFolder: Collection<String>, rules: BatchRenameRules): List<PlannedRename> {
        val proposed = names.mapIndexed { i, name ->
            val dot = name.lastIndexOf('.')
            val hasExt = rules.keepExtension && dot > 0
            var stem = if (hasExt) name.substring(0, dot) else name
            val ext = if (hasExt) name.substring(dot) else ""
            if (rules.base.isNotBlank()) stem = rules.base
            if (rules.find.isNotEmpty()) stem = stem.replace(rules.find, rules.replace, ignoreCase = true)
            stem = rules.prefix + stem + rules.suffix
            if (rules.numbering) stem = stem + " " + (rules.start + i).toString().padStart(rules.digits.coerceIn(1, 6), '0')
            name to (stem.trim() + ext)
        }
        val taken = otherNamesInFolder.map { it.lowercase() }.toSet() - names.map { it.lowercase() }.toSet()
        val counts = proposed.groupingBy { it.second.lowercase() }.eachCount()
        return proposed.map { (old, new) ->
            when {
                new == old -> PlannedRename(old, new, RenameStatus.SAME)
                new.isBlank() || new.startsWith(".") && new.length <= 1 -> PlannedRename(old, new, RenameStatus.INVALID, "Empty name")
                badChars.containsMatchIn(new) -> PlannedRename(old, new, RenameStatus.INVALID, "Names can't contain \\ / : * ? \" < > |")
                new.length > 255 -> PlannedRename(old, new, RenameStatus.INVALID, "Name too long")
                new.lowercase() in taken -> PlannedRename(old, new, RenameStatus.CLASH, "Another item already has this name")
                (counts[new.lowercase()] ?: 0) > 1 -> PlannedRename(old, new, RenameStatus.CLASH, "Two items would get this name")
                else -> PlannedRename(old, new, RenameStatus.OK)
            }
        }
    }
}

/** Finds files with exactly the same contents (same size first, then SHA-256), like FoldFiles' duplicate finder. */
object DuplicateFinder {
    /** Groups of files that share a size (only these need hashing). Empty files are skipped. */
    fun sameSizeGroups(files: List<SafFileItem>): List<List<SafFileItem>> =
        files.filter { it.sizeBytes > 0 }.groupBy { it.sizeBytes }.values.filter { it.size > 1 }

    /** Final groups by hash; within each, the oldest copy comes first (kept by default). */
    fun groupByHash(files: List<Pair<SafFileItem, String>>): List<List<SafFileItem>> =
        files.groupBy({ it.second }, { it.first }).values.filter { it.size > 1 }
            .map { g -> g.sortedWith(compareBy<SafFileItem> { it.lastModified }.thenBy { it.name }) }
            .sortedByDescending { it.first().sizeBytes * (it.size - 1) }
}
