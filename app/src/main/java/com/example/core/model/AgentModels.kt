package com.example.core.model

enum class MessageRole {
    SYSTEM, USER, ASSISTANT, TOOL
}

enum class SessionStatus {
    IDLE, RUNNING, WAITING_INPUT, WAITING_APPROVAL, COMPLETED, STOPPED, INTERRUPTED, ERROR
}

enum class ApprovalMode(val displayName: String, val description: String) {
    ASK_EVERY_TIME("Ask every time", "Every write, move, delete, and commit waits for approval."),
    AUTO_APPROVE_EDITS("Auto-approve edits", "File edits apply automatically in this task. Deletes and commands always ask."),
    AUTO_APPROVE_READS("Auto-approve reads only", "Read/search tools run freely; all mutations wait for approval.")
}

enum class ApprovalState {
    NOT_REQUIRED, PENDING, APPROVED, REJECTED, AUTO_APPROVED
}

data class ToolCallRecord(
    val id: String,
    val name: String,
    val argumentsJson: String,
    val resultOutput: String = "",
    val isError: Boolean = false,
    val durationMs: Long = 0L,
    val approvalState: ApprovalState = ApprovalState.NOT_REQUIRED,
    val artifactId: String? = null,
    val isReadOnly: Boolean = false
)

data class ThinkingBlock(
    val text: String,
    val signature: String? = null,
    val redactedData: String? = null
)

data class AgentMessage(
    val id: String,
    val sessionId: String,
    val role: MessageRole,
    val text: String = "",
    val reasoningText: String = "",
    val thinkingBlocks: List<ThinkingBlock> = emptyList(),
    val toolCalls: List<ToolCallRecord> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null,
    val responseId: String? = null,
    val usage: TokenUsage = TokenUsage(),
    val timestampMs: Long = System.currentTimeMillis()
)

data class PlanStep(
    val id: String,
    val title: String,
    val completed: Boolean = false
)

data class TaskLimits(
    val maxSteps: Int = 60,
    val maxTokens: Int = 200_000,
    val maxWallClockMinutes: Int = 20,
    val maxConsecutiveErrors: Int = 5
)

data class ContextSummaryRecord(
    val id: String,
    val sessionId: String,
    val summarizedMessageCount: Int,
    val summaryText: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class PendingAskUser(
    val callId: String,
    val question: String,
    val options: List<String> = emptyList()
)

data class TaskSession(
    val id: String,
    val workspaceId: String,
    val providerId: String,
    val title: String,
    val status: SessionStatus = SessionStatus.IDLE,
    val approvalMode: ApprovalMode = ApprovalMode.ASK_EVERY_TIME,
    val limits: TaskLimits = TaskLimits(),
    val planSteps: List<PlanStep> = emptyList(),
    val usage: TokenUsage = TokenUsage(),
    val stepCount: Int = 0,
    val elapsedMs: Long = 0L,
    val lastResponseId: String? = null,
    val pendingAskUser: PendingAskUser? = null,
    val finalSummary: String? = null,
    val lastError: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class ToolDefinition(
    val name: String,
    val description: String,
    val parametersSchemaJson: String,
    val isReadOnly: Boolean,
    val requiresApproval: Boolean = false,
    val alwaysConfirm: Boolean = false,
    val category: String = "General"
)
