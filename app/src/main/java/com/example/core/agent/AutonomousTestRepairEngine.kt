package com.example.core.agent

import com.example.core.model.ChangeType
import com.example.core.model.DiffHunk
import com.example.core.model.ProposedChange
import com.example.core.storage.PathGuard
import com.example.core.tools.DiffEngine
import com.example.core.tools.SyntaxValidator
import com.example.core.tools.TestCaseItem
import com.example.core.tools.TestKind
import java.util.UUID

enum class AutoTestAgentPhase(val label: String) {
    IDLE("Idle"),
    RUNNING_TESTS("Testing"),
    DIAGNOSING("Diagnosing"),
    REPAIRING("Repairing"),
    VERIFYING("Verifying"),
    AWAITING_REVIEW("Needs Review"),
    GREEN("All Green"),
    FAILED_NEED_HELP("Needs Attention")
}

data class AutoTestLogEntry(
    val line: String,
    val isError: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

data class AutoTestRepairState(
    val phase: AutoTestAgentPhase = AutoTestAgentPhase.IDLE,
    val triggeredByFiles: List<String> = emptyList(),
    val attempt: Int = 0,
    val maxAttempts: Int = 2,
    val tests: List<TestCaseItem> = emptyList(),
    val logs: List<AutoTestLogEntry> = emptyList(),
    val passedCount: Int = 0,
    val failedCount: Int = 0,
    val skippedCount: Int = 0,
    val repairSummary: String? = null,
    val proposedRepairCount: Int = 0,
    val repairedFiles: List<String> = emptyList(),
    val lastSessionId: String? = null,
    val lastRunElapsedMs: Long = 0L,
    val lastUpdatedMs: Long = 0L
)

/**
 * Pure-Kotlin autonomous test-repair coordinator helpers:
 * - Builds structured failure-repair prompts with stack traces & referenced source paths
 * - Performs deterministic zero-LLM offline repairs when unambiguously safe (e.g., JSON trailing commas/BOM)
 * - Identifies candidate target files from failed suites and parsed stack frames
 */
object AutonomousTestRepairEngine {

    private val trailingCommaRegex = Regex(""",(\s*[}\]])""")

    fun collectFailureTargetFiles(failedTests: List<TestCaseItem>): Set<String> {
        val paths = linkedSetOf<String>()
        failedTests.forEach { test ->
            if (test.filePath.contains('.') && !test.kind.name.startsWith("CHECK_")) {
                paths.add(test.filePath.replace('\\', '/'))
            }
            test.stackFrames.forEach { frame ->
                val fp = frame.filePath?.replace('\\', '/')
                if (!fp.isNullOrBlank() && '.' in fp) {
                    paths.add(fp)
                }
            }
        }
        return paths
    }

    fun buildRepairPrompt(
        failedTests: List<TestCaseItem>,
        modifiedPaths: List<String>,
        attempt: Int,
        maxAttempts: Int
    ): String = buildString {
        appendLine("Autonomous Test Runner detected ${failedTests.size} failing test(s)/check(s) after modifying: ${modifiedPaths.joinToString(", ").ifEmpty { "workspace files" }}.")
        appendLine("Repair attempt $attempt of $maxAttempts.")
        appendLine()
        appendLine("Failures:")
        failedTests.take(8).forEachIndexed { idx, f ->
            appendLine("${idx + 1}. [${f.kind.badge}] ${f.name} (${f.filePath}:${f.lineNumber})")
            if (f.summary.isNotBlank()) appendLine("   Summary: ${f.summary}")
            if (f.stackTrace.isNotBlank()) {
                appendLine("   Stack Trace:")
                appendLine(f.stackTrace.take(1_400).prependIndent("   "))
            }
        }
        val suspectPaths = (modifiedPaths + collectFailureTargetFiles(failedTests)).distinct()
        if (suspectPaths.isNotEmpty()) {
            appendLine()
            appendLine("Inspect these files first: ${suspectPaths.joinToString(", ")}")
        }
        appendLine()
        appendLine("Instructions:")
        appendLine("1. Call update_plan with concise repair steps.")
        appendLine("2. Read the modified source and failing test/config files using read_file.")
        appendLine("3. Fix the root cause cleanly using replace_in_file, apply_patch, or write_file (fix buggy code or broken test assertions cleanly; never delete tests just to make them pass).")
        appendLine("4. If editing JSON/XML/YAML, validate before finishing.")
        appendLine("5. Call finish_task summarizing the exact fix.")
    }

    /**
     * Deterministic zero-LLM offline repair for trivial unambiguous schema failures
     * (such as UTF-8 BOM or trailing commas in JSON files). Only produces a proposal when
     * post-repair validation strictly succeeds.
     */
    fun tryOfflineSafeRepairs(
        guard: PathGuard,
        failedTests: List<TestCaseItem>,
        sessionId: String,
        workspaceId: String
    ): List<ProposedChange> {
        val schemaFailures = failedTests.filter { it.kind == TestKind.CHECK_SCHEMA }
        if (schemaFailures.isEmpty()) return emptyList()

        val candidateJsonPaths = collectFailureTargetFiles(schemaFailures)
            .filter { it.endsWith(".json", ignoreCase = true) }
            .distinct()

        val changes = mutableListOf<ProposedChange>()
        for (rel in candidateJsonPaths) {
            val file = runCatching { guard.resolve(rel, allowRoot = false) }.getOrNull() ?: continue
            if (!file.isFile || guard.isProtected(rel)) continue
            val original = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            if (SyntaxValidator.validateJson(original).valid) continue

            var candidate = original.removePrefix("\uFEFF")
            var prev: String
            do {
                prev = candidate
                candidate = trailingCommaRegex.replace(candidate, "$1")
            } while (candidate != prev)

            if (candidate != original && SyntaxValidator.validateJson(candidate).valid) {
                val (diffText, hunks: List<DiffHunk>) = DiffEngine.generateUnifiedDiff(rel, original, candidate)
                changes += ProposedChange(
                    id = UUID.randomUUID().toString(),
                    sessionId = sessionId,
                    workspaceId = workspaceId,
                    toolCallId = "auto_test_offline_repair",
                    changeType = ChangeType.MODIFY_FILE,
                    relativePath = rel,
                    originalContent = original,
                    proposedContent = candidate,
                    unifiedDiff = diffText,
                    hunks = hunks,
                    description = "Auto-repair JSON syntax (removed trailing comma / BOM) in $rel"
                )
            }
        }
        return changes
    }
}
