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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

enum class RefactorWizardGoal(val label: String, val description: String) {
    IDIOMATIC_KOTLIN("Idiomatic Kotlin", "Leverage scope functions (let, apply, run), collection transforms, expression bodies, and null-safety."),
    PERFORMANCE("Performance", "Reduce memory allocations, avoid redundant object creation, optimize loops and data structures."),
    CLEANUP("Clean-up & Readability", "Improve variable naming, remove dead code, simplify logic, decompose complex expressions."),
    CUSTOM("Custom Refactoring", "Apply user-specified instructions to the selected code block.")
}

data class AiRefactorResponse(
    val refactoredCode: String,
    val explanation: String,
    val improvements: List<String>,
    val usage: TokenUsage
)

object AiCodeRefactorEngine {

    suspend fun refactorCodeBlock(
        router: ProviderRouter,
        provider: ProviderProfile,
        apiKey: String,
        codeSnippet: String,
        goal: RefactorWizardGoal,
        customInstructions: String = ""
    ): Result<AiRefactorResponse> = runCatching {
        require(codeSnippet.isNotBlank()) { "Code snippet cannot be blank." }

        val systemPrompt = """
            You are an expert Kotlin & Systems software engineer acting as an AI code refactoring wizard.
            Your task is to refactor the provided code snippet according to this goal: ${goal.label} (${goal.description}).
            ${if (customInstructions.isNotBlank()) "Additional instructions: $customInstructions" else ""}

            CRITICAL REQUIREMENTS:
            1. Preserve original behavior and semantics exactly.
            2. Produce clean, idiomatic, production-grade code.
            3. Respond ONLY with valid JSON matching this schema:
            {
              "refactoredCode": "The complete refactored code snippet (no markdown fences inside or raw code as plain string with escaped newlines \\n)",
              "explanation": "Concise summary of why this refactoring improves the code",
              "improvements": [
                "Improvement point 1",
                "Improvement point 2"
              ]
            }
        """.trimIndent()

        val turn = withEndpointTelemetry(EndpointOperationKind.AI_REFACTOR, "Refactor (${goal.label})") {
            router.adapterFor(provider).completeTurn(
                ProviderTurnRequest(
                    profile = provider.copy(streamingEnabled = false),
                    apiKey = apiKey,
                    systemPrompt = systemPrompt,
                    messages = listOf(
                        AgentMessage(
                            id = UUID.randomUUID().toString(),
                            sessionId = "ai-refactor-wizard",
                            role = MessageRole.USER,
                            text = "Refactor this code block:\n```kotlin\n$codeSnippet\n```"
                        )
                    ),
                    tools = emptyList(),
                    maxOutputTokens = 2000
                )
            )
        }

        parseRefactorResponse(turn.text, turn.usage, codeSnippet)
    }

    private fun parseRefactorResponse(rawText: String, usage: TokenUsage, fallbackCode: String): AiRefactorResponse {
        val jsonStr = extractJsonObject(rawText)
        val parsed = jsonStr?.let { JsonUtils.parseObjectOrNull(it) }
        if (parsed != null) {
            val code = parsed["refactoredCode"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.ifBlank { null }
                ?: fallbackCode
            val explanation = parsed["explanation"]?.jsonPrimitive?.contentOrNull?.trim()
                .orEmpty()
                .ifBlank { "Refactored code snippet successfully." }
            val improvements = (parsed["improvements"] as? kotlinx.serialization.json.JsonArray)
                .orEmpty()
                .mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { listOf("Applied clean code and Kotlin best practices.") }

            return AiRefactorResponse(
                refactoredCode = unescapeCode(code),
                explanation = explanation,
                improvements = improvements,
                usage = usage
            )
        }

        // Fallback: extract markdown code block if present
        val codeBlockRegex = Regex("```(?:kotlin)?\\s*([\\s\\S]*?)\\s*```", RegexOption.IGNORE_CASE)
        val match = codeBlockRegex.find(rawText)
        val refactored = match?.groupValues?.getOrNull(1)?.trim()?.ifBlank { null } ?: fallbackCode

        return AiRefactorResponse(
            refactoredCode = refactored,
            explanation = rawText.take(600).ifBlank { "Refactored successfully." },
            improvements = listOf("Idiomatic improvements and clean-up applied."),
            usage = usage
        )
    }

    private fun extractJsonObject(raw: String): String? {
        val fenced = Regex("```(?:json)?\\s*(\\{[\\s\\S]*?})\\s*```", RegexOption.IGNORE_CASE).find(raw)
        if (fenced != null) return fenced.groupValues[1]
        val first = raw.indexOf('{')
        val last = raw.lastIndexOf('}')
        return if (first >= 0 && last > first) raw.substring(first, last + 1) else null
    }

    private fun unescapeCode(text: String): String {
        return text.replace("\\n", "\n").replace("\\t", "\t").replace("\\\"", "\"")
    }
}
