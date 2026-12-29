package com.example.core.tools

import com.example.core.model.GitBranchInfo
import com.example.core.model.GitCommitInfo
import com.example.core.model.GitStatusSummary
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.MergeResult
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.diff.HistogramDiff
import org.eclipse.jgit.diff.RawText
import org.eclipse.jgit.diff.RawTextComparator
import org.eclipse.jgit.lib.BranchTrackingStatus
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.RepositoryState
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.transport.URIish
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import org.eclipse.jgit.treewalk.AbstractTreeIterator
import org.eclipse.jgit.treewalk.CanonicalTreeParser
import org.eclipse.jgit.treewalk.TreeWalk
import java.io.ByteArrayOutputStream
import java.io.File

enum class GutterDiffKind {
    ADDED,
    MODIFIED
}

data class GitRemoteSyncResult(
    val action: String,
    val branch: String,
    val summary: String,
    val conflicts: List<String> = emptyList()
)

data class GitStashInfo(
    val ref: String,
    val name: String,
    val message: String,
    val timestampMs: Long
)

data class GitTagInfo(
    val name: String,
    val targetShortId: String
)

data class GitCommitDetail(
    val info: GitCommitInfo,
    val changedFiles: List<String>,
    val diffText: String
)

/**
 * Pure-JVM Git operations via Eclipse JGit (never shells out).
 * Supports init, clone (user-initiated HTTPS), status, diff, log, commit details,
 * stage, unstage, discard, commit, branches, checkout, safe merge, stash, and tags.
 * Never performs force pushes or history rewriting.
 */
class JGitManager {

    fun isRepository(rootDir: File): Boolean = File(rootDir, ".git").exists()

    fun initRepository(rootDir: File): Result<String> = runCatching {
        Git.init().setDirectory(rootDir).call().use {
            "Initialized Git repository in ${rootDir.name}."
        }
    }

    fun cloneRepository(remoteUrl: String, destDir: File): Result<String> = runCatching {
        val clean = remoteUrl.trim()
        require(clean.startsWith("https://")) {
            "Only HTTPS repository URLs are allowed for cloning."
        }
        destDir.mkdirs()
        Git.cloneRepository()
            .setURI(clean)
            .setDirectory(destDir)
            .setTimeout(30)
            .call()
            .use { git ->
                val branch = runCatching { git.repository.branch ?: "main" }.getOrDefault("main")
                "Cloned $clean (branch: $branch)."
            }
    }

    fun status(rootDir: File): Result<GitStatusSummary> = runCatching {
        Git.open(rootDir).use { git ->
            val st = git.status().call()
            val branch = runCatching { git.repository.branch ?: "HEAD" }.getOrDefault("HEAD")
            val diffText = runCatching { computeDiff(git) }.getOrDefault("")
            GitStatusSummary(
                branch = branch,
                isClean = st.isClean,
                staged = (st.added + st.changed + st.removed).sorted(),
                modified = st.modified.sorted(),
                untracked = st.untracked.sorted(),
                deleted = st.missing.sorted(),
                diffText = diffText
            )
        }
    }

    fun diff(rootDir: File): Result<String> = runCatching {
        Git.open(rootDir).use { git -> computeDiff(git) }
    }

    private fun computeDiff(git: Git): String {
        val out = ByteArrayOutputStream()
        val entries = git.diff().setOutputStream(out).call()
        if (entries.isEmpty()) {
            val repo = git.repository
            val headId = repo.resolve(Constants.HEAD) ?: return "(No uncommitted changes)"
            RevWalk(repo).use { revWalk ->
                val tree = revWalk.parseCommit(headId).tree
                val oldIter: AbstractTreeIterator = repo.newObjectReader().use { reader ->
                    CanonicalTreeParser().apply { reset(reader, tree.id) }
                }
                DiffFormatter(out).use { df ->
                    df.setRepository(repo)
                    git.diff().setOldTree(oldIter).setCached(true).setOutputStream(out).call()
                }
            }
        }
        return out.toString(Charsets.UTF_8.name()).ifBlank { "(No uncommitted changes)" }
    }

    fun log(rootDir: File, maxCount: Int = 30): Result<List<GitCommitInfo>> = runCatching {
        Git.open(rootDir).use { git ->
            val head = git.repository.resolve(Constants.HEAD) ?: return@runCatching emptyList()
            git.log().add(head).setMaxCount(maxCount.coerceIn(1, 200)).call().map { c ->
                GitCommitInfo(
                    shortId = c.name.take(7),
                    fullId = c.name,
                    author = c.authorIdent?.name ?: "Unknown",
                    message = c.fullMessage.trim(),
                    timestampMs = c.commitTime.toLong() * 1000L
                )
            }
        }
    }

    fun commitDetail(rootDir: File, commitId: String): Result<GitCommitDetail> = runCatching {
        Git.open(rootDir).use { git ->
            val repo = git.repository
            val objId = repo.resolve(commitId) ?: throw IllegalArgumentException("Commit not found: $commitId")
            RevWalk(repo).use { rw ->
                val commit = rw.parseCommit(objId)
                val info = GitCommitInfo(
                    shortId = commit.name.take(7),
                    fullId = commit.name,
                    author = commit.authorIdent?.name ?: "Unknown",
                    message = commit.fullMessage.trim(),
                    timestampMs = commit.commitTime.toLong() * 1000L
                )
                val out = ByteArrayOutputStream()
                val files = mutableListOf<String>()
                DiffFormatter(out).use { df ->
                    df.setRepository(repo)
                    val newTree = commit.tree
                    val diffs = if (commit.parentCount > 0) {
                        val parent = rw.parseCommit(commit.getParent(0).id)
                        df.scan(parent.tree, newTree)
                    } else {
                        df.scan(null, newTree)
                    }
                    diffs.forEach { d ->
                        files.add(if (d.newPath != "/dev/null") d.newPath else d.oldPath)
                        df.format(d)
                    }
                }
                GitCommitDetail(
                    info = info,
                    changedFiles = files.distinct(),
                    diffText = out.toString(Charsets.UTF_8.name()).take(32_000)
                )
            }
        }
    }

    fun add(rootDir: File, paths: List<String>): Result<String> = runCatching {
        Git.open(rootDir).use { git ->
            val cmd = git.add()
            if (paths.isEmpty() || paths.contains(".")) {
                cmd.addFilepattern(".")
            } else {
                paths.forEach { cmd.addFilepattern(it.trimStart('/')) }
            }
            cmd.call()
            "Staged ${if (paths.isEmpty() || paths.contains(".")) "all files" else paths.joinToString(", ")}."
        }
    }

    fun unstage(rootDir: File, paths: List<String>): Result<String> = runCatching {
        Git.open(rootDir).use { git ->
            val head = git.repository.resolve(Constants.HEAD)
            if (head == null) {
                val rm = git.rm().setCached(true)
                paths.forEach { rm.addFilepattern(it.trimStart('/')) }
                rm.call()
            } else {
                val reset = git.reset().setRef(Constants.HEAD)
                paths.forEach { reset.addPath(it.trimStart('/')) }
                reset.call()
            }
            "Unstaged ${paths.joinToString(", ")}."
        }
    }

    fun discardChanges(rootDir: File, path: String): Result<String> = runCatching {
        Git.open(rootDir).use { git ->
            val head = git.repository.resolve(Constants.HEAD)
                ?: throw IllegalStateException("Cannot discard before the first commit.")
            git.checkout().setStartPoint(head.name).addPath(path.trimStart('/')).call()
            "Discarded local changes in $path."
        }
    }

    fun commit(
        rootDir: File,
        message: String,
        authorName: String = "Nexus Code",
        authorEmail: String = "local@nexus.dev"
    ): Result<String> = runCatching {
        require(message.isNotBlank()) { "Commit message cannot be empty." }
        Git.open(rootDir).use { git ->
            val rev = git.commit()
                .setMessage(message)
                .setAuthor(authorName, authorEmail)
                .setCommitter(authorName, authorEmail)
                .call()
            "Committed ${rev.name.take(7)}: ${message.lines().first()}"
        }
    }

    fun listBranches(rootDir: File): Result<List<GitBranchInfo>> = runCatching {
        Git.open(rootDir).use { git ->
            val current = runCatching { git.repository.branch }.getOrNull()
            git.branchList().call().map { ref ->
                val shortName = ref.name.removePrefix("refs/heads/")
                GitBranchInfo(name = shortName, isCurrent = shortName == current)
            }
        }
    }

    fun checkoutBranch(rootDir: File, name: String, create: Boolean): Result<String> = runCatching {
        require(name.isNotBlank() && !name.contains("..") && !name.startsWith("-")) {
            "Invalid branch name: $name"
        }
        Git.open(rootDir).use { git ->
            git.checkout().setName(name).setCreateBranch(create).call()
            if (create) "Created and switched to branch '$name'." else "Switched to branch '$name'."
        }
    }

    fun checkoutBranchFromCommit(rootDir: File, name: String, startCommitId: String): Result<String> = runCatching {
        require(name.isNotBlank() && !name.contains("..") && !name.startsWith("-")) {
            "Invalid branch name: $name"
        }
        require(startCommitId.isNotBlank()) { "Start commit cannot be empty." }
        Git.open(rootDir).use { git ->
            git.checkout()
                .setCreateBranch(true)
                .setName(name)
                .setStartPoint(startCommitId)
                .call()
            "Created & checked out '$name' at ${startCommitId.take(7)}."
        }
    }

    fun mergeBranch(rootDir: File, branchName: String): Result<String> = runCatching {
        require(branchName.isNotBlank() && !branchName.contains("..")) { "Invalid branch name." }
        Git.open(rootDir).use { git ->
            val target = git.repository.resolve("refs/heads/$branchName")
                ?: throw IllegalArgumentException("Branch '$branchName' not found.")
            val res = git.merge().include(target).setCommit(true).call()
            "Merge result: ${res.mergeStatus.name}"
        }
    }

    fun stashCreate(rootDir: File, message: String = "Anvil stash"): Result<String> = runCatching {
        Git.open(rootDir).use { git ->
            val created = git.stashCreate().setWorkingDirectoryMessage(message).setIncludeUntracked(true).call()
            if (created == null) "Nothing to stash." else "Saved stash ${created.name.take(7)}: $message"
        }
    }

    fun stashList(rootDir: File): Result<List<GitStashInfo>> = runCatching {
        Git.open(rootDir).use { git ->
            git.stashList().call().mapIndexed { idx, c ->
                GitStashInfo(
                    ref = "stash@{$idx}",
                    name = c.name.take(7),
                    message = c.fullMessage.trim(),
                    timestampMs = c.commitTime.toLong() * 1000L
                )
            }
        }
    }

    fun stashApply(rootDir: File, stashRef: String, dropAfter: Boolean = false): Result<String> = runCatching {
        Git.open(rootDir).use { git ->
            git.stashApply().setStashRef(stashRef).call()
            if (dropAfter) {
                val idx = stashRef.removePrefix("stash@{").removeSuffix("}").toIntOrNull()
                if (idx != null) git.stashDrop().setStashRef(idx).call()
            }
            if (dropAfter) "Popped $stashRef." else "Applied $stashRef."
        }
    }

    fun stashDrop(rootDir: File, stashRef: String): Result<String> = runCatching {
        Git.open(rootDir).use { git ->
            val idx = stashRef.removePrefix("stash@{").removeSuffix("}").toIntOrNull()
                ?: throw IllegalArgumentException("Invalid stash ref: $stashRef")
            git.stashDrop().setStashRef(idx).call()
            "Dropped $stashRef."
        }
    }

    fun listTags(rootDir: File): Result<List<GitTagInfo>> = runCatching {
        Git.open(rootDir).use { git ->
            git.tagList().call().map { ref ->
                GitTagInfo(
                    name = ref.name.removePrefix("refs/tags/"),
                    targetShortId = ref.objectId?.name?.take(7).orEmpty()
                )
            }.sortedBy { it.name }
        }
    }

    fun createTag(rootDir: File, name: String, message: String = ""): Result<String> = runCatching {
        require(name.isNotBlank() && !name.contains(" ") && !name.contains("..")) { "Invalid tag name." }
        Git.open(rootDir).use { git ->
            git.tag().setName(name).setMessage(message.ifBlank { name }).setAnnotated(message.isNotBlank()).call()
            "Created tag '$name'."
        }
    }

    /** Exact staged-only diff (index vs HEAD, or empty tree vs index before first commit). */
    fun stagedDiff(rootDir: File): Result<String> = runCatching {
        Git.open(rootDir).use { git ->
            val repo = git.repository
            val out = ByteArrayOutputStream()
            val headId = repo.resolve(Constants.HEAD)
            val oldIter: AbstractTreeIterator = if (headId != null) {
                RevWalk(repo).use { revWalk ->
                    val tree = revWalk.parseCommit(headId).tree
                    repo.newObjectReader().use { reader ->
                        CanonicalTreeParser().apply { reset(reader, tree.id) }
                    }
                }
            } else {
                org.eclipse.jgit.treewalk.EmptyTreeIterator()
            }
            DiffFormatter(out).use { df ->
                df.setRepository(repo)
                git.diff().setOldTree(oldIter).setCached(true).setOutputStream(out).call()
            }
            out.toString(Charsets.UTF_8.name()).ifBlank { "(No staged changes)" }
        }
    }

    /** Line-level diff markers comparing working file against HEAD commit for editor gutter hints. */
    fun lineDiffMarkers(rootDir: File, relativePath: String): Map<Int, GutterDiffKind> = runCatching {
        val cleanPath = relativePath.replace('\\', '/').trimStart('/')
        val workFile = File(rootDir, cleanPath)
        if (!workFile.exists() || !workFile.isFile || workFile.length() > 512_000L) {
            return@runCatching emptyMap()
        }
        val workingBytes = workFile.readBytes()
        Git.open(rootDir).use { git ->
            val repo = git.repository
            val headId = repo.resolve(Constants.HEAD)
            if (headId == null) {
                val lineCount = workingBytes.toString(Charsets.UTF_8).lines().size
                return@runCatching (1..lineCount).associateWith { GutterDiffKind.ADDED }
            }
            val headBytes = RevWalk(repo).use { rw ->
                val tree = rw.parseCommit(headId).tree
                TreeWalk.forPath(repo, cleanPath, tree)?.use { tw ->
                    val objId = tw.getObjectId(0)
                    repo.open(objId).bytes
                }
            }
            if (headBytes == null) {
                val lineCount = workingBytes.toString(Charsets.UTF_8).lines().size
                return@runCatching (1..lineCount).associateWith { GutterDiffKind.ADDED }
            }
            val oldText = RawText(headBytes)
            val newText = RawText(workingBytes)
            val edits = HistogramDiff().diff(RawTextComparator.DEFAULT, oldText, newText)
            val markers = LinkedHashMap<Int, GutterDiffKind>()
            edits.forEach { edit ->
                if (edit.endB > edit.beginB) {
                    val kind = if (edit.endA == edit.beginA) GutterDiffKind.ADDED else GutterDiffKind.MODIFIED
                    for (idx in edit.beginB until edit.endB) {
                        markers[idx + 1] = kind
                    }
                }
            }
            markers
        }
    }.getOrDefault(emptyMap())

    fun getOriginRemoteUrl(rootDir: File, remoteName: String = "origin"): String = runCatching {
        Git.open(rootDir).use { git ->
            git.remoteList().call()
                .firstOrNull { it.name == remoteName }
                ?.urIs?.firstOrNull()?.toString().orEmpty()
        }
    }.getOrDefault("")

    fun setOriginRemoteUrl(rootDir: File, httpsUrl: String, remoteName: String = "origin"): Result<String> = runCatching {
        val clean = httpsUrl.trim()
        require(clean.startsWith("https://")) {
            "Remote URL must use HTTPS for security."
        }
        Git.open(rootDir).use { git ->
            val existing = git.remoteList().call().any { it.name == remoteName }
            if (existing) {
                git.remoteSetUrl().setRemoteName(remoteName).setRemoteUri(URIish(clean)).call()
            } else {
                git.remoteAdd().setName(remoteName).setUri(URIish(clean)).call()
            }
            "Configured $remoteName remote → $clean"
        }
    }

    fun aheadBehindCounts(rootDir: File, remoteName: String = "origin"): Pair<Int, Int> = runCatching {
        Git.open(rootDir).use { git ->
            val repo = git.repository
            val branch = repo.branch ?: return@use 0 to 0
            val tracking = BranchTrackingStatus.of(repo, branch)
            if (tracking != null) {
                return@use tracking.aheadCount to tracking.behindCount
            }
            val localId = repo.resolve("refs/heads/$branch") ?: return@use 0 to 0
            val remoteId = repo.resolve("refs/remotes/$remoteName/$branch") ?: return@use 0 to 0
            RevWalk(repo).use { rw ->
                val localCommit = rw.parseCommit(localId)
                val remoteCommit = rw.parseCommit(remoteId)
                val ahead = org.eclipse.jgit.revwalk.RevWalkUtils.count(rw, localCommit, remoteCommit)
                val behind = org.eclipse.jgit.revwalk.RevWalkUtils.count(rw, remoteCommit, localCommit)
                ahead to behind
            }
        }
    }.getOrDefault(0 to 0)

    fun isMergingState(rootDir: File): Boolean = runCatching {
        Git.open(rootDir).use { git ->
            val st = git.repository.repositoryState
            st == RepositoryState.MERGING || st == RepositoryState.MERGING_RESOLVED ||
                st == RepositoryState.CHERRY_PICKING || st == RepositoryState.CHERRY_PICKING_RESOLVED
        }
    }.getOrDefault(false)

    fun fetchRemote(
        rootDir: File,
        username: String,
        token: String,
        remoteName: String = "origin"
    ): Result<String> = runCatching {
        Git.open(rootDir).use { git ->
            val remoteUrl = getOriginRemoteUrl(rootDir, remoteName)
            require(remoteUrl.startsWith("https://")) {
                "Configure an HTTPS remote URL first (current: '${remoteUrl.ifBlank { "none" }}')."
            }
            val cmd = git.fetch().setRemote(remoteName).setTimeout(30)
            if (token.isNotBlank()) {
                cmd.setCredentialsProvider(UsernamePasswordCredentialsProvider(username.ifBlank { "x-access-token" }, token))
            }
            val res = cmd.call()
            val updatedRefs = res.trackingRefUpdates.size
            "Fetched $remoteName ($updatedRefs ref update(s))."
        }
    }

    fun pullAndAutoMerge(
        rootDir: File,
        username: String,
        token: String,
        remoteName: String = "origin"
    ): Result<GitRemoteSyncResult> = runCatching {
        Git.open(rootDir).use { git ->
            val remoteUrl = getOriginRemoteUrl(rootDir, remoteName)
            require(remoteUrl.startsWith("https://")) {
                "Configure an HTTPS remote URL first."
            }
            val branch = runCatching { git.repository.branch ?: "main" }.getOrDefault("main")
            val creds = if (token.isNotBlank()) {
                UsernamePasswordCredentialsProvider(username.ifBlank { "x-access-token" }, token)
            } else null

            val fetchCmd = git.fetch().setRemote(remoteName).setTimeout(30)
            if (creds != null) fetchCmd.setCredentialsProvider(creds)
            fetchCmd.call()

            val trackingRef = git.repository.resolve("refs/remotes/$remoteName/$branch")
                ?: git.repository.resolve("refs/remotes/$remoteName/main")
                ?: git.repository.resolve("refs/remotes/$remoteName/master")
                ?: return@use GitRemoteSyncResult(
                    action = "PULL",
                    branch = branch,
                    summary = "Fetched $remoteName, but no upstream tracking branch 'origin/$branch' exists yet."
                )

            val mergeRes = git.merge()
                .include(trackingRef)
                .setCommit(true)
                .call()
            val conflicts = mergeRes.conflicts?.keys?.toList()?.sorted().orEmpty()
            val summary = when (mergeRes.mergeStatus) {
                MergeResult.MergeStatus.ALREADY_UP_TO_DATE -> "Already up to date with $remoteName/$branch."
                MergeResult.MergeStatus.FAST_FORWARD -> "Fast-forwarded '$branch' to $remoteName/$branch."
                MergeResult.MergeStatus.MERGED -> "Merged $remoteName/$branch cleanly into '$branch'."
                MergeResult.MergeStatus.CONFLICTING -> "Merge conflict in ${conflicts.size} file(s); resolve before committing."
                else -> "Pull & merge status: ${mergeRes.mergeStatus.name}"
            }
            GitRemoteSyncResult(
                action = "PULL",
                branch = branch,
                summary = summary,
                conflicts = conflicts
            )
        }
    }

    fun mergeBranchDetailed(rootDir: File, branchName: String): Result<GitRemoteSyncResult> = runCatching {
        require(branchName.isNotBlank() && !branchName.contains("..")) { "Invalid branch name." }
        Git.open(rootDir).use { git ->
            val current = runCatching { git.repository.branch ?: "HEAD" }.getOrDefault("HEAD")
            val target = git.repository.resolve("refs/heads/$branchName")
                ?: git.repository.resolve("refs/remotes/$branchName")
                ?: throw IllegalArgumentException("Branch '$branchName' not found.")
            val res = git.merge().include(target).setCommit(true).call()
            val conflicts = res.conflicts?.keys?.toList()?.sorted().orEmpty()
            GitRemoteSyncResult(
                action = "MERGE",
                branch = current,
                summary = "Merged '$branchName' → '$current': ${res.mergeStatus.name}",
                conflicts = conflicts
            )
        }
    }

    fun pushRemote(
        rootDir: File,
        username: String,
        token: String,
        remoteName: String = "origin"
    ): Result<GitRemoteSyncResult> = runCatching {
        Git.open(rootDir).use { git ->
            val remoteUrl = getOriginRemoteUrl(rootDir, remoteName)
            require(remoteUrl.startsWith("https://")) {
                "Configure an HTTPS remote URL first."
            }
            val st = git.status().call()
            require(st.conflicting.isEmpty()) {
                "Resolve conflicting file(s) before pushing: ${st.conflicting.joinToString(", ")}"
            }
            val branch = runCatching { git.repository.branch ?: "main" }.getOrDefault("main")
            val cmd = git.push()
                .setRemote(remoteName)
                .setForce(false) // Never force-push
                .setTimeout(30)
            if (token.isNotBlank()) {
                cmd.setCredentialsProvider(UsernamePasswordCredentialsProvider(username.ifBlank { "x-access-token" }, token))
            }
            val updates = cmd.call().flatMap { it.remoteUpdates }
            val detail = if (updates.isEmpty()) "Everything up to date with $remoteName/$branch."
            else updates.joinToString("; ") { "${it.remoteName.removePrefix("refs/heads/")}: ${it.status.name}" }
            GitRemoteSyncResult(
                action = "PUSH",
                branch = branch,
                summary = detail
            )
        }
    }
}
