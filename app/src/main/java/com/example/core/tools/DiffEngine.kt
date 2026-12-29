package com.example.core.tools

import com.example.core.model.DiffHunk
import com.example.core.model.DiffLine
import com.example.core.model.DiffLineKind
import com.example.core.model.HunkDecision

data class SplitDiffCell(
    val lineNumber: Int?,
    val text: String,
    val kind: DiffLineKind
)

data class SplitDiffRow(
    val left: SplitDiffCell?,
    val right: SplitDiffCell?
)

/**
 * Pure-Kotlin LCS unified diff engine with hunk parsing and per-hunk accept/reject reconstruction.
 */
object DiffEngine {

    /**
     * Pairs contiguous REMOVE and ADD lines inside a [DiffHunk] row-by-row so old (left) and new
     * (right) code versions align horizontally in a side-by-side split diff view.
     */
    fun pairHunkForSplitView(hunk: DiffHunk): List<SplitDiffRow> {
        val rows = mutableListOf<SplitDiffRow>()
        val pendingRemoves = mutableListOf<DiffLine>()
        val pendingAdds = mutableListOf<DiffLine>()

        fun flushPending() {
            val count = maxOf(pendingRemoves.size, pendingAdds.size)
            for (i in 0 until count) {
                val rem = pendingRemoves.getOrNull(i)
                val add = pendingAdds.getOrNull(i)
                rows.add(
                    SplitDiffRow(
                        left = rem?.let { SplitDiffCell(it.oldLineNumber, it.text, DiffLineKind.REMOVE) },
                        right = add?.let { SplitDiffCell(it.newLineNumber, it.text, DiffLineKind.ADD) }
                    )
                )
            }
            pendingRemoves.clear()
            pendingAdds.clear()
        }

        for (line in hunk.lines) {
            when (line.kind) {
                DiffLineKind.CONTEXT -> {
                    flushPending()
                    rows.add(
                        SplitDiffRow(
                            left = SplitDiffCell(line.oldLineNumber, line.text, DiffLineKind.CONTEXT),
                            right = SplitDiffCell(line.newLineNumber, line.text, DiffLineKind.CONTEXT)
                        )
                    )
                }
                DiffLineKind.HEADER -> {
                    flushPending()
                    rows.add(
                        SplitDiffRow(
                            left = SplitDiffCell(null, line.text, DiffLineKind.HEADER),
                            right = SplitDiffCell(null, line.text, DiffLineKind.HEADER)
                        )
                    )
                }
                DiffLineKind.REMOVE -> {
                    if (pendingAdds.isNotEmpty()) {
                        flushPending()
                    }
                    pendingRemoves.add(line)
                }
                DiffLineKind.ADD -> {
                    pendingAdds.add(line)
                }
            }
        }
        flushPending()
        return rows
    }

    private sealed class EditOp {
        data class Equal(val line: String, val oldIdx: Int, val newIdx: Int) : EditOp()
        data class Delete(val line: String, val oldIdx: Int) : EditOp()
        data class Insert(val line: String, val newIdx: Int) : EditOp()
    }

    fun generateUnifiedDiff(
        path: String,
        original: String,
        proposed: String,
        contextLines: Int = 3
    ): Pair<String, List<DiffHunk>> {
        val oldLines = splitLines(original)
        val newLines = splitLines(proposed)
        val ops = computeOps(oldLines, newLines)

        val changeIndices = ops.mapIndexedNotNull { idx, op -> if (op !is EditOp.Equal) idx else null }
        if (changeIndices.isEmpty()) {
            return "" to emptyList()
        }

        // Group change ranges separated by <= 2 * contextLines
        val groups = mutableListOf<IntRange>()
        var start = (changeIndices.first() - contextLines).coerceAtLeast(0)
        var end = (changeIndices.first() + contextLines).coerceAtMost(ops.lastIndex)
        for (idx in changeIndices.drop(1)) {
            val candStart = (idx - contextLines).coerceAtLeast(0)
            if (candStart <= end + 1) {
                end = (idx + contextLines).coerceAtMost(ops.lastIndex)
            } else {
                groups.add(start..end)
                start = candStart
                end = (idx + contextLines).coerceAtMost(ops.lastIndex)
            }
        }
        groups.add(start..end)

        val hunks = mutableListOf<DiffHunk>()
        val diffText = buildString {
            appendLine("--- a/$path")
            appendLine("+++ b/$path")
            groups.forEachIndexed { hIdx, range ->
                val slice = ops.subList(range.first, range.last + 1)
                val firstOld = slice.firstNotNullOfOrNull {
                    when (it) {
                        is EditOp.Equal -> it.oldIdx + 1
                        is EditOp.Delete -> it.oldIdx + 1
                        is EditOp.Insert -> null
                    }
                } ?: 0
                val firstNew = slice.firstNotNullOfOrNull {
                    when (it) {
                        is EditOp.Equal -> it.newIdx + 1
                        is EditOp.Insert -> it.newIdx + 1
                        is EditOp.Delete -> null
                    }
                } ?: 0
                val oldCount = slice.count { it is EditOp.Equal || it is EditOp.Delete }
                val newCount = slice.count { it is EditOp.Equal || it is EditOp.Insert }
                val header = "@@ -$firstOld,$oldCount +$firstNew,$newCount @@"
                appendLine(header)

                val lines = slice.map { op ->
                    when (op) {
                        is EditOp.Equal -> {
                            appendLine(" ${op.line}")
                            DiffLine(DiffLineKind.CONTEXT, op.line, op.oldIdx + 1, op.newIdx + 1)
                        }
                        is EditOp.Delete -> {
                            appendLine("-${op.line}")
                            DiffLine(DiffLineKind.REMOVE, op.line, op.oldIdx + 1, null)
                        }
                        is EditOp.Insert -> {
                            appendLine("+${op.line}")
                            DiffLine(DiffLineKind.ADD, op.line, null, op.newIdx + 1)
                        }
                    }
                }
                hunks.add(DiffHunk(hIdx, header, firstOld, oldCount, firstNew, newCount, lines))
            }
        }
        return diffText.trimEnd() to hunks
    }

    /**
     * Reconstructs the final file text applying only accepted hunks (treating PENDING as accepted
     * unless rejected, or strictly accepted when onlyAccepted = true).
     */
    fun applyHunkDecisions(
        original: String,
        hunks: List<DiffHunk>,
        includePending: Boolean = false
    ): String {
        val eol = if (original.contains("\r\n")) "\r\n" else "\n"
        val hadTrailingNewline = original.endsWith("\n") || original.endsWith("\r\n")
        val oldLines = splitLines(original).toMutableList()
        val sorted = hunks.sortedByDescending { it.oldStart }
        for (hunk in sorted) {
            val apply = hunk.decision == HunkDecision.ACCEPTED || (includePending && hunk.decision == HunkDecision.PENDING)
            if (!apply) continue
            val startIdx = (hunk.oldStart - 1).coerceIn(0, oldLines.size)
            val removeCount = hunk.oldCount.coerceAtMost(oldLines.size - startIdx)
            val replacement = hunk.lines
                .filter { it.kind == DiffLineKind.CONTEXT || it.kind == DiffLineKind.ADD }
                .map { it.text }
            repeat(removeCount) { oldLines.removeAt(startIdx) }
            oldLines.addAll(startIdx, replacement)
        }
        val joined = oldLines.joinToString(eol)
        return if (hadTrailingNewline && joined.isNotEmpty()) joined + eol else joined
    }

    private fun splitLines(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val normalized = text.replace("\r\n", "\n").replace("\r", "\n")
        val trimmed = if (normalized.endsWith("\n")) normalized.dropLast(1) else normalized
        return if (trimmed.isEmpty()) emptyList() else trimmed.split("\n")
    }

    private fun computeOps(a: List<String>, b: List<String>): List<EditOp> {
        // Trim common prefix/suffix for fast diffs on large files
        var prefix = 0
        while (prefix < a.size && prefix < b.size && a[prefix] == b[prefix]) prefix++
        var suffix = 0
        while (suffix < a.size - prefix && suffix < b.size - prefix && a[a.size - 1 - suffix] == b[b.size - 1 - suffix]) {
            suffix++
        }

        val midA = a.subList(prefix, a.size - suffix)
        val midB = b.subList(prefix, b.size - suffix)

        val result = mutableListOf<EditOp>()
        for (i in 0 until prefix) {
            result.add(EditOp.Equal(a[i], i, i))
        }

        // For very large diffs, emit a clean delete-all + insert-all block to keep memory bounded
        if (midA.size.toLong() * midB.size.toLong() > 250_000L) {
            midA.forEachIndexed { idx, line -> result.add(EditOp.Delete(line, prefix + idx)) }
            midB.forEachIndexed { idx, line -> result.add(EditOp.Insert(line, prefix + idx)) }
        } else {
            val n = midA.size
            val m = midB.size
            val dp = Array(n + 1) { IntArray(m + 1) }
            for (i in n - 1 downTo 0) {
                for (j in m - 1 downTo 0) {
                    dp[i][j] = if (midA[i] == midB[j]) dp[i + 1][j + 1] + 1
                    else maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
            var i = 0
            var j = 0
            while (i < n || j < m) {
                when {
                    i < n && j < m && midA[i] == midB[j] -> {
                        result.add(EditOp.Equal(midA[i], prefix + i, prefix + j))
                        i++; j++
                    }
                    i < n && (j == m || dp[i + 1][j] >= dp[i][j + 1]) -> {
                        result.add(EditOp.Delete(midA[i], prefix + i))
                        i++
                    }
                    else -> {
                        result.add(EditOp.Insert(midB[j], prefix + j))
                        j++
                    }
                }
            }
        }

        val aTailStart = a.size - suffix
        val bTailStart = b.size - suffix
        for (k in 0 until suffix) {
            result.add(EditOp.Equal(a[aTailStart + k], aTailStart + k, bTailStart + k))
        }
        return result
    }
}
