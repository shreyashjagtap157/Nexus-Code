package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.enterprise.CommitDagNode
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import kotlin.math.abs

/**
 * Tier 6 Feature 61: Interactive DAG branch graph visualizer rendered on Canvas.
 */
@Composable
fun BranchGraphView(
    nodes: List<CommitDagNode>,
    onSelectCommit: (CommitDagNode) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val laneColors = listOf(
        MaterialTheme.colorScheme.primary,
        ext.success,
        ext.warning,
        ext.reasoning,
        ext.danger,
        Color(0xFF2DD4BF)
    )
    if (nodes.isEmpty()) {
        Text(
            "No commit history available.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(12.dp)
        )
        return
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                Text("Main / Branches", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(ext.warning)
                        .border(2.dp, Color.White, CircleShape)
                )
                Text("Merge", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = "GPG",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 9.sp,
                color = ext.success,
                fontWeight = FontWeight.Bold
            )
        }
        nodes.forEachIndexed { idx, node ->
            val nodeColor = laneColors[node.lane % laneColors.size]
            val hasParentBelow = idx < nodes.lastIndex
            val avatarColor = laneColors[abs(node.author.hashCode()) % laneColors.size]
            val initials = node.author
                .trim()
                .split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
                .take(2)
                .joinToString("") { it.first().uppercase() }
                .ifEmpty { "?" }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(10.dp),
                onClick = { onSelectCommit(node) },
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ext.borderSubtle, RoundedCornerShape(10.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Canvas(modifier = Modifier.width(44.dp).height(34.dp)) {
                        val spacing = 9.dp.toPx()
                        val cx = 7.dp.toPx() + (node.lane.coerceAtMost(3) * spacing)
                        val cy = size.height / 2f
                        if (idx > 0) {
                            drawLine(
                                color = nodeColor.copy(alpha = 0.55f),
                                start = Offset(cx, 0f),
                                end = Offset(cx, cy),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                        if (hasParentBelow) {
                            val nextLane = nodes[idx + 1].lane.coerceAtMost(3)
                            val nx = 7.dp.toPx() + (nextLane * spacing)
                            drawLine(
                                color = laneColors[nextLane % laneColors.size].copy(alpha = 0.55f),
                                start = Offset(cx, cy),
                                end = Offset(nx, size.height),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                        drawCircle(color = nodeColor, radius = 4.5.dp.toPx(), center = Offset(cx, cy))
                        if (node.parentShortIds.size > 1) {
                            drawCircle(color = Color.White, radius = 2.dp.toPx(), center = Offset(cx, cy))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(avatarColor.copy(alpha = 0.22f))
                            .border(1.dp, avatarColor.copy(alpha = 0.65f), CircleShape),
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
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = node.shortId,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = nodeColor
                            )
                            Text(
                                text = node.author,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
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
            }
        }
    }
}
