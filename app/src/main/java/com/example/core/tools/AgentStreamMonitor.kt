package com.example.core.tools

import com.example.core.model.AgentMessage
import com.example.core.model.JournalEntry
import com.example.core.model.MessageRole
import com.example.core.model.ProposedChange
import com.example.core.model.ProposedChangeStatus
import com.example.core.model.SessionStatus
import com.example.core.model.TaskSession

enum class AgentStreamCategory(val label: String) {
    STEP("STEP"),
    TOOL("TOOL"),
    FS_PROPOSED("STAGE"),
    FS_APPLIED("FS"),
    REASONING("THINK"),
    ERROR("ERR")
}

data class AgentStreamLine(
    val id: String,
    val timestampMs: Long,
    val category: AgentStreamCategory,
    val tag: String,
    val title: String,
    val detail: String = "",
    val filePath: String? = null,
    val isLive: Boolean = false
)

/**
 * Pure-Kotlin aggregator that merges autonomous agent execution steps, tool invocations,
 * live streaming tokens, staged diffs, and committed file-system journal modifications
 * into a chronological terminal-style stream.
 */
object AgentStreamMonitor {

    fun buildStream(
        session: TaskSession?,
        messages: List<AgentMessage>,
        pendingChanges: List<ProposedChange>,
        journalEntries: List<JournalEntry>,
        streamingText: String,
        streamingReasoning: String
    ): List<AgentStreamLine> {
        val out = mutableListOf<AgentStreamLine>()

        messages.forEach { msg ->
            when (msg.role) {
                MessageRole.USER -> {
                    if (msg.text.isNotBlank()) {
                        out += AgentStreamLine(
                            id = "msg_${msg.id}",
                            timestampMs = msg.timestampMs,
                            category = AgentStreamCategory.STEP,
                            tag = "USER",
                            title = sanitizeLine(msg.text, 160)
                        )
                    }
                }
                MessageRole.ASSISTANT -> {
                    if (msg.reasoningText.isNotBlank()) {
                        out += AgentStreamLine(
                            id = "reas_${msg.id}",
                            timestampMs = msg.timestampMs,
                            category = AgentStreamCategory.REASONING,
                            tag = "THINK",
                            title = sanitizeLine(msg.reasoningText, 180)
                        )
                    }
                    if (msg.text.isNotBlank()) {
                        out += AgentStreamLine(
                            id = "asst_${msg.id}",
                            timestampMs = msg.timestampMs + 1,
                            category = AgentStreamCategory.STEP,
                            tag = "AGENT",
                            title = sanitizeLine(msg.text, 180)
                        )
                    }
                    msg.toolCalls.forEachIndexed { idx, tc ->
                        val cat = if (tc.isError) AgentStreamCategory.ERROR else AgentStreamCategory.TOOL
                        val dur = if (tc.durationMs > 0L) " (${tc.durationMs}ms)" else ""
                        val detailParts = buildList {
                            if (tc.argumentsJson.isNotBlank()) add("args: ${sanitizeLine(tc.argumentsJson, 110)}")
                            if (tc.resultOutput.isNotBlank()) add("out: ${sanitizeLine(tc.resultOutput, 140)}")
                        }
                        out += AgentStreamLine(
                            id = "tc_${msg.id}_${tc.id}_$idx",
                            timestampMs = msg.timestampMs + 2 + idx,
                            category = cat,
                            tag = "${tc.name}$dur",
                            title = if (tc.isError) "Tool error [${tc.approvalState.name}]" else "Executed [${tc.approvalState.name}]",
                            detail = detailParts.joinToString("\n")
                        )
                    }
                }
                MessageRole.TOOL -> {
                    if (msg.text.isNotBlank() && msg.toolCallId == null) {
                        out += AgentStreamLine(
                            id = "tool_${msg.id}",
                            timestampMs = msg.timestampMs,
                            category = AgentStreamCategory.TOOL,
                            tag = msg.toolName ?: "TOOL",
                            title = sanitizeLine(msg.text, 160)
                        )
                    }
                }
                MessageRole.SYSTEM -> Unit
            }
        }

        val sessionPending = if (session != null) {
            pendingChanges.filter { it.sessionId == session.id }
        } else {
            pendingChanges.takeLast(20)
        }
        sessionPending.forEach { ch ->
            val adds = ch.hunks.sumOf { h -> h.lines.count { it.kind == com.example.core.model.DiffLineKind.ADD } }
            val dels = ch.hunks.sumOf { h -> h.lines.count { it.kind == com.example.core.model.DiffLineKind.REMOVE } }
            val stat = if (adds > 0 || dels > 0) " (+$adds/-$dels)" else ""
            val statusLabel = when (ch.status) {
                ProposedChangeStatus.PENDING -> "STAGED"
                ProposedChangeStatus.APPLIED -> "APPROVED"
                ProposedChangeStatus.REJECTED -> "REJECTED"
            }
            out += AgentStreamLine(
                id = "chg_${ch.id}",
                timestampMs = ch.createdAtMs,
                category = AgentStreamCategory.FS_PROPOSED,
                tag = statusLabel,
                title = "${ch.changeType.name} ${ch.relativePath}$stat",
                detail = sanitizeLine(ch.description, 140),
                filePath = ch.relativePath
            )
        }

        val recentJournal = if (session != null) {
            journalEntries.filter { it.sessionId == session.id || it.workspaceId == session.workspaceId }.take(35)
        } else {
            journalEntries.take(25)
        }
        recentJournal.forEach { entry ->
            val tag = if (entry.isUndo) "FS UNDO" else "FS ${entry.changeType.name}"
            out += AgentStreamLine(
                id = "jrn_${entry.id}",
                timestampMs = entry.timestampMs,
                category = AgentStreamCategory.FS_APPLIED,
                tag = tag,
                title = entry.relativePath,
                detail = sanitizeLine(entry.description, 140),
                filePath = entry.relativePath
            )
        }

        val sorted = out.sortedBy { it.timestampMs }.toMutableList()
        val now = System.currentTimeMillis()
        if (session?.status == SessionStatus.RUNNING) {
            if (streamingReasoning.isNotBlank()) {
                sorted += AgentStreamLine(
                    id = "live_reasoning",
                    timestampMs = now,
                    category = AgentStreamCategory.REASONING,
                    tag = "THINK ▌",
                    title = sanitizeLine(streamingReasoning.takeLast(240), 240),
                    isLive = true
                )
            }
            if (streamingText.isNotBlank()) {
                sorted += AgentStreamLine(
                    id = "live_text",
                    timestampMs = now + 1,
                    category = AgentStreamCategory.STEP,
                    tag = "STREAM ▌",
                    title = sanitizeLine(streamingText.takeLast(240), 240),
                    isLive = true
                )
            }
        }
        return sorted.takeLast(200)
    }

    private fun sanitizeLine(raw: String, maxLen: Int): String =
        raw.replace(Regex("[\\u0000-\\u0008\\u000B-\\u001F\\u007F]"), " ")
            .replace("\r\n", "\n")
            .replace('\n', ' ')
            .trim()
            .take(maxLen)
}
