package com.example

import com.example.core.model.AgentMessage
import com.example.core.model.ApiStyle
import com.example.core.model.AuthScheme
import com.example.core.model.MessageRole
import com.example.core.model.ProviderPresets
import com.example.core.model.ProviderProfile
import com.example.core.model.ToolCallRecord
import com.example.core.model.ToolDefinition
import com.example.core.provider.HttpClientFactory
import com.example.core.provider.ProviderDiagnostics
import com.example.core.provider.ProviderRouter
import com.example.core.provider.ProviderStreamEvent
import com.example.core.provider.ProviderTurnRequest
import com.example.core.provider.ProviderTurnResponse
import com.example.core.storage.WorkspaceTemplate
import com.example.core.storage.WorkspaceTemplates
import com.example.core.tools.JGitManager
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class ProviderIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: HttpServer
    private var port: Int = 0
    private val capturedHeaders = CopyOnWriteArrayList<Map<String, List<String>>>()
    private val capturedPaths = CopyOnWriteArrayList<String>()
    private val capturedBodies = CopyOnWriteArrayList<String>()
    private val retryCounter = AtomicInteger(0)

    private val httpFactory = HttpClientFactory(globalAllowCleartextLocal = { true })
    private val router = ProviderRouter(httpFactory)

    @Before
    fun startServer() {
        capturedHeaders.clear()
        capturedPaths.clear()
        capturedBodies.clear()
        retryCounter.set(0)

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        port = server.address.port

        fun record(exchange: com.sun.net.httpserver.HttpExchange): String {
            capturedPaths.add(exchange.requestURI.toString())
            capturedHeaders.add(exchange.requestHeaders.entries.associate { it.key.lowercase() to it.value })
            val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            capturedBodies.add(body)
            return body
        }

        // OpenAI Chat Completions (stream + non-stream)
        server.createContext("/v1/chat/completions") { ex ->
            val body = record(ex)
            if (body.contains("\"stream\":true")) {
                val sse = listOf(
                    """data: {"id":"c1","choices":[{"delta":{"reasoning_content":"Thinking... ","tool_calls":[{"index":0,"id":"tc_1","type":"function","function":{"name":"read_file","arguments":"{\"path\":"}}]}}]}""",
                    """data: {"id":"c1","choices":[{"delta":{"content":"Done.","tool_calls":[{"index":0,"function":{"arguments":"\"Main.kt\"}"}}]},"finish_reason":"tool_calls"}],"usage":{"prompt_tokens":15,"completion_tokens":8}}""",
                    "data: [DONE]"
                ).joinToString("\n\n") + "\n\n"
                val bytes = sse.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "text/event-stream")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            } else {
                val json = """{"id":"c2","choices":[{"message":{"role":"assistant","content":"Hello","reasoning_content":"Reason"},"finish_reason":"stop"}],"usage":{"prompt_tokens":10,"completion_tokens":5}}"""
                val bytes = json.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
        }

        // OpenAI Responses API
        server.createContext("/v1/responses") { ex ->
            val body = record(ex)
            if (body.contains("\"stream\":true")) {
                val sse = listOf(
                    "event: response.output_text.delta\ndata: {\"delta\":\"Hi \"}",
                    "event: response.output_text.delta\ndata: {\"delta\":\"there\"}",
                    "event: response.output_item.added\ndata: {\"item\":{\"type\":\"function_call\",\"id\":\"fc_1\",\"call_id\":\"call_1\",\"name\":\"list_dir\"}}",
                    "event: response.function_call_arguments.delta\ndata: {\"item_id\":\"fc_1\",\"delta\":\"{\\\"path\\\":\\\".\\\"}\"}",
                    "event: response.completed\ndata: {\"response\":{\"id\":\"resp_99\",\"status\":\"completed\",\"usage\":{\"input_tokens\":14,\"output_tokens\":7}}}"
                ).joinToString("\n\n") + "\n\n"
                val bytes = sse.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "text/event-stream")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            } else {
                val json = """{"id":"resp_42","output":[{"type":"message","content":[{"type":"output_text","text":"OK"}]}],"usage":{"input_tokens":5,"output_tokens":2}}"""
                val bytes = json.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
        }

        // Anthropic Messages API
        server.createContext("/v1/messages") { ex ->
            record(ex)
            val sse = listOf(
                "event: message_start\ndata: {\"message\":{\"id\":\"msg_1\",\"usage\":{\"input_tokens\":20}}}",
                "event: content_block_start\ndata: {\"content_block\":{\"type\":\"thinking\"}}",
                "event: content_block_delta\ndata: {\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"Analyze\"}}",
                "event: content_block_delta\ndata: {\"delta\":{\"type\":\"signature_delta\",\"signature\":\"sig_abc\"}}",
                "event: content_block_stop\ndata: {}",
                "event: content_block_start\ndata: {\"content_block\":{\"type\":\"text\"}}",
                "event: content_block_delta\ndata: {\"delta\":{\"type\":\"text_delta\",\"text\":\"Patch ready\"}}",
                "event: content_block_stop\ndata: {}",
                "event: content_block_start\ndata: {\"content_block\":{\"type\":\"tool_use\",\"id\":\"tu_1\",\"name\":\"grep\"}}",
                "event: content_block_delta\ndata: {\"delta\":{\"type\":\"input_json_delta\",\"partial_json\":\"{\\\"pattern\\\":\\\"fun\\\"}\"}}",
                "event: content_block_stop\ndata: {}",
                "event: message_delta\ndata: {\"delta\":{\"stop_reason\":\"tool_use\"},\"usage\":{\"output_tokens\":9}}"
            ).joinToString("\n\n") + "\n\n"
            val bytes = sse.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }

        // Google Gemini API
        server.createContext("/v1beta/models/") { ex ->
            record(ex)
            if (ex.requestURI.toString().contains("streamGenerateContent")) {
                val sse = """data: {"candidates":[{"content":{"parts":[{"text":"Gemini OK"},{"functionCall":{"name":"find_files","args":{"glob":"*.kt"}}}]}}],"usageMetadata":{"promptTokenCount":11,"candidatesTokenCount":6}}""" + "\n\n"
                val bytes = sse.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "text/event-stream")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            } else {
                val json = """{"candidates":[{"content":{"parts":[{"text":"Hello Gemini"}]}}],"usageMetadata":{"promptTokenCount":5,"candidatesTokenCount":3}}"""
                val bytes = json.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
        }

        // Models endpoint
        server.createContext("/v1/models") { ex ->
            record(ex)
            val json = """{"data":[{"id":"model-alpha"},{"id":"model-beta"}]}"""
            val bytes = json.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }

        // Retry 429 then succeed
        server.createContext("/retry/chat/completions") { ex ->
            record(ex)
            if (retryCounter.getAndIncrement() == 0) {
                val err = """{"error":{"message":"Rate limited"}}""".toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Retry-After", "0")
                ex.sendResponseHeaders(429, err.size.toLong())
                ex.responseBody.use { it.write(err) }
            } else {
                val ok = """{"id":"ok","choices":[{"message":{"role":"assistant","content":"Recovered"}}],"usage":{"prompt_tokens":3,"completion_tokens":2}}""".toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, ok.size.toLong())
                ex.responseBody.use { it.write(ok) }
            }
        }

        // 401 unauthorized with echoed secret (must NOT retry and MUST redact secret)
        server.createContext("/unauth/chat/completions") { ex ->
            record(ex)
            val err = """{"error":{"message":"Invalid key SUPER_SECRET_XYZ"}}""".toByteArray(Charsets.UTF_8)
            ex.sendResponseHeaders(401, err.size.toLong())
            ex.responseBody.use { it.write(err) }
        }

        // Slow stream for cancellation test
        server.createContext("/slow/chat/completions") { ex ->
            record(ex)
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, 0)
            runCatching {
                ex.responseBody.use { out ->
                    repeat(50) { i ->
                        out.write("data: {\"choices\":[{\"delta\":{\"content\":\"chunk$i \"}}]}\n\n".toByteArray(Charsets.UTF_8))
                        out.flush()
                        Thread.sleep(100)
                    }
                }
            }
        }

        // Custom gateway path override
        server.createContext("/custom/gateway/run") { ex ->
            record(ex)
            val ok = """{"choices":[{"message":{"role":"assistant","content":"Gateway OK"}}],"usage":{"prompt_tokens":4,"completion_tokens":2}}""".toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, ok.size.toLong())
            ex.responseBody.use { it.write(ok) }
        }

        server.start()
    }

    @After
    fun stopServer() {
        server.stop(0)
    }

    @Test
    fun openAiChat_sseToolMergeReasoningAndUsage() = runBlocking {
        val profile = ProviderProfile(
            id = "oai",
            displayName = "OpenAI Local",
            baseUrl = "http://127.0.0.1:$port/v1",
            apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
            modelName = "gpt-test",
            authScheme = AuthScheme.BEARER,
            allowCleartextLocal = true,
            streamingEnabled = true
        )
        var final: ProviderTurnResponse? = null
        router.adapterFor(profile).streamTurn(
            ProviderTurnRequest(
                profile = profile,
                apiKey = "tok-123",
                systemPrompt = "sys",
                messages = listOf(AgentMessage("1", "s", MessageRole.USER, "Read Main.kt")),
                tools = listOf(ToolDefinition("read_file", "Read", """{"type":"object"}""", isReadOnly = true))
            )
        ).collect { ev ->
            if (ev is ProviderStreamEvent.Completed) final = ev.turn
        }
        assertNotNull(final)
        assertEquals("Done.", final!!.text)
        assertTrue(final!!.reasoningText.contains("Thinking"))
        assertEquals(1, final!!.toolCalls.size)
        assertEquals("read_file", final!!.toolCalls[0].name)
        assertEquals("""{"path":"Main.kt"}""", final!!.toolCalls[0].argumentsJson)
        assertEquals(23, final!!.usage.totalTokens)
        assertEquals("Bearer tok-123", capturedHeaders.last()["authorization"]?.first())
    }

    @Test
    fun openAiResponses_sseAndPreviousResponseId() = runBlocking {
        val profile = ProviderProfile(
            id = "resp",
            displayName = "Responses",
            baseUrl = "http://127.0.0.1:$port/v1",
            apiStyle = ApiStyle.OPENAI_RESPONSES,
            modelName = "o4-test",
            allowCleartextLocal = true,
            streamingEnabled = true,
            usePreviousResponseId = true
        )
        var final: ProviderTurnResponse? = null
        router.adapterFor(profile).streamTurn(
            ProviderTurnRequest(
                profile = profile,
                apiKey = "tok-r",
                systemPrompt = "sys",
                messages = listOf(
                    AgentMessage("1", "s", MessageRole.USER, "hi"),
                    AgentMessage("2", "s", MessageRole.TOOL, "ok", toolCalls = listOf(ToolCallRecord(id = "c1", name = "list_dir", argumentsJson = "{}", resultOutput = "files")), toolCallId = "c1", toolName = "list_dir")
                ),
                tools = emptyList(),
                previousResponseId = "resp_prev"
            )
        ).collect { if (it is ProviderStreamEvent.Completed) final = it.turn }

        assertNotNull(final)
        assertEquals("Hi there", final!!.text)
        assertEquals("resp_99", final!!.responseId)
        assertEquals("list_dir", final!!.toolCalls.first().name)
        assertEquals(21, final!!.usage.totalTokens)
        assertTrue(capturedBodies.last().contains("\"previous_response_id\":\"resp_prev\""))
    }

    @Test
    fun anthropicMessages_headersAndThinkingBlock() = runBlocking {
        val profile = ProviderProfile(
            id = "ant",
            displayName = "Anthropic",
            baseUrl = "http://127.0.0.1:$port/v1",
            apiStyle = ApiStyle.ANTHROPIC_MESSAGES,
            modelName = "claude-test",
            authScheme = AuthScheme.X_API_KEY,
            allowCleartextLocal = true,
            streamingEnabled = true
        )
        var final: ProviderTurnResponse? = null
        router.adapterFor(profile).streamTurn(
            ProviderTurnRequest(
                profile = profile,
                apiKey = "ant-secret",
                systemPrompt = "Be concise",
                messages = listOf(AgentMessage("1", "s", MessageRole.USER, "Find fun")),
                tools = emptyList()
            )
        ).collect { if (it is ProviderStreamEvent.Completed) final = it.turn }

        assertNotNull(final)
        assertEquals("Patch ready", final!!.text)
        assertEquals("Analyze", final!!.reasoningText)
        assertEquals("sig_abc", final!!.thinkingBlocks.firstOrNull()?.signature)
        assertEquals("grep", final!!.toolCalls.first().name)
        assertEquals(29, final!!.usage.totalTokens)
        assertEquals("ant-secret", capturedHeaders.last()["x-api-key"]?.first())
        assertTrue(capturedHeaders.last().containsKey("anthropic-version"))
    }

    @Test
    fun gemini_streamGenerateContentAndAuthHeader() = runBlocking {
        val profile = ProviderProfile(
            id = "gem",
            displayName = "Gemini",
            baseUrl = "http://127.0.0.1:$port/v1beta",
            apiStyle = ApiStyle.GEMINI_GENERATE_CONTENT,
            modelName = "gemini-2.5-flash",
            authScheme = AuthScheme.API_KEY,
            allowCleartextLocal = true,
            streamingEnabled = true
        )
        var final: ProviderTurnResponse? = null
        router.adapterFor(profile).streamTurn(
            ProviderTurnRequest(
                profile = profile,
                apiKey = "gem-key",
                systemPrompt = "sys",
                messages = listOf(AgentMessage("1", "s", MessageRole.USER, "Find kt files")),
                tools = emptyList()
            )
        ).collect { if (it is ProviderStreamEvent.Completed) final = it.turn }

        assertNotNull(final)
        assertEquals("Gemini OK", final!!.text)
        assertEquals("find_files", final!!.toolCalls.first().name)
        assertEquals(17, final!!.usage.totalTokens)
        assertEquals("gem-key", capturedHeaders.last()["x-goog-api-key"]?.first())
    }

    @Test
    fun retry429RecoversAnd401RedactsSecretWithoutRetry() = runBlocking {
        val retryProf = ProviderProfile(
            id = "r1",
            displayName = "Retry",
            baseUrl = "http://127.0.0.1:$port/retry",
            apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
            modelName = "m",
            allowCleartextLocal = true,
            streamingEnabled = false,
            maxRetries = 2
        )
        val ok = router.adapterFor(retryProf).completeTurn(
            ProviderTurnRequest(retryProf, "k", "sys", listOf(AgentMessage("1", "s", MessageRole.USER, "hi")), emptyList())
        )
        assertEquals("Recovered", ok.text)
        assertEquals(2, retryCounter.get())

        val unauthProf = retryProf.copy(id = "u1", baseUrl = "http://127.0.0.1:$port/unauth")
        val testRes = router.adapterFor(unauthProf).testConnection(unauthProf, "SUPER_SECRET_XYZ")
        assertFalse(testRes.success)
        assertEquals(401, testRes.httpStatus)
        assertFalse(testRes.rawBodyRedacted.contains("SUPER_SECRET_XYZ"))
    }

    @Test
    fun gatewayPathOverrideAndCustomHeadersAndModels() = runBlocking {
        val prof = ProviderProfile(
            id = "gw",
            displayName = "Gateway",
            baseUrl = "http://127.0.0.1:$port",
            apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
            pathOverride = "/custom/gateway/run",
            modelsPathOverride = "/v1/models",
            modelName = "gw-model",
            authScheme = AuthScheme.CUSTOM_HEADER,
            customAuthHeader = "X-Custom-Auth",
            extraHeaders = mapOf("X-Tenant" to "anvil"),
            allowCleartextLocal = true,
            streamingEnabled = false
        )
        val models = router.adapterFor(prof).fetchModels(prof, "gw-tok")
        assertEquals(listOf("model-alpha", "model-beta"), models.models)

        val turn = router.adapterFor(prof).completeTurn(
            ProviderTurnRequest(prof, "gw-tok", "sys", listOf(AgentMessage("1", "s", MessageRole.USER, "ping")), emptyList())
        )
        assertEquals("Gateway OK", turn.text)
        assertEquals("gw-tok", capturedHeaders.last()["x-custom-auth"]?.first())
        assertEquals("anvil", capturedHeaders.last()["x-tenant"]?.first())
    }

    @Test
    fun streamCancellationStopsPromptly() = runBlocking {
        val prof = ProviderProfile(
            id = "slow",
            displayName = "Slow",
            baseUrl = "http://127.0.0.1:$port/slow",
            apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
            modelName = "m",
            allowCleartextLocal = true,
            streamingEnabled = true
        )
        val job = launch {
            router.adapterFor(prof).streamTurn(
                ProviderTurnRequest(prof, "k", "sys", listOf(AgentMessage("1", "s", MessageRole.USER, "go")), emptyList())
            ).collect { }
        }
        delay(220)
        val t0 = System.currentTimeMillis()
        job.cancelAndJoin()
        assertTrue("Stream should cancel quickly", System.currentTimeMillis() - t0 < 2_000)
    }

    @Test
    fun offlineAdapterSelfTestSuiteAndPresetsAllValid() = runBlocking {
        assertTrue("Expected >= 15 presets", ProviderPresets.all.size >= 15)
        val report = ProviderDiagnostics.runOfflineAdapterSelfTests()
        assertTrue("All 4 adapter checks must pass: ${report.checks}", report.overallPassed)
        assertEquals(4, report.checks.size)
    }

    @Test
    fun jgitFullLifecycleAndWorkspaceTemplates() {
        val dir = tempFolder.newFolder("jgit-repo")
        WorkspaceTemplates.populate(dir, WorkspaceTemplate.KOTLIN, "DemoApp")
        assertTrue(File(dir, "ANVIL.md").exists())
        assertTrue(File(dir, "src/main/kotlin/Main.kt").exists())

        val git = JGitManager()
        assertTrue(git.initRepository(dir).isSuccess)
        assertTrue(git.add(dir, listOf(".")).isSuccess)
        assertTrue(git.commit(dir, "feat: initial template").isSuccess)

        val mainFile = File(dir, "src/main/kotlin/Main.kt")
        mainFile.appendText("// edit 1\n")
        assertFalse(git.status(dir).getOrThrow().isClean)

        // Stage then unstage
        assertTrue(git.add(dir, listOf("src/main/kotlin/Main.kt")).isSuccess)
        assertTrue(git.status(dir).getOrThrow().staged.isNotEmpty())
        assertTrue(git.unstage(dir, listOf("src/main/kotlin/Main.kt")).isSuccess)
        assertTrue(git.status(dir).getOrThrow().staged.isEmpty())

        // Stash save, list, apply, drop
        assertTrue(git.stashCreate(dir, "wip edit").isSuccess)
        val stashes = git.stashList(dir).getOrThrow()
        assertEquals(1, stashes.size)
        assertTrue(git.status(dir).getOrThrow().isClean)
        assertTrue(git.stashApply(dir, stashes.first().ref, dropAfter = true).isSuccess)
        assertTrue(git.stashList(dir).getOrThrow().isEmpty())

        // Branch, commit, merge, tag, commit detail
        assertTrue(git.checkoutBranch(dir, "feature-x", create = true).isSuccess)
        File(dir, "feature.txt").writeText("hello")
        assertTrue(git.add(dir, listOf("feature.txt")).isSuccess)
        assertTrue(git.commit(dir, "feat: add feature file").isSuccess)
        assertTrue(git.createTag(dir, "v0.1.0", "First milestone").isSuccess)
        assertEquals(1, git.listTags(dir).getOrThrow().size)

        val latest = git.log(dir, 5).getOrThrow().first()
        val detail = git.commitDetail(dir, latest.fullId).getOrThrow()
        assertTrue(detail.changedFiles.contains("feature.txt"))
        assertTrue(detail.diffText.contains("+hello"))

        val mainBranch = git.listBranches(dir).getOrThrow().first { it.name != "feature-x" }.name
        assertTrue(git.checkoutBranch(dir, mainBranch, create = false).isSuccess)
        assertTrue(git.mergeBranch(dir, "feature-x").isSuccess)
        assertTrue(File(dir, "feature.txt").exists())
    }
}
