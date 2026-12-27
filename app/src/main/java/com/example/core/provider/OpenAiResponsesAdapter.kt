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

class OpenAiResponsesAdapter(
    private val httpFactory: HttpClientFactory
) : LlmProviderAdapter {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun buildRequestBody(request: ProviderTurnRequest, stream: Boolean): String {
        val usePrev = request.profile.usePreviousResponseId && !request.previousResponseId.isNullOrBlank()
        val messagesToSend = if (usePrev) {
            // Only send the newest trailing user/tool items since previous_response_id holds prior state
            val lastAssistantIdx = request.messages.indexOfLast { it.role == MessageRole.ASSISTANT }
            if (lastAssistantIdx >= 0) request.messages.drop(lastAssistantIdx + 1) else request.messages
        } else {
            request.messages
        }

        val inputItems = buildJsonArray {
            messagesToSend.forEach { msg ->
                when (msg.role) {
                    MessageRole.SYSTEM -> add(buildJsonObject {
                        put("type", "message")
                        put("role", "developer")
                        put("content", msg.text)
                    })
                    MessageRole.USER -> add(buildJsonObject {
                        put("type", "message")
                        put("role", "user")
                        put("content", msg.text)
                    })
                    MessageRole.ASSISTANT -> {
                        if (msg.text.isNotEmpty()) {
                            add(buildJsonObject {
                                put("type", "message")
                                put("role", "assistant")
                                put("content", msg.text)
                            })
                        }
                        msg.toolCalls.forEach { tc ->
                            add(buildJsonObject {
                                put("type", "function_call")
                                put("call_id", tc.id)
                                put("name", tc.name)
                                put("arguments", tc.argumentsJson.ifBlank { "{}" })
                            })
                        }
                    }
                    MessageRole.TOOL -> add(buildJsonObject {
                        put("type", "function_call_output")
                        put("call_id", msg.toolCallId ?: "unknown")
                        put("output", msg.text)
                    })
                }
            }
        }

        return buildJsonObject {
            put("model", request.profile.modelName)
            if (request.systemPrompt.isNotBlank()) {
                put("instructions", request.systemPrompt)
            }
            if (usePrev) {
                put("previous_response_id", request.previousResponseId)
            }
            put("input", inputItems)
            put("stream", stream)
            if (request.profile.reasoningEffort != ReasoningEffort.NONE || request.profile.reasoningSummary.isNotBlank()) {
                put("reasoning", buildJsonObject {
                    if (request.profile.reasoningEffort != ReasoningEffort.NONE) {
                        put("effort", request.profile.reasoningEffort.wireValue)
                    }
                    if (request.profile.reasoningSummary.isNotBlank()) {
                        put("summary", request.profile.reasoningSummary)
                    }
                })
            }
            if (request.tools.isNotEmpty()) {
                put("tools", buildJsonArray {
                    request.tools.forEach { t ->
                        add(buildJsonObject {
                            put("type", "function")
                            put("name", t.name)
                            put("description", t.description)
                            val schema = JsonUtils.parseObjectOrNull(t.parametersSchemaJson)
                                ?: buildJsonObject { put("type", "object"); put("properties", JsonObject(emptyMap())) }
                            put("parameters", schema)
                        })
                    }
                })
            }
        }.toString()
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
        val req = httpFactory.applyAuthHeaders(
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
                    val acc = ResponsesStreamAccumulator()
                    var failed = false
                    SseReader.readEvents(resp) { ev ->
                        val events = acc.consume(ev.event, ev.data)
                        events.forEach {
                            if (it is ProviderStreamEvent.Failed) failed = true
                            trySend(it)
                        }
                    }
                    if (!failed) {
                        trySend(ProviderStreamEvent.Completed(acc.finish()))
                    }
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
                val req = httpFactory.applyAuthHeaders(
                    Request.Builder().url(url).post(buildRequestBody(request, stream = false).toRequestBody(jsonMedia)),
                    request.profile,
                    request.apiKey
                ).build()
                httpFactory.clientFor(request.profile).newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ProviderException(ProviderErrorMapper.mapHttpError(resp.code, raw, request.apiKey))
                    }
                    parseResponseObject(raw)
                }
            })
        }

    fun parseResponseObject(rawJson: String): ProviderTurnResponse {
        val root = JsonUtils.parseObjectOrNull(rawJson)
            ?: throw ProviderException(ProviderErrorMapper.mapHttpError(500, rawJson, ""))
        val textBuf = StringBuilder()
        val reasoningBuf = StringBuilder()
        val toolCalls = mutableListOf<ToolCallRecord>()

        (root["output"] as? JsonArray)?.forEach { itemEl ->
            val item = itemEl.jsonObject
            when (item.stringOrNull("type")) {
                "message" -> {
                    (item["content"] as? JsonArray)?.forEach { c ->
                        val co = c.jsonObject
                        if (co.stringOrNull("type") == "output_text") {
                            textBuf.append(co.stringOrNull("text").orEmpty())
                        }
                    }
                }
                "function_call" -> {
                    toolCalls.add(
                        ToolCallRecord(
                            id = item.stringOrNull("call_id") ?: item.stringOrNull("id").orEmpty(),
                            name = item.stringOrNull("name").orEmpty(),
                            argumentsJson = item.stringOrNull("arguments") ?: "{}"
                        )
                    )
                }
                "reasoning" -> {
                    (item["summary"] as? JsonArray)?.forEach { s ->
                        reasoningBuf.append(s.jsonObject.stringOrNull("text").orEmpty())
                    }
                }
            }
        }
        return ProviderTurnResponse(
            text = textBuf.toString().ifBlank { root.stringOrNull("output_text").orEmpty() },
            reasoningText = reasoningBuf.toString(),
            toolCalls = toolCalls,
            usage = parseUsage(root["usage"] as? JsonObject),
            responseId = root.stringOrNull("id"),
            stopReason = root.stringOrNull("status")
        )
    }

    override suspend fun fetchModels(profile: ProviderProfile, apiKey: String): ModelListResult =
        OpenAiChatCompletionsAdapter(httpFactory).fetchModels(profile, apiKey)

    override suspend fun testConnection(profile: ProviderProfile, apiKey: String): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            runCatching {
                val url = profile.resolveEndpointUrl(streaming = false)
                httpFactory.validateUrlSecurity(url, profile)
                val body = buildJsonObject {
                    put("model", profile.modelName)
                    put("max_output_tokens", 16)
                    put("input", "ping")
                }.toString()
                val req = httpFactory.applyAuthHeaders(
                    Request.Builder().url(url).post(body.toRequestBody(jsonMedia)),
                    profile,
                    apiKey
                ).build()
                httpFactory.clientFor(profile).newCall(req).execute().use { resp ->
                    val raw = JsonUtils.redactSecret(resp.body?.string().orEmpty(), apiKey).take(3000)
                    val latency = System.currentTimeMillis() - start
                    if (resp.isSuccessful) {
                        val parsed = runCatching { parseResponseObject(raw) }.getOrNull()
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

    class ResponsesStreamAccumulator {
        private val textBuf = StringBuilder()
        private val reasoningBuf = StringBuilder()
        private val callNames = mutableMapOf<String, String>()
        private val callIds = mutableMapOf<String, String>()
        private val callArgs = mutableMapOf<String, StringBuilder>()
        private var usage = TokenUsage()
        private var responseId: String? = null
        private var status: String? = null

        fun consume(eventName: String?, dataJson: String): List<ProviderStreamEvent> {
            val root = JsonUtils.parseObjectOrNull(dataJson) ?: return emptyList()
            val type = eventName ?: root.stringOrNull("type") ?: return emptyList()
            return when (type) {
                "response.output_text.delta" -> {
                    val delta = root.stringOrNull("delta").orEmpty()
                    textBuf.append(delta)
                    if (delta.isNotEmpty()) listOf(ProviderStreamEvent.TextDelta(delta)) else emptyList()
                }
                "response.reasoning_summary_text.delta" -> {
                    val delta = root.stringOrNull("delta").orEmpty()
                    reasoningBuf.append(delta)
                    if (delta.isNotEmpty()) listOf(ProviderStreamEvent.ReasoningDelta(delta)) else emptyList()
                }
                "response.output_item.added" -> {
                    val item = root["item"] as? JsonObject
                    if (item?.stringOrNull("type") == "function_call") {
                        val key = item.stringOrNull("id") ?: item.stringOrNull("call_id") ?: ""
                        callIds[key] = item.stringOrNull("call_id") ?: key
                        callNames[key] = item.stringOrNull("name").orEmpty()
                        callArgs.getOrPut(key) { StringBuilder() }
                    }
                    emptyList()
                }
                "response.function_call_arguments.delta" -> {
                    val itemId = root.stringOrNull("item_id") ?: ""
                    val delta = root.stringOrNull("delta").orEmpty()
                    callArgs.getOrPut(itemId) { StringBuilder() }.append(delta)
                    emptyList()
                }
                "response.completed" -> {
                    val respObj = root["response"] as? JsonObject
                    responseId = respObj?.stringOrNull("id") ?: responseId
                    status = respObj?.stringOrNull("status") ?: "completed"
                    (respObj?.get("usage") as? JsonObject)?.let { usage = parseUsage(it) }
                    emptyList()
                }
                "response.failed", "error" -> {
                    val errObj = (root["response"] as? JsonObject)?.get("error") as? JsonObject
                        ?: root["error"] as? JsonObject
                    val msg = errObj?.stringOrNull("message") ?: root.stringOrNull("message") ?: "Responses API stream error"
                    listOf(ProviderStreamEvent.Failed(ProviderErrorInfo(null, msg, dataJson.take(2000))))
                }
                else -> emptyList()
            }
        }

        fun finish(): ProviderTurnResponse {
            val calls = callNames.entries.map { (key, name) ->
                ToolCallRecord(
                    id = callIds[key] ?: key,
                    name = name,
                    argumentsJson = callArgs[key]?.toString().orEmpty().ifBlank { "{}" }
                )
            }.filter { it.name.isNotBlank() }
            return ProviderTurnResponse(
                text = textBuf.toString(),
                reasoningText = reasoningBuf.toString(),
                toolCalls = calls,
                usage = usage,
                responseId = responseId,
                stopReason = status
            )
        }
    }

    companion object {
        fun parseUsage(usageObj: JsonObject?): TokenUsage {
            if (usageObj == null) return TokenUsage()
            val outDetails = usageObj["output_tokens_details"] as? JsonObject
            val inDetails = usageObj["input_tokens_details"] as? JsonObject
            return TokenUsage(
                inputTokens = usageObj.intOrNull("input_tokens") ?: 0,
                outputTokens = usageObj.intOrNull("output_tokens") ?: 0,
                reasoningTokens = outDetails?.intOrNull("reasoning_tokens") ?: 0,
                cachedTokens = inDetails?.intOrNull("cached_tokens") ?: 0
            )
        }
    }
}
