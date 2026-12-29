package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Rule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.agent.DuplicateBlockGroup
import com.example.core.agent.RefactorCleanupPlan
import com.example.core.agent.RefactorFinding
import com.example.core.agent.RefactorFindingCategory
import com.example.core.agent.RefactorScanReport
import com.example.core.agent.RefactorSeverity
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

/**
 * Interactive Autonomous Code Refactoring Agent dialog.
 * Scans project source files for code smells, long methods, dead code, and duplication,
 * and launches one-tap automated cleanup plans (both safe offline patches and AI agent runs).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RefactorAgentDialog(
    workspaceName: String,
    hasProvider: Boolean,
    report: RefactorScanReport?,
    isScanning: Boolean,
    isExecuting: Boolean,
    lastStatusMessage: String?,
    stagedPendingCount: Int,
    onScan: () -> Unit,
    onExecutePlan: (RefactorCleanupPlan) -> Unit,
    onExecuteAll: () -> Unit,
    onJumpToFile: (String, Int) -> Unit,
    onOpenReview: () -> Unit,
    onOpenProviders: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalAnvilColors.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Plans, 1=Long Methods, 2=Duplicates, 3=Smells

    LaunchedEffect(workspaceName) {
        if (report == null && !isScanning) {
            onScan()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(min = 460.dp, max = 800.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, ext.borderSubtle, RoundedCornerShape(24.dp)),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CleaningServices,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Autonomous Refactoring Agent",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$workspaceName • Heuristic AST & duplication audit",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onScan,
                        enabled = !isScanning && !isExecuting,
                        modifier = Modifier.testTag("refactor_dialog_rescan")
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Rescan workspace")
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("refactor_dialog_close")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close refactoring agent")
                    }
                }

                if (isScanning || isExecuting) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                // Health Header + Quick Actions
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (report != null) {
                        val healthColor = when {
                            report.healthScore >= 80 -> ext.success
                            report.healthScore >= 55 -> ext.warning
                            else -> ext.danger
                        }
                        GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(healthColor.copy(alpha = 0.16f))
                                        .border(2.dp, healthColor, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${report.healthScore}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = healthColor
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = when {
                                            report.findings.isEmpty() -> "Workspace looks clean"
                                            report.healthScore >= 80 -> "Good structural health"
                                            report.healthScore >= 55 -> "Moderate refactoring debt"
                                            else -> "High complexity & duplication hotspots"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${report.filesScanned} file(s) • ${report.longMethodCount} long method(s) • ${report.duplicationGroupCount} duplicate block(s) • ${report.smellCount + report.deadCodeCount} smell(s)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = onScan,
                                    enabled = !isScanning && !isExecuting,
                                    modifier = Modifier.testTag("refactor_scan_button")
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isScanning) "Scanning…" else "Scan Workspace")
                                }
                                if (report.plans.isNotEmpty()) {
                                    Button(
                                        onClick = onExecuteAll,
                                        enabled = !isScanning && !isExecuting,
                                        modifier = Modifier.testTag("refactor_auto_clean_all_button")
                                    ) {
                                        Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            if (hasProvider) "Auto-Clean All (${report.plans.size})"
                                            else "Run Offline Fixes"
                                        )
                                    }
                                }
                                if (!hasProvider) {
                                    OutlinedButton(onClick = onOpenProviders) {
                                        Text("Add Provider for AI Plans")
                                    }
                                }
                            }
                        }
                    } else if (isScanning) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            Text(
                                "Scanning project files for code smells, long methods & duplication…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (!lastStatusMessage.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = lastStatusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                if (stagedPendingCount > 0) {
                                    TextButton(
                                        onClick = onOpenReview,
                                        modifier = Modifier.testTag("refactor_open_review_btn")
                                    ) {
                                        Text("Review ($stagedPendingCount)")
                                    }
                                }
                            }
                        }
                    }
                }

                // Category Tabs
                val longMethods = remember(report) {
                    report?.findings?.filter { it.category == RefactorFindingCategory.LONG_METHOD }.orEmpty()
                }
                val dupGroups = remember(report) { report?.duplicateGroups.orEmpty() }
                val smells = remember(report) {
                    report?.findings?.filter {
                        it.category == RefactorFindingCategory.CODE_SMELL ||
                            it.category == RefactorFindingCategory.DEAD_CODE
                    }.orEmpty()
                }
                val plans = remember(report) { report?.plans.orEmpty() }

                PrimaryScrollableTabRow(
                    selectedTabIndex = selectedTab,
                    edgePadding = 12.dp
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Plans (${plans.size})") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Long Methods (${longMethods.size})") }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Duplication (${dupGroups.size})") }
                    )
                    Tab(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        text = { Text("Smells (${smells.size})") }
                    )
                }

                // Scrollable Body
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (selectedTab) {
                        0 -> {
                            if (plans.isEmpty() && !isScanning) {
                                item {
                                    EmptyRefactorState(
                                        title = "No cleanup plans needed",
                                        subtitle = "All scanned source files are within complexity, length, and duplication thresholds."
                                    )
                                }
                            } else {
                                items(plans, key = { it.id }) { plan ->
                                    CleanupPlanCard(
                                        plan = plan,
                                        hasProvider = hasProvider,
                                        isExecuting = isExecuting,
                                        findingsById = remember(report) {
                                            report?.findings?.associateBy { it.id }.orEmpty()
                                        },
                                        onRunPlan = { onExecutePlan(plan) },
                                        onJumpToFile = onJumpToFile
                                    )
                                }
                            }
                        }
                        1 -> {
                            if (longMethods.isEmpty()) {
                                item {
                                    EmptyRefactorState(
                                        title = "No oversized methods detected",
                                        subtitle = "All parsed functions are 60 lines or fewer."
                                    )
                                }
                            } else {
                                items(longMethods, key = { it.id }) { finding ->
                                    RefactorFindingCard(
                                        finding = finding,
                                        onJumpToFile = onJumpToFile
                                    )
                                }
                            }
                        }
                        2 -> {
                            if (dupGroups.isEmpty()) {
                                item {
                                    EmptyRefactorState(
                                        title = "No significant duplication detected",
                                        subtitle = "No repeated multi-line code blocks found across source files."
                                    )
                                }
                            } else {
                                items(dupGroups, key = { it.id }) { group ->
                                    DuplicateGroupCard(
                                        group = group,
                                        onJumpToFile = onJumpToFile
                                    )
                                }
                            }
                        }
                        3 -> {
                            if (smells.isEmpty()) {
                                item {
                                    EmptyRefactorState(
                                        title = "No complexity or dead-code smells",
                                        subtitle = "No deep nesting, excessive parameters, god classes, or unused imports flagged."
                                    )
                                }
                            } else {
                                items(smells, key = { it.id }) { finding ->
                                    RefactorFindingCard(
                                        finding = finding,
                                        onJumpToFile = onJumpToFile
                                    )
                                }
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
private fun CleanupPlanCard(
    plan: RefactorCleanupPlan,
    hasProvider: Boolean,
    isExecuting: Boolean,
    findingsById: Map<String, RefactorFinding>,
    onRunPlan: () -> Unit,
    onJumpToFile: (String, Int) -> Unit
) {
    val ext = LocalAnvilColors.current
    var expanded by remember { mutableStateOf(false) }
    val sevColor = when (plan.prioritySeverity) {
        RefactorSeverity.HIGH -> ext.danger
        RefactorSeverity.MEDIUM -> ext.warning
        RefactorSeverity.LOW -> ext.success
    }
    val canRun = !isExecuting && (plan.canAutoApplyOffline || hasProvider)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.borderSubtle, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = when (plan.category) {
                        RefactorFindingCategory.DEAD_CODE -> Icons.Outlined.DeleteOutline
                        RefactorFindingCategory.DUPLICATION -> Icons.Outlined.ContentCopy
                        RefactorFindingCategory.LONG_METHOD -> Icons.AutoMirrored.Outlined.Rule
                        RefactorFindingCategory.CODE_SMELL -> Icons.Outlined.WarningAmber
                    },
                    contentDescription = null,
                    tint = sevColor,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = plan.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${plan.category.label} • ${plan.estimatedEffort}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = sevColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = if (plan.canAutoApplyOffline) "Safe Offline" else plan.prioritySeverity.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = sevColor,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = plan.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                plan.targetFiles.take(4).forEach { filePath ->
                    FilterChip(
                        selected = false,
                        onClick = { onJumpToFile(filePath, 1) },
                        label = {
                            Text(
                                text = filePath.substringAfterLast('/'),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
                if (plan.targetFiles.size > 4) {
                    Text(
                        text = "+${plan.targetFiles.size - 4} more",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }
            }

            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    plan.findingIds.take(8).forEach { fid ->
                        findingsById[fid]?.let { f ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJumpToFile(f.filePath, f.startLine) }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${f.filePath}:${f.startLine} — ${f.title}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Hide Targets" else "Inspect ${plan.findingIds.size} Finding(s)")
                }
                Button(
                    onClick = onRunPlan,
                    enabled = canRun,
                    modifier = Modifier.testTag("refactor_run_plan_${plan.id}")
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        when {
                            plan.canAutoApplyOffline -> "Apply 1-Tap Fix"
                            hasProvider -> "Run AI Refactor"
                            else -> "Needs Provider"
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RefactorFindingCard(
    finding: RefactorFinding,
    onJumpToFile: (String, Int) -> Unit
) {
    val ext = LocalAnvilColors.current
    val sevColor = when (finding.severity) {
        RefactorSeverity.HIGH -> ext.danger
        RefactorSeverity.MEDIUM -> ext.warning
        RefactorSeverity.LOW -> ext.success
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
            .clickable { onJumpToFile(finding.filePath, finding.startLine) }
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = finding.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = finding.severity.label.uppercase(),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = sevColor,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "${finding.filePath}:${finding.startLine}${if (finding.endLine > finding.startLine) "-${finding.endLine}" else ""}",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = finding.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Suggestion: ${finding.suggestion}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DuplicateGroupCard(
    group: DuplicateBlockGroup,
    onJumpToFile: (String, Int) -> Unit
) {
    val ext = LocalAnvilColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${group.lineCount}-line repeated block (${group.occurrences.size} places)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "DUPLICATION",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = ext.warning,
                    fontWeight = FontWeight.Bold
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                group.occurrences.forEach { loc ->
                    FilterChip(
                        selected = false,
                        onClick = { onJumpToFile(loc.filePath, loc.startLine) },
                        label = {
                            Text(
                                "${loc.filePath.substringAfterLast('/')}:${loc.startLine}-${loc.endLine}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp
                            )
                        }
                    )
                }
            }
            if (group.previewSnippet.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ext.codeSurface)
                        .padding(10.dp)
                ) {
                    Text(
                        text = group.previewSnippet,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyRefactorState(
    title: String,
    subtitle: String
) {
    val ext = LocalAnvilColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = ext.success,
            modifier = Modifier.size(36.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
