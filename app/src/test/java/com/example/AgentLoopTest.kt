package com.example

import com.example.core.agent.AgentLoop
import com.example.core.agent.AgentPersistence
import com.example.core.agent.AgentToolBridge
import com.example.core.model.AgentMessage
import com.example.core.model.ApiStyle
import com.example.core.model.ArtifactRecord
import com.example.core.model.ContextSummaryRecord
import com.example.core.model.MessageRole
import com.example.core.model.ProposedChange
import com.example.core.model.ProviderProfile
import com.example.core.model.SessionStatus
import com.example.core.model.TaskLimits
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentLoopTest {

    private val fakeProfile = ProviderProfile(
        id = "fake",
        displayName = "Fake",
        baseUrl = "https://example.invalid",
        apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
        modelName = "fake-model",
        streamingEnabled = false
    )

    private class MemoryPersistence : AgentPersistence {
        val messages = mutableListOf<AgentMessage>()
        val artifacts = mutableListOf<ArtifactRecord>()
        val summaries = mutableListOf<ContextSummaryRecord>()
        val proposed = mutableListOf<ProposedChange>()
        var lastSession: TaskSession? = null

        override suspend fun saveSession(session: TaskSession) { lastSession = session }
        override suspend fun appendMessage(message: AgentMessage) { messages.add(message) }
        override suspend fun saveProposedChange(change: ProposedChange) { proposed.add(change) }
        override suspend fun saveArtifact(artifact: ArtifactRecord) { artifacts.add(artifact) }
        override suspend fun saveContextSummary(record: ContextSummaryRecord) { summaries.add(record) }
        override suspend fun applyAutoApprovedChange(change: ProposedChange): String = "applied"
    }

    private class ScriptedAdapter(private val script: MutableList<ProviderTurnResponse>) : LlmProviderAdapter {
        override fun streamTurn(request: ProviderTurnRequest): Flow<ProviderStreamEvent> = flow {
            emit(ProviderStreamEvent.Completed(completeTurn(request)))
        }
        override suspend fun completeTurn(request: ProviderTurnRequest): ProviderTurnResponse =
            if (script.isNotEmpty()) script.removeAt(0) else ProviderTurnResponse("done")
        override suspend fun fetchModels(profile: ProviderProfile, apiKey: String) =
            com.example.core.model.ModelListResult(emptyList())
        override suspend fun testConnection(profile: ProviderProfile, apiKey: String) =
            com.example.core.model.ConnectionTestResult(true, 200, 1, "ok", "{}")
    }

    private fun simpleBridge(handler: suspend (String, String, String) -> ToolExecutionOutcome) =
        object : AgentToolBridge {
            override fun availableTools() = listOf(
                ToolDefinition("read_file", "read", "{}", true),
                ToolDefinition("update_plan", "plan", "{}", true),
                ToolDefinition("ask_user", "ask", "{}", true),
                ToolDefinition("finish_task", "finish", "{}", true)
            )
            override suspend fun executeTool(name: String, argumentsJson: String, toolCallId: String) =
                handler(name, argumentsJson, toolCallId)
            override suspend fun executeApprovedCommand(args: List<String>, cwdPath: String, timeoutSeconds: Int) =
                "ok" to false
        }

    @Test
    fun normalPlanAndFinishFlow() = runTest {
        val adapter = ScriptedAdapter(
            mutableListOf(
                ProviderTurnResponse(
                    text = "Planning",
                    toolCalls = listOf(ToolCallRecord("t1", "update_plan", """{"steps":["Read","Finish"]}""")),
                    usage = TokenUsage(10, 5)
                ),
                ProviderTurnResponse(
                    text = "Done!",
                    toolCalls = listOf(ToolCallRecord("t2", "finish_task", """{"summary":"All set."}""")),
                    usage = TokenUsage(20, 10)
                )
            )
        )
        val persistence = MemoryPersistence()
        val loop = AgentLoop(adapter, persistence, simpleBridge { name, _, _ ->
            if (name == "update_plan") ToolExecutionOutcome.PlanUpdate(listOf("Read", "Finish"), setOf(0))
            else ToolExecutionOutcome.FinishTask("All set.")
        })
        val session = TaskSession("s1", "w1", "fake", "Test")
        val final = loop.run(session, listOf(AgentMessage("u1", "s1", MessageRole.USER, "Go")), fakeProfile, "")
        assertEquals(SessionStatus.COMPLETED, final.status)
        assertEquals("All set.", final.finalSummary)
        assertEquals(2, final.planSteps.size)
        assertEquals(45, final.usage.totalTokens)
    }

    @Test
    fun stopsAtConsecutiveToolErrorLimit() = runTest {
        val adapter = ScriptedAdapter(
            MutableList(5) { idx ->
                ProviderTurnResponse("", toolCalls = listOf(ToolCallRecord("e$idx", "read_file", "{}")))
            }
        )
        val persistence = MemoryPersistence()
        val loop = AgentLoop(adapter, persistence, simpleBridge { _, _, _ ->
            ToolExecutionOutcome.Immediate("boom", isError = true)
        })
        val session = TaskSession("s2", "w1", "fake", "Errors", limits = TaskLimits(maxConsecutiveErrors = 3))
        val final = loop.run(session, emptyList(), fakeProfile, "")
        assertEquals(SessionStatus.ERROR, final.status)
        assertTrue(final.lastError.orEmpty().contains("3 consecutive"))
    }

    @Test
    fun stopsAtStepLimitAndHandlesAskUserPause() = runTest {
        val loopLimit = AgentLoop(
            ScriptedAdapter(mutableListOf(ProviderTurnResponse("", toolCalls = listOf(ToolCallRecord("c1", "read_file", "{}"))))),
            MemoryPersistence(),
            simpleBridge { _, _, _ -> ToolExecutionOutcome.Immediate("ok") }
        )
        val hitLimit = loopLimit.run(
            TaskSession("s3", "w1", "fake", "Limit", stepCount = 2, limits = TaskLimits(maxSteps = 2)),
            emptyList(),
            fakeProfile,
            ""
        )
        assertEquals(SessionStatus.STOPPED, hitLimit.status)

        val loopAsk = AgentLoop(
            ScriptedAdapter(mutableListOf(ProviderTurnResponse("", toolCalls = listOf(ToolCallRecord("a1", "ask_user", """{"question":"Which?","options":["A","B"]}"""))))),
            MemoryPersistence(),
            simpleBridge { _, _, _ -> ToolExecutionOutcome.AskUser("Which?", listOf("A", "B")) }
        )
        val paused = loopAsk.run(TaskSession("s4", "w1", "fake", "Ask"), emptyList(), fakeProfile, "")
        assertEquals(SessionStatus.WAITING_INPUT, paused.status)
        assertEquals("Which?", paused.pendingAskUser?.question)
    }

    @Test
    fun storesOversizedToolOutputAsArtifact() = runTest {
        val persistence = MemoryPersistence()
        val loop = AgentLoop(
            ScriptedAdapter(
                mutableListOf(
                    ProviderTurnResponse("", toolCalls = listOf(ToolCallRecord("r1", "read_file", "{}"))),
                    ProviderTurnResponse("Done")
                )
            ),
            persistence,
            simpleBridge { _, _, _ -> ToolExecutionOutcome.Immediate("x".repeat(20_000)) },
            artifactThresholdChars = 1_000
        )
        val done = loop.run(TaskSession("s5", "w1", "fake", "Big"), emptyList(), fakeProfile, "")
        assertEquals(SessionStatus.COMPLETED, done.status)
        assertEquals(1, persistence.artifacts.size)
    }

    @Test
    fun cancellationMarksSessionStopped() = runTest {
        val slowAdapter = object : LlmProviderAdapter {
            override fun streamTurn(request: ProviderTurnRequest) = flow<ProviderStreamEvent> { delay(10_000) }
            override suspend fun completeTurn(request: ProviderTurnRequest): ProviderTurnResponse {
                delay(10_000)
                return ProviderTurnResponse("never")
            }
            override suspend fun fetchModels(profile: ProviderProfile, apiKey: String) =
                com.example.core.model.ModelListResult(emptyList())
            override suspend fun testConnection(profile: ProviderProfile, apiKey: String) =
                com.example.core.model.ConnectionTestResult(true, 200, 1, "ok", "{}")
        }
        val persistence = MemoryPersistence()
        val loop = AgentLoop(slowAdapter, persistence, simpleBridge { _, _, _ -> ToolExecutionOutcome.Immediate("ok") })
        val job = launch {
            try {
                loop.run(TaskSession("s6", "w1", "fake", "Cancel"), emptyList(), fakeProfile, "")
            } catch (_: CancellationException) {
            }
        }
        delay(50)
        job.cancel()
        job.join()
        assertEquals(SessionStatus.STOPPED, persistence.lastSession?.status)
    }
}
