package com.example.core.agent

import com.example.core.model.AgentMessage
import com.example.core.model.ApprovalMode
import com.example.core.model.ApprovalState
import com.example.core.model.ArtifactRecord
import com.example.core.model.ChangeType
import com.example.core.model.ContextSummaryRecord
import com.example.core.model.JsonUtils
import com.example.core.model.MessageRole
import com.example.core.model.PendingAskUser
import com.example.core.model.PlanStep
import com.example.core.model.ProposedChange
import com.example.core.model.ProviderProfile
import com.example.core.model.SessionStatus
import com.example.core.model.TaskSession
import com.example.core.model.TokenUsage
import com.example.core.model.ToolCallRecord
import com.example.core.model.ToolDefinition
import com.example.core.provider.LlmProviderAdapter
import com.example.core.provider.ProviderStreamEvent
import com.example.core.provider.ProviderTurnRequest
import com.example.core.provider.ProviderTurnResponse
import com.example.core.tools.ToolExecutionOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import java.util.UUID
import kotlin.coroutines.coroutineContext

interface AgentPersistence {
    suspend fun saveSession(session: TaskSession)
    suspend fun appendMessage(message: AgentMessage)
    suspend fun saveProposedChange(change: ProposedChange)
    suspend fun saveArtifact(artifact: ArtifactRecord)
    suspend fun saveContextSummary(record: ContextSummaryRecord)
    suspend fun applyAutoApprovedChange(change: ProposedChange): String
}

interface AgentToolBridge {
    fun availableTools(): List<ToolDefinition>
    suspend fun executeTool(name: String, argumentsJson: String, toolCallId: String): ToolExecutionOutcome
    suspend fun executeApprovedCommand(args: List<String>, cwdPath: String, timeoutSeconds: Int): Pair<String, Boolean>
}

interface AgentInteractionGate {
    suspend fun awaitCommandConfirmation(commandLine: String): Boolean
}

data class AgentCallbacks(
    val onStreamingText: (String) -> Unit = {},
    val onStreamingReasoning: (String) -> Unit = {},
    val onSessionUpdated: (TaskSession) -> Unit = {}
)

/**
 * Pure Kotlin agent loop with zero Android framework dependencies.
 * Runs plan -> act -> review -> finish_task, supports parallel read-only calls,
 * sequential write calls, context summarization, artifact overflow, limits, and cancellation.
 */
class AgentLoop(
    private val adapter: LlmProviderAdapter,
    private val persistence: AgentPersistence,
    private val toolBridge: AgentToolBridge,
    private val gate: AgentInteractionGate? = null,
    private val artifactThresholdChars: Int = 10_000,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val systemPrompt = """
        You are Anvil Code, an expert agentic coding assistant operating on local project files on Android.
        Workflow:
        1. Plan first: call update_plan with clear concrete steps before making changes.
        2. Inspect before editing: use list_dir, read_file, grep, find_files, or symbol_search.
        3. Make minimal, precise edits using write_file, apply_patch, or replace_in_file.
        4. Validate edited JSON/XML/YAML files when appropriate.
        5. Call finish_task with a concise summary when done.
        Safety rules:
        - Every file write, move, delete, and git commit goes through user review/approval.
        - Never attempt to access paths outside the workspace.
        - If requirements are ambiguous, call ask_user with concise options.
    """.trimIndent()

    suspend fun run(
        initialSession: TaskSession,
        initialHistory: List<AgentMessage>,
        profile: ProviderProfile,
        apiKey: String,
        projectInstructions: String = "",
        callbacks: AgentCallbacks = AgentCallbacks()
    ): TaskSession {
        val effectiveSystemPrompt = if (projectInstructions.isNotBlank()) {
            "$systemPrompt\n\nProject Instructions:\n$projectInstructions"
        } else systemPrompt
        var session = initialSession.copy(
            status = SessionStatus.RUNNING,
            lastError = null,
            pendingAskUser = null,
            updatedAtMs = clockMs()
        )
        persistence.saveSession(session)
        callbacks.onSessionUpdated(session)

        val history = initialHistory.toMutableList()
        val startedAtMs = clockMs()
        var consecutiveErrors = 0
        val tools = toolBridge.availableTools()
        val readOnlySet = tools.filter { it.isReadOnly }.map { it.name }.toSet()

        try {
            while (true) {
                coroutineContext.ensureActive()

                // Enforce task limits
                val elapsedNow = session.elapsedMs + (clockMs() - startedAtMs)
                if (session.stepCount >= session.limits.maxSteps) {
                    session = session.copy(
                        status = SessionStatus.STOPPED,
                        elapsedMs = elapsedNow,
                        lastError = "Reached max step limit (${session.limits.maxSteps}).",
                        updatedAtMs = clockMs()
                    )
                    break
                }
                if (session.usage.totalTokens >= session.limits.maxTokens) {
                    session = session.copy(
                        status = SessionStatus.STOPPED,
                        elapsedMs = elapsedNow,
                        lastError = "Reached max token budget (${session.limits.maxTokens}).",
                        updatedAtMs = clockMs()
                    )
                    break
                }
                if (elapsedNow >= session.limits.maxWallClockMinutes * 60_000L) {
                    session = session.copy(
                        status = SessionStatus.STOPPED,
                        elapsedMs = elapsedNow,
                        lastError = "Reached wall-clock time limit (${session.limits.maxWallClockMinutes} min).",
                        updatedAtMs = clockMs()
                    )
                    break
                }

                // Context management: summarize older turns when approaching context window
                val estimatedHistoryTokens = history.sumOf { JsonUtils.estimateTokens(it.text + it.reasoningText) }
                val budgetThreshold = (profile.contextWindowTokens * 0.72).toInt().coerceAtLeast(8_000)
                if (estimatedHistoryTokens > budgetThreshold && history.size > 10) {
                    val summarized = summarizeOlderTurns(history, session, profile, apiKey)
                    if (summarized != null) {
                        persistence.saveContextSummary(summarized.second)
                        history.clear()
                        history.addAll(summarized.first)
                    }
                }

                val turnRequest = ProviderTurnRequest(
                    profile = profile,
                    apiKey = apiKey,
                    systemPrompt = effectiveSystemPrompt,
                    messages = history.toList(),
                    tools = tools,
                    previousResponseId = session.lastResponseId
                )

                val turn = if (profile.streamingEnabled) {
                    streamModelTurn(turnRequest, callbacks)
                } else {
                    adapter.completeTurn(turnRequest)
                }

                callbacks.onStreamingText("")
                callbacks.onStreamingReasoning("")

                session = session.copy(
                    stepCount = session.stepCount + 1,
                    usage = session.usage + turn.usage,
                    lastResponseId = turn.responseId ?: session.lastResponseId,
                    elapsedMs = session.elapsedMs + (clockMs() - startedAtMs),
                    updatedAtMs = clockMs()
                )

                val assistantMsg = AgentMessage(
                    id = UUID.randomUUID().toString(),
                    sessionId = session.id,
                    role = MessageRole.ASSISTANT,
                    text = turn.text,
                    reasoningText = turn.reasoningText,
                    thinkingBlocks = turn.thinkingBlocks,
                    toolCalls = turn.toolCalls,
                    responseId = turn.responseId,
                    usage = turn.usage,
                    timestampMs = clockMs()
                )
                history.add(assistantMsg)
                persistence.appendMessage(assistantMsg)
                persistence.saveSession(session)
                callbacks.onSessionUpdated(session)

                // No tool calls -> treat as completed answer turn
                if (turn.toolCalls.isEmpty()) {
                    session = session.copy(
                        status = SessionStatus.COMPLETED,
                        finalSummary = turn.text.ifBlank { "Task completed." },
                        updatedAtMs = clockMs()
                    )
                    break
                }

                // Partition: run read-only tools in parallel, mutating/control tools sequentially
                val readCalls = turn.toolCalls.filter { it.name in readOnlySet && it.name != "ask_user" && it.name != "finish_task" && it.name != "update_plan" }
                val sequentialCalls = turn.toolCalls.filter { it !in readCalls }

                val resultsByCallId = mutableMapOf<String, ToolCallRecord>()
                if (readCalls.isNotEmpty()) {
                    val parallelResults = coroutineScope {
                        readCalls.map { call ->
                            async {
                                val t0 = clockMs()
                                val out = toolBridge.executeTool(call.name, call.argumentsJson, call.id)
                                val dur = (clockMs() - t0).coerceAtLeast(0L)
                                call to (out to dur)
                            }
                        }.awaitAll()
                    }
                    for ((call, pair) in parallelResults) {
                        val (outcome, dur) = pair
                        val rec = finalizeOutcome(call, outcome, dur, session)
                        resultsByCallId[call.id] = rec
                        if (rec.isError) consecutiveErrors++ else consecutiveErrors = 0
                    }
                }

                var shouldPauseForUser = false
                var shouldPauseForApproval = false
                var finishedSummary: String? = null

                for (call in sequentialCalls) {
                    coroutineContext.ensureActive()
                    val t0 = clockMs()
                    val outcome = toolBridge.executeTool(call.name, call.argumentsJson, call.id)
                    val dur = (clockMs() - t0).coerceAtLeast(0L)

                    when (outcome) {
                        is ToolExecutionOutcome.PlanUpdate -> {
                            val steps = outcome.steps.mapIndexed { idx, title ->
                                PlanStep("step_$idx", title, completed = idx in outcome.completedIndices)
                            }
                            session = session.copy(planSteps = steps, updatedAtMs = clockMs())
                            resultsByCallId[call.id] = call.copy(
                                resultOutput = "Plan updated (${steps.size} steps).",
                                durationMs = dur,
                                approvalState = ApprovalState.NOT_REQUIRED,
                                isReadOnly = true
                            )
                            consecutiveErrors = 0
                        }
                        is ToolExecutionOutcome.AskUser -> {
                            session = session.copy(
                                status = SessionStatus.WAITING_INPUT,
                                pendingAskUser = PendingAskUser(call.id, outcome.question, outcome.options),
                                updatedAtMs = clockMs()
                            )
                            resultsByCallId[call.id] = call.copy(
                                resultOutput = "Waiting for user answer: ${outcome.question}",
                                durationMs = dur,
                                approvalState = ApprovalState.PENDING
                            )
                            shouldPauseForUser = true
                        }
                        is ToolExecutionOutcome.FinishTask -> {
                            finishedSummary = outcome.summary
                            resultsByCallId[call.id] = call.copy(
                                resultOutput = "Task finished: ${outcome.summary}",
                                durationMs = dur,
                                approvalState = ApprovalState.NOT_REQUIRED
                            )
                            consecutiveErrors = 0
                        }
                        is ToolExecutionOutcome.Proposed -> {
                            val autoApplyAllowed = session.approvalMode == ApprovalMode.AUTO_APPROVE_EDITS &&
                                outcome.change.changeType != ChangeType.DELETE_FILE &&
                                outcome.change.changeType != ChangeType.GIT_COMMIT &&
                                !outcome.change.staleDiskWarning &&
                                outcome.change.validationWarning == null

                            if (autoApplyAllowed) {
                                val appliedMsg = persistence.applyAutoApprovedChange(outcome.change)
                                resultsByCallId[call.id] = call.copy(
                                    resultOutput = appliedMsg,
                                    durationMs = dur,
                                    approvalState = ApprovalState.AUTO_APPROVED
                                )
                            } else {
                                persistence.saveProposedChange(outcome.change)
                                resultsByCallId[call.id] = call.copy(
                                    resultOutput = outcome.summaryForModel,
                                    durationMs = dur,
                                    approvalState = ApprovalState.PENDING
                                )
                                shouldPauseForApproval = true
                            }
                            consecutiveErrors = 0
                        }
                        is ToolExecutionOutcome.CommandRequest -> {
                            val cmdLine = outcome.args.joinToString(" ")
                            val approved = gate?.awaitCommandConfirmation(cmdLine) ?: false
                            if (!approved) {
                                resultsByCallId[call.id] = call.copy(
                                    resultOutput = "Command '$cmdLine' was rejected by the user.",
                                    isError = true,
                                    durationMs = dur,
                                    approvalState = ApprovalState.REJECTED
                                )
                                consecutiveErrors++
                            } else {
                                val (out, isErr) = toolBridge.executeApprovedCommand(
                                    outcome.args,
                                    outcome.cwd.canonicalPath,
                                    outcome.timeoutSeconds
                                )
                                resultsByCallId[call.id] = call.copy(
                                    resultOutput = out,
                                    isError = isErr,
                                    durationMs = dur,
                                    approvalState = ApprovalState.APPROVED
                                )
                                if (isErr) consecutiveErrors++ else consecutiveErrors = 0
                            }
                        }
                        is ToolExecutionOutcome.Immediate -> {
                            val rec = finalizeOutcome(call, outcome, dur, session)
                            resultsByCallId[call.id] = rec
                            if (rec.isError) consecutiveErrors++ else consecutiveErrors = 0
                        }
                    }
                }

                // Append tool results in original order
                for (call in turn.toolCalls) {
                    val rec = resultsByCallId[call.id] ?: continue
                    val toolMsg = AgentMessage(
                        id = UUID.randomUUID().toString(),
                        sessionId = session.id,
                        role = MessageRole.TOOL,
                        text = rec.resultOutput,
                        toolCallId = call.id,
                        toolName = call.name,
                        toolCalls = listOf(rec),
                        timestampMs = clockMs()
                    )
                    history.add(toolMsg)
                    persistence.appendMessage(toolMsg)
                }

                if (consecutiveErrors >= session.limits.maxConsecutiveErrors) {
                    session = session.copy(
                        status = SessionStatus.ERROR,
                        lastError = "Stopped after $consecutiveErrors consecutive tool errors.",
                        updatedAtMs = clockMs()
                    )
                    break
                }
                if (finishedSummary != null) {
                    session = session.copy(
                        status = SessionStatus.COMPLETED,
                        finalSummary = finishedSummary,
                        updatedAtMs = clockMs()
                    )
                    break
                }
                if (shouldPauseForUser) {
                    break
                }
                if (shouldPauseForApproval) {
                    session = session.copy(
                        status = SessionStatus.WAITING_APPROVAL,
                        updatedAtMs = clockMs()
                    )
                    break
                }

                persistence.saveSession(session)
                callbacks.onSessionUpdated(session)
            }
        } catch (ce: CancellationException) {
            session = session.copy(
                status = SessionStatus.STOPPED,
                elapsedMs = session.elapsedMs + (clockMs() - startedAtMs),
                updatedAtMs = clockMs()
            )
            persistence.saveSession(session)
            callbacks.onSessionUpdated(session)
            throw ce
        } catch (t: Throwable) {
            session = session.copy(
                status = SessionStatus.ERROR,
                elapsedMs = session.elapsedMs + (clockMs() - startedAtMs),
                lastError = t.message ?: t.javaClass.simpleName,
                updatedAtMs = clockMs()
            )
        }

        persistence.saveSession(session)
        callbacks.onSessionUpdated(session)
        return session
    }

    private suspend fun finalizeOutcome(
        call: ToolCallRecord,
        outcome: ToolExecutionOutcome,
        dur: Long,
        session: TaskSession
    ): ToolCallRecord {
        val imm = outcome as? ToolExecutionOutcome.Immediate
            ?: return call.copy(resultOutput = "Completed", durationMs = dur)
        var text = JsonUtils.sanitizeForUi(imm.output)
        var artifactId: String? = null
        if (text.length > artifactThresholdChars) {
            artifactId = UUID.randomUUID().toString()
            persistence.saveArtifact(
                ArtifactRecord(
                    id = artifactId,
                    sessionId = session.id,
                    name = "${call.name}_output",
                    content = text,
                    sizeBytes = text.length.toLong(),
                    createdAtMs = clockMs()
                )
            )
            text = text.take(2_000) + "\n... [STORED AS ARTIFACT id=$artifactId (${text.length} chars). Call read_artifact to inspect full output.]"
        }
        return call.copy(
            resultOutput = text,
            isError = imm.isError,
            durationMs = dur,
            artifactId = artifactId,
            approvalState = ApprovalState.NOT_REQUIRED
        )
    }

    private suspend fun streamModelTurn(
        request: ProviderTurnRequest,
        callbacks: AgentCallbacks
    ): ProviderTurnResponse {
        var finalTurn: ProviderTurnResponse? = null
        var failure: Throwable? = null
        val textBuf = StringBuilder()
        val reasoningBuf = StringBuilder()

        adapter.streamTurn(request).collect { ev ->
            when (ev) {
                is ProviderStreamEvent.TextDelta -> {
                    textBuf.append(ev.delta)
                    callbacks.onStreamingText(textBuf.toString())
                }
                is ProviderStreamEvent.ReasoningDelta -> {
                    reasoningBuf.append(ev.delta)
                    callbacks.onStreamingReasoning(reasoningBuf.toString())
                }
                is ProviderStreamEvent.Completed -> finalTurn = ev.turn
                is ProviderStreamEvent.Failed -> failure = com.example.core.provider.ProviderException(ev.error)
            }
        }
        failure?.let { throw it }
        return finalTurn ?: ProviderTurnResponse(
            text = textBuf.toString(),
            reasoningText = reasoningBuf.toString()
        )
    }

    private suspend fun summarizeOlderTurns(
        history: List<AgentMessage>,
        session: TaskSession,
        profile: ProviderProfile,
        apiKey: String
    ): Pair<List<AgentMessage>, ContextSummaryRecord>? {
        val keepTail = 6
        if (history.size <= keepTail + 2) return null
        val older = history.dropLast(keepTail)
        val tail = history.takeLast(keepTail)
        val transcript = older.joinToString("\n") { "${it.role.name}: ${it.text.take(600)}" }
        val summaryTurn = runCatching {
            adapter.completeTurn(
                ProviderTurnRequest(
                    profile = profile,
                    apiKey = apiKey,
                    systemPrompt = "Summarize the coding progress, key findings, files inspected, and decisions concisely.",
                    messages = listOf(
                        AgentMessage(
                            id = UUID.randomUUID().toString(),
                            sessionId = session.id,
                            role = MessageRole.USER,
                            text = transcript
                        )
                    ),
                    tools = emptyList(),
                    maxOutputTokens = 512
                )
            )
        }.getOrNull() ?: return null

        val record = ContextSummaryRecord(
            id = UUID.randomUUID().toString(),
            sessionId = session.id,
            summarizedMessageCount = older.size,
            summaryText = summaryTurn.text,
            createdAtMs = clockMs()
        )
        val summaryMsg = AgentMessage(
            id = UUID.randomUUID().toString(),
            sessionId = session.id,
            role = MessageRole.SYSTEM,
            text = "[Context summary of ${older.size} earlier turns]\n${summaryTurn.text}",
            timestampMs = clockMs()
        )
        return (listOf(summaryMsg) + tail) to record
    }
}
