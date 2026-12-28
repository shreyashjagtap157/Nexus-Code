package com.example.enterprise

import java.io.File
import java.security.MessageDigest
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Tier 2: Semantic Vector RAG & Local Hybrid Search Engine (Features 13–24).
 * Pure-Kotlin TF-IDF + BM25-inspired vector space indexing with incremental hash caching,
 * semantic chunking, query expansion, context window compression, knowledge graph, and heatmap.
 */
data class CodeChunk(
    val path: String,
    val chunkId: Int,
    val label: String,
    val startLine: Int,
    val endLine: Int,
    val text: String,
    val contentHash: String = "",
    val vector: Map<String, Double> = emptyMap()
)

data class RagSearchResult(
    val chunk: CodeChunk,
    val semanticScore: Double,
    val lexicalScore: Double,
    val hybridScore: Double,
    val matchedTerms: List<String>
)

data class KnowledgeEdge(val source: String, val relation: String, val target: String, val filePath: String)

data class ContextCompressionSummary(
    val originalTurns: Int,
    val retainedTurns: Int,
    val compressedTurns: Int,
    val summaryText: String
)

data class FileHeatmapEntry(val path: String, val relevance: Float, val topChunkLabel: String)

object VectorRagEngine {
    private val stopWords = setOf(
        "the", "and", "for", "with", "this", "that", "from", "return", "val", "var", "fun",
        "class", "private", "public", "internal", "override", "import", "package", "null", "true", "false"
    )

    private val synonyms: Map<String, List<String>> = mapOf(
        "auth" to listOf("login", "signin", "token", "credential", "password", "oauth", "vault"),
        "security" to listOf("crypto", "encrypt", "decrypt", "keystore", "tls", "hash", "audit", "owasp"),
        "ui" to listOf("compose", "screen", "dialog", "button", "theme", "layout", "scaffold"),
        "git" to listOf("commit", "branch", "diff", "merge", "stash", "tag", "blame", "reflog"),
        "db" to listOf("room", "dao", "entity", "sqlite", "query", "migration", "storage"),
        "error" to listOf("exception", "fail", "crash", "retry", "timeout", "warning", "fallback"),
        "test" to listOf("assert", "verify", "mock", "fake", "junit", "fuzz", "mutation"),
        "network" to listOf("http", "okhttp", "sse", "stream", "socket", "url", "api", "rest"),
        "perf" to listOf("cache", "memory", "latency", "optimize", "parallel", "async", "coroutine")
    )

    // Feature 21: Content-hash embedding cache for incremental invalidation
    private val vectorCache = LinkedHashMap<String, Map<String, Double>>()
    private val fileHashCache = LinkedHashMap<String, String>()
    private val chunksByFile = LinkedHashMap<String, List<CodeChunk>>()
    private var idfWeights: Map<String, Double> = emptyMap()

    fun tokenize(text: String): List<String> =
        text.lowercase()
            .replace(Regex("([a-z])([A-Z])"), "$1 $2")
            .replace(Regex("[^a-z0-9_]+"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 && it !in stopWords }

    /** Feature 24: Offline semantic query expander. */
    fun expandSemanticQuery(query: String): List<String> {
        val base = tokenize(query).toMutableSet()
        base.toList().forEach { term ->
            synonyms[term]?.let { base.addAll(it) }
            synonyms.forEach { (k, vals) ->
                if (term in vals) { base.add(k); base.addAll(vals.take(3)) }
            }
        }
        return base.toList()
    }

    /** Feature 14 & 23: AST-aware & multi-modal chunking (code symbols + Markdown sections). */
    fun chunkDocument(path: String, content: String, maxChunkLines: Int = 45): List<CodeChunk> {
        val lines = content.lines()
        if (lines.isEmpty()) return emptyList()
        val ext = path.substringAfterLast('.', "").lowercase()
        val chunks = mutableListOf<CodeChunk>()

        if (ext == "md" || ext == "txt") {
            var start = 0
            var label = path.substringAfterLast('/')
            lines.forEachIndexed { idx, line ->
                if (line.startsWith("#") && idx > start) {
                    val body = lines.subList(start, idx).joinToString("\n")
                    chunks.add(buildChunk(path, chunks.size, label, start + 1, idx, body))
                    start = idx
                    label = line.trimStart('#', ' ').ifEmpty { path }
                }
            }
            val tail = lines.subList(start, lines.size).joinToString("\n")
            if (tail.isNotBlank()) chunks.add(buildChunk(path, chunks.size, label, start + 1, lines.size, tail))
            return chunks
        }

        val symbols = AstSymbolIndexer.parseSymbols(content, path).filter {
            it.kind == SymbolKind.FUNCTION || it.kind == SymbolKind.CLASS || it.kind == SymbolKind.INTERFACE
        }
        if (symbols.isNotEmpty()) {
            symbols.forEach { sym ->
                val s = (sym.startLine - 1).coerceIn(0, lines.lastIndex)
                val e = sym.endLine.coerceIn(s + 1, lines.size)
                val body = lines.subList(s, minOf(e, s + maxChunkLines)).joinToString("\n")
                chunks.add(buildChunk(path, chunks.size, "${sym.kind.name.lowercase()} ${sym.name}", sym.startLine, e, body))
            }
            return chunks
        }

        var cursor = 0
        while (cursor < lines.size) {
            val end = minOf(cursor + maxChunkLines, lines.size)
            val body = lines.subList(cursor, end).joinToString("\n")
            chunks.add(buildChunk(path, chunks.size, "${path.substringAfterLast('/')}:${cursor + 1}-$end", cursor + 1, end, body))
            cursor = end
        }
        return chunks
    }

    /** Feature 17: Incremental workspace indexer updating only changed file hashes. */
    @Synchronized
    fun indexFilesIncrementally(files: Map<String, String>): Int {
        var reindexed = 0
        val currentPaths = files.keys
        (chunksByFile.keys - currentPaths).toList().forEach { stale ->
            chunksByFile.remove(stale)
            fileHashCache.remove(stale)
        }
        files.forEach { (path, content) ->
            val hash = sha256(content)
            if (fileHashCache[path] != hash) {
                fileHashCache[path] = hash
                chunksByFile[path] = chunkDocument(path, content)
                reindexed++
            }
        }
        recomputeIdf()
        return reindexed
    }

    @Synchronized
    fun indexWorkspaceDir(rootDir: File, maxFiles: Int = 250): Int {
        val textExts = setOf("kt", "kts", "java", "js", "ts", "tsx", "py", "go", "rs", "c", "cpp", "md", "json", "yaml", "yml", "xml")
        val skip = setOf(".git", "build", ".gradle", "node_modules", "__pycache__")
        val map = linkedMapOf<String, String>()
        fun walk(dir: File) {
            if (map.size >= maxFiles) return
            dir.listFiles()?.forEach { f ->
                if (map.size >= maxFiles) return
                if (f.isDirectory) {
                    if (f.name !in skip) walk(f)
                } else if (f.extension.lowercase() in textExts && f.length() <= 300_000L) {
                    runCatching { map[f.relativeTo(rootDir).path.replace('\\', '/')] = f.readText() }
                }
            }
        }
        if (rootDir.exists()) walk(rootDir)
        return indexFilesIncrementally(map)
    }

    @Synchronized
    fun getAllChunks(): List<CodeChunk> = chunksByFile.values.flatten()

    @Synchronized
    fun cacheStats(): Pair<Int, Int> = fileHashCache.size to vectorCache.size

    @Synchronized
    fun clearCache() {
        vectorCache.clear()
        fileHashCache.clear()
        chunksByFile.clear()
        idfWeights = emptyMap()
    }

    fun computeTfIdf(text: String): Map<String, Double> {
        val tokens = tokenize(text)
        if (tokens.isEmpty()) return emptyMap()
        val counts = tokens.groupingBy { it }.eachCount()
        val total = tokens.size.toDouble()
        return counts.mapValues { (term, count) ->
            val tf = count / total
            val idf = idfWeights[term] ?: 1.0
            tf * idf
        }
    }

    /** Feature 13: Cosine similarity vector math. */
    fun cosineSimilarity(v1: Map<String, Double>, v2: Map<String, Double>): Double {
        if (v1.isEmpty() || v2.isEmpty()) return 0.0
        val commonKeys = v1.keys.intersect(v2.keys)
        if (commonKeys.isEmpty()) return 0.0
        val dot = commonKeys.sumOf { (v1[it] ?: 0.0) * (v2[it] ?: 0.0) }
        val norm1 = sqrt(v1.values.sumOf { it * it })
        val norm2 = sqrt(v2.values.sumOf { it * it })
        return if (norm1 == 0.0 || norm2 == 0.0) 0.0 else dot / (norm1 * norm2)
    }

    /** Backward-compatible vector chunk search. */
    fun searchChunks(query: String, chunks: List<CodeChunk>, topK: Int = 5): List<CodeChunk> =
        hybridSearch(query, chunks, topK).map { it.chunk }

    /** Feature 15 & 19: Hybrid lexical + semantic vector search with relevance scoring. */
    fun hybridSearch(query: String, chunks: List<CodeChunk> = getAllChunks(), topK: Int = 8, expandQuery: Boolean = true): List<RagSearchResult> {
        if (query.isBlank() || chunks.isEmpty()) return emptyList()
        val queryTerms = if (expandQuery) expandSemanticQuery(query) else tokenize(query)
        val expandedQueryText = queryTerms.joinToString(" ")
        val queryVec = computeTfIdf(expandedQueryText)
        val lowerQuery = query.lowercase()

        return chunks.map { chunk ->
            val chunkVec = chunk.vector.ifEmpty {
                vectorCache.getOrPut(chunk.contentHash.ifEmpty { sha256(chunk.text) }) { computeTfIdf(chunk.text) }
            }
            val sem = cosineSimilarity(queryVec, chunkVec)
            val lowerText = chunk.text.lowercase()
            val matched = queryTerms.filter { lowerText.contains(it) }
            val lex = if (queryTerms.isEmpty()) 0.0 else {
                val termCoverage = matched.size.toDouble() / queryTerms.size.toDouble()
                val exactBoost = if (lowerText.contains(lowerQuery)) 0.35 else 0.0
                (termCoverage + exactBoost).coerceAtMost(1.0)
            }
            val hybrid = (sem * 0.55) + (lex * 0.45)
            RagSearchResult(chunk, sem, lex, hybrid, matched.take(6))
        }
            .filter { it.hybridScore > 0.01 }
            .sortedByDescending { it.hybridScore }
            .take(topK)
    }

    /** Feature 22: Vector similarity heatmap per file for Canvas visualization. */
    fun computeFileHeatmap(query: String, chunks: List<CodeChunk> = getAllChunks()): List<FileHeatmapEntry> {
        val ranked = hybridSearch(query, chunks, topK = 50, expandQuery = true)
        return ranked.groupBy { it.chunk.path }
            .mapNotNull { (path, items) ->
                val best = items.maxByOrNull { it.hybridScore } ?: return@mapNotNull null
                FileHeatmapEntry(path, best.hybridScore.toFloat().coerceIn(0f, 1f), best.chunk.label)
            }
            .sortedByDescending { it.relevance }
    }

    /** Feature 16: Salience-ranked context window compression keeping recent turns & tool errors. */
    fun compressContextWindow(messages: List<String>, keepLast: Int = 6): ContextCompressionSummary {
        if (messages.size <= keepLast) {
            return ContextCompressionSummary(messages.size, messages.size, 0, "")
        }
        val older = messages.dropLast(keepLast)
        val highlights = older.filter { m ->
            val l = m.lowercase()
            l.contains("error") || l.contains("decision") || l.contains("plan") || l.contains("file") || l.contains("commit")
        }.take(6).map { it.take(140).replace("\n", " ") }
        val summary = if (highlights.isEmpty()) {
            "Compressed ${older.size} earlier turns (no critical errors recorded)."
        } else {
            "Compressed ${older.size} earlier turns. Key points:\n- " + highlights.joinToString("\n- ")
        }
        return ContextCompressionSummary(messages.size, keepLast, older.size, summary)
    }

    /** Feature 18: Cross-project knowledge graph edges extracted from symbols & imports. */
    fun buildKnowledgeGraph(files: Map<String, String>): List<KnowledgeEdge> {
        val edges = mutableListOf<KnowledgeEdge>()
        files.forEach { (path, content) ->
            val syms = AstSymbolIndexer.parseSymbols(content, path)
            val fileNode = path.substringAfterLast('/')
            syms.forEach { sym ->
                when (sym.kind) {
                    SymbolKind.IMPORT -> edges.add(KnowledgeEdge(fileNode, "IMPORTS", sym.name.substringAfterLast('.'), path))
                    SymbolKind.CLASS, SymbolKind.INTERFACE, SymbolKind.OBJECT -> edges.add(KnowledgeEdge(fileNode, "DEFINES", sym.name, path))
                    SymbolKind.FUNCTION -> sym.calls.take(5).forEach { call ->
                        edges.add(KnowledgeEdge(sym.name, "CALLS", call, path))
                    }
                    else -> Unit
                }
            }
        }
        return edges
    }

    /** Feature 20: Smart budget-aware prompt context assembler. */
    fun assembleSmartPrompt(userGoal: String, maxChars: Int = 4_000, chunks: List<CodeChunk> = getAllChunks()): String {
        val results = hybridSearch(userGoal, chunks, topK = 8)
        val sb = StringBuilder()
        sb.append("GOAL:\n").append(userGoal).append("\n\nRELEVANT CONTEXT:\n")
        for (r in results) {
            val block = "--- ${r.chunk.path}:${r.chunk.startLine}-${r.chunk.endLine} (${r.chunk.label}, score=${"%.2f".format(r.hybridScore)}) ---\n${r.chunk.text}\n\n"
            if (sb.length + block.length > maxChars) break
            sb.append(block)
        }
        return sb.toString().trim()
    }

    private fun buildChunk(path: String, id: Int, label: String, startLine: Int, endLine: Int, body: String): CodeChunk {
        val hash = sha256(body)
        val vec = vectorCache.getOrPut(hash) { computeTfIdf(body) }
        return CodeChunk(path, id, label, startLine, endLine, body, hash, vec)
    }

    private fun recomputeIdf() {
        val docs = getAllChunks()
        if (docs.isEmpty()) { idfWeights = emptyMap(); return }
        val df = mutableMapOf<String, Int>()
        docs.forEach { chunk ->
            tokenize(chunk.text).toSet().forEach { term ->
                df[term] = (df[term] ?: 0) + 1
            }
        }
        val n = docs.size.toDouble()
        idfWeights = df.mapValues { (_, count) -> ln((n + 1.0) / (count + 1.0)) + 1.0 }
        // Refresh cached vectors with updated IDF
        docs.forEach { chunk ->
            vectorCache[chunk.contentHash] = computeTfIdf(chunk.text)
        }
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .take(12).joinToString("") { "%02x".format(it) }
}
