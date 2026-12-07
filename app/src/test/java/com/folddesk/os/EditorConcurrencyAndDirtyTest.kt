package com.folddesk.os

import com.folddesk.os.apps.DocumentSaveResult
import com.folddesk.os.apps.EditorDirtyTracker
import com.folddesk.os.apps.EditorSaveCoordinator
import com.folddesk.os.apps.SaveStatusKind
import com.folddesk.os.storage.EditorDocumentDao
import com.folddesk.os.storage.EditorDocumentEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryEditorDao(
    var failNextWriteWith: Exception? = null,
    var artificialDelayMs: Long = 0L
) : EditorDocumentDao {
    private val map = mutableMapOf<String, EditorDocumentEntity>()
    private val flow = MutableStateFlow<List<EditorDocumentEntity>>(emptyList())

    override fun observeAll(): Flow<List<EditorDocumentEntity>> = flow
    override suspend fun getById(id: String): EditorDocumentEntity? = map[id]

    override suspend fun insertNew(doc: EditorDocumentEntity) {
        if (artificialDelayMs > 0) delay(artificialDelayMs)
        failNextWriteWith?.let { failNextWriteWith = null; throw it }
        if (map.containsKey(doc.id)) throw IllegalStateException("Duplicate ID")
        map[doc.id] = doc
        flow.value = map.values.toList()
    }

    override suspend fun upsert(doc: EditorDocumentEntity) {
        if (artificialDelayMs > 0) delay(artificialDelayMs)
        failNextWriteWith?.let { failNextWriteWith = null; throw it }
        map[doc.id] = doc
        flow.value = map.values.toList()
    }

    override suspend fun updateIfRevisionMatches(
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
    ): Int {
        if (artificialDelayMs > 0) delay(artificialDelayMs)
        failNextWriteWith?.let { failNextWriteWith = null; throw it }
        val existing = map[id] ?: return 0
        if (existing.revision != expectedRevision) return 0
        map[id] = existing.copy(
            title = title,
            content = content,
            isMarkdown = isMarkdown,
            linkedUri = linkedUri,
            hasUnsavedChanges = hasUnsavedChanges,
            lastSyncedDiskHash = lastSyncedDiskHash,
            revision = newRevision,
            updatedAt = updatedAt
        )
        flow.value = map.values.toList()
        return 1
    }

    override suspend fun delete(doc: EditorDocumentEntity) {
        map.remove(doc.id)
        flow.value = map.values.toList()
    }
}

class EditorConcurrencyAndDirtyTest {

    @Test
    fun regressionB03_simultaneousSavesFromTwoWindowsProduceOneSuccessAndOneConflict() = runTest {
        val dao = InMemoryEditorDao(artificialDelayMs = 10L)
        val coordinator = EditorSaveCoordinator(dao)
        val initial = EditorDocumentEntity(id = "doc-shared", title = "Notes.md", content = "v1", revision = 1L)
        dao.insertNew(initial)

        val winA = async(Dispatchers.Default) {
            coordinator.saveDocumentAtomically(
                initial.copy(content = "Edit from Window A"),
                expectedRevision = 1L,
                editGeneration = 1L
            )
        }
        val winB = async(Dispatchers.Default) {
            coordinator.saveDocumentAtomically(
                initial.copy(content = "Edit from Window B"),
                expectedRevision = 1L,
                editGeneration = 1L
            )
        }

        val results = awaitAll(winA, winB)
        assertEquals(1, results.count { it is DocumentSaveResult.Saved })
        assertEquals(1, results.count { it is DocumentSaveResult.Conflict })

        // Verify recovery copy preserves losing window's edits without overwriting winner
        val copyRes = coordinator.createRecoveryCopy("Notes.md", "Edit from losing window", true)
        assertTrue(copyRes is DocumentSaveResult.Saved)
        assertEquals(2, dao.observeAll().let { (it as MutableStateFlow).value.size })
    }

    @Test
    fun regressionB04_failedDatabaseWriteNeverClearsDirtyState() = runTest {
        val dao = InMemoryEditorDao()
        val coordinator = EditorSaveCoordinator(dao)
        val doc = EditorDocumentEntity(id = "doc-1", title = "Report.md", content = "initial", revision = 1L)
        dao.insertNew(doc)

        val tracker = EditorDirtyTracker(initialRevision = 1L)
        tracker.onUserEdit()
        assertTrue(tracker.isDirty)

        dao.failNextWriteWith = RuntimeException("SQLITE_FULL: disk full")
        val gen = tracker.beginSave()
        val result = coordinator.saveDocumentAtomically(doc.copy(content = "critical edits"), 1L, gen)
        val status = tracker.onSaveResult(result)

        assertEquals(SaveStatusKind.FAILED, status.kind)
        assertTrue("Document MUST remain dirty after failed write", tracker.isDirty)
    }

    @Test
    fun regressionB04_editsMadeDuringPendingSaveKeepDocumentDirty() = runTest {
        val dao = InMemoryEditorDao()
        val coordinator = EditorSaveCoordinator(dao)
        val doc = EditorDocumentEntity(id = "doc-2", title = "Live.md", content = "v1", revision = 1L)
        dao.insertNew(doc)

        val tracker = EditorDirtyTracker(initialRevision = 1L)
        tracker.onUserEdit() // gen = 1
        val snapGen = tracker.beginSave()

        // User types more text while save for gen=1 is still running!
        tracker.onUserEdit() // gen = 2

        val res = coordinator.saveDocumentAtomically(doc.copy(content = "v2"), 1L, snapGen)
        val status = tracker.onSaveResult(res)

        assertTrue(res is DocumentSaveResult.Saved)
        assertEquals(SaveStatusKind.UNSAVED, status.kind)
        assertTrue("Dirty flag must stay true because gen 2 > saved gen 1", tracker.isDirty)

        // Follow-up save for gen=2 cleanly marks document SAVED
        val snapGen2 = tracker.beginSave()
        val res2 = coordinator.saveDocumentAtomically(doc.copy(content = "v3"), 2L, snapGen2)
        val status2 = tracker.onSaveResult(res2)
        assertEquals(SaveStatusKind.SAVED, status2.kind)
        assertFalse(tracker.isDirty)
    }

    @Test
    fun regressionB04_processInterruptionCancelsAutosaveWithoutClearingDirtyFlag() = runTest {
        val dao = InMemoryEditorDao(artificialDelayMs = 200L)
        val coordinator = EditorSaveCoordinator(dao)
        val doc = EditorDocumentEntity(id = "doc-3", title = "Interrupt.md", content = "v1", revision = 1L)
        dao.insertNew(doc)

        val tracker = EditorDirtyTracker(initialRevision = 1L)
        tracker.onUserEdit()
        val gen = tracker.beginSave()

        val job = launch {
            try {
                val res = coordinator.saveDocumentAtomically(doc.copy(content = "unsaved"), 1L, gen)
                tracker.onSaveResult(res)
            } catch (_: CancellationException) {
                // Interrupted before completion -> dirty state stays intact!
            }
        }
        delay(20)
        job.cancel()
        job.join()

        assertTrue("Cancelled save must leave document dirty", tracker.isDirty)
    }
}
