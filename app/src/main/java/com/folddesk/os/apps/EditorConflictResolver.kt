package com.folddesk.os.apps

import com.folddesk.os.storage.EditorDocumentEntity

enum class OpenSafAction {
    CREATE_FRESH_FROM_DISK,
    LOAD_EXISTING_IN_SYNC,
    PROMPT_DRAFT_CONFLICT
}

enum class MultiWindowSyncAction {
    NO_CHANGE,
    AUTO_PULL_LATEST,
    PROMPT_CONCURRENT_CONFLICT
}

object EditorConflictResolver {
    fun evaluateSafOpen(
        existingDraft: EditorDocumentEntity?,
        diskContent: String
    ): OpenSafAction {
        if (existingDraft == null) return OpenSafAction.CREATE_FRESH_FROM_DISK
        if (existingDraft.content == diskContent && !existingDraft.hasUnsavedChanges) {
            return OpenSafAction.LOAD_EXISTING_IN_SYNC
        }
        return if (existingDraft.hasUnsavedChanges || existingDraft.content != diskContent) {
            OpenSafAction.PROMPT_DRAFT_CONFLICT
        } else {
            OpenSafAction.LOAD_EXISTING_IN_SYNC
        }
    }

    fun evaluateExternalRevision(
        localRevision: Long,
        incomingRevision: Long,
        localBufferDirty: Boolean,
        localContent: String,
        incomingContent: String
    ): MultiWindowSyncAction {
        if (incomingRevision <= localRevision) return MultiWindowSyncAction.NO_CHANGE
        if (localContent == incomingContent) return MultiWindowSyncAction.AUTO_PULL_LATEST
        return if (localBufferDirty) {
            MultiWindowSyncAction.PROMPT_CONCURRENT_CONFLICT
        } else {
            MultiWindowSyncAction.AUTO_PULL_LATEST
        }
    }
}
