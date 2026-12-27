package com.example.core.provider

import com.example.core.model.AgentMessage
import com.example.core.model.ConnectionTestResult
import com.example.core.model.ModelListResult
import com.example.core.model.ProviderErrorInfo
import com.example.core.model.ProviderProfile
import com.example.core.model.ThinkingBlock
import com.example.core.model.TokenUsage
import com.example.core.model.ToolCallRecord
import com.example.core.model.ToolDefinition
import kotlinx.coroutines.flow.Flow

data class ProviderTurnRequest(
    val profile: ProviderProfile,
    val apiKey: String,
    val systemPrompt: String,
    val messages: List<AgentMessage>,
    val tools: List<ToolDefinition>,
    val previousResponseId: String? = null,
    val maxOutputTokens: Int = 4096
)

sealed interface ProviderStreamEvent {
    data class TextDelta(val delta: String) : ProviderStreamEvent
    data class ReasoningDelta(val delta: String) : ProviderStreamEvent
    data class Completed(val turn: ProviderTurnResponse) : ProviderStreamEvent
    data class Failed(val error: ProviderErrorInfo) : ProviderStreamEvent
}

data class ProviderTurnResponse(
    val text: String,
    val reasoningText: String = "",
    val thinkingBlocks: List<ThinkingBlock> = emptyList(),
    val toolCalls: List<ToolCallRecord> = emptyList(),
    val usage: TokenUsage = TokenUsage(),
    val responseId: String? = null,
    val stopReason: String? = null
)

class ProviderException(val info: ProviderErrorInfo) : RuntimeException(info.summary)

interface LlmProviderAdapter {
    fun streamTurn(request: ProviderTurnRequest): Flow<ProviderStreamEvent>
    suspend fun completeTurn(request: ProviderTurnRequest): ProviderTurnResponse
    suspend fun fetchModels(profile: ProviderProfile, apiKey: String): ModelListResult
    suspend fun testConnection(profile: ProviderProfile, apiKey: String): ConnectionTestResult
}
