package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.AppSettings
import com.example.core.model.FileNode
import com.example.core.model.Workspace
import com.example.core.tools.FileTemplate
import com.example.core.tools.FileTemplates
import com.example.core.tools.SymbolSearchEngine
import com.example.ui.OpenFileState
import com.example.ui.WorkspaceGrepMatch
import com.example.ui.components.CodeMinimap
import com.example.ui.components.MarkdownPreviewPane
import com.example.ui.syntax.SyntaxHighlighter
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import java.io.File

@Composable
fun FilesScreen(
    workspace: Workspace?,
    fileTree: List<FileNode>,
    openFile: OpenFileState?,
    openTabs: List<OpenFileState>,
    splitViewEnabled: Boolean,
    secondaryTabPath: String?,
    grepResults: List<WorkspaceGrepMatch>,
    symbolResults: List<SymbolSearchEngine.SymbolMatch>,
    isSearchingWorkspace: Boolean,
    trashItems: List<Pair<File, String>>,
    settings: AppSettings,
    onToggleDir: (String) -> Unit,
    onOpenFile: (String, Int) -> Unit,
    onSwitchTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCloseFile: () -> Unit,
    onToggleSplitView: () -> Unit,
    onSelectSecondaryTab: (String?) -> Unit,
    onEditContent: (String) -> Unit,
    onEditTabContent: (String, String) -> Unit,
    onSaveFile: () -> Unit,
    onSaveTab: (String) -> Unit,
    onUndo: () -> Unit,
    onUndoTab: (String) -> Unit,
    onRedo: () -> Unit,
    onRedoTab: (String) -> Unit,
    onToggleSoftWrap: () -> Unit,
    onCreate: (String, Boolean) -> Unit,
    onCreateFromTemplate: (String, FileTemplate) -> Unit,
    onRenameMove: (String, String) -> Unit,
    onDuplicate: (String) -> Unit,
    onDeleteToTrash: (String) -> Unit,
    onRestoreTrash: (File, String) -> Unit,
    onInitGit: () -> Unit,
    onGrepSearch: (String, Boolean, Boolean) -> Unit,
    onSymbolSearch: (String, String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var explorerTab by remember { mutableIntStateOf(0) } // 0=Tree, 1=Search, 2=Symbols
    var showCreateDialog by remember { mutableStateOf<Boolean?>(null) }
    var showTrashDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileNode?>(null) }

    if (showCreateDialog != null) {
        val isDir = showCreateDialog == true
        var selectedTemplate by remember { mutableStateOf(FileTemplates.all.first()) }
        var name by remember(isDir) { mutableStateOf(if (isDir) "" else FileTemplates.all.first().suggestedPath) }
        AlertDialog(
            onDismissRequest = { showCreateDialog = null },
            title = { Text(if (isDir) "New Folder" else "New File from Template") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!isDir) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FileTemplates.all.forEach { tpl ->
                                FilterChip(
                                    selected = selectedTemplate.id == tpl.id,
                                    onClick = {
                                        selectedTemplate = tpl
                                        name = tpl.suggestedPath
                                    },
                                    label = { Text(tpl.label) }
                                )
                            }
                        }
                        Text(
                            selectedTemplate.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Relative path") },
                        placeholder = { Text(if (isDir) "src/utils" else "src/Helper.kt") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("new_file_path_input")
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isNotBlank()) {
                        if (isDir) onCreate(trimmed, true)
                        else onCreateFromTemplate(trimmed, selectedTemplate)
                    }
                    showCreateDialog = null
                }, modifier = Modifier.testTag("confirm_create_file_button")) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = null }) { Text("Cancel") } }
        )
    }

    if (renameTarget != null) {
        val node = renameTarget!!
        var newPath by remember { mutableStateOf(node.relativePath) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename / Move") },
            text = { OutlinedTextField(value = newPath, onValueChange = { newPath = it }, label = { Text("New path") }) },
            confirmButton = {
                Button(onClick = {
                    if (newPath.isNotBlank() && newPath != node.relativePath) {
                        onRenameMove(node.relativePath, newPath.trim())
                    }
                    renameTarget = null
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    if (showTrashDialog) {
        AlertDialog(
            onDismissRequest = { showTrashDialog = false },
            title = { Text("Trash (${trashItems.size})") },
            text = {
                if (trashItems.isEmpty()) {
                    Text("Trash is empty.")
                } else {
                    LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(trashItems, key = { it.first.absolutePath }) { (file, origRel) ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text(origRel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                TextButton(onClick = { onRestoreTrash(file, origRel) }) { Text("Restore") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTrashDialog = false }) { Text("Close") } }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val twoPane = maxWidth >= 700.dp
        val canSplit = maxWidth >= 840.dp
        val secondaryFile = if (splitViewEnabled && canSplit) {
            openTabs.find { it.relativePath == secondaryTabPath }
                ?: openTabs.firstOrNull { it.relativePath != openFile?.relativePath }
        } else null

        val leftPane: @Composable (Modifier) -> Unit = { mod ->
            Column(modifier = mod) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            workspace?.name ?: "Explorer",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showCreateDialog = false }, modifier = Modifier.testTag("files_new_file")) {
                            Icon(Icons.Outlined.NoteAdd, contentDescription = "New file from template")
                        }
                        IconButton(onClick = { showCreateDialog = true }, modifier = Modifier.testTag("files_new_dir")) {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = "New folder")
                        }
                        IconButton(onClick = { showTrashDialog = true }, modifier = Modifier.testTag("files_trash")) {
                            Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Open trash")
                        }
                    }
                }
                TabRow(selectedTabIndex = explorerTab) {
                    Tab(selected = explorerTab == 0, onClick = { explorerTab = 0 }, text = { Text("Tree") })
                    Tab(selected = explorerTab == 1, onClick = { explorerTab = 1 }, text = { Text("Search") })
                    Tab(
                        selected = explorerTab == 2,
                        onClick = {
                            explorerTab = 2
                            if (symbolResults.isEmpty()) onSymbolSearch("", "all")
                        },
                        text = { Text("Symbols") }
                    )
                }
                if (isSearchingWorkspace) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                when (explorerTab) {
                    0 -> FileTreeList(
                        workspace = workspace,
                        nodes = if (searchQuery.isBlank()) fileTree else fileTree.filter {
                            it.name.contains(searchQuery, ignoreCase = true) || it.relativePath.contains(searchQuery, ignoreCase = true)
                        },
                        selectedPath = openFile?.relativePath,
                        searchQuery = searchQuery,
                        onSearchChange = { searchQuery = it },
                        onToggleDir = onToggleDir,
                        onOpenFile = { onOpenFile(it, 1) },
                        onRename = { renameTarget = it },
                        onDuplicate = { onDuplicate(it.relativePath) },
                        onDelete = { onDeleteToTrash(it.relativePath) },
                        onInitGit = onInitGit,
                        modifier = Modifier.weight(1f)
                    )
                    1 -> WorkspaceGrepPane(
                        results = grepResults,
                        onSearch = onGrepSearch,
                        onJump = { path, line -> onOpenFile(path, line) },
                        modifier = Modifier.weight(1f)
                    )
                    2 -> WorkspaceSymbolsPane(
                        results = symbolResults,
                        onSearch = onSymbolSearch,
                        onJump = { path, line -> onOpenFile(path, line) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        val editorContent: @Composable (Modifier) -> Unit = { mod ->
            Column(modifier = mod) {
                if (openTabs.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        openTabs.forEach { tab ->
                            val isActive = tab.relativePath == openFile?.relativePath
                            Surface(
                                color = if (isActive) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .border(
                                        width = if (isActive) 1.dp else 0.dp,
                                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { onSwitchTab(tab.relativePath) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 10.dp)
                                ) {
                                    Text(
                                        text = tab.relativePath.substringAfterLast('/') + if (tab.isDirty) " •" else "",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                    IconButton(
                                        onClick = { onCloseTab(tab.relativePath) }
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Close tab ${tab.relativePath}", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                }
                if (openFile != null) {
                    if (canSplit && splitViewEnabled) {
                        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            FileEditorPane(
                                openFile = openFile,
                                settings = settings,
                                showBack = false,
                                showSplitToggle = true,
                                splitEnabled = true,
                                onToggleSplit = onToggleSplitView,
                                onBack = onCloseFile,
                                onEdit = onEditContent,
                                onSave = onSaveFile,
                                onUndo = onUndo,
                                onRedo = onRedo,
                                onToggleSoftWrap = onToggleSoftWrap,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                            VerticalDivider()
                            if (secondaryFile != null) {
                                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        openTabs.filter { it.relativePath != openFile.relativePath }.forEach { opt ->
                                            FilterChip(
                                                selected = opt.relativePath == secondaryFile.relativePath,
                                                onClick = { onSelectSecondaryTab(opt.relativePath) },
                                                label = { Text(opt.relativePath.substringAfterLast('/'), maxLines = 1) }
                                            )
                                        }
                                    }
                                    HorizontalDivider()
                                    FileEditorPane(
                                        openFile = secondaryFile,
                                        settings = settings,
                                        showBack = false,
                                        showSplitToggle = false,
                                        splitEnabled = true,
                                        onToggleSplit = {},
                                        onBack = {},
                                        onEdit = { onEditTabContent(secondaryFile.relativePath, it) },
                                        onSave = { onSaveTab(secondaryFile.relativePath) },
                                        onUndo = { onUndoTab(secondaryFile.relativePath) },
                                        onRedo = { onRedoTab(secondaryFile.relativePath) },
                                        onToggleSoftWrap = onToggleSoftWrap,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxHeight().padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "Open a second file from the explorer to compare or edit side-by-side.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        FileEditorPane(
                            openFile = openFile,
                            settings = settings,
                            showBack = !twoPane,
                            showSplitToggle = canSplit,
                            splitEnabled = splitViewEnabled,
                            onToggleSplit = onToggleSplitView,
                            onBack = onCloseFile,
                            onEdit = onEditContent,
                            onSave = onSaveFile,
                            onUndo = onUndo,
                            onRedo = onRedo,
                            onToggleSoftWrap = onToggleSoftWrap,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            "Select a file, grep hit, or symbol to inspect or edit.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (twoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                leftPane(Modifier.width(300.dp).fillMaxHeight())
                VerticalDivider()
                editorContent(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            if (openFile == null) leftPane(Modifier.fillMaxSize())
            else editorContent(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun FileTreeList(
    workspace: Workspace?,
    nodes: List<FileNode>,
    selectedPath: String?,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onToggleDir: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onRename: (FileNode) -> Unit,
    onDuplicate: (FileNode) -> Unit,
    onDelete: (FileNode) -> Unit,
    onInitGit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Filter file names…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("files_search_input")
            )
            if (workspace != null && !workspace.isGitRepo) {
                TextButton(onClick = onInitGit) {
                    Text("Initialize local Git repository", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        HorizontalDivider()
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(nodes, key = { it.relativePath }) { node ->
                var menuOpen by remember { mutableStateOf(false) }
                val isSelected = node.relativePath == selectedPath
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.background)
                        .clickable {
                            if (node.isDirectory) onToggleDir(node.relativePath)
                            else onOpenFile(node.relativePath)
                        }
                        .padding(start = (12 + node.depth * 16).dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when {
                            node.isDirectory && node.childrenLoaded -> Icons.Rounded.FolderOpen
                            node.isDirectory -> Icons.Rounded.Folder
                            else -> Icons.Outlined.Description
                        },
                        contentDescription = null,
                        tint = if (node.isDirectory) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = node.name,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (node.isDirectory) FontWeight.Medium else FontWeight.Normal
                        ),
                        color = if (node.isIgnored) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "File actions", modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Rename / Move") }, onClick = { menuOpen = false; onRename(node) })
                            DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menuOpen = false; onDuplicate(node) })
                            DropdownMenuItem(
                                text = { Text("Delete to Trash") },
                                leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null) },
                                onClick = { menuOpen = false; onDelete(node) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceGrepPane(
    results: List<WorkspaceGrepMatch>,
    onSearch: (String, Boolean, Boolean) -> Unit,
    onJump: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(false) }
    var caseSensitive by remember { mutableStateOf(false) }

    Column(modifier = modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search across workspace…") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("workspace_grep_input")
            )
            Button(onClick = { onSearch(query, useRegex, caseSensitive) }, modifier = Modifier.testTag("workspace_grep_button")) {
                Text("Go")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = useRegex, onClick = { useRegex = !useRegex }, label = { Text("Regex") })
            FilterChip(selected = caseSensitive, onClick = { caseSensitive = !caseSensitive }, label = { Text("Match Case") })
            Text(
                "${results.size} hit(s)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically).padding(start = 6.dp)
            )
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(results, key = { "${it.relativePath}:${it.lineNumber}:${it.lineText.hashCode()}" }) { hit ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().clickable { onJump(hit.relativePath, hit.lineNumber) }
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            "${hit.relativePath}:${hit.lineNumber}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            hit.lineText,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceSymbolsPane(
    results: List<SymbolSearchEngine.SymbolMatch>,
    onSearch: (String, String) -> Unit,
    onJump: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var filter by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("all") }

    Column(modifier = modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Heuristic regex symbol index across Kotlin, Java, JS/TS, Python, Go, Rust, and C/C++.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                placeholder = { Text("Symbol name…") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { onSearch(filter, kind) }) { Text("Scan") }
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("all", "class", "function", "method", "type").forEach { k ->
                FilterChip(
                    selected = kind == k,
                    onClick = { kind = k; onSearch(filter, k) },
                    label = { Text(k.replaceFirstChar { it.uppercase() }) }
                )
            }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(results, key = { "${it.path}:${it.line}:${it.name}" }) { sym ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().clickable { onJump(sym.path, sym.line) }
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                sym.kind.take(4).uppercase(),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sym.name, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Text("${sym.path}:${sym.line}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileEditorPane(
    openFile: OpenFileState,
    settings: AppSettings,
    showBack: Boolean,
    showSplitToggle: Boolean,
    splitEnabled: Boolean,
    onToggleSplit: () -> Unit,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onSave: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleSoftWrap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    var editMode by remember(openFile.relativePath) { mutableStateOf(false) }
    var previewMarkdown by remember(openFile.relativePath) { mutableStateOf(false) }
    var showFind by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }

    val isMarkdown = remember(openFile.relativePath) {
        val low = openFile.relativePath.lowercase()
        low.endsWith(".md") || low.endsWith(".markdown")
    }
    val language = remember(openFile.relativePath) { SyntaxHighlighter.detectLanguage(openFile.relativePath) }
    val highlighted = remember(openFile.content, language, ext.isDark) {
        SyntaxHighlighter.highlight(openFile.content, language, ext.isDark)
    }

    Column(modifier = modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showBack) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to file tree")
                        }
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            text = openFile.relativePath + if (openFile.isDirty) " •" else "",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        openFile.metadata?.let { m ->
                            Text(
                                text = "${language.displayName} • ${m.encoding.label} • ${m.lineEnding.label} • ${m.sizeBytes}B • ${m.lineCount}L",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (openFile.hexPreview == null) {
                        if (isMarkdown) {
                            IconButton(
                                onClick = { previewMarkdown = !previewMarkdown; if (previewMarkdown) editMode = false },
                                modifier = Modifier.testTag("editor_markdown_preview_toggle")
                            ) {
                                Icon(
                                    Icons.Outlined.Article,
                                    contentDescription = if (previewMarkdown) "Hide Markdown preview" else "Preview Markdown",
                                    tint = if (previewMarkdown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (showSplitToggle) {
                            IconButton(onClick = onToggleSplit, modifier = Modifier.testTag("editor_split_toggle")) {
                                Icon(
                                    Icons.Rounded.Splitscreen,
                                    contentDescription = if (splitEnabled) "Disable split view" else "Enable side-by-side split view",
                                    tint = if (splitEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = { editMode = !editMode; if (editMode) previewMarkdown = false }, modifier = Modifier.testTag("editor_toggle_mode")) {
                            Icon(if (editMode) Icons.Rounded.Visibility else Icons.Outlined.Edit, contentDescription = if (editMode) "Switch to viewer" else "Switch to editor")
                        }
                        IconButton(onClick = { showFind = !showFind }) {
                            Icon(Icons.Outlined.FindReplace, contentDescription = "Find and replace")
                        }
                        IconButton(onClick = onToggleSoftWrap) {
                            Icon(Icons.AutoMirrored.Rounded.WrapText, contentDescription = "Toggle soft wrap", tint = if (settings.editorSoftWrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (editMode) {
                            IconButton(onClick = onUndo, enabled = openFile.undoStack.isNotEmpty()) {
                                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                            }
                            IconButton(onClick = onRedo, enabled = openFile.redoStack.isNotEmpty()) {
                                Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                            }
                            IconButton(onClick = onSave, enabled = openFile.isDirty, modifier = Modifier.testTag("editor_save_button")) {
                                Icon(Icons.Rounded.Save, contentDescription = "Save file", tint = if (openFile.isDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (showFind && openFile.hexPreview == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(value = findQuery, onValueChange = { findQuery = it }, label = { Text("Find") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = replaceQuery, onValueChange = { replaceQuery = it }, label = { Text("Replace") }, singleLine = true, modifier = Modifier.weight(1f))
                        Button(onClick = {
                            if (findQuery.isNotEmpty()) {
                                editMode = true
                                previewMarkdown = false
                                onEdit(openFile.content.replace(findQuery, replaceQuery))
                            }
                        }) { Text("All") }
                    }
                }
            }
        }
        HorizontalDivider()

        if (openFile.hexPreview != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ext.codeSurface)
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                Text("Binary file — read-only hex preview", style = MaterialTheme.typography.labelLarge, color = ext.warning)
                Spacer(Modifier.height(8.dp))
                Text(openFile.hexPreview, fontFamily = JetBrainsMonoFontFamily, fontSize = settings.editorFontSizeSp.sp)
            }
        } else if (previewMarkdown && isMarkdown) {
            MarkdownPreviewPane(
                markdown = openFile.content,
                fontSizeSp = settings.editorFontSizeSp,
                modifier = Modifier.weight(1f)
            )
        } else {
            val lines = remember(openFile.content) { openFile.content.split("\n") }
            val gutterWidth = (lines.size.toString().length.coerceAtLeast(2) * 10 + 16).dp
            val hScroll = rememberScrollState()

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ext.codeSurface)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp)
            ) {
                Column(modifier = Modifier.width(gutterWidth).padding(end = 8.dp)) {
                    lines.forEachIndexed { idx, _ ->
                        Text(
                            text = "${idx + 1}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = settings.editorFontSizeSp.sp,
                            lineHeight = (settings.editorFontSizeSp * 1.45f).sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.align(Alignment.End)
                        )
                    }
                }
                val codeMod = if (settings.editorSoftWrap) Modifier.weight(1f).padding(end = 10.dp)
                else Modifier.weight(1f).horizontalScroll(hScroll).padding(end = 24.dp)

                if (editMode) {
                    BasicTextField(
                        value = openFile.content,
                        onValueChange = onEdit,
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = settings.editorFontSizeSp.sp,
                            lineHeight = (settings.editorFontSizeSp * 1.45f).sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = codeMod.testTag("code_editor_input")
                    )
                } else {
                    Text(
                        text = highlighted,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = settings.editorFontSizeSp.sp,
                        lineHeight = (settings.editorFontSizeSp * 1.45f).sp,
                        modifier = codeMod
                    )
                }
                if (settings.showMinimap) {
                    CodeMinimap(
                        content = openFile.content,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
            }
        }
    }
}
