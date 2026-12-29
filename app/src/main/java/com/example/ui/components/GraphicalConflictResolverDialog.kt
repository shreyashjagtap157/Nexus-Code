package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMerge
import androidx.compose.material.icons.automirrored.outlined.NavigateBefore
import androidx.compose.material.icons.automirrored.outlined.NavigateNext
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.enterprise.EnterpriseGitExtras.ConflictResolution
import com.example.enterprise.MergeConflictBlock
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

private enum class ConflictPickMode(val label: String) {
    OURS("Keep Ours"),
    THEIRS("Accept Theirs"),
    BOTH("Ours + Theirs"),
    THEIRS_THEN_OURS("Theirs + Ours"),
    CUSTOM("Custom Edit")
}

/**
 * Interactive graphical merge conflict resolution workbench with 3-way visual diff panes,
 * file & hunk navigation, live merged output preview, custom inline editor, and merge commit completion.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GraphicalConflictResolverDialog(
    conflicts: List<MergeConflictBlock>,
    currentBranch: String?,
    isMergingState: Boolean,
    initialFilePath: String? = null,
    onResolveStandard: (filePath: String, blockIndexInFile: Int, resolution: ConflictResolution) -> Unit,
    onResolveCustom: (filePath: String, blockIndexInFile: Int, customText: String) -> Unit,
    onOpenInEditor: (filePath: String, line: Int) -> Unit,
    onAskAiAgent: (prompt: String) -> Unit,
    onCompleteMergeCommit: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalAnvilColors.current
    val grouped = remember(conflicts) { conflicts.groupBy { it.filePath } }
    val fileList = remember(grouped) { grouped.keys.toList() }

    var selectedFile by remember(fileList, initialFilePath) {
        mutableStateOf(
            initialFilePath?.takeIf { it in fileList } ?: fileList.firstOrNull().orEmpty()
        )
    }
    LaunchedEffect(fileList) {
        if (selectedFile !in fileList && fileList.isNotEmpty()) {
            selectedFile = fileList.first()
        }
    }

    val fileBlocks = grouped[selectedFile].orEmpty()
    var hunkIndex by remember(selectedFile, fileBlocks.size) { mutableIntStateOf(0) }
    val safeHunkIdx = hunkIndex.coerceIn(0, (fileBlocks.size - 1).coerceAtLeast(0))
    val currentBlock = fileBlocks.getOrNull(safeHunkIdx)

    var pickMode by remember(selectedFile, safeHunkIdx, currentBlock) {
        mutableStateOf(ConflictPickMode.OURS)
    }
    var customMergedText by remember(selectedFile, safeHunkIdx, currentBlock) {
        mutableStateOf(
            currentBlock?.let { b ->
                listOf(b.ours, b.theirs).filter { it.isNotEmpty() }.joinToString("\n")
            }.orEmpty()
        )
    }

    val previewText = remember(currentBlock, pickMode, customMergedText) {
        if (currentBlock == null) "" else when (pickMode) {
            ConflictPickMode.OURS -> currentBlock.ours
            ConflictPickMode.THEIRS -> currentBlock.theirs
            ConflictPickMode.BOTH -> listOf(currentBlock.ours, currentBlock.theirs)
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            ConflictPickMode.THEIRS_THEN_OURS -> listOf(currentBlock.theirs, currentBlock.ours)
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            ConflictPickMode.CUSTOM -> customMergedText
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ObsidianGlassDialogSurface(
            maxHeight = 760.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(vertical = 16.dp)
                .testTag("git_conflict_prompt_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.CallMerge,
                        contentDescription = null,
                        tint = if (conflicts.isEmpty()) ext.success else ext.danger,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (conflicts.isEmpty()) {
                                "All Merge Conflicts Resolved"
                            } else {
                                "Graphical Conflict Workbench (${conflicts.size} remaining)"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (conflicts.isEmpty()) ext.success else ext.danger
                        )
                        if (currentBlock != null) {
                            Text(
                                text = "${currentBlock.filePath} • lines ${currentBlock.startLine}–${currentBlock.endLine} (${currentBranch ?: "HEAD"})",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close conflict resolution workbench")
                    }
                }

                if (conflicts.isEmpty() || currentBlock == null) {
                    GlassSurfaceCard(
                        accentBorder = ext.success.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = ext.success,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Every conflict marker has been resolved cleanly.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (isMergingState) {
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = onCompleteMergeCommit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("graphical_complete_merge_button")
                            ) {
                                Text("Complete Merge Commit")
                            }
                        }
                    }
                    return@Column
                }

                // Conflicted file selector rail
                if (fileList.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        fileList.forEach { path ->
                            val count = grouped[path]?.size ?: 0
                            FilterChip(
                                selected = path == selectedFile,
                                onClick = { selectedFile = path; hunkIndex = 0 },
                                label = {
                                    Text(
                                        "${path.substringAfterLast('/')} ($count)",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp
                                    )
                                }
                            )
                        }
                    }
                }

                // Hunk pager inside active file
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Hunk ${safeHunkIdx + 1} of ${fileBlocks.size}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (fileBlocks.size > 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                enabled = safeHunkIdx > 0,
                                onClick = { hunkIndex = (safeHunkIdx - 1).coerceAtLeast(0) }
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.NavigateBefore, contentDescription = "Previous conflict hunk")
                            }
                            IconButton(
                                enabled = safeHunkIdx < fileBlocks.lastIndex,
                                onClick = { hunkIndex = (safeHunkIdx + 1).coerceAtMost(fileBlocks.lastIndex) }
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.NavigateNext, contentDescription = "Next conflict hunk")
                            }
                        }
                    }
                }

                // OURS Diff Card
                ConflictPaneCard(
                    title = "OURS • ${currentBlock.oursLabel}",
                    badge = "${currentBlock.ours.lines().size}L",
                    accent = ext.diffAddText,
                    fill = ext.diffAddBg.copy(alpha = 0.28f),
                    code = currentBlock.ours,
                    isSelectedSource = pickMode == ConflictPickMode.OURS || pickMode == ConflictPickMode.BOTH || pickMode == ConflictPickMode.THEIRS_THEN_OURS
                )

                // Optional Common Ancestor (diff3) Card
                if (currentBlock.base.isNotBlank()) {
                    ConflictPaneCard(
                        title = "COMMON ANCESTOR (BASE)",
                        badge = "${currentBlock.base.lines().size}L",
                        accent = MaterialTheme.colorScheme.onSurfaceVariant,
                        fill = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
                        code = currentBlock.base,
                        isSelectedSource = false
                    )
                }

                // THEIRS Diff Card
                ConflictPaneCard(
                    title = "THEIRS • ${currentBlock.theirsLabel}",
                    badge = "${currentBlock.theirs.lines().size}L",
                    accent = ext.warning,
                    fill = ext.warning.copy(alpha = 0.14f),
                    code = currentBlock.theirs,
                    isSelectedSource = pickMode == ConflictPickMode.THEIRS || pickMode == ConflictPickMode.BOTH || pickMode == ConflictPickMode.THEIRS_THEN_OURS
                )

                // Visual resolution strategy selector
                Text(
                    "Resolution Strategy",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ConflictPickMode.entries.forEach { mode ->
                        FilterChip(
                            selected = pickMode == mode,
                            onClick = {
                                pickMode = mode
                                if (mode == ConflictPickMode.CUSTOM && customMergedText.isBlank()) {
                                    customMergedText = listOf(currentBlock.ours, currentBlock.theirs)
                                        .filter { it.isNotEmpty() }
                                        .joinToString("\n")
                                }
                            },
                            leadingIcon = if (mode == ConflictPickMode.CUSTOM) {
                                { Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            } else null,
                            label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("conflict_mode_${mode.name.lowercase()}")
                        )
                    }
                }

                // Live Merged Result Preview / Custom Inline Editor
                Surface(
                    color = ext.codeSurface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "MERGED OUTPUT PREVIEW (${pickMode.label.uppercase()})",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${previewText.lines().size} line(s)",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (pickMode == ConflictPickMode.CUSTOM) {
                            OutlinedTextField(
                                value = customMergedText,
                                onValueChange = { customMergedText = it },
                                label = { Text("Custom merged code") },
                                minLines = 3,
                                maxLines = 10,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("conflict_custom_editor")
                            )
                        } else {
                            Text(
                                text = previewText.ifBlank { "(empty output — conflict lines will be removed)" },
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                    .padding(8.dp)
                            )
                        }
                    }
                }

                // Actions
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            when (pickMode) {
                                ConflictPickMode.OURS -> onResolveStandard(currentBlock.filePath, safeHunkIdx, ConflictResolution.OURS)
                                ConflictPickMode.THEIRS -> onResolveStandard(currentBlock.filePath, safeHunkIdx, ConflictResolution.THEIRS)
                                ConflictPickMode.BOTH -> onResolveStandard(currentBlock.filePath, safeHunkIdx, ConflictResolution.BOTH)
                                ConflictPickMode.THEIRS_THEN_OURS -> onResolveStandard(currentBlock.filePath, safeHunkIdx, ConflictResolution.THEIRS_THEN_OURS)
                                ConflictPickMode.CUSTOM -> onResolveCustom(currentBlock.filePath, safeHunkIdx, customMergedText)
                            }
                        },
                        modifier = Modifier.testTag("conflict_apply_resolution_button")
                    ) {
                        Text("Apply Resolution")
                    }
                    OutlinedButton(onClick = {
                        onDismiss()
                        onOpenInEditor(currentBlock.filePath, currentBlock.startLine)
                    }) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Open File")
                    }
                    FilledTonalButton(onClick = {
                        onDismiss()
                        onAskAiAgent(
                            "Resolve the Git merge conflict in ${currentBlock.filePath} around line ${currentBlock.startLine} cleanly preserving intended behavior from both OURS (${currentBlock.oursLabel}) and THEIRS (${currentBlock.theirsLabel}):\nOURS:\n${currentBlock.ours.take(500)}\nTHEIRS:\n${currentBlock.theirs.take(500)}"
                        )
                    }) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Resolve w/ AI")
                    }
                }
            }
        }
    }
}

@Composable
private fun ConflictPaneCard(
    title: String,
    badge: String,
    accent: Color,
    fill: Color,
    code: String,
    isSelectedSource: Boolean
) {
    Surface(
        color = fill,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelectedSource) 1.4.dp else 0.8.dp,
                color = accent.copy(alpha = if (isSelectedSource) 0.75f else 0.35f),
                shape = RoundedCornerShape(10.dp)
            )
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = badge,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    color = accent
                )
            }
            val lines = remember(code) { code.lines() }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                lines.forEachIndexed { idx, line ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${idx + 1}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = accent.copy(alpha = 0.7f),
                            modifier = Modifier.width(22.dp)
                        )
                        Text(
                            text = line.ifEmpty { " " },
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
