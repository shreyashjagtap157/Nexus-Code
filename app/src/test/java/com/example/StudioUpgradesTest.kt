package com.example

import com.example.core.model.ApiStyle
import com.example.core.model.ChangeType
import com.example.core.model.DiffHunk
import com.example.core.model.DiffLine
import com.example.core.model.DiffLineKind
import com.example.core.model.HunkDecision
import com.example.core.model.JournalEntry
import com.example.core.model.ProposedChange
import com.example.core.model.ProviderPricingRate
import com.example.core.model.ProviderProfile
import com.example.core.model.SessionStatus
import com.example.core.model.TaskSession
import com.example.core.model.TokenUsage
import com.example.core.tools.DiffSummaryCalculator
import com.example.core.tools.FileTemplates
import com.example.core.tools.MarkdownBlock
import com.example.core.tools.MarkdownParser
import com.example.core.tools.SessionAnalyticsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioUpgradesTest {

    @Test
    fun fileTemplatesProduceValidStarterContent() {
        assertTrue(FileTemplates.all.size >= 10)
        val kt = FileTemplates.byId("kotlin_class").buildContent("src/math/Vector.kt")
        assertTrue(kt.contains("class Vector"))
        val tsx = FileTemplates.byId("react_tsx").buildContent("src/ui/Header.tsx")
        assertTrue(tsx.contains("export function Header"))
        val json = FileTemplates.byId("json_config").buildContent("app.json")
        assertTrue(json.contains("\"name\": \"app\""))
        val blank = FileTemplates.byId("blank").buildContent("empty.txt")
        assertEquals("", blank)
    }

    @Test
    fun markdownParserHandlesCoreBlocksAndCodeFences() {
        val md = """
            # Title
            Intro paragraph
            spanning two lines.

            ## Checklist
            - [x] Done task
            - [ ] Open task
            - Plain bullet
            1. First item

            > Important note
            ---
            ```kotlin
            fun greet() = "hi"
            ```
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertTrue(blocks[0] is MarkdownBlock.Heading && (blocks[0] as MarkdownBlock.Heading).level == 1)
        assertTrue(blocks[1] is MarkdownBlock.Paragraph)
        assertTrue(blocks.any { it is MarkdownBlock.CheckboxItem && it.checked && it.text == "Done task" })
        assertTrue(blocks.any { it is MarkdownBlock.CheckboxItem && !it.checked && it.text == "Open task" })
        assertTrue(blocks.any { it is MarkdownBlock.BulletItem && it.text == "Plain bullet" })
        assertTrue(blocks.any { it is MarkdownBlock.NumberedItem && it.number == "1" })
        assertTrue(blocks.any { it is MarkdownBlock.Blockquote && it.text.contains("Important note") })
        assertTrue(blocks.any { it === MarkdownBlock.HorizontalRule })
        val code = blocks.filterIsInstance<MarkdownBlock.CodeBlock>().single()
        assertEquals("kotlin", code.language)
        assertTrue(code.code.contains("fun greet()"))
    }

    @Test
    fun diffSummaryCalculatorCountsProposedChangesAndGitSlices() {
        val changeA = ProposedChange(
            id = "c1",
            sessionId = "s1",
            workspaceId = "w1",
            toolCallId = "t1",
            changeType = ChangeType.MODIFY_FILE,
            relativePath = "src/A.kt",
            hunks = listOf(
                DiffHunk(
                    index = 0,
                    header = "@@ -1,2 +1,3 @@",
                    oldStart = 1, oldCount = 2, newStart = 1, newCount = 3,
                    lines = listOf(
                        DiffLine(DiffLineKind.CONTEXT, "fun a() {}"),
                        DiffLine(DiffLineKind.REMOVE, "val x = 1"),
                        DiffLine(DiffLineKind.ADD, "val x = 2"),
                        DiffLine(DiffLineKind.ADD, "val y = 3")
                    ),
                    decision = HunkDecision.ACCEPTED
                )
            ),
            validationWarning = "Unmatched brace"
        )
        val changeB = ProposedChange(
            id = "c2",
            sessionId = "s1",
            workspaceId = "w1",
            toolCallId = "t2",
            changeType = ChangeType.CREATE_FILE,
            relativePath = "src/B.kt",
            unifiedDiff = "--- /dev/null\n+++ b/src/B.kt\n+line1\n+line2"
        )
        val summary = DiffSummaryCalculator.fromProposedChanges(listOf(changeA, changeB))
        assertEquals(2, summary.fileCount)
        assertEquals(4, summary.totalAdded)
        assertEquals(1, summary.totalRemoved)
        assertEquals(1, summary.totalHunks)
        assertEquals(1, summary.decidedHunks)
        assertEquals(1, summary.warningCount)

        val gitDiff = """
            diff --git a/one.kt b/one.kt
            --- a/one.kt
            +++ b/one.kt
            @@ -1,1 +1,2 @@
            +addedOne
            diff --git a/two.kt b/two.kt
            --- a/two.kt
            +++ b/two.kt
            @@ -1,2 +1,1 @@
            -removedTwo
        """.trimIndent()
        val gitSum = DiffSummaryCalculator.fromUnifiedGitDiff(gitDiff)
        assertEquals(2, gitSum.fileCount)
        assertEquals(1, gitSum.totalAdded)
        assertEquals(1, gitSum.totalRemoved)

        val sliced = DiffSummaryCalculator.sliceGitDiffForPath(gitDiff, "two.kt")
        assertTrue(sliced.contains("removedTwo"))
        assertFalse(sliced.contains("addedOne"))
    }

    @Test
    fun sessionAnalyticsAggregatesTokensAndCustomPricing() {
        val localProvider = ProviderProfile(
            id = "local",
            displayName = "Ollama",
            baseUrl = "http://localhost:11434/v1",
            apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
            modelName = "qwen2.5-coder"
        )
        val cloudProvider = ProviderProfile(
            id = "cloud",
            displayName = "Cloud LLM",
            baseUrl = "https://api.openai.com/v1",
            apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
            modelName = "gpt-4.1"
        )
        val s1 = TaskSession(
            id = "s1", workspaceId = "w1", providerId = "local", title = "Local task",
            status = SessionStatus.COMPLETED, stepCount = 3,
            usage = TokenUsage(inputTokens = 100_000, outputTokens = 50_000, reasoningTokens = 0)
        )
        val s2 = TaskSession(
            id = "s2", workspaceId = "w1", providerId = "cloud", title = "Cloud task",
            status = SessionStatus.IDLE, stepCount = 5,
            usage = TokenUsage(inputTokens = 1_000_000, outputTokens = 500_000, reasoningTokens = 500_000)
        )
        val journal = listOf(
            JournalEntry(id = "j1", sessionId = "s1", workspaceId = "w1", changeType = ChangeType.MODIFY_FILE, relativePath = "a.kt"),
            JournalEntry(id = "j2", sessionId = "s1", workspaceId = "w1", changeType = ChangeType.MODIFY_FILE, relativePath = "a.kt", isUndo = true)
        )
        val rates = mapOf("cloud" to ProviderPricingRate(inputPerMillionUsd = 2.0, outputPerMillionUsd = 10.0))

        val snap = SessionAnalyticsCalculator.compute(listOf(s1, s2), listOf(localProvider, cloudProvider), journal, rates)
        assertEquals(2, snap.totalSessions)
        assertEquals(1, snap.completedSessions)
        assertEquals(8, snap.totalSteps)
        assertEquals(2_150_000, snap.totalTokens)
        assertEquals(1, snap.totalChangesApplied)
        assertEquals(1, snap.totalUndos)
        // Local = $0; Cloud = 1M*$2 + (0.5M+0.5M)*$10 = $12.00
        assertEquals(12.0, snap.estimatedTotalCostUsd, 0.0001)
        assertEquals("$12.00", SessionAnalyticsCalculator.formatUsd(snap.estimatedTotalCostUsd))
        assertEquals("2.2M", SessionAnalyticsCalculator.formatCompactTokens(snap.totalTokens))
    }
}
