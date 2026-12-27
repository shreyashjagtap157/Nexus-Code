package com.example.core.provider

import com.example.core.model.JsonUtils
import com.example.core.model.JsonUtils.stringOrNull
import com.example.core.model.ProviderErrorInfo
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import okhttp3.Response
import java.io.IOException
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

object RetryPolicy {
    val retryableStatuses = setOf(408, 409, 429, 500, 502, 503, 504)
    val nonRetryableStatuses = setOf(400, 401, 403, 404)

    fun shouldRetry(statusCode: Int): Boolean =
        statusCode !in nonRetryableStatuses && (statusCode in retryableStatuses || statusCode >= 500)

    fun computeDelayMs(attempt: Int, retryAfterHeader: String?): Long {
        val fromHeader = retryAfterHeader?.trim()?.toLongOrNull()?.let { it * 1000L }
        if (fromHeader != null && fromHeader in 100L..60_000L) {
            return fromHeader
        }
        val base = 500.0 * 2.0.pow(attempt.coerceAtMost(6).toDouble())
        val capped = min(base, 15_000.0)
        val jitter = Random.nextDouble(0.0, capped * 0.25)
        return (capped + jitter).toLong()
    }

    suspend fun <T> executeWithRetry(
        maxRetries: Int,
        block: suspend () -> T,
        onErrorStatus: (Throwable) -> Int? = { (it as? ProviderException)?.info?.httpStatus },
        onRetryAfter: (Throwable) -> String? = { null }
    ): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                val code = onErrorStatus(t)
                val retryable = when {
                    code != null -> shouldRetry(code)
                    t is IOException -> true
                    t is ProviderException -> t.info.retryable
                    else -> false
                }
                if (!retryable || attempt >= maxRetries) throw t
                delay(computeDelayMs(attempt, onRetryAfter(t)))
                attempt++
            }
        }
    }
}

object ProviderErrorMapper {
    fun mapHttpError(statusCode: Int, rawBody: String, secret: String): ProviderErrorInfo {
        val redacted = JsonUtils.redactSecret(rawBody, secret).take(4000)
        val extractedMessage = JsonUtils.parseObjectOrNull(redacted)?.let { obj ->
            (obj["error"] as? JsonObject)?.stringOrNull("message")
                ?: obj.stringOrNull("message")
                ?: obj.stringOrNull("detail")
        }
        val plain = when (statusCode) {
            400 -> "Bad request: check model name, parameters, or message format."
            401 -> "Authentication failed: verify your API key and auth header scheme."
            403 -> "Access denied: your key does not have permission for this model or endpoint."
            404 -> "Endpoint or model not found: check base URL, path override, and model name."
            408 -> "Request timed out. The provider took too long to respond."
            409 -> "Conflict from provider. Retrying shortly."
            429 -> "Rate limit or quota exceeded. Slow down or check billing."
            500, 502, 503, 504 -> "Provider server error ($statusCode). Usually temporary."
            else -> "HTTP error $statusCode from provider."
        }
        val summary = if (!extractedMessage.isNullOrBlank()) "$plain ($extractedMessage)" else plain
        return ProviderErrorInfo(
            httpStatus = statusCode,
            summary = summary,
            rawDetails = redacted.ifBlank { "Empty response body (HTTP $statusCode)" },
            retryable = RetryPolicy.shouldRetry(statusCode)
        )
    }

    fun mapNetworkError(t: Throwable): ProviderErrorInfo {
        val msg = t.message ?: t.javaClass.simpleName
        return ProviderErrorInfo(
            httpStatus = null,
            summary = "Network error: $msg",
            rawDetails = msg,
            retryable = t is IOException
        )
    }
}

/**
 * Simple SSE line parser reading from OkHttp ResponseBody directly so cancellation closes the stream immediately.
 */
object SseReader {
    data class SseEvent(val event: String?, val data: String)

    fun readEvents(response: Response, onEvent: (SseEvent) -> Unit) {
        val source = response.body?.source() ?: return
        var currentEvent: String? = null
        val dataLines = mutableListOf<String>()

        fun flush() {
            if (dataLines.isNotEmpty()) {
                val payload = dataLines.joinToString("\n")
                onEvent(SseEvent(currentEvent, payload))
                dataLines.clear()
            }
            currentEvent = null
        }

        while (!source.exhausted()) {
            val line = source.readUtf8Line() ?: break
            when {
                line.isEmpty() -> flush()
                line.startsWith(":") -> { /* SSE keep-alive comment */ }
                line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                line.startsWith("data:") -> dataLines.add(line.removePrefix("data:").trimStart())
            }
        }
        flush()
    }
}
