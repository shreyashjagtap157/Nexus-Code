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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

enum class ReviewFindingCategory(val label: String) {
    SECURITY("Security"),
    MEMORY_LEAK("Memory Leak"),
    STYLE("Style"),
    BUG("Correctness")
}

enum class ReviewFindingSeverity(val label: String) {
    CRITICAL("Critical"),
    HIGH("High"),
    MEDIUM("Medium"),
    LOW("Low")
}

data class StagedReviewFinding(
    val id: String = UUID.randomUUID().toString(),
    val category: ReviewFindingCategory,
    val severity: ReviewFindingSeverity,
    val filePath: String,
    val lineNumber: Int? = null,
    val title: String,
    val description: String,
    val remediation: String
)

data class StagedGitReviewReport(
    val providerName: String,
    val verdict: String, // "PASS", "WARNINGS", "BLOCK"
    val summary: String,
    val findings: List<StagedReviewFinding>,
    val usage: TokenUsage,
    val auditedFiles: List<String>,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Autonomous AI Code Review engine specialized for staged Git changes.
 * Audits exclusively for security vulnerabilities, memory leaks, style violations, and bugs
 * using the developer's configured LLM provider with strict JSON structure parsing.
 */
object StagedGitReviewEngine {

    private val secretRules: List<Triple<String, ReviewFindingSeverity, Regex>> = listOf(
        Triple("Hardcoded OpenAI / Ant Key", ReviewFindingSeverity.CRITICAL, Regex("""\bsk-(?:ant-)?[A-Za-z0-9_-]{20,}\b""")),
        Triple("Hardcoded Google API Key", ReviewFindingSeverity.CRITICAL, Regex("""\bAIza[0-9A-Za-z_-]{30,}\b""")),
        Triple("Hardcoded GitHub PAT", ReviewFindingSeverity.CRITICAL, Regex("""\b(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{25,}\b""")),
        Triple("AWS Access Key Exposed", ReviewFindingSeverity.CRITICAL, Regex("""\bAKIA[0-9A-Z]{16}\b""")),
        Triple("Private Key Material", ReviewFindingSeverity.CRITICAL, Regex("""-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----""")),
        Triple("Hardcoded Password / Secret Literal", ReviewFindingSeverity.HIGH, Regex("""(?i)\b(?:password|passwd|api_?secret|client_?secret|auth_?token)\s*[:=]\s*["'][^"']{6,}["']""")),
        Triple("Insecure Cleartext HTTP Endpoint", ReviewFindingSeverity.MEDIUM, Regex("""http://(?!127\.0\.0\.1|localhost|10\.0\.2\.2)[A-Za-z0-9.-]+""")),
        Triple("Dynamic Command Execution", ReviewFindingSeverity.HIGH, Regex("""Runtime\.getRuntime\(\)\.exec\(|ProcessBuilder\("""))
    )

    private val leakRules: List<Pair<String, Regex>> = listOf(
        "Unbounded GlobalScope coroutine" to Regex("""\bGlobalScope\.launch\b"""),
        "Static / companion Context or View reference" to Regex("""(?i)(companion\s+object|static\s+).{0,40}\b(Context|Activity|View|Fragment)\b"""),
        "Stream or Cursor opened without .use {} auto-close" to Regex("""\b(?:FileInputStream|FileOutputStream|BufferedReader|Cursor)\s*\("""),
        "Receiver / listener registered in diff — verify unregister" to Regex("""\b(?:registerReceiver|addObserver|addTextChangedListener|addOnScrollListener)\s*\(""")
    )

    private val styleRules: List<Pair<String, Regex>> = listOf(
        "Unsafe non-null assertion (!!)" to Regex("""[A-Za-z0-9_)\]]!!(?!=)"""),
        "Blocking Thread.sleep call" to Regex("""Thread\.sleep\("""),
        "Direct printStackTrace() instead of structured logger" to Regex("""\.printStackTrace\(\)"""),
        "Unresolved TODO / FIXME left in staged lines" to Regex("""\b(?:TODO|FIXME)\b""")
    )

    /**
     * Fast deterministic scanner over added (`+`) hunks in unified staged diff.
     * Catches secret leaks, common memory leaks, and style violations reliably before/alongside LLM inspection.
     */
    fun runStaticPreScan(stagedDiff: String, stagedFiles: List<String> = emptyList()): List<StagedReviewFinding> {
        if (stagedDiff.isBlank() || stagedDiff.startsWith("(No staged")) return emptyList()
        val findings = mutableListOf<StagedReviewFinding>()
        var currentFile = stagedFiles.firstOrNull().orEmpty()
        var currentNewLine = 1
        val hunkHeader = Regex("""^@@ -\d+(?:,\d+)? \+(\d+)(?:,\d+)? @@""")

        stagedDiff.lines().forEach { line ->
            when {
                line.startsWith("+++ b/") -> {
                    currentFile = line.removePrefix("+++ b/").trim()
                }
                line.startsWith("+++ ") -> {
                    val candidate = line.removePrefix("+++ ").trim()
                    if (candidate != "/dev/null") currentFile = candidate
                }
                line.startsWith("@@") -> {
                    hunkHeader.find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { start ->
                        currentNewLine = start
                    }
                }
                line.startsWith("+") && !line.startsWith("+++") -> {
                    val code = line.drop(1)
                    secretRules.forEach { (title, sev, rx) ->
                        if (rx.containsMatchIn(code)) {
                            findings.add(
                                StagedReviewFinding(
                                    category = ReviewFindingCategory.SECURITY,
                                    severity = sev,
                                    filePath = currentFile,
                                    lineNumber = currentNewLine,
                                    title = title,
                                    description = "Static security scanner flagged added line: ${code.trim().take(90)}",
                                    remediation = "Move secrets to Android Keystore / SecretVault and enforce parameterized/HTTPS APIs."
                                )
                            )
                        }
                    }
                    leakRules.forEach { (title, rx) ->
                        if (rx.containsMatchIn(code)) {
                            val skippedAutoClose = code.contains(".use") || code.contains("try (")
                            if (!skippedAutoClose) {
                                findings.add(
                                    StagedReviewFinding(
                                        category = ReviewFindingCategory.MEMORY_LEAK,
                                        severity = ReviewFindingSeverity.HIGH,
                                        filePath = currentFile,
                                        lineNumber = currentNewLine,
                                        title = title,
                                        description = "Added code pattern can leak memory or lifecycle resources: ${code.trim().take(90)}",
                                        remediation = "Bind coroutines to lifecycle/ViewModel scope, wrap streams in .use {}, and pair listeners with cleanup."
                                    )
                                )
                            }
                        }
                    }
                    styleRules.forEach { (title, rx) ->
                        if (rx.containsMatchIn(code)) {
                            findings.add(
                                StagedReviewFinding(
                                    category = ReviewFindingCategory.STYLE,
                                    severity = ReviewFindingSeverity.LOW,
                                    filePath = currentFile,
                                    lineNumber = currentNewLine,
                                    title = title,
                                    description = "Staged line violates style guard: ${code.trim().take(90)}",
                                    remediation = "Prefer safe calls/elvis, suspend delay, or clean error propagation."
                                )
                            )
                        }
                    }
                    currentNewLine++
                }
                line.startsWith(" ") -> currentNewLine++
            }
        }
        return findings
            .distinctBy { "${it.filePath}:${it.lineNumber}:${it.title}" }
            .sortedWith(compareBy<StagedReviewFinding> { it.severity.ordinal }.thenBy { it.category.ordinal })
    }

    suspend fun reviewStagedDiff(
        router: ProviderRouter,
        provider: ProviderProfile,
        apiKey: String,
        stagedFiles: List<String>,
        stagedDiff: String
    ): Result<StagedGitReviewReport> = runCatching {
        require(stagedDiff.isNotBlank() && !stagedDiff.startsWith("(No staged")) {
            "No staged Git changes to audit. Stage at least one file first."
        }
        val staticPreFindings = runStaticPreScan(stagedDiff, stagedFiles)
        val bundledDiff = stagedDiff.take(18_000)
        val preScanHint = if (staticPreFindings.isEmpty()) {
            "Static pre-scan: 0 rule matches."
        } else {
            "Static pre-scan hints (${staticPreFindings.size}):\n" + staticPreFindings.take(12).joinToString("\n") { f ->
                "- [${f.severity.name} ${f.category.name}] ${f.filePath}:${f.lineNumber ?: 1}: ${f.title}"
            }
        }

        val systemPrompt = """
            You are an autonomous Principal Security & Code Quality Reviewer auditing staged Git changes before commit.
            Analyze the staged diff carefully for:
            1. SECURITY: hardcoded secrets/tokens, path traversal, SQL/command/XSS injection, insecure TLS/crypto, exported components or unsafe deserialization.
            2. MEMORY_LEAK: leaked streams/cursors/listeners/coroutines, static Activity/Context references, unbounded caches, unclosed resources.
            3. STYLE: naming/visibility violations, dead code, missing error handling, overly complex functions.
            4. BUG: nullability bugs, race conditions, off-by-one errors, broken edge cases.

            Verify any static pre-scan hints provided and surface additional deeper semantic vulnerabilities, leaks, or bugs.
            Respond ONLY with valid JSON matching this schema:
            {
              "verdict": "PASS" | "WARNINGS" | "BLOCK",
              "summary": "1-2 sentence executive summary",
              "findings": [
                {
                  "category": "SECURITY" | "MEMORY_LEAK" | "STYLE" | "BUG",
                  "severity": "CRITICAL" | "HIGH" | "MEDIUM" | "LOW",
                  "filePath": "relative/path.ext",
                  "lineNumber": 42,
                  "title": "Short finding headline",
                  "description": "What the staged diff introduces and why it matters",
                  "remediation": "Concrete fix"
                }
              ]
            }
        """.trimIndent()

        val turn = withEndpointTelemetry(EndpointOperationKind.STAGED_AUDIT, "Audit ${stagedFiles.size} staged") {
            router.adapterFor(provider).completeTurn(
                ProviderTurnRequest(
                    profile = provider.copy(streamingEnabled = false),
                    apiKey = apiKey,
                    systemPrompt = systemPrompt,
                    messages = listOf(
                        AgentMessage(
                            id = UUID.randomUUID().toString(),
                            sessionId = "staged-git-audit",
                            role = MessageRole.USER,
                            text = "Staged files (${stagedFiles.size}): ${stagedFiles.joinToString(", ")}\n\n$preScanHint\n\nStaged Git diff:\n```diff\n$bundledDiff\n```"
                        )
                    ),
                    tools = emptyList(),
                    maxOutputTokens = 1400
                )
            )
        }

        parseReviewResponse(
            rawText = turn.text,
            providerName = "${provider.displayName} (${provider.modelName})",
            usage = turn.usage,
            auditedFiles = stagedFiles,
            staticFindings = staticPreFindings
        )
    }

    fun parseReviewResponse(
        rawText: String,
        providerName: String,
        usage: TokenUsage,
        auditedFiles: List<String>,
        staticFindings: List<StagedReviewFinding> = emptyList()
    ): StagedGitReviewReport {
        val candidateJson = extractJsonObject(rawText)
        val parsed = candidateJson?.let { JsonUtils.parseObjectOrNull(it) }
        if (parsed != null) {
            val findingsArray = parsed["findings"] as? JsonArray
            val llmFindings = findingsArray.orEmpty().mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isEmpty()) return@mapNotNull null
                val catRaw = obj["category"]?.jsonPrimitive?.contentOrNull?.uppercase()?.trim().orEmpty()
                val category = when {
                    catRaw.contains("SEC") -> ReviewFindingCategory.SECURITY
                    catRaw.contains("LEAK") || catRaw.contains("MEM") -> ReviewFindingCategory.MEMORY_LEAK
                    catRaw.contains("STYLE") -> ReviewFindingCategory.STYLE
                    else -> ReviewFindingCategory.BUG
                }
                val sevRaw = obj["severity"]?.jsonPrimitive?.contentOrNull?.uppercase()?.trim().orEmpty()
                val severity = when {
                    sevRaw.contains("CRIT") -> ReviewFindingSeverity.CRITICAL
                    sevRaw.contains("HIGH") -> ReviewFindingSeverity.HIGH
                    sevRaw.contains("LOW") -> ReviewFindingSeverity.LOW
                    else -> ReviewFindingSeverity.MEDIUM
                }
                StagedReviewFinding(
                    category = category,
                    severity = severity,
                    filePath = obj["filePath"]?.jsonPrimitive?.contentOrNull?.trim()
                        ?: auditedFiles.firstOrNull().orEmpty(),
                    lineNumber = obj["lineNumber"]?.jsonPrimitive?.intOrNull,
                    title = title,
                    description = obj["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    remediation = obj["remediation"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                )
            }
            val merged = (llmFindings + staticFindings)
                .distinctBy { "${it.filePath}:${it.lineNumber ?: -1}:${it.category.name}:${it.title.lowercase()}" }
                .sortedWith(compareBy<StagedReviewFinding> { it.severity.ordinal }.thenBy { it.category.ordinal })

            val rawVerdict = parsed["verdict"]?.jsonPrimitive?.contentOrNull?.uppercase()?.trim().orEmpty()
            val verdict = when {
                rawVerdict == "BLOCK" || merged.any { it.severity == ReviewFindingSeverity.CRITICAL } -> "BLOCK"
                rawVerdict == "WARNINGS" || merged.isNotEmpty() -> "WARNINGS"
                else -> "PASS"
            }
            val summary = parsed["summary"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.ifBlank { null }
                ?: if (merged.isEmpty()) "Staged changes look clean across security, memory, and style checks."
                else "Found ${merged.size} finding(s) across ${auditedFiles.size} staged file(s)."

            return StagedGitReviewReport(
                providerName = providerName,
                verdict = verdict,
                summary = summary,
                findings = merged,
                usage = usage,
                auditedFiles = auditedFiles
            )
        }

        // Plain-text fallback if provider ignored JSON schema (still preserves static findings)
        val trimmed = rawText.trim()
        val lower = trimmed.lowercase()
        val sortedStatic = staticFindings.sortedWith(compareBy<StagedReviewFinding> { it.severity.ordinal }.thenBy { it.category.ordinal })
        val inferredVerdict = when {
            sortedStatic.any { it.severity == ReviewFindingSeverity.CRITICAL } ||
                lower.contains("block") || lower.contains("critical") || lower.contains("vulnerability") -> "BLOCK"
            sortedStatic.isNotEmpty() || lower.contains("warning") || lower.contains("leak") || lower.contains("issue") -> "WARNINGS"
            else -> "PASS"
        }
        return StagedGitReviewReport(
            providerName = providerName,
            verdict = inferredVerdict,
            summary = trimmed.take(1600).ifBlank { "Audit completed with empty response." },
            findings = sortedStatic,
            usage = usage,
            auditedFiles = auditedFiles
        )
    }

    private fun extractJsonObject(raw: String): String? {
        val fenced = Regex("```(?:json)?\\s*(\\{[\\s\\S]*?})\\s*```", RegexOption.IGNORE_CASE).find(raw)
        if (fenced != null) return fenced.groupValues[1]
        val first = raw.indexOf('{')
        val last = raw.lastIndexOf('}')
        return if (first >= 0 && last > first) raw.substring(first, last + 1) else null
    }
}
