package com.example

import com.example.core.model.DiffHunk
import com.example.core.model.DiffLine
import com.example.core.model.DiffLineKind
import com.example.core.model.HunkDecision
import com.example.core.tools.DiffEngine
import com.example.core.tools.PatchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PatchEngineTest {

    @Test
    fun cleanApply_succeeds() {
        val orig = "line1\nline2\nline3\n"
        val patch = """
            @@ -1,3 +1,3 @@
             line1
            -line2
            +lineTWO
             line3
        """.trimIndent()
        val res = PatchEngine.applyUnifiedDiff(orig, patch)
        assertTrue(res.success)
        assertEquals(1, res.appliedHunks)
        assertEquals("line1\nlineTWO\nline3\n", res.patchedContent)
    }

    @Test
    fun fuzzyOffsetApply_succeedsWhenLineShifted() {
        val orig = "header1\nheader2\nline1\nline2\nline3\n"
        val patch = """
            @@ -1,3 +1,3 @@
             line1
            -line2
            +updated2
             line3
        """.trimIndent()
        val res = PatchEngine.applyUnifiedDiff(orig, patch)
        assertTrue(res.success)
        assertEquals("header1\nheader2\nline1\nupdated2\nline3\n", res.patchedContent)
    }

    @Test
    fun rejectsUnmatchedHunk() {
        val orig = "alpha\nbeta\ngamma\n"
        val patch = """
            @@ -1,3 +1,3 @@
             nonexistent
            -beta
            +BETA
             gamma
        """.trimIndent()
        val res = PatchEngine.applyUnifiedDiff(orig, patch)
        assertFalse(res.success)
        assertEquals(0, res.appliedHunks)
        assertEquals(1, res.rejectedHunks.size)
        assertEquals(orig, res.patchedContent)
    }

    @Test
    fun preservesCrlfLineEndings() {
        val orig = "a\r\nb\r\nc\r\n"
        val patch = """
            @@ -1,3 +1,3 @@
             a
            -b
            +B
             c
        """.trimIndent()
        val res = PatchEngine.applyUnifiedDiff(orig, patch)
        assertTrue(res.success)
        assertEquals("a\r\nB\r\nc\r\n", res.patchedContent)
    }

    @Test
    fun handlesEmptyFileInsertAndHunkSelection() {
        val patch = """
            @@ -0,0 +1,2 @@
            +first
            +second
        """.trimIndent()
        val res = PatchEngine.applyUnifiedDiff("", patch)
        assertTrue(res.success)
        assertEquals("first\nsecond\n", res.patchedContent)

        val orig = "1\n2\n3\n4\n5\n6\n7\n8\n9\n10\n"
        val proposed = "1\nTWO\n3\n4\n5\n6\n7\n8\n9\nTEN\n"
        val (_, hunks) = DiffEngine.generateUnifiedDiff("nums.txt", orig, proposed, contextLines = 1)
        assertEquals(2, hunks.size)
        val partial = DiffEngine.applyHunkDecisions(
            orig,
            listOf(hunks[0].copy(decision = HunkDecision.ACCEPTED), hunks[1].copy(decision = HunkDecision.REJECTED))
        )
        assertTrue(partial.contains("TWO"))
        assertTrue(partial.contains("10"))
        assertFalse(partial.contains("TEN"))
    }

    @Test
    fun pairHunkForSplitView_alignsContextAndAsymmetricEdits() {
        val hunk = DiffHunk(
            index = 0,
            header = "@@ -1,4 +1,5 @@",
            oldStart = 1,
            oldCount = 4,
            newStart = 1,
            newCount = 5,
            lines = listOf(
                DiffLine(DiffLineKind.CONTEXT, "val a = 1", oldLineNumber = 1, newLineNumber = 1),
                DiffLine(DiffLineKind.REMOVE, "val b = 2", oldLineNumber = 2, newLineNumber = null),
                DiffLine(DiffLineKind.ADD, "val b = 20", oldLineNumber = null, newLineNumber = 2),
                DiffLine(DiffLineKind.ADD, "val extra = 99", oldLineNumber = null, newLineNumber = 3),
                DiffLine(DiffLineKind.CONTEXT, "val c = 3", oldLineNumber = 3, newLineNumber = 4)
            )
        )

        val rows = DiffEngine.pairHunkForSplitView(hunk)
        assertEquals(4, rows.size)

        // Row 0: context on both sides
        assertEquals(1, rows[0].left?.lineNumber)
        assertEquals("val a = 1", rows[0].left?.text)
        assertEquals(1, rows[0].right?.lineNumber)
        assertEquals(DiffLineKind.CONTEXT, rows[0].right?.kind)

        // Row 1: paired replacement
        assertEquals(2, rows[1].left?.lineNumber)
        assertEquals(DiffLineKind.REMOVE, rows[1].left?.kind)
        assertEquals(2, rows[1].right?.lineNumber)
        assertEquals(DiffLineKind.ADD, rows[1].right?.kind)

        // Row 2: extra added line has null left filler
        assertNull(rows[2].left)
        assertEquals(3, rows[2].right?.lineNumber)
        assertEquals("val extra = 99", rows[2].right?.text)

        // Row 3: trailing context preserves distinct old/new line numbers
        assertEquals(3, rows[3].left?.lineNumber)
        assertEquals(4, rows[3].right?.lineNumber)
    }

    @Test
    fun pairHunkForSplitView_handlesMoreDeletesThanAddsAndPureBlocks() {
        val orig = "keep\ndel1\ndel2\ndel3\ntail\n"
        val proposed = "keep\nrepl1\ntail\n"
        val (_, hunks) = DiffEngine.generateUnifiedDiff("Sample.kt", orig, proposed, contextLines = 1)
        assertEquals(1, hunks.size)

        val rows = DiffEngine.pairHunkForSplitView(hunks.first())
        // keep + 3 rows for edit block (del1/repl1, del2/null, del3/null) + tail = 5
        assertEquals(5, rows.size)
        assertEquals("del1", rows[1].left?.text)
        assertEquals("repl1", rows[1].right?.text)
        assertEquals("del2", rows[2].left?.text)
        assertNull(rows[2].right)
        assertEquals("del3", rows[3].left?.text)
        assertNull(rows[3].right)
    }
}
