package com.example.core.storage

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val baseUrl: String,
    val apiStyle: String,
    val pathOverride: String,
    val modelsPathOverride: String,
    val modelName: String,
    val authScheme: String,
    val customAuthHeader: String,
    val extraHeadersJson: String,
    val timeoutSeconds: Int,
    val maxRetries: Int,
    val streamingEnabled: Boolean,
    val usePreviousResponseId: Boolean,
    val reasoningEffort: String,
    val reasoningSummary: String,
    val anthropicVersion: String,
    val allowCleartextLocal: Boolean,
    val customCaAlias: String,
    val contextWindowTokens: Int,
    val isDefault: Boolean,
    val updatedAtMs: Long
)

@Entity(tableName = "workspaces")
data class WorkspaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: String,
    val rootPath: String,
    val treeUri: String?,
    val isGitRepo: Boolean,
    val remoteGitEnabled: Boolean,
    val lastOpenedAtMs: Long,
    val createdAtMs: Long
)

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val providerId: String,
    val title: String,
    val status: String,
    val approvalMode: String,
    val maxSteps: Int,
    val maxTokens: Int,
    val maxWallClockMinutes: Int,
    val maxConsecutiveErrors: Int,
    val planStepsJson: String,
    val inputTokens: Int,
    val outputTokens: Int,
    val reasoningTokens: Int,
    val cachedTokens: Int,
    val stepCount: Int,
    val elapsedMs: Long,
    val lastResponseId: String?,
    val pendingAskUserJson: String?,
    val finalSummary: String?,
    val lastError: String?,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val text: String,
    val reasoningText: String,
    val thinkingBlocksJson: String,
    val toolCallsJson: String,
    val toolCallId: String?,
    val toolName: String?,
    val responseId: String?,
    val inputTokens: Int,
    val outputTokens: Int,
    val reasoningTokens: Int,
    val cachedTokens: Int,
    val timestampMs: Long
)

@Entity(tableName = "proposed_changes")
data class ProposedChangeEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val workspaceId: String,
    val toolCallId: String,
    val changeType: String,
    val relativePath: String,
    val targetPath: String?,
    val originalContent: String?,
    val proposedContent: String?,
    val originalHash: String?,
    val unifiedDiff: String,
    val hunksJson: String,
    val status: String,
    val validationWarning: String?,
    val staleDiskWarning: Boolean,
    val commitMessage: String?,
    val description: String,
    val createdAtMs: Long
)

@Entity(tableName = "journal_entries")
data class JournalEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val workspaceId: String,
    val changeType: String,
    val relativePath: String,
    val targetPath: String?,
    val beforeContent: String?,
    val afterContent: String?,
    val beforeExisted: Boolean,
    val isUndo: Boolean,
    val undoneByEntryId: String?,
    val description: String,
    val timestampMs: Long
)

@Entity(tableName = "workspace_notes", primaryKeys = ["workspaceId", "key"])
data class WorkspaceNoteEntity(
    val workspaceId: String,
    val key: String,
    val value: String,
    val updatedAtMs: Long
)

@Entity(tableName = "artifacts")
data class ArtifactEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val name: String,
    val content: String,
    val sizeBytes: Long,
    val createdAtMs: Long
)

@Entity(tableName = "context_summaries")
data class ContextSummaryEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val summarizedMessageCount: Int,
    val summaryText: String,
    val createdAtMs: Long
)
