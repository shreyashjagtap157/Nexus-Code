package com.example

import com.example.core.model.AgentMessage
import com.example.core.model.ApiStyle
import com.example.core.model.ApprovalState
import com.example.core.model.ChangeType
import com.example.core.model.JournalEntry
import com.example.core.model.MessageRole
import com.example.core.model.ProposedChange
import com.example.core.model.ProposedChangeStatus
import com.example.core.model.ProviderPricingRate
import com.example.core.model.ProviderProfile
import com.example.core.model.SessionStatus
import com.example.core.model.TaskSession
import com.example.core.model.TokenUsage
import com.example.core.model.ToolCallRecord
import com.example.core.tools.AgentStreamCategory
import com.example.core.tools.AgentStreamMonitor
import com.example.core.tools.SessionAnalyticsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyticsAndStreamTest {

    @Test
    fun analyticsCompute_includesAllConfiguredProvidersAndComputesCosts() {
        val openai = ProviderProfile(
            id = "p_openai",
            displayName = "OpenAI",
            baseUrl = "https://api.openai.com/v1",
            apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
            modelName = "gpt-4.1"
        )
        val anthropic = ProviderProfile(
            id = "p_claude",
            displayName = "Claude",
            baseUrl = "https://api.anthropic.com/v1",
            apiStyle = ApiStyle.ANTHROPIC_MESSAGES,
            modelName = "claude-sonnet-4"
        )
        val ollama = ProviderProfile(
            id = "p_ollama",
            displayName = "Ollama Local",
            baseUrl = "http://127.0.0.1:11434/v1",
            apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
            modelName = "qwen2.5-coder"
        )
        val sessions = listOf(
            TaskSession(
                id = "s1",
                workspaceId = "w1",
                providerId = "p_openai",
                title = "Refactor auth",
                status = SessionStatus.COMPLETED,
                usage = TokenUsage(inputTokens = 1_000_000, outputTokens = 250_000, reasoningTokens = 0),
                stepCount = 4,
                updatedAtMs = 1000L
            )
        )

        val snap = SessionAnalyticsCalculator.compute(
            sessions = sessions,
            providers = listOf(openai, anthropic, ollama),
            journalEntries = emptyList(),
            customRates = mapOf("p_openai" to ProviderPricingRate(2.0, 8.0))
        )

        assertEquals(3, snap.byProvider.size)
        val oa = snap.byProvider.first { it.providerId == "p_openai" }
        assertEquals(1_250_000, oa.totalTokens)
        assertEquals(4.0, oa.estimatedCostUsd, 0.0001)

        val claude = snap.byProvider.first { it.providerId == "p_claude" }
        assertEquals(0, claude.totalTokens)
        assertEquals(0.0, claude.estimatedCostUsd, 0.0001)

        assertEquals(1, snap.sessionTrend.size)
        assertEquals("Refactor auth", snap.sessionTrend.first().title)
    }

    @Test
    fun agentStreamMonitor_mergesStepsToolsFsEventsAndLiveBuffers() {
        val session = TaskSession(
            id = "s1",
            workspaceId = "w1",
            providerId = "p1",
            title = "Implement parser",
            status = SessionStatus.RUNNING,
            stepCount = 2
        )
        val messages = listOf(
            AgentMessage(
                id = "m1",
                sessionId = "s1",
                role = MessageRole.USER,
                text = "Add CSV parser\u0007",
                timestampMs = 100L
            ),
            AgentMessage(
                id = "m2",
                sessionId = "s1",
                role = MessageRole.ASSISTANT,
                text = "Reading source directory",
                reasoningText = "Check existing utils",
                toolCalls = listOf(
                    ToolCallRecord(
                        id = "tc1",
                        name = "read_file",
                        argumentsJson = """{"path":"src/Main.kt"}""",
                        resultOutput = "fun main() {}",
                        durationMs = 14L,
                        approvalState = ApprovalState.AUTO_APPROVED
                    )
                ),
                timestampMs = 200L
            )
        )
        val pending = listOf(
            ProposedChange(
                id = "c1",
                sessionId = "s1",
                workspaceId = "w1",
                toolCallId = "tc2",
                changeType = ChangeType.CREATE_FILE,
                relativePath = "src/CsvParser.kt",
                status = ProposedChangeStatus.PENDING,
                description = "Create CsvParser.kt",
                createdAtMs = 300L
            )
        )
        val journal = listOf(
            JournalEntry(
                id = "j1",
                sessionId = "s1",
                workspaceId = "w1",
                changeType = ChangeType.CREATE_FILE,
                relativePath = "src/CsvParser.kt",
                description = "Applied CsvParser.kt",
                timestampMs = 400L
            )
        )

        val stream = AgentStreamMonitor.buildStream(
            session = session,
            messages = messages,
            pendingChanges = pending,
            journalEntries = journal,
            streamingText = "Writing unit tests",
            streamingReasoning = ""
        )

        assertTrue(stream.any { it.category == AgentStreamCategory.STEP && !it.title.contains("\u0007") })
        assertTrue(stream.any { it.category == AgentStreamCategory.TOOL && it.tag.startsWith("read_file") })
        assertTrue(stream.any { it.category == AgentStreamCategory.FS_PROPOSED && it.filePath == "src/CsvParser.kt" })
        assertTrue(stream.any { it.category == AgentStreamCategory.FS_APPLIED && it.filePath == "src/CsvParser.kt" })
        assertTrue(stream.last().isLive)
        assertFalse(stream.first().isLive)
    }
}
