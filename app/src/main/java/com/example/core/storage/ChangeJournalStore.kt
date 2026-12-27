package com.example.core.storage

import com.example.core.model.ChangeType
import com.example.core.model.JournalEntry
import com.example.core.model.JsonUtils
import com.example.core.model.ProposedChange
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Atomic file writer and per-task change journal with full undo recording and recovery.
 */
object AtomicFileWriter {
    fun writeAtomic(target: File, content: String) {
        val parent = target.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val temp = File(parent, ".${target.name}.${UUID.randomUUID().toString().take(8)}.tmp")
        try {
            FileOutputStream(temp).use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            if (!temp.renameTo(target)) {
                // Fallback for filesystems where rename over existing fails
                target.writeText(content, Charsets.UTF_8)
                temp.delete()
            }
        } catch (t: Throwable) {
            temp.delete()
            throw t
        }
    }
}

interface JournalRepository {
    suspend fun record(entry: JournalEntry)
    suspend fun getForSession(sessionId: String): List<JournalEntry>
    suspend fun markUndone(entryId: String, undoEntryId: String)
}

class ChangeJournalService(
    private val journalRepo: JournalRepository
) {
    /**
     * Checks whether the file on disk changed since the agent read it.
     */
    fun isStaleOnDisk(guard: PathGuard, relativePath: String, expectedHash: String?): Boolean {
        if (expectedHash.isNullOrBlank()) return false
        val file = guard.resolve(relativePath)
        if (!file.exists()) return false
        val currentHash = JsonUtils.sha256Bytes(file.readBytes())
        return currentHash != expectedHash
    }

    suspend fun applyChange(
        guard: PathGuard,
        change: ProposedChange,
        contentOverride: String? = null
    ): JournalEntry {
        val file = guard.resolve(change.relativePath)
        val beforeExisted = file.exists()
        val beforeContent = if (beforeExisted && file.isFile) runCatching { file.readText(Charsets.UTF_8) }.getOrNull() else null
        val contentToWrite = contentOverride ?: change.proposedContent

        when (change.changeType) {
            ChangeType.CREATE_FILE, ChangeType.MODIFY_FILE -> {
                val text = contentToWrite ?: ""
                AtomicFileWriter.writeAtomic(file, text)
            }
            ChangeType.CREATE_DIR -> {
                file.mkdirs()
            }
            ChangeType.DELETE_FILE -> {
                if (file.exists()) {
                    val trashDir = File(guard.workspaceRoot, ".anvil_trash")
                    trashDir.mkdirs()
                    val dest = File(trashDir, "${System.currentTimeMillis()}_${file.name}")
                    if (!file.renameTo(dest)) {
                        file.deleteRecursively()
                    }
                }
            }
            ChangeType.MOVE_PATH -> {
                val destRel = change.targetPath ?: throw IllegalArgumentException("Move target path missing")
                val dest = guard.resolve(destRel)
                dest.parentFile?.mkdirs()
                if (!file.renameTo(dest)) {
                    file.copyTo(dest, overwrite = true)
                    file.delete()
                }
            }
            ChangeType.GIT_COMMIT -> {
                // Handled externally via JGitManager; journal records metadata only.
            }
        }

        val entry = JournalEntry(
            id = UUID.randomUUID().toString(),
            sessionId = change.sessionId,
            workspaceId = change.workspaceId,
            changeType = change.changeType,
            relativePath = change.relativePath,
            targetPath = change.targetPath,
            beforeContent = beforeContent,
            afterContent = if (change.changeType == ChangeType.CREATE_FILE || change.changeType == ChangeType.MODIFY_FILE) contentToWrite else null,
            beforeExisted = beforeExisted,
            isUndo = false,
            description = change.description.ifBlank { "${change.changeType.name}: ${change.relativePath}" }
        )
        journalRepo.record(entry)
        return entry
    }

    suspend fun undoEntry(guard: PathGuard, entry: JournalEntry): JournalEntry {
        val file = guard.resolve(entry.relativePath)
        val currentContent = if (file.exists() && file.isFile) runCatching { file.readText(Charsets.UTF_8) }.getOrNull() else null

        when (entry.changeType) {
            ChangeType.CREATE_FILE -> {
                if (entry.beforeExisted && entry.beforeContent != null) {
                    AtomicFileWriter.writeAtomic(file, entry.beforeContent)
                } else if (file.exists()) {
                    file.delete()
                }
            }
            ChangeType.MODIFY_FILE -> {
                if (entry.beforeContent != null) {
                    AtomicFileWriter.writeAtomic(file, entry.beforeContent)
                }
            }
            ChangeType.DELETE_FILE -> {
                if (entry.beforeContent != null) {
                    AtomicFileWriter.writeAtomic(file, entry.beforeContent)
                }
            }
            ChangeType.CREATE_DIR -> {
                if (!entry.beforeExisted && file.exists() && file.isDirectory && file.listFiles().isNullOrEmpty()) {
                    file.delete()
                }
            }
            ChangeType.MOVE_PATH -> {
                val destRel = entry.targetPath
                if (destRel != null) {
                    val dest = guard.resolve(destRel)
                    if (dest.exists()) {
                        file.parentFile?.mkdirs()
                        if (!dest.renameTo(file)) {
                            dest.copyTo(file, overwrite = true)
                            dest.delete()
                        }
                    }
                }
            }
            ChangeType.GIT_COMMIT -> {
                // Never rewrite Git history automatically.
            }
        }

        val undoRecord = JournalEntry(
            id = UUID.randomUUID().toString(),
            sessionId = entry.sessionId,
            workspaceId = entry.workspaceId,
            changeType = entry.changeType,
            relativePath = entry.relativePath,
            targetPath = entry.targetPath,
            beforeContent = currentContent,
            afterContent = entry.beforeContent,
            beforeExisted = file.exists(),
            isUndo = true,
            description = "Undo: ${entry.description}"
        )
        journalRepo.record(undoRecord)
        journalRepo.markUndone(entry.id, undoRecord.id)
        return undoRecord
    }

    suspend fun undoSession(guard: PathGuard, sessionId: String): List<JournalEntry> {
        val entries = journalRepo.getForSession(sessionId)
            .filter { !it.isUndo && it.undoneByEntryId == null && it.changeType != ChangeType.GIT_COMMIT }
            .asReversed()
            .sortedByDescending { it.timestampMs }
        return entries.map { undoEntry(guard, it) }
    }
}

class RoomJournalRepository(private val dao: JournalDao) : JournalRepository {
    override suspend fun record(entry: JournalEntry) {
        with(EntityMappers) { dao.upsert(entry.toEntity()) }
    }

    override suspend fun getForSession(sessionId: String): List<JournalEntry> =
        dao.getForSession(sessionId).map { with(EntityMappers) { it.toModel() } }

    override suspend fun markUndone(entryId: String, undoEntryId: String) {
        dao.markUndone(entryId, undoEntryId)
    }
}
