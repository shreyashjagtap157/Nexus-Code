package com.example.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.security.MessageDigest

object JsonUtils {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = false
        encodeDefaults = true
    }

    val prettyJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    fun parseObjectOrNull(raw: String): JsonObject? = runCatching {
        if (raw.isBlank()) JsonObject(emptyMap())
        else json.parseToJsonElement(raw).jsonObject
    }.getOrNull()

    fun parseElementOrNull(raw: String): JsonElement? = runCatching {
        json.parseToJsonElement(raw)
    }.getOrNull()

    fun JsonObject.stringOrNull(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    fun JsonObject.intOrNull(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    fun JsonObject.booleanOrNull(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    fun JsonObject.stringList(key: String): List<String> =
        (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()

    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        return (text.length + 3) / 4
    }

    fun sha256(content: String): String = sha256Bytes(content.toByteArray(Charsets.UTF_8))

    fun sha256Bytes(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun redactSecret(text: String, secret: String): String {
        var out = text
        if (secret.length >= 6) {
            out = out.replace(secret, "[REDACTED]")
        }
        out = out.replace(Regex("(Bearer\\s+)[A-Za-z0-9_\\-\\.=]+", RegexOption.IGNORE_CASE), "$1[REDACTED]")
        out = out.replace(Regex("(sk-[A-Za-z0-9_\\-]{8,})"), "[REDACTED]")
        out = out.replace(Regex("(AIza[A-Za-z0-9_\\-]{10,})"), "[REDACTED]")
        return out
    }

    fun sanitizeForUi(text: String): String {
        // Strip ANSI escape sequences and non-printable control chars except tab/newline
        return text
            .replace(Regex("\u001B\\[[;\\d]*[ -/]*[@-~]"), "")
            .filter { it == '\n' || it == '\t' || it == '\r' || it.code >= 32 }
    }

    fun truncateWithMarker(text: String, maxChars: Int = 12_000): Pair<String, Boolean> {
        if (text.length <= maxChars) return text to false
        val kept = text.substring(0, maxChars)
        val marker = "\n... [TRUNCATED: showed $maxChars of ${text.length} chars]"
        return (kept + marker) to true
    }
}
