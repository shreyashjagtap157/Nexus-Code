package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.tools.FileDiffStats
import com.example.core.tools.TotalDiffSummary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

@Composable
fun DiffSummaryBar(
    summary: TotalDiffSummary,
    showWarningFilter: Boolean = false,
    onlyWarnings: Boolean = false,
    onToggleWarningsOnly: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, ext.borderSubtle, RoundedCornerShape(10.dp))
            .testTag("diff_summary_bar")
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${summary.fileCount} file${if (summary.fileCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "+${summary.totalAdded}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = ext.diffAddText
                )
                Text(
                    text = "-${summary.totalRemoved}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = ext.diffRemoveText
                )
                Spacer(Modifier.weight(1f))
                if (summary.totalHunks > 0 && showWarningFilter) {
                    Text(
                        text = "${summary.decidedHunks}/${summary.totalHunks} hunks",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (showWarningFilter && summary.warningCount > 0 && onToggleWarningsOnly != null) {
                    FilterChip(
                        selected = onlyWarnings,
                        onClick = onToggleWarningsOnly,
                        leadingIcon = {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, modifier = Modifier.size(14.dp), tint = ext.warning)
                        },
                        label = { Text("${summary.warningCount}") }
                    )
                }
            }
            if (summary.totalHunks > 0 && showWarningFilter) {
                LinearProgressIndicator(
                    progress = { summary.decidedHunks.toFloat() / summary.totalHunks.coerceAtLeast(1) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }
        }
    }
}

@Composable
fun ChangedFilesChipRail(
    files: List<FileDiffStats>,
    selectedId: String?,
    onSelect: (FileDiffStats) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        files.forEach { file ->
            val isSel = file.id == selectedId
            Surface(
                color = if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                else MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .border(
                        width = if (isSel) 1.5.dp else 1.dp,
                        color = if (isSel) MaterialTheme.colorScheme.primary else ext.borderSubtle,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelect(file) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (file.hasWarning) {
                        Icon(
                            Icons.Outlined.WarningAmber,
                            contentDescription = "Needs attention",
                            tint = ext.warning,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = file.path.substringAfterLast('/'),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "+${file.added}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = ext.diffAddText
                    )
                    Text(
                        text = "-${file.removed}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = ext.diffRemoveText
                    )
                    Spacer(Modifier.width(2.dp))
                }
            }
        }
    }
}
