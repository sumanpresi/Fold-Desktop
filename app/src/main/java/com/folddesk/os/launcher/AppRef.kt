package com.folddesk.os.launcher

import com.folddesk.os.windowmanager.InternalAppType

/**
 * A launchable item: either a built-in FoldDesk tool or an installed Android app.
 * Stored as text: "tool:NOTES" or "pkg:com.example.app". Bare names like "NOTES" (older saves) read as tools.
 */
sealed class AppRef {
    abstract val key: String

    data class Tool(val type: InternalAppType) : AppRef() {
        override val key: String get() = "tool:${type.name}"
    }

    data class Android(val packageName: String) : AppRef() {
        override val key: String get() = "pkg:$packageName"
    }

    companion object {
        fun parse(raw: String): AppRef? {
            val s = raw.trim()
            if (s.isEmpty()) return null
            return when {
                s.startsWith("pkg:") -> s.removePrefix("pkg:").takeIf { it.isNotBlank() }?.let { Android(it) }
                s.startsWith("tool:") -> toolOrNull(s.removePrefix("tool:"))
                else -> toolOrNull(s)
            }
        }

        private fun toolOrNull(name: String): AppRef? =
            runCatching { InternalAppType.valueOf(name.trim()) }.getOrNull()
                ?.takeIf { it != InternalAppType.CUSTOM_WEB_APP }
                ?.let { Tool(it) }

        fun parseList(items: List<String>): List<AppRef> = items.mapNotNull { parse(it) }.distinctBy { it.key }

        fun parseCsv(csv: String): List<AppRef> = parseList(csv.split(","))

        fun toCsv(refs: List<AppRef>): String = refs.distinctBy { it.key }.joinToString(",") { it.key }
    }
}

/** File categories whose opening app the user can choose. */
enum class FileCategory(val label: String, val sampleMime: String) {
    TEXT("Text & Markdown", "text/plain"),
    PDF("PDF documents", "application/pdf"),
    IMAGE("Images & photos", "image/jpeg"),
    MEDIA("Videos & music", "video/mp4"),
    SPREADSHEET("CSV & spreadsheets", "text/csv"),
    OFFICE("Word & PowerPoint", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    OTHER("Other files (ZIP, APK, KML…)", "application/zip"),
    FOLDER("Folders", "");

    companion object {
        fun forFile(name: String, mime: String?): FileCategory {
            val lower = name.lowercase()
            val m = (mime ?: "").lowercase()
            return when {
                m == "application/pdf" || lower.endsWith(".pdf") -> PDF
                m.startsWith("image/") || listOf(".png", ".jpg", ".jpeg", ".webp", ".gif", ".tif", ".tiff").any { lower.endsWith(it) } -> IMAGE
                m == "text/csv" || m.contains("spreadsheet") || m.contains("excel") ||
                    lower.endsWith(".csv") || lower.endsWith(".xlsx") || lower.endsWith(".xls") -> SPREADSHEET
                m.startsWith("video/") || m.startsWith("audio/") || MEDIA_EXT.any { lower.endsWith(it) } -> MEDIA
                m.contains("wordprocessing") || m.contains("presentation") || m.contains("msword") ||
                    lower.endsWith(".docx") || lower.endsWith(".doc") || lower.endsWith(".pptx") || lower.endsWith(".ppt") -> OFFICE
                m.startsWith("text/") || m == "application/json" || m == "application/xml" ||
                    TEXT_EXT.any { lower.endsWith(it) } -> TEXT
                // Unknown types (ZIP, APK, KML, shapefiles…) used to open as text and showed garbage.
                else -> OTHER
            }
        }
    }
}

private val MEDIA_EXT = listOf(".mp4", ".mkv", ".mov", ".3gp", ".webm", ".avi", ".mp3", ".m4a", ".aac", ".wav", ".ogg", ".flac", ".opus")
private val TEXT_EXT = listOf(".txt", ".md", ".markdown", ".log", ".json", ".xml", ".html", ".htm", ".css", ".js", ".kt", ".java",
    ".py", ".ini", ".cfg", ".conf", ".yaml", ".yml", ".tsv", ".sql", ".sh", ".bat", ".srt")

/** Where a category opens: inside FoldDesk, in a chosen Android app, the phone's own app, or ask every time. */
object DefaultHandler {
    const val BUILT_IN = "builtin"
    const val ASK = "ask"
    /** The phone's default app for the type (Gallery for photos), opened as a pop-up window over FoldDesk. */
    const val SYSTEM = "system"

    /** What a category uses until the user picks something: photos, videos and other files open in the phone's app. */
    fun defaultFor(category: FileCategory): String = when (category) {
        FileCategory.IMAGE, FileCategory.MEDIA, FileCategory.OTHER -> SYSTEM
        else -> BUILT_IN
    }

    fun parseMap(raw: String): Map<FileCategory, String> =
        raw.split(";").mapNotNull { entry ->
            val parts = entry.split("=", limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val cat = runCatching { FileCategory.valueOf(parts[0]) }.getOrNull() ?: return@mapNotNull null
            cat to parts[1]
        }.toMap()

    fun encodeMap(map: Map<FileCategory, String>): String =
        map.entries.joinToString(";") { "${it.key.name}=${it.value}" }
}
