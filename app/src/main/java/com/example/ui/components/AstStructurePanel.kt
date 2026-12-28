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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import com.example.enterprise.AstSymbol
import com.example.enterprise.AstSymbolIndexer
import com.example.enterprise.AstTreeNode
import com.example.enterprise.RedTeamFuzzer
import com.example.enterprise.RefactoringSuggestion
import com.example.enterprise.SymbolKind
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

private enum class AstFilterBucket(val label: String) {
    ALL("All"),
    TYPES("Types"),
    FUNCTIONS("Fn"),
    IMPORTS("Imports")
}

private fun AstSymbol.matchesBucket(bucket: AstFilterBucket): Boolean = when (bucket) {
    AstFilterBucket.ALL -> true
    AstFilterBucket.TYPES -> kind in setOf(SymbolKind.CLASS, SymbolKind.INTERFACE, SymbolKind.OBJECT, SymbolKind.ENUM)
    AstFilterBucket.FUNCTIONS -> kind == SymbolKind.FUNCTION
    AstFilterBucket.IMPORTS -> kind == SymbolKind.IMPORT
}

/**
 * Abstract Syntax Tree (AST) code structure navigator panel for the split workspace.
 * Provides instant symbol filtering, collapsible hierarchical structure browsing,
 * complexity badges, safe local refactoring hooks (Rename, Doc Stub, Toggle Visibility,
 * Optimize Imports), and one-tap agent refactoring handoffs.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AstStructurePanel(
    filePath: String,
    content: String,
    activeLine: Int? = null,
    onJumpToLine: (Int) -> Unit,
    onApplyContent: (String) -> Unit,
    onOptimizeImports: () -> Unit,
    onRefactorWithAgent: (String) -> Unit,
    onSaveTestSnippet: ((title: String, code: String) -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val copyToClipboard = rememberCopyToClipboard()
    var query by remember(filePath) { mutableStateOf("") }
    var bucket by remember(filePath) { mutableStateOf(AstFilterBucket.ALL) }
    var activeTab by remember(filePath) { mutableIntStateOf(0) } // 0=Tree, 1=Refactors
    var expandedActionsKey by remember(filePath) { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<AstSymbol?>(null) }
    val collapsedNodes = remember(filePath) { mutableStateMapOf<String, Boolean>() }

    val symbols = remember(content, filePath) {
        AstSymbolIndexer.parseSymbols(content, filePath)
    }
    val filteredSymbols = remember(symbols, query, bucket) {
        val q = query.trim().lowercase()
        symbols.filter { sym ->
            sym.matchesBucket(bucket) && (
                q.isEmpty() ||
                    sym.name.lowercase().contains(q) ||
                    sym.kind.name.lowercase().contains(q) ||
                    (sym.inferredType?.lowercase()?.contains(q) == true)
                )
        }
    }
    val treeRoots = remember(filteredSymbols, query, bucket) {
        if (query.isBlank() && bucket == AstFilterBucket.ALL) {
            AstSymbolIndexer.buildAstTree(filteredSymbols)
        } else {
            // Keep flat matches directly discoverable during search/filter.
            filteredSymbols.map { AstTreeNode(it) }
        }
    }
    val suggestions = remember(content, filePath, activeTab) {
        if (activeTab == 1) AstSymbolIndexer.suggestRefactorings(content, filePath)
        else emptyList()
    }
    val totalFunctions = remember(symbols) { symbols.count { it.kind == SymbolKind.FUNCTION } }
    val totalTypes = remember(symbols) {
        symbols.count { it.kind in setOf(SymbolKind.CLASS, SymbolKind.INTERFACE, SymbolKind.OBJECT, SymbolKind.ENUM) }
    }
    val totalImports = remember(symbols) { symbols.count { it.kind == SymbolKind.IMPORT } }
    val maxComplexity = remember(symbols) { symbols.maxOfOrNull { it.complexity } ?: 1 }
    val isKotlinOrJava = remember(filePath) {
        filePath.substringAfterLast('.', "").lowercase() in setOf("kt", "kts", "java")
    }

    renameTarget?.let { sym ->
        var newName by remember(sym.name, sym.startLine) { mutableStateOf(sym.name) }
        val preview = remember(content, sym.name, newName) {
            AstSymbolIndexer.renameSymbol(content, sym.name, newName)
        }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            icon = { Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null) },
            title = { Text("Rename '${sym.name}'") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Updates identifier occurrences in this file (skips comments and string literals).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("New symbol name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ast_rename_input")
                    )
                    val trimmed = newName.trim()
                    if (trimmed.isNotEmpty() && trimmed != sym.name) {
                        Text(
                            text = "${preview.occurrencesReplaced} occurrence(s) will be updated.",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = if (preview.occurrencesReplaced > 0) ext.success else ext.warning
                        )
                    }
                    TextButton(
                        onClick = {
                            renameTarget = null
                            onRefactorWithAgent(
                                "Safely rename symbol '${sym.name}' (declared in $filePath:${sym.startLine}) to '${trimmed.ifEmpty { "<new_name>" }}' across the workspace, updating all references and imports."
                            )
                        }
                    ) {
                        Text("Cross-file rename with Agent")
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = newName.trim().isNotEmpty() && newName.trim() != sym.name && preview.occurrencesReplaced > 0,
                    onClick = {
                        onApplyContent(preview.updatedContent)
                        renameTarget = null
                    },
                    modifier = Modifier.testTag("ast_rename_confirm")
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .testTag("ast_structure_panel")
    ) {
        // Panel Header
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        Icons.Outlined.AccountTree,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "AST Structure",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "Heuristic",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (onClose != null) {
                        IconButton(onClick = onClose, modifier = Modifier.testTag("ast_panel_close")) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close AST panel", modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    AstMetricPill("$totalTypes types", MaterialTheme.colorScheme.primary)
                    AstMetricPill("$totalFunctions fn", ext.success)
                    AstMetricPill("$totalImports imp", MaterialTheme.colorScheme.onSurfaceVariant)
                    AstMetricPill(
                        "CC max $maxComplexity",
                        when {
                            maxComplexity > 12 -> ext.danger
                            maxComplexity > 6 -> ext.warning
                            else -> ext.success
                        }
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        label = { Text("Tree (${filteredSymbols.size})", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("ast_tab_tree")
                    )
                    FilterChip(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        label = { Text("Refactors", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("ast_tab_refactors")
                    )
                    if (totalImports > 0) {
                        OutlinedButton(
                            onClick = onOptimizeImports,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("ast_optimize_imports_btn")
                        ) {
                            Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Imports", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        HorizontalDivider()

        if (activeTab == 0) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Instant symbol search…", style = MaterialTheme.typography.bodySmall) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ast_symbol_search_input")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AstFilterBucket.entries.forEach { b ->
                        FilterChip(
                            selected = bucket == b,
                            onClick = { bucket = b },
                            label = { Text(b.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
            HorizontalDivider()

            if (treeRoots.isEmpty()) {
                StudioEmptyState(
                    icon = Icons.Outlined.AccountTree,
                    title = "No symbols found",
                    subtitle = if (query.isBlank()) {
                        "This file has no heuristic declarations yet."
                    } else {
                        "No symbols match \"$query\" in this buffer."
                    },
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(
                        items = treeRoots,
                        key = { "${it.symbol.kind}_${it.symbol.name}_${it.symbol.startLine}" }
                    ) { node ->
                        AstTreeBranch(
                            node = node,
                            depth = 0,
                            filePath = filePath,
                            content = content,
                            activeLine = activeLine,
                            isKotlinOrJava = isKotlinOrJava,
                            expandedActionsKey = expandedActionsKey,
                            collapsedNodes = collapsedNodes,
                            onToggleActions = { key ->
                                expandedActionsKey = if (expandedActionsKey == key) null else key
                            },
                            onJumpToLine = onJumpToLine,
                            onRename = { renameTarget = it },
                            onInsertDoc = { sym ->
                                onApplyContent(AstSymbolIndexer.insertDocStub(content, sym, filePath))
                            },
                            onTogglePrivate = { sym ->
                                AstSymbolIndexer.toggleVisibility(content, sym, filePath)?.let(onApplyContent)
                            },
                            onCopyRef = { sym ->
                                copyToClipboard("$filePath:${sym.startLine} (${sym.name})", sym.name)
                            },
                            onRefactorWithAgent = onRefactorWithAgent
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Quick Refactor Hooks", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Local actions apply directly to the editor buffer with full Undo/Redo support.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(onClick = onOptimizeImports) {
                                    Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Optimize Imports", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = {
                                        onRefactorWithAgent(
                                            "Refactor $filePath for clarity and lower cyclomatic complexity while preserving behavior. Show minimal unified diffs."
                                        )
                                    }
                                ) {
                                    Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Agent Refactor", style = MaterialTheme.typography.labelSmall)
                                }
                                if (onSaveTestSnippet != null) {
                                    OutlinedButton(
                                        onClick = {
                                            val stub = RedTeamFuzzer.generateRegressionTests(content, filePath)
                                            val baseName = filePath.substringAfterLast('/').substringBeforeLast('.')
                                            onSaveTestSnippet("${baseName}RegressionTest", stub)
                                        },
                                        modifier = Modifier.testTag("ast_generate_tests_btn")
                                    ) {
                                        Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Generate Tests", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
                if (suggestions.isEmpty()) {
                    item {
                        StudioEmptyState(
                            icon = Icons.Outlined.AutoFixHigh,
                            title = "Clean structure",
                            subtitle = "No high-complexity, long-method, or magic-number refactor suggestions detected in this file."
                        )
                    }
                } else {
                    items(suggestions, key = { "${it.kind}_${it.line}_${it.title}" }) { sug ->
                        RefactorSuggestionCard(
                            suggestion = sug,
                            onJump = { onJumpToLine(sug.line) },
                            onSendToAgent = {
                                onRefactorWithAgent(
                                    "Apply refactoring '${sug.title}' in ${sug.filePath}:${sug.line}. Context: ${sug.preview}"
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AstTreeBranch(
    node: AstTreeNode,
    depth: Int,
    filePath: String,
    content: String,
    activeLine: Int?,
    isKotlinOrJava: Boolean,
    expandedActionsKey: String?,
    collapsedNodes: MutableMap<String, Boolean>,
    onToggleActions: (String) -> Unit,
    onJumpToLine: (Int) -> Unit,
    onRename: (AstSymbol) -> Unit,
    onInsertDoc: (AstSymbol) -> Unit,
    onTogglePrivate: (AstSymbol) -> Unit,
    onCopyRef: (AstSymbol) -> Unit,
    onRefactorWithAgent: (String) -> Unit
) {
    val ext = LocalAnvilColors.current
    val sym = node.symbol
    val nodeKey = "${sym.kind}_${sym.name}_${sym.startLine}"
    val hasChildren = node.children.isNotEmpty()
    val isCollapsed = collapsedNodes[nodeKey] == true
    val actionsExpanded = expandedActionsKey == nodeKey
    val isCurrent = activeLine != null && activeLine in sym.startLine..sym.endLine

    val (kindLabel, kindColor) = when (sym.kind) {
        SymbolKind.CLASS -> "CLS" to MaterialTheme.colorScheme.primary
        SymbolKind.INTERFACE -> "INT" to ext.reasoning
        SymbolKind.OBJECT -> "OBJ" to ext.warning
        SymbolKind.ENUM -> "ENM" to ext.warning
        SymbolKind.FUNCTION -> "FUN" to ext.success
        SymbolKind.IMPORT -> "IMP" to MaterialTheme.colorScheme.onSurfaceVariant
        SymbolKind.VARIABLE -> "VAR" to MaterialTheme.colorScheme.secondary
    }
    val ccColor = when {
        sym.complexity > 12 -> ext.danger
        sym.complexity > 6 -> ext.warning
        else -> ext.success
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = (depth * 14).dp)
                .clip(RoundedCornerShape(10.dp))
                .border(
                    width = 1.dp,
                    color = if (isCurrent || actionsExpanded) kindColor.copy(alpha = 0.65f) else ext.borderSubtle,
                    shape = RoundedCornerShape(10.dp)
                )
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onJumpToLine(sym.startLine) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (hasChildren) {
                        IconButton(
                            onClick = { collapsedNodes[nodeKey] = !isCollapsed }
                        ) {
                            Icon(
                                if (isCollapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                contentDescription = if (isCollapsed) "Expand ${sym.name}" else "Collapse ${sym.name}",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Surface(
                        color = kindColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = kindLabel,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = kindColor,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = sym.name + if (sym.kind == SymbolKind.FUNCTION) "(${sym.parameterCount})" else "",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (sym.isPrivate) {
                                Icon(
                                    Icons.Outlined.Lock,
                                    contentDescription = "Private symbol",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                            if (sym.hasDocComment) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(ext.success)
                                )
                            }
                        }
                        val meta = buildString {
                            append("L${sym.startLine}")
                            if (sym.endLine > sym.startLine) append("-${sym.endLine}")
                            sym.inferredType?.takeIf { it.isNotBlank() }?.let { append(" : $it") }
                            if (sym.calls.isNotEmpty()) append(" • ${sym.calls.size} calls")
                        }
                        Text(
                            text = meta,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (sym.kind == SymbolKind.FUNCTION || sym.complexity > 1) {
                        Surface(
                            color = ccColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "CC${sym.complexity}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                color = ccColor,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (sym.kind != SymbolKind.IMPORT) {
                        IconButton(
                            onClick = { onToggleActions(nodeKey) },
                            modifier = Modifier.testTag("ast_actions_${sym.name}")
                        ) {
                            Icon(
                                Icons.Outlined.AutoFixHigh,
                                contentDescription = "Refactor hooks for ${sym.name}",
                                tint = if (actionsExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                AnimatedVisibility(visible = actionsExpanded && sym.kind != SymbolKind.IMPORT) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ext.codeSurface.copy(alpha = 0.65f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (sym.calls.isNotEmpty()) {
                            Text(
                                text = "Calls: ${sym.calls.take(6).joinToString(", ")}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            HookChip("Rename", Icons.Outlined.DriveFileRenameOutline) { onRename(sym) }
                            if (!sym.hasDocComment) {
                                HookChip("Doc Stub", Icons.Outlined.Description) { onInsertDoc(sym) }
                            }
                            if (isKotlinOrJava) {
                                HookChip(
                                    label = if (sym.isPrivate) "Make Public" else "Make Private",
                                    icon = if (sym.isPrivate) Icons.Outlined.LockOpen else Icons.Outlined.Lock
                                ) { onTogglePrivate(sym) }
                            }
                            HookChip("Copy Ref", Icons.Outlined.ContentCopy) { onCopyRef(sym) }
                            HookChip("Agent Refactor", Icons.Outlined.AutoFixHigh) {
                                onRefactorWithAgent(
                                    "Refactor ${sym.kind.name.lowercase()} '${sym.name}' in $filePath (lines ${sym.startLine}-${sym.endLine}, complexity ${sym.complexity}). Keep behavior identical and propose a minimal diff."
                                )
                            }
                        }
                    }
                }
            }
        }
        if (hasChildren && !isCollapsed) {
            node.children.forEach { child ->
                AstTreeBranch(
                    node = child,
                    depth = depth + 1,
                    filePath = filePath,
                    content = content,
                    activeLine = activeLine,
                    isKotlinOrJava = isKotlinOrJava,
                    expandedActionsKey = expandedActionsKey,
                    collapsedNodes = collapsedNodes,
                    onToggleActions = onToggleActions,
                    onJumpToLine = onJumpToLine,
                    onRename = onRename,
                    onInsertDoc = onInsertDoc,
                    onTogglePrivate = onTogglePrivate,
                    onCopyRef = onCopyRef,
                    onRefactorWithAgent = onRefactorWithAgent
                )
            }
        }
    }
}

@Composable
private fun HookChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.border(1.dp, LocalAnvilColors.current.borderSubtle, RoundedCornerShape(999.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun AstMetricPill(label: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun RefactorSuggestionCard(
    suggestion: RefactoringSuggestion,
    onJump: () -> Unit,
    onSendToAgent: () -> Unit
) {
    val ext = LocalAnvilColors.current
    GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    color = ext.warningContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = suggestion.kind.replace('_', ' '),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = ext.warning,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = "L${suggestion.line}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(suggestion.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(suggestion.preview, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onJump, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("Jump", style = MaterialTheme.typography.labelSmall)
                }
                Button(onClick = onSendToAgent, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("Refactor with Agent", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
