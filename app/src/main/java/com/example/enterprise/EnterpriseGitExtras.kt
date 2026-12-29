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
    val timestampMs: Long,
    val parentFullIds: List<String> = emptyList(),
    val branchLabels: List<String> = emptyList(),
    val tagLabels: List<String> = emptyList(),
    val isHead: Boolean = false
)

data class GraphRowTopology(
    val commitLane: Int,
    val passingTopLanes: List<Int>,
    val passingBottomLanes: List<Int>,
    val incomingFromLanes: List<Int>,
    val outgoingToLanes: List<Int>,
    val maxLaneInWindow: Int
)

data class BlameLine(val lineNumber: Int, val shortCommit: String, val author: String, val dateLabel: String, val text: String)

data class ReflogItem(val index: Int, val shortId: String, val comment: String, val timestampMs: Long)

data class MergeConflictBlock(
    val filePath: String,
    val startLine: Int,
    val ours: String,
    val theirs: String,
    val base: String = "",
    val oursLabel: String = "HEAD",
    val theirsLabel: String = "Incoming",
    val endLine: Int = startLine
)

data class SubmoduleInfo(val name: String, val path: String, val url: String)

object EnterpriseGitExtras {
    /** Feature 61 & 64: Multi-branch commit DAG lane layout + branch/tag refs + GPG inspection. */
    fun buildCommitDag(repoDir: File, maxCount: Int = 40): List<CommitDagNode> = runCatching {
        Git.open(repoDir).use { git ->
            val repo = git.repository
            val headId = runCatching { repo.resolve(org.eclipse.jgit.lib.Constants.HEAD)?.name }.getOrNull()

            val branchByCommit = LinkedHashMap<String, MutableList<String>>()
            runCatching {
                git.branchList()
                    .setListMode(org.eclipse.jgit.api.ListBranchCommand.ListMode.ALL)
                    .call()
                    .forEach { ref ->
                        val targetId = (repo.refDatabase.peel(ref).peeledObjectId ?: ref.objectId)?.name ?: return@forEach
                        val shortRef = ref.name
                            .removePrefix("refs/heads/")
                            .removePrefix("refs/remotes/")
                        if (shortRef != "HEAD") {
                            branchByCommit.getOrPut(targetId) { mutableListOf() }.add(shortRef)
                        }
                    }
            }

            val tagByCommit = LinkedHashMap<String, MutableList<String>>()
            runCatching {
                git.tagList().call().forEach { ref ->
                    val targetId = (repo.refDatabase.peel(ref).peeledObjectId ?: ref.objectId)?.name ?: return@forEach
                    tagByCommit.getOrPut(targetId) { mutableListOf() }.add(ref.name.removePrefix("refs/tags/"))
                }
            }

            val commits: List<RevCommit> = runCatching {
                git.log().all().setMaxCount(maxCount).call().toList()
            }.getOrElse {
                runCatching { git.log().setMaxCount(maxCount).call().toList() }.getOrDefault(emptyList())
            }.sortedByDescending { it.commitTime }

            val rawInputs = commits.map { commit ->
                val full = commit.name
                val hasSig = runCatching {
                    val loader = repo.open(commit.id)
                    val raw = String(loader.bytes, Charsets.ISO_8859_1)
                    raw.contains("\ngpgsig ") || raw.contains("-----BEGIN PGP SIGNATURE-----")
                }.getOrDefault(false)
                Triple(commit, hasSig, full == headId)
            }

            val laneAssignments = allocateCommitLanes(
                rawInputs.map { (c, _, _) -> c.name to c.parents.map { it.name } }
            )

            rawInputs.mapIndexed { idx, (commit, hasSig, isHead) ->
                val full = commit.name
                CommitDagNode(
                    shortId = full.take(7),
                    fullId = full,
                    message = commit.shortMessage,
                    author = commit.authorIdent?.name ?: "unknown",
                    lane = laneAssignments.getOrElse(idx) { 0 },
                    parentShortIds = commit.parents.map { it.name.take(7) },
                    hasGpgSignature = hasSig,
                    timestampMs = commit.commitTime * 1000L,
                    parentFullIds = commit.parents.map { it.name },
                    branchLabels = branchByCommit[full]?.distinct().orEmpty(),
                    tagLabels = tagByCommit[full]?.distinct().orEmpty(),
                    isHead = isHead
                )
            }
        }
    }.getOrDefault(emptyList())

    /** Pure-Kotlin deterministic lane allocator for parent-child commit DAG graphs. */
    fun allocateCommitLanes(commitsWithParents: List<Pair<String, List<String>>>): List<Int> {
        val activeLanes = mutableListOf<String?>()
        return commitsWithParents.map { (commitId, parents) ->
            val existingIdx = activeLanes.indexOf(commitId)
            val lane = if (existingIdx >= 0) {
                existingIdx
            } else {
                val emptySlot = activeLanes.indexOfFirst { it == null }
                if (emptySlot >= 0) {
                    activeLanes[emptySlot] = commitId
                    emptySlot
                } else {
                    activeLanes.add(commitId)
                    activeLanes.lastIndex
                }
            }

            // Replace current commit slot with first parent (or clear if root commit)
            val primaryParent = parents.firstOrNull()
            if (primaryParent != null) {
                val dupIdx = activeLanes.indexOf(primaryParent)
                if (dupIdx >= 0 && dupIdx != lane) {
                    if (dupIdx < lane) {
                        // Side branch converging back onto lower primary trunk lane
                        activeLanes[lane] = null
                    } else {
                        // Keep trunk anchored on the lower lane index
                        activeLanes[dupIdx] = null
                        activeLanes[lane] = primaryParent
                    }
                } else {
                    activeLanes[lane] = primaryParent
                }
            } else {
                activeLanes[lane] = null
            }

            // Allocate lanes for secondary (merge) parents
            parents.drop(1).forEach { mergeParent ->
                if (!activeLanes.contains(mergeParent)) {
                    val freeSlot = activeLanes.indexOfFirst { it == null }
                    if (freeSlot >= 0) activeLanes[freeSlot] = mergeParent
                    else activeLanes.add(mergeParent)
                }
            }

            while (activeLanes.isNotEmpty() && activeLanes.last() == null) {
                activeLanes.removeAt(activeLanes.lastIndex)
            }
            lane.coerceAtMost(5)
        }
    }

    /** Pure-Kotlin row-by-row Bezier rail topology for seamless Graph Canvas rendering. */
    fun computeGraphRowTopologies(nodes: List<CommitDagNode>): List<GraphRowTopology> {
        if (nodes.isEmpty()) return emptyList()
        val indexByFull = nodes.mapIndexed { idx, n -> n.fullId to idx }.toMap()
        val indexByShort = nodes.mapIndexed { idx, n -> n.shortId to idx }.toMap()
        val laneByIdx = nodes.map { it.lane.coerceIn(0, 5) }

        val edges = mutableListOf<Triple<Int, Int, Int>>() // (childIdx, parentIdx, childLane)
        nodes.forEachIndexed { childIdx, node ->
            val parentTargets = if (node.parentFullIds.isNotEmpty()) {
                node.parentFullIds.mapNotNull { indexByFull[it] }
            } else {
                node.parentShortIds.mapNotNull { indexByShort[it] }
            }
            parentTargets.forEach { pIdx ->
                if (pIdx > childIdx) {
                    edges.add(Triple(childIdx, pIdx, laneByIdx[childIdx]))
                }
            }
        }

        val maxLaneOverall = (laneByIdx.maxOrNull() ?: 0).coerceAtMost(5)
        return nodes.indices.map { rowIdx ->
            val myLane = laneByIdx[rowIdx]
            val incomingLanes = edges
                .filter { (_, pIdx, _) -> pIdx == rowIdx }
                .map { (cIdx, _, _) -> laneByIdx[cIdx] }
                .distinct()
            val outgoingLanes = edges
                .filter { (cIdx, _, _) -> cIdx == rowIdx }
                .map { (_, pIdx, _) -> laneByIdx[pIdx] }
                .distinct()
            val passingTop = edges
                .filter { (cIdx, pIdx, _) -> cIdx < rowIdx && pIdx > rowIdx }
                .map { (_, _, cLane) -> cLane }
                .distinct()
            val passingBottom = edges
                .filter { (cIdx, pIdx, _) -> cIdx < rowIdx && pIdx > rowIdx }
                .map { (cIdx, pIdx, _) -> if (pIdx == rowIdx + 1) laneByIdx[pIdx] else laneByIdx[cIdx] }
                .distinct()
            GraphRowTopology(
                commitLane = myLane,
                passingTopLanes = passingTop,
                passingBottomLanes = passingBottom,
                incomingFromLanes = incomingLanes,
                outgoingToLanes = outgoingLanes,
                maxLaneInWindow = maxLaneOverall
            )
        }
    }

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

    /** Feature 69: Merge conflict marker parser (supports standard and diff3 base sections). */
    fun extractMergeConflicts(content: String, filePath: String): List<MergeConflictBlock> {
        val lines = content.lines()
        val blocks = mutableListOf<MergeConflictBlock>()
        var i = 0
        while (i < lines.size) {
            if (lines[i].startsWith("<<<<<<<")) {
                val start = i + 1
                val oursLabel = lines[i].removePrefix("<<<<<<<").trim().ifBlank { "HEAD" }
                val ours = mutableListOf<String>()
                val base = mutableListOf<String>()
                val theirs = mutableListOf<String>()
                var section = 0 // 0=ours, 1=base, 2=theirs
                var theirsLabel = "Incoming"
                i++
                while (i < lines.size && !lines[i].startsWith(">>>>>>>")) {
                    when {
                        lines[i].startsWith("|||||||") -> section = 1
                        lines[i].startsWith("=======") -> section = 2
                        section == 0 -> ours.add(lines[i])
                        section == 1 -> base.add(lines[i])
                        else -> theirs.add(lines[i])
                    }
                    i++
                }
                if (i < lines.size && lines[i].startsWith(">>>>>>>")) {
                    theirsLabel = lines[i].removePrefix(">>>>>>>").trim().ifBlank { "Incoming" }
                }
                val endLine = (i + 1).coerceAtLeast(start)
                blocks.add(
                    MergeConflictBlock(
                        filePath = filePath,
                        startLine = start,
                        ours = ours.joinToString("\n"),
                        theirs = theirs.joinToString("\n"),
                        base = base.joinToString("\n"),
                        oursLabel = oursLabel,
                        theirsLabel = theirsLabel,
                        endLine = endLine
                    )
                )
            }
            i++
        }
        return blocks
    }

    enum class ConflictResolution { OURS, THEIRS, BOTH, THEIRS_THEN_OURS }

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
                var section = 0
                i++
                while (i < lines.size && !lines[i].startsWith(">>>>>>>")) {
                    raw.add(lines[i])
                    when {
                        lines[i].startsWith("|||||||") -> section = 1
                        lines[i].startsWith("=======") -> section = 2
                        section == 0 -> ours.add(lines[i])
                        section == 2 -> theirs.add(lines[i])
                    }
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
                        ConflictResolution.THEIRS_THEN_OURS -> {
                            out.addAll(theirs)
                            out.addAll(ours)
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

    /** Resolve the Nth conflict marker block using custom edited text. */
    fun resolveMergeConflictCustom(
        content: String,
        targetBlockIndex: Int,
        customReplacement: String
    ): String {
        val lines = content.lines()
        val out = mutableListOf<String>()
        var i = 0
        var blockIdx = 0
        while (i < lines.size) {
            if (lines[i].startsWith("<<<<<<<")) {
                val raw = mutableListOf(lines[i])
                i++
                while (i < lines.size && !lines[i].startsWith(">>>>>>>")) {
                    raw.add(lines[i])
                    i++
                }
                if (i < lines.size) raw.add(lines[i])
                if (blockIdx == targetBlockIndex) {
                    if (customReplacement.isNotEmpty()) {
                        out.addAll(customReplacement.lines())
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
