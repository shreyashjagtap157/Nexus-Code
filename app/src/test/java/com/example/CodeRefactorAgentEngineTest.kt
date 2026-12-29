package com.example

import com.example.core.agent.CodeRefactorAgentEngine
import com.example.core.agent.RefactorFindingCategory
import com.example.core.storage.PathGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class CodeRefactorAgentEngineTest {

    @Test
    fun scanFileMap_detectsLongMethodsCodeSmellsDeadImportsAndGeneratesPlans() {
        val longBodyLines = (1..66).joinToString("\n") { idx ->
            "    val step$idx = computeStep($idx) + if (step${(idx - 1).coerceAtLeast(1)} > 0) 1 else 2"
        }
        val messyFile = """
            package sample

            import java.util.Date
            import java.io.File

            fun computeStep(v: Int): Int = v * 2

            fun giantHandler(a: Int, b: Int, c: Int, d: Int, e: Int, f: Int, g: Int): Int {
            $longBodyLines
                val existing = File(".")
                return if (existing.exists()) step66 + a + b + c + d + e + f + g else 0
            }
        """.trimIndent()

        val report = CodeRefactorAgentEngine.scanFileMap(
            files = mapOf("src/Messy.kt" to messyFile),
            workspaceName = "DemoRepo"
        )

        assertEquals(1, report.filesScanned)
        assertTrue(report.longMethodCount >= 1)
        assertTrue(report.findings.any { it.category == RefactorFindingCategory.LONG_METHOD && it.symbolName == "giantHandler" })
        assertTrue(report.findings.any { it.rule == "TOO_MANY_PARAMS" })
        assertTrue(report.findings.any { it.rule == "HIGH_COMPLEXITY" })
        assertTrue(report.findings.any { it.rule == "UNUSED_IMPORT" && it.symbolName.contains("Date") })
        assertTrue(report.healthScore in 8..95)
        assertTrue(report.plans.any { it.canAutoApplyOffline })
        assertTrue(report.plans.any { !it.canAutoApplyOffline && it.category == RefactorFindingCategory.LONG_METHOD })
    }

    @Test
    fun scanFileMap_detectsCrossFileCodeDuplication() {
        val repeatedBlock = """
            val sanitizedInput = rawPayload.trim().lowercase()
            val normalizedTokens = sanitizedInput.split(Regex("\\s+")).filter { it.isNotBlank() }
            val checksumValue = normalizedTokens.joinToString("|").hashCode()
            val auditHeader = "tx-${'$'}checksumValue-${'$'}{normalizedTokens.size}"
            if (normalizedTokens.isEmpty() || auditHeader.length < 4) {
                throw IllegalArgumentException("Payload audit verification failed")
            }
        """.trimIndent()

        val fileA = """
            package a
            fun validateOrder(rawPayload: String): String {
            $repeatedBlock
                return auditHeader
            }
        """.trimIndent()

        val fileB = """
            package b
            fun validateInvoice(rawPayload: String): String {
            $repeatedBlock
                return auditHeader + "_ok"
            }
        """.trimIndent()

        val report = CodeRefactorAgentEngine.scanFileMap(
            files = mapOf("a/Order.kt" to fileA, "b/Invoice.kt" to fileB),
            workspaceName = "DupRepo"
        )

        assertTrue("Expected at least one duplication group", report.duplicationGroupCount >= 1)
        assertTrue(report.duplicatedLinesCount >= 5)
        val group = report.duplicateGroups.first()
        assertEquals(2, group.occurrences.size)
        assertTrue(report.plans.any { it.category == RefactorFindingCategory.DUPLICATION })
        val consolidated = CodeRefactorAgentEngine.buildConsolidatedAgentPrompt("DupRepo", report.plans)
        assertTrue(consolidated.contains("Deduplicate"))
    }

    @Test
    fun buildOfflineUnusedImportChanges_prunesUnusedImportsAndPreservesCrlf() {
        val tmpRoot: File = createTempDirectory("nexus_refactor_test").toFile()
        try {
            val srcDir = File(tmpRoot, "src")
            srcDir.mkdirs()
            val target = File(srcDir, "Cleanable.kt")
            val original = "package clean\r\n\r\nimport java.util.Date\r\nimport java.io.File\r\n\r\nfun rootCheck(f: File): Boolean = f.exists()\r\n"
            target.writeText(original, Charsets.UTF_8)

            val guard = PathGuard(tmpRoot)
            val report = CodeRefactorAgentEngine.scanWorkspace(tmpRoot, "CleanRepo", guard)
            val changes = CodeRefactorAgentEngine.buildOfflineUnusedImportChanges(
                guard = guard,
                report = report,
                sessionId = "sess-1",
                workspaceId = "ws-1"
            )

            assertEquals(1, changes.size)
            val patch = changes.first()
            assertEquals("src/Cleanable.kt", patch.relativePath)
            val proposed = patch.proposedContent.orEmpty()
            assertFalse(proposed.contains("java.util.Date"))
            assertTrue(proposed.contains("import java.io.File"))
            assertTrue("Should preserve CRLF line endings", proposed.contains("\r\n"))
            assertTrue(patch.hunks.isNotEmpty())
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
