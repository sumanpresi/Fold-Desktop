package com.folddesk.os

import com.folddesk.os.apps.EditorConflictResolver
import com.folddesk.os.apps.MultiWindowSyncAction
import com.folddesk.os.apps.OpenSafAction
import com.folddesk.os.storage.EditorDocumentEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class EditorProtectionTest {

    @Test
    fun reopeningSafFileDoesNotOverwriteUnsavedLocalDraft() {
        val localDraft = EditorDocumentEntity(
            id = "saf_123",
            title = "FieldNotes.md",
            content = "Updated local edits not yet exported",
            linkedUri = "content://provider/doc/123",
            hasUnsavedChanges = true,
            revision = 4L
        )
        val action = EditorConflictResolver.evaluateSafOpen(localDraft, "Older content on disk")
        assertEquals(OpenSafAction.PROMPT_DRAFT_CONFLICT, action)
    }

    @Test
    fun reopeningCleanInSyncSafFileLoadsDirectly() {
        val synced = EditorDocumentEntity(
            id = "saf_123",
            title = "FieldNotes.md",
            content = "Identical text",
            linkedUri = "content://provider/doc/123",
            hasUnsavedChanges = false,
            revision = 2L
        )
        assertEquals(
            OpenSafAction.LOAD_EXISTING_IN_SYNC,
            EditorConflictResolver.evaluateSafOpen(synced, "Identical text")
        )
        assertEquals(
            OpenSafAction.CREATE_FRESH_FROM_DISK,
            EditorConflictResolver.evaluateSafOpen(null, "Fresh file")
        )
    }

    @Test
    fun simultaneousEditingInTwoWindowsDetectsConflictWhenDirtyAndAutoPullsWhenClean() {
        assertEquals(
            MultiWindowSyncAction.AUTO_PULL_LATEST,
            EditorConflictResolver.evaluateExternalRevision(
                localRevision = 2L,
                incomingRevision = 3L,
                localBufferDirty = false,
                localContent = "v2",
                incomingContent = "v3"
            )
        )
        assertEquals(
            MultiWindowSyncAction.PROMPT_CONCURRENT_CONFLICT,
            EditorConflictResolver.evaluateExternalRevision(
                localRevision = 2L,
                incomingRevision = 3L,
                localBufferDirty = true,
                localContent = "v2 + local typing",
                incomingContent = "v3 from window B"
            )
        )
    }
}
