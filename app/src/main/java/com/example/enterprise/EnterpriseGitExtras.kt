package com.example.enterprise

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.revwalk.RevCommit
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tier 6: Enterprise DevOps & Extended JGit Capabilities (Features 61–72).
 * Uses pure-Kotlin/JGit APIs (zero shell dependency). Never force-pushes or rewrites history.
 */
data class CommitDagNode(
    val shortId: String,
    val fullId: String,
    val message: String,
    val author: String,
    val lane: Int,
    val parentShortIds: List<String>,
    val hasGpgSignature: Boolean,
    val timestampMs: Long
)

data class BlameLine(val lineNumber: Int, val shortCommit: String, val author: String, val dateLabel: String, val text: String)

data class ReflogItem(val index: Int, val shortId: String, val comment: String, val timestampMs: Long)

data class MergeConflictBlock(val filePath: String, val startLine: Int, val ours: String, val theirs: String)

data class SubmoduleInfo(val name: String, val path: String, val url: String)

object EnterpriseGitExtras {
    /** Feature 61 & 64: Build commit DAG lane layout + GPG signature header inspection. */
    fun buildCommitDag(repoDir: File, maxCount: Int = 30): List<CommitDagNode> = runCatching {
        Git.open(repoDir).use { git ->
            val commits = git.log().setMaxCount(maxCount).call().toList()
            val laneMap = LinkedHashMap<String, Int>()
            val nodes = mutableListOf<CommitDagNode>()
            var nextLane = 0
            commits.forEach { commit: RevCommit ->
                val full = commit.name
                val lane = laneMap.getOrPut(full) { nextLane++ % 6 }
                val parents = commit.parents.map { p ->
                    val pName = p.name
                    if (!laneMap.containsKey(pName)) {
                        laneMap[pName] = if (p == commit.parents.firstOrNull()) lane else nextLane++ % 6
                    }
                    pName.take(7)
                }
                val hasSig = runCatching {
                    val loader = git.repository.open(commit.id)
                    val raw = String(loader.bytes, Charsets.ISO_8859_1)
                    raw.contains("\ngpgsig ") || raw.contains("-----BEGIN PGP SIGNATURE-----")
                }.getOrDefault(false)
                nodes.add(
                    CommitDagNode(
                        shortId = full.take(7),
                        fullId = full,
                        message = commit.shortMessage,
                        author = commit.authorIdent?.name ?: "unknown",
                        lane = lane,
                        parentShortIds = parents,
                        hasGpgSignature = hasSig,
                        timestampMs = commit.commitTime * 1000L
                    )
                )
            }
            nodes
        }
    }.getOrDefault(emptyList())

    /** Feature 67: Per-line JGit blame annotations. */
    fun computeBlame(repoDir: File, relativePath: String, maxLines: Int = 150): List<BlameLine> = runCatching {
        Git.open(repoDir).use { git ->
            val result = git.blame().setFilePath(relativePath).call() ?: return@use emptyList()
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val lines = mutableListOf<BlameLine>()
            val total = minOf(result.resultContents.size(), maxLines)
            for (i in 0 until total) {
                val c = result.getSourceCommit(i)
                val a = result.getSourceAuthor(i)
                lines.add(
                    BlameLine(
                        lineNumber = i + 1,
                        shortCommit = c?.name?.take(7) ?: "-------",
                        author = a?.name?.take(14) ?: "local",
                        dateLabel = a?.`when`?.let { fmt.format(it) } ?: "",
                        text = result.resultContents.getString(i)
                    )
                )
            }
            lines
        }
    }.getOrDefault(emptyList())

    /** Feature 66: Reflog inspector for recovery of recent/dangling HEAD commits. */
    fun inspectReflog(repoDir: File, maxEntries: Int = 25): List<ReflogItem> = runCatching {
        Git.open(repoDir).use { git ->
            git.reflog().call().take(maxEntries).mapIndexed { idx, entry ->
                ReflogItem(
                    index = idx,
                    shortId = entry.newId?.name?.take(7) ?: "-------",
                    comment = entry.comment ?: "",
                    timestampMs = entry.who?.`when`?.time ?: 0L
                )
            }
        }
    }.getOrDefault(emptyList())

    /** Feature 62: Safe cherry-pick (no history rewriting). */
    fun cherryPickCommit(repoDir: File, commitSha: String): Result<String> = runCatching {
        Git.open(repoDir).use { git ->
            val id = git.repository.resolve(commitSha) ?: error("Commit '$commitSha' not found.")
            val res = git.cherryPick().include(id).call()
            when (res.status) {
                org.eclipse.jgit.api.CherryPickResult.CherryPickStatus.OK ->
                    "Cherry-picked ${commitSha.take(7)} cleanly."
                org.eclipse.jgit.api.CherryPickResult.CherryPickStatus.CONFLICTING ->
                    "Cherry-pick resulted in merge conflicts; resolve markers before committing."
                else -> "Cherry-pick status: ${res.status}"
            }
        }
    }

    /** Feature 63: Remote HTTPS pull & push with explicit PAT / basic auth (never force). */
    fun pullRemoteHttps(repoDir: File, username: String, token: String, remoteName: String = "origin"): Result<String> = runCatching {
        Git.open(repoDir).use { git ->
            val cmd = git.pull().setRemote(remoteName)
            if (token.isNotBlank()) {
                cmd.setCredentialsProvider(UsernamePasswordCredentialsProvider(username.ifBlank { "token" }, token))
            }
            val result = cmd.call()
            if (result.isSuccessful) "Pull succeeded (${result.fetchResult?.messages ?: "up to date"})."
            else error("Pull failed: ${result.mergeResult?.mergeStatus ?: "unknown error"}")
        }
    }

    fun pushRemoteHttps(repoDir: File, username: String, token: String, remoteName: String = "origin"): Result<String> = runCatching {
        Git.open(repoDir).use { git ->
            val cmd = git.push().setRemote(remoteName).setForce(false)
            if (token.isNotBlank()) {
                cmd.setCredentialsProvider(UsernamePasswordCredentialsProvider(username.ifBlank { "token" }, token))
            }
            val updates = cmd.call().flatMap { it.remoteUpdates }
            if (updates.isEmpty()) "Everything up to date."
            else updates.joinToString("\n") { "${it.remoteName}: ${it.status}" }
        }
    }

    fun listRemotes(repoDir: File): List<Pair<String, String>> = runCatching {
        Git.open(repoDir).use { git ->
            git.remoteList().call().map { r ->
                r.name to (r.urIs.firstOrNull()?.toString().orEmpty())
            }
        }
    }.getOrDefault(emptyList())

    /** Feature 68: Parse .gitmodules definitions. */
    fun listSubmodules(repoDir: File): List<SubmoduleInfo> {
        val file = File(repoDir, ".gitmodules")
        if (!file.exists()) return emptyList()
        val list = mutableListOf<SubmoduleInfo>()
        var currentName = ""
        var currentPath = ""
        var currentUrl = ""
        fun flush() {
            if (currentName.isNotEmpty() && currentPath.isNotEmpty()) {
                list.add(SubmoduleInfo(currentName, currentPath, currentUrl))
            }
            currentName = ""; currentPath = ""; currentUrl = ""
        }
        file.readLines().forEach { line ->
            val t = line.trim()
            if (t.startsWith("[submodule")) {
                flush()
                currentName = t.substringAfter("\"").substringBeforeLast("\"")
            } else if (t.startsWith("path")) {
                currentPath = t.substringAfter("=").trim()
            } else if (t.startsWith("url")) {
                currentUrl = t.substringAfter("=").trim()
            }
        }
        flush()
        return list
    }

    /** Feature 69: Merge conflict marker parser. */
    fun extractMergeConflicts(content: String, filePath: String): List<MergeConflictBlock> {
        val lines = content.lines()
        val blocks = mutableListOf<MergeConflictBlock>()
        var i = 0
        while (i < lines.size) {
            if (lines[i].startsWith("<<<<<<<")) {
                val start = i + 1
                val ours = mutableListOf<String>()
                val theirs = mutableListOf<String>()
                var inTheirs = false
                i++
                while (i < lines.size && !lines[i].startsWith(">>>>>>>")) {
                    if (lines[i].startsWith("=======")) inTheirs = true
                    else if (inTheirs) theirs.add(lines[i])
                    else ours.add(lines[i])
                    i++
                }
                blocks.add(MergeConflictBlock(filePath, start, ours.joinToString("\n"), theirs.joinToString("\n")))
            }
            i++
        }
        return blocks
    }

    enum class ConflictResolution { OURS, THEIRS, BOTH }

    /** Resolve the Nth conflict marker block inside file content cleanly. */
    fun resolveMergeConflictBlock(
        content: String,
        targetBlockIndex: Int,
        resolution: ConflictResolution
    ): String {
        val lines = content.lines()
        val out = mutableListOf<String>()
        var i = 0
        var blockIdx = 0
        while (i < lines.size) {
            if (lines[i].startsWith("<<<<<<<")) {
                val ours = mutableListOf<String>()
                val theirs = mutableListOf<String>()
                val raw = mutableListOf(lines[i])
                var inTheirs = false
                i++
                while (i < lines.size && !lines[i].startsWith(">>>>>>>")) {
                    raw.add(lines[i])
                    if (lines[i].startsWith("=======")) inTheirs = true
                    else if (inTheirs) theirs.add(lines[i])
                    else ours.add(lines[i])
                    i++
                }
                if (i < lines.size) raw.add(lines[i])
                if (blockIdx == targetBlockIndex) {
                    when (resolution) {
                        ConflictResolution.OURS -> out.addAll(ours)
                        ConflictResolution.THEIRS -> out.addAll(theirs)
                        ConflictResolution.BOTH -> {
                            out.addAll(ours)
                            out.addAll(theirs)
                        }
                    }
                } else {
                    out.addAll(raw)
                }
                blockIdx++
            } else {
                out.add(lines[i])
            }
            i++
        }
        return out.joinToString("\n")
    }

    /** Scan repository working tree for files containing Git conflict markers. */
    fun scanWorkspaceConflicts(repoDir: File, maxFiles: Int = 80): List<MergeConflictBlock> {
        val skip = setOf(".git", "build", ".gradle", "node_modules")
        val results = mutableListOf<MergeConflictBlock>()
        repoDir.walkTopDown()
            .onEnter { it.name !in skip }
            .filter { it.isFile && it.length() <= 300_000L }
            .take(maxFiles)
            .forEach { file ->
                val text = runCatching { file.readText() }.getOrNull() ?: return@forEach
                if (text.contains("<<<<<<<") && text.contains("=======") && text.contains(">>>>>>>")) {
                    val rel = file.relativeTo(repoDir).path.replace('\\', '/')
                    results.addAll(extractMergeConflicts(text, rel))
                }
            }
        return results
    }

    /** Feature 70: Conventional-commit release note & changelog generator. */
    fun generateReleaseNotes(repoDir: File, versionLabel: String = "Unreleased", maxCommits: Int = 50): String {
        val nodes = buildCommitDag(repoDir, maxCommits)
        if (nodes.isEmpty()) return "# $versionLabel\n\nNo commits found."
        val features = nodes.filter { it.message.startsWith("feat", ignoreCase = true) }
        val fixes = nodes.filter { it.message.startsWith("fix", ignoreCase = true) }
        val other = nodes.filterNot { it in features || it in fixes }
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return buildString {
            appendLine("# Release $versionLabel ($dateStr)")
            if (features.isNotEmpty()) {
                appendLine("\n## Features")
                features.forEach { appendLine("- ${it.message} (`${it.shortId}`)") }
            }
            if (fixes.isNotEmpty()) {
                appendLine("\n## Fixes")
                fixes.forEach { appendLine("- ${it.message} (`${it.shortId}`)") }
            }
            if (other.isNotEmpty()) {
                appendLine("\n## Maintenance & Other")
                other.take(20).forEach { appendLine("- ${it.message} (`${it.shortId}`)") }
            }
        }
    }

    /** Feature 71: Inspect .git/worktrees metadata. */
    fun listWorktrees(repoDir: File): List<String> {
        val wtDir = File(repoDir, ".git/worktrees")
        if (!wtDir.exists() || !wtDir.isDirectory) return listOf("main (active)")
        val names = wtDir.listFiles()?.filter { it.isDirectory }?.map { it.name }.orEmpty()
        return listOf("main (active)") + names
    }

    /** Feature 72: Offline conventional-commit heuristic enhancer. */
    fun enhanceCommitMessage(changedPaths: List<String>, rawHint: String = ""): String {
        if (rawHint.isNotBlank() && Regex("""^(feat|fix|docs|refactor|test|chore|perf|sec)(\(.+\))?:""").containsMatchIn(rawHint.trim())) {
            return rawHint.trim()
        }
        val prefix = when {
            changedPaths.all { it.endsWith(".md") } -> "docs"
            changedPaths.any { it.contains("test", ignoreCase = true) } -> "test"
            rawHint.contains("fix", ignoreCase = true) || rawHint.contains("bug", ignoreCase = true) -> "fix"
            rawHint.contains("refactor", ignoreCase = true) -> "refactor"
            rawHint.contains("security", ignoreCase = true) || rawHint.contains("audit", ignoreCase = true) -> "sec"
            else -> "feat"
        }
        val scope = changedPaths.firstOrNull()?.substringAfterLast('/')?.substringBeforeLast('.')?.lowercase()?.take(16)
        val body = rawHint.trim().ifEmpty { "update ${changedPaths.size} file(s)" }
        return if (!scope.isNullOrBlank()) "$prefix($scope): $body" else "$prefix: $body"
    }
}
