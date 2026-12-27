package com.example

import com.example.core.model.ChangeType
import com.example.core.model.JournalEntry
import com.example.core.model.ProposedChange
import com.example.core.storage.ChangeJournalService
import com.example.core.storage.JournalRepository
import com.example.core.storage.PathGuard
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ChangeJournalTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeJournalRepo : JournalRepository {
        val entries = mutableListOf<JournalEntry>()
        override suspend fun record(entry: JournalEntry) { entries.add(entry) }
        override suspend fun getForSession(sessionId: String) = entries.filter { it.sessionId == sessionId }
        override suspend fun markUndone(entryId: String, undoEntryId: String) {
            val idx = entries.indexOfFirst { it.id == entryId }
            if (idx >= 0) entries[idx] = entries[idx].copy(undoneByEntryId = undoEntryId)
        }
    }

    @Test
    fun applyAndUndoSingleRestoresOriginalAndRecordsUndo() = runTest {
        val root = tempFolder.newFolder("ws")
        val file = File(root, "App.kt").apply { writeText("val v = 1\n") }
        val guard = PathGuard(root)
        val repo = FakeJournalRepo()
        val service = ChangeJournalService(repo)

        val change = ProposedChange(
            id = "c1", sessionId = "s1", workspaceId = "w1", toolCallId = "tc1",
            changeType = ChangeType.MODIFY_FILE, relativePath = "App.kt",
            originalContent = "val v = 1\n", proposedContent = "val v = 2\n", description = "Bump v"
        )
        val entry = service.applyChange(guard, change)
        assertEquals("val v = 2\n", file.readText())

        val undo = service.undoEntry(guard, entry)
        assertTrue(undo.isUndo)
        assertEquals("val v = 1\n", file.readText())
        assertEquals(2, repo.entries.size)
        assertEquals(undo.id, repo.entries.first().undoneByEntryId)
    }

    @Test
    fun undoSessionRevertsCreateAndModifyInReverseOrder() = runTest {
        val root = tempFolder.newFolder("ws")
        val guard = PathGuard(root)
        val repo = FakeJournalRepo()
        val service = ChangeJournalService(repo)

        service.applyChange(
            guard,
            ProposedChange("c1", "s1", "w1", "t1", ChangeType.CREATE_FILE, "New.kt", proposedContent = "hello\n")
        )
        service.applyChange(
            guard,
            ProposedChange("c2", "s1", "w1", "t2", ChangeType.MODIFY_FILE, "New.kt", originalContent = "hello\n", proposedContent = "world\n")
        )
        assertEquals("world\n", File(root, "New.kt").readText())

        val undone = service.undoSession(guard, "s1")
        assertEquals(2, undone.size)
        assertFalse(File(root, "New.kt").exists())
    }
}
