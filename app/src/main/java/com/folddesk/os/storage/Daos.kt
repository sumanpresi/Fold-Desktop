package com.folddesk.os.storage

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkspaceDao {
    @Query("SELECT * FROM workspaces ORDER BY isBuiltIn DESC, name ASC")
    fun observeAll(): Flow<List<WorkspaceEntity>>

    @Query("SELECT * FROM workspaces")
    suspend fun getAllOnce(): List<WorkspaceEntity>

    @Query("SELECT * FROM workspaces WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): WorkspaceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(workspace: WorkspaceEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(workspaces: List<WorkspaceEntity>)

    @Query("DELETE FROM workspaces WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustom(id: String)

    @Query("DELETE FROM saved_windows WHERE workspaceId = :workspaceId")
    suspend fun clearWindowsForWorkspace(workspaceId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWindows(windows: List<SavedWindowEntity>)

    @Transaction
    suspend fun saveWorkspaceAtomically(
        workspaceId: String,
        layoutMode: String,
        activePage: Int,
        splitRatio: Float,
        pinnedAppsJson: String?,
        uiScale: Float?,
        wallpaperPreset: String?,
        customWallpaperUri: String?,
        windows: List<SavedWindowEntity>,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val existing = getById(workspaceId)
        if (existing != null) {
            upsert(
                existing.copy(
                    layoutMode = layoutMode,
                    activePage = activePage,
                    splitRatio = splitRatio,
                    pinnedAppsJson = pinnedAppsJson ?: existing.pinnedAppsJson,
                    uiScale = uiScale ?: existing.uiScale,
                    wallpaperPreset = wallpaperPreset ?: existing.wallpaperPreset,
                    // When the caller supplies the full appearance (preset given), a null photo URI means
                    // "no photo wallpaper" and must be stored, otherwise a removed photo comes back.
                    customWallpaperUri = if (wallpaperPreset != null) customWallpaperUri else existing.customWallpaperUri,
                    updatedAt = nowMs
                )
            )
        }
        clearWindowsForWorkspace(workspaceId)
        if (windows.isNotEmpty()) {
            insertWindows(windows)
        }
    }
}

@Dao
interface SavedWindowDao {
    @Query("SELECT * FROM saved_windows WHERE workspaceId = :workspaceId ORDER BY zIndex ASC")
    suspend fun getForWorkspace(workspaceId: String): List<SavedWindowEntity>

    @Query("SELECT * FROM saved_windows ORDER BY workspaceId ASC, zIndex ASC")
    suspend fun getAllSavedWindows(): List<SavedWindowEntity>

    @Query("DELETE FROM saved_windows WHERE workspaceId = :workspaceId")
    suspend fun clearWorkspace(workspaceId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(windows: List<SavedWindowEntity>)
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): NoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: NoteEntity): Long

    @Query(
        "UPDATE notes SET title = :title, content = :content, tag = :tag, " +
            "revision = :newRevision, updatedAt = :updatedAt " +
            "WHERE id = :id AND revision = :expectedRevision"
    )
    suspend fun updateIfRevisionMatches(
        id: Long,
        expectedRevision: Long,
        newRevision: Long,
        title: String,
        content: String,
        tag: String,
        updatedAt: Long
    ): Int

    @Delete
    suspend fun delete(note: NoteEntity)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY isDone ASC, priority DESC, createdAt DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: TaskEntity): Long

    @Delete
    suspend fun delete(task: TaskEntity)
}

@Dao
interface CalendarEventDao {
    @Query("SELECT * FROM calendar_events ORDER BY dateIso ASC, timeLabel ASC")
    fun observeAll(): Flow<List<CalendarEventEntity>>

    @Query("SELECT * FROM calendar_events WHERE dateIso = :dateIso ORDER BY timeLabel ASC")
    fun observeForDate(dateIso: String): Flow<List<CalendarEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(event: CalendarEventEntity): Long

    @Delete
    suspend fun delete(event: CalendarEventEntity)
}

@Dao
interface ClipboardDao {
    @Query("SELECT * FROM clipboard_items ORDER BY isPinned DESC, createdAt DESC")
    fun observeAll(): Flow<List<ClipboardItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ClipboardItemEntity): Long

    @Delete
    suspend fun delete(item: ClipboardItemEntity)
}

@Dao
interface BrowserDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeBookmarks(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Delete
    suspend fun deleteBookmark(bookmark: BookmarkEntity)

    @Query("SELECT * FROM browser_history ORDER BY visitedAt DESC LIMIT 100")
    fun observeHistory(): Flow<List<BrowserHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: BrowserHistoryEntity): Long

    @Query("DELETE FROM browser_history")
    suspend fun clearHistory()
}

@Dao
interface CustomWebAppDao {
    @Query("SELECT * FROM custom_web_apps ORDER BY name ASC")
    fun observeAll(): Flow<List<CustomWebAppEntity>>

    @Query("SELECT COUNT(*) FROM custom_web_apps")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(app: CustomWebAppEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(apps: List<CustomWebAppEntity>)

    @Delete
    suspend fun delete(app: CustomWebAppEntity)
}

@Dao
interface EditorDocumentDao {
    @Query("SELECT * FROM editor_documents ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<EditorDocumentEntity>>

    @Query("SELECT * FROM editor_documents WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): EditorDocumentEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNew(doc: EditorDocumentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(doc: EditorDocumentEntity)

    /**
     * B03 Fix: Atomic optimistic lock SQL statement.
     * Returns 1 if and only if the database still holds expectedRevision; returns 0 on concurrent drift.
     */
    @Query(
        "UPDATE editor_documents SET title = :title, content = :content, isMarkdown = :isMarkdown, " +
            "linkedUri = :linkedUri, hasUnsavedChanges = :hasUnsavedChanges, " +
            "lastSyncedDiskHash = :lastSyncedDiskHash, revision = :newRevision, updatedAt = :updatedAt " +
            "WHERE id = :id AND revision = :expectedRevision"
    )
    suspend fun updateIfRevisionMatches(
        id: String,
        expectedRevision: Long,
        newRevision: Long,
        title: String,
        content: String,
        isMarkdown: Boolean,
        linkedUri: String?,
        hasUnsavedChanges: Boolean,
        lastSyncedDiskHash: Int,
        updatedAt: Long
    ): Int

    @Transaction
    suspend fun saveWithOptimisticLock(
        doc: EditorDocumentEntity,
        expectedRevision: Long?
    ): Int {
        val current = getById(doc.id)
        if (current == null) {
            insertNew(doc.copy(revision = 1L))
            return 1
        }
        val expected = expectedRevision ?: current.revision
        return updateIfRevisionMatches(
            id = doc.id,
            expectedRevision = expected,
            newRevision = expected + 1L,
            title = doc.title,
            content = doc.content,
            isMarkdown = doc.isMarkdown,
            linkedUri = doc.linkedUri,
            hasUnsavedChanges = doc.hasUnsavedChanges,
            lastSyncedDiskHash = doc.lastSyncedDiskHash,
            updatedAt = doc.updatedAt
        )
    }

    @Delete
    suspend fun delete(doc: EditorDocumentEntity)
}
