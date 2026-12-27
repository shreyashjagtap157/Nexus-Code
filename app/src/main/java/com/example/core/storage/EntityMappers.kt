package com.example.core.storage

import com.example.core.model.AgentMessage
import com.example.core.model.ApiStyle
import com.example.core.model.ApprovalMode
import com.example.core.model.ApprovalState
import com.example.core.model.ArtifactRecord
import com.example.core.model.AuthScheme
import com.example.core.model.ChangeType
import com.example.core.model.ContextSummaryRecord
import com.example.core.model.DiffHunk
import com.example.core.model.DiffLine
import com.example.core.model.DiffLineKind
import com.example.core.model.HunkDecision
import com.example.core.model.JournalEntry
import com.example.core.model.JsonUtils
import com.example.core.model.JsonUtils.booleanOrNull
import com.example.core.model.JsonUtils.intOrNull
import com.example.core.model.JsonUtils.stringList
import com.example.core.model.JsonUtils.stringOrNull
import com.example.core.model.MessageRole
import com.example.core.model.PendingAskUser
import com.example.core.model.PlanStep
import com.example.core.model.ProposedChange
import com.example.core.model.ProposedChangeStatus
import com.example.core.model.ProviderProfile
import com.example.core.model.ReasoningEffort
import com.example.core.model.SessionStatus
import com.example.core.model.TaskLimits
import com.example.core.model.TaskSession
import com.example.core.model.ThinkingBlock
import com.example.core.model.TokenUsage
import com.example.core.model.ToolCallRecord
import com.example.core.model.Workspace
import com.example.core.model.WorkspaceKind
import com.example.core.model.WorkspaceNote
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

object EntityMappers {

    fun ProviderEntity.toModel(hasApiKey: Boolean): ProviderProfile = ProviderProfile(
        id = id,
        displayName = displayName,
        baseUrl = baseUrl,
        apiStyle = runCatching { ApiStyle.valueOf(apiStyle) }.getOrDefault(ApiStyle.OPENAI_CHAT_COMPLETIONS),
        pathOverride = pathOverride,
        modelsPathOverride = modelsPathOverride,
        modelName = modelName,
        authScheme = runCatching { AuthScheme.valueOf(authScheme) }.getOrDefault(AuthScheme.BEARER),
        customAuthHeader = customAuthHeader,
        extraHeaders = decodeStringMap(extraHeadersJson),
        timeoutSeconds = timeoutSeconds,
        maxRetries = maxRetries,
        streamingEnabled = streamingEnabled,
        usePreviousResponseId = usePreviousResponseId,
        reasoningEffort = runCatching { ReasoningEffort.valueOf(reasoningEffort) }.getOrDefault(ReasoningEffort.NONE),
        reasoningSummary = reasoningSummary,
        anthropicVersion = anthropicVersion,
        allowCleartextLocal = allowCleartextLocal,
        customCaAlias = customCaAlias,
        contextWindowTokens = contextWindowTokens,
        isDefault = isDefault,
        hasApiKey = hasApiKey,
        updatedAtMs = updatedAtMs
    )

    fun ProviderProfile.toEntity(): ProviderEntity = ProviderEntity(
        id = id,
        displayName = displayName,
        baseUrl = baseUrl,
        apiStyle = apiStyle.name,
        pathOverride = pathOverride,
        modelsPathOverride = modelsPathOverride,
        modelName = modelName,
        authScheme = authScheme.name,
        customAuthHeader = customAuthHeader,
        extraHeadersJson = encodeStringMap(extraHeaders),
        timeoutSeconds = timeoutSeconds,
        maxRetries = maxRetries,
        streamingEnabled = streamingEnabled,
        usePreviousResponseId = usePreviousResponseId,
        reasoningEffort = reasoningEffort.name,
        reasoningSummary = reasoningSummary,
        anthropicVersion = anthropicVersion,
        allowCleartextLocal = allowCleartextLocal,
        customCaAlias = customCaAlias,
        contextWindowTokens = contextWindowTokens,
        isDefault = isDefault,
        updatedAtMs = updatedAtMs
    )

    fun WorkspaceEntity.toModel(): Workspace = Workspace(
        id = id,
        name = name,
        kind = runCatching { WorkspaceKind.valueOf(kind) }.getOrDefault(WorkspaceKind.LOCAL_PRIVATE),
        rootPath = rootPath,
        treeUri = treeUri,
        isGitRepo = isGitRepo,
        remoteGitEnabled = remoteGitEnabled,
        lastOpenedAtMs = lastOpenedAtMs,
        createdAtMs = createdAtMs
    )

    fun Workspace.toEntity(): WorkspaceEntity = WorkspaceEntity(
        id = id,
        name = name,
        kind = kind.name,
        rootPath = rootPath,
        treeUri = treeUri,
        isGitRepo = isGitRepo,
        remoteGitEnabled = remoteGitEnabled,
        lastOpenedAtMs = lastOpenedAtMs,
        createdAtMs = createdAtMs
    )

    fun SessionEntity.toModel(): TaskSession = TaskSession(
        id = id,
        workspaceId = workspaceId,
        providerId = providerId,
        title = title,
        status = runCatching { SessionStatus.valueOf(status) }.getOrDefault(SessionStatus.IDLE),
        approvalMode = runCatching { ApprovalMode.valueOf(approvalMode) }.getOrDefault(ApprovalMode.ASK_EVERY_TIME),
        limits = TaskLimits(maxSteps, maxTokens, maxWallClockMinutes, maxConsecutiveErrors),
        planSteps = decodePlanSteps(planStepsJson),
        usage = TokenUsage(inputTokens, outputTokens, reasoningTokens, cachedTokens),
        stepCount = stepCount,
        elapsedMs = elapsedMs,
        lastResponseId = lastResponseId,
        pendingAskUser = pendingAskUserJson?.let { decodeAskUser(it) },
        finalSummary = finalSummary,
        lastError = lastError,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs
    )

    fun TaskSession.toEntity(): SessionEntity = SessionEntity(
        id = id,
        workspaceId = workspaceId,
        providerId = providerId,
        title = title,
        status = status.name,
        approvalMode = approvalMode.name,
        maxSteps = limits.maxSteps,
        maxTokens = limits.maxTokens,
        maxWallClockMinutes = limits.maxWallClockMinutes,
        maxConsecutiveErrors = limits.maxConsecutiveErrors,
        planStepsJson = encodePlanSteps(planSteps),
        inputTokens = usage.inputTokens,
        outputTokens = usage.outputTokens,
        reasoningTokens = usage.reasoningTokens,
        cachedTokens = usage.cachedTokens,
        stepCount = stepCount,
        elapsedMs = elapsedMs,
        lastResponseId = lastResponseId,
        pendingAskUserJson = pendingAskUser?.let { encodeAskUser(it) },
        finalSummary = finalSummary,
        lastError = lastError,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs
    )

    fun MessageEntity.toModel(): AgentMessage = AgentMessage(
        id = id,
        sessionId = sessionId,
        role = runCatching { MessageRole.valueOf(role) }.getOrDefault(MessageRole.USER),
        text = text,
        reasoningText = reasoningText,
        thinkingBlocks = decodeThinkingBlocks(thinkingBlocksJson),
        toolCalls = decodeToolCalls(toolCallsJson),
        toolCallId = toolCallId,
        toolName = toolName,
        responseId = responseId,
        usage = TokenUsage(inputTokens, outputTokens, reasoningTokens, cachedTokens),
        timestampMs = timestampMs
    )

    fun AgentMessage.toEntity(): MessageEntity = MessageEntity(
        id = id,
        sessionId = sessionId,
        role = role.name,
        text = text,
        reasoningText = reasoningText,
        thinkingBlocksJson = encodeThinkingBlocks(thinkingBlocks),
        toolCallsJson = encodeToolCalls(toolCalls),
        toolCallId = toolCallId,
        toolName = toolName,
        responseId = responseId,
        inputTokens = usage.inputTokens,
        outputTokens = usage.outputTokens,
        reasoningTokens = usage.reasoningTokens,
        cachedTokens = usage.cachedTokens,
        timestampMs = timestampMs
    )

    fun ProposedChangeEntity.toModel(): ProposedChange = ProposedChange(
        id = id,
        sessionId = sessionId,
        workspaceId = workspaceId,
        toolCallId = toolCallId,
        changeType = runCatching { ChangeType.valueOf(changeType) }.getOrDefault(ChangeType.MODIFY_FILE),
        relativePath = relativePath,
        targetPath = targetPath,
        originalContent = originalContent,
        proposedContent = proposedContent,
        originalHash = originalHash,
        unifiedDiff = unifiedDiff,
        hunks = decodeHunks(hunksJson),
        status = runCatching { ProposedChangeStatus.valueOf(status) }.getOrDefault(ProposedChangeStatus.PENDING),
        validationWarning = validationWarning,
        staleDiskWarning = staleDiskWarning,
        commitMessage = commitMessage,
        description = description,
        createdAtMs = createdAtMs
    )

    fun ProposedChange.toEntity(): ProposedChangeEntity = ProposedChangeEntity(
        id = id,
        sessionId = sessionId,
        workspaceId = workspaceId,
        toolCallId = toolCallId,
        changeType = changeType.name,
        relativePath = relativePath,
        targetPath = targetPath,
        originalContent = originalContent,
        proposedContent = proposedContent,
        originalHash = originalHash,
        unifiedDiff = unifiedDiff,
        hunksJson = encodeHunks(hunks),
        status = status.name,
        validationWarning = validationWarning,
        staleDiskWarning = staleDiskWarning,
        commitMessage = commitMessage,
        description = description,
        createdAtMs = createdAtMs
    )

    fun JournalEntity.toModel(): JournalEntry = JournalEntry(
        id = id,
        sessionId = sessionId,
        workspaceId = workspaceId,
        changeType = runCatching { ChangeType.valueOf(changeType) }.getOrDefault(ChangeType.MODIFY_FILE),
        relativePath = relativePath,
        targetPath = targetPath,
        beforeContent = beforeContent,
        afterContent = afterContent,
        beforeExisted = beforeExisted,
        isUndo = isUndo,
        undoneByEntryId = undoneByEntryId,
        description = description,
        timestampMs = timestampMs
    )

    fun JournalEntry.toEntity(): JournalEntity = JournalEntity(
        id = id,
        sessionId = sessionId,
        workspaceId = workspaceId,
        changeType = changeType.name,
        relativePath = relativePath,
        targetPath = targetPath,
        beforeContent = beforeContent,
        afterContent = afterContent,
        beforeExisted = beforeExisted,
        isUndo = isUndo,
        undoneByEntryId = undoneByEntryId,
        description = description,
        timestampMs = timestampMs
    )

    fun WorkspaceNoteEntity.toModel(): WorkspaceNote = WorkspaceNote(workspaceId, key, value, updatedAtMs)
    fun ArtifactEntity.toModel(): ArtifactRecord = ArtifactRecord(id, sessionId, name, content, sizeBytes, createdAtMs)
    fun ContextSummaryEntity.toModel(): ContextSummaryRecord = ContextSummaryRecord(id, sessionId, summarizedMessageCount, summaryText, createdAtMs)

    private fun encodeStringMap(map: Map<String, String>): String = buildJsonObject {
        map.forEach { (k, v) -> put(k, v) }
    }.toString()

    private fun decodeStringMap(raw: String): Map<String, String> =
        JsonUtils.parseObjectOrNull(raw)?.entries?.mapNotNull { (k, v) ->
            (v as? JsonPrimitive)?.content?.let { k to it }
        }?.toMap() ?: emptyMap()

    private fun encodePlanSteps(steps: List<PlanStep>): String = buildJsonArray {
        steps.forEach { s ->
            add(buildJsonObject {
                put("id", s.id)
                put("title", s.title)
                put("completed", s.completed)
            })
        }
    }.toString()

    private fun decodePlanSteps(raw: String): List<PlanStep> = runCatching {
        JsonUtils.json.parseToJsonElement(raw).jsonArray.mapNotNull { el ->
            val o = el.jsonObject
            val id = o.stringOrNull("id") ?: return@mapNotNull null
            val title = o.stringOrNull("title") ?: return@mapNotNull null
            PlanStep(id, title, o.booleanOrNull("completed") ?: false)
        }
    }.getOrDefault(emptyList())

    private fun encodeAskUser(ask: PendingAskUser): String = buildJsonObject {
        put("callId", ask.callId)
        put("question", ask.question)
        put("options", buildJsonArray { ask.options.forEach { add(JsonPrimitive(it)) } })
    }.toString()

    private fun decodeAskUser(raw: String): PendingAskUser? =
        JsonUtils.parseObjectOrNull(raw)?.let { o ->
            val callId = o.stringOrNull("callId") ?: return@let null
            val q = o.stringOrNull("question") ?: return@let null
            PendingAskUser(callId, q, o.stringList("options"))
        }

    private fun encodeThinkingBlocks(blocks: List<ThinkingBlock>): String = buildJsonArray {
        blocks.forEach { b ->
            add(buildJsonObject {
                put("text", b.text)
                b.signature?.let { put("signature", it) }
                b.redactedData?.let { put("redactedData", it) }
            })
        }
    }.toString()

    private fun decodeThinkingBlocks(raw: String): List<ThinkingBlock> = runCatching {
        JsonUtils.json.parseToJsonElement(raw).jsonArray.map { el ->
            val o = el.jsonObject
            ThinkingBlock(
                text = o.stringOrNull("text").orEmpty(),
                signature = o.stringOrNull("signature"),
                redactedData = o.stringOrNull("redactedData")
            )
        }
    }.getOrDefault(emptyList())

    private fun encodeToolCalls(calls: List<ToolCallRecord>): String = buildJsonArray {
        calls.forEach { c ->
            add(buildJsonObject {
                put("id", c.id)
                put("name", c.name)
                put("argumentsJson", c.argumentsJson)
                put("resultOutput", c.resultOutput)
                put("isError", c.isError)
                put("durationMs", c.durationMs)
                put("approvalState", c.approvalState.name)
                c.artifactId?.let { put("artifactId", it) }
                put("isReadOnly", c.isReadOnly)
            })
        }
    }.toString()

    private fun decodeToolCalls(raw: String): List<ToolCallRecord> = runCatching {
        JsonUtils.json.parseToJsonElement(raw).jsonArray.mapNotNull { el ->
            val o = el.jsonObject
            ToolCallRecord(
                id = o.stringOrNull("id") ?: return@mapNotNull null,
                name = o.stringOrNull("name") ?: return@mapNotNull null,
                argumentsJson = o.stringOrNull("argumentsJson") ?: "{}",
                resultOutput = o.stringOrNull("resultOutput").orEmpty(),
                isError = o.booleanOrNull("isError") ?: false,
                durationMs = (o["durationMs"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L,
                approvalState = o.stringOrNull("approvalState")?.let {
                    runCatching { ApprovalState.valueOf(it) }.getOrNull()
                } ?: ApprovalState.NOT_REQUIRED,
                artifactId = o.stringOrNull("artifactId"),
                isReadOnly = o.booleanOrNull("isReadOnly") ?: false
            )
        }
    }.getOrDefault(emptyList())

    private fun encodeHunks(hunks: List<DiffHunk>): String = buildJsonArray {
        hunks.forEach { h ->
            add(buildJsonObject {
                put("index", h.index)
                put("header", h.header)
                put("oldStart", h.oldStart)
                put("oldCount", h.oldCount)
                put("newStart", h.newStart)
                put("newCount", h.newCount)
                put("decision", h.decision.name)
                put("lines", buildJsonArray {
                    h.lines.forEach { l ->
                        add(buildJsonObject {
                            put("kind", l.kind.name)
                            put("text", l.text)
                            l.oldLineNumber?.let { put("old", it) }
                            l.newLineNumber?.let { put("new", it) }
                        })
                    }
                })
            })
        }
    }.toString()

    private fun decodeHunks(raw: String): List<DiffHunk> = runCatching {
        JsonUtils.json.parseToJsonElement(raw).jsonArray.map { el ->
            val o = el.jsonObject
            val lines = (o["lines"] as? JsonArray)?.map { lEl ->
                val lo = lEl.jsonObject
                DiffLine(
                    kind = lo.stringOrNull("kind")?.let { runCatching { DiffLineKind.valueOf(it) }.getOrNull() } ?: DiffLineKind.CONTEXT,
                    text = lo.stringOrNull("text").orEmpty(),
                    oldLineNumber = lo.intOrNull("old"),
                    newLineNumber = lo.intOrNull("new")
                )
            } ?: emptyList()
            DiffHunk(
                index = o.intOrNull("index") ?: 0,
                header = o.stringOrNull("header").orEmpty(),
                oldStart = o.intOrNull("oldStart") ?: 1,
                oldCount = o.intOrNull("oldCount") ?: 0,
                newStart = o.intOrNull("newStart") ?: 1,
                newCount = o.intOrNull("newCount") ?: 0,
                lines = lines,
                decision = o.stringOrNull("decision")?.let { runCatching { HunkDecision.valueOf(it) }.getOrNull() } ?: HunkDecision.PENDING
            )
        }
    }.getOrDefault(emptyList())
}
