package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.outlined.FirstPage
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.VerticalSplit
import androidx.compose.material.icons.outlined.ViewStream
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.example.core.agent.DiffReviewFeedback
import com.example.core.model.ChangeType
import com.example.core.model.HunkDecision
import com.example.core.model.ProposedChange
import com.example.core.model.ProviderProfile
import com.example.core.tools.DiffSummaryCalculator
import com.example.ui.components.ChangedFilesChipRail
import com.example.ui.components.DiffSummaryBar
import com.example.ui.components.SplitDiffHunkCard
import com.example.ui.components.StudioEmptyState
import com.example.ui.components.UnifiedDiffHunkCard
import com.example.ui.theme.LocalAnvilColors

@OptIn(ExperimentalLayoutApi::class)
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
    var isSplitView by rememberSaveable { mutableStateOf(false) }
    var splitSoftWrap by rememberSaveable { mutableStateOf(false) }
    var splitZoomScale by rememberSaveable { mutableFloatStateOf(1f) }
    var splitSyncScroll by rememberSaveable { mutableStateOf(true) }
    var splitScrollResetNonce by remember { mutableIntStateOf(0) }
    val diffSummary = remember(pendingChanges) { DiffSummaryCalculator.fromProposedChanges(pendingChanges) }
    val visibleChanges = remember(pendingChanges, onlyWarnings) {
        if (onlyWarnings) pendingChanges.filter { it.validationWarning != null || it.staleDiskWarning } else pendingChanges
    }
    val selected = visibleChanges.find { it.id == selectedId } ?: visibleChanges.firstOrNull()

    if (pendingChanges.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            StudioEmptyState(
                icon = Icons.AutoMirrored.Outlined.FactCheck,
                title = "All caught up",
                subtitle = "Every file edit, delete, move, or Git commit proposed by the agent appears here for review before touching disk."
            )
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

                                if (selected.hunks.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        itemVerticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        SingleChoiceSegmentedButtonRow(
                                            modifier = Modifier.testTag("review_diff_mode_toggle")
                                        ) {
                                            SegmentedButton(
                                                selected = !isSplitView,
                                                onClick = { isSplitView = false },
                                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                                icon = {
                                                    Icon(
                                                        Icons.Outlined.ViewStream,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                modifier = Modifier.testTag("review_mode_unified")
                                            ) {
                                                Text("Unified")
                                            }
                                            SegmentedButton(
                                                selected = isSplitView,
                                                onClick = { isSplitView = true },
                                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                                icon = {
                                                    Icon(
                                                        Icons.Outlined.VerticalSplit,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                modifier = Modifier.testTag("review_mode_split")
                                            ) {
                                                Text("Split")
                                            }
                                        }
                                        if (isSplitView) {
                                            FilterChip(
                                                selected = splitSoftWrap,
                                                onClick = { splitSoftWrap = !splitSoftWrap },
                                                label = { Text("Wrap") },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.AutoMirrored.Rounded.WrapText,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                modifier = Modifier.testTag("review_split_wrap_toggle")
                                            )
                                            FilterChip(
                                                selected = splitSyncScroll,
                                                enabled = !splitSoftWrap,
                                                onClick = { splitSyncScroll = !splitSyncScroll },
                                                label = { Text(if (splitSyncScroll) "Sync Scroll" else "Unlocked") },
                                                leadingIcon = {
                                                    Icon(
                                                        if (splitSyncScroll) Icons.Outlined.Link else Icons.Outlined.LinkOff,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                modifier = Modifier.testTag("review_split_sync_toggle")
                                            )
                                            if (!splitSoftWrap) {
                                                FilledTonalButton(
                                                    onClick = { splitScrollResetNonce++ },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                                    modifier = Modifier.testTag("review_split_reset_scroll")
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.FirstPage,
                                                        contentDescription = "Reset horizontal scroll",
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("0px", style = MaterialTheme.typography.labelMedium)
                                                }
                                            }
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                shape = RoundedCornerShape(999.dp),
                                                modifier = Modifier.border(1.dp, ext.borderSubtle, RoundedCornerShape(999.dp))
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    IconButton(
                                                        onClick = { splitZoomScale = (splitZoomScale - 0.15f).coerceIn(0.75f, 2.25f) },
                                                        enabled = splitZoomScale > 0.76f,
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .testTag("review_split_zoom_out")
                                                    ) {
                                                        Icon(
                                                            Icons.Outlined.ZoomOut,
                                                            contentDescription = "Zoom out split diff",
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                    Surface(
                                                        onClick = { splitZoomScale = 1f },
                                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        shape = RoundedCornerShape(8.dp),
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .testTag("review_split_zoom_reset")
                                                    ) {
                                                        Text(
                                                            text = "${(splitZoomScale * 100f).roundToInt()}%",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = { splitZoomScale = (splitZoomScale + 0.15f).coerceIn(0.75f, 2.25f) },
                                                        enabled = splitZoomScale < 2.24f,
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .testTag("review_split_zoom_in")
                                                    ) {
                                                        Icon(
                                                            Icons.Outlined.ZoomIn,
                                                            contentDescription = "Zoom in split diff",
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (selected.hunks.isNotEmpty()) {
                            items(selected.hunks, key = { "${selected.id}_${it.index}" }) { hunk ->
                                if (isSplitView) {
                                    SplitDiffHunkCard(
                                        hunk = hunk,
                                        filePath = selected.relativePath,
                                        interactive = true,
                                        softWrap = splitSoftWrap,
                                        zoomScale = splitZoomScale,
                                        onZoomChange = { splitZoomScale = it },
                                        syncHorizontalScroll = splitSyncScroll,
                                        scrollResetNonce = splitScrollResetNonce,
                                        onAccept = { onHunkDecision(selected.id, hunk.index, HunkDecision.ACCEPTED) },
                                        onReject = { onHunkDecision(selected.id, hunk.index, HunkDecision.REJECTED) }
                                    )
                                } else {
                                    UnifiedDiffHunkCard(
                                        hunk = hunk,
                                        filePath = selected.relativePath,
                                        interactive = true,
                                        onAccept = { onHunkDecision(selected.id, hunk.index, HunkDecision.ACCEPTED) },
                                        onReject = { onHunkDecision(selected.id, hunk.index, HunkDecision.REJECTED) }
                                    )
                                }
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
