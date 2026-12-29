package com.example.core.tools

import com.example.core.model.ChangeType
import com.example.core.model.DiffHunk
import com.example.core.model.ProposedChange
import com.example.core.storage.ChangeJournalService
import com.example.core.storage.PathGuard
import java.io.File
import java.util.UUID

data class WorkspaceReplaceFileResult(
    val relativePath: String,
    val replacementsCount: Int
)

data class WorkspaceReplaceFilePreview(
    val relativePath: String,
    val replacementsCount: Int,
    val diffText: String,
    val hunks: List<DiffHunk>
)

data class WorkspaceReplacePreviewReport(
    val filesMatched: Int,
    val totalReplacements: Int,
    val skippedProtectedOrBinary: Int,
    val regexValid: Boolean = true,
    val regexError: String? = null,
    val filePreviews: List<WorkspaceReplaceFilePreview> = emptyList()
)

data class WorkspaceReplaceSummary(
    val filesModified: Int,
    val totalReplacements: Int,
    val skippedProtectedOrBinary: Int,
    val fileResults: List<WorkspaceReplaceFileResult>,
    val sessionId: String
)

/**
 * Safe workspace-wide Find & Replace across text files inside PathGuard bounds.
 * Respects ignore patterns, protected paths, binary guards, CRLF preservation,
 * supports regex & whole-word matching, generates multi-file unified diff previews,
 * and records every edit into ChangeJournalService for atomic undo.
 */
object WorkspaceSearchReplaceEngine {

    private fun buildRegex(
        query: String,
        isRegex: Boolean,
        caseSensitive: Boolean,
        wholeWord: Boolean = false
    ): Regex {
        val opts = buildSet {
            if (!caseSensitive) add(RegexOption.IGNORE_CASE)
            if (isRegex) add(RegexOption.MULTILINE)
        }
        val core = if (isRegex) query else Regex.escape(query)
        val wrapped = if (wholeWord) "\\b(?:$core)\\b" else core
        return Regex(wrapped, opts)
    }

    private fun matchesPathFilter(relativePath: String, filterRaw: String): Boolean {
        val trimmed = filterRaw.trim()
        if (trimmed.isEmpty()) return true
        val patterns = trimmed.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (patterns.isEmpty()) return true
        val normalized = relativePath.replace('\\', '/')
        return patterns.any { pat ->
            if (!pat.contains('*') && !pat.contains('?')) {
                normalized.contains(pat, ignoreCase = true)
            } else {
                val regexStr = buildString {
                    append("^")
                    var i = 0
                    while (i < pat.length) {
                        when (pat[i]) {
                            '*' -> {
                                if (i + 1 < pat.length && pat[i + 1] == '*') {
                                    append(".*")
                                    i += 2
                                    if (i < pat.length && pat[i] == '/') i++
                                } else {
                                    append("[^/]*")
                                    i++
                                }
                            }
                            '?' -> {
                                append("[^/]")
                                i++
                            }
                            else -> {
                                append(Regex.escape(pat[i].toString()))
                                i++
                            }
                        }
                    }
                    append("$")
                }
                val fileNameOnly = normalized.substringAfterLast('/')
                val rx = runCatching { Regex(regexStr, RegexOption.IGNORE_CASE) }.getOrNull() ?: return@any false
                rx.matches(normalized) || (!pat.contains('/') && rx.matches(fileNameOnly))
            }
        }
    }

    private fun applyReplacementText(
        originalText: String,
        matcher: Regex,
        replacement: String,
        isRegex: Boolean
    ): String {
        return if (isRegex) {
            matcher.replace(originalText, replacement)
        } else {
            // Literal replacement treats $ as literal characters rather than group refs
            matcher.replace(originalText, java.util.regex.Matcher.quoteReplacement(replacement))
        }
    }

    fun previewReplaceCounts(
        guard: PathGuard,
        query: String,
        isRegex: Boolean,
        caseSensitive: Boolean,
        wholeWord: Boolean = false,
        pathFilterGlob: String = "",
        maxFiles: Int = 250
    ): Result<List<WorkspaceReplaceFileResult>> = runCatching {
        require(query.isNotEmpty()) { "Search query cannot be empty." }
        val matcher = buildRegex(query, isRegex, caseSensitive, wholeWord)
        val out = mutableListOf<WorkspaceReplaceFileResult>()
        walkEditableFiles(guard) { file, rel ->
            if (out.size >= maxFiles) return@walkEditableFiles
            if (!matchesPathFilter(rel, pathFilterGlob)) return@walkEditableFiles
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@walkEditableFiles
            if (FileEncodingUtils.isBinary(bytes)) return@walkEditableFiles
            val text = FileEncodingUtils.decode(bytes).text
            val count = matcher.findAll(text).count()
            if (count > 0) {
                out.add(WorkspaceReplaceFileResult(rel, count))
            }
        }
        out
    }

    fun previewReplaceDiffs(
        guard: PathGuard,
        query: String,
        replacement: String,
        isRegex: Boolean,
        caseSensitive: Boolean,
        wholeWord: Boolean = false,
        pathFilterGlob: String = "",
        maxFiles: Int = 150
    ): WorkspaceReplacePreviewReport {
        if (query.isEmpty()) {
            return WorkspaceReplacePreviewReport(
                filesMatched = 0,
                totalReplacements = 0,
                skippedProtectedOrBinary = 0,
                regexValid = true,
                filePreviews = emptyList()
            )
        }
        val matcher = try {
            buildRegex(query, isRegex, caseSensitive, wholeWord)
        } catch (e: Exception) {
            return WorkspaceReplacePreviewReport(
                filesMatched = 0,
                totalReplacements = 0,
                skippedProtectedOrBinary = 0,
                regexValid = false,
                regexError = e.message ?: "Invalid regular expression",
                filePreviews = emptyList()
            )
        }

        val previews = mutableListOf<WorkspaceReplaceFilePreview>()
        var totalMatches = 0
        var skipped = 0
        var replacementError: String? = null

        walkEditableFiles(guard, includeProtectedCallback = { skipped++ }) { file, rel ->
            if (previews.size >= maxFiles || replacementError != null) return@walkEditableFiles
            if (!matchesPathFilter(rel, pathFilterGlob)) return@walkEditableFiles
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@walkEditableFiles
            if (FileEncodingUtils.isBinary(bytes)) {
                skipped++
                return@walkEditableFiles
            }
            val originalText = FileEncodingUtils.decode(bytes).text
            val count = matcher.findAll(originalText).count()
            if (count == 0) return@walkEditableFiles

            val updatedText = try {
                applyReplacementText(originalText, matcher, replacement, isRegex)
            } catch (e: Exception) {
                replacementError = "Invalid replacement pattern: ${e.message}"
                return@walkEditableFiles
            }

            val (diffText, hunks) = DiffEngine.generateUnifiedDiff(
                path = rel,
                original = originalText,
                proposed = updatedText,
                contextLines = 2
            )
            previews.add(
                WorkspaceReplaceFilePreview(
                    relativePath = rel,
                    replacementsCount = count,
                    diffText = diffText,
                    hunks = hunks
                )
            )
            totalMatches += count
        }

        if (replacementError != null) {
            return WorkspaceReplacePreviewReport(
                filesMatched = 0,
                totalReplacements = 0,
                skippedProtectedOrBinary = skipped,
                regexValid = false,
                regexError = replacementError,
                filePreviews = emptyList()
            )
        }

        return WorkspaceReplacePreviewReport(
            filesMatched = previews.size,
            totalReplacements = totalMatches,
            skippedProtectedOrBinary = skipped,
            regexValid = true,
            filePreviews = previews
        )
    }

    suspend fun replaceAcrossWorkspace(
        guard: PathGuard,
        query: String,
        replacement: String,
        isRegex: Boolean,
        caseSensitive: Boolean,
        workspaceId: String,
        sessionId: String,
        journalService: ChangeJournalService,
        wholeWord: Boolean = false,
        pathFilterGlob: String = "",
        includedPaths: Set<String>? = null
    ): Result<WorkspaceReplaceSummary> = runCatching {
        require(query.isNotEmpty()) { "Find pattern cannot be empty." }
        val matcher = buildRegex(query, isRegex, caseSensitive, wholeWord)
        val modified = mutableListOf<WorkspaceReplaceFileResult>()
        var totalReplaced = 0
        var skipped = 0

        val pendingEdits = mutableListOf<Triple<ProposedChange, String, Int>>()

        walkEditableFiles(guard, includeProtectedCallback = { skipped++ }) { file, rel ->
            if (includedPaths != null && rel !in includedPaths) return@walkEditableFiles
            if (!matchesPathFilter(rel, pathFilterGlob)) return@walkEditableFiles
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@walkEditableFiles
            if (FileEncodingUtils.isBinary(bytes)) {
                skipped++
                return@walkEditableFiles
            }
            val decoded = FileEncodingUtils.decode(bytes)
            val originalText = decoded.text
            val matches = matcher.findAll(originalText).count()
            if (matches == 0) return@walkEditableFiles

            val updatedNormalized = applyReplacementText(originalText, matcher, replacement, isRegex)
            if (updatedNormalized == originalText) return@walkEditableFiles

            val diskContent = if (decoded.lineEnding == com.example.core.model.LineEnding.CRLF) {
                updatedNormalized.replace("\r\n", "\n").replace("\n", "\r\n")
            } else {
                updatedNormalized
            }

            val change = ProposedChange(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                workspaceId = workspaceId,
                toolCallId = "workspace_replace",
                changeType = ChangeType.MODIFY_FILE,
                relativePath = rel,
                originalContent = originalText,
                proposedContent = diskContent,
                description = "Find & replace '$query' → '$replacement' ($matches in $rel)"
            )
            pendingEdits.add(Triple(change, diskContent, matches))
        }

        pendingEdits.forEach { (change, diskContent, matches) ->
            journalService.applyChange(guard, change, diskContent)
            modified.add(WorkspaceReplaceFileResult(change.relativePath, matches))
            totalReplaced += matches
        }

        WorkspaceReplaceSummary(
            filesModified = modified.size,
            totalReplacements = totalReplaced,
            skippedProtectedOrBinary = skipped,
            fileResults = modified,
            sessionId = sessionId
        )
    }

    private inline fun walkEditableFiles(
        guard: PathGuard,
        crossinline includeProtectedCallback: () -> Unit = {},
        crossinline onFile: (File, String) -> Unit
    ) {
        suspendLoopFreeWalk(guard.workspaceRoot) { child ->
            if (child.name == ".git" || child.name == ".anvil_trash") return@suspendLoopFreeWalk false
            val rel = runCatching { guard.relativeToRoot(child) }.getOrNull() ?: return@suspendLoopFreeWalk false
            if (guard.isIgnored(rel, child.isDirectory)) return@suspendLoopFreeWalk false
            if (child.isDirectory) return@suspendLoopFreeWalk true
            if (!child.isFile || child.length() > 512_000L) return@suspendLoopFreeWalk false
            if (guard.isProtected(rel)) {
                includeProtectedCallback()
                return@suspendLoopFreeWalk false
            }
            onFile(child, rel)
            false
        }
    }

    private inline fun suspendLoopFreeWalk(
        dir: File,
        crossinline visitor: (File) -> Boolean
    ) {
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = current.listFiles()?.sortedBy { it.name.lowercase() } ?: continue
            for (child in children) {
                if (visitor(child) && child.isDirectory) {
                    stack.addLast(child)
                }
            }
        }
    }
}
