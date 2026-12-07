package com.folddesk.os.storage

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "workspaces")
data class WorkspaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val shortcutsJson: String,
    val layoutMode: String,
    val isBuiltIn: Boolean = false,
    val activePage: Int = 0,
    val splitRatio: Float = 0.5f,
    val pinnedAppsJson: String = "[\"FILE_MANAGER\",\"TEXT_EDITOR\",\"WEB_BROWSER\",\"NOTES\",\"CALCULATOR\"]",
    val uiScale: Float = 1.0f,
    val wallpaperPreset: String = "deep_slate",
    val customWallpaperUri: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_windows")
data class SavedWindowEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val appType: String,
    val title: String,
    val xDp: Float,
    val yDp: Float,
    val widthDp: Float,
    val heightDp: Float,
    val restoreXDp: Float? = null,
    val restoreYDp: Float? = null,
    val restoreWidthDp: Float? = null,
    val restoreHeightDp: Float? = null,
    val pageIndex: Int = 0,
    val zIndex: Int,
    val isMinimized: Boolean,
    val isMaximized: Boolean,
    val payloadJson: String
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val tag: String = "General",
    val revision: Long = 1L,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val isDone: Boolean = false,
    val priority: Int = 1,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "calendar_events")
data class CalendarEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val title: String,
    val timeLabel: String = "",
    val notes: String = ""
)

@Entity(tableName = "clipboard_items")
data class ClipboardItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "browser_history")
data class BrowserHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_web_apps")
data class CustomWebAppEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val url: String,
    val iconLabel: String,
    val desktopMode: Boolean = true,
    val preferExternalBrowser: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "editor_documents")
data class EditorDocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val content: String,
    val isMarkdown: Boolean = true,
    val linkedUri: String? = null,
    val hasUnsavedChanges: Boolean = false,
    val lastSyncedDiskHash: Int = 0,
    val revision: Long = 1L,
    val updatedAt: Long = System.currentTimeMillis()
)
