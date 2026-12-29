package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Difference
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material.icons.outlined.ViewStream
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import com.example.core.tools.WorkspaceReplaceFilePreview
import com.example.core.tools.WorkspaceReplacePreviewReport
import com.example.ui.syntax.SyntaxHighlighter
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import kotlinx.coroutines.delay

/**
 * Full-featured workspace-wide Find & Replace dialog with regex, case-sensitivity,
 * whole-word matching, glob path filters, live syntax-highlighted unified/split diff previews
 * across every matched project file, and selective per-file replacement with Change Journal undo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkspaceFindReplaceDialog(
    workspaceName: String,
    initialQuery: String = "",
    initialReplacement: String = "",
    initialRegex: Boolean = false,
    initialCaseSensitive: Boolean = false,
    report: WorkspaceReplacePreviewReport?,
    isGenerating: Boolean,
    onPreviewDiffs: (
        query: String,
        replacement: String,
        regex: Boolean,
        caseSensitive: Boolean,
        wholeWord: Boolean,
        pathFilterGlob: String
    ) -> Unit,
    onApplyReplace: (
        query: String,
        replacement: String,
        regex: Boolean,
        caseSensitive: Boolean,
        wholeWord: Boolean,
        pathFilterGlob: String,
        includedPaths: Set<String>
    ) -> Unit,
    onOpenFile: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalAnvilColors.current
    var query by remember { mutableStateOf(initialQuery) }
    var replacement by remember { mutableStateOf(initialReplacement) }
    var useRegex by remember { mutableStateOf(initialRegex) }
    var caseSensitive by remember { mutableStateOf(initialCaseSensitive) }
    var wholeWord by remember { mutableStateOf(false) }
    var pathFilterGlob by remember { mutableStateOf("") }
    var splitView by remember { mutableStateOf(false) }
    var confirmApply by remember { mutableStateOf(false) }

    val selectedMap = remember { mutableStateMapOf<String, Boolean>() }
    val expandedMap = remember { mutableStateMapOf<String, Boolean>() }

    // Synchronize file selection & default expansion whenever a fresh diff report arrives
    LaunchedEffect(report) {
        selectedMap.clear()
        expandedMap.clear()
        report?.filePreviews?.forEachIndexed { idx, file ->
            selectedMap[file.relativePath] = true
            expandedMap[file.relativePath] = idx < 3
        }
    }

    // Debounced auto-preview when inputs change
    LaunchedEffect(query, replacement, useRegex, caseSensitive, wholeWord, pathFilterGlob) {
        delay(280L)
        onPreviewDiffs(query, replacement, useRegex, caseSensitive, wholeWord, pathFilterGlob)
    }

    val filePreviews = report?.filePreviews.orEmpty()
    val selectedPaths = filePreviews.filter { selectedMap[it.relativePath] != false }.map { it.relativePath }.toSet()
    val selectedOccurrenceCount = filePreviews
        .filter { it.relativePath in selectedPaths }
        .sumOf { it.replacementsCount }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f)
                .border(1.dp, ext.borderSubtle, RoundedCornerShape(22.dp))
                .testTag("workspace_find_replace_dialog")
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Header
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            Icons.Outlined.FindReplace,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(8.dp).size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Workspace Find & Replace",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "$workspaceName • Regex, glob filters & multi-file diff preview",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { splitView = !splitView },
                        modifier = Modifier.testTag("ws_replace_toggle_split_diff")
                    ) {
                        Icon(
                            if (splitView) Icons.Outlined.ViewStream else Icons.Outlined.ViewColumn,
                            contentDescription = if (splitView) "Switch to unified diff" else "Switch to side-by-side split diff",
                            tint = if (splitView) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("ws_replace_close")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close find and replace dialog")
                    }
                }

                // Inputs
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = {
                            confirmApply = false
                            query = it
                        },
                        label = { Text("Find") },
                        placeholder = { Text(if (useRegex) "e.g. fun\\s+(\\w+)" else "Search text…") },
                        singleLine = true,
                        isError = report?.regexValid == false,
                        modifier = Modifier.weight(1f).testTag("ws_replace_dialog_query")
                    )
                    OutlinedTextField(
                        value = replacement,
                        onValueChange = {
                            confirmApply = false
                            replacement = it
                        },
                        label = { Text("Replace") },
                        placeholder = { Text(if (useRegex) "e.g. suspend fun \$1" else "Replacement…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("ws_replace_dialog_replacement")
                    )
                }

                OutlinedTextField(
                    value = pathFilterGlob,
                    onValueChange = {
                        confirmApply = false
                        pathFilterGlob = it
                    },
                    label = { Text("File glob filter (optional)") },
                    placeholder = { Text("e.g. *.kt, src/**, tests/*.py") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ws_replace_dialog_glob")
                )

                // Match flags
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = useRegex,
                        onClick = { useRegex = !useRegex; confirmApply = false },
                        label = { Text("Regex .*", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("ws_replace_flag_regex")
                    )
                    FilterChip(
                        selected = caseSensitive,
                        onClick = { caseSensitive = !caseSensitive; confirmApply = false },
                        label = { Text("Case Aa", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("ws_replace_flag_case")
                    )
                    FilterChip(
                        selected = wholeWord,
                        onClick = { wholeWord = !wholeWord; confirmApply = false },
                        label = { Text("Whole Word", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("ws_replace_flag_word")
                    )
                    OutlinedButton(
                        onClick = { onPreviewDiffs(query, replacement, useRegex, caseSensitive, wholeWord, pathFilterGlob) },
                        enabled = query.isNotEmpty() && !isGenerating,
                        modifier = Modifier.testTag("ws_replace_refresh_preview")
                    ) {
                        Icon(Icons.Outlined.Difference, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Preview Diffs")
                    }
                }

                if (isGenerating) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (report?.regexValid == false && !report.regexError.isNullOrBlank()) {
                    Surface(
                        color = ext.dangerContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, ext.danger.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    ) {
                        Text(
                            text = "Regex error: ${report.regexError}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = ext.danger,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Summary & Bulk Selection Row
                if (query.isNotEmpty() && report != null && report.regexValid) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${selectedOccurrenceCount}/${report.totalReplacements} match(es) across ${selectedPaths.size}/${report.filesMatched} file(s)" +
                                if (report.skippedProtectedOrBinary > 0) " • ${report.skippedProtectedOrBinary} skipped" else "",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = if (report.filesMatched > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (filePreviews.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = {
                                    filePreviews.forEach { selectedMap[it.relativePath] = true }
                                }) { Text("All", style = MaterialTheme.typography.labelSmall) }
                                TextButton(onClick = {
                                    filePreviews.forEach { selectedMap[it.relativePath] = false }
                                }) { Text("None", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Multi-file Diff Preview List
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (query.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "Enter a search pattern to preview syntax-highlighted diffs across every project file.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else if (!isGenerating && report?.regexValid == true && filePreviews.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "No editable text files match '$query'${if (pathFilterGlob.isNotBlank()) " in '$pathFilterGlob'" else ""}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(filePreviews, key = { it.relativePath }) { preview ->
                            FileReplaceDiffPreviewCard(
                                preview = preview,
                                selected = selectedMap[preview.relativePath] != false,
                                expanded = expandedMap[preview.relativePath] == true,
                                splitView = splitView,
                                onToggleSelect = { checked ->
                                    selectedMap[preview.relativePath] = checked
                                    confirmApply = false
                                },
                                onToggleExpand = {
                                    expandedMap[preview.relativePath] = !(expandedMap[preview.relativePath] == true)
                                },
                                onOpenFile = { onOpenFile(preview.relativePath) }
                            )
                        }
                    }
                }

                // Inline safety confirm or Apply footer
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (confirmApply) "Confirm replacing $selectedOccurrenceCount hit(s)? Undoable in Journal."
                        else "Journal-backed • Respects .gitignore & protected files",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (confirmApply) ext.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onDismiss) { Text("Cancel") }
                        if (confirmApply) {
                            Button(
                                onClick = {
                                    confirmApply = false
                                    onApplyReplace(
                                        query,
                                        replacement,
                                        useRegex,
                                        caseSensitive,
                                        wholeWord,
                                        pathFilterGlob,
                                        selectedPaths
                                    )
                                    onDismiss()
                                },
                                enabled = selectedPaths.isNotEmpty(),
                                modifier = Modifier.testTag("ws_replace_confirm_apply_btn")
                            ) {
                                Text("Confirm Replace (${selectedPaths.size})")
                            }
                        } else {
                            Button(
                                onClick = { confirmApply = true },
                                enabled = selectedPaths.isNotEmpty() && report?.regexValid == true && !isGenerating,
                                modifier = Modifier.testTag("ws_replace_apply_btn")
                            ) {
                                Text("Replace ${selectedPaths.size} File(s)")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileReplaceDiffPreviewCard(
    preview: WorkspaceReplaceFilePreview,
    selected: Boolean,
    expanded: Boolean,
    splitView: Boolean,
    onToggleSelect: (Boolean) -> Unit,
    onToggleExpand: () -> Unit,
    onOpenFile: () -> Unit
) {
    val ext = LocalAnvilColors.current
    val lang = remember(preview.relativePath) { SyntaxHighlighter.detectLanguage(preview.relativePath) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else ext.borderSubtle,
                RoundedCornerShape(14.dp)
            )
            .testTag("ws_replace_file_card_${preview.relativePath}")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = onToggleSelect,
                    modifier = Modifier.testTag("ws_replace_select_${preview.relativePath}")
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onToggleExpand() }
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        preview.relativePath,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${preview.replacementsCount} replacement(s) • ${preview.hunks.size} hunk(s) • $lang",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onOpenFile) {
                    Icon(
                        Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = "Open ${preview.relativePath} in editor",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onToggleExpand) {
                    Icon(
                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse diff" else "Expand diff",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (preview.hunks.isEmpty()) {
                        Text(
                            "Replacement produces identical content (no diff hunks).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        preview.hunks.take(6).forEach { hunk ->
                            if (splitView) {
                                SplitDiffHunkCard(
                                    hunk = hunk,
                                    filePath = preview.relativePath,
                                    interactive = false,
                                    softWrap = false
                                )
                            } else {
                                UnifiedDiffHunkCard(
                                    hunk = hunk,
                                    filePath = preview.relativePath,
                                    interactive = false
                                )
                            }
                        }
                        if (preview.hunks.size > 6) {
                            Text(
                                "…+${preview.hunks.size - 6} additional hunk(s) in ${preview.relativePath}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
