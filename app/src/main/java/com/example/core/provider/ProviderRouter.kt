package com.example.core.provider

import com.example.core.model.ApiStyle
import com.example.core.model.ConnectionTestResult
import com.example.core.model.ModelListResult
import com.example.core.model.ProviderProfile
import com.example.core.tools.EndpointOperationKind
import com.example.core.tools.EndpointSessionTelemetryTracker
import com.example.core.tools.EndpointTelemetryContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class ProviderRouter(
    private val httpFactory: HttpClientFactory,
    val telemetryTracker: EndpointSessionTelemetryTracker? = null
) {
    private val chatAdapter = OpenAiChatCompletionsAdapter(httpFactory)
    private val responsesAdapter = OpenAiResponsesAdapter(httpFactory)
    private val anthropicAdapter = AnthropicMessagesAdapter(httpFactory)
    private val geminiAdapter = GeminiGenerateContentAdapter(httpFactory)

    fun adapterFor(profile: ProviderProfile): LlmProviderAdapter {
        val raw: LlmProviderAdapter = when (profile.apiStyle) {
            ApiStyle.OPENAI_CHAT_COMPLETIONS -> chatAdapter
            ApiStyle.OPENAI_RESPONSES -> responsesAdapter
            ApiStyle.ANTHROPIC_MESSAGES -> anthropicAdapter
            ApiStyle.GEMINI_GENERATE_CONTENT -> geminiAdapter
        }
        val tracker = telemetryTracker ?: return raw
        return TrackedLlmProviderAdapter(raw, tracker)
    }
}

private class TrackedLlmProviderAdapter(
    private val delegate: LlmProviderAdapter,
    private val tracker: EndpointSessionTelemetryTracker
) : LlmProviderAdapter {

    override fun streamTurn(request: ProviderTurnRequest): Flow<ProviderStreamEvent> = flow {
        val ctxTag = currentCoroutineContext()[EndpointTelemetryContext]
        val kind = ctxTag?.kind ?: EndpointOperationKind.AGENT_STEP
        val label = ctxTag?.label?.takeIf { it.isNotBlank() } ?: kind.label
        val callId = tracker.beginCall(request.profile, streaming = true, kind = kind, label = label)
        val startMs = System.currentTimeMillis()
        var finalized = false
        try {
            delegate.streamTurn(request).collect { ev ->
                when (ev) {
                    is ProviderStreamEvent.TextDelta -> tracker.onStreamDelta(callId, ev.delta.length)
                    is ProviderStreamEvent.ReasoningDelta -> tracker.onStreamDelta(callId, ev.delta.length)
                    is ProviderStreamEvent.Completed -> {
                        finalized = true
                        tracker.completeCall(callId, ev.turn.usage, System.currentTimeMillis() - startMs)
                    }
                    is ProviderStreamEvent.Failed -> {
                        finalized = true
                        tracker.failCall(callId, ev.error.summary, System.currentTimeMillis() - startMs)
                    }
                }
                emit(ev)
            }
        } catch (ce: CancellationException) {
            if (!finalized) {
                finalized = true
                tracker.failCall(callId, "Stopped", System.currentTimeMillis() - startMs)
            }
            throw ce
        } catch (t: Throwable) {
            if (!finalized) {
                finalized = true
                tracker.failCall(callId, t.message ?: t.javaClass.simpleName, System.currentTimeMillis() - startMs)
            }
            throw t
        } finally {
            if (!finalized) {
                tracker.failCall(callId, "Stream closed", System.currentTimeMillis() - startMs)
            }
        }
    }

    override suspend fun completeTurn(request: ProviderTurnRequest): ProviderTurnResponse {
        val ctxTag = currentCoroutineContext()[EndpointTelemetryContext]
        val kind = ctxTag?.kind ?: EndpointOperationKind.LLM_REQUEST
        val label = ctxTag?.label?.takeIf { it.isNotBlank() } ?: kind.label
        val callId = tracker.beginCall(request.profile, streaming = false, kind = kind, label = label)
        val startMs = System.currentTimeMillis()
        return try {
            val response = delegate.completeTurn(request)
            tracker.completeCall(callId, response.usage, System.currentTimeMillis() - startMs)
            response
        } catch (ce: CancellationException) {
            tracker.failCall(callId, "Stopped", System.currentTimeMillis() - startMs)
            throw ce
        } catch (t: Throwable) {
            tracker.failCall(callId, t.message ?: t.javaClass.simpleName, System.currentTimeMillis() - startMs)
            throw t
        }
    }

    override suspend fun fetchModels(profile: ProviderProfile, apiKey: String): ModelListResult =
        delegate.fetchModels(profile, apiKey)

    override suspend fun testConnection(profile: ProviderProfile, apiKey: String): ConnectionTestResult {
        val callId = tracker.beginCall(
            provider = profile,
            streaming = false,
            kind = EndpointOperationKind.PROVIDER_CHECK,
            label = "Endpoint Ping"
        )
        val startMs = System.currentTimeMillis()
        return try {
            val result = delegate.testConnection(profile, apiKey)
            val usage = result.usage
            if (result.success && usage != null) {
                tracker.completeCall(callId, usage, result.latencyMs)
            } else if (result.success) {
                tracker.completeCall(callId, com.example.core.model.TokenUsage(), result.latencyMs)
            } else {
                tracker.failCall(callId, result.message, result.latencyMs)
            }
            result
        } catch (ce: CancellationException) {
            tracker.failCall(callId, "Stopped", System.currentTimeMillis() - startMs)
            throw ce
        } catch (t: Throwable) {
            tracker.failCall(callId, t.message ?: t.javaClass.simpleName, System.currentTimeMillis() - startMs)
            throw t
        }
    }
}

