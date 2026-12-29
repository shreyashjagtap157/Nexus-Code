package com.example.core.agent

import com.example.core.model.AgentMessage
import com.example.core.model.JsonUtils
import com.example.core.model.MessageRole
import com.example.core.model.ProviderProfile
import com.example.core.model.TokenUsage
import com.example.core.provider.ProviderRouter
import com.example.core.provider.ProviderTurnRequest
import com.example.core.tools.EndpointOperationKind
import com.example.core.tools.withEndpointTelemetry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

enum class LintSeverity(val label: String) {
    ERROR("Error"),
    WARNING("Warning"),
    INFO("Info")
}

data class LintIssue(
    val line: Int,
    val endLine: Int = line,
    val severity: LintSeverity,
    val message: String,
    val originalCode: String,
    val suggestedFix: String,
    val fixTitle: String = "Quick Fix"
)

data class AiLintReport(
    val summary: String,
    val issues: List<LintIssue>,
    val usage: TokenUsage
)

object AiCodeLintEngine {

    suspend fun analyzeCode(
        router: ProviderRouter,
        provider: ProviderProfile,
        apiKey: String,
        code: String,
        filePath: String
    ): Result<AiLintReport> = runCatching {
        require(code.isNotBlank()) { "Code content cannot be blank." }
        val numberedLines = code.lines().mapIndexed { idx, l -> "${idx + 1}: $l" }.joinToString("\n")
        val truncatedCode = if (numberedLines.length > 24_000) numberedLines.take(24_000) + "\n... [truncated]" else numberedLines

        val systemPrompt = """
            You are an expert static code analysis, linting, and compiler diagnostics engine.
            Analyze the provided code file ($filePath) for syntax errors, type mismatches, potential bugs, null-safety hazards, unhandled exceptions, unused declarations, performance antipatterns, and style violations.
            Line numbers are prefixed on each line as `N: `. Do NOT include the `N: ` prefix in originalCode or suggestedFix.

            Respond ONLY with valid JSON matching this schema:
            {
              "summary": "Overall code health summary in one concise sentence",
              "issues": [
                {
                  "line": 1,
                  "endLine": 1,
                  "severity": "ERROR",
                  "message": "Clear explanation of the lint error or warning",
                  "fixTitle": "Short 2-4 word fix label",
                  "originalCode": "exact snippet of problematic code without line prefix",
                  "suggestedFix": "exact replacement code snippet"
                }
              ]
            }
            If no issues are found, return an empty issues array and a summary confirming clean code.
        """.trimIndent()

        val turn = withEndpointTelemetry(EndpointOperationKind.AI_LINT, "Lint ${filePath.substringAfterLast('/')}") {
            router.adapterFor(provider).completeTurn(
                ProviderTurnRequest(
                    profile = provider.copy(streamingEnabled = false),
                    apiKey = apiKey,
                    systemPrompt = systemPrompt,
                    messages = listOf(
                        AgentMessage(
                            id = UUID.randomUUID().toString(),
                            sessionId = "ai-lint-session",
                            role = MessageRole.USER,
                            text = "Analyze and lint `$filePath`:\n```\n$truncatedCode\n```"
                        )
                    ),
                    tools = emptyList(),
                    maxOutputTokens = 2500
                )
            )
        }

        parseLintResponse(turn.text, turn.usage)
    }

    suspend fun suggestQuickFixForDiagnostic(
        router: ProviderRouter,
        provider: ProviderProfile,
        apiKey: String,
        code: String,
        filePath: String,
        line: Int,
        diagnosticMessage: String
    ): Result<LintIssue> = runCatching {
        val lines = code.lines()
        val from = (line - 6).coerceAtLeast(1)
        val to = (line + 6).coerceAtMost(lines.size.coerceAtLeast(1))
        val snippet = (from..to).joinToString("\n") { ln -> "$ln: ${lines.getOrElse(ln - 1) { "" }}" }

        val systemPrompt = """
            You are an expert code diagnostic quick-fix generator.
            Given a specific lint/compiler diagnostic on `$filePath` line $line: "$diagnosticMessage", produce a minimal, exact quick-fix.
            Respond ONLY with valid JSON:
            {
              "line": $line,
              "endLine": $line,
              "severity": "ERROR",
              "message": "Concise fix explanation",
              "fixTitle": "Short fix title",
              "originalCode": "exact original snippet (no line numbers)",
              "suggestedFix": "exact fixed snippet (no line numbers)"
            }
        """.trimIndent()

        val turn = withEndpointTelemetry(EndpointOperationKind.AI_LINT, "Quick-Fix ${filePath.substringAfterLast('/')}:L$line") {
            router.adapterFor(provider).completeTurn(
                ProviderTurnRequest(
                    profile = provider.copy(streamingEnabled = false),
                    apiKey = apiKey,
                    systemPrompt = systemPrompt,
                    messages = listOf(
                        AgentMessage(
                            id = UUID.randomUUID().toString(),
                            sessionId = "ai-quickfix-session",
                            role = MessageRole.USER,
                            text = "Code context around line $line:\n```\n$snippet\n```"
                        )
                    ),
                    tools = emptyList(),
                    maxOutputTokens = 900
                )
            )
        }

        val jsonStr = extractJsonObject(turn.text) ?: error("Provider did not return JSON quick-fix.")
        val obj = JsonUtils.parseObjectOrNull(jsonStr) ?: error("Could not parse quick-fix JSON.")
        val orig = obj["originalCode"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val fix = obj["suggestedFix"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        require(fix.isNotBlank()) { "Quick-fix suggestion was empty." }
        LintIssue(
            line = obj["line"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: line,
            endLine = obj["endLine"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: line,
            severity = parseSeverity(obj["severity"]?.jsonPrimitive?.contentOrNull),
            message = obj["message"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { diagnosticMessage },
            originalCode = orig,
            suggestedFix = fix,
            fixTitle = obj["fixTitle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "Apply AI Fix" }
        )
    }

    fun applyQuickFix(code: String, issue: LintIssue): String {
        val original = issue.originalCode
        val replacement = issue.suggestedFix
        if (replacement.isBlank() && original.isBlank()) return code

        if (original.isNotBlank()) {
            // Find occurrence closest to issue.line
            val lines = code.split("\n")
            val approxOffset = lines.take((issue.line - 1).coerceIn(0, lines.size)).sumOf { it.length + 1 }
            val matches = mutableListOf<Int>()
            var searchFrom = 0
            while (true) {
                val idx = code.indexOf(original, searchFrom)
                if (idx < 0) break
                matches.add(idx)
                searchFrom = idx + original.length.coerceAtLeast(1)
            }
            if (matches.isNotEmpty()) {
                val bestIdx = matches.minByOrNull { kotlin.math.abs(it - approxOffset) } ?: matches.first()
                return code.substring(0, bestIdx) + replacement + code.substring(bestIdx + original.length)
            }
        }

        // Line-range fallback if exact snippet match failed due to indentation/whitespace differences
        val lines = code.split("\n").toMutableList()
        if (lines.isEmpty()) return replacement
        val startIdx = (issue.line - 1).coerceIn(0, lines.lastIndex)
        val endIdx = (issue.endLine - 1).coerceIn(startIdx, lines.lastIndex)
        val replacementLines = replacement.split("\n")
        val prefix = lines.subList(0, startIdx)
        val suffix = lines.subList(endIdx + 1, lines.size)
        return (prefix + replacementLines + suffix).joinToString("\n")
    }

    private fun parseLintResponse(rawText: String, usage: TokenUsage): AiLintReport {
        val jsonStr = extractJsonObject(rawText)
        val parsed = jsonStr?.let { JsonUtils.parseObjectOrNull(it) }
        if (parsed != null) {
            val summary = parsed["summary"]?.jsonPrimitive?.contentOrNull?.trim()
                .orEmpty()
                .ifBlank { "Static code analysis completed." }

            val issuesArray = parsed["issues"] as? JsonArray
            val issues = issuesArray.orEmpty().mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val line = (obj["line"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 1).coerceAtLeast(1)
                val endLine = (obj["endLine"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: line).coerceAtLeast(line)
                val severity = parseSeverity(obj["severity"]?.jsonPrimitive?.contentOrNull)
                val message = obj["message"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val originalCode = obj["originalCode"]?.jsonPrimitive?.contentOrNull.orEmpty().trimEnd('\r', '\n')
                val suggestedFix = obj["suggestedFix"]?.jsonPrimitive?.contentOrNull.orEmpty().trimEnd('\r', '\n')
                val fixTitle = obj["fixTitle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "Quick Fix" }
                if (message.isBlank()) return@mapNotNull null
                LintIssue(
                    line = line,
                    endLine = endLine,
                    severity = severity,
                    message = message,
                    originalCode = originalCode,
                    suggestedFix = suggestedFix,
                    fixTitle = fixTitle
                )
            }

            return AiLintReport(summary = summary, issues = issues, usage = usage)
        }

        return AiLintReport(
            summary = rawText.trim().take(240).ifBlank { "Static analysis completed." },
            issues = emptyList(),
            usage = usage
        )
    }

    private fun parseSeverity(raw: String?): LintSeverity = when (raw?.trim()?.uppercase()) {
        "ERROR", "ERR" -> LintSeverity.ERROR
        "INFO", "HINT" -> LintSeverity.INFO
        else -> LintSeverity.WARNING
    }

    private fun extractJsonObject(raw: String): String? {
        val fenced = Regex("```(?:json)?\\s*(\\{[\\s\\S]*?})\\s*```", RegexOption.IGNORE_CASE).find(raw)
        if (fenced != null) return fenced.groupValues[1]
        val first = raw.indexOf('{')
        val last = raw.lastIndexOf('}')
        return if (first >= 0 && last > first) raw.substring(first, last + 1) else null
    }
}
