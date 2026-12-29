package com.example

import com.example.core.storage.VaultEndpointValidationResult
import com.example.core.storage.VaultLogic
import com.example.core.tools.JGitManager
import com.example.enterprise.CommitDagNode
import com.example.enterprise.EnterpriseGitExtras
import com.example.enterprise.EnterpriseGitExtras.ConflictResolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class VaultAndGitGraphTest {

    @Test
    fun assessCredentialFormat_recognizesFamiliesAndWarnings() {
        val anthropic = VaultLogic.assessCredentialFormat("sk-ant-api03-abcdef1234567890", providerHint = "Anthropic")
        assertTrue(anthropic.isPlausible)
        assertEquals("Anthropic Key", anthropic.detectedFamily)
        assertNull(anthropic.warning)

        val openAi = VaultLogic.assessCredentialFormat("sk-proj-xyz9876543210", providerHint = "OpenAI")
        assertTrue(openAi.isPlausible)
        assertEquals("OpenAI Project Key", openAi.detectedFamily)
        assertNull(openAi.warning)

        val gemini = VaultLogic.assessCredentialFormat("AIzaSyDummyKeyValue12345", providerHint = "Gemini")
        assertTrue(gemini.isPlausible)
        assertEquals("Google AIza Key", gemini.detectedFamily)
        assertNull(gemini.warning)

        val githubPat = VaultLogic.assessCredentialFormat("ghp_1234567890abcdef", providerHint = "github")
        assertTrue(githubPat.isPlausible)
        assertEquals("GitHub PAT", githubPat.detectedFamily)
        assertNull(githubPat.warning)

        val whitespaceWarn = VaultLogic.assessCredentialFormat("  sk-ant-api03-abcdef  ", providerHint = "Anthropic")
        assertNotNull(whitespaceWarn.warning)
        assertTrue(whitespaceWarn.warning!!.contains("spaces", ignoreCase = true))

        val mismatchWarn = VaultLogic.assessCredentialFormat("AIzaSyWrongProvider1234", providerHint = "Anthropic")
        assertNotNull(mismatchWarn.warning)
        assertTrue(mismatchWarn.warning!!.contains("Anthropic", ignoreCase = true))

        val emptyDisallowed = VaultLogic.assessCredentialFormat("", allowOptionalLocal = false)
        assertFalse(emptyDisallowed.isPlausible)
        assertNotNull(emptyDisallowed.warning)

        val emptyLocalAllowed = VaultLogic.assessCredentialFormat("", allowOptionalLocal = true)
        assertTrue(emptyLocalAllowed.isPlausible)
        assertNull(emptyLocalAllowed.warning)
    }

    @Test
    fun endpointValidationResult_overallPassedRequiresUrlAndPing() {
        val passed = VaultEndpointValidationResult(
            providerId = "p1",
            providerName = "Anthropic",
            apiStyleLabel = "Anthropic Messages",
            endpointUrl = "https://api.anthropic.com/v1",
            checkedAtMs = 1L,
            urlTlsOk = true,
            modelsOk = true,
            modelsCount = 12,
            pingOk = true,
            httpStatus = 200,
            latencyMs = 95L,
            summary = "OK"
        )
        assertTrue(passed.overallPassed)

        val badPing = passed.copy(pingOk = false, httpStatus = 401)
        assertFalse(badPing.overallPassed)

        val badTls = passed.copy(urlTlsOk = false)
        assertFalse(badTls.overallPassed)
    }

    @Test
    fun allocateCommitLanes_and_topologies_trackForksAndMerges() {
        val commits = listOf(
            "M" to listOf("C2", "B1"),
            "B1" to listOf("C1"),
            "C2" to listOf("C1"),
            "C1" to emptyList()
        )
        val lanes = EnterpriseGitExtras.allocateCommitLanes(commits)
        assertEquals(listOf(0, 1, 0, 0), lanes)

        val dagNodes = commits.mapIndexed { idx, (id, parents) ->
            CommitDagNode(
                shortId = id,
                fullId = id,
                message = "Commit $id",
                author = "Dev",
                lane = lanes[idx],
                parentShortIds = parents,
                hasGpgSignature = false,
                timestampMs = (100 - idx).toLong() * 1000L,
                parentFullIds = parents,
                isHead = idx == 0
            )
        }
        val topologies = EnterpriseGitExtras.computeGraphRowTopologies(dagNodes)
        assertEquals(4, topologies.size)
        assertTrue(topologies[0].outgoingToLanes.containsAll(listOf(0, 1)))
        assertTrue(topologies[1].passingTopLanes.contains(0))
        assertTrue(topologies[3].incomingFromLanes.containsAll(listOf(0, 1)))
    }

    @Test
    fun extractAndResolveConflicts_supportsDiff3BaseTheirsThenOursAndCustom() {
        val diff3 = """
            package sample
            <<<<<<< HEAD
            val mode = "fast"
            ||||||| merged common ancestors
            val mode = "default"
            =======
            val mode = "safe"
            val retries = 3
            >>>>>>> feature/safe-mode
            fun run() = Unit
        """.trimIndent()

        val blocks = EnterpriseGitExtras.extractMergeConflicts(diff3, "Sample.kt")
        assertEquals(1, blocks.size)
        val block = blocks.first()
        assertEquals("HEAD", block.oursLabel)
        assertEquals("feature/safe-mode", block.theirsLabel)
        assertEquals("val mode = \"default\"", block.base)
        assertEquals(2, block.startLine)
        assertEquals(9, block.endLine)

        val theirsThenOurs = EnterpriseGitExtras.resolveMergeConflictBlock(
            diff3,
            targetBlockIndex = 0,
            resolution = ConflictResolution.THEIRS_THEN_OURS
        )
        assertFalse(theirsThenOurs.contains("<<<<<<<"))
        assertTrue(theirsThenOurs.indexOf("val retries = 3") < theirsThenOurs.indexOf("val mode = \"fast\""))

        val customMerged = EnterpriseGitExtras.resolveMergeConflictCustom(
            diff3,
            targetBlockIndex = 0,
            customReplacement = "val mode = \"balanced\"\nval retries = 2"
        )
        assertEquals(
            "package sample\nval mode = \"balanced\"\nval retries = 2\nfun run() = Unit",
            customMerged
        )
    }

    @Test
    fun jgitBuildCommitDagAndBranchAtCommit_workEndToEnd() {
        val repoDir: File = Files.createTempDirectory("nexus_git_graph_test").toFile()
        try {
            val jgit = JGitManager()
            jgit.initRepository(repoDir).getOrThrow()

            File(repoDir, "README.md").writeText("# Init\n")
            jgit.add(repoDir, listOf(".")).getOrThrow()
            jgit.commit(repoDir, "feat: initial commit").getOrThrow()

            jgit.createTag(repoDir, "v0.1.0", "First tag").getOrThrow()

            File(repoDir, "App.kt").writeText("fun main() = Unit\n")
            jgit.add(repoDir, listOf(".")).getOrThrow()
            jgit.commit(repoDir, "feat: add app entrypoint").getOrThrow()

            val dag = EnterpriseGitExtras.buildCommitDag(repoDir, maxCount = 20)
            assertEquals(2, dag.size)
            assertTrue(dag.first().isHead)
            assertTrue(dag.last().tagLabels.contains("v0.1.0"))

            val rootSha = dag.last().fullId
            val branchMsg = jgit.checkoutBranchFromCommit(repoDir, "hotfix-root", rootSha).getOrThrow()
            assertTrue(branchMsg.contains("hotfix-root"))

            val branches = jgit.listBranches(repoDir).getOrThrow()
            assertTrue(branches.any { it.name == "hotfix-root" && it.isCurrent })
        } finally {
            repoDir.deleteRecursively()
        }
    }
}
