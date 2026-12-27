package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.ProviderProfile
import com.example.core.model.SessionStatus
import com.example.core.model.TaskSession
import com.example.core.model.Workspace
import com.example.core.storage.WorkspaceTemplate
import com.example.core.tools.SessionAnalyticsCalculator
import com.example.ui.components.NewWorkspaceWizardDialog
import com.example.ui.components.StatusBadge
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    workspaces: List<Workspace>,
    activeWorkspace: Workspace?,
    sessions: List<TaskSession>,
    providers: List<ProviderProfile>,
    pendingReviewCount: Int,
    changedFilesCount: Int,
    totalTokens: Int,
    gitBranch: String?,
    onSelectWorkspace: (Workspace) -> Unit,
    onOpenSafTree: (Uri) -> Unit,
    onImportZip: (Uri) -> Unit,
    onCreateFromTemplate: (String, WorkspaceTemplate, Boolean) -> Unit,
    onCloneGitWorkspace: (String, String?) -> Unit,
    onNewTask: () -> Unit,
    onOpenSession: (TaskSession) -> Unit,
    onDeleteSession: (String) -> Unit,
    onOpenProviders: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenGit: () -> Unit
) {
    val ext = LocalAnvilColors.current
    val safLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onOpenSafTree(uri)
    }
    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportZip(uri)
    }
    var showNewWorkspaceWizard by remember { mutableStateOf(false) }

    if (showNewWorkspaceWizard) {
        NewWorkspaceWizardDialog(
            onCreateTemplate = onCreateFromTemplate,
            onCloneGit = onCloneGitWorkspace,
            onDismiss = { showNewWorkspaceWizard = false }
        )
    }

    val defaultProvider = providers.firstOrNull { it.isDefault } ?: providers.firstOrNull()
    val timeFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Compact Workspace Spotlight
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.linearGradient(
                            colors = if (ext.isDark) {
                                listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                            } else {
                                listOf(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.surface
                                )
                            }
                        )
                    )
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "OBSIDIAN FORGE",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (gitBranch != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.78f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .border(1.dp, ext.borderSubtle, RoundedCornerShape(8.dp))
                                    .clickable(onClick = onOpenGit)
                            ) {
                                Text(
                                    text = "⎇ $gitBranch",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = activeWorkspace?.name ?: "Anvil Code",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = defaultProvider?.let { "${it.displayName} • ${it.modelName}" }
                            ?: "No LLM provider configured yet",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(onClick = onNewTask, modifier = Modifier.testTag("home_new_task_button")) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Task")
                        }
                        FilledTonalButton(
                            onClick = { showNewWorkspaceWizard = true },
                            modifier = Modifier.testTag("home_new_workspace_button")
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New / Clone")
                        }
                    }
                }
            }
        }

        // 2. Quick-switch workspace pills
        if (workspaces.size > 1) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    workspaces.forEach { ws ->
                        FilterChip(
                            selected = ws.id == activeWorkspace?.id,
                            onClick = { onSelectWorkspace(ws) },
                            leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(ws.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }
        }

        // 3. Crisp 2x2 Studio Metrics Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    StudioMetricCard(
                        title = "Pending Reviews",
                        value = "$pendingReviewCount",
                        icon = Icons.Outlined.RateReview,
                        accent = if (pendingReviewCount > 0) ext.warning else MaterialTheme.colorScheme.primary,
                        onClick = onOpenReview,
                        testTag = "home_metric_reviews",
                        modifier = Modifier.weight(1f)
                    )
                    StudioMetricCard(
                        title = "Changed Files",
                        value = "$changedFilesCount",
                        icon = Icons.Outlined.FolderOpen,
                        accent = if (changedFilesCount > 0) ext.success else MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = if (activeWorkspace?.isGitRepo == true) onOpenGit else onOpenReview,
                        testTag = "home_metric_changed",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    StudioMetricCard(
                        title = "Total Tokens",
                        value = SessionAnalyticsCalculator.formatCompactTokens(totalTokens),
                        icon = Icons.Outlined.Analytics,
                        accent = ext.reasoning,
                        onClick = onOpenAnalytics,
                        testTag = "home_metric_tokens",
                        modifier = Modifier.weight(1f)
                    )
                    StudioMetricCard(
                        title = "Providers Ready",
                        value = "${providers.size}",
                        icon = Icons.Outlined.Hub,
                        accent = if (providers.isNotEmpty()) MaterialTheme.colorScheme.primary else ext.warning,
                        onClick = onOpenProviders,
                        testTag = "home_metric_providers",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 4. Workspaces
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Workspaces", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { safLauncher.launch(null) },
                        modifier = Modifier.testTag("open_folder_saf_button")
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("SAF")
                    }
                    OutlinedButton(
                        onClick = { zipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed")) },
                        modifier = Modifier.testTag("import_zip_button")
                    ) {
                        Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ZIP")
                    }
                }
            }
        }

        items(workspaces, key = { it.id }) { ws ->
            val selected = ws.id == activeWorkspace?.id
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
                    else MaterialTheme.colorScheme.surfaceContainer
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else ext.borderSubtle,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable { onSelectWorkspace(ws) }
                    .testTag("workspace_card_${ws.id}")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ws.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = buildString {
                                append(if (ws.kind.name == "SAF_TREE") "SAF Folder" else "Local Private")
                                if (ws.isGitRepo) append(" • Git")
                                if (selected) append(" • Active")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // 5. Recent Sessions
        item {
            Spacer(Modifier.height(2.dp))
            Text("Recent Tasks", style = MaterialTheme.typography.titleLarge)
        }

        if (sessions.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp)
                        )
                        Text("No tasks yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (providers.isEmpty()) "Open More → Providers to add a key, then tap New Task."
                            else "Try Agent mode, Architect→Coder Council, or Arena comparison.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(sessions, key = { it.id }) { session ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
                        .clickable { onOpenSession(session) }
                        .testTag("session_card_${session.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    session.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                StatusBadge(session.status)
                            }
                            Text(
                                text = "Step ${session.stepCount}/${session.limits.maxSteps} • ${SessionAnalyticsCalculator.formatCompactTokens(session.usage.totalTokens)} tok • ${timeFmt.format(Date(session.updatedAtMs))}" +
                                    if (session.status == SessionStatus.INTERRUPTED) " • Resume" else "",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDeleteSession(session.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete session", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioMetricCard(
    title: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                value,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        }
    }
}
