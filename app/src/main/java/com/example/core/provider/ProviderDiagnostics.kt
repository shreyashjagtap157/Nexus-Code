package com.example.core.provider

import com.example.core.model.AgentMessage
import com.example.core.model.ApiStyle
import com.example.core.model.AuthScheme
import com.example.core.model.MessageRole
import com.example.core.model.ProviderProfile
import com.example.core.model.ToolDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean

data class DiagnosticCheck(
    val name: String,
    val passed: Boolean,
    val latencyMs: Long,
    val detail: String
)

data class ProviderDiagnosticReport(
    val targetLabel: String,
    val checks: List<DiagnosticCheck>,
    val overallPassed: Boolean = checks.all { it.passed }
)

/**
 * Runs live compatibility checks against a user-configured provider AND
 * self-tests all 4 wire-format adapters against an in-process loopback HTTP/SSE server.
 */
object ProviderDiagnostics {

    suspend fun runLiveCompatibilitySuite(
        router: ProviderRouter,
        httpFactory: HttpClientFactory,
        profile: ProviderProfile,
        apiKey: String
    ): ProviderDiagnosticReport = withContext(Dispatchers.IO) {
        val adapter = router.adapterFor(profile)
        val checks = mutableListOf<DiagnosticCheck>()

        // 1. URL & TLS Policy check
        val tUrl = System.currentTimeMillis()
        val urlRes = runCatching {
            val ep = profile.resolveEndpointUrl(streaming = profile.streamingEnabled)
            httpFactory.validateUrlSecurity(ep, profile)
            ep
        }
        checks.add(
            DiagnosticCheck(
                name = "URL & TLS Policy",
                passed = urlRes.isSuccess,
                latencyMs = System.currentTimeMillis() - tUrl,
                detail = urlRes.fold({ "Valid: $it" }, { it.message ?: "Invalid URL" })
            )
        )

        if (urlRes.isFailure) {
            return@withContext ProviderDiagnosticReport(profile.displayName, checks)
        }

        // 2. Models endpoint probe
        val tModels = System.currentTimeMillis()
        val modelsRes = adapter.fetchModels(profile, apiKey)
        checks.add(
            DiagnosticCheck(
                name = "Models Endpoint",
                passed = modelsRes.error == null,
                latencyMs = System.currentTimeMillis() - tModels,
                detail = if (modelsRes.error == null) "Found ${modelsRes.models.size} model(s)"
                else modelsRes.error.summary
            )
        )

        // 3. 1-token completion ping
        val testRes = adapter.testConnection(profile, apiKey)
        checks.add(
            DiagnosticCheck(
                name = "1-Token Completion",
                passed = testRes.success,
                latencyMs = testRes.latencyMs,
                detail = "HTTP ${testRes.httpStatus ?: "—"} — ${testRes.message}"
            )
        )

        // 4. Streaming SSE check
        val tStream = System.currentTimeMillis()
        val streamRes = runCatching {
            var completed = false
            var errMsg: String? = null
            var deltaCount = 0
            adapter.streamTurn(
                ProviderTurnRequest(
                    profile = profile.copy(streamingEnabled = true),
                    apiKey = apiKey,
                    systemPrompt = "Reply with OK.",
                    messages = listOf(AgentMessage("d1", "diag", MessageRole.USER, "Say OK")),
                    tools = emptyList(),
                    maxOutputTokens = 16
                )
            ).collect { ev ->
                when (ev) {
                    is ProviderStreamEvent.TextDelta -> deltaCount++
                    is ProviderStreamEvent.ReasoningDelta -> deltaCount++
                    is ProviderStreamEvent.Completed -> completed = true
                    is ProviderStreamEvent.Failed -> errMsg = ev.error.summary
                }
            }
            if (errMsg != null) throw RuntimeException(errMsg)
            if (!completed) throw RuntimeException("Stream ended without completion event.")
            "Stream OK ($deltaCount delta event(s))"
        }
        checks.add(
            DiagnosticCheck(
                name = "Streaming SSE",
                passed = streamRes.isSuccess,
                latencyMs = System.currentTimeMillis() - tStream,
                detail = streamRes.fold({ it }, { it.message ?: "Stream error" })
            )
        )

        // 5. Function/tool-calling schema probe
        val tTool = System.currentTimeMillis()
        val toolRes = runCatching {
            val turn = adapter.completeTurn(
                ProviderTurnRequest(
                    profile = profile.copy(streamingEnabled = false),
                    apiKey = apiKey,
                    systemPrompt = "You may call ping_tool if appropriate.",
                    messages = listOf(AgentMessage("d2", "diag", MessageRole.USER, "Call ping_tool with value hi.")),
                    tools = listOf(
                        ToolDefinition(
                            name = "ping_tool",
                            description = "Diagnostic ping tool",
                            parametersSchemaJson = """{"type":"object","properties":{"value":{"type":"string"}},"required":["value"]}""",
                            isReadOnly = true
                        )
                    ),
                    maxOutputTokens = 64
                )
            )
            if (turn.toolCalls.isNotEmpty()) "Tool call returned: ${turn.toolCalls.first().name}"
            else "Schema accepted (text response returned)"
        }
        checks.add(
            DiagnosticCheck(
                name = "Tool-Call Schema",
                passed = toolRes.isSuccess,
                latencyMs = System.currentTimeMillis() - tTool,
                detail = toolRes.fold({ it }, { it.message ?: "Tool probe failed" })
            )
        )

        ProviderDiagnosticReport(profile.displayName, checks)
    }

    /**
     * Spins up a temporary in-process loopback HTTP/SSE server and tests all 4 wire-format adapters
     * (OpenAI Chat, OpenAI Responses, Anthropic Messages, Google Gemini) end-to-end with zero network access.
     */
    suspend fun runOfflineAdapterSelfTests(): ProviderDiagnosticReport = withContext(Dispatchers.IO) {
        val localHttp = HttpClientFactory(globalAllowCleartextLocal = { true })
        val router = ProviderRouter(localHttp)
        val checks = mutableListOf<DiagnosticCheck>()
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val running = AtomicBoolean(true)
        val port = server.localPort

        val serverThread = Thread {
            while (running.get()) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                Thread {
                    socket.use { s ->
                        runCatching {
                            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                            val reqLine = reader.readLine() ?: return@use
                            var contentLen = 0
                            var line = reader.readLine()
                            while (!line.isNullOrEmpty()) {
                                if (line.lowercase().startsWith("content-length:")) {
                                    contentLen = line.substringAfter(':').trim().toIntOrNull() ?: 0
                                }
                                line = reader.readLine()
                            }
                            if (contentLen > 0) {
                                val buf = CharArray(contentLen)
                                reader.read(buf, 0, contentLen)
                            }
                            val path = reqLine.split(" ").getOrNull(1).orEmpty()
                            val writer = OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8)

                            fun sendSse(events: List<String>) {
                                val payload = events.joinToString("\n\n") + "\n\n"
                                writer.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\nContent-Length: ${payload.toByteArray(Charsets.UTF_8).size}\r\n\r\n$payload")
                                writer.flush()
                            }

                            when {
                                path.contains("/chat/completions") -> sendSse(
                                    listOf(
                                        """data: {"id":"cmpl-1","choices":[{"delta":{"reasoning_content":"Think ","tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"read_file","arguments":"{\"path\":"}}]}}]}""",
                                        """data: {"choices":[{"delta":{"content":"OK","tool_calls":[{"index":0,"function":{"arguments":"\"a.kt\"}"}}]},"finish_reason":"tool_calls"}],"usage":{"prompt_tokens":10,"completion_tokens":5}}""",
                                        "data: [DONE]"
                                    )
                                )
                                path.contains("/responses") -> sendSse(
                                    listOf(
                                        "event: response.output_text.delta\ndata: {\"delta\":\"OK\"}",
                                        "event: response.output_item.added\ndata: {\"item\":{\"type\":\"function_call\",\"id\":\"fc1\",\"call_id\":\"r1\",\"name\":\"list_dir\"}}",
                                        "event: response.function_call_arguments.delta\ndata: {\"item_id\":\"fc1\",\"delta\":\"{}\"}",
                                        "event: response.completed\ndata: {\"response\":{\"id\":\"resp_1\",\"status\":\"completed\",\"usage\":{\"input_tokens\":12,\"output_tokens\":6}}}"
                                    )
                                )
                                path.contains("/messages") -> sendSse(
                                    listOf(
                                        "event: message_start\ndata: {\"message\":{\"id\":\"m1\",\"usage\":{\"input_tokens\":9}}}",
                                        "event: content_block_start\ndata: {\"content_block\":{\"type\":\"thinking\"}}",
                                        "event: content_block_delta\ndata: {\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"Plan\"}}",
                                        "event: content_block_delta\ndata: {\"delta\":{\"type\":\"signature_delta\",\"signature\":\"sig1\"}}",
                                        "event: content_block_stop\ndata: {}",
                                        "event: content_block_start\ndata: {\"content_block\":{\"type\":\"text\"}}",
                                        "event: content_block_delta\ndata: {\"delta\":{\"type\":\"text_delta\",\"text\":\"OK\"}}",
                                        "event: content_block_stop\ndata: {}",
                                        "event: content_block_start\ndata: {\"content_block\":{\"type\":\"tool_use\",\"id\":\"tu1\",\"name\":\"grep\"}}",
                                        "event: content_block_delta\ndata: {\"delta\":{\"type\":\"input_json_delta\",\"partial_json\":\"{}\"}}",
                                        "event: content_block_stop\ndata: {}",
                                        "event: message_delta\ndata: {\"delta\":{\"stop_reason\":\"tool_use\"},\"usage\":{\"output_tokens\":7}}"
                                    )
                                )
                                path.contains("streamGenerateContent") -> sendSse(
                                    listOf(
                                        """data: {"candidates":[{"content":{"parts":[{"text":"OK"},{"functionCall":{"name":"find_files","args":{"glob":"*.kt"}}}]}}],"usageMetadata":{"promptTokenCount":8,"candidatesTokenCount":4}}"""
                                    )
                                )
                                else -> {
                                    val body = """{"data":[{"id":"demo-model"}]}"""
                                    writer.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nConnection: close\r\nContent-Length: ${body.length}\r\n\r\n$body")
                                    writer.flush()
                                }
                            }
                        }
                    }
                }.apply { isDaemon = true; start() }
            }
        }.apply { isDaemon = true; start() }

        try {
            val base = "http://127.0.0.1:$port/v1"
            val cases = listOf(
                Triple("OpenAI Chat SSE + Tool Merge", ApiStyle.OPENAI_CHAT_COMPLETIONS, "read_file"),
                Triple("OpenAI Responses SSE", ApiStyle.OPENAI_RESPONSES, "list_dir"),
                Triple("Anthropic Messages + Thinking", ApiStyle.ANTHROPIC_MESSAGES, "grep"),
                Triple("Google Gemini SSE + Tool Call", ApiStyle.GEMINI_GENERATE_CONTENT, "find_files")
            )
            for ((label, style, expectedTool) in cases) {
                val t0 = System.currentTimeMillis()
                val prof = ProviderProfile(
                    id = "self_${style.name}",
                    displayName = label,
                    baseUrl = base,
                    apiStyle = style,
                    modelName = "self-test-model",
                    authScheme = if (style == ApiStyle.ANTHROPIC_MESSAGES) AuthScheme.X_API_KEY else AuthScheme.BEARER,
                    allowCleartextLocal = true,
                    streamingEnabled = true
                )
                val res = runCatching {
                    var final: ProviderTurnResponse? = null
                    router.adapterFor(prof).streamTurn(
                        ProviderTurnRequest(
                            profile = prof,
                            apiKey = "test-key",
                            systemPrompt = "test",
                            messages = listOf(AgentMessage("u1", "s1", MessageRole.USER, "hi")),
                            tools = emptyList()
                        )
                    ).collect { ev ->
                        if (ev is ProviderStreamEvent.Completed) final = ev.turn
                        if (ev is ProviderStreamEvent.Failed) throw RuntimeException(ev.error.summary)
                    }
                    val turn = final ?: throw RuntimeException("No completion event")
                    check(turn.text.contains("OK")) { "Missing text delta" }
                    check(turn.toolCalls.any { it.name == expectedTool }) { "Missing tool '$expectedTool'" }
                    check(turn.usage.totalTokens > 0) { "Missing token usage" }
                    "SSE + tool '$expectedTool' + ${turn.usage.totalTokens} tok verified"
                }
                checks.add(
                    DiagnosticCheck(
                        name = label,
                        passed = res.isSuccess,
                        latencyMs = System.currentTimeMillis() - t0,
                        detail = res.fold({ it }, { it.message ?: "Failed" })
                    )
                )
            }
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.interrupt()
        }

        ProviderDiagnosticReport("All 4 Wire-Format Adapters (Loopback)", checks)
    }
}
