package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import com.example.core.agent.AiCodeLintEngine
import com.example.core.agent.LintIssue
import com.example.core.agent.LintSeverity
import com.example.core.tools.CommandRunner
import com.example.ui.components.insertClipboardIntoField
import com.example.ui.components.parseAnsiToAnnotatedString
import com.example.ui.screens.applyLintLineHighlights
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LintTerminalPasteTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun aiLintQuickFixAppliesNearestExactMatchToReportedLine() {
        val code = """
            fun first() {
                val x = null!!
            }
            fun second() {
                val x = null!!
            }
        """.trimIndent()

        val issue = LintIssue(
            line = 5,
            endLine = 5,
            severity = LintSeverity.ERROR,
            message = "Unsafe double-bang operator",
            originalCode = "val x = null!!",
            suggestedFix = "val x: String? = null",
            fixTitle = "Remove !!"
        )

        val updated = AiCodeLintEngine.applyQuickFix(code, issue)
        val lines = updated.lines()
        assertEquals("    val x = null!!", lines[1])
        assertEquals("    val x: String? = null", lines[4])
    }

    @Test
    fun aiLintQuickFixFallsBackToLineRangeWhenExactMatchDiffers() {
        val code = """
            fun greet(name: String) {
                println("Hi " + name)
            }
        """.trimIndent()

        val issue = LintIssue(
            line = 2,
            endLine = 2,
            severity = LintSeverity.WARNING,
            message = "Use string template",
            originalCode = "println(\"Hi \"+name)",
            suggestedFix = "    println(\"Hi \$name\")",
            fixTitle = "Use template"
        )

        val updated = AiCodeLintEngine.applyQuickFix(code, issue)
        assertTrue(updated.contains("println(\"Hi \$name\")"))
        assertFalse(updated.contains("println(\"Hi \" + name)"))
    }

    @Test
    fun commandRunnerNormalizesAndDetectsWorkspaceGradlew() {
        val ws = tempFolder.newFolder("proj")
        assertEquals("gradlew", CommandRunner.normalizeExecutableKey("./gradlew"))
        assertEquals("gradlew", CommandRunner.normalizeExecutableKey("gradlew"))
        assertEquals("git", CommandRunner.normalizeExecutableKey("git"))

        assertFalse(CommandRunner.isExecutableAvailable("./gradlew", ws))
        val gradlew = File(ws, "gradlew")
        gradlew.writeText("#!/bin/sh\necho \"gradle ok \$1\"\n")
        gradlew.setExecutable(true)
        assertTrue(CommandRunner.isExecutableAvailable("./gradlew", ws))
    }

    @Test
    fun commandRunnerStreamsOutputAndSetsGradleUserHome() = runTest {
        val ws = tempFolder.newFolder("ws")
        val gradleHome = tempFolder.newFolder("gradle-home")
        val gradlew = File(ws, "gradlew")
        gradlew.writeText(
            """
            #!/bin/sh
            echo "TASK:${'$'}1"
            echo "HOME:${'$'}GRADLE_USER_HOME"
            """.trimIndent()
        )
        gradlew.setExecutable(true)

        val streamed = StringBuilder()
        val result = CommandRunner.runStreaming(
            args = listOf("./gradlew", "assembleDebug"),
            cwd = ws,
            allowedCommands = setOf("gradlew"),
            timeoutSeconds = 10,
            gradleUserHome = gradleHome,
            onOutputChunk = { chunk -> streamed.append(chunk) }
        ).getOrThrow()

        assertEquals(0, result.exitCode)
        assertTrue(result.output.contains("TASK:assembleDebug"))
        assertTrue(result.output.contains("HOME:${gradleHome.absolutePath}"))
        assertTrue(streamed.toString().contains("TASK:assembleDebug"))
    }

    @Test
    fun ansiParserStripsEscapesAndAttachesStyles() {
        val raw = "\u001B[1;31mERROR\u001B[0m build failed"
        val annotated = parseAnsiToAnnotatedString(raw, isDark = true)
        assertEquals("ERROR build failed", annotated.text)
        assertTrue(annotated.spanStyles.any { it.start == 0 && it.end == 5 && it.item.color != Color.Unspecified })
    }

    @Test
    fun lintLineHighlightsMarkTargetLinesWithoutChangingText() {
        val code = "line1\nline2 error\nline3 warn"
        val highlighted = applyLintLineHighlights(
            base = AnnotatedString(code),
            lineSeverity = mapOf(2 to "ERROR", 3 to "WARN"),
            errorBg = Color.Red.copy(alpha = 0.2f),
            warnBg = Color.Yellow.copy(alpha = 0.2f),
            infoBg = Color.Blue.copy(alpha = 0.2f)
        )
        assertEquals(code, highlighted.text)
        assertTrue(highlighted.spanStyles.any { it.item.textDecoration == TextDecoration.Underline })
    }

    @Test
    fun clipboardPasteInsertsAtCursorAndReplacesSelection() {
        val initial = TextFieldValue("https://api.example.com", TextRange(0, 23))
        val pastedUrl = insertClipboardIntoField(initial, "https://openrouter.ai/api/v1\r\n")
        assertEquals("https://openrouter.ai/api/v1", pastedUrl.text)
        assertEquals(TextRange("https://openrouter.ai/api/v1".length), pastedUrl.selection)

        val partial = TextFieldValue("sk-prefix-suffix", TextRange(3, 9))
        val pastedKey = insertClipboardIntoField(partial, "live123")
        assertEquals("sk-live123-suffix", pastedKey.text)
        assertEquals(TextRange(10), pastedKey.selection)
    }
}
