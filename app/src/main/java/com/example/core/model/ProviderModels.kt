package com.example.core.model

enum class ApiStyle(val displayName: String, val defaultPath: String) {
    OPENAI_CHAT_COMPLETIONS("OpenAI Chat Completions", "/chat/completions"),
    OPENAI_RESPONSES("OpenAI Responses API", "/responses"),
    ANTHROPIC_MESSAGES("Anthropic Messages API", "/messages"),
    GEMINI_GENERATE_CONTENT("Google Gemini API", "/models/{model}:generateContent")
}

enum class AuthScheme(val displayName: String) {
    BEARER("Bearer token"),
    X_API_KEY("x-api-key header"),
    API_KEY("api-key header"),
    CUSTOM_HEADER("Custom header"),
    NONE("No auth (local)")
}

enum class ReasoningEffort(val wireValue: String, val displayName: String) {
    NONE("none", "Default"),
    LOW("low", "Low"),
    MEDIUM("medium", "Medium"),
    HIGH("high", "High")
}

data class ProviderProfile(
    val id: String,
    val displayName: String,
    val baseUrl: String,
    val apiStyle: ApiStyle,
    val pathOverride: String = "",
    val modelsPathOverride: String = "/models",
    val modelName: String,
    val authScheme: AuthScheme = AuthScheme.BEARER,
    val customAuthHeader: String = "",
    val extraHeaders: Map<String, String> = emptyMap(),
    val timeoutSeconds: Int = 60,
    val maxRetries: Int = 3,
    val streamingEnabled: Boolean = true,
    val usePreviousResponseId: Boolean = false,
    val reasoningEffort: ReasoningEffort = ReasoningEffort.NONE,
    val reasoningSummary: String = "",
    val anthropicVersion: String = "2023-06-01",
    val allowCleartextLocal: Boolean = false,
    val customCaAlias: String = "",
    val contextWindowTokens: Int = 128_000,
    val isDefault: Boolean = false,
    val hasApiKey: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun resolveEndpointUrl(streaming: Boolean = streamingEnabled): String {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val path = when {
            pathOverride.isNotBlank() -> pathOverride.trim()
            apiStyle == ApiStyle.GEMINI_GENERATE_CONTENT -> {
                val action = if (streaming) "streamGenerateContent?alt=sse" else "generateContent"
                "/models/$modelName:$action"
            }
            else -> apiStyle.defaultPath
        }.let { if (it.startsWith("/")) it else "/$it" }
        return "$cleanBase$path"
    }

    fun resolveModelsUrl(): String {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val path = modelsPathOverride.ifBlank { "/models" }
            .let { if (it.startsWith("/")) it else "/$it" }
        return "$cleanBase$path"
    }
}

data class ProviderPreset(
    val label: String,
    val baseUrl: String,
    val apiStyle: ApiStyle,
    val authScheme: AuthScheme,
    val defaultModel: String,
    val allowCleartextLocal: Boolean = false,
    val note: String = ""
)

object ProviderPresets {
    val all: List<ProviderPreset> = listOf(
        ProviderPreset("OpenAI (Chat)", "https://api.openai.com/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.BEARER, "gpt-4.1"),
        ProviderPreset("OpenAI (Responses)", "https://api.openai.com/v1", ApiStyle.OPENAI_RESPONSES, AuthScheme.BEARER, "gpt-4.1"),
        ProviderPreset("Anthropic", "https://api.anthropic.com/v1", ApiStyle.ANTHROPIC_MESSAGES, AuthScheme.X_API_KEY, "claude-sonnet-4-20250514"),
        ProviderPreset("Google Gemini", "https://generativelanguage.googleapis.com/v1beta", ApiStyle.GEMINI_GENERATE_CONTENT, AuthScheme.API_KEY, "gemini-2.5-flash"),
        ProviderPreset("DeepSeek", "https://api.deepseek.com/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.BEARER, "deepseek-reasoner"),
        ProviderPreset("Groq", "https://api.groq.com/openai/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.BEARER, "llama-3.3-70b-versatile"),
        ProviderPreset("xAI Grok", "https://api.x.ai/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.BEARER, "grok-3"),
        ProviderPreset("Mistral", "https://api.mistral.ai/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.BEARER, "codestral-latest"),
        ProviderPreset("OpenRouter", "https://openrouter.ai/api/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.BEARER, "anthropic/claude-sonnet-4"),
        ProviderPreset("Together AI", "https://api.together.xyz/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.BEARER, "Qwen/Qwen2.5-Coder-32B-Instruct"),
        ProviderPreset("Fireworks AI", "https://api.fireworks.ai/inference/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.BEARER, "accounts/fireworks/models/deepseek-v3"),
        ProviderPreset("Perplexity", "https://api.perplexity.ai", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.BEARER, "sonar-pro"),
        ProviderPreset("NVIDIA NIM", "https://integrate.api.nvidia.com/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.BEARER, "meta/llama-3.1-70b-instruct"),
        ProviderPreset("Azure OpenAI", "https://YOUR-RESOURCE.openai.azure.com/openai/deployments/YOUR-DEPLOYMENT", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.API_KEY, "gpt-4o", note = "Set path override /chat/completions?api-version=2024-10-21"),
        ProviderPreset("LiteLLM Gateway", "http://127.0.0.1:4000/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.BEARER, "gpt-4.1", allowCleartextLocal = true, note = "Local gateway"),
        ProviderPreset("Ollama", "http://127.0.0.1:11434/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.NONE, "qwen2.5-coder:7b", allowCleartextLocal = true, note = "Local server"),
        ProviderPreset("LM Studio", "http://127.0.0.1:1234/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.NONE, "local-model", allowCleartextLocal = true, note = "Local server"),
        ProviderPreset("vLLM", "http://127.0.0.1:8000/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.BEARER, "meta-llama/Llama-3.1-8B-Instruct", allowCleartextLocal = true, note = "Local server"),
        ProviderPreset("llama.cpp server", "http://127.0.0.1:8080/v1", ApiStyle.OPENAI_CHAT_COMPLETIONS, AuthScheme.NONE, "local-gguf", allowCleartextLocal = true, note = "Local server")
    )
}

data class TokenUsage(
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val reasoningTokens: Int = 0,
    val cachedTokens: Int = 0
) {
    val totalTokens: Int get() = inputTokens + outputTokens

    operator fun plus(other: TokenUsage): TokenUsage = TokenUsage(
        inputTokens = inputTokens + other.inputTokens,
        outputTokens = outputTokens + other.outputTokens,
        reasoningTokens = reasoningTokens + other.reasoningTokens,
        cachedTokens = cachedTokens + other.cachedTokens
    )
}

data class ProviderErrorInfo(
    val httpStatus: Int?,
    val summary: String,
    val rawDetails: String,
    val retryable: Boolean = false
)

data class ConnectionTestResult(
    val success: Boolean,
    val httpStatus: Int?,
    val latencyMs: Long,
    val message: String,
    val rawBodyRedacted: String,
    val usage: TokenUsage? = null
)

data class ModelListResult(
    val models: List<String>,
    val error: ProviderErrorInfo? = null
)
