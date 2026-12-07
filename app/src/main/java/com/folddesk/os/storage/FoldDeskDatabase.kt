package com.folddesk.os.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Pure SQL migration script repository so unit tests can also validate v1.0 & v1.1 upgrade DDL.
 */
object DatabaseMigrationSql {
    val V1_TO_V2: List<String> = listOf(
        "ALTER TABLE saved_windows ADD COLUMN restoreXDp REAL",
        "ALTER TABLE saved_windows ADD COLUMN restoreYDp REAL",
        "ALTER TABLE saved_windows ADD COLUMN restoreWidthDp REAL",
        "ALTER TABLE saved_windows ADD COLUMN restoreHeightDp REAL",
        "ALTER TABLE saved_windows ADD COLUMN pageIndex INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE editor_documents ADD COLUMN hasUnsavedChanges INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE editor_documents ADD COLUMN lastSyncedDiskHash INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE editor_documents ADD COLUMN revision INTEGER NOT NULL DEFAULT 1"
    )

    val V2_TO_V3: List<String> = listOf(
        "ALTER TABLE workspaces ADD COLUMN activePage INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE workspaces ADD COLUMN splitRatio REAL NOT NULL DEFAULT 0.5",
        "ALTER TABLE workspaces ADD COLUMN pinnedAppsJson TEXT NOT NULL DEFAULT '[\"FILE_MANAGER\",\"TEXT_EDITOR\",\"WEB_BROWSER\",\"NOTES\",\"CALCULATOR\"]'",
        "ALTER TABLE workspaces ADD COLUMN uiScale REAL NOT NULL DEFAULT 1.0",
        "ALTER TABLE workspaces ADD COLUMN wallpaperPreset TEXT NOT NULL DEFAULT 'deep_slate'",
        "ALTER TABLE workspaces ADD COLUMN customWallpaperUri TEXT",
        "ALTER TABLE notes ADD COLUMN revision INTEGER NOT NULL DEFAULT 1"
    )
}

@Database(
    entities = [
        WorkspaceEntity::class,
        SavedWindowEntity::class,
        NoteEntity::class,
        TaskEntity::class,
        CalendarEventEntity::class,
        ClipboardItemEntity::class,
        BookmarkEntity::class,
        BrowserHistoryEntity::class,
        CustomWebAppEntity::class,
        EditorDocumentEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class FoldDeskDatabase : RoomDatabase() {
    abstract fun workspaceDao(): WorkspaceDao
    abstract fun savedWindowDao(): SavedWindowDao
    abstract fun noteDao(): NoteDao
    abstract fun taskDao(): TaskDao
    abstract fun calendarEventDao(): CalendarEventDao
    abstract fun clipboardDao(): ClipboardDao
    abstract fun browserDao(): BrowserDao
    abstract fun customWebAppDao(): CustomWebAppDao
    abstract fun editorDocumentDao(): EditorDocumentDao

    companion object {
        @Volatile
        private var INSTANCE: FoldDeskDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                DatabaseMigrationSql.V1_TO_V2.forEach { db.execSQL(it) }
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                DatabaseMigrationSql.V2_TO_V3.forEach { db.execSQL(it) }
            }
        }

        val MIGRATION_1_3 = object : Migration(1, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                DatabaseMigrationSql.V1_TO_V2.forEach { db.execSQL(it) }
                DatabaseMigrationSql.V2_TO_V3.forEach { db.execSQL(it) }
            }
        }

        fun getInstance(context: Context): FoldDeskDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FoldDeskDatabase::class.java,
                    "folddesk_os.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_1_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
