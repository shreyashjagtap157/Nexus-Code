package com.example.enterprise

import java.io.File
import java.security.MessageDigest

/**
 * Tier 1: Advanced Code Intelligence & Heuristic AST Analysis (Features 1–12).
 * Uses structured lexical/block parsing across Kotlin, Java, JS/TS, Python, Go, Rust, C/C++.
 * All outputs explicitly reflect heuristic static analysis (no external compiler daemon required).
 */
enum class SymbolKind { FUNCTION, CLASS, INTERFACE, OBJECT, ENUM, IMPORT, VARIABLE }

data class AstSymbol(
    val name: String,
    val kind: SymbolKind,
    val filePath: String,
    val startLine: Int,
    val endLine: Int,
    val parameterCount: Int = 0,
    val inferredType: String? = null,
    val hasDocComment: Boolean = false,
    val complexity: Int = 1,
    val calls: List<String> = emptyList(),
    val isPrivate: Boolean = false
)

data class CallGraphEdge(val caller: String, val callee: String, val filePath: String, val line: Int)

data class SymbolDependencyGraph(
    val symbols: List<AstSymbol>,
    val importsByFile: Map<String, List<String>>,
    val edges: List<CallGraphEdge>,
    val callersOf: Map<String, List<String>>,
    val calleesOf: Map<String, List<String>>
)

data class DeadCodeFinding(val filePath: String, val line: Int, val name: String, val kind: String, val reason: String)

data class CodeSmell(val filePath: String, val line: Int, val rule: String, val severity: String, val message: String)

data class RefactoringSuggestion(
    val filePath: String,
    val line: Int,
    val kind: String,
    val title: String,
    val preview: String
)

data class AstDiffSummary(
    val addedSymbols: List<String>,
    val removedSymbols: List<String>,
    val modifiedSignatures: List<String>
)

data class LintDiagnostic(val filePath: String, val line: Int, val severity: String, val message: String)

data class DocCoverageReport(
    val totalDeclarations: Int,
    val documentedDeclarations: Int,
    val coveragePercent: Float,
    val undocumented: List<String>
)

data class ImportOptimizationResult(
    val originalCount: Int,
    val keptCount: Int,
    val removedImports: List<String>,
    val sortedContent: String
)

data class AstTreeNode(
    val symbol: AstSymbol,
    val children: List<AstTreeNode> = emptyList()
)

data class RenameSymbolResult(
    val updatedContent: String,
    val occurrencesReplaced: Int
)

object AstSymbolIndexer {
    private val supportedExtensions = setOf(
        "kt", "kts", "java", "js", "jsx", "ts", "tsx", "py", "go", "rs", "c", "h", "cpp", "hpp"
    )
    private val ignoredDirs = setOf(".git", "build", ".gradle", "node_modules", "__pycache__", ".idea")

    private val kotlinFunRegex = Regex("""^\s*(?:(private|internal|protected|public)\s+)?(?:suspend\s+|override\s+|inline\s+|open\s+)*fun\s+(?:<[^>]+>\s*)?(?:[\w.?]+\.)?(\w+)\s*\(([^)]*)\)(?:\s*:\s*([\w<>?.,\s]+?))?(?:\s*\{|\s*=|\s*$)""")
    private val kotlinTypeRegex = Regex("""^\s*(?:(private|internal|protected|public)\s+)?(?:data\s+|sealed\s+|abstract\s+|open\s+|enum\s+|annotation\s+)*(class|interface|object)\s+(\w+)""")
    private val pyDefRegex = Regex("""^\s*(?:async\s+)?def\s+(\w+)\s*\(([^)]*)\)(?:\s*->\s*([\w\[\],.\s]+))?\s*:""")
    private val pyClassRegex = Regex("""^\s*class\s+(\w+)""")
    private val jsFunRegex = Regex("""^\s*(?:export\s+)?(?:async\s+)?function\s+(\w+)\s*\(([^)]*)\)""")
    private val goFunRegex = Regex("""^\s*func\s+(?:\([^)]+\)\s*)?(\w+)\s*\(([^)]*)\)""")
    private val rsFunRegex = Regex("""^\s*(?:pub\s+)?(?:async\s+)?fn\s+(\w+)\s*(?:<[^>]+>)?\s*\(([^)]*)\)""")
    private val javaMethodRegex = Regex("""^\s*(?:(private|protected|public)\s+)?(?:static\s+|final\s+|synchronized\s+)*[\w<>\[\]]+\s+(\w+)\s*\(([^)]*)\)\s*(?:throws\s+[\w,\s]+)?\{""")
    private val callSiteRegex = Regex("""\b([a-zA-Z_]\w*)\s*\(""")
    private val callBlacklist = setOf(
        "if", "for", "while", "when", "switch", "catch", "return", "throw", "fun", "class",
        "def", "function", "func", "fn", "println", "print", "require", "check", "assert",
        "listOf", "mapOf", "setOf", "mutableListOf", "mutableMapOf", "mutableSetOf", "remember"
    )

    fun parseSymbols(fileContent: String, filePath: String = "buffer.kt"): List<AstSymbol> {
        val lines = fileContent.lines()
        val ext = filePath.substringAfterLast('.', "kt").lowercase()
        val results = mutableListOf<AstSymbol>()

        for (i in lines.indices) {
            val line = lines[i]
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("*")) continue

            val hasDoc = hasPrecedingDocComment(lines, i)

            if (trimmed.startsWith("import ")) {
                results.add(
                    AstSymbol(
                        name = trimmed.removePrefix("import ").trim().removeSuffix(";"),
                        kind = SymbolKind.IMPORT,
                        filePath = filePath,
                        startLine = i + 1,
                        endLine = i + 1
                    )
                )
                continue
            }

            when {
                ext == "py" -> {
                    pyDefRegex.find(line)?.let { m ->
                        val end = findPythonBlockEnd(lines, i)
                        val body = lines.subList(i, end.coerceAtMost(lines.size)).joinToString("\n")
                        val params = m.groupValues[2].split(",").count { it.trim().isNotEmpty() && it.trim() != "self" }
                        results.add(
                            AstSymbol(
                                name = m.groupValues[1],
                                kind = SymbolKind.FUNCTION,
                                filePath = filePath,
                                startLine = i + 1,
                                endLine = end,
                                parameterCount = params,
                                inferredType = m.groupValues[3].trim().ifEmpty { inferReturnType(body) },
                                hasDocComment = hasDoc || hasPythonDocstring(lines, i),
                                complexity = calculateCyclomaticComplexity(body),
                                calls = extractCalls(body, m.groupValues[1]),
                                isPrivate = m.groupValues[1].startsWith("_")
                            )
                        )
                    } ?: pyClassRegex.find(line)?.let { m ->
                        val end = findPythonBlockEnd(lines, i)
                        results.add(
                            AstSymbol(
                                name = m.groupValues[1],
                                kind = SymbolKind.CLASS,
                                filePath = filePath,
                                startLine = i + 1,
                                endLine = end,
                                hasDocComment = hasDoc || hasPythonDocstring(lines, i),
                                isPrivate = m.groupValues[1].startsWith("_")
                            )
                        )
                    }
                }
                else -> {
                    kotlinTypeRegex.find(line)?.let { m ->
                        val kw = m.groupValues[2]
                        val kind = when (kw) {
                            "interface" -> SymbolKind.INTERFACE
                            "object" -> SymbolKind.OBJECT
                            else -> if (trimmed.contains("enum class")) SymbolKind.ENUM else SymbolKind.CLASS
                        }
                        val end = findBraceBlockEnd(lines, i)
                        val body = lines.subList(i, end.coerceAtMost(lines.size)).joinToString("\n")
                        results.add(
                            AstSymbol(
                                name = m.groupValues[3],
                                kind = kind,
                                filePath = filePath,
                                startLine = i + 1,
                                endLine = end,
                                hasDocComment = hasDoc,
                                complexity = calculateCyclomaticComplexity(body),
                                isPrivate = m.groupValues[1] == "private"
                            )
                        )
                    } ?: kotlinFunRegex.find(line)?.let { m ->
                        val end = findBraceBlockEnd(lines, i)
                        val body = lines.subList(i, end.coerceAtMost(lines.size)).joinToString("\n")
                        val params = m.groupValues[3].split(",").count { it.trim().isNotEmpty() }
                        results.add(
                            AstSymbol(
                                name = m.groupValues[2],
                                kind = SymbolKind.FUNCTION,
                                filePath = filePath,
                                startLine = i + 1,
                                endLine = end,
                                parameterCount = params,
                                inferredType = m.groupValues[4].trim().ifEmpty { inferReturnType(body) },
                                hasDocComment = hasDoc,
                                complexity = calculateCyclomaticComplexity(body),
                                calls = extractCalls(body, m.groupValues[2]),
                                isPrivate = m.groupValues[1] == "private"
                            )
                        )
                    } ?: (jsFunRegex.find(line) ?: goFunRegex.find(line) ?: rsFunRegex.find(line))?.let { m ->
                        val end = findBraceBlockEnd(lines, i)
                        val body = lines.subList(i, end.coerceAtMost(lines.size)).joinToString("\n")
                        val params = m.groupValues[2].split(",").count { it.trim().isNotEmpty() }
                        results.add(
                            AstSymbol(
                                name = m.groupValues[1],
                                kind = SymbolKind.FUNCTION,
                                filePath = filePath,
                                startLine = i + 1,
                                endLine = end,
                                parameterCount = params,
                                inferredType = inferReturnType(body),
                                hasDocComment = hasDoc,
                                complexity = calculateCyclomaticComplexity(body),
                                calls = extractCalls(body, m.groupValues[1])
                            )
                        )
                    } ?: if (ext == "java" || ext == "c" || ext == "cpp") {
                        javaMethodRegex.find(line)?.let { m ->
                            val name = m.groupValues[2]
                            if (name !in callBlacklist) {
                                val end = findBraceBlockEnd(lines, i)
                                val body = lines.subList(i, end.coerceAtMost(lines.size)).joinToString("\n")
                                val params = m.groupValues[3].split(",").count { it.trim().isNotEmpty() }
                                results.add(
                                    AstSymbol(
                                        name = name,
                                        kind = SymbolKind.FUNCTION,
                                        filePath = filePath,
                                        startLine = i + 1,
                                        endLine = end,
                                        parameterCount = params,
                                        hasDocComment = hasDoc,
                                        complexity = calculateCyclomaticComplexity(body),
                                        calls = extractCalls(body, name),
                                        isPrivate = m.groupValues[1] == "private"
                                    )
                                )
                            }
                        }
                    } else null
                }
            }
        }
        return results
    }

    /** Feature 3: Cyclomatic complexity metric per function or file. */
    fun calculateCyclomaticComplexity(code: String): Int {
        val branchTokens = Regex("""\b(if|else\s+if|when|case|for|while|catch|elif)\b|&&|\|\||\?:""")
        return 1 + branchTokens.findAll(code).count()
    }

    /** Feature 1 & 7: Build symbol dependency graph & inbound/outbound call hierarchy. */
    fun buildDependencyGraph(files: Map<String, String>): SymbolDependencyGraph {
        val allSymbols = mutableListOf<AstSymbol>()
        val importsByFile = mutableMapOf<String, List<String>>()
        files.forEach { (path, content) ->
            val parsed = parseSymbols(content, path)
            allSymbols.addAll(parsed)
            importsByFile[path] = parsed.filter { it.kind == SymbolKind.IMPORT }.map { it.name }
        }
        val knownFns = allSymbols.filter { it.kind == SymbolKind.FUNCTION }.map { it.name }.toSet()
        val edges = mutableListOf<CallGraphEdge>()
        val callersMap = mutableMapOf<String, MutableSet<String>>()
        val calleesMap = mutableMapOf<String, MutableSet<String>>()

        allSymbols.filter { it.kind == SymbolKind.FUNCTION }.forEach { sym ->
            sym.calls.filter { it in knownFns && it != sym.name }.forEach { callee ->
                edges.add(CallGraphEdge(sym.name, callee, sym.filePath, sym.startLine))
                callersMap.getOrPut(callee) { mutableSetOf() }.add(sym.name)
                calleesMap.getOrPut(sym.name) { mutableSetOf() }.add(callee)
            }
        }
        return SymbolDependencyGraph(
            symbols = allSymbols,
            importsByFile = importsByFile,
            edges = edges,
            callersOf = callersMap.mapValues { it.value.sorted() },
            calleesOf = calleesMap.mapValues { it.value.sorted() }
        )
    }

    /** Feature 2: Global Symbol Indexer across a workspace directory (bounded file size). */
    fun indexWorkspace(rootDir: File, maxFiles: Int = 400): SymbolDependencyGraph {
        val map = linkedMapOf<String, String>()
        if (!rootDir.exists()) return buildDependencyGraph(map)
        fun walk(dir: File) {
            if (map.size >= maxFiles) return
            dir.listFiles()?.forEach { f ->
                if (map.size >= maxFiles) return
                if (f.isDirectory) {
                    if (f.name !in ignoredDirs) walk(f)
                } else if (f.extension.lowercase() in supportedExtensions && f.length() <= 512_000L) {
                    val rel = f.relativeTo(rootDir).path.replace('\\', '/')
                    runCatching { map[rel] = f.readText() }
                }
            }
        }
        walk(rootDir)
        return buildDependencyGraph(map)
    }

    /** Feature 4: Dead code & unused import detector. */
    fun detectDeadCode(files: Map<String, String>): List<DeadCodeFinding> {
        val findings = mutableListOf<DeadCodeFinding>()
        val allContent = files.values.joinToString("\n")
        files.forEach { (path, content) ->
            val symbols = parseSymbols(content, path)
            symbols.filter { it.kind == SymbolKind.IMPORT }.forEach { imp ->
                val shortName = imp.name.substringAfterLast('.').removeSuffix(".*")
                if (shortName.isNotEmpty() && shortName != "*") {
                    val bodyWithoutImports = content.lines().filterNot { it.trim().startsWith("import ") }.joinToString("\n")
                    if (!Regex("""\b${Regex.escape(shortName)}\b""").containsMatchIn(bodyWithoutImports)) {
                        findings.add(DeadCodeFinding(path, imp.startLine, imp.name, "UNUSED_IMPORT", "Imported symbol '$shortName' is not referenced."))
                    }
                }
            }
            symbols.filter { it.kind == SymbolKind.FUNCTION && it.isPrivate }.forEach { fn ->
                val occurrences = Regex("""\b${Regex.escape(fn.name)}\b""").findAll(content).count()
                if (occurrences <= 1 && !Regex("""\b${Regex.escape(fn.name)}\b""").containsMatchIn(allContent.replace(content, ""))) {
                    findings.add(DeadCodeFinding(path, fn.startLine, fn.name, "UNUSED_PRIVATE_FN", "Private function '${fn.name}' appears unused."))
                }
            }
        }
        return findings
    }

    /** Feature 5: Dynamic type-inference heuristics for untyped declarations. */
    fun inferTypes(fileContent: String): Map<String, String> {
        val inferred = linkedMapOf<String, String>()
        val valRegex = Regex("""\b(?:val|var|let|const)\s+(\w+)\s*=\s*(.+)""")
        fileContent.lines().forEach { line ->
            val m = valRegex.find(line) ?: return@forEach
            val name = m.groupValues[1]
            val expr = m.groupValues[2].trim()
            val type = when {
                expr.startsWith("\"") || expr.startsWith("'") -> "String"
                expr == "true" || expr == "false" -> "Boolean"
                expr.matches(Regex("""^-?\d+L$""")) -> "Long"
                expr.matches(Regex("""^-?\d+$""")) -> "Int"
                expr.matches(Regex("""^-?\d+\.\d+f$""")) -> "Float"
                expr.matches(Regex("""^-?\d+\.\d+$""")) -> "Double"
                expr.startsWith("listOf") || expr.startsWith("[") -> "List<*>"
                expr.startsWith("mapOf") || expr.startsWith("{") -> "Map<*, *>"
                expr.startsWith("setOf") -> "Set<*>"
                else -> "Unknown"
            }
            if (type != "Unknown") inferred[name] = type
        }
        return inferred
    }

    /** Feature 6: Code smell & anti-pattern analyzer. */
    fun analyzeCodeSmells(fileContent: String, filePath: String): List<CodeSmell> {
        val smells = mutableListOf<CodeSmell>()
        val symbols = parseSymbols(fileContent, filePath)
        val lines = fileContent.lines()

        symbols.filter { it.kind == SymbolKind.FUNCTION }.forEach { fn ->
            val length = (fn.endLine - fn.startLine + 1).coerceAtLeast(1)
            if (length > 60) {
                smells.add(CodeSmell(filePath, fn.startLine, "LONG_METHOD", "WARN", "'${fn.name}' spans $length lines (> 60). Consider decomposing."))
            }
            if (fn.parameterCount > 6) {
                smells.add(CodeSmell(filePath, fn.startLine, "TOO_MANY_PARAMS", "WARN", "'${fn.name}' has ${fn.parameterCount} parameters (> 6). Consider a parameter object."))
            }
            if (fn.complexity > 12) {
                smells.add(CodeSmell(filePath, fn.startLine, "HIGH_COMPLEXITY", "HIGH", "'${fn.name}' cyclomatic complexity is ${fn.complexity} (> 12)."))
            }
        }
        symbols.filter { it.kind == SymbolKind.CLASS || it.kind == SymbolKind.OBJECT }.forEach { cls ->
            val length = (cls.endLine - cls.startLine + 1).coerceAtLeast(1)
            if (length > 350) {
                smells.add(CodeSmell(filePath, cls.startLine, "GOD_OBJECT", "HIGH", "'${cls.name}' spans $length lines (> 350). Split responsibilities."))
            }
        }
        var maxDepth = 0
        var depth = 0
        var deepLine = 1
        lines.forEachIndexed { idx, line ->
            depth += line.count { it == '{' } - line.count { it == '}' }
            if (depth > maxDepth) {
                maxDepth = depth
                deepLine = idx + 1
            }
        }
        if (maxDepth >= 6) {
            smells.add(CodeSmell(filePath, deepLine, "DEEP_NESTING", "WARN", "Brace nesting reaches depth $maxDepth."))
        }
        return smells
    }

    /** Feature 8: Automated refactoring suggestions with preview text. */
    fun suggestRefactorings(fileContent: String, filePath: String): List<RefactoringSuggestion> {
        val suggestions = mutableListOf<RefactoringSuggestion>()
        analyzeCodeSmells(fileContent, filePath).forEach { smell ->
            when (smell.rule) {
                "LONG_METHOD" -> suggestions.add(
                    RefactoringSuggestion(filePath, smell.line, "EXTRACT_METHOD", "Extract helper function", "Move coherent inner block near line ${smell.line} into a private helper function.")
                )
                "HIGH_COMPLEXITY" -> suggestions.add(
                    RefactoringSuggestion(filePath, smell.line, "SIMPLIFY_BRANCHES", "Flatten branching with guard clauses", "Convert nested if/else branches at line ${smell.line} into early returns or when-expressions.")
                )
                "TOO_MANY_PARAMS" -> suggestions.add(
                    RefactoringSuggestion(filePath, smell.line, "INTRODUCE_PARAM_OBJECT", "Wrap parameters in a data class", "Bundle parameters at line ${smell.line} into a strongly typed Options/Config data class.")
                )
                "GOD_OBJECT" -> suggestions.add(
                    RefactoringSuggestion(filePath, smell.line, "EXTRACT_CLASS", "Split large class into cohesive modules", "Extract distinct concerns from line ${smell.line} into focused delegates.")
                )
            }
        }
        val magicNums = Regex("""(?<![\w.])\b([2-9]\d{2,})\b(?![\w.])""").findAll(fileContent).take(3).toList()
        if (magicNums.isNotEmpty()) {
            suggestions.add(
                RefactoringSuggestion(filePath, 1, "EXTRACT_CONSTANT", "Replace magic numbers (${magicNums.joinToString { it.value }})", "Promote repeated numeric literals to named const val declarations.")
            )
        }
        return suggestions
    }

    /** Feature 9: Structural AST diff between two source snapshots. */
    fun astStructuralDiff(oldContent: String, newContent: String, filePath: String = "buffer.kt"): AstDiffSummary {
        val oldSyms = parseSymbols(oldContent, filePath).filter { it.kind != SymbolKind.IMPORT }
        val newSyms = parseSymbols(newContent, filePath).filter { it.kind != SymbolKind.IMPORT }
        val oldByName = oldSyms.associateBy { "${it.kind.name}:${it.name}" }
        val newByName = newSyms.associateBy { "${it.kind.name}:${it.name}" }

        val added = (newByName.keys - oldByName.keys).sorted()
        val removed = (oldByName.keys - newByName.keys).sorted()
        val modified = (oldByName.keys intersect newByName.keys).mapNotNull { key ->
            val a = oldByName[key] ?: return@mapNotNull null
            val b = newByName[key] ?: return@mapNotNull null
            if (a.parameterCount != b.parameterCount || a.inferredType != b.inferredType || a.complexity != b.complexity) {
                "$key (params ${a.parameterCount}->${b.parameterCount}, complexity ${a.complexity}->${b.complexity})"
            } else null
        }.sorted()

        return AstDiffSummary(added, removed, modified)
    }

    /** Feature 10: Real-time syntax tree delimiter & heuristic linter. */
    fun lintSyntaxTree(fileContent: String, filePath: String): List<LintDiagnostic> {
        val diags = mutableListOf<LintDiagnostic>()
        val ext = filePath.substringAfterLast('.', "").lowercase()
        var brace = 0
        var paren = 0
        var bracket = 0
        var inBlockComment = false

        fileContent.lines().forEachIndexed { idx, line ->
            val lineNo = idx + 1
            var inString = false
            var stringChar = '\u0000'
            var escaped = false
            var cIdx = 0
            while (cIdx < line.length) {
                val ch = line[cIdx]
                val next = if (cIdx + 1 < line.length) line[cIdx + 1] else '\u0000'
                if (inBlockComment) {
                    if (ch == '*' && next == '/') { inBlockComment = false; cIdx += 2; continue }
                    cIdx++; continue
                }
                if (inString) {
                    if (escaped) { escaped = false; cIdx++; continue }
                    if (ch == '\\') { escaped = true; cIdx++; continue }
                    if (ch == stringChar) inString = false
                    cIdx++; continue
                }
                if (ch == '/' && next == '/') break
                if (ch == '/' && next == '*') { inBlockComment = true; cIdx += 2; continue }
                if (ch == '#' && ext == "py") break
                if (ch == '"' || ch == '\'') { inString = true; stringChar = ch; cIdx++; continue }
                when (ch) {
                    '{' -> brace++
                    '}' -> { brace--; if (brace < 0) { diags.add(LintDiagnostic(filePath, lineNo, "ERROR", "Unmatched '}'")); brace = 0 } }
                    '(' -> paren++
                    ')' -> { paren--; if (paren < 0) { diags.add(LintDiagnostic(filePath, lineNo, "ERROR", "Unmatched ')'")); paren = 0 } }
                    '[' -> bracket++
                    ']' -> { bracket--; if (bracket < 0) { diags.add(LintDiagnostic(filePath, lineNo, "ERROR", "Unmatched ']'")); bracket = 0 } }
                }
                cIdx++
            }
            if (inString && !line.trimEnd().endsWith("\"\"\"")) {
                diags.add(LintDiagnostic(filePath, lineNo, "WARN", "Unclosed string literal on line $lineNo"))
            }
            if (line.contains("TODO") || line.contains("FIXME")) {
                diags.add(LintDiagnostic(filePath, lineNo, "INFO", "Task marker found on line $lineNo"))
            }
        }
        if (brace > 0) diags.add(LintDiagnostic(filePath, fileContent.lines().size, "ERROR", "$brace unclosed '{' brace(s)"))
        if (paren > 0) diags.add(LintDiagnostic(filePath, fileContent.lines().size, "ERROR", "$paren unclosed '(' paren(s)"))
        if (bracket > 0) diags.add(LintDiagnostic(filePath, fileContent.lines().size, "ERROR", "$bracket unclosed '[' bracket(s)"))
        if (inBlockComment) diags.add(LintDiagnostic(filePath, fileContent.lines().size, "ERROR", "Unclosed block comment '/*'"))
        return diags
    }

    /** Feature 11: Documentation & comment coverage analyzer. */
    fun analyzeDocCoverage(files: Map<String, String>): DocCoverageReport {
        val decls = mutableListOf<AstSymbol>()
        files.forEach { (path, content) ->
            decls.addAll(parseSymbols(content, path).filter {
                it.kind == SymbolKind.FUNCTION || it.kind == SymbolKind.CLASS || it.kind == SymbolKind.INTERFACE
            })
        }
        if (decls.isEmpty()) return DocCoverageReport(0, 0, 100f, emptyList())
        val documented = decls.count { it.hasDocComment }
        val pct = (documented * 100f) / decls.size
        val missing = decls.filterNot { it.hasDocComment }.take(20).map { "${it.filePath}:${it.startLine} ${it.name}" }
        return DocCoverageReport(decls.size, documented, pct, missing)
    }

    /** Feature 12: Automated import optimizer & sorter (prunes unused imports). */
    fun optimizeImports(fileContent: String): ImportOptimizationResult {
        val lines = fileContent.lines()
        val importIndices = lines.indices.filter { lines[it].trim().startsWith("import ") }
        if (importIndices.isEmpty()) {
            return ImportOptimizationResult(0, 0, emptyList(), fileContent)
        }
        val rawImports = importIndices.map { lines[it].trim() }.distinct()
        val body = lines.filterIndexed { idx, _ -> idx !in importIndices.toSet() }.joinToString("\n")
        val kept = mutableListOf<String>()
        val removed = mutableListOf<String>()

        rawImports.forEach { imp ->
            val target = imp.removePrefix("import ").trim().removeSuffix(";")
            val symbol = if (target.contains(" as ")) target.substringAfter(" as ").trim() else target.substringAfterLast('.')
            if (symbol == "*" || Regex("""\b${Regex.escape(symbol)}\b""").containsMatchIn(body)) {
                kept.add(imp)
            } else {
                removed.add(imp)
            }
        }
        val sortedKept = kept.sorted()
        val firstImportIdx = importIndices.first()
        val rebuilt = buildList {
            for (i in lines.indices) {
                if (i == firstImportIdx) addAll(sortedKept)
                if (i !in importIndices.toSet()) add(lines[i])
            }
        }.joinToString("\n")

        return ImportOptimizationResult(rawImports.size, sortedKept.size, removed, rebuilt)
    }

    /** Builds a nested AST structure tree from parsed flat symbols using line-range containment. */
    fun buildAstTree(symbols: List<AstSymbol>): List<AstTreeNode> {
        if (symbols.isEmpty()) return emptyList()
        val sorted = symbols.sortedWith(compareBy<AstSymbol> { it.startLine }.thenByDescending { it.endLine })
        val containerKinds = setOf(SymbolKind.CLASS, SymbolKind.INTERFACE, SymbolKind.OBJECT, SymbolKind.ENUM)

        fun buildChildren(parent: AstSymbol, pool: List<AstSymbol>): Pair<List<AstTreeNode>, Set<Int>> {
            val consumed = mutableSetOf<Int>()
            val children = mutableListOf<AstTreeNode>()
            var idx = 0
            while (idx < pool.size) {
                val cand = pool[idx]
                if (idx !in consumed &&
                    cand.startLine > parent.startLine &&
                    cand.endLine <= parent.endLine &&
                    cand.kind != SymbolKind.IMPORT
                ) {
                    consumed.add(idx)
                    if (cand.kind in containerKinds && cand.endLine > cand.startLine) {
                        val subPool = pool.subList(idx + 1, pool.size)
                        val (grandChildren, subConsumed) = buildChildren(cand, subPool)
                        subConsumed.forEach { consumed.add(idx + 1 + it) }
                        children.add(AstTreeNode(cand, grandChildren))
                    } else {
                        children.add(AstTreeNode(cand))
                    }
                }
                idx++
            }
            return children to consumed
        }

        val roots = mutableListOf<AstTreeNode>()
        val used = mutableSetOf<Int>()
        for (i in sorted.indices) {
            if (i in used) continue
            val sym = sorted[i]
            used.add(i)
            if (sym.kind in containerKinds && sym.endLine > sym.startLine) {
                val remaining = sorted.subList(i + 1, sorted.size)
                val (children, subConsumed) = buildChildren(sym, remaining)
                subConsumed.forEach { used.add(i + 1 + it) }
                roots.add(AstTreeNode(sym, children))
            } else {
                roots.add(AstTreeNode(sym))
            }
        }
        return roots
    }

    /** Safely counts and renames identifier occurrences outside single-line comments and string literals. */
    fun renameSymbol(fileContent: String, oldName: String, newName: String): RenameSymbolResult {
        val trimmedOld = oldName.trim()
        val trimmedNew = newName.trim()
        if (trimmedOld.isEmpty() || trimmedNew.isEmpty() || trimmedOld == trimmedNew) {
            return RenameSymbolResult(fileContent, 0)
        }
        var replaced = 0
        val outLines = fileContent.lines().map { line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("//") || trimmed.startsWith("#") || trimmed.startsWith("*")) {
                return@map line
            }
            val sb = StringBuilder()
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                if (ch == '/' && i + 1 < line.length && line[i + 1] == '/') {
                    sb.append(line.substring(i))
                    break
                }
                if (ch == '"' || ch == '\'') {
                    val quote = ch
                    sb.append(ch)
                    i++
                    var escaped = false
                    while (i < line.length) {
                        val sc = line[i]
                        sb.append(sc)
                        i++
                        if (escaped) {
                            escaped = false
                        } else if (sc == '\\') {
                            escaped = true
                        } else if (sc == quote) {
                            break
                        }
                    }
                    continue
                }
                if (line.startsWith(trimmedOld, i)) {
                    val beforeOk = i == 0 || !isIdentChar(line[i - 1])
                    val afterIdx = i + trimmedOld.length
                    val afterOk = afterIdx >= line.length || !isIdentChar(line[afterIdx])
                    if (beforeOk && afterOk) {
                        sb.append(trimmedNew)
                        replaced++
                        i = afterIdx
                        continue
                    }
                }
                sb.append(ch)
                i++
            }
            sb.toString()
        }
        return RenameSymbolResult(outLines.joinToString("\n"), replaced)
    }

    private fun isIdentChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch == '_'

    /** Inserts a concise KDoc, JSDoc, or Python docstring stub for the given symbol. */
    fun insertDocStub(fileContent: String, symbol: AstSymbol, filePath: String): String {
        val lines = fileContent.lines().toMutableList()
        val targetIdx = (symbol.startLine - 1).coerceIn(0, (lines.size - 1).coerceAtLeast(0))
        if (lines.isEmpty()) return fileContent
        val ext = filePath.substringAfterLast('.', "kt").lowercase()
        val indent = lines[targetIdx].takeWhile { it == ' ' || it == '\t' }

        if (ext == "py") {
            val innerIndent = "$indent    "
            val insertAt = (targetIdx + 1).coerceAtMost(lines.size)
            lines.add(insertAt, "$innerIndent\"\"\"Document ${symbol.name}.\"\"\"")
        } else {
            val docLines = mutableListOf("$indent/**", "$indent * Summary for ${symbol.name}.")
            if (symbol.kind == SymbolKind.FUNCTION && symbol.parameterCount > 0) {
                docLines.add("$indent * Accepts ${symbol.parameterCount} parameter(s).")
            }
            symbol.inferredType?.takeIf { it.isNotBlank() && it != "Unit" }?.let {
                docLines.add("$indent * @return $it result.")
            }
            docLines.add("$indent */")
            lines.addAll(targetIdx, docLines)
        }
        return lines.joinToString("\n")
    }

    /** Toggles `private` visibility on Kotlin/Java declarations when applicable. Returns null if unsupported. */
    fun toggleVisibility(fileContent: String, symbol: AstSymbol, filePath: String): String? {
        val ext = filePath.substringAfterLast('.', "kt").lowercase()
        if (ext !in setOf("kt", "kts", "java")) return null
        if (symbol.kind == SymbolKind.IMPORT) return null
        val lines = fileContent.lines().toMutableList()
        val idx = symbol.startLine - 1
        if (idx !in lines.indices) return null
        val line = lines[idx]
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val rest = line.substring(indent.length)
        val updated = when {
            rest.startsWith("private ") -> rest.removePrefix("private ")
            rest.startsWith("public ") -> "private " + rest.removePrefix("public ")
            rest.startsWith("internal ") -> "private " + rest.removePrefix("internal ")
            rest.startsWith("protected ") -> "private " + rest.removePrefix("protected ")
            else -> "private $rest"
        }
        lines[idx] = indent + updated
        return lines.joinToString("\n")
    }

    fun sha256Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun extractCalls(body: String, selfName: String): List<String> =
        callSiteRegex.findAll(body)
            .map { it.groupValues[1] }
            .filter { it != selfName && it !in callBlacklist }
            .distinct()
            .take(25)
            .toList()

    private fun inferReturnType(body: String): String? = when {
        body.contains("return true") || body.contains("return false") -> "Boolean"
        body.contains("return \"") -> "String"
        body.contains("return listOf") -> "List<*>"
        else -> null
    }

    private fun hasPrecedingDocComment(lines: List<String>, index: Int): Boolean {
        var i = index - 1
        while (i >= 0 && lines[i].isBlank()) i--
        if (i < 0) return false
        val prev = lines[i].trim()
        return prev.endsWith("*/") || prev.startsWith("///") || prev.startsWith("//") || prev.startsWith("#")
    }

    private fun hasPythonDocstring(lines: List<String>, index: Int): Boolean {
        val next = lines.getOrNull(index + 1)?.trim() ?: return false
        return next.startsWith("\"\"\"") || next.startsWith("'''")
    }

    private fun findBraceBlockEnd(lines: List<String>, startIdx: Int): Int {
        var depth = 0
        var seenOpen = false
        for (i in startIdx until lines.size) {
            val l = lines[i]
            val opens = l.count { it == '{' }
            val closes = l.count { it == '}' }
            if (opens > 0) seenOpen = true
            depth += opens - closes
            if (seenOpen && depth <= 0) return i + 1
            if (!seenOpen && i > startIdx + 2) return startIdx + 1
        }
        return lines.size
    }

    private fun findPythonBlockEnd(lines: List<String>, startIdx: Int): Int {
        val baseIndent = lines[startIdx].takeWhile { it == ' ' || it == '\t' }.length
        for (i in startIdx + 1 until lines.size) {
            val l = lines[i]
            if (l.isBlank()) continue
            val indent = l.takeWhile { it == ' ' || it == '\t' }.length
            if (indent <= baseIndent) return i
        }
        return lines.size
    }
}
