package com.example

import com.example.core.model.AgentMessage
import com.example.core.model.ApiStyle
import com.example.core.model.MessageRole
import com.example.core.model.ProviderProfile
import com.example.core.model.ToolDefinition
import com.example.core.provider.AnthropicMessagesAdapter
import com.example.core.provider.GeminiGenerateContentAdapter
import com.example.core.provider.HttpClientFactory
import com.example.core.provider.OpenAiChatCompletionsAdapter
import com.example.core.provider.OpenAiResponsesAdapter
import com.example.core.provider.ProviderErrorMapper
import com.example.core.provider.ProviderTurnRequest
import com.example.core.provider.RetryPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderAdaptersTest {

    private val httpFactory = HttpClientFactory()

    @Test
    fun chatCompletions_mergesStreamedToolCallFragmentsAndReasoning() {
        val acc = OpenAiChatCompletionsAdapter.ChatStreamAccumulator()
        acc.consume("""{"id":"chatcmpl-1","choices":[{"delta":{"reasoning_content":"Thinking..."},"index":0}]}""")
        acc.consume("""{"choices":[{"delta":{"content":"Let me read."},"index":0}]}""")
        acc.consume("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_abc","type":"function","function":{"name":"read_file","arguments":"{\"path\":"}}]},"index":0}]}""")
        acc.consume("""{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"Main.kt\"}"}}]},"index":0}]}""")
        acc.consume("""{"choices":[{"delta":{},"finish_reason":"tool_calls"}],"usage":{"prompt_tokens":120,"completion_tokens":45,"completion_tokens_details":{"reasoning_tokens":10}}}""")

        val turn = acc.finish()
        assertEquals("Thinking...", turn.reasoningText)
        assertEquals("Let me read.", turn.text)
        assertEquals(1, turn.toolCalls.size)
        assertEquals("call_abc", turn.toolCalls[0].id)
        assertEquals("read_file", turn.toolCalls[0].name)
        assertEquals("""{"path":"Main.kt"}""", turn.toolCalls[0].argumentsJson)
        assertEquals(165, turn.usage.totalTokens)
        assertEquals(10, turn.usage.reasoningTokens)
    }

    @Test
    fun responsesApi_accumulatesTextAndFunctionCallDeltas() {
        val acc = OpenAiResponsesAdapter.ResponsesStreamAccumulator()
        acc.consume("response.output_text.delta", """{"delta":"Checking "}""")
        acc.consume("response.output_text.delta", """{"delta":"file."}""")
        acc.consume("response.output_item.added", """{"item":{"type":"function_call","id":"fc_1","call_id":"call_99","name":"list_dir"}}""")
        acc.consume("response.function_call_arguments.delta", """{"item_id":"fc_1","delta":"{\"path\":\"src\"}"}""")
        acc.consume("response.completed", """{"response":{"id":"resp_42","status":"completed","usage":{"input_tokens":80,"output_tokens":20}}}""")

        val turn = acc.finish()
        assertEquals("Checking file.", turn.text)
        assertEquals("resp_42", turn.responseId)
        assertEquals(1, turn.toolCalls.size)
        assertEquals("call_99", turn.toolCalls[0].id)
        assertEquals("list_dir", turn.toolCalls[0].name)
        assertEquals("""{"path":"src"}""", turn.toolCalls[0].argumentsJson)
        assertEquals(100, turn.usage.totalTokens)
    }

    @Test
    fun anthropic_preservesExtendedThinkingBlocksAndToolUse() {
        val acc = AnthropicMessagesAdapter.AnthropicStreamAccumulator()
        acc.consume("message_start", """{"message":{"id":"msg_1","usage":{"input_tokens":50}}}""")
        acc.consume("content_block_start", """{"content_block":{"type":"thinking"}}""")
        acc.consume("content_block_delta", """{"delta":{"type":"thinking_delta","thinking":"Plan carefully."}}""")
        acc.consume("content_block_delta", """{"delta":{"type":"signature_delta","signature":"sig_xyz"}}""")
        acc.consume("content_block_stop", """{}""")
        acc.consume("content_block_start", """{"content_block":{"type":"text"}}""")
        acc.consume("content_block_delta", """{"delta":{"type":"text_delta","text":"Done."}}""")
        acc.consume("content_block_stop", """{}""")
        acc.consume("content_block_start", """{"content_block":{"type":"tool_use","id":"tu_1","name":"grep"}}""")
        acc.consume("content_block_delta", """{"delta":{"type":"input_json_delta","partial_json":"{\"pattern\":\"foo\"}"}}""")
        acc.consume("content_block_stop", """{}""")
        acc.consume("message_delta", """{"delta":{"stop_reason":"tool_use"},"usage":{"output_tokens":30}}""")

        val turn = acc.finish()
        assertEquals("Plan carefully.", turn.thinkingBlocks.first().text)
        assertEquals("sig_xyz", turn.thinkingBlocks.first().signature)
        assertEquals("Done.", turn.text)
        assertEquals("grep", turn.toolCalls.first().name)
        assertEquals(80, turn.usage.totalTokens)

        // Verify re-serialization preserves thinking block + signature
        val adapter = AnthropicMessagesAdapter(httpFactory)
        val profile = ProviderProfile("p1", "Anthropic", "https://api.anthropic.com/v1", ApiStyle.ANTHROPIC_MESSAGES, modelName = "claude-sonnet-4-20250514")
        val body = adapter.buildRequestBody(
            ProviderTurnRequest(
                profile = profile,
                apiKey = "sk-ant-test",
                systemPrompt = "sys",
                messages = listOf(
                    AgentMessage("m1", "s1", MessageRole.ASSISTANT, text = "Done.", thinkingBlocks = turn.thinkingBlocks, toolCalls = turn.toolCalls)
                ),
                tools = emptyList()
            ),
            stream = false
        )
        assertTrue(body.contains("\"type\":\"thinking\""))
        assertTrue(body.contains("\"signature\":\"sig_xyz\""))
    }

    @Test
    fun gemini_buildsFunctionDeclarationsAndParsesFunctionCall() {
        val adapter = GeminiGenerateContentAdapter(httpFactory)
        val profile = ProviderProfile("g1", "Gemini", "https://generativelanguage.googleapis.com/v1beta", ApiStyle.GEMINI_GENERATE_CONTENT, modelName = "gemini-2.5-flash")
        val body = adapter.buildRequestBody(
            ProviderTurnRequest(
                profile = profile,
                apiKey = "secret",
                systemPrompt = "You help code.",
                messages = listOf(AgentMessage("m1", "s1", MessageRole.USER, "List files")),
                tools = listOf(ToolDefinition("list_dir", "List files", """{"type":"object","properties":{}}""", true))
            )
        )
        assertTrue(body.contains("functionDeclarations"))
        val parsed = adapter.parseResponse(
            """{"candidates":[{"content":{"parts":[{"text":"Listing"},{"functionCall":{"name":"list_dir","args":{"path":""}}}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":40,"candidatesTokenCount":12}}"""
        )
        assertEquals("Listing", parsed.text)
        assertEquals("list_dir", parsed.toolCalls.first().name)
        assertEquals(52, parsed.usage.totalTokens)
    }

    @Test
    fun retryPolicy_and_errorRedaction() {
        assertTrue(RetryPolicy.shouldRetry(408))
        assertTrue(RetryPolicy.shouldRetry(409))
        assertTrue(RetryPolicy.shouldRetry(429))
        assertTrue(RetryPolicy.shouldRetry(503))
        assertFalse(RetryPolicy.shouldRetry(400))
        assertFalse(RetryPolicy.shouldRetry(401))
        assertFalse(RetryPolicy.shouldRetry(403))
        assertFalse(RetryPolicy.shouldRetry(404))

        val err = ProviderErrorMapper.mapHttpError(401, """{"error":{"message":"Invalid key sk-secret123456"}}""", "sk-secret123456")
        assertFalse(err.rawDetails.contains("sk-secret123456"))
        assertTrue(err.rawDetails.contains("[REDACTED]"))
    }
}
