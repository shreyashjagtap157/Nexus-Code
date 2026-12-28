package com.example

import com.example.core.tools.ExprInterpreter
import com.example.core.tools.ReplLanguage
import com.example.core.tools.SnippetSandboxEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnippetSandboxEngineTest {

    @Test
    fun exprInterpreter_evaluatesArithmeticScopeAndStdout() {
        val repl = ExprInterpreter()
        val first = repl.evaluate("val scores = [80, 90, 100]\nprintln(\"n=\", len(scores))\navg(scores)")
        assertNull(first.error)
        assertEquals("90", first.formattedValue)
        assertEquals(listOf("n= 3"), first.stdout)

        // Variable persists in scope across evaluations
        val second = repl.evaluate("max(scores) - min(scores)")
        assertNull(second.error)
        assertEquals("20", second.formattedValue)
        assertTrue("scores" in repl.snapshotScope())

        repl.resetScope()
        assertTrue(repl.snapshotScope().isEmpty())
    }

    @Test
    fun exprInterpreter_evaluatesStringsConditionalsAndRejectsBadMath() {
        val repl = ExprInterpreter()
        val cond = repl.evaluate("""if ("anvil".contains("nv")) "anvil code".uppercase().replace(" ", "_") else "no"""")
        assertNull(cond.error)
        assertEquals("\"ANVIL_CODE\"", cond.formattedValue)

        val divZero = repl.evaluate("10 / 0")
        assertNotNull(divZero.error)
        assertTrue(divZero.error.orEmpty().contains("Division by zero"))
    }

    @Test
    fun exprInterpreter_enforcesStepLimit() {
        val tight = ExprInterpreter(maxSteps = 5)
        val res = tight.evaluate("1 + 2 + 3 + 4 + 5 + 6 + 7")
        assertNotNull(res.error)
        assertTrue(res.error.orEmpty().contains("step limit"))
    }

    @Test
    fun snippetEngine_jsonQueryAndStats() {
        val repl = ExprInterpreter()
        val sample = """{"items":[{"name":"alpha","v":1},{"name":"beta","v":2}]}"""
        val queryRes = SnippetSandboxEngine.evaluateBuiltIn(
            language = ReplLanguage.JSON,
            input = "$.items[*].name",
            exprInterpreter = repl,
            openFileContent = sample
        )
        assertNull(queryRes.error)
        assertTrue(queryRes.output.contains("alpha"))
        assertTrue(queryRes.output.contains("beta"))

        val statsRes = SnippetSandboxEngine.evaluateBuiltIn(
            language = ReplLanguage.JSON,
            input = "stats",
            exprInterpreter = repl,
            openFileContent = sample
        )
        assertNull(statsRes.error)
        assertTrue(statsRes.output.contains("Objects: 3"))

        val badJson = SnippetSandboxEngine.evaluateBuiltIn(
            language = ReplLanguage.JSON,
            input = "{bad json",
            exprInterpreter = repl
        )
        assertNotNull(badJson.error)
    }

    @Test
    fun snippetEngine_regexLabWithGroupsAndReplace() {
        val repl = ExprInterpreter()
        val res = SnippetSandboxEngine.evaluateBuiltIn(
            language = ReplLanguage.REGEX,
            input = "pattern: (\\w+)@(\\w+\\.org)\nflags: i\nreplace: [redacted]\ntext: Reach ops@anvil.org or qa@anvil.org",
            exprInterpreter = repl
        )
        assertNull(res.error)
        assertTrue(res.output.contains("Matches: 2"))
        assertTrue(res.output.contains("\$1=\"ops\""))
        assertTrue(res.output.contains("Reach [redacted] or [redacted]"))
    }

    @Test
    fun snippetEngine_markdownPreviewAndLanguageDetection() {
        val repl = ExprInterpreter()
        val res = SnippetSandboxEngine.evaluateBuiltIn(
            language = ReplLanguage.MARKDOWN,
            input = "# Title\nHello **world**\n```kotlin\nval x = 1\n```",
            exprInterpreter = repl
        )
        assertNull(res.error)
        assertNotNull(res.markdownPreview)
        assertTrue(res.output.contains("1 heading(s)"))
        assertTrue(res.output.contains("1 code block(s)"))

        assertEquals(ReplLanguage.JSON, ReplLanguage.fromFilePath("config/app.json"))
        assertEquals(ReplLanguage.PYTHON, ReplLanguage.fromFilePath("scripts/run.py"))
        assertEquals(ReplLanguage.JAVASCRIPT, ReplLanguage.fromFilePath("web/index.mjs"))
        assertEquals(ReplLanguage.SHELL, ReplLanguage.fromFilePath("build.sh"))
        assertEquals(ReplLanguage.MARKDOWN, ReplLanguage.fromFilePath("README.md"))
        assertEquals(ReplLanguage.EXPR, ReplLanguage.fromFilePath("Main.kt"))
    }
}
