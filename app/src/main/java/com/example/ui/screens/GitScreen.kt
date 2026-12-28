package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMerge
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.model.Workspace
import com.example.core.tools.DiffSummaryCalculator
import com.example.enterprise.BlameLine
import com.example.enterprise.EnterpriseGitExtras
import com.example.enterprise.MergeConflictBlock
import com.example.enterprise.ZeroTrustVault
import com.example.ui.GitUiState
import com.example.ui.components.ChangedFilesChipRail
import com.example.ui.components.DiffSummaryBar
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.StudioEmptyState
import com.example.ui.components.SyntaxHighlightedDiffBlock
import com.example.ui.components.rememberCopyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GitScreen(
    workspace: Workspace?,
    gitState: GitUiState,
    onRefresh: () -> Unit,
    onInitGit: () -> Unit,
    onStage: (List<String>) -> Unit,
    onUnstage: (List<String>) -> Unit,
    onDiscard: (String) -> Unit,
    onCommit: (String) -> Unit,
    onGenerateAiCommit: () -> Unit,
    onLoadCommitDetail: (String) -> Unit,
    onClearCommitDetail: () -> Unit,
    onCheckoutBranch: (String, Boolean) -> Unit,
    onMergeBranch: (String) -> Unit,
    onStashCreate: (String) -> Unit,
    onStashApply: (String, Boolean) -> Unit,
    onStashDrop: (String) -> Unit,
    onCreateTag: (String, String) -> Unit
) {
    val ext = LocalAnvilColors.current
    val copyToClipboard = rememberCopyToClipboard()
    var tab by remember { mutableIntStateOf(0) }
    var commitMessage by remember { mutableStateOf("") }
    var showBranchDialog by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showStashDialog by remember { mutableStateOf(false) }
    var discardTarget by remember { mutableStateOf<String?>(null) }
    var blameTarget by remember { mutableStateOf<Pair<String, List<BlameLine>>?>(null) }
    var secretScanReport by remember { mutableStateOf<String?>(null) }
    var conflictRefreshTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(gitState.aiCommitDraft) {
        if (gitState.aiCommitDraft.isNotBlank()) {
            commitMessage = gitState.aiCommitDraft
        }
    }

    if (workspace == null || !workspace.isGitRepo) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            StudioEmptyState(
                icon = Icons.Outlined.History,
                title = "No Git repository open",
                subtitle = "Full local Git runs via built-in Eclipse JGit (stage, unstage, discard, diff, blame, conflicts, merge, stash, tags).",
                actionLabel = if (workspace != null) "Initialize Git Repo" else null,
                onAction = if (workspace != null) onInitGit else null
            )
        }
        return
    }

    val repoDir = remember(workspace.rootPath) { File(workspace.rootPath) }
    val conflicts = remember(repoDir, gitState.status, conflictRefreshTick) {
        EnterpriseGitExtras.scanWorkspaceConflicts(repoDir)
    }

    blameTarget?.let { (filePath, lines) ->
        Dialog(
            onDismissRequest = { blameTarget = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(0.95f).padding(vertical = 24.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Git Blame", style = MaterialTheme.typography.titleMedium)
                            Text(filePath, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { blameTarget = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close blame viewer")
                        }
                    }
                    if (lines.isEmpty()) {
                        Text("No commit blame history found for this file yet.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        LazyColumn(modifier = Modifier.height(360.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            items(lines, key = { it.lineNumber }) { bl ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "${bl.shortCommit} ${bl.author.take(10)}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.width(120.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${bl.lineNumber}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.width(26.dp)
                                    )
                                    Text(
                                        bl.text,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBranchDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBranchDialog = false },
            title = { Text("Create Branch") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Branch name") }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) onCheckoutBranch(name.trim(), true)
                    showBranchDialog = false
                }) { Text("Create & Checkout") }
            },
            dismissButton = { TextButton(onClick = { showBranchDialog = false }) { Text("Cancel") } }
        )
    }

    if (showTagDialog) {
        var tagName by remember { mutableStateOf("") }
        var tagMsg by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTagDialog = false },
            title = { Text("Create Tag") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = tagName, onValueChange = { tagName = it }, label = { Text("Tag name (e.g. v1.0.0)") }, singleLine = true)
                    OutlinedTextField(value = tagMsg, onValueChange = { tagMsg = it }, label = { Text("Annotation message (optional)") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (tagName.isNotBlank()) onCreateTag(tagName.trim(), tagMsg.trim())
                    showTagDialog = false
                }) { Text("Create Tag") }
            },
            dismissButton = { TextButton(onClick = { showTagDialog = false }) { Text("Cancel") } }
        )
    }

    if (showStashDialog) {
        var msg by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showStashDialog = false },
            title = { Text("Save Stash") },
            text = { OutlinedTextField(value = msg, onValueChange = { msg = it }, label = { Text("Stash message") }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    onStashCreate(msg.ifBlank { "Anvil stash" })
                    showStashDialog = false
                }) { Text("Stash Changes") }
            },
            dismissButton = { TextButton(onClick = { showStashDialog = false }) { Text("Cancel") } }
        )
    }

    discardTarget?.let { path ->
        AlertDialog(
            onDismissRequest = { discardTarget = null },
            title = { Text("Discard Changes?") },
            text = { Text("Reset '$path' back to the last commit? Unsaved local edits will be lost.") },
            confirmButton = {
                Button(onClick = {
                    onDiscard(path)
                    discardTarget = null
                }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { discardTarget = null }) { Text("Cancel") } }
        )
    }

    gitState.selectedCommit?.let { detail ->
        Dialog(
            onDismissRequest = onClearCommitDetail,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(0.95f).padding(vertical = 24.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(detail.info.shortId, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text(detail.info.message, style = MaterialTheme.typography.titleMedium)
                            Text("By ${detail.info.author}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = onClearCommitDetail) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close commit details")
                        }
                    }
                    if (detail.changedFiles.isNotEmpty()) {
                        Text("Changed files (${detail.changedFiles.size}): ${detail.changedFiles.joinToString(", ")}", style = MaterialTheme.typography.labelSmall)
                    }
                    SyntaxHighlightedDiffBlock(detail.diffText.ifBlank { "(Empty commit diff)" })
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(workspace.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Branch: ${gitState.status?.branch ?: "—"} • ${gitState.branches.size} branch(es) • ${gitState.stashes.size} stash(es) • ${gitState.tags.size} tag(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Git status")
                }
            }
        }

        SecondaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Status") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Diff") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Log (${gitState.log.size})") })
            Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Branches") })
            Tab(selected = tab == 4, onClick = { tab = 4 }, text = { Text("Stash (${gitState.stashes.size})") })
            Tab(selected = tab == 5, onClick = { tab = 5 }, text = { Text("Tags (${gitState.tags.size})") })
        }

        when (tab) {
            0 -> {
                val st = gitState.status
                LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        if (st?.isClean == true) "Working tree clean" else "Working tree changes",
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(onClick = { onStage(listOf(".")) }, modifier = Modifier.testTag("git_stage_all")) {
                                        Text("Stage All")
                                    }
                                }
                                st?.staged.orEmpty().forEach { path ->
                                    GitFileRow(
                                        path = path,
                                        badge = "STAGED",
                                        badgeColor = ext.success,
                                        primaryIcon = Icons.Rounded.Remove,
                                        primaryDesc = "Unstage $path",
                                        onPrimary = { onUnstage(listOf(path)) }
                                    )
                                }
                                st?.modified.orEmpty().forEach { path ->
                                    GitFileRow(
                                        path = path,
                                        badge = "MOD",
                                        badgeColor = ext.warning,
                                        primaryIcon = Icons.Rounded.Add,
                                        primaryDesc = "Stage $path",
                                        onPrimary = { onStage(listOf(path)) },
                                        secondaryIcon = Icons.AutoMirrored.Rounded.Undo,
                                        secondaryDesc = "Discard changes in $path",
                                        onSecondary = { discardTarget = path },
                                        tertiaryIcon = Icons.Outlined.History,
                                        tertiaryDesc = "Blame $path",
                                        onTertiary = {
                                            blameTarget = path to EnterpriseGitExtras.computeBlame(repoDir, path)
                                        }
                                    )
                                }
                                st?.untracked.orEmpty().forEach { path ->
                                    GitFileRow(
                                        path = path,
                                        badge = "NEW",
                                        badgeColor = MaterialTheme.colorScheme.primary,
                                        primaryIcon = Icons.Rounded.Add,
                                        primaryDesc = "Stage $path",
                                        onPrimary = { onStage(listOf(path)) }
                                    )
                                }
                            }
                        }
                    }
                    if (conflicts.isNotEmpty()) {
                        item {
                            GlassSurfaceCard(
                                accentBorder = ext.danger.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "Merge Conflicts Detected (${conflicts.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ext.danger,
                                    fontWeight = FontWeight.Bold
                                )
                                conflicts.forEachIndexed { idx, block: MergeConflictBlock ->
                                    val blockIdxInFile = conflicts.take(idx).count { it.filePath == block.filePath }
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text("${block.filePath}:${block.startLine}", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                        Text("OURS: ${block.ours.take(120)}", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = ext.diffAddText)
                                        Text("THEIRS: ${block.theirs.take(120)}", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = ext.warning)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedButton(onClick = {
                                                resolveConflictInFile(repoDir, block.filePath, blockIdxInFile, EnterpriseGitExtras.ConflictResolution.OURS)
                                                conflictRefreshTick++
                                                onRefresh()
                                            }) { Text("Ours") }
                                            OutlinedButton(onClick = {
                                                resolveConflictInFile(repoDir, block.filePath, blockIdxInFile, EnterpriseGitExtras.ConflictResolution.THEIRS)
                                                conflictRefreshTick++
                                                onRefresh()
                                            }) { Text("Theirs") }
                                            OutlinedButton(onClick = {
                                                resolveConflictInFile(repoDir, block.filePath, blockIdxInFile, EnterpriseGitExtras.ConflictResolution.BOTH)
                                                conflictRefreshTick++
                                                onRefresh()
                                            }) { Text("Both") }
                                        }
                                    }
                                    if (idx < conflicts.lastIndex) Spacer(Modifier.height(4.dp))
                                }
                            }
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = commitMessage,
                                onValueChange = { commitMessage = it },
                                label = { Text("Commit message") },
                                placeholder = { Text("feat: describe your changes") },
                                modifier = Modifier.fillMaxWidth().testTag("git_commit_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    onClick = {
                                        if (commitMessage.isNotBlank()) {
                                            onCommit(commitMessage.trim())
                                            commitMessage = ""
                                            secretScanReport = null
                                        }
                                    },
                                    enabled = commitMessage.isNotBlank(),
                                    modifier = Modifier.testTag("git_commit_button")
                                ) { Text("Commit") }
                                FilledTonalButton(
                                    onClick = onGenerateAiCommit,
                                    enabled = !gitState.isGeneratingCommit && st?.isClean == false,
                                    modifier = Modifier.testTag("git_ai_commit_button")
                                ) {
                                    if (gitState.isGeneratingCommit) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Text("AI Draft")
                                }
                                OutlinedButton(onClick = {
                                    val changed = (st?.staged.orEmpty() + st?.modified.orEmpty() + st?.untracked.orEmpty()).distinct()
                                    commitMessage = EnterpriseGitExtras.enhanceCommitMessage(changed, commitMessage)
                                }) {
                                    Text("Format")
                                }
                                IconButton(
                                    onClick = {
                                        val leaks = ZeroTrustVault.scanWorkspaceForLeaks(repoDir)
                                        secretScanReport = if (leaks.isEmpty()) "Clean: 0 secret leaks detected."
                                        else "Alert: ${leaks.size} potential leak(s) — first in ${leaks.first().filePath}:${leaks.first().line}"
                                    },
                                    modifier = Modifier.testTag("git_secret_scan_button")
                                ) {
                                    Icon(Icons.Outlined.Security, contentDescription = "Pre-commit secret scan", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            secretScanReport?.let { rep ->
                                Text(
                                    text = rep,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = if (rep.startsWith("Clean")) ext.success else ext.danger
                                )
                            }
                        }
                    }
                }
            }
            1 -> {
                val rawDiff = gitState.status?.diffText.orEmpty()
                val gitDiffSummary = remember(rawDiff) { DiffSummaryCalculator.fromUnifiedGitDiff(rawDiff) }
                var selectedDiffFileId by remember(rawDiff) { mutableStateOf<String?>(null) }
                val activeDiffText = remember(rawDiff, selectedDiffFileId, gitDiffSummary) {
                    val fileStat = gitDiffSummary.files.find { it.id == selectedDiffFileId }
                    if (fileStat != null) DiffSummaryCalculator.sliceGitDiffForPath(rawDiff, fileStat.path)
                    else rawDiff
                }
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (gitDiffSummary.fileCount > 0) {
                        item {
                            DiffSummaryBar(summary = gitDiffSummary)
                        }
                        item {
                            ChangedFilesChipRail(
                                files = gitDiffSummary.files,
                                selectedId = selectedDiffFileId,
                                onSelect = { f ->
                                    selectedDiffFileId = if (selectedDiffFileId == f.id) null else f.id
                                }
                            )
                        }
                    }
                    item {
                        SyntaxHighlightedDiffBlock(
                            diffText = activeDiffText.ifBlank { "(No uncommitted diff)" }
                        )
                    }
                }
            }
            2 -> {
                var showGraph by remember { mutableStateOf(true) }
                var releaseNotesText by remember { mutableStateOf<String?>(null) }
                var reflogLines by remember { mutableStateOf<List<String>?>(null) }
                val repoDir = remember(workspace.rootPath) { java.io.File(workspace.rootPath) }
                val dagNodes = remember(gitState.log, workspace.rootPath) {
                    com.example.enterprise.EnterpriseGitExtras.buildCommitDag(repoDir, maxCount = 30)
                }
                val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

                releaseNotesText?.let { notes ->
                    AlertDialog(
                        onDismissRequest = { releaseNotesText = null },
                        title = { Text("Generated Release Notes") },
                        text = {
                            OutlinedTextField(
                                value = notes,
                                onValueChange = {},
                                readOnly = true,
                                maxLines = 14,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        confirmButton = {
                            Button(onClick = { copyToClipboard(notes, "Release Notes") }) {
                                Text("Copy MD")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { releaseNotesText = null }) { Text("Close") }
                        }
                    )
                }
                reflogLines?.let { rows ->
                    AlertDialog(
                        onDismissRequest = { reflogLines = null },
                        title = { Text("Git Reflog") },
                        text = {
                            OutlinedTextField(
                                value = rows.joinToString("\n").ifEmpty { "(Empty reflog)" },
                                onValueChange = {},
                                readOnly = true,
                                maxLines = 14,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        confirmButton = { TextButton(onClick = { reflogLines = null }) { Text("Close") } }
                    )
                }

                LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = { showGraph = !showGraph }) {
                                Text(if (showGraph) "List View" else "DAG Graph")
                            }
                            OutlinedButton(onClick = {
                                releaseNotesText = com.example.enterprise.EnterpriseGitExtras.generateReleaseNotes(repoDir)
                            }) { Text("Release Notes") }
                            OutlinedButton(onClick = {
                                reflogLines = com.example.enterprise.EnterpriseGitExtras.inspectReflog(repoDir)
                                    .map { "HEAD@{${it.index}} ${it.shortId} ${it.comment}" }
                            }) { Text("Reflog") }
                        }
                    }
                    if (showGraph && dagNodes.isNotEmpty()) {
                        item {
                            com.example.ui.components.BranchGraphView(
                                nodes = dagNodes,
                                onSelectCommit = { onLoadCommitDetail(it.fullId) }
                            )
                        }
                    } else {
                        items(gitState.log, key = { it.fullId }) { c ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
                                    .clickable { onLoadCommitDetail(c.fullId) }
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                        Text(c.shortId, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                        Text(fmt.format(Date(c.timestampMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(c.message, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text("${c.author} • Tap for diff", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            3 -> {
                val worktrees = remember(repoDir, gitState.branches) { EnterpriseGitExtras.listWorktrees(repoDir) }
                val submodules = remember(repoDir) { EnterpriseGitExtras.listSubmodules(repoDir) }
                LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Button(onClick = { showBranchDialog = true }) { Text("New Branch") }
                    }
                    items(gitState.branches, key = { it.name }) { b ->
                        Surface(
                            color = if (b.isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(b.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                if (b.isCurrent) {
                                    Text("Active", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                } else {
                                    TextButton(onClick = { onCheckoutBranch(b.name, false) }) { Text("Checkout") }
                                    TextButton(onClick = { onMergeBranch(b.name) }) {
                                        Icon(Icons.AutoMirrored.Outlined.CallMerge, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Merge")
                                    }
                                }
                            }
                        }
                    }
                    item {
                        GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Worktrees (${worktrees.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text(worktrees.joinToString(" • "), fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp)
                            if (submodules.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text("Submodules (${submodules.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                submodules.forEach { sm ->
                                    Text("• ${sm.name} → ${sm.path}", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
            4 -> {
                LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Button(onClick = { showStashDialog = true }, modifier = Modifier.testTag("git_new_stash_button")) {
                            Icon(Icons.Outlined.BookmarkBorder, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Stash")
                        }
                    }
                    if (gitState.stashes.isEmpty()) {
                        item {
                            Text("No saved stashes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(gitState.stashes, key = { it.ref }) { s ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("${s.ref} (${s.name})", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(s.message, style = MaterialTheme.typography.bodyMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(onClick = { onStashApply(s.ref, false) }) { Text("Apply") }
                                    OutlinedButton(onClick = { onStashApply(s.ref, true) }) { Text("Pop") }
                                    IconButton(onClick = { onStashDrop(s.ref) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Drop ${s.ref}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            5 -> {
                LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Button(onClick = { showTagDialog = true }, modifier = Modifier.testTag("git_new_tag_button")) {
                            Icon(Icons.Outlined.LocalOffer, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Tag")
                        }
                    }
                    if (gitState.tags.isEmpty()) {
                        item {
                            Text("No tags in this repository yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(gitState.tags, key = { it.name }) { t ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.LocalOffer, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(t.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Text(t.targetShortId, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GitFileRow(
    path: String,
    badge: String,
    badgeColor: androidx.compose.ui.graphics.Color,
    primaryIcon: androidx.compose.ui.graphics.vector.ImageVector,
    primaryDesc: String,
    onPrimary: () -> Unit,
    secondaryIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    secondaryDesc: String = "",
    onSecondary: (() -> Unit)? = null,
    tertiaryIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    tertiaryDesc: String = "",
    onTertiary: (() -> Unit)? = null
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                badge,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(8.dp))
            Text(
                path,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (tertiaryIcon != null && onTertiary != null) {
                IconButton(onClick = onTertiary) {
                    Icon(tertiaryIcon, contentDescription = tertiaryDesc, modifier = Modifier.size(18.dp))
                }
            }
            if (secondaryIcon != null && onSecondary != null) {
                IconButton(onClick = onSecondary) {
                    Icon(secondaryIcon, contentDescription = secondaryDesc, modifier = Modifier.size(18.dp))
                }
            }
            IconButton(onClick = onPrimary) {
                Icon(primaryIcon, contentDescription = primaryDesc, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun resolveConflictInFile(
    repoDir: File,
    relativePath: String,
    blockIndex: Int,
    resolution: EnterpriseGitExtras.ConflictResolution
) {
    runCatching {
        val file = File(repoDir, relativePath).canonicalFile
        if (file.path.startsWith(repoDir.canonicalPath) && file.exists()) {
            val resolved = EnterpriseGitExtras.resolveMergeConflictBlock(file.readText(), blockIndex, resolution)
            file.writeText(resolved)
        }
    }
}
