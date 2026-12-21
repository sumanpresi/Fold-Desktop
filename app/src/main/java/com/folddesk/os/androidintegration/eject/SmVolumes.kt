package com.folddesk.os.androidintegration.eject

/**
 * Reads the output of Android's "sm list-volumes public" (one volume per line: id, state, fsUuid,
 * for example "public:8,1 mounted 1A2B-3C4D"). Pure Kotlin, so it is unit-tested.
 * Ported from FoldFiles (eject/SmVolumes.java).
 */
object SmVolumes {

    /** The volume id ("public:8,1") of the drive whose file-system UUID is [uuid], or null. */
    fun findId(listOutput: String?, uuid: String?): String? {
        if (listOutput == null || uuid.isNullOrEmpty()) return null
        return listOutput.lineSequence()
            .map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { p -> p.size >= 3 && p[0].startsWith("public:") && p[2].equals(uuid, ignoreCase = true) }
            ?.get(0)
    }

    /** The state ("mounted", "unmounted", "ejecting"...) of volume [id], or null when it is not listed. */
    fun stateOf(listOutput: String?, id: String?): String? {
        if (listOutput == null || id == null) return null
        return listOutput.lineSequence()
            .map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { p -> p.size >= 2 && p[0] == id }
            ?.get(1)
    }

    /** Is the drive no longer mounted (unmounted, being ejected, or gone)? */
    fun isOff(state: String?): Boolean =
        state == null || !(state == "mounted" || state == "mounted_read_only" || state == "checking")

    /**
     * Unmounts the drive with file-system UUID [uuid] using Android's "sm" command, run by [run] (inside Shizuku,
     * or over FoldDesk's own ADB connection). "ok" when Android reports it off, else "notfound" or "failed:<why>".
     */
    fun unmountWith(uuid: String?, run: (List<String>) -> String): String {
        val list = listOf("sm", "list-volumes", "public")
        val id = findId(run(list), uuid) ?: return "notfound"
        val out = run(listOf("sm", "unmount", id))
        repeat(20) { // Android unmounts in the background: check for up to 10 s
            if (isOff(stateOf(run(list), id))) return "ok"
            Thread.sleep(500)
        }
        val why = out.trim()
        return "failed:" + when {
            why.isEmpty() -> "still mounted"
            why.length > 120 -> why.substring(0, 120)
            else -> why
        }
    }
}
