package com.example.enterprise

import java.util.concurrent.ConcurrentHashMap

/**
 * Tier 5: Multi-Agent Swarm Orchestration, Prompt Personas, Shared Blackboard,
 * Consensus Protocol, Task Router, Self-Reflection Gate & Telemetry (Features 49–60).
 */
enum class AgentRole(val label: String, val weight: Int) {
    PLANNER("Planner Architect", 2),
    CODER("Specialized Coder", 2),
    CRITIC("Adversarial Critic", 3),
    QA_TESTER("QA & Test Runner", 2),
    SECURITY_AUDITOR("Security Auditor", 3)
}

data class PromptPersona(
    val id: String,
    val name: String,
    val roleHint: String,
    val systemPrompt: String
)

data class SwarmTask(
    val id: String,
    val title: String,
    val prompt: String,
    val assignedRole: AgentRole,
    val status: String = "PENDING",
    val artifactNote: String = ""
)

data class SwarmVote(val role: AgentRole, val approve: Boolean, val rationale: String)

data class ConsensusResult(
    val approved: Boolean,
    val approvalScore: Float,
    val totalWeight: Int,
    val approveWeight: Int,
    val summary: String
)

data class BlackboardEntry(val key: String, val value: String, val author: AgentRole, val timestampMs: Long)

data class SelfReflectionCheck(val passed: Boolean, val checklist: List<Pair<String, Boolean>>)

object PromptTemplates {
    val personas: List<PromptPersona> = listOf(
        PromptPersona(
            id = "generalist",
            name = "Senior Engineer",
            roleHint = "Balanced planning & edits",
            systemPrompt = "You are a senior software engineer. Plan briefly, inspect existing code first, make minimal clean edits, and verify every change."
        ),
        PromptPersona(
            id = "refactorer",
            name = "Refactorer",
            roleHint = "Cleanliness & modularity",
            systemPrompt = "Focus on modularity, naming clarity, reduced cyclomatic complexity, and zero behavior regressions. Prefer small composable helpers."
        ),
        PromptPersona(
            id = "bug_hunter",
            name = "Bug Hunter",
            roleHint = "Root-cause debugging",
            systemPrompt = "Isolate the root cause before editing. Check nullability, boundary values, concurrency races, and state lifecycle edge cases."
        ),
        PromptPersona(
            id = "test_writer",
            name = "Test Engineer",
            roleHint = "JVM unit & edge tests",
            systemPrompt = "Write deterministic, fast JVM unit tests covering nominal paths, boundaries, failure recovery, and invariants."
        ),
        PromptPersona(
            id = "security_auditor",
            name = "Security Auditor",
            roleHint = "OWASP & zero-trust review",
            systemPrompt = "Audit code strictly for OWASP Top 10, secret leaks, path traversal, injection, insecure TLS, and missing input validation."
        ),
        PromptPersona(
            id = "docs_expert",
            name = "Docs Architect",
            roleHint = "KDoc, README & Mermaid",
            systemPrompt = "Write concise, accurate technical documentation, KDoc comments, architecture diagrams (Mermaid), and runnable usage examples."
        ),
        PromptPersona(
            id = "perf_tuner",
            name = "Performance Tuner",
            roleHint = "Memory, latency & Compose",
            systemPrompt = "Eliminate unnecessary allocations, blocking I/O on main threads, N+1 queries, and avoidable Compose recompositions."
        )
    )

    val quickTaskTemplates: List<Pair<String, String>> = listOf(
        "Audit Security" to "Run a security review on the active workspace: check for secrets, OWASP risks, and unsafe file/network handling.",
        "Refactor Module" to "Inspect the most complex file in this workspace and propose a cleaner modular refactor with minimal diffs.",
        "Generate Unit Tests" to "Create thorough JVM unit tests covering edge cases for the core business logic in this workspace.",
        "Document Architecture" to "Summarize the module architecture and produce a Mermaid flowchart in ARCHITECTURE.md.",
        "Hunt Bugs" to "Check for nullability hazards, error-handling gaps, or resource leaks and propose fixes."
    )

    fun byId(id: String): PromptPersona = personas.find { it.id == id } ?: personas.first()
}

object SwarmOrchestrator {
    // Feature 57: Shared Agent Memory Blackboard
    private val blackboard = ConcurrentHashMap<String, BlackboardEntry>()

    /** Feature 49–53: Decompose a high-level coding task into role-specialized subtasks. */
    fun decomposeTask(mainPrompt: String): List<SwarmTask> {
        val cleaned = mainPrompt.trim().ifEmpty { "Improve active workspace" }
        return listOf(
            SwarmTask("task_1", "Architecture Plan", "Break down '$cleaned' into minimal atomic steps and identify impacted files.", AgentRole.PLANNER, "READY"),
            SwarmTask("task_2", "Implementation", "Implement minimal idiomatic changes for '$cleaned' preserving existing conventions.", AgentRole.CODER, "PENDING"),
            SwarmTask("task_3", "Adversarial Review", "Critique the proposed diff for edge cases, regressions, and complexity.", AgentRole.CRITIC, "PENDING"),
            SwarmTask("task_4", "Test & Verification", "Draft or run unit checks ensuring invariants and error paths pass.", AgentRole.QA_TESTER, "PENDING"),
            SwarmTask("task_5", "Security & Secret Gate", "Scan proposed changes for OWASP findings, secret leaks, and prompt injection.", AgentRole.SECURITY_AUDITOR, "PENDING")
        )
    }

    /** Feature 60: Intelligent task delegation router selecting optimal persona/role. */
    fun routeTaskToPersona(prompt: String): PromptPersona {
        val l = prompt.lowercase()
        return when {
            l.contains("security") || l.contains("owasp") || l.contains("secret") || l.contains("cve") || l.contains("audit") -> PromptTemplates.byId("security_auditor")
            l.contains("bug") || l.contains("crash") || l.contains("fix") || l.contains("error") || l.contains("exception") -> PromptTemplates.byId("bug_hunter")
            l.contains("test") || l.contains("junit") || l.contains("coverage") || l.contains("fuzz") -> PromptTemplates.byId("test_writer")
            l.contains("refactor") || l.contains("clean") || l.contains("split") || l.contains("simplify") -> PromptTemplates.byId("refactorer")
            l.contains("doc") || l.contains("readme") || l.contains("comment") || l.contains("diagram") -> PromptTemplates.byId("docs_expert")
            l.contains("perf") || l.contains("slow") || l.contains("memory") || l.contains("leak") || l.contains("optim") -> PromptTemplates.byId("perf_tuner")
            else -> PromptTemplates.byId("generalist")
        }
    }

    /** Feature 54: Weighted Swarm Consensus Protocol (Security veto overrides majority). */
    fun evaluateConsensus(votes: List<SwarmVote>): ConsensusResult {
        if (votes.isEmpty()) return ConsensusResult(false, 0f, 0, 0, "No votes recorded.")
        val securityVeto = votes.any { it.role == AgentRole.SECURITY_AUDITOR && !it.approve }
        val totalW = votes.sumOf { it.role.weight }
        val approveW = votes.filter { it.approve }.sumOf { it.role.weight }
        val ratio = if (totalW > 0) approveW.toFloat() / totalW.toFloat() else 0f
        val approved = !securityVeto && ratio >= 0.65f
        val summary = when {
            securityVeto -> "Blocked by Security Auditor veto (${(ratio * 100).toInt()}% weighted approval)."
            approved -> "Consensus approved (${(ratio * 100).toInt()}% weighted agreement)."
            else -> "Consensus deferred (${(ratio * 100).toInt()}% < 65% threshold)."
        }
        return ConsensusResult(approved, ratio, totalW, approveW, summary)
    }

    /** Feature 57: Blackboard read/write helpers. */
    fun postToBlackboard(key: String, value: String, author: AgentRole) {
        blackboard[key] = BlackboardEntry(key, value, author, System.currentTimeMillis())
    }

    fun readBlackboard(): List<BlackboardEntry> = blackboard.values.sortedByDescending { it.timestampMs }

    fun clearBlackboard() {
        blackboard.clear()
    }

    /** Feature 58: Self-Reflection & Critique gate before presenting edits. */
    fun runSelfReflection(proposedContent: String, targetPath: String): SelfReflectionCheck {
        val noLeaks = ZeroTrustVault.scanForSecretLeaks(proposedContent).isEmpty()
        val noCriticalOwasp = RedTeamFuzzer.staticSecurityAudit(proposedContent, targetPath).none { it.severity == "CRITICAL" }
        val syntaxOk = AstSymbolIndexer.lintSyntaxTree(proposedContent, targetPath).none { it.severity == "ERROR" }
        val notEmpty = proposedContent.isNotBlank()
        val list = listOf(
            "Non-empty payload" to notEmpty,
            "No leaked API secrets" to noLeaks,
            "No critical OWASP risks" to noCriticalOwasp,
            "Balanced syntax delimiters" to syntaxOk
        )
        return SelfReflectionCheck(list.all { it.second }, list)
    }
}
