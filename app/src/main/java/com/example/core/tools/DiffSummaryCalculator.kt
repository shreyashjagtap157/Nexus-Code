package com.example.core.tools

import com.example.core.model.DiffLineKind
import com.example.core.model.HunkDecision
import com.example.core.model.ProposedChange

data class FileDiffStats(
    val id: String,
    val path: String,
    val added: Int,
    val removed: Int,
    val hunksTotal: Int = 0,
    val hunksDecided: Int = 0,
    val hasWarning: Boolean = false,
    val badge: String = ""
)

data class TotalDiffSummary(
    val files: List<FileDiffStats>,
    val totalAdded: Int,
    val totalRemoved: Int,
    val totalHunks: Int,
    val decidedHunks: Int,
    val warningCount: Int
) {
    val fileCount: Int get() = files.size
}

object DiffSummaryCalculator {

    fun fromProposedChanges(changes: List<ProposedChange>): TotalDiffSummary {
        val stats = changes.map { ch ->
            val lines = ch.hunks.flatMap { it.lines }
            val added = if (lines.isNotEmpty()) {
                lines.count { it.kind == DiffLineKind.ADD }
            } else {
                ch.unifiedDiff.lines().count { it.startsWith("+") && !it.startsWith("+++") }
            }
            val removed = if (lines.isNotEmpty()) {
                lines.count { it.kind == DiffLineKind.REMOVE }
            } else {
                ch.unifiedDiff.lines().count { it.startsWith("-") && !it.startsWith("---") }
            }
            val decided = ch.hunks.count { it.decision != HunkDecision.PENDING }
            FileDiffStats(
                id = ch.id,
                path = ch.relativePath,
                added = added,
                removed = removed,
                hunksTotal = ch.hunks.size,
                hunksDecided = decided,
                hasWarning = ch.validationWarning != null || ch.staleDiskWarning,
                badge = ch.changeType.name.substringBefore('_')
            )
        }
        return TotalDiffSummary(
            files = stats,
            totalAdded = stats.sumOf { it.added },
            totalRemoved = stats.sumOf { it.removed },
            totalHunks = stats.sumOf { it.hunksTotal },
            decidedHunks = stats.sumOf { it.hunksDecided },
            warningCount = stats.count { it.hasWarning }
        )
    }

    fun fromUnifiedGitDiff(diffText: String): TotalDiffSummary {
        if (diffText.isBlank()) {
            return TotalDiffSummary(emptyList(), 0, 0, 0, 0, 0)
        }
        val sections = mutableListOf<Pair<String, MutableList<String>>>()
        var currentPath = "diff"
        var currentLines: MutableList<String>? = null

        diffText.lines().forEach { line ->
            when {
                line.startsWith("diff --git ") -> {
                    val parts = line.split(" ")
                    currentPath = parts.lastOrNull()?.removePrefix("b/") ?: "file"
                    val buf = mutableListOf(line)
                    sections.add(currentPath to buf)
                    currentLines = buf
                }
                line.startsWith("+++ ") && currentLines == null -> {
                    currentPath = line.removePrefix("+++ ").removePrefix("b/").trim()
                    val buf = mutableListOf(line)
                    sections.add(currentPath to buf)
                    currentLines = buf
                }
                else -> {
                    if (currentLines == null) {
                        val buf = mutableListOf<String>()
                        sections.add(currentPath to buf)
                        currentLines = buf
                    }
                    currentLines!!.add(line)
                }
            }
        }

        val stats = sections.mapIndexed { idx, (path, lines) ->
            val added = lines.count { it.startsWith("+") && !it.startsWith("+++") }
            val removed = lines.count { it.startsWith("-") && !it.startsWith("---") }
            val hunks = lines.count { it.startsWith("@@") }
            FileDiffStats(
                id = "$idx:$path",
                path = path,
                added = added,
                removed = removed,
                hunksTotal = hunks,
                hunksDecided = 0,
                hasWarning = false,
                badge = if (removed == 0 && added > 0) "NEW" else if (added == 0 && removed > 0) "DEL" else "MOD"
            )
        }.filter { it.added > 0 || it.removed > 0 || it.hunksTotal > 0 }

        return TotalDiffSummary(
            files = stats,
            totalAdded = stats.sumOf { it.added },
            totalRemoved = stats.sumOf { it.removed },
            totalHunks = stats.sumOf { it.hunksTotal },
            decidedHunks = 0,
            warningCount = 0
        )
    }

    /** Extracts just the diff section belonging to a given file path from a multi-file git diff. */
    fun sliceGitDiffForPath(diffText: String, targetPath: String): String {
        if (diffText.isBlank()) return ""
        val blocks = mutableListOf<Pair<String, StringBuilder>>()
        var cur: StringBuilder? = null
        diffText.lines().forEach { line ->
            if (line.startsWith("diff --git ")) {
                val p = line.split(" ").lastOrNull()?.removePrefix("b/") ?: ""
                val sb = StringBuilder().appendLine(line)
                blocks.add(p to sb)
                cur = sb
            } else {
                cur?.appendLine(line)
            }
        }
        return blocks.firstOrNull { it.first == targetPath }?.second?.toString()?.trimEnd() ?: diffText
    }
}
