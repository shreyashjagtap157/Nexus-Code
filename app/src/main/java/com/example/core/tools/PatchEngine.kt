package com.example.core.tools

/**
 * Unified diff patch applier with exact and fuzzy context matching,
 * CRLF/LF preservation, empty-file handling, and clear rejected-hunk reporting.
 */
object PatchEngine {

    data class PatchResult(
        val success: Boolean,
        val patchedContent: String,
        val appliedHunks: Int,
        val rejectedHunks: List<String>
    )

    private data class RawHunk(
        val header: String,
        val oldStart: Int,
        val lines: List<String>
    )

    fun applyUnifiedDiff(original: String, unifiedDiff: String, maxFuzzOffset: Int = 50): PatchResult {
        val eol = if (original.contains("\r\n")) "\r\n" else "\n"
        val hadTrailingNewline = original.isEmpty() || original.endsWith("\n") || original.endsWith("\r\n")
        val normalizedOrig = original.replace("\r\n", "\n").replace("\r", "\n")
        val working = if (normalizedOrig.isEmpty()) {
            mutableListOf()
        } else {
            val trimmed = if (normalizedOrig.endsWith("\n")) normalizedOrig.dropLast(1) else normalizedOrig
            trimmed.split("\n").toMutableList()
        }

        val hunks = parseHunks(unifiedDiff)
        if (hunks.isEmpty()) {
            return PatchResult(false, original, 0, listOf("No valid @@ hunk headers found in patch."))
        }

        var applied = 0
        val rejected = mutableListOf<String>()
        var lineOffset = 0

        for (hunk in hunks) {
            val expectedOld = hunk.lines
                .filter { it.startsWith(" ") || it.startsWith("-") }
                .map { it.substring(1) }
            val replacement = hunk.lines
                .filter { it.startsWith(" ") || it.startsWith("+") }
                .map { it.substring(1) }

            val preferredIdx = (hunk.oldStart - 1 + lineOffset).coerceIn(0, working.size)
            val matchIdx = findMatch(working, expectedOld, preferredIdx, maxFuzzOffset)
            if (matchIdx == null) {
                rejected.add("Rejected hunk '${hunk.header}': context did not match.")
                continue
            }

            repeat(expectedOld.size) { working.removeAt(matchIdx) }
            working.addAll(matchIdx, replacement)
            lineOffset += (replacement.size - expectedOld.size)
            applied++
        }

        val joined = working.joinToString(eol)
        val finalText = when {
            working.isEmpty() -> ""
            hadTrailingNewline -> joined + eol
            else -> joined
        }
        return PatchResult(
            success = rejected.isEmpty() && applied > 0,
            patchedContent = if (applied > 0) finalText else original,
            appliedHunks = applied,
            rejectedHunks = rejected
        )
    }

    private fun parseHunks(diff: String): List<RawHunk> {
        val headerRegex = Regex("^@@ -(\\d+)(?:,\\d+)? \\+(\\d+)(?:,\\d+)? @@.*$")
        val lines = diff.replace("\r\n", "\n").split("\n")
        val hunks = mutableListOf<RawHunk>()
        var currentHeader: String? = null
        var currentOldStart = 1
        val body = mutableListOf<String>()

        fun flush() {
            currentHeader?.let { h ->
                hunks.add(RawHunk(h, currentOldStart, body.toList()))
                body.clear()
            }
            currentHeader = null
        }

        for (line in lines) {
            val m = headerRegex.matchEntire(line)
            if (m != null) {
                flush()
                currentHeader = line
                currentOldStart = m.groupValues[1].toIntOrNull() ?: 1
            } else if (currentHeader != null) {
                when {
                    line.startsWith(" ") || line.startsWith("+") || line.startsWith("-") -> body.add(line)
                    line.startsWith("\\ No newline") -> Unit
                    line.isEmpty() -> { /* tolerate blank trailing separator */ }
                }
            }
        }
        flush()
        return hunks
    }

    private fun findMatch(
        haystack: List<String>,
        needle: List<String>,
        preferredIdx: Int,
        maxFuzz: Int
    ): Int? {
        if (needle.isEmpty()) return preferredIdx.coerceIn(0, haystack.size)

        fun matchesAt(idx: Int, trimMode: Boolean): Boolean {
            if (idx < 0 || idx + needle.size > haystack.size) return false
            for (k in needle.indices) {
                val a = if (trimMode) haystack[idx + k].trimEnd() else haystack[idx + k]
                val b = if (trimMode) needle[k].trimEnd() else needle[k]
                if (a != b) return false
            }
            return true
        }

        // 1. Exact at preferred position
        if (matchesAt(preferredIdx, trimMode = false)) return preferredIdx

        // 2. Fuzzy exact within offset window
        for (d in 1..maxFuzz) {
            if (matchesAt(preferredIdx - d, trimMode = false)) return preferredIdx - d
            if (matchesAt(preferredIdx + d, trimMode = false)) return preferredIdx + d
        }

        // 3. Fuzzy whitespace-trimmed within offset window
        if (matchesAt(preferredIdx, trimMode = true)) return preferredIdx
        for (d in 1..maxFuzz) {
            if (matchesAt(preferredIdx - d, trimMode = true)) return preferredIdx - d
            if (matchesAt(preferredIdx + d, trimMode = true)) return preferredIdx + d
        }

        return null
    }
}
