package com.example.core.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY isDefault DESC, updatedAtMs DESC")
    fun observeAll(): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers ORDER BY isDefault DESC, updatedAtMs DESC")
    suspend fun getAll(): List<ProviderEntity>

    @Query("SELECT * FROM providers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProviderEntity)

    @Query("UPDATE providers SET isDefault = (id = :id)")
    suspend fun setDefault(id: String)

    @Query("DELETE FROM providers WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface WorkspaceDao {
    @Query("SELECT * FROM workspaces ORDER BY lastOpenedAtMs DESC")
    fun observeAll(): Flow<List<WorkspaceEntity>>

    @Query("SELECT * FROM workspaces ORDER BY lastOpenedAtMs DESC")
    suspend fun getAll(): List<WorkspaceEntity>

    @Query("SELECT * FROM workspaces WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): WorkspaceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WorkspaceEntity)

    @Query("DELETE FROM workspaces WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SessionEntity?

    @Query("SELECT * FROM sessions WHERE status IN ('RUNNING', 'WAITING_INPUT', 'WAITING_APPROVAL')")
    suspend fun getActiveSessions(): List<SessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SessionEntity)

    @Query("UPDATE sessions SET status = :status, updatedAtMs = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, updatedAt: Long)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    fun observeForSession(sessionId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getForSession(sessionId: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY timestampMs DESC LIMIT :limit OFFSET :offset")
    suspend fun getPage(sessionId: String, limit: Int, offset: Int): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MessageEntity)

    @Query("DELETE FROM messages WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: String)

    @Query("DELETE FROM messages WHERE sessionId = :sessionId AND timestampMs > :timestampMs")
    suspend fun deleteAfterTimestamp(sessionId: String, timestampMs: Long)
}

@Dao
interface ProposedChangeDao {
    @Query("SELECT * FROM proposed_changes ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<ProposedChangeEntity>>

    @Query("SELECT * FROM proposed_changes WHERE sessionId = :sessionId ORDER BY createdAtMs ASC")
    fun observeForSession(sessionId: String): Flow<List<ProposedChangeEntity>>

    @Query("SELECT * FROM proposed_changes WHERE status = 'PENDING' ORDER BY createdAtMs ASC")
    fun observePending(): Flow<List<ProposedChangeEntity>>

    @Query("SELECT * FROM proposed_changes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProposedChangeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProposedChangeEntity)

    @Query("DELETE FROM proposed_changes WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: String)
}

@Dao
interface JournalDao {
    @Query("SELECT * FROM journal_entries ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<JournalEntity>>

    @Query("SELECT * FROM journal_entries WHERE sessionId = :sessionId ORDER BY timestampMs DESC")
    fun observeForSession(sessionId: String): Flow<List<JournalEntity>>

    @Query("SELECT * FROM journal_entries WHERE sessionId = :sessionId ORDER BY timestampMs DESC")
    suspend fun getForSession(sessionId: String): List<JournalEntity>

    @Query("SELECT * FROM journal_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): JournalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: JournalEntity)

    @Query("UPDATE journal_entries SET undoneByEntryId = :undoId WHERE id = :id")
    suspend fun markUndone(id: String, undoId: String)
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM workspace_notes WHERE workspaceId = :workspaceId ORDER BY updatedAtMs DESC")
    fun observeForWorkspace(workspaceId: String): Flow<List<WorkspaceNoteEntity>>

    @Query("SELECT * FROM workspace_notes WHERE workspaceId = :workspaceId ORDER BY key ASC")
    suspend fun getForWorkspace(workspaceId: String): List<WorkspaceNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WorkspaceNoteEntity)

    @Query("DELETE FROM workspace_notes WHERE workspaceId = :workspaceId AND key = :key")
    suspend fun deleteNote(workspaceId: String, key: String)
}

@Dao
interface ArtifactDao {
    @Query("SELECT * FROM artifacts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ArtifactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ArtifactEntity)

    @Query("DELETE FROM artifacts WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: String)

    @Query("DELETE FROM artifacts")
    suspend fun clearAll()
}

@Dao
interface ContextSummaryDao {
    @Query("SELECT * FROM context_summaries WHERE sessionId = :sessionId ORDER BY createdAtMs DESC")
    fun observeForSession(sessionId: String): Flow<List<ContextSummaryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ContextSummaryEntity)
}
