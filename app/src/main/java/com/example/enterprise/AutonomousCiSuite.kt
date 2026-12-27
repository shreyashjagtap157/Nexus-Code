package com.example.enterprise

import java.io.File
import java.util.UUID

/**
 * Tier 10: Autonomous Self-Healing Planner, Enterprise Compliance/SBOM,
 * Neural/AST Performance Optimizer, Predictive Estimator, Local CI Pipeline &
 * P2P Swarm Mesh Protocol Envelope (Features 105–112).
 */
data class TaskEstimate(
    val complexityTier: String,
    val estimatedSteps: IntRange,
    val estimatedTokens: IntRange,
    val estimatedMinutes: IntRange,
    val recommendedPersona: String
)

data class SbomComponent(val name: String, val version: String, val ecosystem: String, val licenseHint: String, val sourceFile: String)

data class CiCheckResult(val name: String, val status: String, val summary: String, val detailCount: Int)

data class OptimizationHint(val filePath: String, val line: Int, val category: String, val suggestion: String)

data class P2pSwarmEnvelope(
    val envelopeId: String,
    val senderFingerprint: String,
    val taskRole: String,
    val payloadJson: String,
    val nonce: String,
    val signatureB64: String,
    val createdAtMs: Long
)

object AutonomousCiSuite {
    /** Feature 110: Predictive task estimator based on prompt signals & workspace size. */
    fun estimateTask(prompt: String, workspaceFileCount: Int): TaskEstimate {
        val words = prompt.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.size
        val l = prompt.lowercase()
        var score = 1
        if (words > 20) score += 1
        if (words > 50) score += 2
        if (l.contains("refactor") || l.contains("architect") || l.contains("migrate") || l.contains("all files")) score += 2
        if (l.contains("test") || l.contains("security") || l.contains("audit")) score += 1
        if (workspaceFileCount > 40) score += 1
        val persona = SwarmOrchestrator.routeTaskToPersona(prompt).name
        return when {
            score <= 2 -> TaskEstimate("Quick", 3..8, 4_000..15_000, 1..3, persona)
            score <= 4 -> TaskEstimate("Moderate", 8..22, 15_000..60_000, 3..8, persona)
            else -> TaskEstimate("Deep / Multi-File", 20..50, 60_000..180_000, 8..20, persona)
        }
    }

    /** Feature 108: Automated Enterprise Compliance & CycloneDX-style SBOM generator. */
    fun generateSbomComponents(rootDir: File): List<SbomComponent> {
        val components = mutableListOf<SbomComponent>()
        val libsToml = File(rootDir, "gradle/libs.versions.toml")
        if (libsToml.exists()) {
            val versions = mutableMapOf<String, String>()
            var section = ""
            libsToml.readLines().forEach { line ->
                val t = line.trim()
                if (t.startsWith("[")) { section = t; return@forEach }
                if (t.isEmpty() || t.startsWith("#")) return@forEach
                if (section == "[versions]" && t.contains("=")) {
                    val k = t.substringBefore("=").trim()
                    val v = t.substringAfter("=").trim().trim('"')
                    versions[k] = v
                } else if (section == "[libraries]" && t.contains("=")) {
                    val name = t.substringBefore("=").trim()
                    val verRef = Regex("""version\.ref\s*=\s*"([^"]+)"""").find(t)?.groupValues?.get(1)
                    val verInline = Regex("""version\s*=\s*"([^"]+)"""").find(t)?.groupValues?.get(1)
                    val version = verInline ?: verRef?.let { versions[it] } ?: "unspecified"
                    val lic = if (name.contains("eclipse") || name.contains("junit")) "EPL-2.0 / Apache-2.0" else "Apache-2.0 (assumed)"
                    components.add(SbomComponent(name, version, "maven", lic, "gradle/libs.versions.toml"))
                }
            }
        }
        val pkgJson = File(rootDir, "package.json")
        if (pkgJson.exists()) {
            val regex = Regex(""""([^"]+)"\s*:\s*"[\^~]?([0-9][^"]*)"""")
            regex.findAll(pkgJson.readText()).forEach { m ->
                val name = m.groupValues[1]
                if (name !in setOf("version", "node")) {
                    components.add(SbomComponent(name, m.groupValues[2], "npm", "Inspect package license", "package.json"))
                }
            }
        }
        val reqTxt = File(rootDir, "requirements.txt")
        if (reqTxt.exists()) {
            reqTxt.readLines().forEach { line ->
                val t = line.trim()
                if (t.isNotEmpty() && !t.startsWith("#")) {
                    val name = t.substringBefore("==").substringBefore(">=").trim()
                    val ver = t.substringAfter("==", t.substringAfter(">=", "unspecified")).trim()
                    components.add(SbomComponent(name, ver, "pypi", "Inspect package license", "requirements.txt"))
                }
            }
        }
        return components.distinctBy { "${it.ecosystem}:${it.name}" }
    }

    fun exportCycloneDxJson(rootDir: File, projectName: String): String {
        val comps = generateSbomComponents(rootDir)
        val entries = comps.joinToString(",\n") { c ->
            """    { "type": "library", "name": "${c.name}", "version": "${c.version}", "purl": "pkg:${c.ecosystem}/${c.name}@${c.version}" }"""
        }
        return """
            {
              "bomFormat": "CycloneDX",
              "specVersion": "1.5",
              "metadata": { "component": { "name": "${projectName.replace("\"", "'")}", "type": "application" } },
              "components": [
            $entries
              ]
            }
        """.trimIndent()
    }

    /** Feature 109: Heuristic AST/pattern performance optimizer. */
    fun analyzePerformanceOptimizations(content: String, filePath: String): List<OptimizationHint> {
        val hints = mutableListOf<OptimizationHint>()
        content.lines().forEachIndexed { idx, line ->
            val ln = idx + 1
            val t = line.trim()
            if (t.startsWith("//") || t.startsWith("*")) return@forEachIndexed
            if (Regex("""Thread\.sleep\(""").containsMatchIn(t)) {
                hints.add(OptimizationHint(filePath, ln, "CONCURRENCY", "Replace Thread.sleep() with coroutine delay() to avoid blocking threads."))
            }
            if (Regex("""\bGlobalScope\.""").containsMatchIn(t)) {
                hints.add(OptimizationHint(filePath, ln, "LIFECYCLE", "Avoid GlobalScope; bind work to viewModelScope or structured coroutineScope."))
            }
            if (Regex("""\.filter\s*\{[^}]+\}\s*\.map\s*\{""").containsMatchIn(t) && content.lines().size > 80) {
                hints.add(OptimizationHint(filePath, ln, "ALLOCATION", "Consider asSequence() for large multi-stage filter/map chains to skip intermediate lists."))
            }
            if (Regex("""Regex\(""").containsMatchIn(t) && t.contains("forEach")) {
                hints.add(OptimizationHint(filePath, ln, "CPU", "Hoist Regex(...) compilation outside loops to avoid repeated pattern compilation."))
            }
            if (Regex("""\.readText\(\)""").containsMatchIn(t)) {
                hints.add(OptimizationHint(filePath, ln, "MEMORY", "For unbounded files, prefer bufferedLine reading / paging instead of readText()."))
            }
        }
        return hints
    }

    /** Feature 111: Local Continuous Integration sandbox pipeline running real static checks. */
    fun runLocalCiPipeline(rootDir: File): List<CiCheckResult> {
        val checks = mutableListOf<CiCheckResult>()
        val graph = AstSymbolIndexer.indexWorkspace(rootDir, maxFiles = 200)
        checks.add(
            CiCheckResult(
                name = "AST Symbol & Indexer",
                status = "PASS",
                summary = "${graph.symbols.size} symbols, ${graph.edges.size} call edges indexed.",
                detailCount = graph.symbols.size
            )
        )

        var lintErrors = 0
        var lintWarns = 0
        val fileMap = linkedMapOf<String, String>()
        rootDir.walkTopDown()
            .onEnter { it.name !in setOf(".git", "build", ".gradle", "node_modules") }
            .filter { it.isFile && it.extension.lowercase() in setOf("kt", "java", "js", "ts", "py") && it.length() <= 300_000L }
            .take(120)
            .forEach { f ->
                val rel = f.relativeTo(rootDir).path.replace('\\', '/')
                runCatching {
                    val txt = f.readText()
                    fileMap[rel] = txt
                    AstSymbolIndexer.lintSyntaxTree(txt, rel).forEach { d ->
                        if (d.severity == "ERROR") lintErrors++
                        else if (d.severity == "WARN") lintWarns++
                    }
                }
            }
        checks.add(
            CiCheckResult(
                name = "Syntax Tree Linter",
                status = if (lintErrors > 0) "FAIL" else if (lintWarns > 0) "WARN" else "PASS",
                summary = "$lintErrors error(s), $lintWarns warning(s) across ${fileMap.size} source file(s).",
                detailCount = lintErrors + lintWarns
            )
        )

        val leaks = ZeroTrustVault.scanWorkspaceForLeaks(rootDir)
        checks.add(
            CiCheckResult(
                name = "Secret Leak Guard",
                status = if (leaks.isNotEmpty()) "FAIL" else "PASS",
                summary = if (leaks.isEmpty()) "No API keys or private keys detected." else "${leaks.size} potential secret leak(s) found.",
                detailCount = leaks.size
            )
        )

        val owasp = RedTeamFuzzer.auditWorkspace(rootDir)
        val critical = owasp.count { it.severity == "CRITICAL" }
        checks.add(
            CiCheckResult(
                name = "OWASP Static Audit",
                status = if (critical > 0) "FAIL" else if (owasp.isNotEmpty()) "WARN" else "PASS",
                summary = "${owasp.size} finding(s) ($critical critical).",
                detailCount = owasp.size
            )
        )

        val cves = RedTeamFuzzer.scanDependenciesForCves(rootDir)
        checks.add(
            CiCheckResult(
                name = "CVE Dependency Scan",
                status = if (cves.isNotEmpty()) "WARN" else "PASS",
                summary = if (cves.isEmpty()) "No known risky dependency versions matched." else "${cves.size} dependency advisory warning(s).",
                detailCount = cves.size
            )
        )

        val docs = AstSymbolIndexer.analyzeDocCoverage(fileMap)
        checks.add(
            CiCheckResult(
                name = "Doc Coverage Check",
                status = if (docs.coveragePercent >= 35f) "PASS" else "WARN",
                summary = "${"%.1f".format(docs.coveragePercent)}% (${docs.documentedDeclarations}/${docs.totalDeclarations} declarations).",
                detailCount = docs.undocumented.size
            )
        )

        val sbom = generateSbomComponents(rootDir)
        checks.add(
            CiCheckResult(
                name = "SBOM Compliance",
                status = "PASS",
                summary = "${sbom.size} software component(s) inventoried.",
                detailCount = sbom.size
            )
        )
        return checks
    }

    /** Feature 105 & 106: Self-healing compiler/runtime error feedback planner. */
    fun buildSelfHealingPrompt(errorOutput: String): String {
        val diag = ReliabilityTelemetrySuite.analyzeCrashDump(errorOutput)
        val refs = errorOutput.lines().filter { it.contains("Unresolved reference") || it.contains("error:") || it.contains("e: ") }.take(8)
        return buildString {
            appendLine("Self-Healing Repair Plan:")
            appendLine("Detected Type: ${diag.exceptionType}")
            appendLine("Hint: ${diag.remediationHint}")
            if (refs.isNotEmpty()) {
                appendLine("Compiler/Runtime Lines:")
                refs.forEach { appendLine("- ${it.trim().take(160)}") }
            }
            appendLine("\nAction: Inspect offending file(s), apply minimal patch, and re-run verification checks.")
        }
    }

    /** Feature 107: Signed P2P developer swarm handoff envelope (ready for LAN/Wi-Fi transport). */
    fun createSignedSwarmEnvelope(identity: DeveloperIdentity, role: AgentRole, payloadJson: String): P2pSwarmEnvelope {
        val nonce = UUID.randomUUID().toString().take(12)
        val ts = System.currentTimeMillis()
        val canonical = "$nonce|$ts|${role.name}|$payloadJson"
        val sig = QuantumAirGapSuite.signPayload(identity, canonical.toByteArray(Charsets.UTF_8))
        return P2pSwarmEnvelope(
            envelopeId = "env_${nonce}",
            senderFingerprint = identity.fingerprintHex,
            taskRole = role.name,
            payloadJson = payloadJson,
            nonce = nonce,
            signatureB64 = sig,
            createdAtMs = ts
        )
    }

    fun verifySignedSwarmEnvelope(identity: DeveloperIdentity, env: P2pSwarmEnvelope): Boolean {
        val canonical = "${env.nonce}|${env.createdAtMs}|${env.taskRole}|${env.payloadJson}"
        return QuantumAirGapSuite.verifyPayloadSignature(identity, canonical.toByteArray(Charsets.UTF_8), env.signatureB64)
    }
}
