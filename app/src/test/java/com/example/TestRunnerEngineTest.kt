package com.example

import com.example.core.agent.AutonomousTestRepairEngine
import com.example.core.storage.PathGuard
import com.example.core.tools.SyntaxValidator
import com.example.core.tools.TestCaseItem
import com.example.core.tools.TestKind
import com.example.core.tools.TestRunnerEngine
import com.example.core.tools.TestRunnerEvent
import com.example.core.tools.TestStatus
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TestRunnerEngineTest {

    @Test
    fun discoverTestsInSource_detectsKotlinPythonJsGoAndRust() {
        val kt = """
            class DemoTest {
                @Test
                fun adds_numbers() {}
                @Test
                fun `handles spaces`() {}
            }
        """.trimIndent()
        val ktFound = TestRunnerEngine.discoverTestsInSource("src/test/DemoTest.kt", kt)
        assertEquals(2, ktFound.size)
        assertEquals("adds_numbers", ktFound[0].name)
        assertEquals("handles spaces", ktFound[1].name)
        assertEquals(TestKind.UNIT_JVM, ktFound[0].kind)

        val py = "def test_math():\n    assert 1 + 1 == 2\n"
        val pyFound = TestRunnerEngine.discoverTestsInSource("tests/test_math.py", py)
        assertEquals(1, pyFound.size)
        assertEquals(TestKind.UNIT_PYTHON, pyFound[0].kind)

        val js = "it('renders card', () => {})\ntest(\"sums values\", () => {})\n"
        val jsFound = TestRunnerEngine.discoverTestsInSource("src/card.test.js", js)
        assertEquals(2, jsFound.size)
        assertEquals(TestKind.UNIT_JS, jsFound[0].kind)

        val go = "func TestParser(t *testing.T) {}\n"
        val goFound = TestRunnerEngine.discoverTestsInSource("pkg/parser_test.go", go)
        assertEquals(1, goFound.size)
        assertEquals(TestKind.UNIT_GO, goFound[0].kind)

        val rs = "#[test]\nfn computes_hash() {}\n"
        val rsFound = TestRunnerEngine.discoverTestsInSource("src/lib.rs", rs)
        assertEquals(1, rsFound.size)
        assertEquals(TestKind.UNIT_RUST, rsFound[0].kind)
    }

    @Test
    fun parseStackFrames_extractsClickableFileAndLineAcrossLanguages() {
        val trace = """
            AssertionError: boom
                at com.example.AuthTest.verify(AuthTest.kt:42)
              File "tests/test_api.py", line 18, in test_status
                at Object.<anonymous> (app.test.js:9:5)
            src/config.json:12: invalid token
        """.trimIndent()
        val frames = TestRunnerEngine.parseStackFrames(trace)
        assertEquals("AuthTest.kt", frames[1].filePath)
        assertEquals(42, frames[1].lineNumber)
        assertEquals("tests/test_api.py", frames[2].filePath)
        assertEquals(18, frames[2].lineNumber)
        assertEquals("app.test.js", frames[3].filePath)
        assertEquals(9, frames[3].lineNumber)
        assertEquals("src/config.json", frames[4].filePath)
        assertEquals(12, frames[4].lineNumber)
    }

    @Test
    fun runTestsStream_detectsRealSchemaFailureAndStreamsLogs() = runBlocking {
        val tmpDir = java.nio.file.Files.createTempDirectory("anvil_runner_test_").toFile()
        try {
            File(tmpDir, "valid.json").writeText("""{"ok": true}""")
            File(tmpDir, "broken.json").writeText("""{not valid json""")
            val discovered = TestRunnerEngine.discoverWorkspaceTests(tmpDir)
            val schemaCheck = discovered.first { it.kind == TestKind.CHECK_SCHEMA }

            val events = TestRunnerEngine.runTestsStream(
                targets = listOf(schemaCheck),
                workspaceRoot = tmpDir,
                allowedCommands = emptySet(),
                deviceBinaries = emptyMap()
            ).toList()

            val finished = events.filterIsInstance<TestRunnerEvent.TestFinished>().single().item
            assertEquals(TestStatus.FAILED, finished.status)
            assertTrue(finished.stackTrace.contains("broken.json"))
            assertTrue(events.any { it is TestRunnerEvent.LogLine && it.isError })
            val summary = events.filterIsInstance<TestRunnerEvent.SuiteCompleted>().single()
            assertEquals(1, summary.failed)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun buildHostCommand_generatesExactRerunCommands() {
        assertTrue(TestRunnerEngine.buildHostCommand(TestKind.UNIT_JVM, "MathTest", "adds", "MathTest.kt").contains("--tests"))
        assertTrue(TestRunnerEngine.buildHostCommand(TestKind.UNIT_PYTHON, "test_math", "test_add", "tests/test_math.py").contains("pytest"))
        assertTrue(TestRunnerEngine.buildHostCommand(TestKind.UNIT_JS, "app.test", "renders", "app.test.js").contains("--test-name-pattern"))
        assertTrue(TestRunnerEngine.buildHostCommand(TestKind.UNIT_GO, "parser_test", "TestParse", "parser_test.go").contains("go test"))
        assertTrue(TestRunnerEngine.buildHostCommand(TestKind.UNIT_RUST, "lib", "computes", "src/lib.rs").contains("cargo test"))
    }

    @Test
    fun selectImpactedTests_matchesCompanionUnitSuitesAndRelevantChecks() {
        val allTests = listOf(
            TestCaseItem("chk_syntax", "Workspace", "Syntax", "root", 1, TestKind.CHECK_SYNTAX),
            TestCaseItem("chk_schema", "Workspace", "Schema", "root", 1, TestKind.CHECK_SCHEMA),
            TestCaseItem("chk_sec", "Workspace", "Security", "root", 1, TestKind.CHECK_SECURITY),
            TestCaseItem("chk_cov", "Workspace", "Coverage", "root", 1, TestKind.CHECK_COVERAGE),
            TestCaseItem("t_parser", "ParserTest", "parsesTokens", "src/test/ParserTest.kt", 10, TestKind.UNIT_JVM),
            TestCaseItem("t_billing", "BillingTest", "computesTax", "src/test/BillingTest.kt", 20, TestKind.UNIT_JVM)
        )

        val codeImpact = TestRunnerEngine.selectImpactedTests(setOf("src/main/Parser.kt"), allTests)
        val codeIds = codeImpact.map { it.id }.toSet()
        assertTrue("chk_syntax" in codeIds)
        assertTrue("chk_sec" in codeIds)
        assertTrue("t_parser" in codeIds)
        assertFalse("t_billing" in codeIds)
        assertFalse("chk_schema" in codeIds)

        val schemaImpact = TestRunnerEngine.selectImpactedTests(setOf("config/settings.json"), allTests)
        val schemaIds = schemaImpact.map { it.id }.toSet()
        assertTrue("chk_schema" in schemaIds)
        assertTrue("chk_cov" in schemaIds)
        assertFalse("chk_syntax" in schemaIds)
    }

    @Test
    fun autonomousTestRepair_fixesBrokenJsonOfflineAndBuildsRepairPrompt() = runBlocking {
        val tmpDir = java.nio.file.Files.createTempDirectory("anvil_auto_repair_").toFile()
        try {
            val brokenJson = File(tmpDir, "config/broken.json").apply {
                parentFile?.mkdirs()
                writeText("\uFEFF{\n  \"enabled\": true,\n}\n")
            }
            val discovered = TestRunnerEngine.discoverWorkspaceTests(tmpDir)
            val schemaCheck = discovered.first { it.kind == TestKind.CHECK_SCHEMA }
            val events = TestRunnerEngine.runTestsStream(
                targets = listOf(schemaCheck),
                workspaceRoot = tmpDir,
                allowedCommands = emptySet(),
                deviceBinaries = emptyMap()
            ).toList()
            val failedCheck = events.filterIsInstance<TestRunnerEvent.TestFinished>().single().item
            assertEquals(TestStatus.FAILED, failedCheck.status)

            val repairs = AutonomousTestRepairEngine.tryOfflineSafeRepairs(
                guard = PathGuard(tmpDir),
                failedTests = listOf(failedCheck),
                sessionId = "sess_auto",
                workspaceId = "ws_auto"
            )
            assertEquals(1, repairs.size)
            assertEquals("config/broken.json", repairs[0].relativePath)
            assertTrue(SyntaxValidator.validateJson(repairs[0].proposedContent.orEmpty()).valid)
            assertTrue(repairs[0].hunks.isNotEmpty())
            assertTrue(brokenJson.exists())

            val prompt = AutonomousTestRepairEngine.buildRepairPrompt(
                failedTests = listOf(failedCheck),
                modifiedPaths = listOf("config/broken.json"),
                attempt = 1,
                maxAttempts = 2
            )
            assertTrue(prompt.contains("Repair attempt 1 of 2"))
            assertTrue(prompt.contains("config/broken.json"))
            assertTrue(prompt.contains("update_plan"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
