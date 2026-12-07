package com.folddesk.os.apps

import com.folddesk.os.storage.EditorDocumentDao
import com.folddesk.os.storage.EditorDocumentEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class SaveStatusKind {
    SAVED,
    SAVING,
    UNSAVED,
    CONFLICT,
    FAILED
}

data class EditorSaveStatus(
    val kind: SaveStatusKind,
    val detail: String = ""
)

sealed class DocumentSaveResult {
    data class Saved(val entity: EditorDocumentEntity, val savedGeneration: Long) : DocumentSaveResult()
    data class Conflict(val latestRemote: EditorDocumentEntity) : DocumentSaveResult()
    data class Failure(val reason: String) : DocumentSaveResult()
}

/**
 * Pure JVM-testable dirty-generation tracker (fixes B04).
 *
 * Guarantees:
 * - Edits made during an ongoing save increment `editGeneration`, so when an older save finishes
 *   (`savedGeneration < editGeneration`), the document stays UNSAVED rather than falsely clearing dirty state.
 * - Failed database writes NEVER clear `isDirty`.
 */
class EditorDirtyTracker(initialRevision: Long = 1L) {
    var baseRevision: Long = initialRevision
        private set
    var editGeneration: Long = 0L
        private set
    var lastSavedGeneration: Long = 0L
        private set
    var saveInFlight: Boolean = false
        private set
    var lastError: String? = null
        private set
    var hasConflict: Boolean = false
        private set

    val isDirty: Boolean
        get() = editGeneration > lastSavedGeneration

    fun resetLoaded(revision: Long) {
        baseRevision = revision
        editGeneration = 0L
        lastSavedGeneration = 0L
        saveInFlight = false
        lastError = null
        hasConflict = false
    }

    fun onUserEdit(): Long {
        editGeneration += 1L
        lastError = null
        return editGeneration
    }

    fun beginSave(): Long {
        saveInFlight = true
        lastError = null
        return editGeneration
    }

    fun onSaveResult(result: DocumentSaveResult): EditorSaveStatus {
        saveInFlight = false
        return when (result) {
            is DocumentSaveResult.Saved -> {
                baseRevision = result.entity.revision
                lastSavedGeneration = maxOf(lastSavedGeneration, result.savedGeneration)
                hasConflict = false
                lastError = null
                if (isDirty) {
                    EditorSaveStatus(SaveStatusKind.UNSAVED, "Additional edits pending save")
                } else {
                    EditorSaveStatus(SaveStatusKind.SAVED, "Saved (Rev ${result.entity.revision})")
                }
            }
            is DocumentSaveResult.Conflict -> {
                hasConflict = true
                EditorSaveStatus(
                    SaveStatusKind.CONFLICT,
                    "Conflict: document updated to Rev ${result.latestRemote.revision} elsewhere"
                )
            }
            is DocumentSaveResult.Failure -> {
                lastError = result.reason
                // Critically: lastSavedGeneration is NOT updated, so isDirty stays TRUE!
                EditorSaveStatus(SaveStatusKind.FAILED, "Save failed: ${result.reason}")
            }
        }
    }
}

/**
 * Coordinates atomic, per-document serialized optimistic-lock saves (fixes B03).
 */
class EditorSaveCoordinator(
    private val dao: EditorDocumentDao
) {
    private val docLocks = ConcurrentHashMap<String, Mutex>()

    private fun lockFor(docId: String): Mutex =
        docLocks.computeIfAbsent(docId) { Mutex() }

    suspend fun saveDocumentAtomically(
        draft: EditorDocumentEntity,
        expectedRevision: Long?,
        editGeneration: Long
    ): DocumentSaveResult = lockFor(draft.id).withLock {
        try {
            val rowsAffected = dao.saveWithOptimisticLock(draft, expectedRevision)
            if (rowsAffected == 1) {
                val persisted = dao.getById(draft.id)
                    ?: draft.copy(revision = (expectedRevision ?: 0L) + 1L)
                DocumentSaveResult.Saved(persisted, editGeneration)
            } else {
                val remote = dao.getById(draft.id)
                if (remote != null) {
                    DocumentSaveResult.Conflict(remote)
                } else {
                    DocumentSaveResult.Failure("Document no longer exists in database.")
                }
            }
        } catch (e: Exception) {
            DocumentSaveResult.Failure(e.message ?: "Storage write error")
        }
    }

    suspend fun createRecoveryCopy(
        title: String,
        content: String,
        isMarkdown: Boolean
    ): DocumentSaveResult {
        val copyId = "recovery_${UUID.randomUUID().toString().take(8)}"
        val copyTitle = if (title.endsWith(".md")) {
            title.removeSuffix(".md") + " (conflict copy).md"
        } else {
            "$title (conflict copy)"
        }
        val copyDoc = EditorDocumentEntity(
            id = copyId,
            title = copyTitle,
            content = content,
            isMarkdown = isMarkdown,
            linkedUri = null,
            hasUnsavedChanges = true,
            revision = 1L,
            updatedAt = System.currentTimeMillis()
        )
        return saveDocumentAtomically(copyDoc, expectedRevision = null, editGeneration = 1L)
    }
}
