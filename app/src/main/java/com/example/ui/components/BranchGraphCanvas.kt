package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMerge
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Difference
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.GitBranchInfo
import com.example.enterprise.CommitDagNode
import com.example.enterprise.EnterpriseGitExtras
import com.example.enterprise.GraphRowTopology
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Interactive visual Git branch & multi-lane commit DAG graph viewer rendered on Compose Canvas.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BranchGraphView(
    nodes: List<CommitDagNode>,
    currentBranch: String? = null,
    branches: List<GitBranchInfo> = emptyList(),
    onSelectCommit: (CommitDagNode) -> Unit = {},
    onCreateBranchAtCommit: (commitId: String, branchName: String) -> Unit = { _, _ -> },
    onCherryPickCommit: (commitId: String) -> Unit = {},
    onCheckoutBranch: (branchName: String) -> Unit = {},
    onMergeBranch: (branchName: String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val copyToClipboard = rememberCopyToClipboard()
    var mergesOnly by remember { mutableStateOf(false) }
    var highlightedBranch by remember { mutableStateOf<String?>(null) }
    var selectedCommitId by remember(nodes) { mutableStateOf<String?>(nodes.firstOrNull()?.fullId) }
    var branchFromCommitTarget by remember { mutableStateOf<CommitDagNode?>(null) }
    var selectedBranchActionTarget by remember { mutableStateOf<GitBranchInfo?>(null) }

    val laneColors = listOf(
        MaterialTheme.colorScheme.primary,
        ext.success,
        ext.warning,
        ext.reasoning,
        ext.danger,
        Color(0xFF2DD4BF)
    )

    branchFromCommitTarget?.let { target ->
        var newBranch by remember { mutableStateOf("branch-${target.shortId}") }
        AlertDialog(
            onDismissRequest = { branchFromCommitTarget = null },
            title = { Text("Create Branch at ${target.shortId}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        target.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                    OutlinedTextField(
                        value = newBranch,
                        onValueChange = { newBranch = it },
                        label = { Text("New branch name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("graph_branch_name_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = newBranch.trim().isNotBlank(),
                    onClick = {
                        onCreateBranchAtCommit(target.fullId, newBranch.trim())
                        branchFromCommitTarget = null
                    },
                    modifier = Modifier.testTag("graph_branch_create_confirm")
                ) { Text("Create & Switch") }
            },
            dismissButton = {
                TextButton(onClick = { branchFromCommitTarget = null }) { Text("Cancel") }
            }
        )
    }

    selectedBranchActionTarget?.let { branch ->
        AlertDialog(
            onDismissRequest = { selectedBranchActionTarget = null },
            title = { Text("Branch • ${branch.name}") },
            text = {
                Text(
                    if (branch.isCurrent) "You are currently on '${branch.name}'."
                    else "Switch working tree to '${branch.name}' or merge it into '${currentBranch ?: "HEAD"}'?",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                if (!branch.isCurrent) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = {
                            onCheckoutBranch(branch.name)
                            selectedBranchActionTarget = null
                        }) { Text("Checkout") }
                        Button(onClick = {
                            onMergeBranch(branch.name)
                            selectedBranchActionTarget = null
                        }) { Text("Merge Into Current") }
                    }
                } else {
                    TextButton(onClick = { selectedBranchActionTarget = null }) { Text("OK") }
                }
            },
            dismissButton = {
                if (!branch.isCurrent) {
                    TextButton(onClick = { selectedBranchActionTarget = null }) { Text("Cancel") }
                }
            }
        )
    }

    if (nodes.isEmpty()) {
        Text(
            "No commit history available yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(12.dp)
        )
        return
    }

    val visibleNodes = remember(nodes, mergesOnly, highlightedBranch) {
        nodes.filter { n ->
            val mergeOk = !mergesOnly || n.parentShortIds.size > 1
            val branchOk = highlightedBranch == null ||
                n.branchLabels.any { it.equals(highlightedBranch, ignoreCase = true) || it.endsWith("/$highlightedBranch") }
            mergeOk && branchOk
        }.ifEmpty { nodes }
    }
    val topologies = remember(visibleNodes) {
        EnterpriseGitExtras.computeGraphRowTopologies(visibleNodes)
    }
    val maxLanes = remember(topologies) {
        ((topologies.maxOfOrNull { it.maxLaneInWindow } ?: 0) + 1).coerceIn(1, 5)
    }
    val railWidth = (18 * maxLanes + 14).dp
    val dateFmt = remember { SimpleDateFormat("MMM d HH:mm", Locale.getDefault()) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("visual_git_commit_graph"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Branch Strip + Graph Legend & Filters
        GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.AccountTree, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text("Visual Branch & Commit Graph", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "${visibleNodes.size} commit(s)",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !mergesOnly && highlightedBranch == null,
                    onClick = { mergesOnly = false; highlightedBranch = null },
                    label = { Text("All Refs", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = mergesOnly,
                    onClick = { mergesOnly = !mergesOnly },
                    label = { Text("Merges", style = MaterialTheme.typography.labelSmall) }
                )
                branches.forEach { b ->
                    val activeFilter = highlightedBranch == b.name
                    FilterChip(
                        selected = activeFilter || b.isCurrent,
                        onClick = {
                            if (activeFilter) {
                                highlightedBranch = null
                            } else {
                                highlightedBranch = b.name
                            }
                        },
                        leadingIcon = if (b.isCurrent) {
                            {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(ext.success)
                                )
                            }
                        } else null,
                        label = {
                            Text(
                                b.name,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp
                            )
                        },
                        trailingIcon = if (!b.isCurrent) {
                            {
                                Icon(
                                    Icons.AutoMirrored.Outlined.CallMerge,
                                    contentDescription = "Branch actions for ${b.name}",
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        } else null
                    )
                }
            }
            if (branches.any { !it.isCurrent }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    branches.filterNot { it.isCurrent }.take(6).forEach { b ->
                        TextButton(
                            onClick = { selectedBranchActionTarget = b }
                        ) {
                            Text(
                                "Actions: ${b.name}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendDot(color = MaterialTheme.colorScheme.primary, label = "HEAD / Active", isRing = true)
                LegendDot(color = ext.warning, label = "Merge Node", isRing = true)
                Text(
                    text = "GPG",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    color = ext.success,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // DAG Commit Rows with seamless Canvas bezier rails
        visibleNodes.forEachIndexed { idx, node ->
            val topo = topologies.getOrNull(idx) ?: GraphRowTopology(
                commitLane = node.lane,
                passingTopLanes = emptyList(),
                passingBottomLanes = emptyList(),
                incomingFromLanes = if (idx > 0) listOf(visibleNodes[idx - 1].lane) else emptyList(),
                outgoingToLanes = if (idx < visibleNodes.lastIndex) listOf(visibleNodes[idx + 1].lane) else emptyList(),
                maxLaneInWindow = maxLanes - 1
            )
            val nodeColor = laneColors[node.lane % laneColors.size]
            val avatarColor = laneColors[abs(node.author.hashCode()) % laneColors.size]
            val initials = node.author
                .trim()
                .split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
                .take(2)
                .joinToString("") { it.first().uppercase() }
                .ifEmpty { "?" }
            val isSelected = selectedCommitId == node.fullId
            val isMerge = node.parentShortIds.size > 1

            Surface(
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)
                },
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    selectedCommitId = if (isSelected) null else node.fullId
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isSelected || node.isHead) 1.2.dp else 0.9.dp,
                        color = when {
                            isSelected -> MaterialTheme.colorScheme.primary
                            node.isHead -> ext.success.copy(alpha = 0.65f)
                            else -> ext.borderSubtle
                        },
                        shape = RoundedCornerShape(12.dp)
                    )
                    .testTag("graph_commit_${node.shortId}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Multi-Lane Graph Rail Canvas
                    Canvas(
                        modifier = Modifier
                            .width(railWidth)
                            .fillMaxHeight()
                    ) {
                        val spacing = 16.dp.toPx()
                        val baseX = 11.dp.toPx()
                        fun laneX(laneIdx: Int): Float = baseX + laneIdx.coerceIn(0, 5) * spacing
                        val cx = laneX(topo.commitLane)
                        val cy = size.height / 2f
                        val strokeW = 2.2.dp.toPx()

                        // Continuous pass-through vertical lanes
                        topo.passingTopLanes.forEach { lane ->
                            if (lane != topo.commitLane) {
                                val lx = laneX(lane)
                                drawLine(
                                    color = laneColors[lane % laneColors.size].copy(alpha = 0.42f),
                                    start = Offset(lx, 0f),
                                    end = Offset(lx, cy),
                                    strokeWidth = strokeW,
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                        topo.passingBottomLanes.forEach { lane ->
                            if (lane != topo.commitLane) {
                                val lx = laneX(lane)
                                drawLine(
                                    color = laneColors[lane % laneColors.size].copy(alpha = 0.42f),
                                    start = Offset(lx, cy),
                                    end = Offset(lx, size.height),
                                    strokeWidth = strokeW,
                                    cap = StrokeCap.Round
                                )
                            }
                        }

                        // Incoming child commits from top edge curving smoothly into this node
                        topo.incomingFromLanes.forEach { fromLane ->
                            val sx = laneX(fromLane)
                            val c = laneColors[fromLane % laneColors.size].copy(alpha = 0.78f)
                            if (fromLane == topo.commitLane) {
                                drawLine(c, Offset(sx, 0f), Offset(cx, cy), strokeWidth = strokeW, cap = StrokeCap.Round)
                            } else {
                                val path = Path().apply {
                                    moveTo(sx, 0f)
                                    cubicTo(sx, cy * 0.45f, cx, cy * 0.55f, cx, cy)
                                }
                                drawPath(path, color = c, style = Stroke(width = strokeW, cap = StrokeCap.Round))
                            }
                        }

                        // Outgoing edges to parent commits curving smoothly to bottom edge
                        topo.outgoingToLanes.forEach { toLane ->
                            val ex = laneX(toLane)
                            val c = laneColors[toLane % laneColors.size].copy(alpha = 0.78f)
                            if (toLane == topo.commitLane) {
                                drawLine(c, Offset(cx, cy), Offset(ex, size.height), strokeWidth = strokeW, cap = StrokeCap.Round)
                            } else {
                                val path = Path().apply {
                                    moveTo(cx, cy)
                                    cubicTo(cx, cy + (size.height - cy) * 0.45f, ex, cy + (size.height - cy) * 0.55f, ex, size.height)
                                }
                                drawPath(path, color = c, style = Stroke(width = strokeW, cap = StrokeCap.Round))
                            }
                        }

                        // Glow halo for HEAD or selected commit
                        if (node.isHead || isSelected) {
                            drawCircle(
                                color = (if (node.isHead) ext.success else nodeColor).copy(alpha = 0.25f),
                                radius = 9.5.dp.toPx(),
                                center = Offset(cx, cy)
                            )
                        }
                        drawCircle(
                            color = nodeColor,
                            radius = if (isMerge) 6.dp.toPx() else 5.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                        if (isMerge) {
                            drawCircle(
                                color = Color.White,
                                radius = 2.4.dp.toPx(),
                                center = Offset(cx, cy)
                            )
                        } else if (node.isHead) {
                            drawCircle(
                                color = ext.success,
                                radius = 7.dp.toPx(),
                                center = Offset(cx, cy),
                                style = Stroke(width = 1.6.dp.toPx())
                            )
                        }
                    }

                    // Commit Details & Interactive Actions
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (node.isHead || node.branchLabels.isNotEmpty() || node.tagLabels.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (node.isHead) {
                                    GraphRefBadge("HEAD", ext.success)
                                }
                                node.branchLabels.take(3).forEach { br ->
                                    GraphRefBadge(br, nodeColor)
                                }
                                node.tagLabels.take(2).forEach { tg ->
                                    GraphRefBadge("tag:$tg", ext.warning, isTag = true)
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(avatarColor.copy(alpha = 0.20f))
                                    .border(1.dp, avatarColor.copy(alpha = 0.6f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = initials,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = avatarColor
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = node.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = if (isSelected) 3 else 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = node.shortId,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = nodeColor
                                    )
                                    Text(
                                        text = node.author,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Text(
                                        text = dateFmt.format(Date(node.timestampMs)),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (node.hasGpgSignature) {
                                        Text(
                                            text = "GPG",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 9.sp,
                                            color = ext.success,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = isSelected) {
                            Column(
                                modifier = Modifier.padding(top = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (node.parentShortIds.isNotEmpty()) {
                                    Text(
                                        "Parents: ${node.parentShortIds.joinToString("  •  ")}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(onClick = { onSelectCommit(node) }) {
                                        Icon(Icons.Outlined.Difference, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Inspect Diff", style = MaterialTheme.typography.labelSmall)
                                    }
                                    OutlinedButton(onClick = { branchFromCommitTarget = node }) {
                                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Branch Here", style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (!node.isHead) {
                                        OutlinedButton(onClick = { onCherryPickCommit(node.fullId) }) {
                                            Icon(Icons.AutoMirrored.Outlined.CallMerge, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Cherry-Pick", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    OutlinedButton(onClick = { copyToClipboard(node.fullId, "Commit SHA") }) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copy SHA", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GraphRefBadge(label: String, tint: Color, isTag: Boolean = false) {
    Surface(
        color = tint.copy(alpha = 0.16f),
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.border(0.8.dp, tint.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (isTag) {
                Icon(Icons.Outlined.LocalOffer, contentDescription = null, tint = tint, modifier = Modifier.size(10.dp))
            }
            Text(
                text = label,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = tint,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String, isRing: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = if (isRing) 0.75f else 1f))
                .then(if (isRing) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape) else Modifier)
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
