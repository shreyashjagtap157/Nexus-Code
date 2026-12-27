package com.example.core.provider

import com.example.core.model.ConnectionTestResult
import com.example.core.model.JsonUtils
import com.example.core.model.JsonUtils.intOrNull
import com.example.core.model.JsonUtils.stringOrNull
import com.example.core.model.MessageRole
import com.example.core.model.ModelListResult
import com.example.core.model.ProviderErrorInfo
import com.example.core.model.ProviderProfile
import com.example.core.model.ReasoningEffort
import com.example.core.model.ThinkingBlock
import com.example.core.model.TokenUsage
import com.example.core.model.ToolCallRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class AnthropicMessagesAdapter(
    private val httpFactory: HttpClientFactory
) : LlmProviderAdapter {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun buildRequestBody(request: ProviderTurnRequest, stream: Boolean): String {
        val messagesArr = buildJsonArray {
            request.messages.filter { it.role != MessageRole.SYSTEM }.forEach { msg ->
                when (msg.role) {
                    MessageRole.USER -> add(buildJsonObject {
                        put("role", "user")
                        put("content", msg.text)
                    })
                    MessageRole.ASSISTANT -> add(buildJsonObject {
                        put("role", "assistant")
                        put("content", buildJsonArray {
                            // Preserve extended thinking blocks verbatim when sent back
                            msg.thinkingBlocks.forEach { tb ->
                                if (tb.redactedData != null) {
                                    add(buildJsonObject {
                                        put("type", "redacted_thinking")
                                        put("data", tb.redactedData)
                                    })
                                } else {
                                    add(buildJsonObject {
                                        put("type", "thinking")
                                        put("thinking", tb.text)
                                        tb.signature?.let { put("signature", it) }
                                    })
                                }
                            }
                            if (msg.text.isNotEmpty()) {
                                add(buildJsonObject {
                                    put("type", "text")
                                    put("text", msg.text)
                                })
                            }
                            msg.toolCalls.forEach { tc ->
                                add(buildJsonObject {
                                    put("type", "tool_use")
                                    put("id", tc.id)
                                    put("name", tc.name)
                                    put("input", JsonUtils.parseObjectOrNull(tc.argumentsJson) ?: JsonObject(emptyMap()))
                                })
                            }
                        })
                    })
                    MessageRole.TOOL -> add(buildJsonObject {
                        put("role", "user")
                        put("content", buildJsonArray {
                            add(buildJsonObject {
                                put("type", "tool_result")
                                put("tool_use_id", msg.toolCallId ?: "unknown")
                                put("content", msg.text)
                            })
                        })
                    })
                    MessageRole.SYSTEM -> Unit
                }
            }
        }

        return buildJsonObject {
            put("model", request.profile.modelName)
            put("max_tokens", request.maxOutputTokens)
            if (request.systemPrompt.isNotBlank()) {
                put("system", request.systemPrompt)
            }
            put("stream", stream)
            if (request.profile.reasoningEffort != ReasoningEffort.NONE) {
                val budget = when (request.profile.reasoningEffort) {
                    ReasoningEffort.LOW -> 2048
                    ReasoningEffort.MEDIUM -> 4096
                    ReasoningEffort.HIGH -> 8192
                    ReasoningEffort.NONE -> 0
                }
                if (budget > 0) {
                    put("thinking", buildJsonObject {
                        put("type", "enabled")
                        put("budget_tokens", budget)
                    })
                }
            }
            put("messages", messagesArr)
            if (request.tools.isNotEmpty()) {
                put("tools", buildJsonArray {
                    request.tools.forEach { t ->
                        add(buildJsonObject {
                            put("name", t.name)
                            put("description", t.description)
                            put(
                                "input_schema",
                                JsonUtils.parseObjectOrNull(t.parametersSchemaJson)
                                    ?: buildJsonObject { put("type", "object"); put("properties", JsonObject(emptyMap())) }
                            )
                        })
                    }
                })
            }
        }.toString()
    }

    private fun buildHeaders(builder: Request.Builder, profile: ProviderProfile, apiKey: String): Request.Builder {
        builder.header("content-type", "application/json")
        builder.header("anthropic-version", profile.anthropicVersion.ifBlank { "2023-06-01" })
        return httpFactory.applyAuthHeaders(builder, profile, apiKey)
    }

    override fun streamTurn(request: ProviderTurnRequest): Flow<ProviderStreamEvent> = callbackFlow {
        val url = request.profile.resolveEndpointUrl(streaming = true)
        try {
            httpFactory.validateUrlSecurity(url, request.profile)
        } catch (t: ProviderException) {
            trySend(ProviderStreamEvent.Failed(t.info))
            close()
            return@callbackFlow
        }
        val req = buildHeaders(
            Request.Builder().url(url).post(buildRequestBody(request, stream = true).toRequestBody(jsonMedia))
                .header("Accept", "text/event-stream"),
            request.profile,
            request.apiKey
        ).build()

        val call = httpFactory.clientFor(request.profile).newCall(req)
        val worker = Thread {
            try {
                call.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val raw = resp.body?.string().orEmpty()
                        trySend(ProviderStreamEvent.Failed(ProviderErrorMapper.mapHttpError(resp.code, raw, request.apiKey)))
                        close()
                        return@use
                    }
                    val acc = AnthropicStreamAccumulator()
                    var failed = false
                    SseReader.readEvents(resp) { ev ->
                        val out = acc.consume(ev.event, ev.data)
                        out.forEach {
                            if (it is ProviderStreamEvent.Failed) failed = true
                            trySend(it)
                        }
                    }
                    if (!failed) trySend(ProviderStreamEvent.Completed(acc.finish()))
                    close()
                }
            } catch (t: Throwable) {
                if (!call.isCanceled()) {
                    trySend(ProviderStreamEvent.Failed(ProviderErrorMapper.mapNetworkError(t)))
                }
                close()
            }
        }.apply { isDaemon = true; start() }

        awaitClose {
            call.cancel()
            worker.interrupt()
        }
    }

    override suspend fun completeTurn(request: ProviderTurnRequest): ProviderTurnResponse =
        withContext(Dispatchers.IO) {
            RetryPolicy.executeWithRetry(maxRetries = request.profile.maxRetries, block = {
                val url = request.profile.resolveEndpointUrl(streaming = false)
                httpFactory.validateUrlSecurity(url, request.profile)
                val req = buildHeaders(
                    Request.Builder().url(url).post(buildRequestBody(request, stream = false).toRequestBody(jsonMedia)),
                    request.profile,
                    request.apiKey
                ).build()
                httpFactory.clientFor(request.profile).newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ProviderException(ProviderErrorMapper.mapHttpError(resp.code, raw, request.apiKey))
                    }
                    parseResponse(raw)
                }
            })
        }

    fun parseResponse(rawJson: String): ProviderTurnResponse {
        val root = JsonUtils.parseObjectOrNull(rawJson)
            ?: throw ProviderException(ProviderErrorMapper.mapHttpError(500, rawJson, ""))
        val textBuf = StringBuilder()
        val reasoningBuf = StringBuilder()
        val thinkingBlocks = mutableListOf<ThinkingBlock>()
        val toolCalls = mutableListOf<ToolCallRecord>()

        (root["content"] as? JsonArray)?.forEach { el ->
            val b = el.jsonObject
            when (b.stringOrNull("type")) {
                "text" -> textBuf.append(b.stringOrNull("text").orEmpty())
                "thinking" -> {
                    val t = b.stringOrNull("thinking").orEmpty()
                    reasoningBuf.append(t)
                    thinkingBlocks.add(ThinkingBlock(t, signature = b.stringOrNull("signature")))
                }
                "redacted_thinking" -> {
                    thinkingBlocks.add(ThinkingBlock("", redactedData = b.stringOrNull("data")))
                }
                "tool_use" -> {
                    val inputObj = b["input"]?.toString() ?: "{}"
                    toolCalls.add(
                        ToolCallRecord(
                            id = b.stringOrNull("id").orEmpty(),
                            name = b.stringOrNull("name").orEmpty(),
                            argumentsJson = inputObj
                        )
                    )
                }
            }
        }
        val usageObj = root["usage"] as? JsonObject
        val usage = TokenUsage(
            inputTokens = usageObj?.intOrNull("input_tokens") ?: 0,
            outputTokens = usageObj?.intOrNull("output_tokens") ?: 0,
            cachedTokens = usageObj?.intOrNull("cache_read_input_tokens") ?: 0
        )
        return ProviderTurnResponse(
            text = textBuf.toString(),
            reasoningText = reasoningBuf.toString(),
            thinkingBlocks = thinkingBlocks,
            toolCalls = toolCalls,
            usage = usage,
            responseId = root.stringOrNull("id"),
            stopReason = root.stringOrNull("stop_reason")
        )
    }

    override suspend fun fetchModels(profile: ProviderProfile, apiKey: String): ModelListResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = profile.resolveModelsUrl()
                httpFactory.validateUrlSecurity(url, profile)
                val req = buildHeaders(Request.Builder().url(url).get(), profile, apiKey).build()
                httpFactory.clientFor(profile).newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ProviderException(ProviderErrorMapper.mapHttpError(resp.code, raw, apiKey))
                    }
                    val root = JsonUtils.parseObjectOrNull(raw)
                    val ids = (root?.get("data") as? JsonArray)?.mapNotNull {
                        it.jsonObject.stringOrNull("id")
                    }?.sorted().orEmpty()
                    ModelListResult(ids)
                }
            }.getOrElse { t ->
                val info = (t as? ProviderException)?.info ?: ProviderErrorMapper.mapNetworkError(t)
                ModelListResult(emptyList(), info)
            }
        }

    override suspend fun testConnection(profile: ProviderProfile, apiKey: String): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            runCatching {
                val url = profile.resolveEndpointUrl(streaming = false)
                httpFactory.validateUrlSecurity(url, profile)
                val body = buildJsonObject {
                    put("model", profile.modelName)
                    put("max_tokens", 1)
                    put("messages", buildJsonArray {
                        add(buildJsonObject { put("role", "user"); put("content", "ping") })
                    })
                }.toString()
                val req = buildHeaders(Request.Builder().url(url).post(body.toRequestBody(jsonMedia)), profile, apiKey).build()
                httpFactory.clientFor(profile).newCall(req).execute().use { resp ->
                    val raw = JsonUtils.redactSecret(resp.body?.string().orEmpty(), apiKey).take(3000)
                    val latency = System.currentTimeMillis() - start
                    if (resp.isSuccessful) {
                        val parsed = runCatching { parseResponse(raw) }.getOrNull()
                        ConnectionTestResult(true, resp.code, latency, "Connected (${resp.code}) in ${latency}ms", raw, parsed?.usage)
                    } else {
                        val err = ProviderErrorMapper.mapHttpError(resp.code, raw, apiKey)
                        ConnectionTestResult(false, resp.code, latency, err.summary, err.rawDetails)
                    }
                }
            }.getOrElse { t ->
                val info = (t as? ProviderException)?.info ?: ProviderErrorMapper.mapNetworkError(t)
                ConnectionTestResult(false, info.httpStatus, System.currentTimeMillis() - start, info.summary, info.rawDetails)
            }
        }

    class AnthropicStreamAccumulator {
        private val textBuf = StringBuilder()
        private val reasoningBuf = StringBuilder()
        private val thinkingBlocks = mutableListOf<ThinkingBlock>()
        private val toolCalls = mutableListOf<ToolCallRecord>()
        private var currentType: String? = null
        private var currentToolId = ""
        private var currentToolName = ""
        private val currentToolArgs = StringBuilder()
        private val currentThinkingText = StringBuilder()
        private var currentThinkingSig: String? = null
        private var inputTokens = 0
        private var outputTokens = 0
        private var cachedTokens = 0
        private var messageId: String? = null
        private var stopReason: String? = null

        fun consume(eventName: String?, dataJson: String): List<ProviderStreamEvent> {
            val root = JsonUtils.parseObjectOrNull(dataJson) ?: return emptyList()
            val type = eventName ?: root.stringOrNull("type") ?: return emptyList()
            val out = mutableListOf<ProviderStreamEvent>()

            when (type) {
                "message_start" -> {
                    val msg = root["message"] as? JsonObject
                    messageId = msg?.stringOrNull("id")
                    val u = msg?.get("usage") as? JsonObject
                    inputTokens = u?.intOrNull("input_tokens") ?: inputTokens
                    cachedTokens = u?.intOrNull("cache_read_input_tokens") ?: cachedTokens
                }
                "content_block_start" -> {
                    val block = root["content_block"] as? JsonObject
                    currentType = block?.stringOrNull("type")
                    when (currentType) {
                        "tool_use" -> {
                            currentToolId = block?.stringOrNull("id").orEmpty()
                            currentToolName = block?.stringOrNull("name").orEmpty()
                            currentToolArgs.clear()
                        }
                        "thinking" -> {
                            currentThinkingText.clear()
                            currentThinkingSig = null
                        }
                        "redacted_thinking" -> {
                            thinkingBlocks.add(ThinkingBlock("", redactedData = block?.stringOrNull("data")))
                        }
                    }
                }
                "content_block_delta" -> {
                    val delta = root["delta"] as? JsonObject
                    when (delta?.stringOrNull("type")) {
                        "text_delta" -> {
                            val t = delta.stringOrNull("text").orEmpty()
                            textBuf.append(t)
                            if (t.isNotEmpty()) out.add(ProviderStreamEvent.TextDelta(t))
                        }
                        "input_json_delta" -> {
                            currentToolArgs.append(delta.stringOrNull("partial_json").orEmpty())
                        }
                        "thinking_delta" -> {
                            val th = delta.stringOrNull("thinking").orEmpty()
                            currentThinkingText.append(th)
                            reasoningBuf.append(th)
                            if (th.isNotEmpty()) out.add(ProviderStreamEvent.ReasoningDelta(th))
                        }
                        "signature_delta" -> {
                            currentThinkingSig = delta.stringOrNull("signature")
                        }
                    }
                }
                "content_block_stop" -> {
                    when (currentType) {
                        "tool_use" -> if (currentToolName.isNotBlank()) {
                            toolCalls.add(ToolCallRecord(currentToolId, currentToolName, currentToolArgs.toString().ifBlank { "{}" }))
                        }
                        "thinking" -> {
                            thinkingBlocks.add(ThinkingBlock(currentThinkingText.toString(), signature = currentThinkingSig))
                        }
                    }
                    currentType = null
                }
                "message_delta" -> {
                    val d = root["delta"] as? JsonObject
                    d?.stringOrNull("stop_reason")?.let { stopReason = it }
                    val u = root["usage"] as? JsonObject
                    u?.intOrNull("output_tokens")?.let { outputTokens = it }
                }
                "error" -> {
                    val err = root["error"] as? JsonObject
                    val msg = err?.stringOrNull("message") ?: "Anthropic streaming error"
                    out.add(ProviderStreamEvent.Failed(ProviderErrorInfo(null, msg, dataJson.take(2000))))
                }
            }
            return out
        }

        fun finish(): ProviderTurnResponse = ProviderTurnResponse(
            text = textBuf.toString(),
            reasoningText = reasoningBuf.toString(),
            thinkingBlocks = thinkingBlocks,
            toolCalls = toolCalls,
            usage = TokenUsage(inputTokens = inputTokens, outputTokens = outputTokens, cachedTokens = cachedTokens),
            responseId = messageId,
            stopReason = stopReason
        )
    }
}
