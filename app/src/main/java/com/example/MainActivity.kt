package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.model.SessionStatus
import com.example.core.model.ThemeMode
import com.example.enterprise.CodeSnippet
import com.example.ui.MainViewModel
import com.example.ui.components.CommandAction
import com.example.ui.components.DiagnosticsReportDialog
import com.example.ui.components.FloatingPillNavBar
import com.example.ui.components.GlassThemeDialog
import com.example.ui.components.KeyboardShortcutsDialog
import com.example.ui.components.MoreToolsSheet
import com.example.ui.components.OfflineBanner
import com.example.ui.components.PillNavItem
import com.example.ui.components.ProjectInstructionsDialog
import com.example.ui.components.QuickOpenPaletteDialog
import com.example.ui.components.StudioStatusBar
import com.example.ui.components.TerminalDrawer
import com.example.ui.components.TestRunnerPanel
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.EnterpriseScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.GitScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.JournalScreen
import com.example.ui.screens.ProvidersScreen
import com.example.ui.screens.ReviewScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SnippetsScreen
import com.example.ui.screens.TaskScreen
import com.example.ui.theme.AnvilCodeTheme

object AppRoutes {
    const val HOME = "home"
    const val TASK = "task"
    const val FILES = "files"
    const val REVIEW = "review"
    const val JOURNAL = "journal"
    const val GIT = "git"
    const val PROVIDERS = "providers"
    const val ANALYTICS = "analytics"
    const val ENTERPRISE = "enterprise"
    const val SNIPPETS = "snippets"
    const val SETTINGS = "settings"
}

private data class NavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AnvilCodeApp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnvilCodeApp(vm: MainViewModel = viewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val workspaces by vm.workspaces.collectAsStateWithLifecycle()
    val activeWorkspace by vm.activeWorkspace.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val activeSession by vm.activeSession.collectAsStateWithLifecycle()
    val activeMessages by vm.activeMessages.collectAsStateWithLifecycle()
    val activeSummaries by vm.activeSummaries.collectAsStateWithLifecycle()
    val workspaceNotes by vm.workspaceNotes.collectAsStateWithLifecycle()
    val projectInstructions by vm.projectInstructions.collectAsStateWithLifecycle()
    val providers by vm.providers.collectAsStateWithLifecycle()
    val pendingChanges by vm.pendingChanges.collectAsStateWithLifecycle()
    val journalEntries by vm.allJournalEntries.collectAsStateWithLifecycle()
    val analyticsSnapshot by vm.analyticsSnapshot.collectAsStateWithLifecycle()
    val fileTree by vm.fileTree.collectAsStateWithLifecycle()
    val openFile by vm.openFile.collectAsStateWithLifecycle()
    val openTabs by vm.openTabs.collectAsStateWithLifecycle()
    val splitViewEnabled by vm.splitViewEnabled.collectAsStateWithLifecycle()
    val secondaryTabPath by vm.secondaryTabPath.collectAsStateWithLifecycle()
    val quickOpenRecents by vm.quickOpenRecents.collectAsStateWithLifecycle()
    val grepResults by vm.grepResults.collectAsStateWithLifecycle()
    val symbolResults by vm.symbolResults.collectAsStateWithLifecycle()
    val isSearchingWorkspace by vm.isSearchingWorkspace.collectAsStateWithLifecycle()
    val trashItems by vm.trashItems.collectAsStateWithLifecycle()
    val gitState by vm.gitState.collectAsStateWithLifecycle()
    val streamingText by vm.streamingText.collectAsStateWithLifecycle()
    val streamingReasoning by vm.streamingReasoning.collectAsStateWithLifecycle()
    val isOnline by vm.isOnline.collectAsStateWithLifecycle()
    val bannerMessage by vm.bannerMessage.collectAsStateWithLifecycle()
    val testResult by vm.providerTestResult.collectAsStateWithLifecycle()
    val fetchedModels by vm.fetchedModels.collectAsStateWithLifecycle()
    val diagnosticReport by vm.diagnosticReport.collectAsStateWithLifecycle()
    val isRunningDiagnostics by vm.isRunningDiagnostics.collectAsStateWithLifecycle()
    val arenaResults by vm.arenaResults.collectAsStateWithLifecycle()
    val isRunningArena by vm.isRunningArena.collectAsStateWithLifecycle()
    val diffReviewFeedback by vm.diffReviewFeedback.collectAsStateWithLifecycle()
    val isReviewingDiff by vm.isReviewingDiff.collectAsStateWithLifecycle()
    val checkpoints by vm.checkpoints.collectAsStateWithLifecycle()
    val pendingCommand by vm.pendingCommand.collectAsStateWithLifecycle()
    val terminalHistory by vm.terminalHistory.collectAsStateWithLifecycle()
    val isRunningTerminalCmd by vm.isRunningTerminalCmd.collectAsStateWithLifecycle()
    val deviceBinaries by vm.deviceBinaries.collectAsStateWithLifecycle()
    val exportedPreview by vm.exportedPreview.collectAsStateWithLifecycle()
    val snippets by vm.snippets.collectAsStateWithLifecycle()
    val scratchpads by vm.scratchpads.collectAsStateWithLifecycle()
    val vaultState by vm.vaultState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: AppRoutes.HOME
    val snackbarHostState = remember { SnackbarHostState() }
    var showShortcuts by remember { mutableStateOf(false) }
    var showCommandPalette by remember { mutableStateOf(false) }
    var showProjectRules by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showTerminalDrawer by remember { mutableStateOf(false) }
    var showGlassThemeDialog by remember { mutableStateOf(false) }
    var showTestRunnerSheet by remember { mutableStateOf(false) }
    var providersInitialTab by remember { mutableStateOf(0) }

    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!granted) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(bannerMessage) {
        bannerMessage?.let { msg ->
            val supportsUndo = !msg.contains("undo", ignoreCase = true) &&
                !msg.contains("reverted", ignoreCase = true) &&
                (msg.contains("applied", ignoreCase = true) ||
                    msg.contains("deleted", ignoreCase = true) ||
                    msg.contains("renamed", ignoreCase = true) ||
                    msg.contains("moved", ignoreCase = true)) &&
                journalEntries.isNotEmpty()
            val result = snackbarHostState.showSnackbar(
                message = msg,
                actionLabel = if (supportsUndo) "Undo" else null,
                duration = if (supportsUndo) SnackbarDuration.Long else SnackbarDuration.Short
            )
            vm.clearBanner()
            if (result == SnackbarResult.ActionPerformed && supportsUndo) {
                vm.undoLastChange()
            }
        }
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            launchSingleTop = true
            restoreState = true
            popUpTo(AppRoutes.HOME) { saveState = true }
        }
    }

    val defaultProvider = providers.find { it.id == activeSession?.providerId }
        ?: providers.firstOrNull { it.isDefault }
        ?: providers.firstOrNull()

    val changedFilesCount = remember(gitState.status) {
        val s = gitState.status
        if (s != null) s.staged.size + s.modified.size + s.untracked.size + s.deleted.size else 0
    }

    val commandActions = remember(workspaces, providers, fileTree, symbolResults, activeWorkspace, settings.themeMode, settings.highContrast) {
        buildList {
            add(CommandAction("nav_home", "Navigate", "Home Studio", shortcut = "Ctrl+1", icon = Icons.Outlined.Home) { navigateTo(AppRoutes.HOME) })
            add(CommandAction("nav_task", "Navigate", "Task Timeline (Agent / Council / Arena)", shortcut = "Ctrl+2", icon = Icons.Outlined.AutoAwesome) { navigateTo(AppRoutes.TASK) })
            add(CommandAction("nav_files", "Navigate", "Files, Grep & Symbols", shortcut = "Ctrl+3", icon = Icons.Outlined.Folder) { navigateTo(AppRoutes.FILES) })
            add(CommandAction("nav_review", "Navigate", "Review Pending Diffs", shortcut = "Ctrl+4", icon = Icons.AutoMirrored.Outlined.FactCheck) { navigateTo(AppRoutes.REVIEW) })
            add(CommandAction("nav_git", "Navigate", "Git VCS Console", icon = Icons.Outlined.Code) { navigateTo(AppRoutes.GIT) })
            add(CommandAction("nav_journal", "Navigate", "Change Journal & Undo", icon = Icons.Outlined.History) { navigateTo(AppRoutes.JOURNAL) })
            add(CommandAction("nav_providers", "Navigate", "LLM Providers & Diagnostics", icon = Icons.Outlined.Hub) { providersInitialTab = 0; navigateTo(AppRoutes.PROVIDERS) })
            add(CommandAction("nav_vault", "Security", "Open Encrypted API Key Vault", "Key rotation, health pings & quota sparklines", icon = Icons.Outlined.Verified) { providersInitialTab = 1; navigateTo(AppRoutes.PROVIDERS) })
            add(CommandAction("nav_analytics", "Navigate", "Session Analytics & Cost", icon = Icons.Outlined.Analytics) { navigateTo(AppRoutes.ANALYTICS) })
            add(CommandAction("nav_enterprise", "Navigate", "Enterprise Hub (112 Subsystems & CI)", icon = Icons.Outlined.Verified) { navigateTo(AppRoutes.ENTERPRISE) })
            add(CommandAction("nav_snippets", "Navigate", "Code Snippets & Scratchpad", icon = Icons.Outlined.Description) { navigateTo(AppRoutes.SNIPPETS) })
            add(CommandAction("nav_settings", "Navigate", "Settings", icon = Icons.Outlined.Settings) { navigateTo(AppRoutes.SETTINGS) })

            add(CommandAction("act_terminal", "Utilities", "Open Sandboxed Terminal", icon = Icons.Outlined.Terminal) {
                showTerminalDrawer = true
            })
            add(CommandAction("act_test_runner", "Utilities", "Open Interactive Test Runner", "Live logs, stack traces & failure reruns", icon = Icons.Outlined.Verified) {
                showTestRunnerSheet = true
            })
            add(CommandAction("act_new_task", "Task", "Start New Coding Task", icon = Icons.Rounded.AutoAwesome) {
                vm.startNewSession(); navigateTo(AppRoutes.TASK)
            })
            add(CommandAction("act_rules", "Workspace", "Edit Project Rules (ANVIL.md) & Notes", icon = Icons.Outlined.Description) {
                vm.loadProjectInstructions(); showProjectRules = true
            })
            add(CommandAction("act_selftest", "Providers", "Run Offline 4-Adapter Loopback Self-Test", "OpenAI Chat, Responses, Anthropic, Gemini", icon = Icons.Outlined.Verified) {
                vm.runOfflineAdapterSelfTest()
            })
            add(CommandAction("act_undo", "Safety", "Undo Last Applied Change", icon = Icons.Outlined.History) {
                vm.undoLastChange()
            })
            add(CommandAction("act_theme", "Appearance", "Toggle Dark / Light Theme", "Current: ${settings.themeMode.name}", icon = Icons.Outlined.Palette) {
                vm.updateSettings { s ->
                    val next = if (s.themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
                    s.copy(themeMode = next)
                }
            })
            add(CommandAction("act_contrast", "Appearance", "Toggle High Contrast", "Current: ${if (settings.highContrast) "On" else "Off"}", icon = Icons.Outlined.Contrast) {
                vm.updateSettings { it.copy(highContrast = !it.highContrast) }
            })
            add(CommandAction("act_glass_theme", "Appearance", "Customize Spatial Glass Theme", "Blur, obsidian tint & hairline accent", icon = Icons.Outlined.Palette) {
                showGlassThemeDialog = true
            })
            add(CommandAction("act_shortcuts", "Help", "Keyboard Shortcuts", icon = Icons.Outlined.Keyboard) {
                showShortcuts = true
            })
            workspaces.forEach { ws ->
                add(CommandAction("ws_${ws.id}", "Workspace", "Switch to ${ws.name}", if (ws.isGitRepo) "Git repo" else "Local", icon = Icons.Outlined.Folder) {
                    vm.selectWorkspace(ws); navigateTo(AppRoutes.FILES)
                })
            }
            fileTree.filter { !it.isDirectory }.take(40).forEach { f ->
                add(CommandAction("file_${f.relativePath}", "File", f.name, f.relativePath, icon = Icons.Outlined.Description) {
                    vm.openFile(f.relativePath); navigateTo(AppRoutes.FILES)
                })
            }
            symbolResults.take(30).forEach { sym ->
                add(CommandAction("sym_${sym.path}_${sym.line}_${sym.name}", "Symbol", sym.name, "${sym.path}:${sym.line}", icon = Icons.Outlined.Code) {
                    vm.openFile(sym.path, sym.line); navigateTo(AppRoutes.FILES)
                })
            }
            providers.forEach { p ->
                add(CommandAction("prov_${p.id}", "Provider", "Diagnose ${p.displayName}", p.modelName, icon = Icons.Outlined.Verified) {
                    vm.runLiveProviderDiagnostics(p, null)
                })
            }
        }
    }

    val primaryDestinations = remember {
        listOf(
            NavDestination(AppRoutes.HOME, "Home", Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
            NavDestination(AppRoutes.TASK, "Task", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_task"),
            NavDestination(AppRoutes.FILES, "Files", Icons.Rounded.Folder, Icons.Outlined.Folder, "nav_files"),
            NavDestination(AppRoutes.REVIEW, "Review", Icons.AutoMirrored.Rounded.FactCheck, Icons.AutoMirrored.Outlined.FactCheck, "nav_review")
        )
    }

    val secondaryDestinations = remember(activeWorkspace?.isGitRepo) {
        buildList {
            add(NavDestination(AppRoutes.JOURNAL, "Journal", Icons.Rounded.History, Icons.Outlined.History, "nav_journal"))
            if (activeWorkspace?.isGitRepo == true) {
                add(NavDestination(AppRoutes.GIT, "Git", Icons.Rounded.Code, Icons.Outlined.Code, "nav_git"))
            }
            add(NavDestination(AppRoutes.PROVIDERS, "Providers", Icons.Rounded.Hub, Icons.Outlined.Hub, "nav_providers"))
            add(NavDestination(AppRoutes.ENTERPRISE, "Hub", Icons.Outlined.Verified, Icons.Outlined.Verified, "nav_enterprise"))
            add(NavDestination(AppRoutes.SNIPPETS, "Snippets", Icons.Outlined.Description, Icons.Outlined.Description, "nav_snippets"))
            add(NavDestination(AppRoutes.ANALYTICS, "Analytics", Icons.Rounded.Analytics, Icons.Outlined.Analytics, "nav_analytics"))
            add(NavDestination(AppRoutes.SETTINGS, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings"))
        }
    }

    val isSecondaryRoute = currentRoute in setOf(
        AppRoutes.JOURNAL, AppRoutes.GIT, AppRoutes.PROVIDERS, AppRoutes.ENTERPRISE, AppRoutes.SNIPPETS, AppRoutes.ANALYTICS, AppRoutes.SETTINGS
    )

    AnvilCodeTheme(
        themeMode = settings.themeMode,
        themeAccent = settings.themeAccent,
        dynamicColor = settings.dynamicColor,
        highContrast = settings.highContrast,
        stylePreset = settings.stylePreset,
        glassTheme = settings.glassTheme
    ) {
        if (showShortcuts) {
            KeyboardShortcutsDialog(onDismiss = { showShortcuts = false })
        }
        if (showGlassThemeDialog) {
            GlassThemeDialog(
                initialThemeMode = settings.themeMode,
                initialStylePreset = settings.stylePreset,
                initialConfig = settings.glassTheme,
                onApply = { mode, preset, glass ->
                    vm.updateSettings {
                        it.copy(
                            themeMode = mode,
                            stylePreset = preset,
                            glassTheme = glass
                        )
                    }
                },
                onDismiss = { showGlassThemeDialog = false }
            )
        }
        if (showCommandPalette) {
            QuickOpenPaletteDialog(
                actions = commandActions,
                recentFilePaths = quickOpenRecents,
                onDismiss = { showCommandPalette = false }
            )
        }
        if (showMoreSheet) {
            MoreToolsSheet(
                isGitRepo = activeWorkspace?.isGitRepo == true,
                themeMode = settings.themeMode,
                highContrast = settings.highContrast,
                providersCount = providers.size,
                terminalCount = terminalHistory.size,
                onOpenGit = { navigateTo(AppRoutes.GIT) },
                onOpenJournal = { navigateTo(AppRoutes.JOURNAL) },
                onOpenRules = { vm.loadProjectInstructions(); showProjectRules = true },
                onOpenProviders = { navigateTo(AppRoutes.PROVIDERS) },
                onOpenAnalytics = { navigateTo(AppRoutes.ANALYTICS) },
                onOpenEnterprise = { navigateTo(AppRoutes.ENTERPRISE) },
                onOpenSnippets = { navigateTo(AppRoutes.SNIPPETS) },
                onRunSelfTest = { vm.runOfflineAdapterSelfTest() },
                onOpenTerminal = { showTerminalDrawer = true },
                onOpenShortcuts = { showShortcuts = true },
                onOpenSettings = { navigateTo(AppRoutes.SETTINGS) },
                onToggleTheme = {
                    vm.updateSettings { s ->
                        val next = if (s.themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
                        s.copy(themeMode = next)
                    }
                },
                onToggleContrast = { vm.updateSettings { it.copy(highContrast = !it.highContrast) } },
                onDismiss = { showMoreSheet = false }
            )
        }
        if (showTerminalDrawer) {
            TerminalDrawer(
                workspaceName = activeWorkspace?.name ?: "app",
                allowedCommands = settings.allowedCommands,
                history = terminalHistory,
                isRunning = isRunningTerminalCmd,
                onRunCommand = { vm.runTerminalCommand(it) },
                onClearHistory = { vm.clearTerminalHistory() },
                onOpenSettings = { navigateTo(AppRoutes.SETTINGS) },
                onDismiss = { showTerminalDrawer = false }
            )
        }
        if (showTestRunnerSheet) {
            val testSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showTestRunnerSheet = false },
                sheetState = testSheetState
            ) {
                TestRunnerPanel(
                    workspaceRoot = activeWorkspace?.rootPath?.takeIf { it.isNotBlank() }?.let { java.io.File(it) },
                    allowedCommands = settings.allowedCommands,
                    deviceBinaries = deviceBinaries,
                    onJumpToLocation = { path, line ->
                        showTestRunnerSheet = false
                        if (path != activeWorkspace?.name) {
                            vm.openFile(path, line)
                            navigateTo(AppRoutes.FILES)
                        }
                    },
                    onAskAgentToFix = { prompt ->
                        showTestRunnerSheet = false
                        vm.launchTaskWithPrompt(prompt)
                        navigateTo(AppRoutes.TASK)
                    },
                    onClose = { showTestRunnerSheet = false },
                    modifier = Modifier.height(580.dp)
                )
            }
        }
        if (showProjectRules) {
            ProjectInstructionsDialog(
                workspaceName = activeWorkspace?.name ?: "No Workspace",
                instructions = projectInstructions,
                notes = workspaceNotes,
                onSaveInstructions = { vm.saveProjectInstructions(it) },
                onSaveNote = { k, v -> vm.saveWorkspaceNote(k, v) },
                onDeleteNote = { vm.deleteWorkspaceNote(it) },
                onDismiss = { showProjectRules = false }
            )
        }
        if (isRunningDiagnostics || diagnosticReport != null) {
            DiagnosticsReportDialog(
                isRunning = isRunningDiagnostics,
                report = diagnosticReport,
                onDismiss = { vm.clearDiagnosticReport() }
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when {
                        ev.isCtrlPressed && ev.key == Key.K -> { showCommandPalette = !showCommandPalette; true }
                        ev.isCtrlPressed && ev.key == Key.One -> { navigateTo(AppRoutes.HOME); true }
                        ev.isCtrlPressed && ev.key == Key.Two -> { navigateTo(AppRoutes.TASK); true }
                        ev.isCtrlPressed && ev.key == Key.Three -> { navigateTo(AppRoutes.FILES); true }
                        ev.isCtrlPressed && ev.key == Key.Four -> { navigateTo(AppRoutes.REVIEW); true }
                        ev.isCtrlPressed && ev.key == Key.Grave -> { showTerminalDrawer = !showTerminalDrawer; true }
                        ev.isCtrlPressed && ev.key == Key.S -> { vm.saveOpenFile(); true }
                        ev.isCtrlPressed && ev.isShiftPressed && ev.key == Key.Z -> { vm.editorRedo(); true }
                        ev.isCtrlPressed && ev.key == Key.Z -> { vm.editorUndo(); true }
                        ev.key == Key.Escape -> {
                            when {
                                showCommandPalette -> { showCommandPalette = false; true }
                                showTerminalDrawer -> { showTerminalDrawer = false; true }
                                showMoreSheet -> { showMoreSheet = false; true }
                                showProjectRules -> { showProjectRules = false; true }
                                showShortcuts -> { showShortcuts = false; true }
                                else -> { vm.stopActiveTask(); false }
                            }
                        }
                        else -> false
                    }
                }
        ) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    if (!settings.zenMode) Column {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                            title = {
                                val subtitle = buildString {
                                    activeWorkspace?.name?.takeIf { it.isNotBlank() }?.let { append(it) }
                                    if (activeWorkspace?.isGitRepo == true) {
                                        val branch = gitState.status?.branch ?: "git"
                                        if (isNotEmpty()) append(" • ")
                                        append(branch)
                                    }
                                }
                                Column {
                                    Text(
                                        text = when (currentRoute) {
                                            AppRoutes.HOME -> "Anvil Code"
                                            AppRoutes.TASK -> activeSession?.title ?: "Task"
                                            AppRoutes.FILES -> "Files"
                                            AppRoutes.REVIEW -> "Review"
                                            AppRoutes.JOURNAL -> "Change Journal"
                                            AppRoutes.GIT -> "Git"
                                            AppRoutes.PROVIDERS -> "Providers"
                                            AppRoutes.ENTERPRISE -> "Enterprise Hub"
                                            AppRoutes.SNIPPETS -> "Snippets"
                                            AppRoutes.ANALYTICS -> "Analytics"
                                            AppRoutes.SETTINGS -> "Settings"
                                            else -> "Anvil Code"
                                        },
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (subtitle.isNotEmpty() && currentRoute != AppRoutes.HOME) {
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { showCommandPalette = true },
                                    modifier = Modifier.testTag("topbar_command_palette")
                                ) {
                                    Icon(Icons.Outlined.Search, contentDescription = "Quick Open (Ctrl+K)")
                                }
                                IconButton(
                                    onClick = { showTerminalDrawer = true },
                                    modifier = Modifier.testTag("topbar_terminal")
                                ) {
                                    Icon(Icons.Outlined.Terminal, contentDescription = "Open sandboxed terminal")
                                }
                                IconButton(
                                    onClick = { navigateTo(AppRoutes.SETTINGS) },
                                    modifier = Modifier.testTag("topbar_settings")
                                ) {
                                    Icon(Icons.Outlined.Settings, contentDescription = "Open settings")
                                }
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                },
                bottomBar = {
                    if (!useRail && !settings.zenMode) {
                        Column {
                            StudioStatusBar(
                                workspaceName = activeWorkspace?.name.orEmpty(),
                                branchName = if (activeWorkspace?.isGitRepo == true) gitState.status?.branch ?: "git" else null,
                                isGitDirty = gitState.status?.isClean == false,
                                providerLabel = defaultProvider?.modelName.orEmpty(),
                                pendingReviewCount = pendingChanges.size,
                                tokenCount = activeSession?.usage?.totalTokens ?: 0,
                                isRunning = activeSession?.status == SessionStatus.RUNNING,
                                onWorkspaceClick = { navigateTo(AppRoutes.FILES) },
                                onGitClick = { navigateTo(AppRoutes.GIT) },
                                onProviderClick = { navigateTo(AppRoutes.PROVIDERS) },
                                onReviewClick = { navigateTo(AppRoutes.REVIEW) }
                            )
                            val pillItems = primaryDestinations.map { dest ->
                                PillNavItem(
                                    route = dest.route,
                                    label = dest.label,
                                    selectedIcon = dest.selectedIcon,
                                    unselectedIcon = dest.unselectedIcon,
                                    testTag = dest.testTag,
                                    badgeCount = if (dest.route == AppRoutes.REVIEW) pendingChanges.size else 0
                                )
                            } + PillNavItem(
                                route = "__more__",
                                label = "More",
                                selectedIcon = Icons.Rounded.MoreHoriz,
                                unselectedIcon = Icons.Outlined.MoreHoriz,
                                testTag = "nav_more"
                            )
                            FloatingPillNavBar(
                                items = pillItems,
                                selectedRoute = if (isSecondaryRoute || showMoreSheet) "__more__" else currentRoute,
                                onSelect = { item ->
                                    if (item.route == "__more__") showMoreSheet = true
                                    else navigateTo(item.route)
                                }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(modifier = Modifier.fillMaxHeight()) {
                            (primaryDestinations + secondaryDestinations).forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTo(dest.route) },
                                    icon = {
                                        if (dest.route == AppRoutes.REVIEW && pendingChanges.isNotEmpty()) {
                                            BadgedBox(badge = { Badge { Text("${pendingChanges.size}") } }) {
                                                Icon(if (selected) dest.selectedIcon else dest.unselectedIcon, contentDescription = dest.label)
                                            }
                                        } else {
                                            Icon(if (selected) dest.selectedIcon else dest.unselectedIcon, contentDescription = dest.label)
                                        }
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        if (!isOnline) {
                            OfflineBanner(
                                onOpenAst = { navigateTo(AppRoutes.ENTERPRISE) },
                                onOpenRag = { navigateTo(AppRoutes.ENTERPRISE) },
                                onOpenSnippets = { navigateTo(AppRoutes.SNIPPETS) },
                                onOpenGit = { navigateTo(AppRoutes.GIT) }
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            NavHost(
                                navController = navController,
                                startDestination = AppRoutes.HOME,
                                enterTransition = { fadeIn(animationSpec = tween(180)) },
                                exitTransition = { fadeOut(animationSpec = tween(140)) },
                                popEnterTransition = { fadeIn(animationSpec = tween(180)) },
                                popExitTransition = { fadeOut(animationSpec = tween(140)) }
                            ) {
                                composable(AppRoutes.HOME) {
                                    HomeScreen(
                                        workspaces = workspaces,
                                        activeWorkspace = activeWorkspace,
                                        sessions = sessions,
                                        providers = providers,
                                        pendingReviewCount = pendingChanges.size,
                                        changedFilesCount = changedFilesCount,
                                        totalTokens = analyticsSnapshot.totalTokens,
                                        gitBranch = if (activeWorkspace?.isGitRepo == true) gitState.status?.branch else null,
                                        onSelectWorkspace = { vm.selectWorkspace(it); navigateTo(AppRoutes.FILES) },
                                        onOpenSafTree = { vm.openSafWorkspace(it) },
                                        onImportZip = { vm.importZipWorkspace(it, "Imported.zip") },
                                        onCreateFromTemplate = { n, t, g -> vm.createWorkspaceFromTemplate(n, t, g) },
                                        onCloneGitWorkspace = { u, n -> vm.cloneGitWorkspace(u, n) },
                                        onNewTask = {
                                            vm.startNewSession()
                                            navigateTo(AppRoutes.TASK)
                                        },
                                        onOpenSession = {
                                            vm.selectSession(it.id)
                                            navigateTo(AppRoutes.TASK)
                                        },
                                        onDeleteSession = { vm.deleteSession(it) },
                                        onOpenProviders = { navigateTo(AppRoutes.PROVIDERS) },
                                        onOpenAnalytics = { navigateTo(AppRoutes.ANALYTICS) },
                                        onOpenReview = { navigateTo(AppRoutes.REVIEW) },
                                        onOpenGit = { navigateTo(AppRoutes.GIT) }
                                    )
                                }
                                composable(AppRoutes.TASK) {
                                    TaskScreen(
                                        session = activeSession,
                                        messages = activeMessages,
                                        summaries = activeSummaries,
                                        providers = providers,
                                        workspaceFiles = fileTree,
                                        checkpoints = checkpoints,
                                        arenaResults = arenaResults,
                                        isRunningArena = isRunningArena,
                                        streamingText = streamingText,
                                        streamingReasoning = streamingReasoning,
                                        pendingReviewCount = pendingChanges.size,
                                        pendingCommand = pendingCommand,
                                        activePersonaId = settings.activePersonaId,
                                        onSelectPersona = { pid -> vm.updateSettings { it.copy(activePersonaId = pid) } },
                                        onSendPrompt = { vm.sendUserPrompt(it) },
                                        onRunCouncil = { a, c, g -> vm.runCouncilTask(a, c, g) },
                                        onRunArena = { ids, p -> vm.runArenaCompare(ids, p) },
                                        onAdoptArena = { vm.adoptArenaResponse(it) },
                                        onClearArena = { vm.clearArenaResults() },
                                        onSaveCheckpoint = { vm.saveCheckpoint(it) },
                                        onRestoreCheckpoint = { vm.restoreCheckpoint(it) },
                                        onClearMessages = { vm.clearActiveSessionMessages() },
                                        onUndoLast = { vm.undoLastChange() },
                                        onStop = { vm.stopActiveTask() },
                                        onResume = { vm.resumeActiveSession() },
                                        onSwitchProvider = { pid -> activeSession?.id?.let { vm.switchSessionProvider(it, pid) } },
                                        onChangeApprovalMode = { m -> activeSession?.id?.let { vm.updateSessionApprovalMode(it, m) } },
                                        onUpdateLimits = { lim -> activeSession?.id?.let { vm.updateSessionLimits(it, lim) } },
                                        onOpenReview = { navigateTo(AppRoutes.REVIEW) },
                                        onOpenGit = { navigateTo(AppRoutes.GIT) },
                                        onOpenFiles = { navigateTo(AppRoutes.FILES) },
                                        onOpenRules = { vm.loadProjectInstructions(); showProjectRules = true },
                                        onOpenAnalytics = { navigateTo(AppRoutes.ANALYTICS) },
                                        onCommandResponse = { vm.respondToCommandPrompt(it) }
                                    )
                                }
                                composable(AppRoutes.FILES) {
                                    FilesScreen(
                                        workspace = activeWorkspace,
                                        fileTree = fileTree,
                                        openFile = openFile,
                                        openTabs = openTabs,
                                        splitViewEnabled = splitViewEnabled,
                                        secondaryTabPath = secondaryTabPath,
                                        grepResults = grepResults,
                                        symbolResults = symbolResults,
                                        isSearchingWorkspace = isSearchingWorkspace,
                                        trashItems = trashItems,
                                        settings = settings,
                                        snippets = snippets,
                                        deviceBinaries = deviceBinaries,
                                        sandboxCacheDir = context.cacheDir,
                                        onInsertSnippet = { vm.insertSnippetIntoEditor(it) },
                                        onRefactorWithAgent = { prompt ->
                                            vm.launchTaskWithPrompt(prompt)
                                            navigateTo(AppRoutes.TASK)
                                        },
                                        onSaveTestSnippet = { title, code ->
                                            vm.addSnippet(
                                                CodeSnippet(
                                                    title = title,
                                                    language = "kotlin",
                                                    category = "Tests",
                                                    content = code
                                                )
                                            )
                                            vm.notifyUser("Saved test skeleton '$title' to Snippets.")
                                        },
                                        onSaveReplSnippet = { title, lang, code ->
                                            vm.addSnippet(
                                                CodeSnippet(
                                                    title = title,
                                                    language = lang,
                                                    category = "REPL",
                                                    content = code
                                                )
                                            )
                                            vm.notifyUser("Saved REPL snippet '$title' to Snippets.")
                                        },
                                        onOpenSettings = { navigateTo(AppRoutes.SETTINGS) },
                                        onToggleDir = { vm.toggleDirectory(it) },
                                        onOpenFile = { path, line -> vm.openFile(path, line) },
                                        onSwitchTab = { vm.switchTab(it) },
                                        onCloseTab = { vm.closeTab(it) },
                                        onCloseFile = { vm.closeOpenFile() },
                                        onToggleSplitView = { vm.toggleSplitView() },
                                        onSelectSecondaryTab = { vm.setSecondaryTab(it) },
                                        onEditContent = { vm.updateEditorContent(it) },
                                        onEditTabContent = { p, c -> vm.updateTabContent(p, c) },
                                        onSaveFile = { vm.saveOpenFile() },
                                        onSaveTab = { vm.saveTab(it) },
                                        onUndo = { vm.editorUndo() },
                                        onUndoTab = { vm.undoTab(it) },
                                        onRedo = { vm.editorRedo() },
                                        onRedoTab = { vm.redoTab(it) },
                                        onToggleSoftWrap = { vm.updateSettings { s -> s.copy(editorSoftWrap = !s.editorSoftWrap) } },
                                        onCreate = { p, dir -> vm.createFileOrDir(p, dir) },
                                        onCreateFromTemplate = { p, tpl -> vm.createFileFromTemplate(p, tpl) },
                                        onRenameMove = { f, t -> vm.renameOrMovePath(f, t) },
                                        onDuplicate = { vm.duplicatePath(it) },
                                        onDeleteToTrash = { vm.deletePathToTrash(it) },
                                        onRestoreTrash = { f, r -> vm.restoreTrashItem(f, r) },
                                        onInitGit = { vm.initGitInActiveWorkspace() },
                                        onGrepSearch = { q, r, c -> vm.searchWorkspaceGrep(q, r, c) },
                                        onSymbolSearch = { n, k -> vm.searchWorkspaceSymbols(n, k) }
                                    )
                                }
                                composable(AppRoutes.REVIEW) {
                                    ReviewScreen(
                                        pendingChanges = pendingChanges,
                                        providers = providers,
                                        diffReviewFeedback = diffReviewFeedback,
                                        isReviewingDiff = isReviewingDiff,
                                        onRunAiReview = { vm.reviewPendingChangesWithProvider(it) },
                                        onDismissAiReview = { vm.clearDiffReviewFeedback() },
                                        onHunkDecision = { id, idx, dec -> vm.setHunkDecision(id, idx, dec) },
                                        onApproveChange = { vm.approveChange(it) },
                                        onRejectChange = { vm.rejectChange(it) },
                                        onApproveAll = { vm.approveAllPending() },
                                        onRejectAll = { vm.rejectAllPending() }
                                    )
                                }
                                composable(AppRoutes.JOURNAL) {
                                    JournalScreen(
                                        entries = journalEntries,
                                        activeSessionId = activeSession?.id,
                                        onUndoLast = { vm.undoLastChange() },
                                        onUndoEntry = { vm.undoJournalEntry(it) },
                                        onUndoSession = { vm.undoEntireSession(it) }
                                    )
                                }
                                composable(AppRoutes.GIT) {
                                    GitScreen(
                                        workspace = activeWorkspace,
                                        gitState = gitState,
                                        onRefresh = { vm.refreshGitState() },
                                        onInitGit = { vm.initGitInActiveWorkspace() },
                                        onStage = { vm.gitStage(it) },
                                        onUnstage = { vm.gitUnstage(it) },
                                        onDiscard = { vm.gitDiscard(it) },
                                        onCommit = { vm.gitCommit(it) },
                                        onGenerateAiCommit = { vm.generateAiCommitMessage() },
                                        onLoadCommitDetail = { vm.gitLoadCommitDetail(it) },
                                        onClearCommitDetail = { vm.gitClearCommitDetail() },
                                        onCheckoutBranch = { n, cr -> vm.gitCheckoutBranch(n, cr) },
                                        onMergeBranch = { vm.gitMergeBranch(it) },
                                        onStashCreate = { vm.gitStashCreate(it) },
                                        onStashApply = { ref, drop -> vm.gitStashApply(ref, drop) },
                                        onStashDrop = { vm.gitStashDrop(it) },
                                        onCreateTag = { n, m -> vm.gitCreateTag(n, m) }
                                    )
                                }
                                composable(AppRoutes.PROVIDERS) {
                                    ProvidersScreen(
                                        providers = providers,
                                        testResult = testResult,
                                        fetchedModels = fetchedModels,
                                        onSaveProvider = { p, k, ca -> vm.saveProvider(p, k, ca) },
                                        onSetDefault = { vm.setDefaultProvider(it) },
                                        onDelete = { vm.deleteProvider(it) },
                                        onTestConnection = { p, k -> vm.testProviderConnection(p, k) },
                                        onFetchModels = { p, k -> vm.fetchProviderModels(p, k) },
                                        onRunLiveDiagnostics = { p, k -> vm.runLiveProviderDiagnostics(p, k) },
                                        onRunOfflineSelfTest = { vm.runOfflineAdapterSelfTest() },
                                        vaultCredentials = vaultState.credentials,
                                        vaultPolicies = vaultState.policies,
                                        vaultAuditLog = vaultState.auditLog,
                                        isPingingAllVault = vaultState.isPingingAll,
                                        initialTab = providersInitialTab,
                                        onRefreshVault = { vm.refreshVaultState() },
                                        onAddVaultKey = { pid, label, key, quota, active ->
                                            vm.addVaultCredential(pid, label, key, quota, active)
                                        },
                                        onRotateVaultKey = { pid, label, key, retire ->
                                            vm.rotateVaultKey(pid, label, key, retire)
                                        },
                                        onPromoteVaultKey = { pid, kid -> vm.promoteVaultCredential(pid, kid) },
                                        onRevokeVaultKey = { pid, kid -> vm.revokeVaultCredential(pid, kid) },
                                        onUpdateVaultPolicy = { pid, policy -> vm.updateVaultPolicy(pid, policy) },
                                        onUpdateVaultQuota = { kid, quota -> vm.updateVaultQuota(kid, quota) },
                                        onPingVaultKey = { prov, kid -> vm.pingVaultCredential(prov, kid) },
                                        onPingAllVault = { vm.pingAllVaultCredentials() }
                                    )
                                }
                                composable(AppRoutes.ANALYTICS) {
                                    AnalyticsScreen(
                                        snapshot = analyticsSnapshot,
                                        providers = providers,
                                        customRates = settings.pricingRates,
                                        onUpdateRate = { pid, rate ->
                                            vm.updateSettings { s -> s.copy(pricingRates = s.pricingRates + (pid to rate)) }
                                        }
                                    )
                                }
                                composable(AppRoutes.ENTERPRISE) {
                                    EnterpriseScreen(
                                        workspace = activeWorkspace,
                                        providersCount = providers.size,
                                        activePersonaId = settings.activePersonaId,
                                        onSelectPersona = { pid -> vm.updateSettings { it.copy(activePersonaId = pid) } },
                                        onOpenTaskWithPrompt = { prompt ->
                                            vm.launchTaskWithPrompt(prompt)
                                            navigateTo(AppRoutes.TASK)
                                        },
                                        onShowMessage = { vm.notifyUser(it) }
                                    )
                                }
                                composable(AppRoutes.SNIPPETS) {
                                    SnippetsScreen(
                                        snippets = snippets,
                                        scratchpads = scratchpads,
                                        hasOpenFile = openFile != null,
                                        onAddSnippet = { vm.addSnippet(it) },
                                        onDeleteSnippet = { vm.deleteSnippet(it) },
                                        onInsertIntoEditor = { code ->
                                            vm.insertSnippetIntoEditor(code)
                                            navigateTo(AppRoutes.FILES)
                                        },
                                        onUpdateScratchpad = { vm.updateScratchpad(it) },
                                        onAddScratchpadTab = { vm.addScratchpadTab() },
                                        onDeleteScratchpadTab = { vm.deleteScratchpadTab(it) }
                                    )
                                }
                                composable(AppRoutes.SETTINGS) {
                                    SettingsScreen(
                                        settings = settings,
                                        providers = providers,
                                        deviceBinaries = deviceBinaries,
                                        exportedPreview = exportedPreview,
                                        onUpdateSettings = { vm.updateSettings(it) },
                                        onClearCache = { vm.clearArtifactCache() },
                                        onExportMarkdown = { vm.exportActiveSession(asJson = false) },
                                        onExportJson = { vm.exportActiveSession(asJson = true) },
                                        onDismissExport = { vm.clearExportPreview() },
                                        onOpenShortcuts = { showShortcuts = true },
                                        onOpenGlassThemeDialog = { showGlassThemeDialog = true }
                                    )
                                }
                            }
                            if (settings.zenMode) {
                                androidx.compose.material3.FilledTonalButton(
                                    onClick = { vm.updateSettings { it.copy(zenMode = false) } },
                                    modifier = Modifier
                                        .align(androidx.compose.ui.Alignment.TopEnd)
                                        .padding(12.dp)
                                        .testTag("exit_zen_button")
                                ) {
                                    Text("Exit Zen")
                                }
                            }
                        }
                        if (useRail && !settings.zenMode) {
                            StudioStatusBar(
                                workspaceName = activeWorkspace?.name.orEmpty(),
                                branchName = if (activeWorkspace?.isGitRepo == true) gitState.status?.branch ?: "git" else null,
                                isGitDirty = gitState.status?.isClean == false,
                                providerLabel = defaultProvider?.modelName.orEmpty(),
                                pendingReviewCount = pendingChanges.size,
                                tokenCount = activeSession?.usage?.totalTokens ?: 0,
                                isRunning = activeSession?.status == SessionStatus.RUNNING,
                                onWorkspaceClick = { navigateTo(AppRoutes.FILES) },
                                onGitClick = { navigateTo(AppRoutes.GIT) },
                                onProviderClick = { navigateTo(AppRoutes.PROVIDERS) },
                                onReviewClick = { navigateTo(AppRoutes.REVIEW) }
                            )
                        }
                    }
                }
            }
        }
    }
}
