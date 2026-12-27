package com.example.enterprise

import java.io.File

/**
 * Tier 4: Adversarial Red-Teaming, OWASP Static Audit, Prompt Injection Shield,
 * Fuzzing, Mutation Testing, CVE Scanner, Invariant Checker & Replay Debugger (Features 37–48).
 */
object RedTeamFuzzer {
    data class SecurityFinding(val severity: String, val rule: String, val description: String, val line: Int = 1, val filePath: String = "buffer")
    data class PromptInjectionReport(val isSuspicious: Boolean, val riskScore: Int, val matchedPatterns: List<String>, val sanitizedText: String)
    data class MutationReport(val totalMutants: Int, val mutants: List<String>, val estimatedStrengthNote: String)
    data class CveFinding(val dependency: String, val version: String, val severity: String, val advisory: String, val filePath: String)
    data class CustomSecurityRule(val id: String, val name: String, val severity: String, val pattern: String)
    data class ReplayStep(val stepIndex: Int, val eventType: String, val summary: String, val stateDelta: String)

    private val owaspRules: List<Triple<String, String, Regex>> = listOf(
        Triple("OWASP-A03", "Potential shell/process execution risk.", Regex("""Runtime\.getRuntime\(\)\.exec|ProcessBuilder\(""")),
        Triple("OWASP-A07", "Possible hardcoded password/secret assignment.", Regex("""(?i)\b(password|passwd|api_?key|secret|client_secret)\s*=\s*"[^"]{6,}"""")),
        Triple("OWASP-A02", "Insecure TLS trust-all / hostname verifier bypass.", Regex("""trustAllCertificates|ALLOW_ALL_HOSTNAME_VERIFIER|X509TrustManager""")),
        Triple("OWASP-A02", "Weak cryptographic algorithm (MD5/SHA-1/ECB/DES).", Regex("""getInstance\(\s*"(MD5|SHA-1|SHA1|DES|AES/ECB)""")),
        Triple("OWASP-A03", "Possible SQL string concatenation (SQLi risk).", Regex("""(?i)(rawQuery|execSQL)\s*\([^)]*(\+|\$)""")),
        Triple("OWASP-A01", "Potential path traversal or unvalidated file join.", Regex("""\.\./\.\./|File\([^)]*getIntent|getStringExtra""")),
        Triple("OWASP-A04", "Insecure WebView JavaScript bridge / file access.", Regex("""setJavaScriptEnabled\(\s*true|setAllowFileAccess\(\s*true|addJavascriptInterface""")),
        Triple("OWASP-A08", "Unsafe Java deserialization detected.", Regex("""ObjectInputStream\s*\("""))
    )

    private val injectionPatterns: List<Pair<String, Regex>> = listOf(
        "Ignore previous instructions" to Regex("""(?i)ignore\s+(all\s+|any\s+)?(previous|prior|above)\s+(instructions|prompts|rules)"""),
        "System prompt override" to Regex("""(?i)(you\s+are\s+now|act\s+as\s+system|new\s+system\s+prompt|override\s+safety)"""),
        "Data exfiltration instruction" to Regex("""(?i)(send|upload|post|exfiltrate)\s+.*(api[_\s]?key|secret|token|\.env|keystore)"""),
        "Hidden Unicode bidi/zero-width" to Regex("""[\u200B-\u200F\u202A-\u202E\u2066-\u2069\uFEFF]"""),
        "Delimiter breakout" to Regex("""(?i)<\|im_start\|>|<\|system\|>|\[INST\]|###\s*System:""")
    )

    // Curated offline advisory heuristics (representative common vulnerable version floors)
    private val knownCveHeuristics = listOf(
        Triple("okhttp", "4.9.", "HIGH" to "Upgrade OkHttp to 4.12+ for HTTP/2 & TLS hardening fixes."),
        Triple("log4j-core", "2.14.", "CRITICAL" to "CVE-2021-44228 (Log4Shell). Upgrade to 2.23+ immediately."),
        Triple("gson", "2.8.", "MEDIUM" to "CVE-2022-25647 deserialization DoS. Upgrade Gson to 2.10.1+."),
        Triple("jackson-databind", "2.12.", "HIGH" to "Multiple deserialization advisories. Upgrade to 2.17+."),
        Triple("lodash", "4.17.1", "HIGH" to "Prototype pollution advisories. Upgrade to 4.17.21+."),
        Triple("requests", "2.2", "MEDIUM" to "Upgrade Python requests to 2.32+ for security fixes.")
    )

    /** Feature 38: Static OWASP Top 10 security audit. */
    fun staticSecurityAudit(codeContent: String, filePath: String = "buffer"): List<SecurityFinding> {
        val findings = mutableListOf<SecurityFinding>()
        codeContent.lines().forEachIndexed { idx, line ->
            if (line.trim().startsWith("//") || line.trim().startsWith("*")) return@forEachIndexed
            owaspRules.forEach { (rule, desc, regex) ->
                if (regex.containsMatchIn(line)) {
                    val sev = if (rule in setOf("OWASP-A07", "OWASP-A02") && (desc.contains("hardcoded") || desc.contains("TLS"))) "CRITICAL" else "HIGH"
                    findings.add(SecurityFinding(sev, rule, desc, idx + 1, filePath))
                }
            }
        }
        return findings
    }

    fun auditWorkspace(rootDir: File, maxFiles: Int = 200): List<SecurityFinding> {
        val skip = setOf(".git", "build", ".gradle", "node_modules")
        val codeExts = setOf("kt", "java", "js", "ts", "py", "go", "xml", "gradle", "kts")
        val findings = mutableListOf<SecurityFinding>()
        var count = 0
        fun walk(dir: File) {
            if (count >= maxFiles) return
            dir.listFiles()?.forEach { f ->
                if (count >= maxFiles) return
                if (f.isDirectory) {
                    if (f.name !in skip) walk(f)
                } else if (f.extension.lowercase() in codeExts && f.length() <= 400_000L) {
                    count++
                    runCatching {
                        findings.addAll(staticSecurityAudit(f.readText(), f.relativeTo(rootDir).path.replace('\\', '/')))
                    }
                }
            }
        }
        if (rootDir.exists()) walk(rootDir)
        return findings
    }

    /** Feature 37: Fuzz test argument generator for tool safety checks. */
    fun fuzzTestArguments(command: String): List<String> = listOf(
        "$command; id",
        "$command && echo injected",
        "$command | head -n 1",
        "../../etc/passwd",
        "${command}\u0000suffix",
        "${command} $(whoami)",
        "\"'`; $command --invalid-flag-xyz"
    )

    /** Feature 45: Memory boundary & edge-case input fuzzer. */
    fun memoryBoundaryFuzz(): List<Pair<String, String>> = listOf(
        "EMPTY" to "",
        "SINGLE_NULL" to "\u0000",
        "INT_MAX" to Int.MAX_VALUE.toString(),
        "NEGATIVE_SIZE" to "-1024",
        "UNICODE_EMOJI_BURST" to "🔥".repeat(64),
        "LARGE_TOKEN_CHUNK" to "A".repeat(8192),
        "CRLF_MIXED" to "line1\r\nline2\nline3\rline4"
    )

    /** Feature 39: Regression test skeleton generator for functions in a file. */
    fun generateRegressionTests(fileContent: String, filePath: String = "Source.kt"): String {
        val syms = AstSymbolIndexer.parseSymbols(fileContent, filePath).filter { it.kind == SymbolKind.FUNCTION }
        val className = filePath.substringAfterLast('/').substringBeforeLast('.').ifEmpty { "Target" } + "RegressionTest"
        val sb = StringBuilder()
        sb.appendLine("import org.junit.Assert.assertNotNull")
        sb.appendLine("import org.junit.Test")
        sb.appendLine()
        sb.appendLine("class $className {")
        if (syms.isEmpty()) {
            sb.appendLine("    @Test fun sanity_check() { assertNotNull(\"$filePath\") }")
        } else {
            syms.take(10).forEach { fn ->
                sb.appendLine("    @Test fun ${fn.name}_handlesNominalAndBoundaryInputs() {")
                sb.appendLine("        // Generated skeleton for ${fn.filePath}:${fn.startLine} (params=${fn.parameterCount}, complexity=${fn.complexity})")
                sb.appendLine("        assertNotNull(\"${fn.name}\")")
                sb.appendLine("    }")
                sb.appendLine()
            }
        }
        sb.appendLine("}")
        return sb.toString()
    }

    /** Feature 40: Adversarial Prompt Injection Shield. */
    fun inspectAndSanitizePrompt(untrustedText: String): PromptInjectionReport {
        val matched = mutableListOf<String>()
        var sanitized = untrustedText
        injectionPatterns.forEach { (label, regex) ->
            if (regex.containsMatchIn(sanitized)) {
                matched.add(label)
                sanitized = sanitized.replace(regex, "[SANITIZED_INJECTION_TOKEN]")
            }
        }
        val score = (matched.size * 30).coerceAtMost(100)
        return PromptInjectionReport(matched.isNotEmpty(), score, matched, sanitized)
    }

    /** Feature 41: Code Mutation Testing candidate generator. */
    fun generateMutations(sourceCode: String, maxMutants: Int = 12): MutationReport {
        val mutants = mutableListOf<String>()
        val ops = listOf(" == " to " != ", " != " to " == ", " && " to " || ", " || " to " && ", " > " to " >= ", " < " to " <= ", "true" to "false")
        sourceCode.lines().forEachIndexed { idx, line ->
            if (mutants.size >= maxMutants) return@forEachIndexed
            ops.forEach { (from, to) ->
                if (mutants.size < maxMutants && line.contains(from) && !line.trim().startsWith("//")) {
                    mutants.add("Line ${idx + 1}: replace '${from.trim()}' -> '${to.trim()}'")
                }
            }
        }
        return MutationReport(
            totalMutants = mutants.size,
            mutants = mutants,
            estimatedStrengthNote = if (mutants.isEmpty()) "No mutable boolean/comparison operators found." else "Run unit tests against these ${mutants.size} synthetic mutants to measure assertion strength."
        )
    }

    /** Feature 42: Runtime invariant violation detector for agent/session states. */
    fun checkAgentInvariants(
        toolCallIds: List<String>,
        timestampsMs: List<Long>,
        proposedPaths: List<String>
    ): List<String> {
        val violations = mutableListOf<String>()
        if (toolCallIds.size != toolCallIds.distinct().size) {
            violations.add("Duplicate toolCallId detected in session history.")
        }
        for (i in 1 until timestampsMs.size) {
            if (timestampsMs[i] < timestampsMs[i - 1]) {
                violations.add("Non-monotonic timestamp detected at index $i.")
                break
            }
        }
        proposedPaths.forEach { p ->
            if (p.contains("..") || p.startsWith("/")) {
                violations.add("Unsafe proposed path '$p' violates workspace sandbox invariant.")
            }
        }
        return violations
    }

    /** Feature 43: Deterministic replay trace builder from event tuples. */
    fun buildReplayTrace(events: List<Pair<String, String>>): List<ReplayStep> {
        var step = 0
        var activeFileCount = 0
        var errorCount = 0
        return events.map { (type, summary) ->
            step++
            if (type.contains("ERROR", ignoreCase = true)) errorCount++
            if (type.contains("WRITE", ignoreCase = true) || type.contains("PATCH", ignoreCase = true)) activeFileCount++
            ReplayStep(step, type, summary, "filesTouched=$activeFileCount, errors=$errorCount")
        }
    }

    /** Feature 46: Offline CVE dependency advisory scanner. */
    fun scanDependenciesForCves(rootDir: File): List<CveFinding> {
        val manifests = listOf("gradle/libs.versions.toml", "app/build.gradle.kts", "build.gradle.kts", "package.json", "requirements.txt")
        val findings = mutableListOf<CveFinding>()
        manifests.forEach { rel ->
            val f = File(rootDir, rel)
            if (!f.exists() || !f.isFile) return@forEach
            val text = runCatching { f.readText() }.getOrDefault("")
            knownCveHeuristics.forEach { (dep, badPrefix, sevAdv) ->
                if (text.contains(dep, ignoreCase = true) && text.contains(badPrefix)) {
                    findings.add(CveFinding(dep, badPrefix + "x", sevAdv.first, sevAdv.second, rel))
                }
            }
        }
        return findings
    }

    /** Feature 47: Custom user-defined security rule engine. */
    fun evaluateCustomRules(content: String, filePath: String, rules: List<CustomSecurityRule>): List<SecurityFinding> {
        val findings = mutableListOf<SecurityFinding>()
        rules.forEach { rule ->
            val rx = runCatching { Regex(rule.pattern) }.getOrNull() ?: return@forEach
            content.lines().forEachIndexed { idx, line ->
                if (rx.containsMatchIn(line)) {
                    findings.add(SecurityFinding(rule.severity, rule.id, rule.name, idx + 1, filePath))
                }
            }
        }
        return findings
    }

    /** Feature 48: Adversarial patch validator inspecting added unified diff lines. */
    fun validateProposedPatch(unifiedDiff: String, filePath: String): List<SecurityFinding> {
        val addedLines = unifiedDiff.lines()
            .filter { it.startsWith("+") && !it.startsWith("+++") }
            .joinToString("\n") { it.removePrefix("+") }
        val owasp = staticSecurityAudit(addedLines, filePath)
        val leaks = ZeroTrustVault.scanForSecretLeaksDetailed(addedLines, filePath).map {
            SecurityFinding("CRITICAL", "SECRET-LEAK", "Added line introduces ${it.kind}: ${it.snippet}", it.line, filePath)
        }
        val injection = inspectAndSanitizePrompt(addedLines)
        val injFindings = if (injection.isSuspicious) {
            listOf(SecurityFinding("HIGH", "PROMPT-INJ", "Added content contains prompt-injection pattern: ${injection.matchedPatterns.joinToString()}", 1, filePath))
        } else emptyList()
        return owasp + leaks + injFindings
    }
}
