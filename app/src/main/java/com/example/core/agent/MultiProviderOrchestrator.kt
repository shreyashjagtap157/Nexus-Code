package com.example.core.agent

import com.example.core.model.AgentMessage
import com.example.core.model.MessageRole
import com.example.core.model.ProposedChange
import com.example.core.model.ProviderProfile
import com.example.core.model.TokenUsage
import com.example.core.provider.ProviderRouter
import com.example.core.provider.ProviderTurnRequest
import com.example.core.tools.EndpointOperationKind
import com.example.core.tools.withEndpointTelemetry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.UUID

data class ArenaResult(
    val provider: ProviderProfile,
    val text: String,
    val reasoningText: String,
    val usage: TokenUsage,
    val latencyMs: Long,
    val error: String? = null
)

data class DiffReviewFeedback(
    val reviewerName: String,
    val summary: String,
    val verdict: String, // "LGTM", "SUGGESTIONS", "CAUTION"
    val usage: TokenUsage
)

/**
 * Coordinates multiple configured LLM providers working together on the same repository:
 * - Parallel Arena comparison
 * - Architect -> Coder -> Reviewer council pipeline
 * - Automated diff code review
 * - Conventional commit message drafting from real git diff
 */
class MultiProviderOrchestrator(
    private val router: ProviderRouter,
    private val apiKeyLookup: (providerId: String) -> String
) {

    suspend fun runArenaCompare(
        providers: List<ProviderProfile>,
        prompt: String,
        systemContext: String
    ): List<ArenaResult> = coroutineScope {
        providers.map { profile ->
            async {
                val start = System.currentTimeMillis()
                runCatching {
                    val turn = withEndpointTelemetry(EndpointOperationKind.ARENA, "Arena vs ${providers.size}") {
                        router.adapterFor(profile).completeTurn(
                            ProviderTurnRequest(
                                profile = profile.copy(streamingEnabled = false),
                                apiKey = apiKeyLookup(profile.id),
                                systemPrompt = systemContext.ifBlank { "You are a concise senior software engineer." },
                                messages = listOf(
                                    AgentMessage(
                                        id = UUID.randomUUID().toString(),
                                        sessionId = "arena",
                                        role = MessageRole.USER,
                                        text = prompt
                                    )
                                ),
                                tools = emptyList(),
                                maxOutputTokens = 1024
                            )
                        )
                    }
                    ArenaResult(
                        provider = profile,
                        text = turn.text,
                        reasoningText = turn.reasoningText,
                        usage = turn.usage,
                        latencyMs = System.currentTimeMillis() - start
                    )
                }.getOrElse { t ->
                    ArenaResult(
                        provider = profile,
                        text = "",
                        reasoningText = "",
                        usage = TokenUsage(),
                        latencyMs = System.currentTimeMillis() - start,
                        error = t.message ?: t.javaClass.simpleName
                    )
                }
            }
        }.awaitAll()
    }

    suspend fun draftArchitectPlan(
        architect: ProviderProfile,
        userGoal: String,
        workspaceSummary: String,
        projectInstructions: String
    ): Result<Pair<String, TokenUsage>> = runCatching {
        val sys = buildString {
            appendLine("You are the Architect agent in a multi-agent coding council.")
            appendLine("Produce a crisp, numbered implementation plan with files to inspect, key changes, edge cases, and verification steps.")
            if (projectInstructions.isNotBlank()) {
                appendLine()
                appendLine("Project instructions:")
                appendLine(projectInstructions)
            }
        }
        val turn = withEndpointTelemetry(EndpointOperationKind.COUNCIL, "Council Architect") {
            router.adapterFor(architect).completeTurn(
                ProviderTurnRequest(
                    profile = architect.copy(streamingEnabled = false),
                    apiKey = apiKeyLookup(architect.id),
                    systemPrompt = sys,
                    messages = listOf(
                        AgentMessage(
                            id = UUID.randomUUID().toString(),
                            sessionId = "council",
                            role = MessageRole.USER,
                            text = "Goal:\n$userGoal\n\nWorkspace overview:\n$workspaceSummary"
                        )
                    ),
                    tools = emptyList(),
                    maxOutputTokens = 1024
                )
            )
        }
        turn.text to turn.usage
    }

    suspend fun reviewProposedDiff(
        reviewer: ProviderProfile,
        changes: List<ProposedChange>
    ): Result<DiffReviewFeedback> = runCatching {
        val diffBundle = changes.joinToString("\n\n") { c ->
            "### ${c.changeType.name}: ${c.relativePath}\n${c.unifiedDiff.take(4000)}"
        }.take(16_000)

        val turn = withEndpointTelemetry(EndpointOperationKind.DIFF_REVIEW, "Diff Review (${changes.size} files)") {
            router.adapterFor(reviewer).completeTurn(
                ProviderTurnRequest(
                    profile = reviewer.copy(streamingEnabled = false),
                    apiKey = apiKeyLookup(reviewer.id),
                    systemPrompt = """
                        You are a strict Code Reviewer agent auditing proposed diffs before they are applied to disk.
                        Start your reply with exactly one word on line 1: LGTM, SUGGESTIONS, or CAUTION.
                        Then list concise, actionable bullet points covering correctness, edge cases, security, and maintainability.
                    """.trimIndent(),
                    messages = listOf(
                        AgentMessage(
                            id = UUID.randomUUID().toString(),
                            sessionId = "review",
                            role = MessageRole.USER,
                            text = "Review these pending changes:\n\n$diffBundle"
                        )
                    ),
                    tools = emptyList(),
                    maxOutputTokens = 768
                )
            )
        }
        val firstLine = turn.text.trim().lines().firstOrNull()?.uppercase().orEmpty()
        val verdict = when {
            firstLine.startsWith("CAUTION") -> "CAUTION"
            firstLine.startsWith("LGTM") -> "LGTM"
            else -> "SUGGESTIONS"
        }
        DiffReviewFeedback(
            reviewerName = "${reviewer.displayName} (${reviewer.modelName})",
            summary = turn.text.trim(),
            verdict = verdict,
            usage = turn.usage
        )
    }

    suspend fun generateCommitMessage(
        provider: ProviderProfile,
        gitDiff: String
    ): Result<String> = runCatching {
        require(gitDiff.isNotBlank() && !gitDiff.startsWith("(No uncommitted")) {
            "No uncommitted diff to summarize."
        }
        val turn = withEndpointTelemetry(EndpointOperationKind.AI_COMMIT, "Draft Commit Message") {
            router.adapterFor(provider).completeTurn(
                ProviderTurnRequest(
                    profile = provider.copy(streamingEnabled = false),
                    apiKey = apiKeyLookup(provider.id),
                    systemPrompt = "Write a single concise Conventional Commits message (e.g. feat: ..., fix: ..., refactor: ...) describing this diff. Return ONLY the commit message text, no quotes or backticks.",
                    messages = listOf(
                        AgentMessage(
                            id = UUID.randomUUID().toString(),
                            sessionId = "git-commit",
                            role = MessageRole.USER,
                            text = gitDiff.take(12_000)
                        )
                    ),
                    tools = emptyList(),
                    maxOutputTokens = 128
                )
            )
        }
        turn.text.trim().trim('`', '"', '\'').ifBlank { "chore: update workspace files" }
    }
}
