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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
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
import com.example.enterprise.AstSymbolIndexer
import com.example.enterprise.CodeSnippet
import com.example.enterprise.ImportOptimizationResult
import com.example.ui.OpenFileState
import com.example.ui.WorkspaceGrepMatch
import com.example.ui.components.AstStructurePanel
import com.example.ui.components.CodeMinimap
import com.example.ui.components.CodeReplPanel
import com.example.ui.components.MarkdownPreviewPane
import com.example.ui.components.ShimmerSkeletonBlock
import com.example.ui.components.TestRunnerPanel
import com.example.ui.syntax.SyntaxHighlighter
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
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
    snippets: List<CodeSnippet> = emptyList(),
    deviceBinaries: Map<String, String?> = emptyMap(),
    sandboxCacheDir: File? = null,
    onInsertSnippet: (String) -> Unit = {},
    onRefactorWithAgent: (String) -> Unit = {},
    onSaveTestSnippet: ((title: String, code: String) -> Unit)? = null,
    onSaveReplSnippet: ((title: String, language: String, code: String) -> Unit)? = null,
    onOpenSettings: () -> Unit = {},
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
    var showAstPanel by remember { mutableStateOf(false) }
    var showReplPanel by remember { mutableStateOf(false) }
    var replExpanded by remember { mutableStateOf(false) }
    var showTestRunner by remember { mutableStateOf(false) }
    var testRunnerExpanded by remember { mutableStateOf(false) }
    var bottomPanelMode by remember { mutableIntStateOf(0) } // 0=REPL, 1=Tests
    var splitRightMode by remember { mutableIntStateOf(0) } // 0=AST, 1=Second File
    var pendingJump by remember { mutableStateOf<Pair<Int, Long>?>(null) }
    var optimizeTrigger by remember { mutableLongStateOf(0L) }
    var activeEditorLine by remember(openFile?.relativePath) { mutableStateOf<Int?>(null) }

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

    renameTarget?.let { node ->
        var newPath by remember(node.relativePath) { mutableStateOf(node.relativePath) }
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
                        IconButton(
                            onClick = {
                                if (showTestRunner && bottomPanelMode == 1) {
                                    showTestRunner = false
                                } else {
                                    showTestRunner = true
                                    bottomPanelMode = 1
                                }
                            },
                            modifier = Modifier.testTag("files_open_test_runner")
                        ) {
                            Icon(
                                Icons.Outlined.Science,
                                contentDescription = if (showTestRunner && bottomPanelMode == 1) "Hide test runner" else "Open test runner",
                                tint = if (showTestRunner && bottomPanelMode == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                if (showReplPanel && bottomPanelMode == 0) {
                                    showReplPanel = false
                                } else {
                                    showReplPanel = true
                                    bottomPanelMode = 0
                                }
                            },
                            modifier = Modifier.testTag("files_open_repl")
                        ) {
                            Icon(
                                Icons.Rounded.Terminal,
                                contentDescription = if (showReplPanel && bottomPanelMode == 0) "Hide code snippet REPL" else "Open code snippet REPL",
                                tint = if (showReplPanel && bottomPanelMode == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { showCreateDialog = false }, modifier = Modifier.testTag("files_new_file")) {
                            Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = "New file from template")
                        }
                        IconButton(onClick = { showCreateDialog = true }, modifier = Modifier.testTag("files_new_dir")) {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = "New folder")
                        }
                        IconButton(onClick = { showTrashDialog = true }, modifier = Modifier.testTag("files_trash")) {
                            Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Open trash")
                        }
                    }
                }
                PrimaryTabRow(selectedTabIndex = explorerTab) {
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
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ShimmerSkeletonBlock(heightDp = 34)
                        ShimmerSkeletonBlock(heightDp = 34)
                        ShimmerSkeletonBlock(heightDp = 34)
                    }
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
                        if (openTabs.size > 1 && openFile != null) {
                            TextButton(
                                onClick = {
                                    openTabs
                                        .filter { it.relativePath != openFile.relativePath }
                                        .forEach { onCloseTab(it.relativePath) }
                                },
                                modifier = Modifier.testTag("files_close_other_tabs")
                            ) {
                                Text("Close Others", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    HorizontalDivider()
                }
                if (openFile != null) {
                    val showDockedAst = twoPane && showAstPanel
                    val useSplitRow = (canSplit && splitViewEnabled) || showDockedAst
                    if (useSplitRow) {
                        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            FileEditorPane(
                                openFile = openFile,
                                settings = settings,
                                snippets = snippets,
                                onInsertSnippet = onInsertSnippet,
                                showBack = false,
                                showSplitToggle = canSplit,
                                splitEnabled = splitViewEnabled,
                                astEnabled = showAstPanel,
                                replEnabled = showReplPanel && bottomPanelMode == 0,
                                testsEnabled = showTestRunner && bottomPanelMode == 1,
                                requestedJump = pendingJump,
                                optimizeTrigger = optimizeTrigger,
                                onActiveLineChange = { activeEditorLine = it },
                                onToggleTests = {
                                    if (showTestRunner && bottomPanelMode == 1) showTestRunner = false
                                    else { showTestRunner = true; bottomPanelMode = 1 }
                                },
                                onToggleRepl = {
                                    if (showReplPanel && bottomPanelMode == 0) showReplPanel = false
                                    else { showReplPanel = true; bottomPanelMode = 0 }
                                },
                                onToggleAst = {
                                    if (showAstPanel && splitRightMode == 0) {
                                        showAstPanel = false
                                    } else {
                                        showAstPanel = true
                                        splitRightMode = 0
                                    }
                                },
                                onToggleSplit = {
                                    if (!splitViewEnabled) splitRightMode = 1
                                    onToggleSplitView()
                                },
                                onBack = onCloseFile,
                                onEdit = onEditContent,
                                onSave = onSaveFile,
                                onUndo = onUndo,
                                onRedo = onRedo,
                                onToggleSoftWrap = onToggleSoftWrap,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                            VerticalDivider()
                            Column(modifier = Modifier.weight(if (canSplit) 0.85f else 0.78f).fillMaxHeight()) {
                                if (canSplit && splitViewEnabled) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        FilterChip(
                                            selected = splitRightMode == 0,
                                            onClick = { splitRightMode = 0; showAstPanel = true },
                                            label = { Text("AST", style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag("split_pane_ast_chip")
                                        )
                                        FilterChip(
                                            selected = splitRightMode == 1,
                                            onClick = { splitRightMode = 1 },
                                            label = { Text("File", style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag("split_pane_file_chip")
                                        )
                                        if (splitRightMode == 1 && secondaryFile != null) {
                                            openTabs.filter { it.relativePath != openFile.relativePath }.forEach { opt ->
                                                FilterChip(
                                                    selected = opt.relativePath == secondaryFile.relativePath,
                                                    onClick = { onSelectSecondaryTab(opt.relativePath) },
                                                    label = { Text(opt.relativePath.substringAfterLast('/'), maxLines = 1) }
                                                )
                                            }
                                        }
                                    }
                                    HorizontalDivider()
                                }
                                if (splitRightMode == 0 || !splitViewEnabled) {
                                    AstStructurePanel(
                                        filePath = openFile.relativePath,
                                        content = openFile.content,
                                        activeLine = activeEditorLine,
                                        onJumpToLine = { line ->
                                            activeEditorLine = line
                                            pendingJump = line to System.nanoTime()
                                        },
                                        onApplyContent = onEditContent,
                                        onOptimizeImports = { optimizeTrigger = System.nanoTime() },
                                        onRefactorWithAgent = onRefactorWithAgent,
                                        onSaveTestSnippet = onSaveTestSnippet,
                                        onClose = {
                                            showAstPanel = false
                                            if (splitViewEnabled) splitRightMode = 1
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else if (secondaryFile != null) {
                                    FileEditorPane(
                                        openFile = secondaryFile,
                                        settings = settings,
                                        snippets = snippets,
                                        onInsertSnippet = { onEditTabContent(secondaryFile.relativePath, secondaryFile.content + "\n" + it) },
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
                                } else {
                                    Box(
                                        modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp),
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
                        }
                    } else {
                        FileEditorPane(
                            openFile = openFile,
                            settings = settings,
                            snippets = snippets,
                            onInsertSnippet = onInsertSnippet,
                            showBack = !twoPane,
                            showSplitToggle = canSplit,
                            splitEnabled = splitViewEnabled,
                            astEnabled = showAstPanel,
                            replEnabled = showReplPanel && bottomPanelMode == 0,
                            testsEnabled = showTestRunner && bottomPanelMode == 1,
                            requestedJump = pendingJump,
                            optimizeTrigger = optimizeTrigger,
                            onActiveLineChange = { activeEditorLine = it },
                            onToggleTests = {
                                if (showTestRunner && bottomPanelMode == 1) showTestRunner = false
                                else { showTestRunner = true; bottomPanelMode = 1 }
                            },
                            onToggleRepl = {
                                if (showReplPanel && bottomPanelMode == 0) showReplPanel = false
                                else { showReplPanel = true; bottomPanelMode = 0 }
                            },
                            onToggleAst = { showAstPanel = !showAstPanel },
                            onToggleSplit = {
                                splitRightMode = 1
                                onToggleSplitView()
                            },
                            onBack = onCloseFile,
                            onEdit = onEditContent,
                            onSave = onSaveFile,
                            onUndo = onUndo,
                            onRedo = onRedo,
                            onToggleSoftWrap = onToggleSoftWrap,
                            modifier = Modifier.weight(1f)
                        )
                        if (!twoPane && showAstPanel) {
                            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                            ModalBottomSheet(
                                onDismissRequest = { showAstPanel = false },
                                sheetState = sheetState
                            ) {
                                AstStructurePanel(
                                    filePath = openFile.relativePath,
                                    content = openFile.content,
                                    activeLine = activeEditorLine,
                                    onJumpToLine = { line ->
                                        activeEditorLine = line
                                        pendingJump = line to System.nanoTime()
                                        showAstPanel = false
                                    },
                                    onApplyContent = onEditContent,
                                    onOptimizeImports = {
                                        showAstPanel = false
                                        optimizeTrigger = System.nanoTime()
                                    },
                                    onRefactorWithAgent = { prompt ->
                                        showAstPanel = false
                                        onRefactorWithAgent(prompt)
                                    },
                                    onSaveTestSnippet = onSaveTestSnippet?.let { cb ->
                                        { title, code ->
                                            showAstPanel = false
                                            cb(title, code)
                                        }
                                    },
                                    onClose = { showAstPanel = false },
                                    modifier = Modifier.height(520.dp)
                                )
                            }
                        }
                    }
                } else {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "Select a file, grep hit, or symbol to inspect or edit.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { showReplPanel = true; bottomPanelMode = 0 }, modifier = Modifier.testTag("files_empty_open_repl")) {
                                    Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Snippet REPL")
                                }
                                Button(onClick = { showTestRunner = true; bottomPanelMode = 1 }, modifier = Modifier.testTag("files_empty_open_tests")) {
                                    Icon(Icons.Outlined.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Test Runner")
                                }
                            }
                        }
                    }
                }
                if (twoPane && (showReplPanel || showTestRunner)) {
                    HorizontalDivider()
                    val wsRoot = workspace?.rootPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                    if (bottomPanelMode == 1 && showTestRunner || !showReplPanel) {
                        TestRunnerPanel(
                            workspaceRoot = wsRoot,
                            allowedCommands = settings.allowedCommands,
                            deviceBinaries = deviceBinaries,
                            isExpanded = testRunnerExpanded,
                            showExpandToggle = true,
                            onToggleExpand = { testRunnerExpanded = !testRunnerExpanded },
                            onJumpToLocation = { path, line ->
                                if (path != workspace?.name) onOpenFile(path, line)
                            },
                            onAskAgentToFix = onRefactorWithAgent,
                            onClose = { showTestRunner = false },
                            modifier = Modifier.height(if (testRunnerExpanded) 410.dp else 270.dp)
                        )
                    } else {
                        CodeReplPanel(
                            openFilePath = openFile?.relativePath,
                            openFileContent = openFile?.content,
                            allowedCommands = settings.allowedCommands,
                            deviceBinaries = deviceBinaries,
                            sandboxCacheDir = sandboxCacheDir,
                            isExpanded = replExpanded,
                            showExpandToggle = true,
                            onToggleExpand = { replExpanded = !replExpanded },
                            onInsertOutput = { out ->
                                if (openFile != null) onInsertSnippet(out)
                            },
                            onSaveSnippet = onSaveReplSnippet,
                            onOpenSettings = onOpenSettings,
                            onClose = { showReplPanel = false },
                            modifier = Modifier.height(if (replExpanded) 390.dp else 255.dp)
                        )
                    }
                }
            }
        }

        if (!twoPane && showReplPanel && bottomPanelMode == 0) {
            val replSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showReplPanel = false },
                sheetState = replSheetState
            ) {
                CodeReplPanel(
                    openFilePath = openFile?.relativePath,
                    openFileContent = openFile?.content,
                    allowedCommands = settings.allowedCommands,
                    deviceBinaries = deviceBinaries,
                    sandboxCacheDir = sandboxCacheDir,
                    onInsertOutput = { out ->
                        if (openFile != null) onInsertSnippet(out)
                        showReplPanel = false
                    },
                    onSaveSnippet = onSaveReplSnippet,
                    onOpenSettings = {
                        showReplPanel = false
                        onOpenSettings()
                    },
                    onClose = { showReplPanel = false },
                    modifier = Modifier.height(540.dp)
                )
            }
        }

        if (!twoPane && showTestRunner && bottomPanelMode == 1) {
            val testSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showTestRunner = false },
                sheetState = testSheetState
            ) {
                val wsRoot = workspace?.rootPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                TestRunnerPanel(
                    workspaceRoot = wsRoot,
                    allowedCommands = settings.allowedCommands,
                    deviceBinaries = deviceBinaries,
                    onJumpToLocation = { path, line ->
                        showTestRunner = false
                        if (path != workspace?.name) onOpenFile(path, line)
                    },
                    onAskAgentToFix = { prompt ->
                        showTestRunner = false
                        onRefactorWithAgent(prompt)
                    },
                    onClose = { showTestRunner = false },
                    modifier = Modifier.height(560.dp)
                )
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
    snippets: List<CodeSnippet> = emptyList(),
    onInsertSnippet: (String) -> Unit = {},
    showBack: Boolean,
    showSplitToggle: Boolean,
    splitEnabled: Boolean,
    astEnabled: Boolean = false,
    replEnabled: Boolean = false,
    testsEnabled: Boolean = false,
    requestedJump: Pair<Int, Long>? = null,
    optimizeTrigger: Long = 0L,
    onActiveLineChange: (Int?) -> Unit = {},
    onToggleTests: () -> Unit = {},
    onToggleRepl: () -> Unit = {},
    onToggleAst: () -> Unit = {},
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
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val editorVScroll = rememberScrollState()
    var editMode by remember(openFile.relativePath) { mutableStateOf(false) }
    var previewMarkdown by remember(openFile.relativePath) { mutableStateOf(false) }
    var showFind by remember { mutableStateOf(false) }
    var showProblems by remember { mutableStateOf(false) }
    var showOutline by remember { mutableStateOf(false) }
    var showSnippetPicker by remember { mutableStateOf(false) }
    var pendingImportOpt by remember { mutableStateOf<ImportOptimizationResult?>(null) }
    var highlightedLine by remember(openFile.relativePath) { mutableStateOf<Int?>(null) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }

    fun jumpToLine(lineNumber: Int) {
        val clamped = lineNumber.coerceAtLeast(1)
        highlightedLine = clamped
        onActiveLineChange(clamped)
        val lineHeightPx = with(density) { (settings.editorFontSizeSp * 1.45f).sp.toPx() }
        val targetPx = ((clamped - 2).coerceAtLeast(0) * lineHeightPx).toInt()
        scope.launch { editorVScroll.animateScrollTo(targetPx) }
    }

    LaunchedEffect(requestedJump) {
        requestedJump?.let { (line, _) -> jumpToLine(line) }
    }

    LaunchedEffect(optimizeTrigger) {
        if (optimizeTrigger > 0L && openFile.hexPreview == null) {
            pendingImportOpt = AstSymbolIndexer.optimizeImports(openFile.content)
        }
    }

    val isMarkdown = remember(openFile.relativePath) {
        val low = openFile.relativePath.lowercase()
        low.endsWith(".md") || low.endsWith(".markdown")
    }
    val language = remember(openFile.relativePath) { SyntaxHighlighter.detectLanguage(openFile.relativePath) }
    val highlighted = remember(openFile.content, language, ext.isDark) {
        SyntaxHighlighter.highlight(openFile.content, language, ext.isDark)
    }
    val diagnostics = remember(openFile.content, openFile.relativePath, openFile.hexPreview) {
        if (openFile.hexPreview != null || isMarkdown) emptyList()
        else AstSymbolIndexer.lintSyntaxTree(openFile.content, openFile.relativePath)
    }
    val diagsByLine = remember(diagnostics) { diagnostics.groupBy { it.line } }
    val errorCount = remember(diagnostics) { diagnostics.count { it.severity == "ERROR" } }
    val warnCount = remember(diagnostics) { diagnostics.count { it.severity == "WARN" } }
    val outlineSymbols = remember(openFile.content, openFile.relativePath, showOutline) {
        if (!showOutline) emptyList()
        else AstSymbolIndexer.parseSymbols(openFile.content, openFile.relativePath)
    }
    val wordCount = remember(openFile.content) {
        openFile.content.split(Regex("\\s+")).count { it.isNotBlank() }
    }
    val approxTokens = (openFile.content.length / 4).coerceAtLeast(if (openFile.content.isBlank()) 0 else 1)
    val activeScopeDepth = remember(openFile.content, highlightedLine) {
        val target = highlightedLine ?: return@remember null
        var depth = 0
        openFile.content.lines().take(target).forEach { line ->
            depth = (depth + line.count { it == '{' } - line.count { it == '}' }).coerceAtLeast(0)
        }
        depth
    }

    pendingImportOpt?.let { opt ->
        AlertDialog(
            onDismissRequest = { pendingImportOpt = null },
            title = { Text("Optimize Imports Preview") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Original: ${opt.originalCount} • Kept & sorted: ${opt.keptCount} • Removed: ${opt.removedImports.size}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (opt.removedImports.isEmpty()) {
                        Text(
                            "No unused imports detected — imports will be sorted alphabetically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Surface(
                            color = ext.dangerContainer.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                opt.removedImports.take(10).forEach { imp ->
                                    Text(
                                        "- $imp",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = ext.danger,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    editMode = true
                    onEdit(opt.sortedContent)
                    pendingImportOpt = null
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportOpt = null }) { Text("Cancel") }
            }
        )
    }

    if (showSnippetPicker) {
        AlertDialog(
            onDismissRequest = { showSnippetPicker = false },
            title = { Text("Insert Code Snippet") },
            text = {
                if (snippets.isEmpty()) {
                    Text("No saved snippets yet. Create snippets in the Snippets screen.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(modifier = Modifier.height(280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(snippets, key = { it.id }) { snip ->
                            Surface(
                                onClick = {
                                    editMode = true
                                    previewMarkdown = false
                                    onInsertSnippet(snip.content)
                                    showSnippetPicker = false
                                },
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, ext.borderSubtle, RoundedCornerShape(8.dp))
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(snip.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${snip.language.uppercase()} • ${snip.category}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSnippetPicker = false }) { Text("Close") } }
        )
    }

    if (showOutline) {
        AlertDialog(
            onDismissRequest = { showOutline = false },
            title = { Text("Quick Outline (${outlineSymbols.size})") },
            text = {
                if (outlineSymbols.isEmpty()) {
                    Text("No heuristic symbols detected in this file.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(modifier = Modifier.height(300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(outlineSymbols, key = { "${it.kind}_${it.name}_${it.startLine}" }) { sym ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        showOutline = false
                                        jumpToLine(sym.startLine)
                                    }
                                    .border(1.dp, ext.borderSubtle, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    sym.kind.name.take(3),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    sym.name,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "L${sym.startLine}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showOutline = false }) { Text("Close") } }
        )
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
                            val scopeHint = activeScopeDepth?.let { " • L$highlightedLine {d=$it}" }.orEmpty()
                            Text(
                                text = "${language.displayName} • ${m.encoding.label} • ${m.lineEnding.label} • ${wordCount}w • ~${approxTokens}tok$scopeHint",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (openFile.hexPreview == null) {
                        IconButton(
                            onClick = onToggleTests,
                            modifier = Modifier.testTag("editor_tests_toggle")
                        ) {
                            Icon(
                                Icons.Outlined.Science,
                                contentDescription = if (testsEnabled) "Hide test runner" else "Open test runner",
                                tint = if (testsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onToggleRepl,
                            modifier = Modifier.testTag("editor_repl_toggle")
                        ) {
                            Icon(
                                Icons.Rounded.Terminal,
                                contentDescription = if (replEnabled) "Hide snippet REPL" else "Open snippet REPL",
                                tint = if (replEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isMarkdown) {
                            IconButton(
                                onClick = { previewMarkdown = !previewMarkdown; if (previewMarkdown) editMode = false },
                                modifier = Modifier.testTag("editor_markdown_preview_toggle")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.Article,
                                    contentDescription = if (previewMarkdown) "Hide Markdown preview" else "Preview Markdown",
                                    tint = if (previewMarkdown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onToggleAst,
                                modifier = Modifier.testTag("editor_ast_navigator_toggle")
                            ) {
                                Icon(
                                    Icons.Outlined.AccountTree,
                                    contentDescription = if (astEnabled) "Hide AST structure navigator" else "Open AST structure navigator",
                                    tint = if (astEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { showOutline = true },
                                modifier = Modifier.testTag("editor_quick_outline")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.List, contentDescription = "Quick symbol outline")
                            }
                            IconButton(
                                onClick = {
                                    val opt = AstSymbolIndexer.optimizeImports(openFile.content)
                                    pendingImportOpt = opt
                                },
                                modifier = Modifier.testTag("editor_optimize_imports")
                            ) {
                                Icon(Icons.Outlined.CleaningServices, contentDescription = "Optimize and sort imports")
                            }
                            if (snippets.isNotEmpty()) {
                                IconButton(
                                    onClick = { showSnippetPicker = true },
                                    modifier = Modifier.testTag("editor_insert_snippet")
                                ) {
                                    Icon(Icons.Outlined.Code, contentDescription = "Insert code snippet")
                                }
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
                if (diagnostics.isNotEmpty() && openFile.hexPreview == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showProblems = !showProblems }
                            .background(if (errorCount > 0) ext.dangerContainer.copy(alpha = 0.55f) else ext.warningContainer.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Diagnostics: $errorCount error(s) • $warnCount warning(s) • ${diagnostics.size - errorCount - warnCount} info",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = if (errorCount > 0) ext.danger else ext.warning,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (showProblems) "Hide" else "Show",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (showProblems) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            diagnostics.take(8).forEach { d ->
                                val tint = when (d.severity) {
                                    "ERROR" -> ext.danger
                                    "WARN" -> ext.warning
                                    else -> MaterialTheme.colorScheme.primary
                                }
                                Text(
                                    "[${d.severity}] L${d.line}: ${d.message}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = tint,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (highlightedLine == d.line) tint.copy(alpha = 0.14f) else Color.Transparent)
                                        .clickable { jumpToLine(d.line) }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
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
                    .verticalScroll(editorVScroll)
                    .padding(vertical = 8.dp)
            ) {
                Column(modifier = Modifier.width(gutterWidth + 10.dp).padding(end = 8.dp)) {
                    lines.forEachIndexed { idx, _ ->
                        val lineNum = idx + 1
                        val lineDiags = diagsByLine[lineNum]
                        val isHighlighted = highlightedLine == lineNum
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isHighlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable {
                                    val next = if (isHighlighted) null else lineNum
                                    highlightedLine = next
                                    onActiveLineChange(next)
                                }
                                .padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!lineDiags.isNullOrEmpty()) {
                                val dotColor = when {
                                    lineDiags.any { it.severity == "ERROR" } -> ext.danger
                                    lineDiags.any { it.severity == "WARN" } -> ext.warning
                                    else -> MaterialTheme.colorScheme.primary
                                }
                                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                                Spacer(Modifier.width(3.dp))
                            }
                            Text(
                                text = "$lineNum",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = settings.editorFontSizeSp.sp,
                                lineHeight = (settings.editorFontSizeSp * 1.45f).sp,
                                fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Normal,
                                color = if (isHighlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }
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
