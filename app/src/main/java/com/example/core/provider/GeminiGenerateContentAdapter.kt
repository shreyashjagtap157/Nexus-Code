package com.example.core.provider

import com.example.core.model.AuthScheme
import com.example.core.model.ConnectionTestResult
import com.example.core.model.JsonUtils
import com.example.core.model.JsonUtils.intOrNull
import com.example.core.model.JsonUtils.stringOrNull
import com.example.core.model.MessageRole
import com.example.core.model.ModelListResult
import com.example.core.model.ProviderProfile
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
import java.util.UUID

class GeminiGenerateContentAdapter(
    private val httpFactory: HttpClientFactory
) : LlmProviderAdapter {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun buildRequestBody(request: ProviderTurnRequest): String {
        val contents = buildJsonArray {
            request.messages.filter { it.role != MessageRole.SYSTEM }.forEach { msg ->
                when (msg.role) {
                    MessageRole.USER -> add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", msg.text) })
                        })
                    })
                    MessageRole.ASSISTANT -> add(buildJsonObject {
                        put("role", "model")
                        put("parts", buildJsonArray {
                            if (msg.text.isNotEmpty()) {
                                add(buildJsonObject { put("text", msg.text) })
                            }
                            msg.toolCalls.forEach { tc ->
                                add(buildJsonObject {
                                    put("functionCall", buildJsonObject {
                                        put("name", tc.name)
                                        put("args", JsonUtils.parseObjectOrNull(tc.argumentsJson) ?: JsonObject(emptyMap()))
                                    })
                                })
                            }
                        })
                    })
                    MessageRole.TOOL -> add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject {
                                put("functionResponse", buildJsonObject {
                                    put("name", msg.toolName ?: "tool")
                                    put("response", buildJsonObject {
                                        put("result", msg.text)
                                    })
                                })
                            })
                        })
                    })
                    MessageRole.SYSTEM -> Unit
                }
            }
        }

        return buildJsonObject {
            if (request.systemPrompt.isNotBlank()) {
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", request.systemPrompt) })
                    })
                })
            }
            put("contents", contents)
            if (request.tools.isNotEmpty()) {
                put("tools", buildJsonArray {
                    add(buildJsonObject {
                        put("functionDeclarations", buildJsonArray {
                            request.tools.forEach { t ->
                                add(buildJsonObject {
                                    put("name", t.name)
                                    put("description", t.description)
                                    put(
                                        "parameters",
                                        JsonUtils.parseObjectOrNull(t.parametersSchemaJson)
                                            ?: buildJsonObject { put("type", "object"); put("properties", JsonObject(emptyMap())) }
                                    )
                                })
                            }
                        })
                    })
                })
            }
            put("generationConfig", buildJsonObject {
                put("maxOutputTokens", request.maxOutputTokens)
            })
        }.toString()
    }

    private fun applyGeminiAuth(builder: Request.Builder, profile: ProviderProfile, apiKey: String): Request.Builder {
        if (apiKey.isNotBlank()) {
            when (profile.authScheme) {
                AuthScheme.API_KEY -> builder.header("x-goog-api-key", apiKey)
                else -> httpFactory.applyAuthHeaders(builder, profile, apiKey)
            }
        }
        profile.extraHeaders.forEach { (k, v) -> if (k.isNotBlank()) builder.header(k.trim(), v) }
        return builder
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
        val req = applyGeminiAuth(
            Request.Builder().url(url).post(buildRequestBody(request).toRequestBody(jsonMedia))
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
                    val textBuf = StringBuilder()
                    val toolCalls = mutableListOf<ToolCallRecord>()
                    var usage = TokenUsage()
                    var stopReason: String? = null

                    SseReader.readEvents(resp) { ev ->
                        val parsed = runCatching { parseResponse(ev.data) }.getOrNull() ?: return@readEvents
                        if (parsed.text.isNotEmpty()) {
                            textBuf.append(parsed.text)
                            trySend(ProviderStreamEvent.TextDelta(parsed.text))
                        }
                        if (parsed.toolCalls.isNotEmpty()) {
                            toolCalls.addAll(parsed.toolCalls)
                        }
                        if (parsed.usage.totalTokens > 0) usage = parsed.usage
                        parsed.stopReason?.let { stopReason = it }
                    }
                    trySend(
                        ProviderStreamEvent.Completed(
                            ProviderTurnResponse(
                                text = textBuf.toString(),
                                toolCalls = toolCalls,
                                usage = usage,
                                stopReason = stopReason
                            )
                        )
                    )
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
                val req = applyGeminiAuth(
                    Request.Builder().url(url).post(buildRequestBody(request).toRequestBody(jsonMedia)),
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
        val candidate = (root["candidates"] as? JsonArray)?.firstOrNull()?.jsonObject
        val content = candidate?.get("content") as? JsonObject
        val textBuf = StringBuilder()
        val toolCalls = mutableListOf<ToolCallRecord>()

        (content?.get("parts") as? JsonArray)?.forEach { pEl ->
            val p = pEl.jsonObject
            p.stringOrNull("text")?.let { textBuf.append(it) }
            (p["functionCall"] as? JsonObject)?.let { fc ->
                toolCalls.add(
                    ToolCallRecord(
                        id = "gem_${UUID.randomUUID().toString().take(8)}",
                        name = fc.stringOrNull("name").orEmpty(),
                        argumentsJson = fc["args"]?.toString() ?: "{}"
                    )
                )
            }
        }
        val usageMeta = root["usageMetadata"] as? JsonObject
        val usage = TokenUsage(
            inputTokens = usageMeta?.intOrNull("promptTokenCount") ?: 0,
            outputTokens = usageMeta?.intOrNull("candidatesTokenCount") ?: 0,
            reasoningTokens = usageMeta?.intOrNull("thoughtsTokenCount") ?: 0,
            cachedTokens = usageMeta?.intOrNull("cachedContentTokenCount") ?: 0
        )
        return ProviderTurnResponse(
            text = textBuf.toString(),
            toolCalls = toolCalls,
            usage = usage,
            stopReason = candidate?.stringOrNull("finishReason")
        )
    }

    override suspend fun fetchModels(profile: ProviderProfile, apiKey: String): ModelListResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = profile.resolveModelsUrl()
                httpFactory.validateUrlSecurity(url, profile)
                val req = applyGeminiAuth(Request.Builder().url(url).get(), profile, apiKey).build()
                httpFactory.clientFor(profile).newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ProviderException(ProviderErrorMapper.mapHttpError(resp.code, raw, apiKey))
                    }
                    val root = JsonUtils.parseObjectOrNull(raw)
                    val ids = (root?.get("models") as? JsonArray)?.mapNotNull {
                        it.jsonObject.stringOrNull("name")?.removePrefix("models/")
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
                    put("contents", buildJsonArray {
                        add(buildJsonObject {
                            put("role", "user")
                            put("parts", buildJsonArray {
                                add(buildJsonObject { put("text", "ping") })
                            })
                        })
                    })
                    put("generationConfig", buildJsonObject { put("maxOutputTokens", 1) })
                }.toString()
                val req = applyGeminiAuth(Request.Builder().url(url).post(body.toRequestBody(jsonMedia)), profile, apiKey).build()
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
}
