package com.example.core.storage

import com.example.core.model.AgentMessage
import com.example.core.model.JournalEntry
import com.example.core.model.JsonUtils
import com.example.core.model.TaskSession
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Exports a session as Markdown or JSON, always redacting secrets and capping large tool outputs.
 */
object SessionExporter {

    fun exportMarkdown(
        session: TaskSession,
        messages: List<AgentMessage>,
        journal: List<JournalEntry>,
        maxBodyBytes: Int = 32_768,
        includeLarge: Boolean = false
    ): String = buildString {
        appendLine("# ${session.title}")
        appendLine()
        appendLine("- **Status:** ${session.status.name}")
        appendLine("- **Steps:** ${session.stepCount} / ${session.limits.maxSteps}")
        appendLine("- **Tokens:** ${session.usage.totalTokens} (in: ${session.usage.inputTokens}, out: ${session.usage.outputTokens})")
        appendLine()
        if (session.planSteps.isNotEmpty()) {
            appendLine("## Plan")
            session.planSteps.forEach { step ->
                appendLine("- [${if (step.completed) "x" else " "}] ${step.title}")
            }
            appendLine()
        }
        appendLine("## Transcript")
        messages.forEach { msg ->
            appendLine("### ${msg.role.name}")
            if (msg.reasoningText.isNotBlank()) {
                appendLine("> *Reasoning:* ${cap(JsonUtils.redactSecret(msg.reasoningText, ""), maxBodyBytes, includeLarge)}")
                appendLine()
            }
            if (msg.text.isNotBlank()) {
                appendLine(cap(JsonUtils.redactSecret(msg.text, ""), maxBodyBytes, includeLarge))
                appendLine()
            }
            msg.toolCalls.forEach { call ->
                appendLine("**Tool `${call.name}`** (${call.durationMs} ms, ${call.approvalState.name})")
                appendLine("```json")
                appendLine(cap(JsonUtils.redactSecret(call.argumentsJson, ""), maxBodyBytes, includeLarge))
                appendLine("```")
                if (call.resultOutput.isNotBlank()) {
                    appendLine("```text")
                    appendLine(cap(JsonUtils.redactSecret(call.resultOutput, ""), maxBodyBytes, includeLarge))
                    appendLine("```")
                }
                appendLine()
            }
        }
        if (journal.isNotEmpty()) {
            appendLine("## Change Journal")
            journal.forEach { e ->
                val tag = if (e.isUndo) "[UNDO]" else "[APPLY]"
                appendLine("- $tag `${e.changeType.name}` `${e.relativePath}` — ${e.description}")
            }
        }
    }

    fun exportJson(
        session: TaskSession,
        messages: List<AgentMessage>,
        journal: List<JournalEntry>,
        maxBodyBytes: Int = 32_768,
        includeLarge: Boolean = false
    ): String = buildJsonObject {
        put("id", session.id)
        put("title", session.title)
        put("status", session.status.name)
        put("stepCount", session.stepCount)
        put("usage", buildJsonObject {
            put("inputTokens", session.usage.inputTokens)
            put("outputTokens", session.usage.outputTokens)
            put("reasoningTokens", session.usage.reasoningTokens)
            put("totalTokens", session.usage.totalTokens)
        })
        put("plan", buildJsonArray {
            session.planSteps.forEach { s ->
                add(buildJsonObject {
                    put("title", s.title)
                    put("completed", s.completed)
                })
            }
        })
        put("messages", buildJsonArray {
            messages.forEach { m ->
                add(buildJsonObject {
                    put("role", m.role.name)
                    put("text", cap(JsonUtils.redactSecret(m.text, ""), maxBodyBytes, includeLarge))
                    if (m.reasoningText.isNotBlank()) {
                        put("reasoning", cap(JsonUtils.redactSecret(m.reasoningText, ""), maxBodyBytes, includeLarge))
                    }
                    put("toolCalls", buildJsonArray {
                        m.toolCalls.forEach { c ->
                            add(buildJsonObject {
                                put("name", c.name)
                                put("arguments", cap(JsonUtils.redactSecret(c.argumentsJson, ""), maxBodyBytes, includeLarge))
                                put("output", cap(JsonUtils.redactSecret(c.resultOutput, ""), maxBodyBytes, includeLarge))
                                put("durationMs", c.durationMs)
                                put("approvalState", c.approvalState.name)
                            })
                        }
                    })
                })
            }
        })
        put("journal", buildJsonArray {
            journal.forEach { e ->
                add(buildJsonObject {
                    put("type", e.changeType.name)
                    put("path", e.relativePath)
                    put("isUndo", e.isUndo)
                    put("description", e.description)
                })
            }
        })
    }.toString()

    private fun cap(text: String, maxBytes: Int, includeLarge: Boolean): String {
        if (includeLarge || text.length <= maxBytes) return text
        return text.take(maxBytes) + "\n... [EXCLUDED: exceeds export limit of $maxBytes bytes]"
    }
}
