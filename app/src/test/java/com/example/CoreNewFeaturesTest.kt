package com.example

import com.example.core.agent.ReviewFindingCategory
import com.example.core.agent.ReviewFindingSeverity
import com.example.core.agent.StagedGitReviewEngine
import com.example.core.model.ApiStyle
import com.example.core.model.BudgetAlertConfig
import com.example.core.model.JournalEntry
import com.example.core.model.ProviderProfile
import com.example.core.model.TaskLimits
import com.example.core.model.TaskSession
import com.example.core.model.TokenUsage
import com.example.core.storage.ChangeJournalService
import com.example.core.storage.JournalRepository
import com.example.core.storage.PathGuard
import com.example.core.storage.VaultCredentialMeta
import com.example.core.tools.BudgetAlertSeverity
import com.example.core.tools.BudgetReasonCategory
import com.example.core.tools.BudgetRunKind
import com.example.core.tools.BudgetThresholdEvaluator
import com.example.core.tools.GutterDiffKind
import com.example.core.tools.JGitManager
import com.example.core.tools.WorkspaceSearchReplaceEngine
import com.example.enterprise.EnterpriseGitExtras
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CoreNewFeaturesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeJournalRepo : JournalRepository {
        val entries = mutableListOf<JournalEntry>()
        override suspend fun record(entry: JournalEntry) {
            entries.add(entry)
        }
        override suspend fun getForSession(sessionId: String): List<JournalEntry> =
            entries.filter { it.sessionId == sessionId }
        override suspend fun markUndone(entryId: String, undoEntryId: String) {
            val idx = entries.indexOfFirst { it.id == entryId }
            if (idx >= 0) entries[idx] = entries[idx].copy(undoneByEntryId = undoEntryId)
        }
    }

    @Test
    fun stagedGitReviewParsesFencedJsonSortsBySeverityAndDerivesVerdict() {
        val raw = """
            Here is my audit:
            ```json
            {
              "verdict": "WARNINGS",
              "summary": "Detected a style nit, a listener leak, and a hardcoded API key.",
              "findings": [
                {
                  "category": "STYLE",
                  "severity": "LOW",
                  "filePath": "src/Util.kt",
                  "lineNumber": 12,
                  "title": "Unused parameter",
                  "description": "Helper accepts unused flag.",
                  "remediation": "Remove parameter."
                },
                {
                  "category": "SECURITY",
                  "severity": "CRITICAL",
                  "filePath": "src/Auth.kt",
                  "lineNumber": 8,
                  "title": "Hardcoded bearer token",
                  "description": "Token literal committed to source.",
                  "remediation": "Move credential to Keystore-backed SecretVault."
                },
                {
                  "category": "MEMORY_LEAK",
                  "severity": "HIGH",
                  "filePath": "src/Tracker.kt",
                  "lineNumber": 30,
                  "title": "Unregistered location listener",
                  "description": "Listener holds Activity reference without removal.",
                  "remediation": "Unregister in lifecycle cleanup."
                }
              ]
            }
            ```
        """.trimIndent()

        val report = StagedGitReviewEngine.parseReviewResponse(
            rawText = raw,
            providerName = "TestModel",
            usage = TokenUsage(inputTokens = 120, outputTokens = 85),
            auditedFiles = listOf("src/Auth.kt", "src/Tracker.kt", "src/Util.kt")
        )

        // Critical finding escalates verdict to BLOCK even if model wrote WARNINGS
        assertEquals("BLOCK", report.verdict)
        assertEquals(3, report.findings.size)
        assertEquals(ReviewFindingSeverity.CRITICAL, report.findings[0].severity)
        assertEquals(ReviewFindingCategory.SECURITY, report.findings[0].category)
        assertEquals(ReviewFindingCategory.MEMORY_LEAK, report.findings[1].category)
        assertEquals(ReviewFindingCategory.STYLE, report.findings[2].category)
        assertEquals(205, report.usage.totalTokens)
    }

    @Test
    fun stagedGitReviewFallsBackGracefullyOnMalformedPlainText() {
        val report = StagedGitReviewEngine.parseReviewResponse(
            rawText = "Looks mostly fine, small warning about buffer sizing in Main.kt.",
            providerName = "PlainModel",
            usage = TokenUsage(50, 20),
            auditedFiles = listOf("Main.kt")
        )
        assertEquals("WARNINGS", report.verdict)
        assertTrue(report.findings.isEmpty())
        assertTrue(report.summary.contains("Main.kt"))
    }

    @Test
    fun workspaceSearchReplaceRespectsProtectedSkipsBinariesPreservesCrlfAndSupportsUndo() = runTest {
        val root = tempFolder.newFolder("ws_replace")
        val guard = PathGuard(root)
        val repo = FakeJournalRepo()
        val journal = ChangeJournalService(repo)

        val ktFile = File(root, "src/App.kt").apply {
            parentFile?.mkdirs()
            writeText("val oldName = \"alpha\"\nfun run_oldName() {}\n")
        }
        val crlfFile = File(root, "win/Config.txt").apply {
            parentFile?.mkdirs()
            writeBytes("line1=oldName\r\nline2=oldName\r\n".toByteArray(Charsets.UTF_8))
        }
        val gitInternal = File(root, ".git/config").apply {
            parentFile?.mkdirs()
            writeText("oldName=keep\n")
        }
        val binFile = File(root, "asset.bin").apply {
            writeBytes(byteArrayOf(0x00, 0x01, 0x02) + "oldName".toByteArray())
        }

        val preview = WorkspaceSearchReplaceEngine.previewReplaceCounts(
            guard = guard,
            query = "oldName",
            isRegex = false,
            caseSensitive = true
        ).getOrThrow()

        assertEquals(2, preview.size)
        assertEquals(4, preview.sumOf { it.replacementsCount })

        val summary = WorkspaceSearchReplaceEngine.replaceAcrossWorkspace(
            guard = guard,
            query = "oldName",
            replacement = "newName",
            isRegex = false,
            caseSensitive = true,
            workspaceId = "ws1",
            sessionId = "sess_replace",
            journalService = journal
        ).getOrThrow()

        assertEquals(2, summary.filesModified)
        assertEquals(4, summary.totalReplacements)
        assertEquals("val newName = \"alpha\"\nfun run_newName() {}\n", ktFile.readText())
        assertTrue(ktFile.readText().contains("val newName"))
        // Verify CRLF preserved in win/Config.txt
        val crlfText = String(crlfFile.readBytes(), Charsets.UTF_8)
        assertEquals("line1=newName\r\nline2=newName\r\n", crlfText)
        // Protected .git and binary untouched
        assertEquals("oldName=keep\n", gitInternal.readText())
        assertTrue(binFile.readBytes().contains(0x00.toByte()))

        // Undo entire replace session
        val undone = journal.undoSession(guard, "sess_replace")
        assertEquals(2, undone.size)
        assertFalse(ktFile.readText().contains("newName"))
        assertTrue(String(crlfFile.readBytes(), Charsets.UTF_8).contains("line1=oldName\r\n"))
    }

    @Test
    fun jgitStagedDiffGutterMarkersHttpsGuardAndConflictResolution() {
        val repoDir = tempFolder.newFolder("git_repo")
        val git = JGitManager()

        git.initRepository(repoDir).getOrThrow()
        val sample = File(repoDir, "Sample.kt")
        sample.writeText("line 1\nline 2\nline 3\n")
        git.add(repoDir, listOf("Sample.kt")).getOrThrow()
        git.commit(repoDir, "initial commit").getOrThrow()

        // Modify line 2 and add line 4 in working tree -> verify gutter markers
        sample.writeText("line 1\nline 2 edited\nline 3\nline 4 added\n")
        val markers = git.lineDiffMarkers(repoDir, "Sample.kt")
        assertEquals(GutterDiffKind.MODIFIED, markers[2])
        assertEquals(GutterDiffKind.ADDED, markers[4])

        // Stage change -> verify stagedDiff
        git.add(repoDir, listOf("Sample.kt")).getOrThrow()
        val sDiff = git.stagedDiff(repoDir).getOrThrow()
        assertTrue(sDiff.contains("Sample.kt"))
        assertTrue(sDiff.contains("+line 2 edited"))

        // Reject non-HTTPS remote URLs
        val badUrlRes = git.setOriginRemoteUrl(repoDir, "http://github.com/user/repo.git")
        assertTrue(badUrlRes.isFailure)
        val okUrlRes = git.setOriginRemoteUrl(repoDir, "https://github.com/user/repo.git")
        assertTrue(okUrlRes.isSuccess)
        assertEquals("https://github.com/user/repo.git", git.getOriginRemoteUrl(repoDir))

        // Commit base on main, create conflict on feature branch, merge and resolve
        git.commit(repoDir, "commit sample updates").getOrThrow()
        val defaultBranch = git.status(repoDir).getOrThrow().branch
        git.checkoutBranch(repoDir, "feature-conflict", create = true).getOrThrow()
        sample.writeText("line 1\nfeature branch change\nline 3\n")
        git.add(repoDir, listOf("Sample.kt")).getOrThrow()
        git.commit(repoDir, "feature change").getOrThrow()

        git.checkoutBranch(repoDir, defaultBranch, create = false).getOrThrow()
        sample.writeText("line 1\nmain branch change\nline 3\n")
        git.add(repoDir, listOf("Sample.kt")).getOrThrow()
        git.commit(repoDir, "main change").getOrThrow()

        val mergeRes = git.mergeBranchDetailed(repoDir, "feature-conflict").getOrThrow()
        assertTrue(mergeRes.conflicts.contains("Sample.kt"))

        val blocks = EnterpriseGitExtras.scanWorkspaceConflicts(repoDir)
        assertEquals(1, blocks.size)
        assertTrue(git.isMergingState(repoDir))
        val resolved = EnterpriseGitExtras.resolveMergeConflictBlock(
            sample.readText(),
            0,
            EnterpriseGitExtras.ConflictResolution.OURS
        )
        assertTrue(resolved.contains("main branch change"))
        assertFalse(resolved.contains("<<<<<<<"))

        sample.writeText(resolved)
        git.add(repoDir, listOf("Sample.kt")).getOrThrow()
        git.commit(repoDir, "resolve merge conflict").getOrThrow()
        assertFalse(git.isMergingState(repoDir))
    }

    @Test
    fun stagedGitReviewStaticPreScanFlagsSecurityLeakAndStyleAndIgnoresSafeUse() {
        val sampleDiff = """
            diff --git a/src/Service.kt b/src/Service.kt
            --- a/src/Service.kt
            +++ b/src/Service.kt
            @@ -10,2 +10,7 @@
             fun sync() {
            +    val secret = "sk-ant-1234567890abcdefghijklmnop"
            +    val url = "http://insecure.example.com/api"
            +    GlobalScope.launch { Thread.sleep(100) }
            +    val badStream = FileInputStream("data.txt")
            +    val goodStream = FileInputStream("ok.txt").use { it.read() }
            +    val forced = nullableVal!!
             }
        """.trimIndent()

        val findings = StagedGitReviewEngine.runStaticPreScan(sampleDiff, listOf("src/Service.kt"))
        assertTrue(findings.any { it.category == ReviewFindingCategory.SECURITY && it.severity == ReviewFindingSeverity.CRITICAL && it.lineNumber == 11 })
        assertTrue(findings.any { it.category == ReviewFindingCategory.SECURITY && it.severity == ReviewFindingSeverity.MEDIUM && it.lineNumber == 12 })
        assertTrue(findings.any { it.category == ReviewFindingCategory.MEMORY_LEAK && it.title.contains("GlobalScope") && it.lineNumber == 13 })
        assertTrue(findings.any { it.category == ReviewFindingCategory.MEMORY_LEAK && it.lineNumber == 14 })
        // Safe .use {} on line 15 should NOT be flagged as unclosed stream leak
        assertFalse(findings.any { it.category == ReviewFindingCategory.MEMORY_LEAK && it.lineNumber == 15 })
        assertTrue(findings.any { it.category == ReviewFindingCategory.STYLE && it.lineNumber == 16 })

        val mergedFallback = StagedGitReviewEngine.parseReviewResponse(
            rawText = "Looks okay overall.",
            providerName = "FallbackLLM",
            usage = TokenUsage(10, 5),
            auditedFiles = listOf("src/Service.kt"),
            staticFindings = findings
        )
        assertEquals("BLOCK", mergedFallback.verdict)
        assertEquals(findings.size, mergedFallback.findings.size)
    }

    @Test
    fun jgitAheadBehindCountsReflectsLocalCommitsAheadOfRemoteTrackingRef() {
        val repoDir = tempFolder.newFolder("git_ahead_behind")
        val git = JGitManager()
        git.initRepository(repoDir).getOrThrow()

        val f = File(repoDir, "App.kt")
        f.writeText("val v = 1\n")
        git.add(repoDir, listOf("App.kt")).getOrThrow()
        git.commit(repoDir, "c1").getOrThrow()

        val branch = git.status(repoDir).getOrThrow().branch
        org.eclipse.jgit.api.Git.open(repoDir).use { rawGit ->
            val headId = rawGit.repository.resolve("HEAD")
            val upd = rawGit.repository.updateRef("refs/remotes/origin/$branch")
            upd.setNewObjectId(headId)
            upd.update()
        }

        // Ahead 0, Behind 0 at matching commit
        assertEquals(0 to 0, git.aheadBehindCounts(repoDir))

        // Add 2 local commits -> should show 2 ahead, 0 behind
        f.writeText("val v = 2\n")
        git.add(repoDir, listOf("App.kt")).getOrThrow()
        git.commit(repoDir, "c2").getOrThrow()
        f.writeText("val v = 3\n")
        git.add(repoDir, listOf("App.kt")).getOrThrow()
        git.commit(repoDir, "c3").getOrThrow()

        assertEquals(2 to 0, git.aheadBehindCounts(repoDir))
    }

    @Test
    fun budgetPreflightFlagsExpensiveCloudRunAndRecommendsCheaperAlternative() {
        val opusProvider = ProviderProfile(
            id = "p_opus",
            displayName = "Anthropic Opus",
            baseUrl = "https://api.anthropic.com",
            apiStyle = ApiStyle.ANTHROPIC_MESSAGES,
            modelName = "claude-opus-4-1"
        )
        val flashProvider = ProviderProfile(
            id = "p_flash",
            displayName = "Gemini Flash",
            baseUrl = "https://generativelanguage.googleapis.com",
            apiStyle = ApiStyle.GEMINI_GENERATE_CONTENT,
            modelName = "gemini-2.5-flash"
        )
        val config = BudgetAlertConfig(
            enabled = true,
            preRunConfirmEnabled = true,
            taskWarnCostUsd = 0.05,
            monthlySpendWarnUsd = 5.0,
            warnTokenPercent = 80,
            preRunProjectedTokensWarn = 80_000
        )

        val assessment = BudgetThresholdEvaluator.evaluatePreflight(
            config = config,
            runKind = BudgetRunKind.AGENT,
            promptText = "Refactor the authentication layer across @AuthRepo.kt @TokenStore.kt and write unit tests",
            primaryProvider = opusProvider,
            allProviders = listOf(opusProvider, flashProvider),
            customRates = emptyMap(),
            limits = TaskLimits(maxSteps = 40, maxTokens = 160_000),
            activeVaultCredential = VaultCredentialMeta(
                id = "k1",
                providerId = "p_opus",
                label = "Prod Key",
                maskedFingerprint = "sk-…99",
                monthlyTokenQuota = 25_000L,
                tokensUsed = 18_000L
            )
        )

        assertTrue(assessment.shouldConfirmBeforeRun)
        assertTrue(assessment.severity != BudgetAlertSeverity.NONE)
        assertTrue(assessment.reasons.any { it.category == BudgetReasonCategory.RUN_COST })
        assertTrue(assessment.reasons.any { it.category == BudgetReasonCategory.VAULT_QUOTA })
        assertEquals("p_flash", assessment.recommendedProvider?.id)

        val disabled = BudgetThresholdEvaluator.evaluatePreflight(
            config = config.copy(enabled = false),
            runKind = BudgetRunKind.AGENT,
            promptText = "Refactor everything across @A.kt",
            primaryProvider = opusProvider,
            allProviders = listOf(opusProvider, flashProvider),
            customRates = emptyMap(),
            limits = TaskLimits(maxSteps = 40, maxTokens = 160_000)
        )
        assertFalse(disabled.shouldConfirmBeforeRun)
        assertEquals(BudgetAlertSeverity.NONE, disabled.severity)
    }

    @Test
    fun budgetPreflightAllowsLocalZeroCostProviderUnderTokenThreshold() {
        val localOllama = ProviderProfile(
            id = "p_local",
            displayName = "Local Ollama",
            baseUrl = "http://127.0.0.1:11434/v1",
            apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
            modelName = "qwen2.5-coder:7b"
        )
        val config = BudgetAlertConfig(
            enabled = true,
            preRunConfirmEnabled = true,
            taskWarnCostUsd = 0.01,
            monthlySpendWarnUsd = 0.25,
            warnTokenPercent = 80,
            preRunProjectedTokensWarn = 80_000
        )

        val assessment = BudgetThresholdEvaluator.evaluatePreflight(
            config = config,
            runKind = BudgetRunKind.AGENT,
            promptText = "Explain Utils.kt",
            primaryProvider = localOllama,
            allProviders = listOf(localOllama),
            customRates = emptyMap(),
            limits = TaskLimits(maxSteps = 20, maxTokens = 60_000)
        )

        assertEquals(0.0, assessment.projectedRunCostUsd, 0.0001)
        assertEquals(BudgetAlertSeverity.NONE, assessment.severity)
        assertFalse(assessment.shouldConfirmBeforeRun)
    }

    @Test
    fun budgetRuntimeStepFiresMilestonesOnceAndSuppressesDuplicates() {
        val sonnet = ProviderProfile(
            id = "p_sonnet",
            displayName = "Anthropic Sonnet",
            baseUrl = "https://api.anthropic.com",
            apiStyle = ApiStyle.ANTHROPIC_MESSAGES,
            modelName = "claude-sonnet-4"
        )
        val session = TaskSession(
            id = "s1",
            title = "Build parser",
            workspaceId = "w1",
            providerId = "p_sonnet",
            limits = TaskLimits(maxSteps = 40, maxTokens = 100_000),
            usage = TokenUsage(inputTokens = 60_000, outputTokens = 25_000)
        )
        val config = BudgetAlertConfig(
            enabled = true,
            taskWarnCostUsd = 0.25,
            monthlySpendWarnUsd = 2.0,
            warnTokenPercent = 80
        )

        val firstPass = BudgetThresholdEvaluator.evaluateRuntimeStep(
            config = config,
            session = session,
            provider = sonnet,
            customRates = emptyMap(),
            otherSessionsMonthSpendUsd = 1.60,
            alreadyTriggeredKeys = emptySet()
        )
        val keys = firstPass.map { it.milestoneKey }.toSet()
        assertTrue("TOKEN_PCT" in keys)
        assertTrue("TASK_COST" in keys)
        assertTrue("MONTHLY_CAP" in keys)

        val secondPass = BudgetThresholdEvaluator.evaluateRuntimeStep(
            config = config,
            session = session,
            provider = sonnet,
            customRates = emptyMap(),
            otherSessionsMonthSpendUsd = 1.60,
            alreadyTriggeredKeys = keys
        )
        assertTrue(secondPass.isEmpty())
    }

    @Test
    fun workspacePreviewReplaceDiffsSupportsRegexCaptureWholeWordGlobInvalidRegexAndSelectiveApply() = runTest {
        val root = tempFolder.newFolder("ws_diff_preview")
        val guard = PathGuard(root)
        val repo = FakeJournalRepo()
        val journal = ChangeJournalService(repo)

        val one = File(root, "src/One.kt").apply {
            parentFile?.mkdirs()
            writeText("fun legacyRun() {}\nfun legacyRunExtra() {}\n")
        }
        val two = File(root, "src/Two.kt").apply {
            parentFile?.mkdirs()
            writeText("val price = \"legacyRun\"\n")
        }
        val notes = File(root, "docs/notes.md").apply {
            parentFile?.mkdirs()
            writeText("mention legacyRun here\n")
        }

        // Invalid regex returns structured validation error without throwing
        val badRegex = WorkspaceSearchReplaceEngine.previewReplaceDiffs(
            guard = guard,
            query = "[unclosed(",
            replacement = "x",
            isRegex = true,
            caseSensitive = true
        )
        assertFalse(badRegex.regexValid)
        assertTrue(!badRegex.regexError.isNullOrBlank())

        // Whole-word + glob (*.kt) + regex capture group ($1)
        val report = WorkspaceSearchReplaceEngine.previewReplaceDiffs(
            guard = guard,
            query = "legacy(Run)",
            replacement = "modern$1",
            isRegex = true,
            caseSensitive = true,
            wholeWord = true,
            pathFilterGlob = "*.kt"
        )
        assertTrue(report.regexValid)
        assertEquals(2, report.filesMatched)
        assertEquals(2, report.totalReplacements)
        val onePreview = report.filePreviews.first { it.relativePath == "src/One.kt" }
        assertEquals(1, onePreview.replacementsCount)
        assertTrue(onePreview.diffText.contains("-fun legacyRun() {}"))
        assertTrue(onePreview.diffText.contains("+fun modernRun() {}"))
        assertTrue(onePreview.hunks.isNotEmpty())

        // Selective apply to src/One.kt only leaves src/Two.kt & docs/notes.md intact
        val applySummary = WorkspaceSearchReplaceEngine.replaceAcrossWorkspace(
            guard = guard,
            query = "legacy(Run)",
            replacement = "modern$1",
            isRegex = true,
            caseSensitive = true,
            workspaceId = "ws_diff",
            sessionId = "sess_diff",
            journalService = journal,
            wholeWord = true,
            pathFilterGlob = "*.kt",
            includedPaths = setOf("src/One.kt")
        ).getOrThrow()

        assertEquals(1, applySummary.filesModified)
        assertEquals(1, applySummary.totalReplacements)
        assertTrue(one.readText().contains("fun modernRun() {}"))
        assertTrue(one.readText().contains("fun legacyRunExtra() {}"))
        assertTrue(two.readText().contains("legacyRun"))
        assertTrue(notes.readText().contains("legacyRun"))
    }
}
