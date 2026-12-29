package com.example

import com.example.core.model.AgentMessage
import com.example.core.model.ApiStyle
import com.example.core.model.AppSettings
import com.example.core.model.MessageRole
import com.example.core.model.ProviderPricingRate
import com.example.core.model.ProviderProfile
import com.example.core.model.TokenUsage
import com.example.core.provider.HttpClientFactory
import com.example.core.provider.ProviderRouter
import com.example.core.provider.ProviderTurnRequest
import com.example.core.tools.CodeCompletionEngine
import com.example.core.tools.CompletionKind
import com.example.core.tools.CompletionSnippetSource
import com.example.core.tools.EndpointCostEstimator
import com.example.core.tools.EndpointOperationKind
import com.example.core.tools.EndpointSessionTelemetryTracker
import com.example.core.tools.withEndpointTelemetry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import kotlin.concurrent.thread

class TelemetryAndCompletionTest {

    private val openAiProfile = ProviderProfile(
        id = "p_openai",
        displayName = "OpenAI",
        baseUrl = "https://api.openai.com/v1",
        apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
        modelName = "gpt-4.1"
    )

    private val anthropicProfile = ProviderProfile(
        id = "p_anthropic",
        displayName = "Claude Sonnet",
        baseUrl = "https://api.anthropic.com/v1",
        apiStyle = ApiStyle.ANTHROPIC_MESSAGES,
        modelName = "claude-sonnet-4-20250514"
    )

    private val localOllamaProfile = ProviderProfile(
        id = "p_ollama",
        displayName = "Ollama Local",
        baseUrl = "http://127.0.0.1:11434/v1",
        apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
        modelName = "qwen2.5-coder",
        allowCleartextLocal = true
    )

    @Test
    fun costEstimator_appliesCachedDiscountAndZeroLocalhostCost() {
        val localRate = EndpointCostEstimator.resolveRate(localOllamaProfile)
        assertEquals(0.0, localRate.inputPerMillionUsd, 0.0001)
        assertEquals(0.0, localRate.outputPerMillionUsd, 0.0001)

        // gpt-4.1: $2 / 1M input, $8 / 1M output; cached tokens cost 25% of input rate ($0.50 / 1M)
        val rate = EndpointCostEstimator.resolveRate(openAiProfile)
        val usage = TokenUsage(
            inputTokens = 1_000_000,
            outputTokens = 500_000,
            reasoningTokens = 0,
            cachedTokens = 400_000
        )
        // uncached = 600k -> $1.20; cached = 400k -> $0.20; output = 500k -> $4.00 => total $5.40
        val cost = EndpointCostEstimator.estimateUsageCostUsd(usage, rate)
        assertEquals(5.40, cost, 0.001)
    }

    @Test
    fun telemetryTracker_tracksConcurrentMultiProviderSessionsAndRepricesCustomRates() {
        var fakeNow = 100_000L
        val tracker = EndpointSessionTelemetryTracker(clockMs = { fakeNow })

        val call1 = tracker.beginCall(openAiProfile, streaming = true, kind = EndpointOperationKind.ARENA, label = "Arena GPT-4.1")
        val call2 = tracker.beginCall(anthropicProfile, streaming = true, kind = EndpointOperationKind.ARENA, label = "Arena Sonnet")
        val call3 = tracker.beginCall(localOllamaProfile, streaming = false, kind = EndpointOperationKind.AI_LINT, label = "Local Lint")

        var snap = tracker.state.value
        assertEquals(3, snap.totalActiveCalls)
        assertEquals(3, snap.endpointSummaries.size)

        fakeNow += 1_000L
        tracker.onStreamDelta(call1, 400) // ~100 streamed tokens while active
        snap = tracker.state.value
        assertTrue(snap.totalSessionTokens >= 100)
        assertTrue(snap.totalSessionCostUsd > 0.0)

        fakeNow += 500L
        tracker.completeCall(
            call1,
            TokenUsage(inputTokens = 2_000, outputTokens = 500, reasoningTokens = 100, cachedTokens = 1_000),
            latencyMs = 1_500L
        )
        tracker.failCall(call2, "HTTP 429 rate limited", latencyMs = 900L)
        tracker.completeCall(
            call3,
            TokenUsage(inputTokens = 5_000, outputTokens = 1_200),
            latencyMs = 600L
        )

        snap = tracker.state.value
        assertEquals(0, snap.totalActiveCalls)
        assertEquals(3, snap.totalRequests)
        assertEquals(7_000, snap.totalInputTokens)
        assertEquals(1_700, snap.totalOutputTokens)
        assertEquals(100, snap.totalReasoningTokens)
        assertEquals(1_000, snap.totalCachedTokens)

        val anthropicSummary = snap.endpointSummaries.first { it.providerId == "p_anthropic" }
        assertEquals(1, anthropicSummary.failedRequests)

        val localSummary = snap.endpointSummaries.first { it.providerId == "p_ollama" }
        assertEquals(0.0, localSummary.estimatedCostUsd, 0.0001)

        // Override OpenAI pricing rate dynamically and verify immediate re-pricing
        tracker.updateCustomRates(mapOf("p_openai" to ProviderPricingRate(inputPerMillionUsd = 10.0, outputPerMillionUsd = 20.0)))
        val updatedOpenAi = tracker.state.value.endpointSummaries.first { it.providerId == "p_openai" }
        // 1k uncached * $10/1M = $0.01; 1k cached * $2.50/1M = $0.0025; 600 out+reas * $20/1M = $0.012 => $0.0245
        assertEquals(0.0245, updatedOpenAi.estimatedCostUsd, 0.0002)

        tracker.clearSessionTelemetry()
        assertEquals(0, tracker.state.value.totalRequests)
        assertTrue(tracker.state.value.endpointSummaries.isEmpty())
    }

    @Test
    fun providerRouter_instrumentsLiveEndpointTelemetryWithCoroutineContextTag() = runTest {
        val server = ServerSocket(0)
        val port = server.localPort
        val serverThread = thread(start = true) {
            server.accept().use { client ->
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                }
                val body = """{"id":"cmpl_1","choices":[{"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}],"usage":{"prompt_tokens":120,"completion_tokens":30}}"""
                val response = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: application/json\r\n")
                    append("Content-Length: ${body.toByteArray().size}\r\n")
                    append("Connection: close\r\n\r\n")
                    append(body)
                }
                client.getOutputStream().write(response.toByteArray())
                client.getOutputStream().flush()
            }
            server.close()
        }

        val tracker = EndpointSessionTelemetryTracker()
        val router = ProviderRouter(HttpClientFactory(), tracker)
        val profile = ProviderProfile(
            id = "loopback_1",
            displayName = "Loopback Cloud",
            baseUrl = "https://loopback-placeholder.invalid/v1",
            apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
            modelName = "gpt-4.1-mini",
            allowCleartextLocal = true
        ).copy(baseUrl = "http://127.0.0.1:$port/v1")

        val response = withEndpointTelemetry(EndpointOperationKind.AI_UNIT_TEST, "Generate Suite") {
            router.adapterFor(profile).completeTurn(
                ProviderTurnRequest(
                    profile = profile,
                    apiKey = "test-key",
                    systemPrompt = "Return ok",
                    messages = listOf(AgentMessage("m1", "s1", MessageRole.USER, "hi")),
                    tools = emptyList()
                )
            )
        }
        serverThread.join(3_000)

        assertEquals("ok", response.text)
        val telemetry = tracker.state.value
        assertEquals(1, telemetry.totalRequests)
        assertEquals(0, telemetry.totalActiveCalls)
        assertEquals(120, telemetry.totalInputTokens)
        assertEquals(30, telemetry.totalOutputTokens)
        assertEquals(EndpointOperationKind.AI_UNIT_TEST, telemetry.recentCalls.first().kind)
    }

    @Test
    fun codeCompletionEngine_suggestsAstSymbolsLocalsSnippetsAndAppliesAtPrefix() {
        val code = """
            class PaymentCalculator {
                fun calculateTax(subtotal: Double): Double = subtotal * 0.1
                fun run() {
                    val orderTotal = 42.0
                    val x = calc
                }
            }
        """.trimIndent()
        val cursor = code.lastIndexOf("calc") + 4
        val suggestions = CodeCompletionEngine.suggestCompletions(
            content = code,
            cursorOffset = cursor,
            filePath = "billing/PaymentCalculator.kt",
            snippets = listOf(
                CompletionSnippetSource(
                    id = "s1",
                    title = "calcDiscountHelper",
                    language = "kotlin",
                    content = "calculateDiscount(total)"
                )
            )
        )

        assertEquals("calc", suggestions.prefix)
        assertTrue(suggestions.items.any { it.label == "calculateTax" && it.kind == CompletionKind.METHOD })
        assertTrue(suggestions.items.any { it.label == "calcDiscountHelper" && it.kind == CompletionKind.SNIPPET })

        val taxItem = suggestions.items.first { it.label == "calculateTax" }
        val (updated, nextCursor) = CodeCompletionEngine.applyCompletion(code, cursor, taxItem)
        assertTrue(updated.contains("val x = calculateTax()"))
        assertFalse(updated.contains("val x = calccalculateTax"))
        assertTrue(nextCursor > cursor)
    }

    @Test
    fun appSettings_defaultsHapticFeedbackEnabledToTrue() {
        val defaults = AppSettings()
        assertTrue(defaults.hapticFeedbackEnabled)
        val disabled = defaults.copy(hapticFeedbackEnabled = false)
        assertFalse(disabled.hapticFeedbackEnabled)
    }
}
