package com.example.core.provider

import com.example.core.model.ApiStyle
import com.example.core.model.ProviderProfile

class ProviderRouter(
    private val httpFactory: HttpClientFactory
) {
    private val chatAdapter = OpenAiChatCompletionsAdapter(httpFactory)
    private val responsesAdapter = OpenAiResponsesAdapter(httpFactory)
    private val anthropicAdapter = AnthropicMessagesAdapter(httpFactory)
    private val geminiAdapter = GeminiGenerateContentAdapter(httpFactory)

    fun adapterFor(profile: ProviderProfile): LlmProviderAdapter = when (profile.apiStyle) {
        ApiStyle.OPENAI_CHAT_COMPLETIONS -> chatAdapter
        ApiStyle.OPENAI_RESPONSES -> responsesAdapter
        ApiStyle.ANTHROPIC_MESSAGES -> anthropicAdapter
        ApiStyle.GEMINI_GENERATE_CONTENT -> geminiAdapter
    }
}
