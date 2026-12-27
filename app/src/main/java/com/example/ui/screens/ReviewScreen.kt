package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.agent.DiffReviewFeedback
import com.example.core.model.ChangeType
import com.example.core.model.HunkDecision
import com.example.core.model.ProposedChange
import com.example.core.model.ProviderProfile
import com.example.core.tools.DiffSummaryCalculator
import com.example.ui.components.ChangedFilesChipRail
import com.example.ui.components.DiffSummaryBar
import com.example.ui.components.UnifiedDiffHunkCard
import com.example.ui.theme.LocalAnvilColors

@Composable
fun ReviewScreen(
    pendingChanges: List<ProposedChange>,
    providers: List<ProviderProfile>,
    diffReviewFeedback: DiffReviewFeedback?,
    isReviewingDiff: Boolean,
    onRunAiReview: (String?) -> Unit,
    onDismissAiReview: () -> Unit,
    onHunkDecision: (changeId: String, hunkIndex: Int, decision: HunkDecision) -> Unit,
    onApproveChange: (ProposedChange) -> Unit,
    onRejectChange: (ProposedChange) -> Unit,
    onApproveAll: () -> Unit,
    onRejectAll: () -> Unit
) {
    val ext = LocalAnvilColors.current
    var selectedId by remember { mutableStateOf<String?>(null) }
    var onlyWarnings by remember { mutableStateOf(false) }
    var showReviewerMenu by remember { mutableStateOf(false) }
    val diffSummary = remember(pendingChanges) { DiffSummaryCalculator.fromProposedChanges(pendingChanges) }
    val visibleChanges = remember(pendingChanges, onlyWarnings) {
        if (onlyWarnings) pendingChanges.filter { it.validationWarning != null || it.staleDiskWarning } else pendingChanges
    }
    val selected = visibleChanges.find { it.id == selectedId } ?: visibleChanges.firstOrNull()

    if (pendingChanges.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.FactCheck, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                Text("All caught up", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Every file edit, delete, move, or Git commit proposed by the agent appears here for review before touching disk.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Bulk actions header + AI Reviewer button
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("${pendingChanges.size} pending", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Box {
                    FilledTonalButton(
                        onClick = {
                            if (providers.size <= 1) onRunAiReview(providers.firstOrNull()?.id)
                            else showReviewerMenu = true
                        },
                        enabled = !isReviewingDiff && providers.isNotEmpty(),
                        modifier = Modifier.testTag("review_ai_audit_button")
                    ) {
                        if (isReviewingDiff) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("AI Audit")
                    }
                    DropdownMenu(expanded = showReviewerMenu, onDismissRequest = { showReviewerMenu = false }) {
                        providers.forEach { p ->
                            DropdownMenuItem(
                                text = { Text("Audit with ${p.displayName} (${p.modelName})") },
                                onClick = {
                                    showReviewerMenu = false
                                    onRunAiReview(p.id)
                                }
                            )
                        }
                    }
                }
                OutlinedButton(onClick = onRejectAll, modifier = Modifier.testTag("review_reject_all")) {
                    Text("Reject")
                }
                    Button(onClick = onApproveAll, modifier = Modifier.testTag("review_approve_all")) {
                        Text("Apply Safe")
                    }
                }
                DiffSummaryBar(
                    summary = diffSummary,
                    showWarningFilter = true,
                    onlyWarnings = onlyWarnings,
                    onToggleWarningsOnly = { onlyWarnings = !onlyWarnings }
                )
            }
        }

        if (diffReviewFeedback != null) {
            val (bg, fg) = when (diffReviewFeedback.verdict) {
                "LGTM" -> ext.successContainer to ext.success
                "CAUTION" -> ext.dangerContainer to ext.danger
                else -> ext.warningContainer to ext.warning
            }
            Surface(color = bg.copy(alpha = 0.65f), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = fg, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                diffReviewFeedback.verdict,
                                color = MaterialTheme.colorScheme.surface,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${diffReviewFeedback.reviewerName} • ${diffReviewFeedback.usage.totalTokens} tok",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(onClick = onDismissAiReview) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss AI review")
                        }
                    }
                    Text(diffReviewFeedback.summary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        HorizontalDivider()

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val twoPane = maxWidth >= 700.dp

            val listPane: @Composable (Modifier) -> Unit = { mod ->
                LazyColumn(
                    modifier = mod,
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleChanges, key = { it.id }) { change ->
                        val isSel = change.id == selected?.id
                        val fStat = diffSummary.files.find { it.id == change.id }
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.surfaceContainer
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, if (isSel) MaterialTheme.colorScheme.primary else ext.borderSubtle, RoundedCornerShape(12.dp))
                                .clickable { selectedId = change.id }
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Text(change.changeType.name.replace('_', ' '), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    if (fStat != null) {
                                        Text("+${fStat.added} / -${fStat.removed}", style = MaterialTheme.typography.labelSmall, color = ext.diffAddText)
                                    }
                                }
                                Text(change.relativePath, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(change.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                if (change.validationWarning != null || change.staleDiskWarning) {
                                    Text(
                                        text = "⚠ Needs attention",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.warning
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val detailPane: @Composable (Modifier) -> Unit = { mod ->
                if (selected != null) {
                    LazyColumn(
                        modifier = mod,
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(selected.relativePath, style = MaterialTheme.typography.headlineSmall)
                                Text(selected.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                                if (selected.staleDiskWarning) {
                                    Surface(color = ext.dangerContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ext.danger)
                                            Text("File changed on disk since the agent read it. Verify before overwriting.", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                                selected.validationWarning?.let { warn ->
                                    Surface(color = ext.warningContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ext.warning)
                                            Text("Syntax warning: $warn", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { onApproveChange(selected) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (selected.changeType == ChangeType.DELETE_FILE) ext.danger else MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier.testTag("review_approve_selected")
                                    ) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (selected.changeType == ChangeType.DELETE_FILE) "Confirm Delete" else "Apply File")
                                    }
                                    OutlinedButton(onClick = { onRejectChange(selected) }, modifier = Modifier.testTag("review_reject_selected")) {
                                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Reject File")
                                    }
                                }
                            }
                        }

                        if (selected.hunks.isNotEmpty()) {
                            items(selected.hunks, key = { "${selected.id}_${it.index}" }) { hunk ->
                                UnifiedDiffHunkCard(
                                    hunk = hunk,
                                    filePath = selected.relativePath,
                                    interactive = true,
                                    onAccept = { onHunkDecision(selected.id, hunk.index, HunkDecision.ACCEPTED) },
                                    onReject = { onHunkDecision(selected.id, hunk.index, HunkDecision.REJECTED) }
                                )
                            }
                        } else if (selected.commitMessage != null) {
                            item {
                                Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text("Commit message", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                        Text(selected.commitMessage, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (twoPane) {
                Row(modifier = Modifier.fillMaxSize()) {
                    listPane(Modifier.width(290.dp).fillMaxHeight())
                    VerticalDivider()
                    detailPane(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    ChangedFilesChipRail(
                        files = if (onlyWarnings) diffSummary.files.filter { it.hasWarning } else diffSummary.files,
                        selectedId = selected?.id,
                        onSelect = { selectedId = it.id },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                    HorizontalDivider()
                    detailPane(Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
    }
}
