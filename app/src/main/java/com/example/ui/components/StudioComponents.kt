package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.model.UiStylePreset
import com.example.core.model.WorkspaceNote
import com.example.core.provider.ProviderDiagnosticReport
import com.example.core.storage.WorkspaceTemplate
import com.example.ui.syntax.SyntaxHighlighter
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import com.example.ui.theme.LocalGlassThemeConfig
import com.example.ui.theme.LocalUiStylePreset
import com.example.ui.theme.resolveAmbientGlowColor
import com.example.ui.theme.resolveObsidianTintColor

data class CommandAction(
    val id: String,
    val category: String,
    val title: String,
    val subtitle: String = "",
    val shortcut: String = "",
    val icon: ImageVector = Icons.Outlined.Terminal,
    val onExecute: () -> Unit
)

@Composable
fun CommandPaletteDialog(
    actions: List<CommandAction>,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var activeCategory by remember { mutableStateOf("All") }

    val categories = remember(actions) {
        listOf("All") + actions.map { it.category }.distinct().sorted()
    }

    val filtered = remember(query, activeCategory, actions) {
        val q = query.trim().lowercase()
        val byCategory = actions.filter {
            activeCategory == "All" || it.category.equals(activeCategory, ignoreCase = true)
        }
        if (q.isEmpty()) {
            byCategory
        } else {
            byCategory.mapNotNull { act ->
                val titleL = act.title.lowercase()
                val subL = act.subtitle.lowercase()
                val catL = act.category.lowercase()
                val score = when {
                    titleL == q -> 100
                    titleL.startsWith(q) -> 80
                    titleL.contains(q) -> 60
                    subL.contains(q) -> 40
                    catL.contains(q) -> 20
                    else -> return@mapNotNull null
                }
                act to score
            }.sortedByDescending { it.second }.map { it.first }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 600.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                .testTag("command_palette_dialog")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Command Palette",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            "Ctrl+Shift+P",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close command palette")
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Type a command or search actions (editor, git, AI)…") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("command_palette_input")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = activeCategory == cat,
                            onClick = { activeCategory = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    items(filtered, key = { it.id }) { action ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onDismiss()
                                    action.onExecute()
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .testTag("cmd_item_${action.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = action.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    action.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (action.subtitle.isNotBlank()) {
                                    Text(
                                        "${action.category} • ${action.subtitle}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else {
                                    Text(
                                        action.category,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (action.shortcut.isNotBlank()) {
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        action.shortcut,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                "No commands matching \"$query\" in $activeCategory.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioStatusBar(
    workspaceName: String,
    branchName: String?,
    isGitDirty: Boolean,
    providerLabel: String,
    pendingReviewCount: Int,
    tokenCount: Int,
    isRunning: Boolean,
    onWorkspaceClick: () -> Unit,
    onGitClick: () -> Unit,
    onProviderClick: () -> Unit,
    onReviewClick: () -> Unit,
    onBranchClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val glass = LocalGlassThemeConfig.current
    val preset = LocalUiStylePreset.current
    val tintBase = glass.resolveObsidianTintColor(MaterialTheme.colorScheme.surfaceContainerLowest)
    val glowColor = glass.resolveAmbientGlowColor(MaterialTheme.colorScheme.primary)
    val glowFactor = (glass.ambientGlowIntensity / 100f).coerceIn(0f, 1f)
    val bgColor = if (preset == UiStylePreset.SWISS_MONO) {
        MaterialTheme.colorScheme.surfaceContainerLowest
    } else if (ext.isDark) {
        tintBase.copy(alpha = (glass.obsidianTintOpacity / 100f).coerceIn(0.62f, 0.92f))
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f)
    }
    Surface(
        color = bgColor,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 0.8.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        ext.borderSubtle.copy(alpha = 0.45f),
                        glowColor.copy(alpha = (0.28f + 0.35f * glowFactor).coerceIn(0.2f, 0.65f)),
                        ext.borderSubtle.copy(alpha = 0.45f)
                    )
                ),
                shape = androidx.compose.ui.graphics.RectangleShape
            )
            .testTag("studio_status_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatusChip(
                icon = Icons.Outlined.FolderOpen,
                label = workspaceName.ifBlank { "No Workspace" },
                tint = MaterialTheme.colorScheme.primary,
                onClick = onWorkspaceClick
            )
            if (branchName != null) {
                StatusChip(
                    icon = Icons.Rounded.AccountTree,
                    label = if (isGitDirty) "$branchName*" else branchName,
                    tint = if (isGitDirty) ext.warning else ext.success,
                    onClick = onBranchClick ?: onGitClick
                )
            }
            StatusChip(
                icon = Icons.Rounded.Hub,
                label = providerLabel.ifBlank { "No Provider" },
                tint = if (providerLabel.isBlank()) ext.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onProviderClick
            )
            if (pendingReviewCount > 0) {
                StatusChip(
                    icon = Icons.Rounded.RateReview,
                    label = "$pendingReviewCount pending",
                    tint = ext.warning,
                    onClick = onReviewClick
                )
            }
            if (tokenCount > 0) {
                Text(
                    text = "$tokenCount tok",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isRunning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Text(
                        text = "RUNNING",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.sp,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ProjectInstructionsDialog(
    workspaceName: String,
    instructions: String,
    notes: List<WorkspaceNote>,
    onSaveInstructions: (String) -> Unit,
    onSaveNote: (String, String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    var draftRules by remember(instructions) { mutableStateOf(instructions) }
    var noteKey by remember { mutableStateOf("") }
    var noteVal by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 600.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Project Rules & Memory", style = MaterialTheme.typography.titleMedium)
                        Text(workspaceName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close project rules")
                    }
                }
                PrimaryTabRow(selectedTabIndex = tab) {
                    Tab(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        text = { Text("ANVIL.md") },
                        icon = { Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    Tab(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        text = { Text("Notes (${notes.size})") },
                        icon = { Icon(Icons.AutoMirrored.Outlined.Notes, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                Spacer(Modifier.height(12.dp))
                if (tab == 0) {
                    Text(
                        "Injected into every agent, council, and arena prompt for this workspace (ANVIL.md, AGENTS.md, or CLAUDE.md).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = draftRules,
                        onValueChange = { draftRules = it },
                        placeholder = { Text("# Project Guidelines\n- Architecture conventions\n- Test commands\n- Do not modify ...") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        minLines = 8,
                        maxLines = 14,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .testTag("anvil_md_editor")
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onDismiss) { Text("Cancel") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                onSaveInstructions(draftRules)
                                onDismiss()
                            },
                            modifier = Modifier.testTag("save_anvil_md_button")
                        ) { Text("Save ANVIL.md") }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = noteKey,
                            onValueChange = { noteKey = it },
                            label = { Text("Key") },
                            singleLine = true,
                            modifier = Modifier.weight(0.4f)
                        )
                        OutlinedTextField(
                            value = noteVal,
                            onValueChange = { noteVal = it },
                            label = { Text("Value") },
                            singleLine = true,
                            modifier = Modifier.weight(0.6f)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            if (noteKey.isNotBlank()) {
                                onSaveNote(noteKey, noteVal)
                                noteKey = ""
                                noteVal = ""
                            }
                        },
                        enabled = noteKey.isNotBlank(),
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save Note")
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        items(notes, key = { it.key }) { note ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(note.key, style = MaterialTheme.typography.labelLarge, fontFamily = JetBrainsMonoFontFamily)
                                        Text(note.value, style = MaterialTheme.typography.bodySmall)
                                    }
                                    IconButton(onClick = { onDeleteNote(note.key) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete note ${note.key}")
                                    }
                                }
                            }
                        }
                        if (notes.isEmpty()) {
                            item {
                                Text(
                                    "No workspace memory notes yet. The agent can record notes via record_note or you can add them above.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DiagnosticsReportDialog(
    isRunning: Boolean,
    report: ProviderDiagnosticReport?,
    onDismiss: () -> Unit
) {
    val ext = LocalAnvilColors.current
    AlertDialog(
        onDismissRequest = { if (!isRunning) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isRunning) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else if (report?.overallPassed == true) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = ext.success)
                } else {
                    Icon(Icons.Rounded.Error, contentDescription = null, tint = ext.danger)
                }
                Text(if (isRunning) "Running Diagnostics…" else "Compatibility Report")
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isRunning) {
                    Text(
                        "Probing URL security, models endpoint, 1-token completion, SSE streaming, and tool-call schema…",
                        style = MaterialTheme.typography.bodySmall
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else if (report != null) {
                    Text(
                        report.targetLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    val passCount = report.checks.count { it.passed }
                    Text(
                        "$passCount / ${report.checks.size} checks passed",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (report.overallPassed) ext.success else ext.warning
                    )
                    HorizontalDivider()
                    report.checks.forEach { chk ->
                        Surface(
                            color = if (chk.passed) ext.successContainer.copy(alpha = 0.45f) else ext.dangerContainer.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (chk.passed) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
                                        contentDescription = if (chk.passed) "Passed" else "Failed",
                                        tint = if (chk.passed) ext.success else ext.danger,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        chk.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "${chk.latencyMs} ms",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    chk.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !isRunning) { Text("Close") }
        }
    )
}

@Composable
fun NewWorkspaceWizardDialog(
    onCreateTemplate: (name: String, template: WorkspaceTemplate, initGit: Boolean) -> Unit,
    onCloneGit: (url: String, name: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var selectedTemplate by remember { mutableStateOf(WorkspaceTemplate.KOTLIN) }
    var initGit by remember { mutableStateOf(true) }
    var gitUrl by remember { mutableStateOf("") }
    var cloneName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Workspace") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PrimaryTabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Template") })
                    Tab(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        text = { Text("Git Clone") },
                        icon = { Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                if (tab == 0) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Workspace Name") },
                        placeholder = { Text("e.g. Payments Service") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_workspace_name_input")
                    )
                    Text("Choose Starter Template", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WorkspaceTemplate.entries.forEach { tpl ->
                            FilterChip(
                                selected = selectedTemplate == tpl,
                                onClick = { selectedTemplate = tpl },
                                label = { Text(tpl.label) }
                            )
                        }
                    }
                    Text(
                        selectedTemplate.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = initGit, onCheckedChange = { initGit = it })
                        Text("Initialize local Git repo with initial commit", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text(
                        "Clones a public HTTPS Git repository into app-private workspace storage using Eclipse JGit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = gitUrl,
                        onValueChange = { gitUrl = it },
                        label = { Text("HTTPS Repository URL") },
                        placeholder = { Text("https://github.com/org/repo.git") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clone_git_url_input")
                    )
                    OutlinedTextField(
                        value = cloneName,
                        onValueChange = { cloneName = it },
                        label = { Text("Display Name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            if (tab == 0) {
                Button(
                    onClick = {
                        onCreateTemplate(name.ifBlank { selectedTemplate.label }, selectedTemplate, initGit)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("confirm_create_workspace_button")
                ) { Text("Create") }
            } else {
                Button(
                    onClick = {
                        onCloneGit(gitUrl.trim(), cloneName.ifBlank { null })
                        onDismiss()
                    },
                    enabled = gitUrl.trim().startsWith("https://"),
                    modifier = Modifier.testTag("confirm_clone_workspace_button")
                ) { Text("Clone") }
            }
        }
    )
}

@Composable
fun SyntaxHighlightedDiffBlock(
    diffText: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val lines = remember(diffText) { diffText.lines() }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ext.codeSurface)
            .border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 8.dp)
    ) {
        lines.forEach { line ->
            val bg = when {
                line.startsWith("+++") || line.startsWith("---") || line.startsWith("diff --git") -> ext.diffHeaderBg
                line.startsWith("@@") -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                line.startsWith("+") -> ext.diffAddBg
                line.startsWith("-") -> ext.diffRemoveBg
                else -> Color.Transparent
            }
            val fg = when {
                line.startsWith("+++") || line.startsWith("---") || line.startsWith("diff --git") -> MaterialTheme.colorScheme.onSurface
                line.startsWith("@@") -> MaterialTheme.colorScheme.primary
                line.startsWith("+") -> ext.diffAddText
                line.startsWith("-") -> ext.diffRemoveText
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bg)
                    .padding(horizontal = 10.dp, vertical = 1.dp)
            ) {
                if (!line.startsWith("diff ") && !line.startsWith("+++") && !line.startsWith("---") && !line.startsWith("@@") && line.length > 1) {
                    val codePart = if (line.startsWith("+") || line.startsWith("-") || line.startsWith(" ")) line.substring(1) else line
                    val prefix = if (line.startsWith("+") || line.startsWith("-") || line.startsWith(" ")) line.take(1) else ""
                    val highlighted = remember(codePart, ext.isDark) {
                        SyntaxHighlighter.highlight(codePart, SyntaxHighlighter.Language.KOTLIN, ext.isDark)
                    }
                    Row {
                        Text(prefix, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = fg)
                        Text(highlighted, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp)
                    }
                } else {
                    Text(
                        text = line,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = if (line.startsWith("diff ") || line.startsWith("@@")) FontWeight.SemiBold else FontWeight.Normal,
                        color = fg
                    )
                }
            }
        }
    }
}
