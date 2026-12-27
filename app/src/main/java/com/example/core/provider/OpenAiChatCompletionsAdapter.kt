package com.example.core.provider

import com.example.core.model.ConnectionTestResult
import com.example.core.model.JsonUtils
import com.example.core.model.JsonUtils.intOrNull
import com.example.core.model.JsonUtils.stringOrNull
import com.example.core.model.MessageRole
import com.example.core.model.ModelListResult
import com.example.core.model.ProviderProfile
import com.example.core.model.ReasoningEffort
import com.example.core.model.TokenUsage
import com.example.core.model.ToolCallRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class OpenAiChatCompletionsAdapter(
    private val httpFactory: HttpClientFactory
) : LlmProviderAdapter {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun buildRequestBody(request: ProviderTurnRequest, stream: Boolean): String {
        val messagesArr = buildJsonArray {
            if (request.systemPrompt.isNotBlank()) {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", request.systemPrompt)
                })
            }
            request.messages.forEach { msg ->
                when (msg.role) {
                    MessageRole.SYSTEM -> add(buildJsonObject {
                        put("role", "system")
                        put("content", msg.text)
                    })
                    MessageRole.USER -> add(buildJsonObject {
                        put("role", "user")
                        put("content", msg.text)
                    })
                    MessageRole.ASSISTANT -> add(buildJsonObject {
                        put("role", "assistant")
                        if (msg.text.isNotEmpty() || msg.toolCalls.isEmpty()) {
                            put("content", msg.text)
                        }
                        if (msg.toolCalls.isNotEmpty()) {
                            put("tool_calls", buildJsonArray {
                                msg.toolCalls.forEach { tc ->
                                    add(buildJsonObject {
                                        put("id", tc.id)
                                        put("type", "function")
                                        put("function", buildJsonObject {
                                            put("name", tc.name)
                                            put("arguments", tc.argumentsJson.ifBlank { "{}" })
                                        })
                                    })
                                }
                            })
                        }
                    })
                    MessageRole.TOOL -> add(buildJsonObject {
                        put("role", "tool")
                        put("tool_call_id", msg.toolCallId ?: "unknown")
                        put("content", msg.text)
                    })
                }
            }
        }

        return buildJsonObject {
            put("model", request.profile.modelName)
            put("messages", messagesArr)
            put("stream", stream)
            if (stream) {
                put("stream_options", buildJsonObject { put("include_usage", true) })
            }
            if (request.profile.reasoningEffort != ReasoningEffort.NONE) {
                put("reasoning_effort", request.profile.reasoningEffort.wireValue)
            }
            if (request.tools.isNotEmpty()) {
                put("tools", buildJsonArray {
                    request.tools.forEach { t ->
                        add(buildJsonObject {
                            put("type", "function")
                            put("function", buildJsonObject {
                                put("name", t.name)
                                put("description", t.description)
                                val schema = JsonUtils.parseObjectOrNull(t.parametersSchemaJson)
                                    ?: buildJsonObject { put("type", "object"); put("properties", JsonObject(emptyMap())) }
                                put("parameters", schema)
                            })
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
        val body = buildRequestBody(request, stream = true).toRequestBody(jsonMedia)
        val req = httpFactory.applyAuthHeaders(
            Request.Builder().url(url).post(body).header("Accept", "text/event-stream"),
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
                    val parser = ChatStreamAccumulator()
                    SseReader.readEvents(resp) { ev ->
                        val payload = ev.data.trim()
                        if (payload == "[DONE]") return@readEvents
                        val events = parser.consume(payload)
                        events.forEach { trySend(it) }
                    }
                    trySend(ProviderStreamEvent.Completed(parser.finish()))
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
                val body = buildRequestBody(request, stream = false).toRequestBody(jsonMedia)
                val req = httpFactory.applyAuthHeaders(
                    Request.Builder().url(url).post(body),
                    request.profile,
                    request.apiKey
                ).build()
                val raw = executeCancellable(request.profile, req, request.apiKey)
                parseNonStreamingResponse(raw)
            })
        }

    fun parseNonStreamingResponse(rawJson: String): ProviderTurnResponse {
        val root = JsonUtils.parseObjectOrNull(rawJson)
            ?: throw ProviderException(ProviderErrorMapper.mapHttpError(500, rawJson, ""))
        val choice = (root["choices"] as? JsonArray)?.firstOrNull()?.jsonObject
        val msg = choice?.get("message") as? JsonObject
        val text = msg?.stringOrNull("content").orEmpty()
        val reasoning = msg?.stringOrNull("reasoning_content")
            ?: msg?.stringOrNull("reasoning")
            ?: ""
        val toolCalls = (msg?.get("tool_calls") as? JsonArray)?.mapIndexed { idx, el ->
            val o = el.jsonObject
            val fn = o["function"] as? JsonObject
            ToolCallRecord(
                id = o.stringOrNull("id") ?: "call_${idx}_${UUID.randomUUID().toString().take(6)}",
                name = fn?.stringOrNull("name").orEmpty(),
                argumentsJson = fn?.stringOrNull("arguments") ?: "{}"
            )
        } ?: emptyList()
        val usage = parseUsage(root["usage"] as? JsonObject)
        return ProviderTurnResponse(
            text = text,
            reasoningText = reasoning,
            toolCalls = toolCalls,
            usage = usage,
            responseId = root.stringOrNull("id"),
            stopReason = choice?.stringOrNull("finish_reason")
        )
    }

    override suspend fun fetchModels(profile: ProviderProfile, apiKey: String): ModelListResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = profile.resolveModelsUrl()
                httpFactory.validateUrlSecurity(url, profile)
                val req = httpFactory.applyAuthHeaders(Request.Builder().url(url).get(), profile, apiKey).build()
                val raw = executeCancellable(profile, req, apiKey)
                val root = JsonUtils.parseObjectOrNull(raw)
                val data = (root?.get("data") as? JsonArray) ?: (root?.get("models") as? JsonArray)
                val ids = data?.mapNotNull { el ->
                    val o = el as? JsonObject
                    o?.stringOrNull("id") ?: o?.stringOrNull("name")
                }?.sorted().orEmpty()
                ModelListResult(ids)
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
                val payload = buildJsonObject {
                    put("model", profile.modelName)
                    put("max_tokens", 1)
                    put("messages", buildJsonArray {
                        add(buildJsonObject { put("role", "user"); put("content", "ping") })
                    })
                }.toString()
                val req = httpFactory.applyAuthHeaders(
                    Request.Builder().url(url).post(payload.toRequestBody(jsonMedia)),
                    profile,
                    apiKey
                ).build()
                httpFactory.clientFor(profile).newCall(req).execute().use { resp ->
                    val body = JsonUtils.redactSecret(resp.body?.string().orEmpty(), apiKey).take(3000)
                    val latency = System.currentTimeMillis() - start
                    if (resp.isSuccessful) {
                        val parsed = runCatching { parseNonStreamingResponse(body) }.getOrNull()
                        ConnectionTestResult(true, resp.code, latency, "Connected (${resp.code}) in ${latency}ms", body, parsed?.usage)
                    } else {
                        val err = ProviderErrorMapper.mapHttpError(resp.code, body, apiKey)
                        ConnectionTestResult(false, resp.code, latency, err.summary, err.rawDetails)
                    }
                }
            }.getOrElse { t ->
                val latency = System.currentTimeMillis() - start
                val info = (t as? ProviderException)?.info ?: ProviderErrorMapper.mapNetworkError(t)
                ConnectionTestResult(false, info.httpStatus, latency, info.summary, info.rawDetails)
            }
        }

    private suspend fun executeCancellable(profile: ProviderProfile, req: Request, apiKey: String): String =
        suspendCancellableCoroutine { cont ->
            val call = httpFactory.clientFor(profile).newCall(req)
            cont.invokeOnCancellation { call.cancel() }
            try {
                call.execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        cont.resumeWithException(ProviderException(ProviderErrorMapper.mapHttpError(resp.code, body, apiKey)))
                    } else {
                        cont.resume(body)
                    }
                }
            } catch (t: Throwable) {
                if (cont.isActive) cont.resumeWithException(t)
            }
        }

    class ChatStreamAccumulator {
        private val textBuf = StringBuilder()
        private val reasoningBuf = StringBuilder()
        private val toolCallBuilders = sortedMapOf<Int, Triple<StringBuilder, StringBuilder, StringBuilder>>()
        private var usage = TokenUsage()
        private var responseId: String? = null
        private var finishReason: String? = null

        fun consume(dataJson: String): List<ProviderStreamEvent> {
            val root = JsonUtils.parseObjectOrNull(dataJson) ?: return emptyList()
            responseId = root.stringOrNull("id") ?: responseId
            (root["usage"] as? JsonObject)?.let { usage = parseUsage(it) }
            val emitted = mutableListOf<ProviderStreamEvent>()
            val choice = (root["choices"] as? JsonArray)?.firstOrNull()?.jsonObject ?: return emitted
            choice.stringOrNull("finish_reason")?.let { finishReason = it }
            val delta = choice["delta"] as? JsonObject ?: return emitted

            val reasoningDelta = delta.stringOrNull("reasoning_content") ?: delta.stringOrNull("reasoning")
            if (!reasoningDelta.isNullOrEmpty()) {
                reasoningBuf.append(reasoningDelta)
                emitted.add(ProviderStreamEvent.ReasoningDelta(reasoningDelta))
            }
            val contentDelta = delta.stringOrNull("content")
            if (!contentDelta.isNullOrEmpty()) {
                textBuf.append(contentDelta)
                emitted.add(ProviderStreamEvent.TextDelta(contentDelta))
            }
            (delta["tool_calls"] as? JsonArray)?.forEach { tcEl ->
                val o = tcEl.jsonObject
                val idx = o.intOrNull("index") ?: 0
                val entry = toolCallBuilders.getOrPut(idx) {
                    Triple(StringBuilder(), StringBuilder(), StringBuilder())
                }
                o.stringOrNull("id")?.let { if (it.isNotEmpty()) entry.first.append(it) }
                val fn = o["function"] as? JsonObject
                fn?.stringOrNull("name")?.let { if (it.isNotEmpty()) entry.second.append(it) }
                fn?.stringOrNull("arguments")?.let { entry.third.append(it) }
            }
            return emitted
        }

        fun finish(): ProviderTurnResponse {
            val calls = toolCallBuilders.entries.map { (idx, triple) ->
                ToolCallRecord(
                    id = triple.first.toString().ifBlank { "call_$idx" },
                    name = triple.second.toString(),
                    argumentsJson = triple.third.toString().ifBlank { "{}" }
                )
            }.filter { it.name.isNotBlank() }
            return ProviderTurnResponse(
                text = textBuf.toString(),
                reasoningText = reasoningBuf.toString(),
                toolCalls = calls,
                usage = usage,
                responseId = responseId,
                stopReason = finishReason
            )
        }
    }

    companion object {
        fun parseUsage(usageObj: JsonObject?): TokenUsage {
            if (usageObj == null) return TokenUsage()
            val details = usageObj["completion_tokens_details"] as? JsonObject
            val promptDetails = usageObj["prompt_tokens_details"] as? JsonObject
            return TokenUsage(
                inputTokens = usageObj.intOrNull("prompt_tokens") ?: 0,
                outputTokens = usageObj.intOrNull("completion_tokens") ?: 0,
                reasoningTokens = details?.intOrNull("reasoning_tokens") ?: 0,
                cachedTokens = promptDetails?.intOrNull("cached_tokens") ?: 0
            )
        }
    }
}
