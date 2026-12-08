package com.folddesk.os.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What goes to the automatic Google (Android) backup: only the desktop list (names, icons on each desktop,
 * layout, wallpaper preset), written here as a small JSON file, plus FoldDesk's settings (DataStore).
 *
 * The database itself (notes, documents, clipboard history, browser history, tasks, calendar) is NOT sent
 * to the cloud. It stays on the phone and only leaves it in a backup file the user saves themselves.
 */
object DesktopCloudSnapshot {
    const val DIR = "cloud_backup"
    private const val FILE = "desktops.json"

    /** Set at app start, before the database is opened: true when this install has no database yet. */
    @Volatile var databaseWasMissingAtStart: Boolean = false

    private fun file(ctx: Context) = File(File(ctx.filesDir, DIR), FILE)

    fun markStart(ctx: Context) {
        databaseWasMissingAtStart = !ctx.getDatabasePath("folddesk_os.db").exists()
    }

    fun toJson(workspaces: List<WorkspaceEntity>): String = JSONArray().apply {
        workspaces.forEach { w ->
            put(
                JSONObject()
                    .put("id", w.id)
                    .put("name", w.name)
                    .put("description", w.description)
                    .put("shortcutsJson", w.shortcutsJson)
                    .put("layoutMode", w.layoutMode)
                    .put("isBuiltIn", w.isBuiltIn)
                    .put("splitRatio", w.splitRatio.toDouble())
                    .put("pinnedAppsJson", w.pinnedAppsJson)
                    .put("uiScale", w.uiScale.toDouble())
                    .put("wallpaperPreset", w.wallpaperPreset)
            )
        }
    }.toString()

    fun fromJson(json: String): List<WorkspaceEntity> {
        val arr = JSONArray(json)
        return (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val o = arr.getJSONObject(i)
                WorkspaceEntity(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    description = o.optString("description", ""),
                    shortcutsJson = o.optString("shortcutsJson", "[]"),
                    layoutMode = o.optString("layoutMode", "FREEFORM"),
                    isBuiltIn = o.optBoolean("isBuiltIn", false),
                    splitRatio = o.optDouble("splitRatio", 0.5).toFloat(),
                    pinnedAppsJson = o.optString("pinnedAppsJson", "[]"),
                    uiScale = o.optDouble("uiScale", 1.0).toFloat(),
                    wallpaperPreset = o.optString("wallpaperPreset", "deep_slate")
                )
            }.getOrNull()
        }
    }

    fun write(ctx: Context, workspaces: List<WorkspaceEntity>) {
        runCatching {
            val f = file(ctx)
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, "$FILE.tmp")
            tmp.writeText(toJson(workspaces))
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }

    /**
     * After a reinstall, Android restores this file but not the database. Rebuild the desktops from it once,
     * only when the database did not exist at start (so it never overwrites real data).
     */
    suspend fun restoreIfNeeded(ctx: Context, dao: WorkspaceDao): Int {
        if (!databaseWasMissingAtStart) return 0
        databaseWasMissingAtStart = false
        val f = file(ctx)
        if (!f.exists()) return 0
        val list = runCatching { fromJson(f.readText()) }.getOrDefault(emptyList())
        list.forEach { dao.upsert(it) }
        return list.size
    }
}
