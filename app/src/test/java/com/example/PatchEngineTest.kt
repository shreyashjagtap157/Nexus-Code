package com.example

import com.example.core.model.HunkDecision
import com.example.core.tools.DiffEngine
import com.example.core.tools.PatchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
