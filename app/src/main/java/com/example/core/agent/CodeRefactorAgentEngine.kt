package com.example.core.agent

import com.example.core.model.AppSettings
import com.example.core.model.ChangeType
import com.example.core.model.JsonUtils
import com.example.core.model.ProposedChange
import com.example.core.storage.PathGuard
import com.example.core.tools.DiffEngine
import com.example.core.tools.SyntaxValidator
import com.example.enterprise.AstSymbolIndexer
import com.example.enterprise.SymbolKind
import java.io.File
import java.util.UUID

enum class RefactorFindingCategory(val label: String) {
    LONG_METHOD("Long Method"),
    DUPLICATION("Duplication"),
    CODE_SMELL("Code Smell"),
    DEAD_CODE("Dead Code")
}

enum class RefactorSeverity(val label: String, val weight: Int) {
    HIGH("High", 8),
    MEDIUM("Medium", 4),
    LOW("Low", 2)
}

data class DuplicateLocation(
    val filePath: String,
    val startLine: Int,
    val endLine: Int
)

data class DuplicateBlockGroup(
    val id: String,
    val lineCount: Int,
    val occurrences: List<DuplicateLocation>,
    val previewSnippet: String
)

data class RefactorFinding(
    val id: String,
    val category: RefactorFindingCategory,
    val severity: RefactorSeverity,
    val rule: String,
    val filePath: String,
    val startLine: Int,
    val endLine: Int,
    val symbolName: String,
    val title: String,
    val detail: String,
    val suggestion: String,
    val duplicateLocations: List<DuplicateLocation> = emptyList()
)

data class RefactorCleanupPlan(
    val id: String,
    val title: String,
    val summary: String,
    val category: RefactorFindingCategory,
    val prioritySeverity: RefactorSeverity,
    val targetFiles: List<String>,
    val findingIds: List<String>,
    val estimatedEffort: String,
    val canAutoApplyOffline: Boolean,
    val agentPrompt: String
)

data class RefactorScanReport(
    val workspaceName: String,
    val filesScanned: Int,
    val healthScore: Int,
    val findings: List<RefactorFinding>,
    val duplicateGroups: List<DuplicateBlockGroup>,
    val plans: List<RefactorCleanupPlan>,
    val longMethodCount: Int,
    val duplicationGroupCount: Int,
    val duplicatedLinesCount: Int,
    val smellCount: Int,
    val deadCodeCount: Int,
    val scannedAtMs: Long = System.currentTimeMillis()
)

/**
 * Pure-Kotlin autonomous code refactoring scanner & one-tap cleanup plan generator.
 * Scans local project files safely through [PathGuard] using heuristic AST analysis and
 * sliding-window normalized token/line block hashing to flag code smells, long methods,
 * dead code, and intra/cross-file duplication without external compiler daemons.
 */
object CodeRefactorAgentEngine {

    private val sourceExtensions = setOf(
        "kt", "kts", "java", "js", "jsx", "ts", "tsx", "py", "go", "rs", "c", "h", "cpp", "hpp"
    )

    private const val DUP_WINDOW_SIZE = 5
    private const val MIN_DUP_WINDOW_CHARS = 100
    private const val LONG_METHOD_LINE_THRESHOLD = 60

    fun scanWorkspace(
        rootDir: File,
        workspaceName: String = rootDir.name.ifBlank { "Workspace" },
        guard: PathGuard? = null,
        ignorePatterns: List<String> = AppSettings.defaultIgnorePatterns,
        maxFiles: Int = 400
    ): RefactorScanReport {
        if (!rootDir.exists() || !rootDir.isDirectory) {
            return emptyReport(workspaceName)
        }
        val activeGuard = guard ?: PathGuard(
            workspaceRoot = rootDir,
            userIgnorePatterns = ignorePatterns
        )

        val sourceFiles = collectSourceFiles(rootDir, activeGuard, maxFiles)
        return scanFileMap(sourceFiles, workspaceName)
    }

    /**
     * Pure in-memory overload ideal for JVM unit tests and deterministic fixture evaluation.
     */
    fun scanFileMap(
        files: Map<String, String>,
        workspaceName: String = "Workspace"
    ): RefactorScanReport {
        if (files.isEmpty()) return emptyReport(workspaceName)

        val findings = mutableListOf<RefactorFinding>()

        // 1. Long Methods + Code Smells + Suggestions per file
        files.entries.sortedBy { it.key }.forEach { (relPath, content) ->
            val symbols = AstSymbolIndexer.parseSymbols(content, relPath)
            val smells = AstSymbolIndexer.analyzeCodeSmells(content, relPath)

            // Long methods (> 60 lines) with rich function telemetry
            symbols.filter { it.kind == SymbolKind.FUNCTION }.forEach { fn ->
                val lineSpan = (fn.endLine - fn.startLine + 1).coerceAtLeast(1)
                if (lineSpan > LONG_METHOD_LINE_THRESHOLD) {
                    val severity = if (lineSpan > 110 || fn.complexity > 14) {
                        RefactorSeverity.HIGH
                    } else {
                        RefactorSeverity.MEDIUM
                    }
                    findings.add(
                        RefactorFinding(
                            id = "long_${relPath}_${fn.startLine}_${fn.name}",
                            category = RefactorFindingCategory.LONG_METHOD,
                            severity = severity,
                            rule = "LONG_METHOD",
                            filePath = relPath,
                            startLine = fn.startLine,
                            endLine = fn.endLine,
                            symbolName = fn.name,
                            title = "Long method '${fn.name}' ($lineSpan lines)",
                            detail = "Lines ${fn.startLine}-${fn.endLine} • complexity ${fn.complexity}, ${fn.parameterCount} param(s).",
                            suggestion = "Extract coherent phases inside '${fn.name}' into smaller single-responsibility helper functions."
                        )
                    )
                }
            }

            // Remaining smells (skip LONG_METHOD already represented above with richer bounds)
            smells.filter { it.rule != "LONG_METHOD" }.forEach { smell ->
                val sev = when (smell.severity.uppercase()) {
                    "HIGH" -> RefactorSeverity.HIGH
                    "WARN" -> RefactorSeverity.MEDIUM
                    else -> RefactorSeverity.LOW
                }
                val advice = when (smell.rule) {
                    "HIGH_COMPLEXITY" -> "Introduce early returns, guard clauses, or lookup tables to lower branching complexity."
                    "TOO_MANY_PARAMS" -> "Group cohesive parameters into a small configuration data class or builder."
                    "GOD_OBJECT" -> "Split unrelated responsibilities into focused collaborators or repository classes."
                    "DEEP_NESTING" -> "Invert conditionals to return early and extract inner loops into helper methods."
                    else -> "Simplify control flow and tighten declaration scope."
                }
                findings.add(
                    RefactorFinding(
                        id = "smell_${smell.rule}_${relPath}_${smell.line}",
                        category = RefactorFindingCategory.CODE_SMELL,
                        severity = sev,
                        rule = smell.rule,
                        filePath = relPath,
                        startLine = smell.line,
                        endLine = smell.line,
                        symbolName = smell.rule,
                        title = smell.message,
                        detail = "${smell.rule} at line ${smell.line}",
                        suggestion = advice
                    )
                )
            }
        }

        // 2. Dead Code & Unused Imports across workspace
        val deadCode = AstSymbolIndexer.detectDeadCode(files)
        deadCode.forEach { dead ->
            val isUnusedImport = dead.kind == "UNUSED_IMPORT"
            findings.add(
                RefactorFinding(
                    id = "dead_${dead.kind}_${dead.filePath}_${dead.line}",
                    category = RefactorFindingCategory.DEAD_CODE,
                    severity = if (isUnusedImport) RefactorSeverity.LOW else RefactorSeverity.MEDIUM,
                    rule = dead.kind,
                    filePath = dead.filePath,
                    startLine = dead.line,
                    endLine = dead.line,
                    symbolName = dead.name,
                    title = if (isUnusedImport) {
                        "Unused import '${dead.name.substringAfterLast('.')}'"
                    } else {
                        "Unused private symbol '${dead.name}'"
                    },
                    detail = dead.reason,
                    suggestion = if (isUnusedImport) {
                        "Remove unused import cleanly via automated import optimization."
                    } else {
                        "Verify if '${dead.name}' is dead code and remove it if obsolete."
                    }
                )
            )
        }

        // 3. Sliding-Window Multi-Line Code Duplication Detection
        val duplicateGroups = detectDuplicateBlocks(files)
        duplicateGroups.forEach { group ->
            val primary = group.occurrences.first()
            val others = group.occurrences.drop(1)
            val otherLabel = others.joinToString(", ") { "${it.filePath}:${it.startLine}-${it.endLine}" }
            findings.add(
                RefactorFinding(
                    id = group.id,
                    category = RefactorFindingCategory.DUPLICATION,
                    severity = if (group.lineCount >= 10 || group.occurrences.size >= 3) {
                        RefactorSeverity.HIGH
                    } else {
                        RefactorSeverity.MEDIUM
                    },
                    rule = "DUPLICATE_BLOCK",
                    filePath = primary.filePath,
                    startLine = primary.startLine,
                    endLine = primary.endLine,
                    symbolName = "${group.lineCount} duplicated lines",
                    title = "Duplicated ${group.lineCount}-line block (${group.occurrences.size} occurrences)",
                    detail = "Matches $otherLabel",
                    suggestion = "Extract shared logic into a reusable helper function and parameterize differing inputs.",
                    duplicateLocations = group.occurrences
                )
            )
        }

        val sortedFindings = findings.sortedWith(
            compareByDescending<RefactorFinding> { it.severity.weight }
                .thenBy { it.category.ordinal }
                .thenBy { it.filePath }
                .thenBy { it.startLine }
        )

        val longMethodCount = sortedFindings.count { it.category == RefactorFindingCategory.LONG_METHOD }
        val smellCount = sortedFindings.count { it.category == RefactorFindingCategory.CODE_SMELL }
        val deadCodeCount = sortedFindings.count { it.category == RefactorFindingCategory.DEAD_CODE }
        val duplicatedLinesCount = duplicateGroups.sumOf { it.lineCount * (it.occurrences.size - 1) }

        val healthScore = computeHealthScore(
            filesScanned = files.size,
            findings = sortedFindings
        )

        val plans = buildCleanupPlans(
            workspaceName = workspaceName,
            findings = sortedFindings,
            duplicateGroups = duplicateGroups
        )

        return RefactorScanReport(
            workspaceName = workspaceName,
            filesScanned = files.size,
            healthScore = healthScore,
            findings = sortedFindings,
            duplicateGroups = duplicateGroups,
            plans = plans,
            longMethodCount = longMethodCount,
            duplicationGroupCount = duplicateGroups.size,
            duplicatedLinesCount = duplicatedLinesCount,
            smellCount = smellCount,
            deadCodeCount = deadCodeCount
        )
    }

    /**
     * Builds staged [ProposedChange] diffs that safely prune unused imports and sort remaining
     * imports across workspace files flagged with `UNUSED_IMPORT`, honoring protected paths
     * and preserving CRLF/LF line endings.
     */
    fun buildOfflineUnusedImportChanges(
        guard: PathGuard,
        report: RefactorScanReport,
        sessionId: String,
        workspaceId: String
    ): List<ProposedChange> {
        val targetPaths = report.findings
            .filter { it.rule == "UNUSED_IMPORT" }
            .map { it.filePath }
            .distinct()

        val changes = mutableListOf<ProposedChange>()
        targetPaths.forEach { relPath ->
            if (guard.isProtected(relPath)) return@forEach
            val file = runCatching { guard.resolve(relPath, allowRoot = false) }.getOrNull() ?: return@forEach
            if (!file.exists() || !file.isFile) return@forEach
            val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@forEach
            val usesCrlf = raw.contains("\r\n")
            val normalizedInput = if (usesCrlf) raw.replace("\r\n", "\n") else raw

            val opt = AstSymbolIndexer.optimizeImports(normalizedInput)
            if (opt.removedImports.isEmpty() || opt.sortedContent == normalizedInput) return@forEach

            val finalContent = if (usesCrlf) opt.sortedContent.replace("\n", "\r\n") else opt.sortedContent
            val validation = SyntaxValidator.validateByExtension(relPath, finalContent)
            val warning = if (validation != null && !validation.valid) validation.message else null
            val (diff, hunks) = DiffEngine.generateUnifiedDiff(relPath, raw, finalContent)
            if (diff.isBlank() || hunks.isEmpty()) return@forEach

            changes.add(
                ProposedChange(
                    id = UUID.randomUUID().toString(),
                    sessionId = sessionId,
                    workspaceId = workspaceId,
                    toolCallId = "refactor_imports_${UUID.randomUUID().toString().take(8)}",
                    changeType = ChangeType.MODIFY_FILE,
                    relativePath = relPath,
                    originalContent = raw,
                    proposedContent = finalContent,
                    originalHash = JsonUtils.sha256(raw),
                    unifiedDiff = diff,
                    hunks = hunks,
                    validationWarning = warning,
                    staleDiskWarning = false,
                    description = "Prune ${opt.removedImports.size} unused import(s) in $relPath"
                )
            )
        }
        return changes
    }

    /**
     * Generates a single consolidated autonomous prompt combining multiple cleanup plans.
     */
    fun buildConsolidatedAgentPrompt(
        workspaceName: String,
        plans: List<RefactorCleanupPlan>
    ): String {
        val aiPlans = plans.filterNot { it.canAutoApplyOffline }
        if (aiPlans.isEmpty()) {
            return "Run a quick code quality pass in '$workspaceName', inspect for any subtle duplication or smells, and summarize findings."
        }
        return buildString {
            appendLine("You are Nexus Code's Autonomous Code Refactoring Agent working in workspace '$workspaceName'.")
            appendLine("Execute a clean, behavior-preserving refactoring sweep across the following prioritized cleanup plans:")
            appendLine()
            aiPlans.forEachIndexed { idx, plan ->
                appendLine("### ${idx + 1}. ${plan.title} [${plan.prioritySeverity.label}]")
                appendLine(plan.summary)
                appendLine("Targets: ${plan.targetFiles.joinToString(", ")}")
                appendLine()
            }
            appendLine("Execution workflow:")
            appendLine("1. Call update_plan with concise verification steps.")
            appendLine("2. Read each target file via read_file before modifying anything.")
            appendLine("3. Apply minimal, idiomatic refactorings (extract helpers, flatten nesting, deduplicate shared blocks) using replace_in_file or apply_patch.")
            appendLine("4. Preserve public signatures and existing behavior; run available unit tests/validation if configured.")
            appendLine("5. Call finish_task summarizing exact files and symbols refactored.")
        }
    }

    private fun collectSourceFiles(
        rootDir: File,
        guard: PathGuard,
        maxFiles: Int
    ): Map<String, String> {
        val out = linkedMapOf<String, String>()
        fun walk(dir: File) {
            if (out.size >= maxFiles) return
            val children = dir.listFiles()?.sortedBy { it.name } ?: return
            for (child in children) {
                if (out.size >= maxFiles) break
                val rel = runCatching { guard.relativeToRoot(child) }.getOrNull() ?: continue
                if (rel.isEmpty()) continue
                if (guard.isIgnored(rel, isDir = child.isDirectory)) continue
                if (child.isDirectory) {
                    walk(child)
                } else if (child.isFile) {
                    if (guard.isProtected(rel)) continue
                    val ext = child.extension.lowercase()
                    if (ext !in sourceExtensions) continue
                    if (child.length() == 0L || child.length() > 512_000L) continue
                    val text = runCatching { child.readText(Charsets.UTF_8) }.getOrNull() ?: continue
                    if (text.contains('\u0000')) continue
                    out[rel] = text
                }
            }
        }
        walk(rootDir)
        return out
    }

    private data class NormalizedCodeLine(
        val originalLineNumber: Int,
        val normalizedText: String,
        val rawLine: String
    )

    private data class WindowHit(val filePath: String, val startIdx: Int)

    internal fun detectDuplicateBlocks(files: Map<String, String>): List<DuplicateBlockGroup> {
        val normalizedByFile = linkedMapOf<String, List<NormalizedCodeLine>>()
        files.entries.sortedBy { it.key }.forEach { (path, content) ->
            val list = mutableListOf<NormalizedCodeLine>()
            var inBlockComment = false
            content.lines().forEachIndexed { idx, raw ->
                val trimmed = raw.trim()
                if (inBlockComment) {
                    if (trimmed.contains("*/")) inBlockComment = false
                    return@forEachIndexed
                }
                if (trimmed.startsWith("/*")) {
                    if (!trimmed.contains("*/")) inBlockComment = true
                    return@forEachIndexed
                }
                if (trimmed.isEmpty() ||
                    trimmed.startsWith("//") ||
                    trimmed.startsWith("#") ||
                    trimmed.startsWith("import ") ||
                    trimmed.startsWith("package ") ||
                    trimmed == "{" || trimmed == "}" || trimmed == ");"
                ) {
                    return@forEachIndexed
                }
                val collapsed = trimmed.replace(Regex("""\s+"""), " ")
                if (collapsed.length >= 6) {
                    list.add(NormalizedCodeLine(idx + 1, collapsed, raw))
                }
            }
            if (list.size >= DUP_WINDOW_SIZE) {
                normalizedByFile[path] = list
            }
        }

        if (normalizedByFile.isEmpty()) return emptyList()

        val buckets = linkedMapOf<String, MutableList<WindowHit>>()
        normalizedByFile.forEach { (path, normLines) ->
            for (i in 0..(normLines.size - DUP_WINDOW_SIZE)) {
                val slice = normLines.subList(i, i + DUP_WINDOW_SIZE)
                val joined = slice.joinToString("\n") { it.normalizedText }
                val nonWs = joined.count { !it.isWhitespace() }
                if (nonWs < MIN_DUP_WINDOW_CHARS) continue
                val hash = JsonUtils.sha256(joined)
                buckets.getOrPut(hash) { mutableListOf() }.add(WindowHit(path, i))
            }
        }

        // Keep hashes occurring >= 2 distinct locations (different files OR non-overlapping intra-file offsets)
        val rawGroups = mutableListOf<DuplicateBlockGroup>()
        val coveredSpans = mutableListOf<Pair<String, IntRange>>()

        val sortedBuckets = buckets.values
            .filter { it.size >= 2 }
            .sortedByDescending { hits -> hits.size }

        for (hits in sortedBuckets) {
            val anchor = hits.first()
            val anchorLines = normalizedByFile[anchor.filePath] ?: continue
            val distinctHits = filterNonOverlappingHits(hits)
            if (distinctHits.size < 2) continue

            val firstHit = distinctHits.first()
            val secondHit = distinctHits[1]
            val l1 = normalizedByFile[firstHit.filePath] ?: continue
            val l2 = normalizedByFile[secondHit.filePath] ?: continue
            var matchLen = DUP_WINDOW_SIZE
            while (firstHit.startIdx + matchLen < l1.size &&
                secondHit.startIdx + matchLen < l2.size &&
                l1[firstHit.startIdx + matchLen].normalizedText ==
                l2[secondHit.startIdx + matchLen].normalizedText
            ) {
                if (firstHit.filePath == secondHit.filePath &&
                    firstHit.startIdx + matchLen >= secondHit.startIdx
                ) {
                    break
                }
                matchLen++
            }

            // Collect all occurrences that match the full extended matchLen
            val extendedText = (0 until matchLen).map { k -> l1[firstHit.startIdx + k].normalizedText }
            val matchingOccurrences = mutableListOf<DuplicateLocation>()
            distinctHits.forEach { hit ->
                val list = normalizedByFile[hit.filePath] ?: return@forEach
                if (hit.startIdx + matchLen > list.size) return@forEach
                val matchesAll = (0 until matchLen).all { k ->
                    list[hit.startIdx + k].normalizedText == extendedText[k]
                }
                if (matchesAll) {
                    val startLine = list[hit.startIdx].originalLineNumber
                    val endLine = list[hit.startIdx + matchLen - 1].originalLineNumber
                    matchingOccurrences.add(DuplicateLocation(hit.filePath, startLine, endLine))
                }
            }

            if (matchingOccurrences.size < 2) continue
            val alreadyCovered = matchingOccurrences.all { occ ->
                coveredSpans.any { (p, range) ->
                    p == occ.filePath && occ.startLine >= range.first && occ.endLine <= range.last
                }
            }
            if (alreadyCovered) continue

            matchingOccurrences.forEach { occ ->
                coveredSpans.add(occ.filePath to (occ.startLine..occ.endLine))
            }

            val preview = (0 until minOf(matchLen, 6))
                .joinToString("\n") { k -> anchorLines[firstHit.startIdx + k].rawLine }
            val spanLines = (matchingOccurrences.first().endLine - matchingOccurrences.first().startLine + 1)
                .coerceAtLeast(matchLen)

            rawGroups.add(
                DuplicateBlockGroup(
                    id = "dup_${JsonUtils.sha256(extendedText.joinToString("\n")).take(10)}",
                    lineCount = spanLines,
                    occurrences = matchingOccurrences,
                    previewSnippet = preview
                )
            )
            if (rawGroups.size >= 25) break
        }

        return rawGroups.sortedByDescending { it.lineCount * it.occurrences.size }
    }

    private fun filterNonOverlappingHits(hits: List<WindowHit>): List<WindowHit> {
        val result = mutableListOf<WindowHit>()
        for (h in hits) {
            val overlaps = result.any { existing ->
                existing.filePath == h.filePath &&
                    kotlin.math.abs(existing.startIdx - h.startIdx) < DUP_WINDOW_SIZE
            }
            if (!overlaps) result.add(h)
        }
        return result
    }

    private fun computeHealthScore(
        filesScanned: Int,
        findings: List<RefactorFinding>
    ): Int {
        if (filesScanned == 0) return 100
        if (findings.isEmpty()) return 100
        val totalPenalty = findings.sumOf { it.severity.weight }
        // Normalize gently so small projects with 1-2 smells don't drop immediately to 0
        val denominator = (filesScanned.coerceAtLeast(2) * 12.0)
        val penaltyRatio = (totalPenalty / denominator).coerceIn(0.0, 0.92)
        val absolutePenalty = (totalPenalty * 1.1).coerceAtMost(90.0)
        val blended = (100.0 - (penaltyRatio * 55.0 + absolutePenalty * 0.45))
        return blended.toInt().coerceIn(8, 100)
    }

    private fun buildCleanupPlans(
        workspaceName: String,
        findings: List<RefactorFinding>,
        duplicateGroups: List<DuplicateBlockGroup>
    ): List<RefactorCleanupPlan> {
        val plans = mutableListOf<RefactorCleanupPlan>()

        // Plan A: Offline 1-tap safe unused-import pruning
        val unusedImports = findings.filter { it.rule == "UNUSED_IMPORT" }
        if (unusedImports.isNotEmpty()) {
            val files = unusedImports.map { it.filePath }.distinct()
            plans.add(
                RefactorCleanupPlan(
                    id = "plan_prune_unused_imports",
                    title = "Prune ${unusedImports.size} Unused Import(s)",
                    summary = "Safely removes unreferenced imports and sorts remaining imports across ${files.size} file(s) offline.",
                    category = RefactorFindingCategory.DEAD_CODE,
                    prioritySeverity = RefactorSeverity.LOW,
                    targetFiles = files,
                    findingIds = unusedImports.map { it.id },
                    estimatedEffort = "Instant offline patch",
                    canAutoApplyOffline = true,
                    agentPrompt = "Remove unused imports cleanly across: ${files.joinToString(", ")}."
                )
            )
        }

        // Plan B: Duplicate Block Extraction
        val dupFindings = findings.filter { it.category == RefactorFindingCategory.DUPLICATION }
        if (dupFindings.isNotEmpty()) {
            val files = dupFindings.flatMap { f -> f.duplicateLocations.map { it.filePath } }.distinct()
            val topGroups = duplicateGroups.take(5)
            val prompt = buildString {
                appendLine("Autonomous Refactoring Plan — Deduplicate Repeated Code in '$workspaceName':")
                appendLine("1. Call update_plan outlining the shared helpers to extract and call sites to update.")
                appendLine("2. Inspect and factor out these duplicated code blocks:")
                topGroups.forEachIndexed { idx, g ->
                    val locs = g.occurrences.joinToString(" & ") { "${it.filePath}:${it.startLine}-${it.endLine}" }
                    appendLine("   ${idx + 1}) ${g.lineCount}-line block duplicated at: $locs")
                }
                appendLine("3. Read all referenced files, extract parameterized helper function(s), and update call sites cleanly with replace_in_file or apply_patch.")
                appendLine("4. Preserve behavior and verify syntax/tests, then call finish_task.")
            }
            plans.add(
                RefactorCleanupPlan(
                    id = "plan_extract_duplicates",
                    title = "Deduplicate ${dupFindings.size} Repeated Block(s)",
                    summary = "Factors shared multi-line sequences across ${files.size} file(s) into reusable helper functions.",
                    category = RefactorFindingCategory.DUPLICATION,
                    prioritySeverity = dupFindings.maxBy { it.severity.weight }.severity,
                    targetFiles = files,
                    findingIds = dupFindings.map { it.id },
                    estimatedEffort = "${(dupFindings.size * 2).coerceIn(2, 12)} agent steps",
                    canAutoApplyOffline = false,
                    agentPrompt = prompt
                )
            )
        }

        // Plan C: Decompose Long Methods (> 60 lines)
        val longMethods = findings.filter { it.category == RefactorFindingCategory.LONG_METHOD }
        if (longMethods.isNotEmpty()) {
            val files = longMethods.map { it.filePath }.distinct()
            val prompt = buildString {
                appendLine("Autonomous Refactoring Plan — Decompose Long Methods in '$workspaceName':")
                appendLine("1. Call update_plan with the methods to decompose.")
                appendLine("2. Read and refactor these oversized functions into small, cohesive private helpers:")
                longMethods.take(6).forEach { f ->
                    appendLine("   - ${f.filePath}:${f.startLine}-${f.endLine} (${f.symbolName}) — ${f.detail}")
                }
                appendLine("3. Keep public signatures identical, apply edits via replace_in_file or apply_patch, verify behavior, and call finish_task.")
            }
            plans.add(
                RefactorCleanupPlan(
                    id = "plan_decompose_long_methods",
                    title = "Decompose ${longMethods.size} Long Method(s)",
                    summary = "Splits functions exceeding $LONG_METHOD_LINE_THRESHOLD lines into focused, readable helper functions.",
                    category = RefactorFindingCategory.LONG_METHOD,
                    prioritySeverity = longMethods.maxBy { it.severity.weight }.severity,
                    targetFiles = files,
                    findingIds = longMethods.map { it.id },
                    estimatedEffort = "${(longMethods.size * 3).coerceIn(3, 16)} agent steps",
                    canAutoApplyOffline = false,
                    agentPrompt = prompt
                )
            )
        }

        // Plan D: High Complexity, Deep Nesting, God Objects & Dead Private Functions
        val remainingSmells = findings.filter {
            it.category == RefactorFindingCategory.CODE_SMELL ||
                (it.category == RefactorFindingCategory.DEAD_CODE && it.rule != "UNUSED_IMPORT")
        }
        if (remainingSmells.isNotEmpty()) {
            val files = remainingSmells.map { it.filePath }.distinct()
            val prompt = buildString {
                appendLine("Autonomous Refactoring Plan — Resolve Complexity & Structural Smells in '$workspaceName':")
                appendLine("1. Call update_plan with the targeted smell cleanups.")
                appendLine("2. Read files and simplify the following hotspots:")
                remainingSmells.take(8).forEach { f ->
                    appendLine("   - [${f.rule}] ${f.filePath}:${f.startLine} — ${f.title}. Fix hint: ${f.suggestion}")
                }
                appendLine("3. Flatten nesting via early returns, group excessive parameters, prune dead private functions if truly unused, and call finish_task.")
            }
            plans.add(
                RefactorCleanupPlan(
                    id = "plan_simplify_smells",
                    title = "Resolve ${remainingSmells.size} Complexity & Structural Smell(s)",
                    summary = "Flattens deep nesting, simplifies high-complexity branches, and cleans structural bottlenecks.",
                    category = RefactorFindingCategory.CODE_SMELL,
                    prioritySeverity = remainingSmells.maxBy { it.severity.weight }.severity,
                    targetFiles = files,
                    findingIds = remainingSmells.map { it.id },
                    estimatedEffort = "${(remainingSmells.size * 2).coerceIn(3, 14)} agent steps",
                    canAutoApplyOffline = false,
                    agentPrompt = prompt
                )
            )
        }

        return plans
    }

    private fun emptyReport(workspaceName: String): RefactorScanReport = RefactorScanReport(
        workspaceName = workspaceName,
        filesScanned = 0,
        healthScore = 100,
        findings = emptyList(),
        duplicateGroups = emptyList(),
        plans = emptyList(),
        longMethodCount = 0,
        duplicationGroupCount = 0,
        duplicatedLinesCount = 0,
        smellCount = 0,
        deadCodeCount = 0
    )
}
