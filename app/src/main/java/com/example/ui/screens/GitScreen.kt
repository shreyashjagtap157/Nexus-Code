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
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.ui.text.input.TextFieldValue
import com.example.core.agent.ReviewFindingCategory
import com.example.core.agent.ReviewFindingSeverity
import com.example.core.agent.StagedReviewFinding
import com.example.core.model.ProviderProfile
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
import com.example.ui.components.GraphicalConflictResolverDialog
import com.example.ui.components.MaskedCredentialField
import com.example.ui.components.StudioEmptyState
import com.example.ui.components.SyntaxHighlightedDiffBlock
import com.example.ui.components.rememberCopyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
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
    onCreateTag: (String, String) -> Unit,
    onOpenFileAtLine: (String, Int) -> Unit = { _, _ -> },
    onAskAgentToFix: (String) -> Unit = {},
    onRunStagedAudit: () -> Unit = {},
    onClearStagedAudit: () -> Unit = {},
    onToggleRemoteGit: (Boolean) -> Unit = {},
    onSaveRemoteConfig: (String, String, String) -> Unit = { _, _, _ -> },
    onClearRemoteToken: () -> Unit = {},
    onFetchRemote: () -> Unit = {},
    onPullAndMerge: () -> Unit = {},
    onPushRemote: () -> Unit = {},
    onResolveConflict: (String, Int, EnterpriseGitExtras.ConflictResolution) -> Unit = { _, _, _ -> },
    onResolveConflictCustom: (String, Int, String) -> Unit = { _, _, _ -> },
    onCreateBranchAtCommit: (String, String) -> Unit = { _, _ -> },
    onCherryPickCommit: (String) -> Unit = {},
    providers: List<ProviderProfile> = emptyList(),
    onSelectAuditProvider: (String) -> Unit = {},
    onToggleAutoAudit: (Boolean) -> Unit = {},
    onDismissConflictPrompt: () -> Unit = {},
    onOpenConflictPrompt: () -> Unit = {},
    onSyncNow: () -> Unit = {},
    onCompleteMergeCommit: () -> Unit = {}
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
    var auditCategoryFilter by remember { mutableStateOf<ReviewFindingCategory?>(null) }
    var pendingRemoteOp by remember { mutableStateOf<String?>(null) }
    var pendingUnsafeCommitMsg by remember { mutableStateOf<String?>(null) }
    var initialConflictFile by remember { mutableStateOf<String?>(null) }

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
    val activeConflicts = remember(repoDir, gitState.status, gitState.mergeConflicts) {
        gitState.mergeConflicts.ifEmpty { EnterpriseGitExtras.scanWorkspaceConflicts(repoDir) }
    }

    pendingUnsafeCommitMsg?.let { candidateMsg ->
        val blockedByAudit = gitState.stagedAuditReport?.verdict == "BLOCK"
        val criticalCount = gitState.stagedAuditReport?.findings?.count {
            it.severity == ReviewFindingSeverity.CRITICAL || it.severity == ReviewFindingSeverity.HIGH
        } ?: 0
        AlertDialog(
            onDismissRequest = { pendingUnsafeCommitMsg = null },
            title = { Text("Pre-Commit Safety Gate") },
            text = {
                Text(
                    buildString {
                        if (activeConflicts.isNotEmpty()) {
                            append("${activeConflicts.size} unresolved merge conflict block(s) still exist in the workspace.\n")
                        }
                        if (blockedByAudit) {
                            append("The autonomous staged audit returned verdict BLOCK with $criticalCount critical/high finding(s) across security, memory leaks, or correctness.")
                        }
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    pendingUnsafeCommitMsg = null
                    onCommit(candidateMsg)
                    commitMessage = ""
                    secretScanReport = null
                }) { Text("Commit Anyway") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (blockedByAudit) {
                        TextButton(onClick = {
                            pendingUnsafeCommitMsg = null
                            val first = gitState.stagedAuditReport.findings.firstOrNull()
                            val detail = first?.let { "${it.filePath}:${it.lineNumber ?: 1} (${it.title})" }.orEmpty()
                            onAskAgentToFix("Resolve the blocking findings from the staged Git security & quality review before committing: $detail")
                        }) { Text("Fix w/ Agent") }
                    }
                    TextButton(onClick = { pendingUnsafeCommitMsg = null }) { Text("Cancel") }
                }
            }
        )
    }

    if (gitState.pendingConflictPrompt && (activeConflicts.isNotEmpty() || gitState.isMergingState)) {
        GraphicalConflictResolverDialog(
            conflicts = activeConflicts,
            currentBranch = gitState.status?.branch,
            isMergingState = gitState.isMergingState,
            initialFilePath = initialConflictFile,
            onResolveStandard = { path, blockIdx, res ->
                onResolveConflict(path, blockIdx, res)
            },
            onResolveCustom = { path, blockIdx, customText ->
                onResolveConflictCustom(path, blockIdx, customText)
            },
            onOpenInEditor = onOpenFileAtLine,
            onAskAiAgent = onAskAgentToFix,
            onCompleteMergeCommit = onCompleteMergeCommit,
            onDismiss = {
                initialConflictFile = null
                onDismissConflictPrompt()
            }
        )
    }

    pendingRemoteOp?.let { op ->
        val (title, body, actionLabel) = when (op) {
            "FETCH" -> Triple("Fetch Remote Origin?", "Fetch latest branch references from '${gitState.remoteUrl.ifBlank { "origin" }}' via HTTPS?", "Fetch")
            "PULL" -> Triple("Pull & Auto-Merge?", "Fetch origin and auto-merge updates into '${gitState.status?.branch ?: "HEAD"}'. Any conflicts will pause for interactive resolution.", "Pull & Merge")
            "SYNC" -> Triple("Sync with GitHub?", "Fetch, pull & auto-merge updates into '${gitState.status?.branch ?: "HEAD"}', then push ahead commits (non-force) if merge is clean.", "Sync Now")
            else -> Triple("Push Branch (Non-Force)?", "Push local commits on '${gitState.status?.branch ?: "HEAD"}' to '${gitState.remoteUrl.ifBlank { "origin" }}' without force.", "Push")
        }
        AlertDialog(
            onDismissRequest = { pendingRemoteOp = null },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = {
                Button(onClick = {
                    val chosen = op
                    pendingRemoteOp = null
                    when (chosen) {
                        "FETCH" -> onFetchRemote()
                        "PULL" -> onPullAndMerge()
                        "SYNC" -> onSyncNow()
                        else -> onPushRemote()
                    }
                }) { Text(actionLabel) }
            },
            dismissButton = { TextButton(onClick = { pendingRemoteOp = null }) { Text("Cancel") } }
        )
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
            Tab(selected = tab == 6, onClick = { tab = 6 }, text = { Text("Sync") }, modifier = Modifier.testTag("git_tab_sync"))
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
                    if (activeConflicts.isNotEmpty()) {
                        item {
                            GlassSurfaceCard(
                                accentBorder = ext.danger.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth().testTag("git_conflicts_card")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        "Merge Conflicts Detected (${activeConflicts.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ext.danger,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            initialConflictFile = activeConflicts.firstOrNull()?.filePath
                                            onOpenConflictPrompt()
                                        },
                                        modifier = Modifier.testTag("git_open_visual_conflict_workbench")
                                    ) {
                                        Text("Visual Workbench")
                                    }
                                }
                                activeConflicts.forEachIndexed { idx, block: MergeConflictBlock ->
                                    val blockIdxInFile = activeConflicts.take(idx).count { it.filePath == block.filePath }
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                "${block.filePath}:${block.startLine}",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = { onOpenFileAtLine(block.filePath, block.startLine) }) {
                                                Text("Open")
                                            }
                                        }
                                        Text("OURS (${block.oursLabel}): ${block.ours.take(140)}", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = ext.diffAddText)
                                        Text("THEIRS (${block.theirsLabel}): ${block.theirs.take(140)}", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = ext.warning)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedButton(onClick = {
                                                onResolveConflict(block.filePath, blockIdxInFile, EnterpriseGitExtras.ConflictResolution.OURS)
                                            }) { Text("Ours") }
                                            OutlinedButton(onClick = {
                                                onResolveConflict(block.filePath, blockIdxInFile, EnterpriseGitExtras.ConflictResolution.THEIRS)
                                            }) { Text("Theirs") }
                                            OutlinedButton(onClick = {
                                                onResolveConflict(block.filePath, blockIdxInFile, EnterpriseGitExtras.ConflictResolution.BOTH)
                                            }) { Text("Both") }
                                            OutlinedButton(onClick = {
                                                onResolveConflict(block.filePath, blockIdxInFile, EnterpriseGitExtras.ConflictResolution.THEIRS_THEN_OURS)
                                            }) { Text("Theirs→Ours") }
                                            FilledTonalButton(onClick = {
                                                initialConflictFile = block.filePath
                                                onOpenConflictPrompt()
                                            }) { Text("Visual Edit") }
                                        }
                                    }
                                    if (idx < activeConflicts.lastIndex) Spacer(Modifier.height(4.dp))
                                }
                            }
                        }
                    } else if (gitState.isMergingState) {
                        item {
                            GlassSurfaceCard(
                                accentBorder = ext.success.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth().testTag("git_merge_ready_card")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Merge Ready to Finalize", style = MaterialTheme.typography.titleSmall, color = ext.success, fontWeight = FontWeight.Bold)
                                        Text("All conflict markers resolved. Complete the merge commit cleanly.", style = MaterialTheme.typography.labelSmall)
                                    }
                                    Button(
                                        onClick = onCompleteMergeCommit,
                                        modifier = Modifier.testTag("git_complete_merge_button")
                                    ) { Text("Complete Merge") }
                                }
                            }
                        }
                    }
                    item {
                        StagedAiAuditCard(
                            stagedCount = st?.staged.orEmpty().size,
                            isAuditing = gitState.isAuditingStaged,
                            autoAuditOnStage = gitState.autoAuditOnStage,
                            providers = providers,
                            selectedProviderId = gitState.selectedAuditProviderId,
                            report = gitState.stagedAuditReport,
                            selectedCategory = auditCategoryFilter,
                            onSelectCategory = { auditCategoryFilter = it },
                            onSelectProvider = onSelectAuditProvider,
                            onToggleAutoAudit = onToggleAutoAudit,
                            onRunAudit = onRunStagedAudit,
                            onClearAudit = onClearStagedAudit,
                            onOpenFindingLocation = onOpenFileAtLine,
                            onAskAgentToFix = onAskAgentToFix,
                            onUnstageFile = { path -> onUnstage(listOf(path)) }
                        )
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
                                        val msg = commitMessage.trim()
                                        if (msg.isNotBlank()) {
                                            if (gitState.stagedAuditReport?.verdict == "BLOCK" || activeConflicts.isNotEmpty()) {
                                                pendingUnsafeCommitMsg = msg
                                            } else {
                                                onCommit(msg)
                                                commitMessage = ""
                                                secretScanReport = null
                                            }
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
                                currentBranch = gitState.status?.branch,
                                branches = gitState.branches,
                                onSelectCommit = { onLoadCommitDetail(it.fullId) },
                                onCreateBranchAtCommit = { commitId, branchName ->
                                    onCreateBranchAtCommit(branchName, commitId)
                                },
                                onCherryPickCommit = onCherryPickCommit,
                                onCheckoutBranch = { branchName -> onCheckoutBranch(branchName, false) },
                                onMergeBranch = onMergeBranch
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
            6 -> {
                GitRemoteSyncTab(
                    workspace = workspace,
                    gitState = gitState,
                    activeConflictsCount = activeConflicts.size,
                    onToggleRemoteGit = onToggleRemoteGit,
                    onSaveConfig = onSaveRemoteConfig,
                    onClearToken = onClearRemoteToken,
                    onRequestFetch = { pendingRemoteOp = "FETCH" },
                    onRequestPullMerge = { pendingRemoteOp = "PULL" },
                    onRequestSyncNow = { pendingRemoteOp = "SYNC" },
                    onRequestPush = { pendingRemoteOp = "PUSH" },
                    onJumpToConflicts = {
                        if (activeConflicts.isNotEmpty()) onOpenConflictPrompt() else tab = 0
                    }
                )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StagedAiAuditCard(
    stagedCount: Int,
    isAuditing: Boolean,
    autoAuditOnStage: Boolean,
    providers: List<ProviderProfile>,
    selectedProviderId: String?,
    report: com.example.core.agent.StagedGitReviewReport?,
    selectedCategory: ReviewFindingCategory?,
    onSelectCategory: (ReviewFindingCategory?) -> Unit,
    onSelectProvider: (String) -> Unit,
    onToggleAutoAudit: (Boolean) -> Unit,
    onRunAudit: () -> Unit,
    onClearAudit: () -> Unit,
    onOpenFindingLocation: (String, Int) -> Unit,
    onAskAgentToFix: (String) -> Unit,
    onUnstageFile: (String) -> Unit
) {
    val ext = LocalAnvilColors.current
    val effectiveProviderId = selectedProviderId
        ?: providers.firstOrNull { it.isDefault }?.id
        ?: providers.firstOrNull()?.id
    GlassSurfaceCard(
        accentBorder = when (report?.verdict) {
            "BLOCK" -> ext.danger.copy(alpha = 0.6f)
            "WARNINGS" -> ext.warning.copy(alpha = 0.6f)
            "PASS" -> ext.success.copy(alpha = 0.6f)
            else -> null
        },
        modifier = Modifier.fillMaxWidth().testTag("git_staged_audit_card")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Autonomous Staged Code Audit", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "Static + AI review for security, memory leaks & style ($stagedCount staged)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = onRunAudit,
                enabled = stagedCount > 0 && !isAuditing,
                modifier = Modifier.testTag("git_run_staged_audit")
            ) {
                if (isAuditing) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (isAuditing) "Auditing…" else "Audit")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "Auto-audit when staging files",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = autoAuditOnStage,
                onCheckedChange = onToggleAutoAudit,
                modifier = Modifier.testTag("git_auto_audit_switch")
            )
        }
        if (providers.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                providers.forEach { p ->
                    androidx.compose.material3.FilterChip(
                        selected = p.id == effectiveProviderId,
                        onClick = { onSelectProvider(p.id) },
                        label = { Text(p.displayName, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                    )
                }
            }
        }
        if (report != null) {
            val verdictColor = when (report.verdict) {
                "BLOCK" -> ext.danger
                "WARNINGS" -> ext.warning
                else -> ext.success
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Surface(color = verdictColor.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                    Text(
                        report.verdict,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = verdictColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    "${report.providerName} • ${report.usage.totalTokens} tok",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = onClearAudit) { Text("Clear") }
            }
            Text(report.summary, style = MaterialTheme.typography.bodySmall)
            if (report.findings.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    androidx.compose.material3.FilterChip(
                        selected = selectedCategory == null,
                        onClick = { onSelectCategory(null) },
                        label = { Text("All (${report.findings.size})", style = MaterialTheme.typography.labelSmall) }
                    )
                    ReviewFindingCategory.entries.forEach { cat ->
                        val count = report.findings.count { it.category == cat }
                        if (count > 0) {
                            androidx.compose.material3.FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { onSelectCategory(if (selectedCategory == cat) null else cat) },
                                label = { Text("${cat.label} ($count)", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
                val visibleFindings = remember(report, selectedCategory) {
                    if (selectedCategory == null) report.findings else report.findings.filter { it.category == selectedCategory }
                }
                visibleFindings.forEach { f: StagedReviewFinding ->
                    val sevTint = when (f.severity) {
                        ReviewFindingSeverity.CRITICAL, ReviewFindingSeverity.HIGH -> ext.danger
                        ReviewFindingSeverity.MEDIUM -> ext.warning
                        ReviewFindingSeverity.LOW -> MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, sevTint.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "${f.severity.name} • ${f.category.label}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = sevTint
                                )
                                Text(
                                    text = f.lineNumber?.let { "${f.filePath}:$it" } ?: f.filePath,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Text(f.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            if (f.description.isNotBlank()) {
                                Text(f.description, style = MaterialTheme.typography.bodySmall)
                            }
                            if (f.remediation.isNotBlank()) {
                                Text("Fix: ${f.remediation}", style = MaterialTheme.typography.labelSmall, color = ext.success)
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (f.filePath.isNotBlank()) {
                                    OutlinedButton(onClick = { onOpenFindingLocation(f.filePath, f.lineNumber ?: 1) }) {
                                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Open")
                                    }
                                    OutlinedButton(onClick = { onUnstageFile(f.filePath) }) {
                                        Text("Unstage")
                                    }
                                }
                                FilledTonalButton(onClick = {
                                    val loc = f.lineNumber?.let { "${f.filePath}:$it" } ?: f.filePath
                                    onAskAgentToFix(
                                        "Fix this staged Git review issue in $loc [${f.severity.name} ${f.category.label}]: ${f.title}. ${f.description} Recommended fix: ${f.remediation}"
                                    )
                                }) { Text("Fix w/ Agent") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GitRemoteSyncTab(
    workspace: Workspace,
    gitState: GitUiState,
    activeConflictsCount: Int,
    onToggleRemoteGit: (Boolean) -> Unit,
    onSaveConfig: (String, String, String) -> Unit,
    onClearToken: () -> Unit,
    onRequestFetch: () -> Unit,
    onRequestPullMerge: () -> Unit,
    onRequestSyncNow: () -> Unit,
    onRequestPush: () -> Unit,
    onJumpToConflicts: () -> Unit
) {
    val ext = LocalAnvilColors.current
    var remoteUrlInput by remember(workspace.id, gitState.remoteUrl) { mutableStateOf(gitState.remoteUrl) }
    var usernameInput by remember(workspace.id, gitState.gitUsername) { mutableStateOf(gitState.gitUsername) }
    var patField by remember(workspace.id) { mutableStateOf(TextFieldValue("")) }

    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("GitHub HTTPS Remote Sync", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Opt-in per repo. Every fetch, pull+merge, sync, and non-force push asks confirmation.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = workspace.remoteGitEnabled,
                        onCheckedChange = onToggleRemoteGit,
                        modifier = Modifier.testTag("git_remote_optin_switch")
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            "Branch: ${gitState.status?.branch ?: "—"}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = if (gitState.aheadCount > 0) ext.diffAddBg.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            "↑${gitState.aheadCount} ahead • ↓${gitState.behindCount} behind",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = if (gitState.aheadCount > 0 || gitState.behindCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        if (activeConflictsCount > 0) {
            item {
                GlassSurfaceCard(accentBorder = ext.danger.copy(alpha = 0.6f), modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "$activeConflictsCount unresolved conflict block(s) block push.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.danger,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = onJumpToConflicts) { Text("Resolve") }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Origin & Keystore Credentials", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = remoteUrlInput,
                        onValueChange = { remoteUrlInput = it },
                        label = { Text("Origin HTTPS URL") },
                        placeholder = { Text("https://github.com/owner/repo.git") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("git_remote_url_input")
                    )
                    OutlinedTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it },
                        label = { Text("GitHub Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    MaskedCredentialField(
                        value = patField,
                        onValueChange = { patField = it },
                        label = if (gitState.hasGitToken) "GitHub PAT (leave blank to keep ${gitState.tokenFingerprint})" else "GitHub Personal Access Token (PAT)",
                        placeholder = "ghp_… or github_pat_…",
                        providerHint = "github",
                        allowOptionalLocal = gitState.hasGitToken,
                        fieldTestTag = "git_remote_pat_input"
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = {
                                onSaveConfig(remoteUrlInput.trim(), usernameInput.trim(), patField.text.trim())
                                patField = TextFieldValue("")
                            },
                            modifier = Modifier.testTag("git_save_remote_button")
                        ) { Text("Save Remote & PAT") }
                        if (gitState.hasGitToken) {
                            OutlinedButton(onClick = onClearToken) { Text("Clear PAT") }
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Synchronization Actions", style = MaterialTheme.typography.titleSmall)
                    if (gitState.isSyncingRemote) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onRequestSyncNow,
                            enabled = workspace.remoteGitEnabled && !gitState.isSyncingRemote && activeConflictsCount == 0,
                            modifier = Modifier.testTag("git_sync_now_button")
                        ) { Text("Sync Now") }
                        OutlinedButton(
                            onClick = onRequestFetch,
                            enabled = workspace.remoteGitEnabled && !gitState.isSyncingRemote,
                            modifier = Modifier.testTag("git_fetch_button")
                        ) { Text("Fetch") }
                        FilledTonalButton(
                            onClick = onRequestPullMerge,
                            enabled = workspace.remoteGitEnabled && !gitState.isSyncingRemote,
                            modifier = Modifier.testTag("git_pull_merge_button")
                        ) { Text("Pull & Auto-Merge") }
                        OutlinedButton(
                            onClick = onRequestPush,
                            enabled = workspace.remoteGitEnabled && !gitState.isSyncingRemote && activeConflictsCount == 0,
                            modifier = Modifier.testTag("git_push_button")
                        ) { Text("Push") }
                    }
                    gitState.lastSyncSummary?.let { summary ->
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                summary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
