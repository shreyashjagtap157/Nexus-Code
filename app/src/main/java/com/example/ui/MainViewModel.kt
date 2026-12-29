package com.example.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AnvilApplication
import com.example.core.agent.AgentCallbacks
import com.example.core.agent.AgentInteractionGate
import com.example.core.agent.AgentLoop
import com.example.core.agent.AgentPersistence
import com.example.core.agent.AgentToolBridge
import com.example.core.agent.AiCodeLintEngine
import com.example.core.agent.AiLintReport
import com.example.core.agent.ArenaResult
import com.example.core.agent.AutoTestAgentPhase
import com.example.core.agent.AutoTestLogEntry
import com.example.core.agent.AutoTestRepairState
import com.example.core.agent.AutonomousTestRepairEngine
import com.example.core.agent.CodeRefactorAgentEngine
import com.example.core.agent.DiffReviewFeedback
import com.example.core.agent.LintIssue
import com.example.core.agent.RefactorCleanupPlan
import com.example.core.agent.RefactorScanReport
import com.example.core.agent.StagedGitReviewEngine
import com.example.core.agent.StagedGitReviewReport
import com.example.core.model.AgentMessage
import com.example.core.model.AppSettings
import com.example.core.model.ApprovalMode
import com.example.core.model.ArtifactRecord
import com.example.core.model.ChangeType
import com.example.core.model.ConnectionTestResult
import com.example.core.model.ContextSummaryRecord
import com.example.core.model.FileMetadata
import com.example.core.model.FileNode
import com.example.core.model.GitBranchInfo
import com.example.core.model.GitCommitInfo
import com.example.core.model.GitStatusSummary
import com.example.core.model.HunkDecision
import com.example.core.model.JournalEntry
import com.example.core.model.MessageRole
import com.example.core.model.ProposedChange
import com.example.core.model.ProposedChangeStatus
import com.example.core.model.ProviderProfile
import com.example.core.model.SessionStatus
import com.example.core.model.TaskLimits
import com.example.core.model.TaskSession
import com.example.core.model.ToolDefinition
import com.example.core.model.Workspace
import com.example.core.model.WorkspaceNote
import com.example.core.provider.ProviderDiagnosticReport
import com.example.core.provider.ProviderDiagnostics
import com.example.core.storage.EntityMappers
import com.example.core.storage.KeyRotationPolicy
import com.example.core.storage.PathGuard
import com.example.core.storage.SessionExporter
import com.example.core.storage.VaultAuditEntry
import com.example.core.storage.VaultCredentialMeta
import com.example.core.storage.VaultEndpointValidationResult
import com.example.core.storage.VaultLogic
import com.example.core.storage.WorkspaceTemplate
import com.example.core.tools.AnalyticsSnapshot
import com.example.core.tools.BudgetAlertSeverity
import com.example.core.tools.BudgetPreflightAssessment
import com.example.core.tools.BudgetRunKind
import com.example.core.tools.BudgetThresholdEvaluator
import com.example.core.tools.CodeFormatter
import com.example.core.tools.CommandRunner
import com.example.core.tools.DiffEngine
import com.example.core.tools.DiffSummaryCalculator
import com.example.core.tools.FileEncodingUtils
import com.example.core.tools.FileTemplate
import com.example.core.tools.GitCommitDetail
import com.example.core.tools.GitStashInfo
import com.example.core.tools.GitTagInfo
import com.example.core.tools.GutterDiffKind
import com.example.core.tools.SessionAnalyticsCalculator
import com.example.core.tools.SymbolSearchEngine
import com.example.core.tools.TestCaseItem
import com.example.core.tools.TestRunnerEngine
import com.example.core.tools.TestRunnerEvent
import com.example.core.tools.TestStatus
import com.example.core.tools.ToolContext
import com.example.core.tools.ToolExecutionOutcome
import com.example.core.tools.TotalDiffSummary
import com.example.core.tools.WorkspaceReplaceFileResult
import com.example.core.tools.WorkspaceReplacePreviewReport
import com.example.core.tools.WorkspaceSearchReplaceEngine
import com.example.core.tools.EndpointOperationKind
import com.example.core.tools.MultiProviderTelemetryState
import com.example.core.tools.withEndpointTelemetry
import com.example.ui.components.AppHapticTrigger
import com.example.enterprise.BlameLine
import com.example.enterprise.EnterpriseGitExtras
import com.example.enterprise.MergeConflictBlock
import com.example.service.AgentForegroundService
import com.example.service.BudgetNotificationHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

data class PendingCommandPrompt(
    val commandLine: String,
    val deferred: CompletableDeferred<Boolean>,
    val canWhitelist: Boolean = false,
    val executableKey: String = ""
)

data class AiLintFileState(
    val isAnalyzing: Boolean = false,
    val report: AiLintReport? = null,
    val error: String? = null,
    val providerName: String? = null
)

data class PendingBudgetPrompt(
    val id: String = UUID.randomUUID().toString(),
    val runKind: BudgetRunKind,
    val promptText: String,
    val primaryProvider: ProviderProfile,
    val architectId: String = "",
    val coderId: String = "",
    val arenaProviderIds: List<String> = emptyList(),
    val existingSessionId: String? = null,
    val createNewSession: Boolean = false,
    val assessment: BudgetPreflightAssessment
)

data class OpenFileState(
    val relativePath: String = "",
    val content: String = "",
    val originalContent: String = "",
    val metadata: FileMetadata? = null,
    val hexPreview: String? = null,
    val totalLines: Int = 0,
    val pageStart: Int = 1,
    val isDirty: Boolean = false,
    val undoStack: List<String> = emptyList(),
    val redoStack: List<String> = emptyList(),
    val diffMarkers: Map<Int, GutterDiffKind> = emptyMap(),
    val blameLines: Map<Int, BlameLine> = emptyMap()
)

data class GitUiState(
    val status: GitStatusSummary? = null,
    val log: List<GitCommitInfo> = emptyList(),
    val branches: List<GitBranchInfo> = emptyList(),
    val stashes: List<GitStashInfo> = emptyList(),
    val tags: List<GitTagInfo> = emptyList(),
    val selectedCommit: GitCommitDetail? = null,
    val aiCommitDraft: String = "",
    val isGeneratingCommit: Boolean = false,
    val remoteUrl: String = "",
    val gitUsername: String = "x-access-token",
    val hasGitToken: Boolean = false,
    val tokenFingerprint: String = "",
    val aheadCount: Int = 0,
    val behindCount: Int = 0,
    val isMergingState: Boolean = false,
    val pendingConflictPrompt: Boolean = false,
    val isSyncingRemote: Boolean = false,
    val lastSyncSummary: String? = null,
    val mergeConflicts: List<MergeConflictBlock> = emptyList(),
    val isAuditingStaged: Boolean = false,
    val autoAuditOnStage: Boolean = false,
    val selectedAuditProviderId: String? = null,
    val stagedAuditReport: StagedGitReviewReport? = null,
    val error: String? = null
)

data class WorkspaceGrepMatch(
    val relativePath: String,
    val lineNumber: Int,
    val lineText: String
)

data class SessionCheckpoint(
    val id: String,
    val sessionId: String,
    val label: String,
    val messageCount: Int,
    val lastTimestampMs: Long,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class TerminalCommandEntry(
    val id: String,
    val commandLine: String,
    val cwd: String,
    val exitCode: Int,
    val timedOut: Boolean,
    val durationMs: Long,
    val output: String,
    val timestampMs: Long = System.currentTimeMillis()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AnvilApplication
    private val c = app.container
    private val db = c.database

    val settings: StateFlow<AppSettings> = c.preferences.settingsState

    private val _isStartupReady = MutableStateFlow(true)
    val isStartupReady: StateFlow<Boolean> = _isStartupReady.asStateFlow()

    val providers: StateFlow<List<ProviderProfile>> = db.providerDao().observeAll()
        .map { list -> list.map { with(EntityMappers) { it.toModel(c.secretVault.hasApiKey(it.id)) } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val workspaces: StateFlow<List<Workspace>> = db.workspaceDao().observeAll()
        .map { list -> list.map { with(EntityMappers) { it.toModel() } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sessions: StateFlow<List<TaskSession>> = db.sessionDao().observeAll()
        .map { list -> list.map { with(EntityMappers) { it.toModel() } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingChanges: StateFlow<List<ProposedChange>> = db.proposedChangeDao().observePending()
        .map { list -> list.map { with(EntityMappers) { it.toModel() } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allJournalEntries: StateFlow<List<JournalEntry>> = db.journalDao().observeAll()
        .map { list -> list.map { with(EntityMappers) { it.toModel() } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeWorkspaceId = MutableStateFlow<String?>(null)
    val activeWorkspaceId: StateFlow<String?> = _activeWorkspaceId.asStateFlow()

    val activeWorkspace: StateFlow<Workspace?> = combine(workspaces, _activeWorkspaceId) { list, id ->
        list.find { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    val activeSession: StateFlow<TaskSession?> = combine(sessions, _activeSessionId) { list, id ->
        list.find { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _activeMessages = MutableStateFlow<List<AgentMessage>>(emptyList())
    val activeMessages: StateFlow<List<AgentMessage>> = _activeMessages.asStateFlow()

    private val _activeSummaries = MutableStateFlow<List<ContextSummaryRecord>>(emptyList())
    val activeSummaries: StateFlow<List<ContextSummaryRecord>> = _activeSummaries.asStateFlow()

    private val _workspaceNotes = MutableStateFlow<List<WorkspaceNote>>(emptyList())
    val workspaceNotes: StateFlow<List<WorkspaceNote>> = _workspaceNotes.asStateFlow()

    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    private val _streamingReasoning = MutableStateFlow("")
    val streamingReasoning: StateFlow<String> = _streamingReasoning.asStateFlow()

    private val _fileTree = MutableStateFlow<List<FileNode>>(emptyList())
    val fileTree: StateFlow<List<FileNode>> = _fileTree.asStateFlow()

    private val _expandedDirs = MutableStateFlow<Set<String>>(emptySet())
    val expandedDirs: StateFlow<Set<String>> = _expandedDirs.asStateFlow()

    private val _openFile = MutableStateFlow<OpenFileState?>(null)
    val openFile: StateFlow<OpenFileState?> = _openFile.asStateFlow()

    private val _openTabs = MutableStateFlow<List<OpenFileState>>(emptyList())
    val openTabs: StateFlow<List<OpenFileState>> = _openTabs.asStateFlow()

    private val _grepResults = MutableStateFlow<List<WorkspaceGrepMatch>>(emptyList())
    val grepResults: StateFlow<List<WorkspaceGrepMatch>> = _grepResults.asStateFlow()

    private val _workspaceReplacePreview = MutableStateFlow<List<WorkspaceReplaceFileResult>>(emptyList())
    val workspaceReplacePreview: StateFlow<List<WorkspaceReplaceFileResult>> = _workspaceReplacePreview.asStateFlow()

    private val _workspaceReplaceDiffReport = MutableStateFlow<WorkspaceReplacePreviewReport?>(null)
    val workspaceReplaceDiffReport: StateFlow<WorkspaceReplacePreviewReport?> = _workspaceReplaceDiffReport.asStateFlow()

    private val _isGeneratingReplaceDiff = MutableStateFlow(false)
    val isGeneratingReplaceDiff: StateFlow<Boolean> = _isGeneratingReplaceDiff.asStateFlow()

    private val _autoTestState = MutableStateFlow(AutoTestRepairState())
    val autoTestState: StateFlow<AutoTestRepairState> = _autoTestState.asStateFlow()

    private val _refactorScanReport = MutableStateFlow<RefactorScanReport?>(null)
    val refactorScanReport: StateFlow<RefactorScanReport?> = _refactorScanReport.asStateFlow()

    private val _isScanningRefactor = MutableStateFlow(false)
    val isScanningRefactor: StateFlow<Boolean> = _isScanningRefactor.asStateFlow()

    private val _isExecutingRefactorPlan = MutableStateFlow(false)
    val isExecutingRefactorPlan: StateFlow<Boolean> = _isExecutingRefactorPlan.asStateFlow()

    private val _lastRefactorSummary = MutableStateFlow<String?>(null)
    val lastRefactorSummary: StateFlow<String?> = _lastRefactorSummary.asStateFlow()

    private var autoTestJob: Job? = null
    @Volatile
    private var suppressAutoTestHook = false

    private val _isSearchingWorkspace = MutableStateFlow(false)
    val isSearchingWorkspace: StateFlow<Boolean> = _isSearchingWorkspace.asStateFlow()

    private val _symbolResults = MutableStateFlow<List<SymbolSearchEngine.SymbolMatch>>(emptyList())
    val symbolResults: StateFlow<List<SymbolSearchEngine.SymbolMatch>> = _symbolResults.asStateFlow()

    private val _projectInstructions = MutableStateFlow("")
    val projectInstructions: StateFlow<String> = _projectInstructions.asStateFlow()

    private val _diagnosticReport = MutableStateFlow<ProviderDiagnosticReport?>(null)
    val diagnosticReport: StateFlow<ProviderDiagnosticReport?> = _diagnosticReport.asStateFlow()

    private val _isRunningDiagnostics = MutableStateFlow(false)
    val isRunningDiagnostics: StateFlow<Boolean> = _isRunningDiagnostics.asStateFlow()

    private val _arenaResults = MutableStateFlow<List<ArenaResult>>(emptyList())
    val arenaResults: StateFlow<List<ArenaResult>> = _arenaResults.asStateFlow()

    private val _isRunningArena = MutableStateFlow(false)
    val isRunningArena: StateFlow<Boolean> = _isRunningArena.asStateFlow()

    private val _diffReviewFeedback = MutableStateFlow<DiffReviewFeedback?>(null)
    val diffReviewFeedback: StateFlow<DiffReviewFeedback?> = _diffReviewFeedback.asStateFlow()

    private val _isReviewingDiff = MutableStateFlow(false)
    val isReviewingDiff: StateFlow<Boolean> = _isReviewingDiff.asStateFlow()

    private val _checkpoints = MutableStateFlow<List<SessionCheckpoint>>(emptyList())
    val checkpoints: StateFlow<List<SessionCheckpoint>> = _checkpoints.asStateFlow()

    private val _trashItems = MutableStateFlow<List<Pair<File, String>>>(emptyList())
    val trashItems: StateFlow<List<Pair<File, String>>> = _trashItems.asStateFlow()

    private val _gitState = MutableStateFlow(GitUiState())
    val gitState: StateFlow<GitUiState> = _gitState.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    val providerRouter: com.example.core.provider.ProviderRouter get() = c.providerRouter
    suspend fun resolveApiKey(providerId: String): String = withContext(Dispatchers.IO) {
        c.secretVault.resolveActiveApiKey(providerId, false).second
    }

    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _providerTestResult = MutableStateFlow<Pair<String, ConnectionTestResult>?>(null)
    val providerTestResult: StateFlow<Pair<String, ConnectionTestResult>?> = _providerTestResult.asStateFlow()

    private val _fetchedModels = MutableStateFlow<Pair<String, List<String>>?>(null)
    val fetchedModels: StateFlow<Pair<String, List<String>>?> = _fetchedModels.asStateFlow()

    data class VaultUiState(
        val credentials: List<VaultCredentialMeta> = emptyList(),
        val policies: Map<String, KeyRotationPolicy> = emptyMap(),
        val auditLog: List<VaultAuditEntry> = emptyList(),
        val isPingingAll: Boolean = false,
        val keystoreVerified: Boolean = true,
        val keystoreStatus: String = "AndroidKeyStore AES-256-GCM",
        val endpointValidations: Map<String, VaultEndpointValidationResult> = emptyMap(),
        val validatingKeyIds: Set<String> = emptySet(),
        val draftValidation: VaultEndpointValidationResult? = null,
        val isValidatingDraft: Boolean = false
    )

    private val _vaultState = MutableStateFlow(VaultUiState())
    val vaultState: StateFlow<VaultUiState> = _vaultState.asStateFlow()

    private val _pendingCommand = MutableStateFlow<PendingCommandPrompt?>(null)
    val pendingCommand: StateFlow<PendingCommandPrompt?> = _pendingCommand.asStateFlow()

    private val _pendingBudgetPrompt = MutableStateFlow<PendingBudgetPrompt?>(null)
    val pendingBudgetPrompt: StateFlow<PendingBudgetPrompt?> = _pendingBudgetPrompt.asStateFlow()

    private val alertedMilestonesBySession = mutableMapOf<String, MutableSet<String>>()

    private val _deviceBinaries = MutableStateFlow<Map<String, String?>>(emptyMap())
    val deviceBinaries: StateFlow<Map<String, String?>> = _deviceBinaries.asStateFlow()

    private val _exportedPreview = MutableStateFlow<Pair<String, String>?>(null)
    val exportedPreview: StateFlow<Pair<String, String>?> = _exportedPreview.asStateFlow()

    private val _terminalHistory = MutableStateFlow<List<TerminalCommandEntry>>(emptyList())
    val terminalHistory: StateFlow<List<TerminalCommandEntry>> = _terminalHistory.asStateFlow()

    private val _isRunningTerminalCmd = MutableStateFlow(false)
    val isRunningTerminalCmd: StateFlow<Boolean> = _isRunningTerminalCmd.asStateFlow()

    private val _terminalCwdRel = MutableStateFlow("")
    val terminalCwdRel: StateFlow<String> = _terminalCwdRel.asStateFlow()

    private val _terminalStreamingOutput = MutableStateFlow("")
    val terminalStreamingOutput: StateFlow<String> = _terminalStreamingOutput.asStateFlow()

    private val _terminalActiveCommand = MutableStateFlow<String?>(null)
    val terminalActiveCommand: StateFlow<String?> = _terminalActiveCommand.asStateFlow()

    private val _aiLintByFile = MutableStateFlow<Map<String, AiLintFileState>>(emptyMap())
    val aiLintByFile: StateFlow<Map<String, AiLintFileState>> = _aiLintByFile.asStateFlow()

    private val _autoAiLintEnabled = MutableStateFlow(true)
    val autoAiLintEnabled: StateFlow<Boolean> = _autoAiLintEnabled.asStateFlow()

    private val activeTerminalProcess = AtomicReference<Process?>(null)
    private var activeTerminalJob: Job? = null
    private var activeAiLintJob: Job? = null

    private val _quickOpenRecents = MutableStateFlow<List<String>>(emptyList())
    val quickOpenRecents: StateFlow<List<String>> = _quickOpenRecents.asStateFlow()

    private val _splitViewEnabled = MutableStateFlow(false)
    val splitViewEnabled: StateFlow<Boolean> = _splitViewEnabled.asStateFlow()

    private val _secondaryTabPath = MutableStateFlow<String?>(null)
    val secondaryTabPath: StateFlow<String?> = _secondaryTabPath.asStateFlow()

    private val snippetStore = com.example.enterprise.SnippetAndScratchpadStore(app)
    private val _snippets = MutableStateFlow(snippetStore.loadSnippets())
    val snippets: StateFlow<List<com.example.enterprise.CodeSnippet>> = _snippets.asStateFlow()

    private val _scratchpads = MutableStateFlow(snippetStore.loadScratchpads())
    val scratchpads: StateFlow<List<com.example.enterprise.ScratchpadTab>> = _scratchpads.asStateFlow()

    val diffSummary: StateFlow<TotalDiffSummary> = pendingChanges
        .map { DiffSummaryCalculator.fromProposedChanges(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            TotalDiffSummary(emptyList(), 0, 0, 0, 0, 0)
        )

    val analyticsSnapshot: StateFlow<AnalyticsSnapshot> = combine(
        sessions,
        providers,
        allJournalEntries,
        settings
    ) { sess, prov, journal, s ->
        SessionAnalyticsCalculator.compute(sess, prov, journal, s.pricingRates)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        SessionAnalyticsCalculator.compute(emptyList(), emptyList(), emptyList(), emptyMap())
    )

    val telemetryState: StateFlow<MultiProviderTelemetryState> = c.telemetryTracker.state

    private val _hapticEvents = MutableSharedFlow<AppHapticTrigger>(extraBufferCapacity = 16)
    val hapticEvents: SharedFlow<AppHapticTrigger> = _hapticEvents.asSharedFlow()

    fun emitHaptic(trigger: AppHapticTrigger) {
        if (settings.value.hapticFeedbackEnabled) {
            _hapticEvents.tryEmit(trigger)
        }
    }

    fun clearEndpointTelemetry() {
        c.telemetryTracker.clearSessionTelemetry()
    }

    private var activeAgentJob: Job? = null
    private var messageObserverJob: Job? = null
    private val readFileHashes = mutableMapOf<String, String>()

    init {
        c.stopActiveTask = { stopActiveTask() }
        viewModelScope.launch {
            settings.collect { s ->
                c.telemetryTracker.updateCustomRates(s.pricingRates)
            }
        }
        viewModelScope.launch {
            try {
                // Mark any sessions left RUNNING from previous process death as INTERRUPTED
                val stuck = db.sessionDao().getActiveSessions()
                stuck.forEach { s ->
                    if (s.status == SessionStatus.RUNNING.name) {
                        db.sessionDao().updateStatus(s.id, SessionStatus.INTERRUPTED.name, System.currentTimeMillis())
                    }
                }
                val starter = c.workspaceRepo.ensureStarterWorkspace()
                _activeWorkspaceId.value = starter.id
                refreshWorkspaceData(starter)
                _deviceBinaries.value = withContext(Dispatchers.IO) { CommandRunner.detectDeviceBinaries() }
                checkConnectivity()
            } finally {
                _isStartupReady.value = true
            }
        }
        viewModelScope.launch {
            _activeSessionId.collect { sid ->
                observeSessionDetails(sid)
            }
        }
    }

    fun checkConnectivity() {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val net = cm?.activeNetwork
        val caps = net?.let { cm.getNetworkCapabilities(it) }
        _isOnline.value = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun showBanner(msg: String) {
        _bannerMessage.value = msg
    }

    private fun guardFor(ws: Workspace): PathGuard {
        val s = settings.value
        return PathGuard(
            workspaceRoot = File(ws.rootPath),
            protectedPatterns = s.protectedPaths,
            userIgnorePatterns = s.ignorePatterns,
            appPrivateDataDir = app.filesDir.parentFile
        )
    }

    // --- Workspace Management ---

    fun selectWorkspace(ws: Workspace) {
        _activeWorkspaceId.value = ws.id
        _openFile.value = null
        _openTabs.value = emptyList()
        _grepResults.value = emptyList()
        _symbolResults.value = emptyList()
        _expandedDirs.value = emptySet()
        _refactorScanReport.value = null
        _lastRefactorSummary.value = null
        viewModelScope.launch {
            val refreshed = c.workspaceRepo.refreshGitFlag(ws)
            c.workspaceRepo.touchWorkspace(refreshed)
            refreshWorkspaceData(refreshed)
        }
    }

    fun createWorkspaceFromTemplate(name: String, template: WorkspaceTemplate, initGit: Boolean = true) {
        viewModelScope.launch {
            c.workspaceRepo.createFromTemplate(name, template, initGit).fold(
                onSuccess = { ws ->
                    _activeWorkspaceId.value = ws.id
                    _openFile.value = null
                    _openTabs.value = emptyList()
                    _expandedDirs.value = emptySet()
                    refreshWorkspaceData(ws)
                    showBanner("Created workspace '${ws.name}' from ${template.label}.")
                },
                onFailure = { showBanner("Workspace creation failed: ${it.message}") }
            )
        }
    }

    fun cloneGitWorkspace(url: String, name: String? = null) {
        viewModelScope.launch {
            showBanner("Cloning repository…")
            c.workspaceRepo.cloneGitWorkspace(url, name).fold(
                onSuccess = { ws ->
                    _activeWorkspaceId.value = ws.id
                    _openFile.value = null
                    _openTabs.value = emptyList()
                    _expandedDirs.value = emptySet()
                    refreshWorkspaceData(ws)
                    showBanner("Cloned '${ws.name}'.")
                },
                onFailure = { showBanner("Clone failed: ${it.message}") }
            )
        }
    }

    fun importZipWorkspace(uri: Uri, name: String?) {
        viewModelScope.launch {
            c.workspaceRepo.importZip(uri, name).fold(
                onSuccess = { ws ->
                    _activeWorkspaceId.value = ws.id
                    refreshWorkspaceData(ws)
                    showBanner("Imported workspace '${ws.name}'.")
                },
                onFailure = { showBanner("ZIP import failed: ${it.message}") }
            )
        }
    }

    fun openSafWorkspace(treeUri: Uri) {
        viewModelScope.launch {
            c.workspaceRepo.openSafTree(treeUri).fold(
                onSuccess = { ws ->
                    _activeWorkspaceId.value = ws.id
                    refreshWorkspaceData(ws)
                    showBanner("Opened folder '${ws.name}'.")
                },
                onFailure = { showBanner("Could not open folder: ${it.message}") }
            )
        }
    }

    fun refreshActiveWorkspace() {
        activeWorkspace.value?.let { ws ->
            viewModelScope.launch {
                val refreshed = c.workspaceRepo.refreshGitFlag(ws)
                refreshWorkspaceData(refreshed)
            }
        }
    }

    private suspend fun refreshWorkspaceData(ws: Workspace) = withContext(Dispatchers.IO) {
        val guard = guardFor(ws)
        _fileTree.value = buildFileTree(guard, _expandedDirs.value)
        _trashItems.value = c.workspaceRepo.listTrash(ws)
        _workspaceNotes.value = db.noteDao().getForWorkspace(ws.id).map { with(EntityMappers) { it.toModel() } }
        val anvilFile = File(ws.rootPath, "ANVIL.md")
        _projectInstructions.value = if (anvilFile.exists() && anvilFile.isFile) {
            runCatching { anvilFile.readText(Charsets.UTF_8) }.getOrDefault("")
        } else {
            c.workspaceRepo.loadProjectInstructions(ws)
        }
        if (ws.isGitRepo || c.gitManager.isRepository(File(ws.rootPath))) {
            refreshGitState(ws)
        } else {
            _gitState.value = GitUiState()
        }
        rediscoverWorkspaceTestsLocked(ws, guard)
    }

    fun loadProjectInstructions() {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val anvilFile = File(ws.rootPath, "ANVIL.md")
            _projectInstructions.value = if (anvilFile.exists() && anvilFile.isFile) {
                runCatching { anvilFile.readText(Charsets.UTF_8) }.getOrDefault("")
            } else {
                c.workspaceRepo.loadProjectInstructions(ws)
            }
        }
    }

    fun saveProjectInstructions(content: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                val target = guard.resolve("ANVIL.md", allowRoot = false)
                com.example.core.storage.AtomicFileWriter.writeAtomic(target, content)
                _projectInstructions.value = content
                refreshWorkspaceData(ws)
                showBanner("Saved ANVIL.md project rules.")
            }.onFailure { showBanner("Failed to save ANVIL.md: ${it.message}") }
        }
    }

    fun saveWorkspaceNote(key: String, value: String) {
        val ws = activeWorkspace.value ?: return
        val k = key.trim()
        if (k.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            db.noteDao().upsert(com.example.core.storage.WorkspaceNoteEntity(ws.id, k, value.trim(), System.currentTimeMillis()))
            _workspaceNotes.value = db.noteDao().getForWorkspace(ws.id).map { with(EntityMappers) { it.toModel() } }
            showBanner("Saved note '$k'.")
        }
    }

    fun deleteWorkspaceNote(key: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.noteDao().deleteNote(ws.id, key)
            _workspaceNotes.value = db.noteDao().getForWorkspace(ws.id).map { with(EntityMappers) { it.toModel() } }
            showBanner("Removed note '$key'.")
        }
    }

    fun searchWorkspaceGrep(query: String, regex: Boolean = false, caseSensitive: Boolean = false) {
        val ws = activeWorkspace.value ?: return
        val q = query.trim()
        if (q.isEmpty()) {
            _grepResults.value = emptyList()
            return
        }
        _isSearchingWorkspace.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val guard = guardFor(ws)
                val matcher = runCatching {
                    val opts = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
                    if (regex) Regex(q, opts) else Regex(Regex.escape(q), opts)
                }.getOrElse {
                    showBanner("Invalid regex: ${it.message}")
                    return@launch
                }
                val hits = mutableListOf<WorkspaceGrepMatch>()
                fun walk(dir: File) {
                    if (hits.size >= 200) return
                    val children = dir.listFiles().orEmpty()
                    for (child in children) {
                        if (hits.size >= 200) break
                        if (child.name == ".git" || child.name == ".anvil_trash") continue
                        val rel = runCatching { guard.relativeToRoot(child) }.getOrNull() ?: continue
                        if (guard.isIgnored(rel, child.isDirectory)) continue
                        if (child.isDirectory) {
                            walk(child)
                        } else if (child.isFile && child.length() <= 512_000L) {
                            val bytes = runCatching { child.readBytes() }.getOrNull() ?: continue
                            if (FileEncodingUtils.isBinary(bytes)) continue
                            val text = FileEncodingUtils.decode(bytes).text
                            text.lineSequence().forEachIndexed { idx, line ->
                                if (hits.size < 200 && matcher.containsMatchIn(line)) {
                                    hits.add(WorkspaceGrepMatch(rel, idx + 1, line.trim().take(180)))
                                }
                            }
                        }
                    }
                }
                walk(guard.workspaceRoot)
                _grepResults.value = hits
            } finally {
                _isSearchingWorkspace.value = false
            }
        }
    }

    fun searchWorkspaceSymbols(nameFilter: String = "", kindFilter: String = "all") {
        val ws = activeWorkspace.value ?: return
        _isSearchingWorkspace.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val guard = guardFor(ws)
                val matches = mutableListOf<SymbolSearchEngine.SymbolMatch>()
                fun walk(dir: File) {
                    if (matches.size >= 250) return
                    for (child in dir.listFiles().orEmpty()) {
                        if (matches.size >= 250) break
                        if (child.name == ".git" || child.name == ".anvil_trash") continue
                        val rel = runCatching { guard.relativeToRoot(child) }.getOrNull() ?: continue
                        if (guard.isIgnored(rel, child.isDirectory)) continue
                        if (child.isDirectory) {
                            walk(child)
                        } else if (child.isFile && child.length() <= 512_000L) {
                            val ext = child.extension.lowercase()
                            if (ext !in setOf("kt", "java", "js", "jsx", "ts", "tsx", "py", "go", "rs", "c", "h", "cpp", "hpp")) continue
                            val text = runCatching { child.readText(Charsets.UTF_8) }.getOrNull() ?: continue
                            matches.addAll(SymbolSearchEngine.extract(rel, text, nameFilter, kindFilter))
                        }
                    }
                }
                walk(guard.workspaceRoot)
                _symbolResults.value = matches.take(250)
            } finally {
                _isSearchingWorkspace.value = false
            }
        }
    }

    fun previewWorkspaceReplace(query: String, regex: Boolean, caseSensitive: Boolean) {
        val ws = activeWorkspace.value ?: return
        if (query.isEmpty()) {
            _workspaceReplacePreview.value = emptyList()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            WorkspaceSearchReplaceEngine.previewReplaceCounts(
                guard = guardFor(ws),
                query = query,
                isRegex = regex,
                caseSensitive = caseSensitive
            ).fold(
                onSuccess = { _workspaceReplacePreview.value = it },
                onFailure = { showBanner("Replace preview error: ${it.message}") }
            )
        }
    }

    fun previewWorkspaceReplaceDiffs(
        query: String,
        replacement: String,
        regex: Boolean,
        caseSensitive: Boolean,
        wholeWord: Boolean,
        pathFilterGlob: String
    ) {
        val ws = activeWorkspace.value ?: return
        if (query.isEmpty()) {
            _workspaceReplaceDiffReport.value = null
            _workspaceReplacePreview.value = emptyList()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isGeneratingReplaceDiff.value = true
            try {
                val report = WorkspaceSearchReplaceEngine.previewReplaceDiffs(
                    guard = guardFor(ws),
                    query = query,
                    replacement = replacement,
                    isRegex = regex,
                    caseSensitive = caseSensitive,
                    wholeWord = wholeWord,
                    pathFilterGlob = pathFilterGlob
                )
                _workspaceReplaceDiffReport.value = report
                _workspaceReplacePreview.value = report.filePreviews.map {
                    WorkspaceReplaceFileResult(it.relativePath, it.replacementsCount)
                }
            } finally {
                _isGeneratingReplaceDiff.value = false
            }
        }
    }

    fun clearWorkspaceReplaceDiffReport() {
        _workspaceReplaceDiffReport.value = null
    }

    fun replaceAcrossWorkspace(
        query: String,
        replacement: String,
        regex: Boolean,
        caseSensitive: Boolean,
        wholeWord: Boolean = false,
        pathFilterGlob: String = "",
        includedPaths: Set<String>? = null
    ) {
        val ws = activeWorkspace.value ?: return
        if (query.isEmpty()) {
            showBanner("Enter a search query first.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isSearchingWorkspace.value = true
            try {
                val targetSessionId = activeSession.value?.id ?: "workspace-replace-${ws.id}"
                WorkspaceSearchReplaceEngine.replaceAcrossWorkspace(
                    guard = guardFor(ws),
                    query = query,
                    replacement = replacement,
                    isRegex = regex,
                    caseSensitive = caseSensitive,
                    workspaceId = ws.id,
                    sessionId = targetSessionId,
                    journalService = c.journalService,
                    wholeWord = wholeWord,
                    pathFilterGlob = pathFilterGlob,
                    includedPaths = includedPaths
                ).fold(
                    onSuccess = { summary ->
                        _workspaceReplacePreview.value = emptyList()
                        _workspaceReplaceDiffReport.value = null
                        val changedPaths = summary.fileResults.map { it.relativePath }.toSet()
                        reloadOpenTabsForPaths(ws, changedPaths)
                        refreshWorkspaceData(ws)
                        searchWorkspaceGrep(query, regex, caseSensitive)
                        showBanner(
                            if (summary.filesModified == 0) "No matches replaced."
                            else "Replaced ${summary.totalReplacements} occurrence(s) across ${summary.filesModified} file(s) (recorded in Journal)."
                        )
                        if (changedPaths.isNotEmpty()) {
                            triggerAutoTestsOnFileModification(changedPaths.toList())
                        }
                    },
                    onFailure = { showBanner("Workspace replace failed: ${it.message}") }
                )
            } finally {
                _isSearchingWorkspace.value = false
            }
        }
    }

    private fun buildFileTree(guard: PathGuard, expanded: Set<String>): List<FileNode> {
        val result = mutableListOf<FileNode>()
        fun walk(dir: File, depth: Int) {
            val children = dir.listFiles()
                ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
                .orEmpty()
            for (child in children) {
                if (child.name == ".anvil_trash") continue
                val rel = runCatching { guard.relativeToRoot(child) }.getOrNull() ?: continue
                val ignored = guard.isIgnored(rel, child.isDirectory)
                result.add(
                    FileNode(
                        relativePath = rel,
                        name = child.name,
                        isDirectory = child.isDirectory,
                        sizeBytes = if (child.isFile) child.length() else 0L,
                        lastModifiedMs = child.lastModified(),
                        isIgnored = ignored,
                        isProtected = guard.isProtected(rel),
                        childrenLoaded = rel in expanded,
                        depth = depth
                    )
                )
                if (child.isDirectory && rel in expanded) {
                    walk(child, depth + 1)
                }
            }
        }
        walk(guard.workspaceRoot, 0)
        return result
    }

    fun toggleDirectory(relativePath: String) {
        val ws = activeWorkspace.value ?: return
        val next = if (relativePath in _expandedDirs.value) {
            _expandedDirs.value - relativePath
        } else {
            _expandedDirs.value + relativePath
        }
        _expandedDirs.value = next
        viewModelScope.launch(Dispatchers.IO) {
            _fileTree.value = buildFileTree(guardFor(ws), next)
        }
    }

    private fun upsertOpenTab(state: OpenFileState) {
        _openFile.value = state
        val existing = _openTabs.value
        _openTabs.value = if (existing.any { it.relativePath == state.relativePath }) {
            existing.map { if (it.relativePath == state.relativePath) state else it }
        } else {
            (existing + state).takeLast(12)
        }
    }

    fun switchTab(relativePath: String) {
        val tab = _openTabs.value.find { it.relativePath == relativePath } ?: return
        _openFile.value = tab
    }

    fun closeTab(relativePath: String) {
        val remaining = _openTabs.value.filterNot { it.relativePath == relativePath }
        _openTabs.value = remaining
        if (_openFile.value?.relativePath == relativePath) {
            _openFile.value = remaining.lastOrNull()
        }
        if (_secondaryTabPath.value == relativePath) {
            _secondaryTabPath.value = remaining.firstOrNull { it.relativePath != _openFile.value?.relativePath }?.relativePath
        }
    }

    fun toggleSplitView() {
        val next = !_splitViewEnabled.value
        _splitViewEnabled.value = next
        if (next && _secondaryTabPath.value == null) {
            _secondaryTabPath.value = _openTabs.value
                .firstOrNull { it.relativePath != _openFile.value?.relativePath }
                ?.relativePath
        }
    }

    fun setSecondaryTab(relativePath: String?) {
        _secondaryTabPath.value = relativePath
    }

    fun openFile(relativePath: String, startLine: Int = 1) {
        val ws = activeWorkspace.value ?: return
        _quickOpenRecents.value = (listOf(relativePath) + _quickOpenRecents.value.filterNot { it == relativePath }).take(12)
        val existingTab = _openTabs.value.find { it.relativePath == relativePath && it.isDirty && startLine == 1 }
        if (existingTab != null) {
            _openFile.value = existingTab
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                val file = guard.resolve(relativePath, allowRoot = false)
                if (!file.exists() || !file.isFile) {
                    showBanner("File not found: $relativePath")
                    return@launch
                }
                val meta = FileEncodingUtils.metadataOf(file, relativePath, guard.isProtected(relativePath))
                if (meta.isBinary) {
                    val hex = FileEncodingUtils.hexPreview(file)
                    upsertOpenTab(
                        OpenFileState(
                            relativePath = relativePath,
                            content = "",
                            originalContent = "",
                            metadata = meta,
                            hexPreview = hex,
                            totalLines = 0
                        )
                    )
                } else {
                    val content = if (file.length() <= 250_000L) {
                        val decoded = FileEncodingUtils.decode(file.readBytes())
                        decoded.text
                    } else {
                        FileEncodingUtils.readPage(file, startLine, startLine + 400).first
                    }
                    if (meta.sha256.isNotBlank()) readFileHashes[relativePath] = meta.sha256
                    val markers = if (ws.isGitRepo || c.gitManager.isRepository(File(ws.rootPath))) {
                        c.gitManager.lineDiffMarkers(File(ws.rootPath), relativePath)
                    } else emptyMap()
                    val blameMap = if (ws.isGitRepo || c.gitManager.isRepository(File(ws.rootPath))) {
                        EnterpriseGitExtras.computeBlame(File(ws.rootPath), relativePath, maxLines = 400)
                            .associateBy { it.lineNumber }
                    } else emptyMap()
                    upsertOpenTab(
                        OpenFileState(
                            relativePath = relativePath,
                            content = content,
                            originalContent = content,
                            metadata = meta,
                            hexPreview = null,
                            totalLines = meta.lineCount,
                            pageStart = startLine,
                            diffMarkers = markers,
                            blameLines = blameMap
                        )
                    )
                    scheduleRealtimeAiLint(relativePath, content, immediate = true)
                }
            }.onFailure { showBanner("Cannot open file: ${it.message}") }
        }
    }

    fun formatOpenFile() {
        val cur = _openFile.value ?: return
        if (cur.hexPreview != null) return
        val res = CodeFormatter.format(cur.relativePath, cur.content)
        if (!res.formatted) {
            showBanner(res.message)
            return
        }
        if (res.content == cur.content) {
            showBanner("${cur.relativePath} is already cleanly formatted.")
            return
        }
        updateEditorContent(res.content)
        showBanner(res.message)
    }

    fun closeOpenFile() {
        val cur = _openFile.value
        if (cur != null) closeTab(cur.relativePath) else _openFile.value = null
    }

    fun updateEditorContent(newContent: String) {
        val cur = _openFile.value ?: return
        if (newContent == cur.content) return
        upsertOpenTab(
            cur.copy(
                content = newContent,
                isDirty = newContent != cur.originalContent,
                undoStack = (cur.undoStack + cur.content).takeLast(40),
                redoStack = emptyList()
            )
        )
        scheduleRealtimeAiLint(cur.relativePath, newContent, immediate = false)
    }

    fun editorUndo() {
        val cur = _openFile.value ?: return
        val prev = cur.undoStack.lastOrNull() ?: return
        upsertOpenTab(
            cur.copy(
                content = prev,
                isDirty = prev != cur.originalContent,
                undoStack = cur.undoStack.dropLast(1),
                redoStack = (cur.redoStack + cur.content).takeLast(40)
            )
        )
    }

    fun editorRedo() {
        val cur = _openFile.value ?: return
        val next = cur.redoStack.lastOrNull() ?: return
        upsertOpenTab(
            cur.copy(
                content = next,
                isDirty = next != cur.originalContent,
                undoStack = (cur.undoStack + cur.content).takeLast(40),
                redoStack = cur.redoStack.dropLast(1)
            )
        )
    }

    fun saveOpenFile() {
        val ws = activeWorkspace.value ?: return
        val cur = _openFile.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                if (guard.isProtected(cur.relativePath)) {
                    showBanner("Cannot save protected file: ${cur.relativePath}")
                    return@launch
                }
                val file = guard.resolve(cur.relativePath, allowRoot = false)
                // Preserve original line endings (CRLF vs LF)
                val normalized = cur.content.replace("\r\n", "\n")
                val toWrite = if (cur.metadata?.lineEnding == com.example.core.model.LineEnding.CRLF) {
                    normalized.replace("\n", "\r\n")
                } else normalized
                com.example.core.storage.AtomicFileWriter.writeAtomic(file, toWrite)
                val meta = FileEncodingUtils.metadataOf(file, cur.relativePath, guard.isProtected(cur.relativePath))
                val markers = if (ws.isGitRepo || c.gitManager.isRepository(File(ws.rootPath))) {
                    c.gitManager.lineDiffMarkers(File(ws.rootPath), cur.relativePath)
                } else emptyMap()
                upsertOpenTab(cur.copy(originalContent = cur.content, isDirty = false, metadata = meta, diffMarkers = markers))
                showBanner("Saved ${cur.relativePath}")
                refreshWorkspaceData(ws)
                triggerAutoTestsOnFileModification(listOf(cur.relativePath))
            }.onFailure { showBanner("Save failed: ${it.message}") }
        }
    }

    fun updateTabContent(relativePath: String, newContent: String) {
        val target = _openTabs.value.find { it.relativePath == relativePath } ?: return
        if (newContent == target.content) return
        val updated = target.copy(
            content = newContent,
            isDirty = newContent != target.originalContent,
            undoStack = (target.undoStack + target.content).takeLast(40),
            redoStack = emptyList()
        )
        if (_openFile.value?.relativePath == relativePath) {
            upsertOpenTab(updated)
        } else {
            _openTabs.value = _openTabs.value.map { if (it.relativePath == relativePath) updated else it }
        }
        scheduleRealtimeAiLint(relativePath, newContent, immediate = false)
    }

    fun undoTab(relativePath: String) {
        val target = _openTabs.value.find { it.relativePath == relativePath } ?: return
        val prev = target.undoStack.lastOrNull() ?: return
        val updated = target.copy(
            content = prev,
            isDirty = prev != target.originalContent,
            undoStack = target.undoStack.dropLast(1),
            redoStack = (target.redoStack + target.content).takeLast(40)
        )
        if (_openFile.value?.relativePath == relativePath) {
            upsertOpenTab(updated)
        } else {
            _openTabs.value = _openTabs.value.map { if (it.relativePath == relativePath) updated else it }
        }
    }

    fun redoTab(relativePath: String) {
        val target = _openTabs.value.find { it.relativePath == relativePath } ?: return
        val next = target.redoStack.lastOrNull() ?: return
        val updated = target.copy(
            content = next,
            isDirty = next != target.originalContent,
            undoStack = (target.undoStack + target.content).takeLast(40),
            redoStack = target.redoStack.dropLast(1)
        )
        if (_openFile.value?.relativePath == relativePath) {
            upsertOpenTab(updated)
        } else {
            _openTabs.value = _openTabs.value.map { if (it.relativePath == relativePath) updated else it }
        }
    }

    fun saveTab(relativePath: String) {
        val ws = activeWorkspace.value ?: return
        val target = _openTabs.value.find { it.relativePath == relativePath } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                if (guard.isProtected(target.relativePath)) {
                    showBanner("Cannot save protected file: ${target.relativePath}")
                    return@launch
                }
                val file = guard.resolve(target.relativePath, allowRoot = false)
                val normalized = target.content.replace("\r\n", "\n")
                val toWrite = if (target.metadata?.lineEnding == com.example.core.model.LineEnding.CRLF) {
                    normalized.replace("\n", "\r\n")
                } else normalized
                com.example.core.storage.AtomicFileWriter.writeAtomic(file, toWrite)
                val meta = FileEncodingUtils.metadataOf(file, target.relativePath, guard.isProtected(target.relativePath))
                val updated = target.copy(originalContent = target.content, isDirty = false, metadata = meta)
                if (_openFile.value?.relativePath == relativePath) {
                    upsertOpenTab(updated)
                } else {
                    _openTabs.value = _openTabs.value.map { if (it.relativePath == relativePath) updated else it }
                }
                showBanner("Saved ${target.relativePath}")
                refreshWorkspaceData(ws)
                triggerAutoTestsOnFileModification(listOf(target.relativePath))
            }.onFailure { showBanner("Save failed: ${it.message}") }
        }
    }

    fun createFileOrDir(relativePath: String, isDir: Boolean) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                val file = guard.resolve(relativePath, allowRoot = false)
                if (isDir) file.mkdirs() else {
                    file.parentFile?.mkdirs()
                    if (!file.exists()) file.writeText("")
                }
                refreshWorkspaceData(ws)
                if (!isDir) openFile(relativePath)
                showBanner("Created $relativePath")
            }.onFailure { showBanner("Create failed: ${it.message}") }
        }
    }

    fun createFileFromTemplate(relativePath: String, template: FileTemplate) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                if (guard.isProtected(relativePath)) {
                    showBanner("Cannot create protected file: $relativePath")
                    return@launch
                }
                val file = guard.resolve(relativePath, allowRoot = false)
                file.parentFile?.mkdirs()
                val content = template.buildContent(relativePath)
                com.example.core.storage.AtomicFileWriter.writeAtomic(file, content)
                refreshWorkspaceData(ws)
                openFile(relativePath)
                showBanner("Created $relativePath from ${template.label}")
            }.onFailure { showBanner("Template create failed: ${it.message}") }
        }
    }

    suspend fun readWorkspaceFileText(relativePath: String): String? {
        val ws = activeWorkspace.value ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                val file = guard.resolve(relativePath, allowRoot = false)
                if (file.isFile && file.length() <= 160_000L) {
                    FileEncodingUtils.decode(file.readBytes()).text
                } else null
            }.getOrNull()
        }
    }

    fun stageGeneratedFileChange(relativePath: String, content: String, rationale: String) {
        val ws = activeWorkspace.value ?: run {
            showBanner("Open or create a workspace first to stage files.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                if (guard.isProtected(relativePath)) {
                    showBanner("Cannot modify protected path: $relativePath")
                    return@launch
                }
                val file = guard.resolve(relativePath, allowRoot = false)
                val existing = if (file.exists() && file.isFile) FileEncodingUtils.decode(file.readBytes()).text else null
                val originalHash = if (existing != null) FileEncodingUtils.metadataOf(file, relativePath, false).sha256 else null
                val (diffText, hunks) = DiffEngine.generateUnifiedDiff(relativePath, existing.orEmpty(), content)
                val sid = activeSession.value?.id ?: "manual-test-gen"
                val change = ProposedChange(
                    id = UUID.randomUUID().toString(),
                    sessionId = sid,
                    workspaceId = ws.id,
                    toolCallId = "ai_unit_test_generator",
                    changeType = if (existing == null) ChangeType.CREATE_FILE else ChangeType.MODIFY_FILE,
                    relativePath = relativePath,
                    originalContent = existing,
                    proposedContent = content,
                    originalHash = originalHash,
                    unifiedDiff = diffText.ifBlank { "--- /dev/null\n+++ b/$relativePath\n@@ -0,0 +1,${content.lines().size} @@" },
                    hunks = hunks,
                    status = ProposedChangeStatus.PENDING,
                    description = rationale.ifBlank { "AI generated unit tests: $relativePath" }
                )
                with(EntityMappers) {
                    db.proposedChangeDao().upsert(change.toEntity())
                }
                showBanner("Staged $relativePath in Review")
            }.onFailure { showBanner("Stage failed: ${it.message}") }
        }
    }

    fun createAndOpenGeneratedFile(relativePath: String, content: String) {
        val ws = activeWorkspace.value ?: run {
            showBanner("Open or create a workspace first to save files.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                if (guard.isProtected(relativePath)) {
                    showBanner("Cannot create protected path: $relativePath")
                    return@launch
                }
                val file = guard.resolve(relativePath, allowRoot = false)
                val existing = if (file.exists() && file.isFile) FileEncodingUtils.decode(file.readBytes()).text else null
                val originalHash = if (existing != null) FileEncodingUtils.metadataOf(file, relativePath, false).sha256 else null
                val (diffText, hunks) = DiffEngine.generateUnifiedDiff(relativePath, existing.orEmpty(), content)
                val sid = activeSession.value?.id ?: "manual-test-gen"
                val change = ProposedChange(
                    id = UUID.randomUUID().toString(),
                    sessionId = sid,
                    workspaceId = ws.id,
                    toolCallId = "ai_unit_test_generator",
                    changeType = if (existing == null) ChangeType.CREATE_FILE else ChangeType.MODIFY_FILE,
                    relativePath = relativePath,
                    originalContent = existing,
                    proposedContent = content,
                    originalHash = originalHash,
                    unifiedDiff = diffText,
                    hunks = hunks,
                    status = ProposedChangeStatus.APPLIED,
                    description = "AI Unit Test Suite: $relativePath"
                )
                c.journalService.applyChange(guard, change, content)
                refreshWorkspaceData(ws)
                openFile(relativePath)
                showBanner("Created & opened $relativePath")
            }.onFailure { showBanner("Create test file failed: ${it.message}") }
        }
    }

    fun renameOrMovePath(fromRel: String, toRel: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                val src = guard.resolve(fromRel, allowRoot = false)
                val dst = guard.resolve(toRel, allowRoot = false)
                dst.parentFile?.mkdirs()
                if (!src.renameTo(dst)) {
                    src.copyRecursively(dst, overwrite = true)
                    src.deleteRecursively()
                }
                refreshWorkspaceData(ws)
                showBanner("Moved $fromRel -> $toRel")
            }.onFailure { showBanner("Move failed: ${it.message}") }
        }
    }

    fun duplicatePath(relativePath: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                val src = guard.resolve(relativePath, allowRoot = false)
                val parent = relativePath.substringBeforeLast('/', "")
                val name = src.name
                val base = name.substringBeforeLast('.', name)
                val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
                val copyRel = if (parent.isEmpty()) "${base}_copy$ext" else "$parent/${base}_copy$ext"
                val dst = guard.resolve(copyRel, allowRoot = false)
                src.copyRecursively(dst, overwrite = false)
                refreshWorkspaceData(ws)
                showBanner("Duplicated to $copyRel")
            }.onFailure { showBanner("Duplicate failed: ${it.message}") }
        }
    }

    fun deletePathToTrash(relativePath: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val ok = c.workspaceRepo.moveToTrash(guardFor(ws), ws, relativePath)
                if (ok) {
                    closeTab(relativePath)
                    refreshWorkspaceData(ws)
                    showBanner("Moved $relativePath to trash.")
                } else showBanner("Could not delete $relativePath")
            }.onFailure { showBanner("Delete failed: ${it.message}") }
        }
    }

    fun restoreTrashItem(trashFile: File, originalRel: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                c.workspaceRepo.restoreFromTrash(guardFor(ws), trashFile, originalRel)
                refreshWorkspaceData(ws)
                showBanner("Restored $originalRel")
            }.onFailure { showBanner("Restore failed: ${it.message}") }
        }
    }

    // --- Git Operations ---

    fun initGitInActiveWorkspace() {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.initRepository(File(ws.rootPath)).fold(
                onSuccess = { msg ->
                    val updated = c.workspaceRepo.refreshGitFlag(ws)
                    refreshWorkspaceData(updated)
                    showBanner(msg)
                },
                onFailure = { showBanner("Git init failed: ${it.message}") }
            )
        }
    }

    fun refreshGitState(ws: Workspace? = activeWorkspace.value) {
        val target = ws ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(target.rootPath)
            if (!c.gitManager.isRepository(dir)) return@launch
            val st = c.gitManager.status(dir)
            val log = c.gitManager.log(dir, 40)
            val branches = c.gitManager.listBranches(dir)
            val stashes = c.gitManager.stashList(dir)
            val tags = c.gitManager.listTags(dir)
            val remoteUrl = c.gitManager.getOriginRemoteUrl(dir)
            val (ahead, behind) = c.gitManager.aheadBehindCounts(dir)
            val isMerging = c.gitManager.isMergingState(dir)
            val (gitUser, _) = c.secretVault.getGitCredentials(target.id)
            val hasToken = c.secretVault.hasGitToken(target.id)
            val fingerprint = c.secretVault.getGitTokenFingerprint(target.id)
            val conflicts = EnterpriseGitExtras.scanWorkspaceConflicts(dir)
            val prev = _gitState.value
            _gitState.value = prev.copy(
                status = st.getOrNull(),
                log = log.getOrDefault(emptyList()),
                branches = branches.getOrDefault(emptyList()),
                stashes = stashes.getOrDefault(emptyList()),
                tags = tags.getOrDefault(emptyList()),
                remoteUrl = remoteUrl,
                gitUsername = gitUser,
                hasGitToken = hasToken,
                tokenFingerprint = fingerprint,
                aheadCount = ahead,
                behindCount = behind,
                isMergingState = isMerging,
                pendingConflictPrompt = if (conflicts.isEmpty()) false else prev.pendingConflictPrompt,
                mergeConflicts = conflicts,
                error = st.exceptionOrNull()?.message
            )
            // Refresh diff gutter markers on currently open file if any
            _openFile.value?.let { cur ->
                val updatedMarkers = c.gitManager.lineDiffMarkers(dir, cur.relativePath)
                if (updatedMarkers != cur.diffMarkers) {
                    upsertOpenTab(cur.copy(diffMarkers = updatedMarkers))
                }
            }
        }
    }

    fun gitStage(paths: List<String>) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(ws.rootPath)
            c.gitManager.add(dir, paths).fold(
                onSuccess = { msg ->
                    val freshStatus = c.gitManager.status(dir).getOrNull()
                    if (freshStatus != null) {
                        _gitState.value = _gitState.value.copy(status = freshStatus)
                    }
                    refreshGitState(ws)
                    showBanner(msg)
                    if (_gitState.value.autoAuditOnStage &&
                        freshStatus?.staged.orEmpty().isNotEmpty() &&
                        providers.value.isNotEmpty()
                    ) {
                        runStagedGitAudit(_gitState.value.selectedAuditProviderId)
                    }
                },
                onFailure = { showBanner("Stage failed: ${it.message}") }
            )
        }
    }

    fun gitUnstage(paths: List<String>) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.unstage(File(ws.rootPath), paths).fold(
                onSuccess = { refreshGitState(ws); showBanner(it) },
                onFailure = { showBanner("Unstage failed: ${it.message}") }
            )
        }
    }

    fun gitDiscard(path: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.discardChanges(File(ws.rootPath), path).fold(
                onSuccess = { refreshWorkspaceData(ws); showBanner(it) },
                onFailure = { showBanner("Discard failed: ${it.message}") }
            )
        }
    }

    fun gitLoadCommitDetail(commitId: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.commitDetail(File(ws.rootPath), commitId).fold(
                onSuccess = { detail -> _gitState.value = _gitState.value.copy(selectedCommit = detail) },
                onFailure = { showBanner("Commit lookup failed: ${it.message}") }
            )
        }
    }

    fun gitClearCommitDetail() {
        _gitState.value = _gitState.value.copy(selectedCommit = null)
    }

    fun gitCommit(message: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.commit(File(ws.rootPath), message).fold(
                onSuccess = {
                    _gitState.value = _gitState.value.copy(aiCommitDraft = "")
                    refreshGitState(ws)
                    emitHaptic(AppHapticTrigger.GIT_COMMIT_SUCCESS)
                    showBanner(it)
                },
                onFailure = { showBanner("Commit failed: ${it.message}") }
            )
        }
    }

    fun generateAiCommitMessage(providerId: String? = null) {
        val diff = _gitState.value.status?.diffText.orEmpty()
        val prov = providerId?.let { id -> providers.value.find { it.id == id } }
            ?: providers.value.firstOrNull { it.isDefault }
            ?: providers.value.firstOrNull()
        if (prov == null) {
            showBanner("Add a provider first to draft AI commit messages.")
            return
        }
        viewModelScope.launch {
            _gitState.value = _gitState.value.copy(isGeneratingCommit = true)
            c.orchestrator.generateCommitMessage(prov, diff).fold(
                onSuccess = { msg ->
                    _gitState.value = _gitState.value.copy(aiCommitDraft = msg, isGeneratingCommit = false)
                    showBanner("Drafted commit message via ${prov.displayName}.")
                },
                onFailure = { e ->
                    _gitState.value = _gitState.value.copy(isGeneratingCommit = false)
                    showBanner("AI commit draft failed: ${e.message}")
                }
            )
        }
    }

    fun gitCheckoutBranch(name: String, create: Boolean) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.checkoutBranch(File(ws.rootPath), name, create).fold(
                onSuccess = { refreshWorkspaceData(ws); showBanner(it) },
                onFailure = { showBanner("Checkout failed: ${it.message}") }
            )
        }
    }

    fun gitMergeBranch(name: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.mergeBranchDetailed(File(ws.rootPath), name).fold(
                onSuccess = { res ->
                    _gitState.value = _gitState.value.copy(
                        lastSyncSummary = res.summary,
                        pendingConflictPrompt = res.conflicts.isNotEmpty()
                    )
                    refreshWorkspaceData(ws)
                    showBanner(res.summary)
                },
                onFailure = { showBanner("Merge failed: ${it.message}") }
            )
        }
    }

    fun gitCreateBranchAtCommit(name: String, commitSha: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.checkoutBranchFromCommit(File(ws.rootPath), name, commitSha).fold(
                onSuccess = { msg ->
                    refreshWorkspaceData(ws)
                    showBanner(msg)
                },
                onFailure = { e -> showBanner("Branch creation failed: ${e.message}") }
            )
        }
    }

    fun gitCherryPickCommit(commitSha: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(ws.rootPath)
            EnterpriseGitExtras.cherryPickCommit(dir, commitSha).fold(
                onSuccess = { msg ->
                    val conflicts = EnterpriseGitExtras.scanWorkspaceConflicts(dir)
                    _gitState.value = _gitState.value.copy(
                        lastSyncSummary = msg,
                        pendingConflictPrompt = conflicts.isNotEmpty()
                    )
                    refreshWorkspaceData(ws)
                    showBanner(msg)
                },
                onFailure = { e -> showBanner("Cherry-pick failed: ${e.message}") }
            )
        }
    }

    fun setWorkspaceRemoteGitEnabled(enabled: Boolean) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val updated = c.workspaceRepo.setRemoteGitEnabled(ws, enabled)
            refreshGitState(updated)
            showBanner(if (enabled) "Enabled GitHub remote sync for '${ws.name}'." else "Disabled remote sync for '${ws.name}'.")
        }
    }

    fun saveGitRemoteConfig(httpsUrl: String, username: String, pat: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (httpsUrl.isNotBlank()) {
                    c.gitManager.setOriginRemoteUrl(File(ws.rootPath), httpsUrl).getOrThrow()
                }
                c.secretVault.setGitCredentials(ws.id, username, pat)
                refreshGitState(ws)
                showBanner("Saved HTTPS remote & encrypted Keystore credentials.")
            }.onFailure { showBanner("Remote config error: ${it.message}") }
        }
    }

    fun clearGitRemoteToken() {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.secretVault.clearGitCredentials(ws.id)
            refreshGitState(ws)
            showBanner("Cleared stored Git PAT for '${ws.name}'.")
        }
    }

    fun gitFetchRemote() {
        val ws = activeWorkspace.value ?: return
        if (!ws.remoteGitEnabled) {
            showBanner("Enable remote GitHub access for this repository first.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _gitState.value = _gitState.value.copy(isSyncingRemote = true)
            try {
                val (user, pat) = c.secretVault.getGitCredentials(ws.id)
                c.gitManager.fetchRemote(File(ws.rootPath), user, pat).fold(
                    onSuccess = { msg ->
                        _gitState.value = _gitState.value.copy(lastSyncSummary = msg)
                        refreshGitState(ws)
                        showBanner(msg)
                    },
                    onFailure = { showBanner("Fetch failed: ${it.message}") }
                )
            } finally {
                _gitState.value = _gitState.value.copy(isSyncingRemote = false)
            }
        }
    }

    fun gitPullAndAutoMerge() {
        val ws = activeWorkspace.value ?: return
        if (!ws.remoteGitEnabled) {
            showBanner("Enable remote GitHub access for this repository first.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _gitState.value = _gitState.value.copy(isSyncingRemote = true)
            try {
                val (user, pat) = c.secretVault.getGitCredentials(ws.id)
                c.gitManager.pullAndAutoMerge(File(ws.rootPath), user, pat).fold(
                    onSuccess = { res ->
                        _gitState.value = _gitState.value.copy(
                            lastSyncSummary = res.summary,
                            pendingConflictPrompt = res.conflicts.isNotEmpty()
                        )
                        refreshWorkspaceData(ws)
                        showBanner(res.summary)
                    },
                    onFailure = { showBanner("Pull & merge failed: ${it.message}") }
                )
            } finally {
                _gitState.value = _gitState.value.copy(isSyncingRemote = false)
            }
        }
    }

    fun gitPushRemote() {
        val ws = activeWorkspace.value ?: return
        if (!ws.remoteGitEnabled) {
            showBanner("Enable remote GitHub access for this repository first.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _gitState.value = _gitState.value.copy(isSyncingRemote = true)
            try {
                val (user, pat) = c.secretVault.getGitCredentials(ws.id)
                c.gitManager.pushRemote(File(ws.rootPath), user, pat).fold(
                    onSuccess = { res ->
                        _gitState.value = _gitState.value.copy(lastSyncSummary = res.summary)
                        refreshGitState(ws)
                        showBanner(res.summary)
                    },
                    onFailure = { showBanner("Push failed: ${it.message}") }
                )
            } finally {
                _gitState.value = _gitState.value.copy(isSyncingRemote = false)
            }
        }
    }

    fun gitSyncNow() {
        val ws = activeWorkspace.value ?: return
        if (!ws.remoteGitEnabled) {
            showBanner("Enable remote GitHub access for this repository first.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _gitState.value = _gitState.value.copy(isSyncingRemote = true)
            try {
                val dir = File(ws.rootPath)
                val (user, pat) = c.secretVault.getGitCredentials(ws.id)
                val pullRes = c.gitManager.pullAndAutoMerge(dir, user, pat).getOrElse {
                    showBanner("Sync pull failed: ${it.message}")
                    return@launch
                }
                if (pullRes.conflicts.isNotEmpty()) {
                    _gitState.value = _gitState.value.copy(
                        lastSyncSummary = "${pullRes.summary} • Resolve conflicts before pushing.",
                        pendingConflictPrompt = true
                    )
                    refreshWorkspaceData(ws)
                    showBanner("Sync paused: ${pullRes.conflicts.size} conflicted file(s) need resolution.")
                    return@launch
                }
                val (aheadAfterPull, _) = c.gitManager.aheadBehindCounts(dir)
                if (aheadAfterPull > 0) {
                    c.gitManager.pushRemote(dir, user, pat).fold(
                        onSuccess = { pushRes ->
                            val combined = "${pullRes.summary}\n${pushRes.summary}"
                            _gitState.value = _gitState.value.copy(lastSyncSummary = combined)
                            refreshWorkspaceData(ws)
                            showBanner("Sync complete (pulled & pushed).")
                        },
                        onFailure = { e ->
                            _gitState.value = _gitState.value.copy(lastSyncSummary = pullRes.summary)
                            refreshWorkspaceData(ws)
                            showBanner("Pulled cleanly, but push failed: ${e.message}")
                        }
                    )
                } else {
                    _gitState.value = _gitState.value.copy(lastSyncSummary = "${pullRes.summary} • Already pushed.")
                    refreshWorkspaceData(ws)
                    showBanner("Repository synchronized with GitHub.")
                }
            } finally {
                _gitState.value = _gitState.value.copy(isSyncingRemote = false)
            }
        }
    }

    fun openConflictResolutionPrompt() {
        _gitState.value = _gitState.value.copy(pendingConflictPrompt = true)
    }

    fun dismissConflictResolutionPrompt() {
        _gitState.value = _gitState.value.copy(pendingConflictPrompt = false)
    }

    fun commitMergeResolution(customMessage: String? = null) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(ws.rootPath)
            val remaining = EnterpriseGitExtras.scanWorkspaceConflicts(dir)
            if (remaining.isNotEmpty()) {
                _gitState.value = _gitState.value.copy(pendingConflictPrompt = true)
                showBanner("${remaining.size} conflict block(s) still remain before merge commit.")
                return@launch
            }
            val branch = _gitState.value.status?.branch ?: "HEAD"
            val msg = customMessage?.takeIf { it.isNotBlank() } ?: "Merge remote/branch updates into $branch"
            c.gitManager.commit(dir, msg).fold(
                onSuccess = { out ->
                    _gitState.value = _gitState.value.copy(pendingConflictPrompt = false, isMergingState = false)
                    refreshGitState(ws)
                    emitHaptic(AppHapticTrigger.GIT_COMMIT_SUCCESS)
                    showBanner(out)
                },
                onFailure = { showBanner("Merge commit failed: ${it.message}") }
            )
        }
    }

    fun resolveGitConflict(
        relativePath: String,
        blockIndex: Int,
        resolution: EnterpriseGitExtras.ConflictResolution,
        stageAfterIfClean: Boolean = true
    ) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                val file = guard.resolve(relativePath, allowRoot = false)
                val updated = EnterpriseGitExtras.resolveMergeConflictBlock(file.readText(Charsets.UTF_8), blockIndex, resolution)
                com.example.core.storage.AtomicFileWriter.writeAtomic(file, updated)
                val remainingInFile = EnterpriseGitExtras.extractMergeConflicts(updated, relativePath)
                if (stageAfterIfClean && remainingInFile.isEmpty()) {
                    c.gitManager.add(File(ws.rootPath), listOf(relativePath))
                }
                refreshWorkspaceData(ws)
                showBanner(
                    if (remainingInFile.isEmpty()) "Resolved & staged $relativePath"
                    else "Resolved block #${blockIndex + 1} in $relativePath (${remainingInFile.size} left)"
                )
            }.onFailure { showBanner("Conflict resolution failed: ${it.message}") }
        }
    }

    fun resolveGitConflictCustom(
        relativePath: String,
        blockIndex: Int,
        customText: String,
        stageAfterIfClean: Boolean = true
    ) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val guard = guardFor(ws)
                val file = guard.resolve(relativePath, allowRoot = false)
                val updated = EnterpriseGitExtras.resolveMergeConflictCustom(
                    file.readText(Charsets.UTF_8),
                    blockIndex,
                    customText
                )
                com.example.core.storage.AtomicFileWriter.writeAtomic(file, updated)
                val remainingInFile = EnterpriseGitExtras.extractMergeConflicts(updated, relativePath)
                if (stageAfterIfClean && remainingInFile.isEmpty()) {
                    c.gitManager.add(File(ws.rootPath), listOf(relativePath))
                }
                refreshWorkspaceData(ws)
                showBanner(
                    if (remainingInFile.isEmpty()) "Applied custom merge & staged $relativePath"
                    else "Applied custom merge in $relativePath (${remainingInFile.size} left)"
                )
            }.onFailure { showBanner("Custom conflict merge failed: ${it.message}") }
        }
    }

    fun setSelectedAuditProvider(providerId: String?) {
        _gitState.value = _gitState.value.copy(selectedAuditProviderId = providerId)
    }

    fun setAutoAuditOnStage(enabled: Boolean) {
        _gitState.value = _gitState.value.copy(autoAuditOnStage = enabled)
    }

    fun runStagedGitAudit(providerId: String? = _gitState.value.selectedAuditProviderId) {
        val ws = activeWorkspace.value ?: return
        val prov = providerId?.let { id -> providers.value.find { it.id == id } }
            ?: providers.value.firstOrNull { it.isDefault }
            ?: providers.value.firstOrNull()
        if (prov == null) {
            showBanner("Add an LLM provider first to audit staged changes.")
            return
        }
        viewModelScope.launch {
            _gitState.value = _gitState.value.copy(isAuditingStaged = true)
            try {
                val dir = File(ws.rootPath)
                val stagedFiles = _gitState.value.status?.staged.orEmpty().ifEmpty {
                    withContext(Dispatchers.IO) { c.gitManager.status(dir).getOrNull()?.staged.orEmpty() }
                }
                if (stagedFiles.isEmpty()) {
                    showBanner("Stage at least one file before running the Security & Code Audit.")
                    return@launch
                }
                val diffResult = withContext(Dispatchers.IO) { c.gitManager.stagedDiff(dir) }
                val diffText = diffResult.getOrElse {
                    showBanner("Failed to read staged diff: ${it.message}")
                    return@launch
                }
                val (_, apiKey) = withContext(Dispatchers.IO) {
                    c.secretVault.resolveActiveApiKey(prov.id, advanceRotation = false)
                }
                StagedGitReviewEngine.reviewStagedDiff(
                    router = c.providerRouter,
                    provider = prov,
                    apiKey = apiKey,
                    stagedFiles = stagedFiles,
                    stagedDiff = diffText
                ).fold(
                    onSuccess = { report ->
                        _gitState.value = _gitState.value.copy(stagedAuditReport = report)
                        showBanner("Staged Audit (${report.verdict}): ${report.findings.size} finding(s).")
                    },
                    onFailure = { e ->
                        showBanner("Staged AI audit failed: ${e.message}")
                    }
                )
            } finally {
                _gitState.value = _gitState.value.copy(isAuditingStaged = false)
            }
        }
    }

    fun clearStagedGitAudit() {
        _gitState.value = _gitState.value.copy(stagedAuditReport = null)
    }

    fun gitStashCreate(message: String = "Anvil stash") {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.stashCreate(File(ws.rootPath), message).fold(
                onSuccess = { refreshWorkspaceData(ws); showBanner(it) },
                onFailure = { showBanner("Stash failed: ${it.message}") }
            )
        }
    }

    fun gitStashApply(ref: String, dropAfter: Boolean) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.stashApply(File(ws.rootPath), ref, dropAfter).fold(
                onSuccess = { refreshWorkspaceData(ws); showBanner(it) },
                onFailure = { showBanner("Stash apply failed: ${it.message}") }
            )
        }
    }

    fun gitStashDrop(ref: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.stashDrop(File(ws.rootPath), ref).fold(
                onSuccess = { refreshGitState(ws); showBanner(it) },
                onFailure = { showBanner("Stash drop failed: ${it.message}") }
            )
        }
    }

    fun gitCreateTag(name: String, message: String = "") {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.createTag(File(ws.rootPath), name, message).fold(
                onSuccess = { refreshGitState(ws); showBanner(it) },
                onFailure = { showBanner("Tag failed: ${it.message}") }
            )
        }
    }

    // --- Providers ---

    fun saveProvider(profile: ProviderProfile, apiKey: String?, customCaPem: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = db.providerDao().getAll()
            val makeDefault = profile.isDefault || existing.isEmpty()
            val toSave = profile.copy(isDefault = makeDefault, updatedAtMs = System.currentTimeMillis())
            if (apiKey != null) {
                c.secretVault.setApiKey(toSave.id, apiKey)
            }
            if (!customCaPem.isNullOrBlank() && toSave.customCaAlias.isNotBlank()) {
                c.secretVault.setCustomCaPem(toSave.customCaAlias, customCaPem)
            }
            with(EntityMappers) { db.providerDao().upsert(toSave.toEntity()) }
            if (makeDefault) {
                db.providerDao().setDefault(toSave.id)
                c.preferences.update { it.copy(defaultProviderId = toSave.id) }
            }
            refreshVaultStateLocked()
            showBanner("Saved provider '${toSave.displayName}'.")
        }
    }

    fun setDefaultProvider(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.providerDao().setDefault(id)
            c.preferences.update { it.copy(defaultProviderId = id) }
        }
    }

    fun deleteProvider(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            c.secretVault.deleteProviderSecrets(id)
            db.providerDao().deleteById(id)
            refreshVaultStateLocked()
            showBanner("Deleted provider.")
        }
    }

    fun testProviderConnection(profile: ProviderProfile, keyOverride: String? = null) {
        viewModelScope.launch {
            val (slotId, key) = if (keyOverride != null) {
                null to keyOverride
            } else {
                c.secretVault.resolveActiveApiKey(profile.id, advanceRotation = false)
            }
            val result = c.providerRouter.adapterFor(profile).testConnection(profile, key)
            _providerTestResult.value = profile.id to result
            if (keyOverride == null) {
                withContext(Dispatchers.IO) {
                    c.secretVault.recordHealthPing(
                        providerId = profile.id,
                        keyId = slotId,
                        success = result.success,
                        latencyMs = result.latencyMs,
                        httpStatus = result.httpStatus,
                        errorMessage = if (result.success) null else result.message
                    )
                    refreshVaultStateLocked()
                }
            }
        }
    }

    fun fetchProviderModels(profile: ProviderProfile, keyOverride: String? = null) {
        viewModelScope.launch {
            val key = keyOverride ?: c.secretVault.resolveActiveApiKey(profile.id).second
            val res = c.providerRouter.adapterFor(profile).fetchModels(profile, key)
            if (res.error != null) {
                showBanner("Model fetch failed: ${res.error.summary}")
            } else {
                _fetchedModels.value = profile.id to res.models
                showBanner("Fetched ${res.models.size} model(s).")
            }
        }
    }

    fun runLiveProviderDiagnostics(profile: ProviderProfile, keyOverride: String? = null) {
        viewModelScope.launch {
            _isRunningDiagnostics.value = true
            try {
                val key = keyOverride ?: c.secretVault.resolveActiveApiKey(profile.id).second
                _diagnosticReport.value = ProviderDiagnostics.runLiveCompatibilitySuite(
                    router = c.providerRouter,
                    httpFactory = c.httpClientFactory,
                    profile = profile,
                    apiKey = key
                )
            } finally {
                _isRunningDiagnostics.value = false
            }
        }
    }

    // --- Encrypted API Key Vault ---

    fun refreshVaultState() {
        viewModelScope.launch(Dispatchers.IO) { refreshVaultStateLocked() }
    }

    private suspend fun refreshVaultStateLocked() {
        val providerIds = db.providerDao().getAll().map { it.id }
        val creds = c.secretVault.listCredentials(knownProviderIds = providerIds)
        val policies = c.secretVault.getRotationPolicies(providerIds)
        val audit = c.secretVault.listAuditLog(40)
        val (ksOk, ksMsg) = c.secretVault.verifyKeystoreIntegrity()
        _vaultState.value = _vaultState.value.copy(
            credentials = creds,
            policies = policies,
            auditLog = audit,
            keystoreVerified = ksOk,
            keystoreStatus = ksMsg
        )
    }

    fun addVaultCredential(
        providerId: String,
        label: String,
        apiKey: String,
        monthlyQuota: Long,
        makeActive: Boolean
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                c.secretVault.addCredential(providerId, label, apiKey, monthlyQuota, makeActive)
                refreshVaultStateLocked()
                showBanner("Stored encrypted key '$label' in Vault.")
            }.onFailure { showBanner(it.message ?: "Failed to add credential.") }
        }
    }

    fun rotateVaultKey(
        providerId: String,
        newLabel: String,
        newApiKey: String,
        retireOld: Boolean
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                c.secretVault.rotateProviderKey(providerId, newLabel, newApiKey, retireOld)
                refreshVaultStateLocked()
                showBanner(if (retireOld) "Rotated key & wiped previous secret." else "Rotated key; previous kept on Standby.")
            }.onFailure { showBanner(it.message ?: "Rotation failed.") }
        }
    }

    fun promoteVaultCredential(providerId: String, keyId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            c.secretVault.promoteCredential(providerId, keyId)
            refreshVaultStateLocked()
            showBanner("Promoted credential to Active.")
        }
    }

    fun revokeVaultCredential(providerId: String, keyId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            c.secretVault.revokeCredential(providerId, keyId)
            refreshVaultStateLocked()
            showBanner("Revoked key and wiped encrypted secret.")
        }
    }

    fun updateVaultPolicy(providerId: String, policy: KeyRotationPolicy) {
        viewModelScope.launch(Dispatchers.IO) {
            c.secretVault.setRotationPolicy(providerId, policy)
            refreshVaultStateLocked()
            showBanner("Rotation policy set to ${policy.displayName}.")
        }
    }

    fun updateVaultQuota(keyId: String, monthlyQuota: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            c.secretVault.updateCredentialQuota(keyId, monthlyQuota)
            refreshVaultStateLocked()
            showBanner("Updated token quota limit.")
        }
    }

    fun pingVaultCredential(provider: ProviderProfile, keyId: String) {
        viewModelScope.launch {
            val secret = withContext(Dispatchers.IO) { c.secretVault.getSecretBySlotId(keyId) }
            val result = c.providerRouter.adapterFor(provider).testConnection(provider, secret)
            _providerTestResult.value = provider.id to result
            withContext(Dispatchers.IO) {
                c.secretVault.recordHealthPing(
                    providerId = provider.id,
                    keyId = keyId,
                    success = result.success,
                    latencyMs = result.latencyMs,
                    httpStatus = result.httpStatus,
                    errorMessage = if (result.success) null else result.message
                )
                refreshVaultStateLocked()
            }
            showBanner(
                if (result.success) "${provider.displayName}: ${result.latencyMs}ms OK"
                else "${provider.displayName} ping failed: ${result.message}"
            )
        }
    }

    fun pingAllVaultCredentials() {
        viewModelScope.launch {
            _vaultState.value = _vaultState.value.copy(isPingingAll = true)
            try {
                val allProviders = providers.value.associateBy { it.id }
                val activeCreds = withContext(Dispatchers.IO) {
                    c.secretVault.listCredentials(knownProviderIds = allProviders.keys.toList())
                        .filter { it.status != com.example.core.storage.KeySlotStatus.REVOKED }
                }
                var okCount = 0
                for (cred in activeCreds) {
                    val prov = allProviders[cred.providerId] ?: continue
                    val secret = withContext(Dispatchers.IO) { c.secretVault.getSecretBySlotId(cred.id) }
                    val res = c.providerRouter.adapterFor(prov).testConnection(prov, secret)
                    if (res.success) okCount++
                    withContext(Dispatchers.IO) {
                        c.secretVault.recordHealthPing(
                            providerId = prov.id,
                            keyId = cred.id,
                            success = res.success,
                            latencyMs = res.latencyMs,
                            httpStatus = res.httpStatus,
                            errorMessage = if (res.success) null else res.message
                        )
                    }
                }
                withContext(Dispatchers.IO) { refreshVaultStateLocked() }
                showBanner("Vault health check: $okCount/${activeCreds.size} key(s) healthy.")
            } finally {
                _vaultState.value = _vaultState.value.copy(isPingingAll = false)
            }
        }
    }

    fun updateVaultSlotSecret(providerId: String, keyId: String, newSecret: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val ok = c.secretVault.updateCredentialSecret(providerId, keyId, newSecret)
                refreshVaultStateLocked()
                showBanner(if (ok) "Updated encrypted credential in Vault." else "Credential slot not found.")
            }.onFailure { showBanner(it.message ?: "Update credential failed.") }
        }
    }

    fun clearDraftVaultValidation() {
        _vaultState.value = _vaultState.value.copy(draftValidation = null, isValidatingDraft = false)
    }

    fun validateDraftVaultCredential(provider: ProviderProfile, rawSecret: String) {
        viewModelScope.launch {
            _vaultState.value = _vaultState.value.copy(isValidatingDraft = true, draftValidation = null)
            try {
                val result = runEndpointValidation(provider, keyId = null, rawSecret = rawSecret.trim())
                _vaultState.value = _vaultState.value.copy(draftValidation = result)
            } finally {
                _vaultState.value = _vaultState.value.copy(isValidatingDraft = false)
            }
        }
    }

    fun validateVaultSlotEndpoint(provider: ProviderProfile, keyId: String) {
        viewModelScope.launch {
            _vaultState.value = _vaultState.value.copy(
                validatingKeyIds = _vaultState.value.validatingKeyIds + keyId
            )
            try {
                val secret = withContext(Dispatchers.IO) { c.secretVault.getSecretBySlotId(keyId) }
                val res = runEndpointValidation(provider, keyId = keyId, rawSecret = secret)
                withContext(Dispatchers.IO) {
                    c.secretVault.recordHealthPing(
                        providerId = provider.id,
                        keyId = keyId,
                        success = res.overallPassed,
                        latencyMs = res.latencyMs,
                        httpStatus = res.httpStatus,
                        errorMessage = if (res.overallPassed) null else res.summary
                    )
                    refreshVaultStateLocked()
                }
                _vaultState.value = _vaultState.value.copy(
                    endpointValidations = _vaultState.value.endpointValidations + (keyId to res)
                )
                showBanner("${provider.displayName}: ${res.summary}")
            } finally {
                _vaultState.value = _vaultState.value.copy(
                    validatingKeyIds = _vaultState.value.validatingKeyIds - keyId
                )
            }
        }
    }

    fun validateAllVaultEndpoints() {
        viewModelScope.launch {
            _vaultState.value = _vaultState.value.copy(isPingingAll = true)
            try {
                val allProviders = providers.value.associateBy { it.id }
                val creds = withContext(Dispatchers.IO) {
                    c.secretVault.listCredentials(knownProviderIds = allProviders.keys.toList())
                        .filter { it.status != com.example.core.storage.KeySlotStatus.REVOKED }
                }
                val newResults = _vaultState.value.endpointValidations.toMutableMap()
                var passed = 0
                for (cred in creds) {
                    val prov = allProviders[cred.providerId] ?: continue
                    val secret = withContext(Dispatchers.IO) { c.secretVault.getSecretBySlotId(cred.id) }
                    val res = runEndpointValidation(prov, keyId = cred.id, rawSecret = secret)
                    newResults[cred.id] = res
                    if (res.overallPassed) passed++
                    withContext(Dispatchers.IO) {
                        c.secretVault.recordHealthPing(
                            providerId = prov.id,
                            keyId = cred.id,
                            success = res.overallPassed,
                            latencyMs = res.latencyMs,
                            httpStatus = res.httpStatus,
                            errorMessage = if (res.overallPassed) null else res.summary
                        )
                    }
                }
                withContext(Dispatchers.IO) { refreshVaultStateLocked() }
                _vaultState.value = _vaultState.value.copy(endpointValidations = newResults)
                showBanner("Multi-provider endpoint validation: $passed/${creds.size} passed.")
            } finally {
                _vaultState.value = _vaultState.value.copy(isPingingAll = false)
            }
        }
    }

    private suspend fun runEndpointValidation(
        provider: ProviderProfile,
        keyId: String?,
        rawSecret: String
    ): VaultEndpointValidationResult = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val adapter = c.providerRouter.adapterFor(provider)
        val endpointUrl = runCatching { provider.resolveEndpointUrl(streaming = provider.streamingEnabled) }
            .getOrDefault(provider.baseUrl)
        val urlRes = runCatching {
            c.httpClientFactory.validateUrlSecurity(endpointUrl, provider)
        }
        if (urlRes.isFailure) {
            val msg = urlRes.exceptionOrNull()?.message ?: "URL or TLS validation failed"
            return@withContext VaultEndpointValidationResult(
                providerId = provider.id,
                keyId = keyId,
                providerName = provider.displayName,
                apiStyleLabel = provider.apiStyle.displayName,
                endpointUrl = endpointUrl,
                urlTlsOk = false,
                modelsOk = false,
                modelsCount = 0,
                pingOk = false,
                httpStatus = null,
                latencyMs = System.currentTimeMillis() - t0,
                summary = VaultLogic.redactSecret(msg, rawSecret),
                redactedDetails = VaultLogic.redactSecret(msg, rawSecret)
            )
        }
        val modelsRes = adapter.fetchModels(provider, rawSecret)
        val modelsOk = modelsRes.error == null
        val pingRes = adapter.testConnection(provider, rawSecret)
        val details = buildString {
            appendLine("Endpoint: $endpointUrl")
            appendLine("Style: ${provider.apiStyle.displayName} • Auth: ${provider.authScheme.displayName}")
            appendLine("URL/TLS: OK")
            appendLine(if (modelsOk) "Models: OK (${modelsRes.models.size} returned)" else "Models: ${modelsRes.error?.summary ?: "Skipped"}")
            appendLine("Ping: HTTP ${pingRes.httpStatus ?: "—"} (${pingRes.latencyMs}ms) — ${pingRes.message}")
            if (pingRes.rawBodyRedacted.isNotBlank()) {
                appendLine(pingRes.rawBodyRedacted.take(400))
            }
        }.trim()
        VaultEndpointValidationResult(
            providerId = provider.id,
            keyId = keyId,
            providerName = provider.displayName,
            apiStyleLabel = provider.apiStyle.displayName,
            endpointUrl = endpointUrl,
            urlTlsOk = true,
            modelsOk = modelsOk,
            modelsCount = modelsRes.models.size,
            pingOk = pingRes.success,
            httpStatus = pingRes.httpStatus,
            latencyMs = pingRes.latencyMs.coerceAtLeast(System.currentTimeMillis() - t0),
            summary = if (pingRes.success) {
                "Verified HTTP ${pingRes.httpStatus ?: 200} • ${pingRes.latencyMs}ms" +
                    if (modelsOk) " • ${modelsRes.models.size} models" else ""
            } else {
                VaultLogic.redactSecret(pingRes.message, rawSecret)
            },
            redactedDetails = VaultLogic.redactSecret(details, rawSecret)
        )
    }

    fun runOfflineAdapterSelfTest() {
        viewModelScope.launch {
            _isRunningDiagnostics.value = true
            try {
                _diagnosticReport.value = ProviderDiagnostics.runOfflineAdapterSelfTests()
            } finally {
                _isRunningDiagnostics.value = false
            }
        }
    }

    fun clearDiagnosticReport() {
        _diagnosticReport.value = null
    }

    // --- Multi-Provider Arena, Council, AI Diff Review ---

    fun runArenaCompare(
        providerIds: List<String>,
        prompt: String,
        bypassBudgetCheck: Boolean = false
    ) {
        val selected = providers.value.filter { it.id in providerIds }.ifEmpty { providers.value.take(2) }
        if (selected.isEmpty() || prompt.isBlank()) {
            showBanner("Select at least one provider and enter a prompt.")
            return
        }
        val trimmedPrompt = prompt.trim()
        val s = settings.value
        if (!bypassBudgetCheck) {
            val assess = BudgetThresholdEvaluator.evaluatePreflight(
                config = s.budgetConfig,
                runKind = BudgetRunKind.ARENA,
                promptText = trimmedPrompt,
                primaryProvider = selected.first(),
                allProviders = providers.value,
                customRates = s.pricingRates,
                limits = s.defaultLimits,
                sessionsHistory = sessions.value,
                arenaProviders = selected
            )
            if (assess.shouldConfirmBeforeRun) {
                triggerBudgetGate(
                    PendingBudgetPrompt(
                        runKind = BudgetRunKind.ARENA,
                        promptText = trimmedPrompt,
                        primaryProvider = selected.first(),
                        arenaProviderIds = selected.map { it.id },
                        assessment = assess
                    )
                )
                return
            }
        }
        val ws = activeWorkspace.value
        val sysContext = buildString {
            appendLine("You are competing in a side-by-side coding arena. Be concise, accurate, and practical.")
            if (ws != null) {
                val rules = c.workspaceRepo.loadProjectInstructions(ws)
                if (rules.isNotBlank()) appendLine("\n$rules")
            }
        }
        viewModelScope.launch {
            _isRunningArena.value = true
            try {
                _arenaResults.value = c.orchestrator.runArenaCompare(selected, trimmedPrompt, sysContext)
            } finally {
                _isRunningArena.value = false
            }
        }
    }

    fun clearArenaResults() {
        _arenaResults.value = emptyList()
    }

    fun adoptArenaResponse(result: ArenaResult) {
        val session = activeSession.value ?: startNewSession("Arena: ${result.provider.displayName}") ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val msg = AgentMessage(
                id = UUID.randomUUID().toString(),
                sessionId = session.id,
                role = MessageRole.ASSISTANT,
                text = "[Adopted from ${result.provider.displayName} (${result.provider.modelName})]\n\n${result.text}",
                reasoningText = result.reasoningText
            )
            with(EntityMappers) { db.messageDao().upsert(msg.toEntity()) }
            _activeSessionId.value = session.id
            showBanner("Adopted response from ${result.provider.displayName}.")
        }
    }

    fun runCouncilTask(
        architectId: String,
        coderId: String,
        goal: String,
        bypassBudgetCheck: Boolean = false
    ) {
        val trimmed = goal.trim()
        if (trimmed.isEmpty()) return
        val ws = activeWorkspace.value ?: run {
            showBanner("Select a workspace first.")
            return
        }
        val architect = providers.value.find { it.id == architectId } ?: providers.value.firstOrNull()
        val coder = providers.value.find { it.id == coderId } ?: architect
        if (architect == null || coder == null) {
            showBanner("Add at least one provider before running Council mode.")
            return
        }
        val currentSession = activeSession.value
        val s = settings.value
        if (!bypassBudgetCheck) {
            val activeVault = activeVaultCredFor(coder.id)
            val assess = BudgetThresholdEvaluator.evaluatePreflight(
                config = s.budgetConfig,
                runKind = BudgetRunKind.COUNCIL,
                promptText = trimmed,
                primaryProvider = coder,
                allProviders = providers.value,
                customRates = s.pricingRates,
                limits = currentSession?.limits ?: s.defaultLimits,
                session = currentSession,
                existingHistory = if (currentSession != null) _activeMessages.value else emptyList(),
                sessionsHistory = sessions.value,
                activeVaultCredential = activeVault,
                secondaryProvider = architect
            )
            if (assess.shouldConfirmBeforeRun) {
                triggerBudgetGate(
                    PendingBudgetPrompt(
                        runKind = BudgetRunKind.COUNCIL,
                        promptText = trimmed,
                        primaryProvider = coder,
                        architectId = architect.id,
                        coderId = coder.id,
                        existingSessionId = currentSession?.id,
                        createNewSession = currentSession == null,
                        assessment = assess
                    )
                )
                return
            }
        }
        val resolvedSession = currentSession ?: startNewSession("Council: ${trimmed.take(36)}") ?: return
        viewModelScope.launch {
            val overview = withContext(Dispatchers.IO) {
                _fileTree.value.take(60).joinToString("\n") { (if (it.isDirectory) "dir  " else "file ") + it.relativePath }
            }
            val rules = withContext(Dispatchers.IO) { c.workspaceRepo.loadProjectInstructions(ws) }
            val userMsg = AgentMessage(
                id = UUID.randomUUID().toString(),
                sessionId = resolvedSession.id,
                role = MessageRole.USER,
                text = "[Council Mode]\nArchitect: ${architect.displayName}\nCoder: ${coder.displayName}\n\nGoal: $trimmed"
            )
            withContext(Dispatchers.IO) { with(EntityMappers) { db.messageDao().upsert(userMsg.toEntity()) } }
            showBanner("Architect (${architect.displayName}) is drafting the plan…")
            val planRes = c.orchestrator.draftArchitectPlan(architect, trimmed, overview, rules)
            planRes.fold(
                onSuccess = { (planText, _) ->
                    val archMsg = AgentMessage(
                        id = UUID.randomUUID().toString(),
                        sessionId = resolvedSession.id,
                        role = MessageRole.ASSISTANT,
                        text = "### Architect Plan (${architect.displayName})\n\n$planText"
                    )
                    withContext(Dispatchers.IO) {
                        with(EntityMappers) {
                            db.messageDao().upsert(archMsg.toEntity())
                            val handoff = AgentMessage(
                                id = UUID.randomUUID().toString(),
                                sessionId = resolvedSession.id,
                                role = MessageRole.USER,
                                text = "Execute the Architect's plan above step-by-step against the workspace files. Propose clean, minimal edits for user review."
                            )
                            db.messageDao().upsert(handoff.toEntity())
                        }
                    }
                    val updated = resolvedSession.copy(
                        providerId = coder.id,
                        title = if (resolvedSession.title == "New Coding Task") "Council: ${trimmed.take(36)}" else resolvedSession.title,
                        updatedAtMs = System.currentTimeMillis()
                    )
                    withContext(Dispatchers.IO) { with(EntityMappers) { db.sessionDao().upsert(updated.toEntity()) } }
                    launchAgentRun(updated, ws, coder)
                },
                onFailure = { e ->
                    showBanner("Architect step failed: ${e.message}")
                }
            )
        }
    }

    fun reviewPendingChangesWithProvider(reviewerId: String? = null) {
        val pending = pendingChanges.value
        if (pending.isEmpty()) {
            showBanner("No pending changes to review.")
            return
        }
        val reviewer = reviewerId?.let { id -> providers.value.find { it.id == id } }
            ?: providers.value.firstOrNull { it.isDefault }
            ?: providers.value.firstOrNull()
        if (reviewer == null) {
            showBanner("Add a provider first to run AI code review.")
            return
        }
        viewModelScope.launch {
            _isReviewingDiff.value = true
            try {
                c.orchestrator.reviewProposedDiff(reviewer, pending).fold(
                    onSuccess = { fb -> _diffReviewFeedback.value = fb },
                    onFailure = { e -> showBanner("AI review failed: ${e.message}") }
                )
            } finally {
                _isReviewingDiff.value = false
            }
        }
    }

    fun clearDiffReviewFeedback() {
        _diffReviewFeedback.value = null
    }

    // --- Checkpoints & Quick Session Actions ---

    fun saveCheckpoint(label: String = "") {
        val session = activeSession.value ?: return
        val msgs = _activeMessages.value
        val lastTs = msgs.maxOfOrNull { it.timestampMs } ?: System.currentTimeMillis()
        val cp = SessionCheckpoint(
            id = UUID.randomUUID().toString(),
            sessionId = session.id,
            label = label.ifBlank { "Checkpoint @ ${msgs.size} msgs" },
            messageCount = msgs.size,
            lastTimestampMs = lastTs
        )
        _checkpoints.value = (_checkpoints.value + cp).takeLast(20)
        showBanner("Saved checkpoint '${cp.label}'.")
    }

    fun restoreCheckpoint(checkpoint: SessionCheckpoint) {
        viewModelScope.launch(Dispatchers.IO) {
            db.messageDao().deleteAfterTimestamp(checkpoint.sessionId, checkpoint.lastTimestampMs)
            showBanner("Rewound session to '${checkpoint.label}'.")
        }
    }

    fun clearActiveSessionMessages() {
        val session = activeSession.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.messageDao().deleteForSession(session.id)
            showBanner("Cleared conversation history.")
        }
    }

    // --- Sessions & Agent Loop ---

    private fun observeSessionDetails(sessionId: String?) {
        messageObserverJob?.cancel()
        if (sessionId == null) {
            _activeMessages.value = emptyList()
            _activeSummaries.value = emptyList()
            return
        }
        messageObserverJob = viewModelScope.launch {
            launch {
                db.messageDao().observeForSession(sessionId).collect { list ->
                    _activeMessages.value = list.map { with(EntityMappers) { it.toModel() } }
                }
            }
            launch {
                db.contextSummaryDao().observeForSession(sessionId).collect { list ->
                    _activeSummaries.value = list.map { with(EntityMappers) { it.toModel() } }
                }
            }
        }
    }

    fun selectSession(sessionId: String) {
        _activeSessionId.value = sessionId
    }

    fun startNewSession(title: String = "New Coding Task"): TaskSession? {
        val ws = activeWorkspace.value ?: return null
        val s = settings.value
        val prov = providers.value.firstOrNull { it.isDefault }
            ?: providers.value.find { it.id == s.defaultProviderId }
            ?: providers.value.firstOrNull()
        val session = TaskSession(
            id = UUID.randomUUID().toString(),
            workspaceId = ws.id,
            providerId = prov?.id.orEmpty(),
            title = title,
            approvalMode = s.defaultApprovalMode,
            limits = s.defaultLimits
        )
        viewModelScope.launch(Dispatchers.IO) {
            with(EntityMappers) { db.sessionDao().upsert(session.toEntity()) }
            _activeSessionId.value = session.id
        }
        return session
    }

    fun switchSessionProvider(sessionId: String, providerId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val s = db.sessionDao().getById(sessionId) ?: return@launch
            db.sessionDao().upsert(s.copy(providerId = providerId, updatedAtMs = System.currentTimeMillis()))
        }
    }

    fun updateSessionApprovalMode(sessionId: String, mode: ApprovalMode) {
        viewModelScope.launch(Dispatchers.IO) {
            val s = db.sessionDao().getById(sessionId) ?: return@launch
            db.sessionDao().upsert(s.copy(approvalMode = mode.name, updatedAtMs = System.currentTimeMillis()))
        }
    }

    fun updateSessionLimits(sessionId: String, limits: TaskLimits) {
        viewModelScope.launch(Dispatchers.IO) {
            val s = db.sessionDao().getById(sessionId) ?: return@launch
            db.sessionDao().upsert(
                s.copy(
                    maxSteps = limits.maxSteps,
                    maxTokens = limits.maxTokens,
                    maxWallClockMinutes = limits.maxWallClockMinutes,
                    maxConsecutiveErrors = limits.maxConsecutiveErrors,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    fun sendUserPrompt(promptText: String, bypassBudgetCheck: Boolean = false) {
        val trimmed = promptText.trim()
        if (trimmed.isEmpty()) return
        checkConnectivity()
        val ws = activeWorkspace.value ?: run {
            showBanner("Open or select a workspace first.")
            return
        }
        val existingSession = activeSession.value
        val s = settings.value
        val prov = existingSession?.providerId?.let { pid -> providers.value.find { it.id == pid } }
            ?: providers.value.firstOrNull { it.isDefault }
            ?: providers.value.find { it.id == s.defaultProviderId }
            ?: providers.value.firstOrNull()
        if (prov == null) {
            showBanner("Add an LLM provider in Providers before starting a task.")
            return
        }

        val isReplyingToAskUser = existingSession?.pendingAskUser != null
        if (!bypassBudgetCheck && !isReplyingToAskUser) {
            val activeVault = activeVaultCredFor(prov.id)
            val assess = BudgetThresholdEvaluator.evaluatePreflight(
                config = s.budgetConfig,
                runKind = BudgetRunKind.AGENT,
                promptText = trimmed,
                primaryProvider = prov,
                allProviders = providers.value,
                customRates = s.pricingRates,
                limits = existingSession?.limits ?: s.defaultLimits,
                session = existingSession,
                existingHistory = if (existingSession != null) _activeMessages.value else emptyList(),
                sessionsHistory = sessions.value,
                activeVaultCredential = activeVault
            )
            if (assess.shouldConfirmBeforeRun) {
                triggerBudgetGate(
                    PendingBudgetPrompt(
                        runKind = BudgetRunKind.AGENT,
                        promptText = trimmed,
                        primaryProvider = prov,
                        existingSessionId = existingSession?.id,
                        createNewSession = existingSession == null,
                        assessment = assess
                    )
                )
                return
            }
        }

        val currentSession = existingSession ?: startNewSession(trimmed.take(48)) ?: return
        viewModelScope.launch {
            val title = if (currentSession.stepCount == 0 && currentSession.title == "New Coding Task") {
                trimmed.take(48)
            } else currentSession.title
            val userMsg = AgentMessage(
                id = UUID.randomUUID().toString(),
                sessionId = currentSession.id,
                role = MessageRole.USER,
                text = trimmed
            )
            with(EntityMappers) { db.messageDao().upsert(userMsg.toEntity()) }
            val updatedSession = currentSession.copy(
                title = title,
                providerId = prov.id,
                pendingAskUser = null,
                updatedAtMs = System.currentTimeMillis()
            )
            with(EntityMappers) { db.sessionDao().upsert(updatedSession.toEntity()) }
            launchAgentRun(updatedSession, ws, prov)
        }
    }

    fun resumeActiveSession(bypassBudgetCheck: Boolean = false) {
        val ws = activeWorkspace.value ?: return
        val session = activeSession.value ?: return
        val prov = providers.value.find { it.id == session.providerId }
            ?: providers.value.firstOrNull { it.isDefault }
            ?: providers.value.firstOrNull()
        if (prov == null) {
            showBanner("Configure a provider first.")
            return
        }
        val s = settings.value
        if (!bypassBudgetCheck) {
            val assess = BudgetThresholdEvaluator.evaluatePreflight(
                config = s.budgetConfig,
                runKind = BudgetRunKind.RESUME,
                promptText = "Continue ${session.title}",
                primaryProvider = prov,
                allProviders = providers.value,
                customRates = s.pricingRates,
                limits = session.limits,
                session = session,
                existingHistory = _activeMessages.value,
                sessionsHistory = sessions.value,
                activeVaultCredential = activeVaultCredFor(prov.id)
            )
            if (assess.shouldConfirmBeforeRun) {
                triggerBudgetGate(
                    PendingBudgetPrompt(
                        runKind = BudgetRunKind.RESUME,
                        promptText = session.title,
                        primaryProvider = prov,
                        existingSessionId = session.id,
                        assessment = assess
                    )
                )
                return
            }
        }
        launchAgentRun(session, ws, prov)
    }

    private fun activeVaultCredFor(providerId: String): VaultCredentialMeta? {
        val creds = _vaultState.value.credentials.filter { it.providerId == providerId }
        return creds.firstOrNull { it.status == com.example.core.storage.KeySlotStatus.ACTIVE }
            ?: creds.firstOrNull()
    }

    private fun triggerBudgetGate(prompt: PendingBudgetPrompt) {
        _pendingBudgetPrompt.value = prompt
        if (settings.value.budgetConfig.systemNotificationsEnabled) {
            val primaryReason = prompt.assessment.reasons.firstOrNull()?.title ?: "Expensive agent run detected"
            BudgetNotificationHelper.postPreRunWarning(
                context = app,
                title = "Budget Alert: ${prompt.runKind.label}",
                message = "$primaryReason (Est. ${SessionAnalyticsCalculator.formatUsd(prompt.assessment.projectedRunCostUsd)} / ~${SessionAnalyticsCalculator.formatCompactTokens(prompt.assessment.estimatedProjectedRunTokens)} tok).",
                isCritical = prompt.assessment.severity == BudgetAlertSeverity.CRITICAL
            )
        }
    }

    fun dismissPendingBudgetRun() {
        _pendingBudgetPrompt.value = null
    }

    fun confirmPendingBudgetRun() {
        val pending = _pendingBudgetPrompt.value ?: return
        _pendingBudgetPrompt.value = null
        executePendingBudgetPrompt(pending)
    }

    fun switchProviderAndRunPendingBudget(newProviderId: String) {
        val pending = _pendingBudgetPrompt.value ?: return
        _pendingBudgetPrompt.value = null
        val newProv = providers.value.find { it.id == newProviderId } ?: pending.primaryProvider
        val updatedPending = if (pending.runKind == BudgetRunKind.COUNCIL) {
            pending.copy(primaryProvider = newProv, coderId = newProv.id)
        } else {
            pending.copy(primaryProvider = newProv)
        }
        viewModelScope.launch {
            val sid = updatedPending.existingSessionId ?: activeSession.value?.id
            if (!updatedPending.createNewSession && sid != null) {
                withContext(Dispatchers.IO) {
                    db.sessionDao().getById(sid)?.let { entity ->
                        db.sessionDao().upsert(entity.copy(providerId = newProv.id, updatedAtMs = System.currentTimeMillis()))
                    }
                }
            }
            executePendingBudgetPrompt(updatedPending)
        }
    }

    fun capTokensAndRunPendingBudget(newMaxTokens: Int) {
        val pending = _pendingBudgetPrompt.value ?: return
        _pendingBudgetPrompt.value = null
        val bounded = newMaxTokens.coerceIn(5_000, 2_000_000)
        viewModelScope.launch {
            val sid = pending.existingSessionId ?: activeSession.value?.id
            if (!pending.createNewSession && sid != null) {
                withContext(Dispatchers.IO) {
                    db.sessionDao().getById(sid)?.let { entity ->
                        db.sessionDao().upsert(entity.copy(maxTokens = bounded, updatedAtMs = System.currentTimeMillis()))
                    }
                }
            }
            c.preferences.update { it.copy(defaultLimits = it.defaultLimits.copy(maxTokens = bounded)) }
            executePendingBudgetPrompt(pending)
        }
    }

    private fun executePendingBudgetPrompt(pending: PendingBudgetPrompt) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            if (pending.runKind == BudgetRunKind.ARENA) {
                runArenaCompare(pending.arenaProviderIds, pending.promptText, bypassBudgetCheck = true)
                return@launch
            }
            val session = if (pending.createNewSession) {
                val created = createPersistedSessionLocked(
                    ws = ws,
                    title = pending.promptText.take(48).ifBlank { "New Coding Task" },
                    providerId = pending.primaryProvider.id
                )
                _activeSessionId.value = created.id
                created
            } else {
                val sid = pending.existingSessionId ?: activeSession.value?.id
                val loaded = sid?.let { withContext(Dispatchers.IO) { db.sessionDao().getById(it)?.let { e -> with(EntityMappers) { e.toModel() } } } }
                    ?: createPersistedSessionLocked(ws, pending.promptText.take(48).ifBlank { "New Coding Task" }, pending.primaryProvider.id)
                _activeSessionId.value = loaded.id
                loaded
            }
            when (pending.runKind) {
                BudgetRunKind.COUNCIL -> runCouncilTask(pending.architectId, pending.coderId, pending.promptText, bypassBudgetCheck = true)
                BudgetRunKind.RESUME -> launchAgentRun(session, ws, pending.primaryProvider)
                BudgetRunKind.AGENT -> dispatchPromptToSession(session, ws, pending.primaryProvider, pending.promptText)
                BudgetRunKind.ARENA -> Unit
            }
        }
    }

    private suspend fun createPersistedSessionLocked(ws: Workspace, title: String, providerId: String): TaskSession {
        val s = settings.value
        val session = TaskSession(
            id = UUID.randomUUID().toString(),
            workspaceId = ws.id,
            providerId = providerId,
            title = title,
            approvalMode = s.defaultApprovalMode,
            limits = s.defaultLimits
        )
        withContext(Dispatchers.IO) {
            with(EntityMappers) { db.sessionDao().upsert(session.toEntity()) }
        }
        return session
    }

    private suspend fun dispatchPromptToSession(
        currentSession: TaskSession,
        ws: Workspace,
        prov: ProviderProfile,
        trimmed: String
    ) {
        val title = if (currentSession.stepCount == 0 && currentSession.title == "New Coding Task") {
            trimmed.take(48)
        } else currentSession.title
        val userMsg = AgentMessage(
            id = UUID.randomUUID().toString(),
            sessionId = currentSession.id,
            role = MessageRole.USER,
            text = trimmed
        )
        withContext(Dispatchers.IO) {
            with(EntityMappers) {
                db.messageDao().upsert(userMsg.toEntity())
                val updatedSession = currentSession.copy(
                    title = title,
                    providerId = prov.id,
                    pendingAskUser = null,
                    updatedAtMs = System.currentTimeMillis()
                )
                db.sessionDao().upsert(updatedSession.toEntity())
            }
        }
        val launched = currentSession.copy(
            title = title,
            providerId = prov.id,
            pendingAskUser = null,
            updatedAtMs = System.currentTimeMillis()
        )
        launchAgentRun(launched, ws, prov)
    }

    fun sendTestBudgetNotification() {
        val posted = BudgetNotificationHelper.postTestNotification(app)
        showBanner(
            if (posted) "Sent Android budget alert test notification."
            else "Enable system notification permission in Android Settings to receive tray alerts."
        )
    }

    fun stopActiveTask() {
        activeAgentJob?.cancel()
        activeAgentJob = null
        _streamingText.value = ""
        _streamingReasoning.value = ""
        AgentForegroundService.notifyStopped(app)
    }

    private fun activeLintProvider(): ProviderProfile? {
        val activeSessProvId = activeSession.value?.providerId
        return providers.value.find { it.id == activeSessProvId }
            ?: providers.value.firstOrNull { it.isDefault }
            ?: providers.value.find { it.id == settings.value.defaultProviderId }
            ?: providers.value.firstOrNull()
    }

    fun toggleAutoAiLint() {
        val next = !_autoAiLintEnabled.value
        _autoAiLintEnabled.value = next
        if (next) {
            _openFile.value?.let { cur ->
                if (cur.hexPreview == null) {
                    scheduleRealtimeAiLint(cur.relativePath, cur.content, immediate = true)
                }
            }
        }
    }

    fun updateAiLintReport(filePath: String, report: AiLintReport) {
        val provName = activeLintProvider()?.displayName
        _aiLintByFile.value = _aiLintByFile.value + (
            filePath to AiLintFileState(
                isAnalyzing = false,
                report = report,
                error = null,
                providerName = provName
            )
        )
    }

    fun runAiLintNow(targetPath: String? = null) {
        val tab = if (targetPath != null) {
            _openTabs.value.find { it.relativePath == targetPath } ?: _openFile.value
        } else {
            _openFile.value
        } ?: return
        if (tab.hexPreview != null || tab.content.isBlank()) return
        scheduleRealtimeAiLint(tab.relativePath, tab.content, immediate = true, force = true)
    }

    fun applyAiLintQuickFix(filePath: String, issue: LintIssue) {
        val tab = _openTabs.value.find { it.relativePath == filePath } ?: _openFile.value ?: return
        val updated = AiCodeLintEngine.applyQuickFix(tab.content, issue)
        if (updated == tab.content) {
            showBanner("Could not match snippet automatically on line ${issue.line}; open AI Lint for full view.")
            return
        }
        updateTabContent(filePath, updated)
        val existingState = _aiLintByFile.value[filePath]
        existingState?.report?.let { rep ->
            val remaining = rep.issues.filterNot { it == issue }
            _aiLintByFile.value = _aiLintByFile.value + (
                filePath to existingState.copy(report = rep.copy(issues = remaining))
            )
        }
        emitHaptic(AppHapticTrigger.CODE_COMPLETION)
        showBanner("Applied quick-fix (${issue.fixTitle}) on line ${issue.line}.")
    }

    fun requestAiQuickFixForDiagnostic(filePath: String, line: Int, message: String) {
        val tab = _openTabs.value.find { it.relativePath == filePath } ?: _openFile.value ?: return
        val prov = activeLintProvider() ?: run {
            showBanner("Configure an LLM provider in Providers to generate AI quick-fixes.")
            return
        }
        val prev = _aiLintByFile.value[filePath] ?: AiLintFileState(providerName = prov.displayName)
        _aiLintByFile.value = _aiLintByFile.value + (filePath to prev.copy(isAnalyzing = true, error = null))
        viewModelScope.launch {
            val key = withContext(Dispatchers.IO) { c.secretVault.resolveActiveApiKey(prov.id, false).second }
            AiCodeLintEngine.suggestQuickFixForDiagnostic(
                router = c.providerRouter,
                provider = prov,
                apiKey = key,
                code = tab.content,
                filePath = filePath,
                line = line,
                diagnosticMessage = message
            ).fold(
                onSuccess = { issue ->
                    val curReport = _aiLintByFile.value[filePath]?.report ?: AiLintReport("Quick-fix ready", emptyList(), com.example.core.model.TokenUsage())
                    val merged = listOf(issue) + curReport.issues.filterNot { it.line == issue.line && it.message == issue.message }
                    _aiLintByFile.value = _aiLintByFile.value + (
                        filePath to AiLintFileState(
                            isAnalyzing = false,
                            report = curReport.copy(issues = merged),
                            error = null,
                            providerName = prov.displayName
                        )
                    )
                },
                onFailure = { err ->
                    _aiLintByFile.value = _aiLintByFile.value + (
                        filePath to prev.copy(isAnalyzing = false, error = err.message ?: "Quick-fix generation failed")
                    )
                    showBanner("AI quick-fix failed: ${err.message}")
                }
            )
        }
    }

    private fun scheduleRealtimeAiLint(
        relativePath: String,
        content: String,
        immediate: Boolean,
        force: Boolean = false
    ) {
        if (!force && !_autoAiLintEnabled.value) return
        val low = relativePath.lowercase()
        if (low.endsWith(".md") || low.endsWith(".markdown") || low.endsWith(".txt") || low.endsWith(".svg")) return
        if (content.isBlank() || content.length > 28_000) return
        val prov = activeLintProvider() ?: return
        if (!isOnline.value && !prov.allowCleartextLocal) return

        activeAiLintJob?.cancel()
        activeAiLintJob = viewModelScope.launch {
            if (!immediate) {
                delay(1400L)
            }
            val prev = _aiLintByFile.value[relativePath]
            _aiLintByFile.value = _aiLintByFile.value + (
                relativePath to AiLintFileState(
                    isAnalyzing = true,
                    report = prev?.report,
                    error = null,
                    providerName = prov.displayName
                )
            )
            val apiKey = withContext(Dispatchers.IO) { c.secretVault.resolveActiveApiKey(prov.id, false).second }
            AiCodeLintEngine.analyzeCode(
                router = c.providerRouter,
                provider = prov,
                apiKey = apiKey,
                code = content,
                filePath = relativePath
            ).fold(
                onSuccess = { report ->
                    _aiLintByFile.value = _aiLintByFile.value + (
                        relativePath to AiLintFileState(
                            isAnalyzing = false,
                            report = report,
                            error = null,
                            providerName = prov.displayName
                        )
                    )
                },
                onFailure = { err ->
                    _aiLintByFile.value = _aiLintByFile.value + (
                        relativePath to AiLintFileState(
                            isAnalyzing = false,
                            report = prev?.report,
                            error = err.message ?: "Static analysis error",
                            providerName = prov.displayName
                        )
                    )
                }
            )
        }
    }

    fun respondToCommandPrompt(approved: Boolean) {
        val prompt = _pendingCommand.value ?: return
        _pendingCommand.value = null
        prompt.deferred.complete(approved)
    }

    fun whitelistAndApproveCommand() {
        val prompt = _pendingCommand.value ?: return
        val key = prompt.executableKey
        if (key.isNotBlank()) {
            updateSettings { s -> s.copy(allowedCommands = s.allowedCommands + key) }
        }
        _pendingCommand.value = null
        prompt.deferred.complete(true)
    }

    fun stopTerminalCommand() {
        activeTerminalProcess.getAndSet(null)?.destroyForcibly()
        activeTerminalJob?.cancel()
        activeTerminalJob = null
        _isRunningTerminalCmd.value = false
        _terminalActiveCommand.value = null
    }

    fun clearTerminalHistory() {
        _terminalHistory.value = emptyList()
        _terminalStreamingOutput.value = ""
    }

    fun runTerminalCommand(rawCommand: String) {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return
        val ws = activeWorkspace.value
        val wsRoot = ws?.let { File(it.rootPath) } ?: app.filesDir
        val currentRel = _terminalCwdRel.value
        val cwdFile = if (currentRel.isBlank()) wsRoot else File(wsRoot, currentRel).takeIf { it.exists() && it.isDirectory } ?: wsRoot
        val cwdDisplay = if (currentRel.isBlank()) wsRoot.name else "${wsRoot.name}/$currentRel"
        val args = parseCommandLine(trimmed)
        if (args.isEmpty()) return
        val rawExecutable = args.first()
        val executableKey = CommandRunner.normalizeExecutableKey(rawExecutable)
        val start = System.currentTimeMillis()

        // Built-in interactive shell utilities (safe workspace-scoped navigation & help)
        when (rawExecutable) {
            "clear" -> {
                emitHaptic(AppHapticTrigger.TERMINAL_COMMAND)
                clearTerminalHistory()
                return
            }
            "pwd" -> {
                emitHaptic(AppHapticTrigger.TERMINAL_COMMAND)
                _terminalHistory.value = (_terminalHistory.value + TerminalCommandEntry(
                    id = UUID.randomUUID().toString(),
                    commandLine = trimmed,
                    cwd = cwdDisplay,
                    exitCode = 0,
                    timedOut = false,
                    durationMs = 0L,
                    output = cwdFile.absolutePath
                )).takeLast(50)
                return
            }
            "cd" -> {
                emitHaptic(AppHapticTrigger.TERMINAL_COMMAND)
                val targetArg = args.getOrNull(1).orEmpty().ifBlank { "." }
                val targetDir = runCatching {
                    val guard = PathGuard(wsRoot)
                    val resolved = if (targetArg == "~" || targetArg == "/") wsRoot
                    else {
                        val candidate = File(cwdFile, targetArg).canonicalFile
                        guard.resolve(candidate.relativeToOrNull(wsRoot.canonicalFile)?.path ?: "", allowRoot = true)
                    }
                    if (!resolved.exists() || !resolved.isDirectory) error("Directory not found: $targetArg")
                    resolved
                }
                val entry = targetDir.fold(
                    onSuccess = { dir ->
                        val nextRel = dir.canonicalFile.relativeToOrNull(wsRoot.canonicalFile)?.path.orEmpty()
                        _terminalCwdRel.value = nextRel
                        TerminalCommandEntry(
                            id = UUID.randomUUID().toString(),
                            commandLine = trimmed,
                            cwd = if (nextRel.isBlank()) wsRoot.name else "${wsRoot.name}/$nextRel",
                            exitCode = 0,
                            timedOut = false,
                            durationMs = 0L,
                            output = "\u001B[32mChanged directory to ${dir.absolutePath}\u001B[0m"
                        )
                    },
                    onFailure = { err ->
                        TerminalCommandEntry(
                            id = UUID.randomUUID().toString(),
                            commandLine = trimmed,
                            cwd = cwdDisplay,
                            exitCode = 1,
                            timedOut = false,
                            durationMs = 0L,
                            output = "\u001B[31mcd: ${err.message}\u001B[0m"
                        )
                    }
                )
                _terminalHistory.value = (_terminalHistory.value + entry).takeLast(50)
                return
            }
            "which" -> {
                emitHaptic(AppHapticTrigger.TERMINAL_COMMAND)
                val target = args.getOrNull(1).orEmpty()
                val path = CommandRunner.resolveBinary(target, cwdFile)?.absolutePath
                _terminalHistory.value = (_terminalHistory.value + TerminalCommandEntry(
                    id = UUID.randomUUID().toString(),
                    commandLine = trimmed,
                    cwd = cwdDisplay,
                    exitCode = if (path != null) 0 else 1,
                    timedOut = false,
                    durationMs = 0L,
                    output = path ?: "$target: not found in Android sandbox PATH"
                )).takeLast(50)
                return
            }
            "help" -> {
                emitHaptic(AppHapticTrigger.TERMINAL_COMMAND)
                val available = CommandRunner.candidateCommands.filter { CommandRunner.isExecutableAvailable(it, cwdFile) }
                val helpMsg = buildString {
                    appendLine("\u001B[36mNexus Code Interactive Sandbox Terminal\u001B[0m")
                    appendLine("Built-ins: cd <dir>, pwd, clear, which <cmd>, help")
                    appendLine("Detected device/workspace binaries: ${available.joinToString(", ").ifEmpty { "none" }}")
                    appendLine("Whitelisted in Settings: ${settings.value.allowedCommands.sorted().joinToString(", ").ifEmpty { "(none yet)" }}")
                    appendLine("Gradle tip: run `./gradlew assembleDebug` or `./gradlew test` inside a Gradle project folder.")
                }.trimEnd()
                _terminalHistory.value = (_terminalHistory.value + TerminalCommandEntry(
                    id = UUID.randomUUID().toString(),
                    commandLine = trimmed,
                    cwd = cwdDisplay,
                    exitCode = 0,
                    timedOut = false,
                    durationMs = 0L,
                    output = helpMsg
                )).takeLast(50)
                return
            }
        }

        val allowed = settings.value.allowedCommands
        val needsWhitelist = executableKey !in allowed && rawExecutable !in allowed
        val availableOnDevice = CommandRunner.isExecutableAvailable(rawExecutable, cwdFile)

        if (needsWhitelist && !availableOnDevice) {
            val entry = TerminalCommandEntry(
                id = UUID.randomUUID().toString(),
                commandLine = trimmed,
                cwd = cwdDisplay,
                exitCode = 127,
                timedOut = false,
                durationMs = 0L,
                output = "\u001B[31mUnavailable in Android sandbox:\u001B[0m '$rawExecutable' is neither whitelisted nor present on this device/workspace."
            )
            _terminalHistory.value = (_terminalHistory.value + entry).takeLast(50)
            return
        }

        activeTerminalJob?.cancel()
        activeTerminalJob = viewModelScope.launch {
            val deferred = CompletableDeferred<Boolean>()
            _pendingCommand.value = PendingCommandPrompt(
                commandLine = trimmed,
                deferred = deferred,
                canWhitelist = needsWhitelist && availableOnDevice,
                executableKey = executableKey
            )
            val approved = deferred.await()
            if (!approved) {
                val denied = TerminalCommandEntry(
                    id = UUID.randomUUID().toString(),
                    commandLine = trimmed,
                    cwd = cwdDisplay,
                    exitCode = -2,
                    timedOut = false,
                    durationMs = 0L,
                    output = "Cancelled by user."
                )
                _terminalHistory.value = (_terminalHistory.value + denied).takeLast(50)
                return@launch
            }

            // Use live settings (in case whitelistAndApproveCommand added executableKey)
            val effectiveAllowed = settings.value.allowedCommands + executableKey
            val timeoutSec = if (executableKey == "gradlew" || executableKey == "gradle") 180 else 45
            emitHaptic(AppHapticTrigger.TERMINAL_COMMAND)
            _isRunningTerminalCmd.value = true
            _terminalActiveCommand.value = trimmed
            _terminalStreamingOutput.value = ""
            try {
                val liveBuf = StringBuilder()
                val res = CommandRunner.runStreaming(
                    args = args,
                    cwd = cwdFile,
                    allowedCommands = effectiveAllowed,
                    timeoutSeconds = timeoutSec,
                    maxOutputChars = 32_000,
                    gradleUserHome = File(app.filesDir, ".gradle"),
                    processHolder = activeTerminalProcess,
                    onOutputChunk = { chunk ->
                        synchronized(liveBuf) {
                            if (liveBuf.length < 32_000) {
                                liveBuf.append(chunk)
                                _terminalStreamingOutput.value = liveBuf.toString()
                            }
                        }
                    }
                )
                val elapsed = System.currentTimeMillis() - start
                val entry = res.fold(
                    onSuccess = { r ->
                        TerminalCommandEntry(
                            id = UUID.randomUUID().toString(),
                            commandLine = trimmed,
                            cwd = cwdDisplay,
                            exitCode = r.exitCode,
                            timedOut = r.timedOut,
                            durationMs = elapsed,
                            output = r.output.ifBlank { "(no output)" }
                        )
                    },
                    onFailure = { err ->
                        TerminalCommandEntry(
                            id = UUID.randomUUID().toString(),
                            commandLine = trimmed,
                            cwd = cwdDisplay,
                            exitCode = -1,
                            timedOut = false,
                            durationMs = elapsed,
                            output = "\u001B[31m${err.message ?: "Command failed."}\u001B[0m"
                        )
                    }
                )
                _terminalHistory.value = (_terminalHistory.value + entry).takeLast(50)
                if (ws != null) refreshWorkspaceData(ws)
            } finally {
                _isRunningTerminalCmd.value = false
                _terminalActiveCommand.value = null
                _terminalStreamingOutput.value = ""
            }
        }
    }

    private fun parseCommandLine(input: String): List<String> {
        val tokens = mutableListOf<String>()
        val cur = StringBuilder()
        var inSingle = false
        var inDouble = false
        for (ch in input) {
            when {
                ch == '\'' && !inDouble -> inSingle = !inSingle
                ch == '"' && !inSingle -> inDouble = !inDouble
                ch.isWhitespace() && !inSingle && !inDouble -> {
                    if (cur.isNotEmpty()) {
                        tokens.add(cur.toString())
                        cur.clear()
                    }
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) tokens.add(cur.toString())
        return tokens
    }

    private fun launchAgentRun(session: TaskSession, ws: Workspace, profile: ProviderProfile) {
        activeAgentJob?.cancel()
        AgentForegroundService.notifyRunning(app, session.title, "Step ${session.stepCount + 1} • ${profile.modelName}")
        val (selectedVaultKeyId, apiKey) = c.secretVault.resolveActiveApiKey(profile.id, advanceRotation = true)
        var lastRecordedTokens = session.usage.totalTokens
        val autoAppliedPaths = linkedSetOf<String>()

        val persistence = object : AgentPersistence {
            override suspend fun saveSession(session: TaskSession) {
                with(EntityMappers) { db.sessionDao().upsert(session.toEntity()) }
                val delta = (session.usage.totalTokens - lastRecordedTokens).toLong()
                if (delta > 0L) {
                    lastRecordedTokens = session.usage.totalTokens
                    c.secretVault.recordTokenUsage(profile.id, selectedVaultKeyId, delta)
                    refreshVaultStateLocked()
                }
            }

            override suspend fun appendMessage(message: AgentMessage) {
                with(EntityMappers) { db.messageDao().upsert(message.toEntity()) }
            }

            override suspend fun saveProposedChange(change: ProposedChange) {
                with(EntityMappers) { db.proposedChangeDao().upsert(change.toEntity()) }
            }

            override suspend fun saveArtifact(artifact: ArtifactRecord) {
                db.artifactDao().upsert(
                    com.example.core.storage.ArtifactEntity(
                        artifact.id, artifact.sessionId, artifact.name, artifact.content, artifact.sizeBytes, artifact.createdAtMs
                    )
                )
            }

            override suspend fun saveContextSummary(record: ContextSummaryRecord) {
                db.contextSummaryDao().upsert(
                    com.example.core.storage.ContextSummaryEntity(
                        record.id, record.sessionId, record.summarizedMessageCount, record.summaryText, record.createdAtMs
                    )
                )
            }

            override suspend fun applyAutoApprovedChange(change: ProposedChange): String {
                val entry = c.journalService.applyChange(guardFor(ws), change)
                if (change.changeType != ChangeType.GIT_COMMIT) {
                    autoAppliedPaths += change.relativePath
                }
                refreshWorkspaceData(ws)
                return "Auto-applied ${change.description} (journal id=${entry.id.take(8)})."
            }
        }

        val toolCtx = ToolContext(
            sessionId = session.id,
            workspace = ws,
            guard = guardFor(ws),
            settings = settings.value,
            readFileHashes = readFileHashes,
            recordNote = { k, v ->
                db.noteDao().upsert(com.example.core.storage.WorkspaceNoteEntity(ws.id, k, v, System.currentTimeMillis()))
                _workspaceNotes.value = db.noteDao().getForWorkspace(ws.id).map { with(EntityMappers) { it.toModel() } }
            },
            readNotes = {
                db.noteDao().getForWorkspace(ws.id).associate { it.key to it.value }
            },
            readArtifact = { id -> db.artifactDao().getById(id)?.content },
            getOriginalForSession = { rel ->
                db.journalDao().getForSession(session.id)
                    .lastOrNull { it.relativePath == rel && !it.isUndo }?.beforeContent
            }
        )

        val bridge = object : AgentToolBridge {
            override fun availableTools(): List<ToolDefinition> = c.toolRegistry.definitions(settings.value, ws)
            override suspend fun executeTool(name: String, argumentsJson: String, toolCallId: String): ToolExecutionOutcome =
                c.toolRegistry.execute(name, argumentsJson, toolCallId, toolCtx)

            override suspend fun executeApprovedCommand(args: List<String>, cwdPath: String, timeoutSeconds: Int): Pair<String, Boolean> {
                val res = CommandRunner.run(args, File(cwdPath), settings.value.allowedCommands, timeoutSeconds)
                return res.fold(
                    onSuccess = { r ->
                        val tag = if (r.timedOut) "[TIMED OUT] " else ""
                        "${tag}Exit code: ${r.exitCode}\n${r.output}" to (r.exitCode != 0 || r.timedOut)
                    },
                    onFailure = { "Command failed: ${it.message}" to true }
                )
            }
        }

        val gate = object : AgentInteractionGate {
            override suspend fun awaitCommandConfirmation(commandLine: String): Boolean {
                val deferred = CompletableDeferred<Boolean>()
                _pendingCommand.value = PendingCommandPrompt(commandLine, deferred)
                return deferred.await()
            }
        }

        val loop = AgentLoop(
            adapter = c.providerRouter.adapterFor(profile),
            persistence = persistence,
            toolBridge = bridge,
            gate = gate
        )

        activeAgentJob = viewModelScope.launch {
            try {
                val history = db.messageDao().getForSession(session.id).map { with(EntityMappers) { it.toModel() } }
                val rules = withContext(Dispatchers.IO) { c.workspaceRepo.loadProjectInstructions(ws) }
                val otherSessionsMtdUsd = BudgetThresholdEvaluator.computeMonthToDateSpendUsd(
                    sessions = sessions.value.filter { it.id != session.id },
                    providers = providers.value,
                    customRates = settings.value.pricingRates
                )
                val triggeredSet = alertedMilestonesBySession.getOrPut(session.id) { mutableSetOf() }
                withEndpointTelemetry(EndpointOperationKind.AGENT_STEP, session.title.take(28)) {
                    loop.run(
                        initialSession = session,
                        initialHistory = history,
                        profile = profile,
                        apiKey = apiKey,
                        projectInstructions = rules,
                        callbacks = AgentCallbacks(
                            onStreamingText = { _streamingText.value = it },
                            onStreamingReasoning = { _streamingReasoning.value = it },
                            onSessionUpdated = { s ->
                                AgentForegroundService.notifyRunning(app, s.title, "Step ${s.stepCount}/${s.limits.maxSteps} • ${s.usage.totalTokens} tok")
                                val sCfg = settings.value
                                val runtimeAlerts = BudgetThresholdEvaluator.evaluateRuntimeStep(
                                    config = sCfg.budgetConfig,
                                    session = s,
                                    provider = profile,
                                    customRates = sCfg.pricingRates,
                                    otherSessionsMonthSpendUsd = otherSessionsMtdUsd,
                                    alreadyTriggeredKeys = triggeredSet
                                )
                                runtimeAlerts.forEach { alert ->
                                    triggeredSet.add(alert.milestoneKey)
                                    showBanner("${alert.title}: ${alert.message}")
                                    if (sCfg.budgetConfig.systemNotificationsEnabled) {
                                        BudgetNotificationHelper.postRuntimeThresholdAlert(
                                            context = app,
                                            sessionId = s.id,
                                            title = alert.title,
                                            message = alert.message,
                                            isCritical = alert.severity == BudgetAlertSeverity.CRITICAL
                                        )
                                    }
                                }
                            }
                        )
                    )
                }
            } finally {
                _streamingText.value = ""
                _streamingReasoning.value = ""
                AgentForegroundService.notifyStopped(app)
                activeAgentJob = null
                if (autoAppliedPaths.isNotEmpty()) {
                    val touched = autoAppliedPaths.toList()
                    reloadOpenTabsForPaths(ws, touched.toSet())
                    triggerAutoTestsOnFileModification(touched)
                }
            }
        }
    }

    // --- Review & Approval ---

    fun setHunkDecision(changeId: String, hunkIndex: Int, decision: HunkDecision) {
        viewModelScope.launch(Dispatchers.IO) {
            val entity = db.proposedChangeDao().getById(changeId) ?: return@launch
            val model = with(EntityMappers) { entity.toModel() }
            val updatedHunks = model.hunks.map { if (it.index == hunkIndex) it.copy(decision = decision) else it }
            with(EntityMappers) { db.proposedChangeDao().upsert(model.copy(hunks = updatedHunks).toEntity()) }
        }
    }

    fun approveChange(change: ProposedChange) {
        val ws = workspaces.value.find { it.id == change.workspaceId } ?: activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (change.changeType == ChangeType.GIT_COMMIT) {
                    val res = c.gitManager.commit(File(ws.rootPath), change.commitMessage.orEmpty())
                    res.getOrThrow()
                    emitHaptic(AppHapticTrigger.GIT_COMMIT_SUCCESS)
                }
                val contentToApply = if (change.changeType == ChangeType.MODIFY_FILE && change.hunks.isNotEmpty() && change.originalContent != null) {
                    val anyDecided = change.hunks.any { it.decision != HunkDecision.PENDING }
                    if (anyDecided) {
                        DiffEngine.applyHunkDecisions(change.originalContent, change.hunks, includePending = false)
                    } else change.proposedContent
                } else change.proposedContent

                c.journalService.applyChange(guardFor(ws), change, contentToApply)
                with(EntityMappers) {
                    db.proposedChangeDao().upsert(change.copy(status = ProposedChangeStatus.APPLIED).toEntity())
                }
                reloadOpenTabsForPaths(ws, setOf(change.relativePath))
                refreshWorkspaceData(ws)
                showBanner("Applied: ${change.description}")
                if (change.changeType != ChangeType.GIT_COMMIT) {
                    triggerAutoTestsOnFileModification(listOf(change.relativePath))
                }
            }.onFailure { showBanner("Apply failed: ${it.message}") }
        }
    }

    fun rejectChange(change: ProposedChange) {
        viewModelScope.launch(Dispatchers.IO) {
            with(EntityMappers) {
                db.proposedChangeDao().upsert(change.copy(status = ProposedChangeStatus.REJECTED).toEntity())
            }
            showBanner("Rejected: ${change.description}")
        }
    }

    fun approveAllPending() {
        val list = pendingChanges.value.filter { it.changeType != ChangeType.DELETE_FILE }
        list.forEach { approveChange(it) }
    }

    fun rejectAllPending() {
        pendingChanges.value.forEach { rejectChange(it) }
    }

    // --- Change Journal Undo ---

    fun undoJournalEntry(entry: JournalEntry) {
        val ws = workspaces.value.find { it.id == entry.workspaceId } ?: activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                c.journalService.undoEntry(guardFor(ws), entry)
                refreshWorkspaceData(ws)
                showBanner("Undid ${entry.relativePath}")
            }.onFailure { showBanner("Undo failed: ${it.message}") }
        }
    }

    fun undoLastChange() {
        val last = allJournalEntries.value.firstOrNull { !it.isUndo && it.undoneByEntryId == null && it.changeType != ChangeType.GIT_COMMIT }
            ?: run {
                showBanner("Nothing to undo.")
                return
            }
        undoJournalEntry(last)
    }

    fun undoEntireSession(sessionId: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val undone = c.journalService.undoSession(guardFor(ws), sessionId)
                refreshWorkspaceData(ws)
                showBanner("Undid ${undone.size} change(s) from task.")
            }.onFailure { showBanner("Undo task failed: ${it.message}") }
        }
    }

    // --- Settings & Export ---

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            c.preferences.update(transform)
            activeWorkspace.value?.let { refreshWorkspaceData(it) }
        }
    }

    fun clearArtifactCache() {
        viewModelScope.launch(Dispatchers.IO) {
            db.artifactDao().clearAll()
            showBanner("Cleared artifact cache.")
        }
    }

    fun exportActiveSession(asJson: Boolean) {
        val session = activeSession.value ?: run {
            showBanner("No active session to export.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val msgs = db.messageDao().getForSession(session.id).map { with(EntityMappers) { it.toModel() } }
            val j = db.journalDao().getForSession(session.id).map { with(EntityMappers) { it.toModel() } }
            val s = settings.value
            val out = if (asJson) {
                SessionExporter.exportJson(session, msgs, j, s.maxExportFileBytes, s.includeLargeFilesInExport)
            } else {
                SessionExporter.exportMarkdown(session, msgs, j, s.maxExportFileBytes, s.includeLargeFilesInExport)
            }
            _exportedPreview.value = (if (asJson) "${session.title}.json" else "${session.title}.md") to out
        }
    }

    fun clearExportPreview() {
        _exportedPreview.value = null
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.messageDao().deleteForSession(sessionId)
            db.proposedChangeDao().deleteForSession(sessionId)
            db.artifactDao().deleteForSession(sessionId)
            db.sessionDao().deleteById(sessionId)
            if (_activeSessionId.value == sessionId) _activeSessionId.value = null
        }
    }

    // --- Snippets, Scratchpad & Enterprise Hub helpers ---

    fun addSnippet(snippet: com.example.enterprise.CodeSnippet) {
        val next = listOf(snippet) + _snippets.value
        _snippets.value = next
        viewModelScope.launch(Dispatchers.IO) { snippetStore.saveSnippets(next) }
        showBanner("Saved snippet '${snippet.title}'.")
    }

    fun deleteSnippet(id: String) {
        val next = _snippets.value.filterNot { it.id == id }
        _snippets.value = next
        viewModelScope.launch(Dispatchers.IO) { snippetStore.saveSnippets(next) }
    }

    fun insertSnippetIntoEditor(code: String) {
        val current = _openFile.value ?: run {
            showBanner("Open a file in the Files tab first.")
            return
        }
        val sep = if (current.content.isEmpty() || current.content.endsWith("\n")) "" else "\n\n"
        updateEditorContent(current.content + sep + code + "\n")
        showBanner("Inserted snippet into ${current.metadata?.name ?: current.relativePath}.")
    }

    fun updateScratchpad(updated: com.example.enterprise.ScratchpadTab) {
        val next = _scratchpads.value.map { if (it.id == updated.id) updated else it }
        _scratchpads.value = next
        viewModelScope.launch(Dispatchers.IO) { snippetStore.saveScratchpads(next) }
    }

    fun addScratchpadTab() {
        val idx = _scratchpads.value.size + 1
        val next = _scratchpads.value + com.example.enterprise.ScratchpadTab(title = "Scratch $idx", content = "")
        _scratchpads.value = next
        viewModelScope.launch(Dispatchers.IO) { snippetStore.saveScratchpads(next) }
    }

    fun deleteScratchpadTab(id: String) {
        if (_scratchpads.value.size <= 1) return
        val next = _scratchpads.value.filterNot { it.id == id }
        _scratchpads.value = next
        viewModelScope.launch(Dispatchers.IO) { snippetStore.saveScratchpads(next) }
    }

    fun notifyUser(message: String) {
        showBanner(message)
    }

    fun launchTaskWithPrompt(prompt: String, bypassBudgetCheck: Boolean = false) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return
        val ws = activeWorkspace.value ?: run {
            showBanner("Open or select a workspace first.")
            return
        }
        val s = settings.value
        val prov = providers.value.firstOrNull { it.isDefault }
            ?: providers.value.find { it.id == s.defaultProviderId }
            ?: providers.value.firstOrNull()
        if (prov == null) {
            showBanner("Add an LLM provider in Providers before starting a task.")
            return
        }
        if (!bypassBudgetCheck) {
            val assess = BudgetThresholdEvaluator.evaluatePreflight(
                config = s.budgetConfig,
                runKind = BudgetRunKind.AGENT,
                promptText = trimmed,
                primaryProvider = prov,
                allProviders = providers.value,
                customRates = s.pricingRates,
                limits = s.defaultLimits,
                sessionsHistory = sessions.value,
                activeVaultCredential = activeVaultCredFor(prov.id)
            )
            if (assess.shouldConfirmBeforeRun) {
                triggerBudgetGate(
                    PendingBudgetPrompt(
                        runKind = BudgetRunKind.AGENT,
                        promptText = trimmed,
                        primaryProvider = prov,
                        createNewSession = true,
                        assessment = assess
                    )
                )
                return
            }
        }
        viewModelScope.launch {
            val created = createPersistedSessionLocked(ws, trimmed.take(40).ifBlank { "New Task" }, prov.id)
            _activeSessionId.value = created.id
            dispatchPromptToSession(created, ws, prov, trimmed)
        }
    }

    // --- Autonomous Code Refactoring Agent ---

    fun scanWorkspaceForRefactoring() {
        val ws = activeWorkspace.value ?: run {
            _lastRefactorSummary.value = "Open a workspace first to scan for refactoring."
            showBanner("Open a workspace first.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isScanningRefactor.value = true
            try {
                val root = File(ws.rootPath)
                val report = CodeRefactorAgentEngine.scanWorkspace(
                    rootDir = root,
                    workspaceName = ws.name,
                    guard = guardFor(ws),
                    ignorePatterns = settings.value.ignorePatterns
                )
                _refactorScanReport.value = report
                _lastRefactorSummary.value =
                    "Scanned ${report.filesScanned} file(s) — Health ${report.healthScore}/100, ${report.plans.size} cleanup plan(s)."
            } catch (t: Throwable) {
                _lastRefactorSummary.value = "Refactor scan error: ${t.message}"
                showBanner("Refactor scan failed: ${t.message}")
            } finally {
                _isScanningRefactor.value = false
            }
        }
    }

    fun executeRefactorPlan(
        plan: RefactorCleanupPlan,
        onTaskLaunched: () -> Unit = {}
    ) {
        val ws = activeWorkspace.value ?: return
        val report = _refactorScanReport.value ?: return
        if (plan.canAutoApplyOffline) {
            viewModelScope.launch(Dispatchers.IO) {
                _isExecutingRefactorPlan.value = true
                try {
                    val guard = guardFor(ws)
                    val targetSessionId = activeSession.value?.id ?: "refactor-offline-${ws.id}"
                    val changes = CodeRefactorAgentEngine.buildOfflineUnusedImportChanges(
                        guard = guard,
                        report = report,
                        sessionId = targetSessionId,
                        workspaceId = ws.id
                    )
                    if (changes.isEmpty()) {
                        _lastRefactorSummary.value = "No unused imports require changes."
                    } else if (settings.value.defaultApprovalMode == ApprovalMode.AUTO_APPROVE_EDITS) {
                        val appliedPaths = mutableListOf<String>()
                        for (change in changes) {
                            c.journalService.applyChange(guard, change)
                            appliedPaths.add(change.relativePath)
                        }
                        reloadOpenTabsForPaths(ws, appliedPaths.toSet())
                        refreshWorkspaceData(ws)
                        val msg = "Applied ${changes.size} safe import cleanup(s) (recorded in Journal)."
                        _lastRefactorSummary.value = msg
                        showBanner(msg)
                        if (appliedPaths.isNotEmpty()) {
                            triggerAutoTestsOnFileModification(appliedPaths)
                        }
                    } else {
                        with(EntityMappers) {
                            changes.forEach { db.proposedChangeDao().upsert(it.toEntity()) }
                        }
                        val msg = "Staged ${changes.size} safe cleanup patch(es) to Review."
                        _lastRefactorSummary.value = msg
                        showBanner(msg)
                    }
                    // Rescan workspace to reflect updated health score
                    val updated = CodeRefactorAgentEngine.scanWorkspace(
                        rootDir = File(ws.rootPath),
                        workspaceName = ws.name,
                        guard = guard,
                        ignorePatterns = settings.value.ignorePatterns
                    )
                    _refactorScanReport.value = updated
                } catch (t: Throwable) {
                    _lastRefactorSummary.value = "Cleanup error: ${t.message}"
                    showBanner("Cleanup error: ${t.message}")
                } finally {
                    _isExecutingRefactorPlan.value = false
                }
            }
        } else {
            val prov = providers.value.firstOrNull { it.isDefault }
                ?: providers.value.find { it.id == settings.value.defaultProviderId }
                ?: providers.value.firstOrNull()
            if (prov == null) {
                val msg = "Configure an LLM provider in Providers to execute AI refactoring plans."
                _lastRefactorSummary.value = msg
                showBanner(msg)
                return
            }
            _lastRefactorSummary.value = "Launching autonomous AI refactor task for '${plan.title}'…"
            launchTaskWithPrompt(plan.agentPrompt)
            onTaskLaunched()
        }
    }

    fun executeAllRefactorCleanups(onTaskLaunched: () -> Unit = {}) {
        val ws = activeWorkspace.value ?: return
        val report = _refactorScanReport.value ?: return
        if (report.plans.isEmpty()) return

        val offlinePlans = report.plans.filter { it.canAutoApplyOffline }
        val aiPlans = report.plans.filterNot { it.canAutoApplyOffline }

        viewModelScope.launch(Dispatchers.IO) {
            _isExecutingRefactorPlan.value = true
            try {
                if (offlinePlans.isNotEmpty()) {
                    val guard = guardFor(ws)
                    val targetSessionId = activeSession.value?.id ?: "refactor-offline-${ws.id}"
                    val changes = CodeRefactorAgentEngine.buildOfflineUnusedImportChanges(
                        guard = guard,
                        report = report,
                        sessionId = targetSessionId,
                        workspaceId = ws.id
                    )
                    if (changes.isNotEmpty()) {
                        if (settings.value.defaultApprovalMode == ApprovalMode.AUTO_APPROVE_EDITS) {
                            val applied = mutableListOf<String>()
                            for (change in changes) {
                                c.journalService.applyChange(guard, change)
                                applied.add(change.relativePath)
                            }
                            reloadOpenTabsForPaths(ws, applied.toSet())
                            refreshWorkspaceData(ws)
                            _lastRefactorSummary.value = "Applied ${changes.size} offline cleanup(s)."
                        } else {
                            with(EntityMappers) {
                                changes.forEach { db.proposedChangeDao().upsert(it.toEntity()) }
                            }
                            _lastRefactorSummary.value = "Staged ${changes.size} offline patch(es) to Review."
                        }
                    }
                    _refactorScanReport.value = CodeRefactorAgentEngine.scanWorkspace(
                        rootDir = File(ws.rootPath),
                        workspaceName = ws.name,
                        guard = guard,
                        ignorePatterns = settings.value.ignorePatterns
                    )
                }
            } finally {
                _isExecutingRefactorPlan.value = false
            }

            if (aiPlans.isNotEmpty()) {
                val prov = providers.value.firstOrNull { it.isDefault }
                    ?: providers.value.find { it.id == settings.value.defaultProviderId }
                    ?: providers.value.firstOrNull()
                if (prov != null) {
                    val consolidatedPrompt = CodeRefactorAgentEngine.buildConsolidatedAgentPrompt(ws.name, aiPlans)
                    withContext(Dispatchers.Main) {
                        launchTaskWithPrompt(consolidatedPrompt)
                        onTaskLaunched()
                    }
                } else if (offlinePlans.isEmpty()) {
                    val msg = "Add an LLM provider in Providers to run AI refactoring plans."
                    _lastRefactorSummary.value = msg
                    showBanner(msg)
                }
            }
        }
    }

    // --- Autonomous Test Runner & Auto-Repair Agent ---

    private suspend fun reloadOpenTabsForPaths(ws: Workspace, changedPaths: Set<String>) {
        if (changedPaths.isEmpty()) return
        val guard = guardFor(ws)
        val refreshedTabs = _openTabs.value.map { tab ->
            if (tab.relativePath in changedPaths) {
                val f = runCatching { guard.resolve(tab.relativePath, allowRoot = false) }.getOrNull()
                if (f != null && f.exists()) {
                    val decoded = FileEncodingUtils.decode(f.readBytes())
                    val markers = if (ws.isGitRepo || c.gitManager.isRepository(File(ws.rootPath))) {
                        c.gitManager.lineDiffMarkers(File(ws.rootPath), tab.relativePath)
                    } else emptyMap()
                    tab.copy(
                        content = decoded.text,
                        originalContent = decoded.text,
                        isDirty = false,
                        diffMarkers = markers
                    )
                } else tab
            } else tab
        }
        _openTabs.value = refreshedTabs
        _openFile.value?.let { cur ->
            if (cur.relativePath in changedPaths) {
                _openFile.value = refreshedTabs.find { it.relativePath == cur.relativePath }
            }
        }
    }

    private fun rediscoverWorkspaceTestsLocked(ws: Workspace, guard: PathGuard) {
        val discovered = TestRunnerEngine.discoverWorkspaceTests(File(ws.rootPath), guard)
        val existingById = _autoTestState.value.tests.associateBy { it.id }
        val merged = discovered.map { item ->
            existingById[item.id]?.let { prev ->
                item.copy(
                    status = prev.status,
                    durationMs = prev.durationMs,
                    summary = prev.summary,
                    stackTrace = prev.stackTrace,
                    stackFrames = prev.stackFrames
                )
            } ?: item
        }
        _autoTestState.value = _autoTestState.value.copy(
            tests = merged,
            passedCount = merged.count { it.status == TestStatus.PASSED },
            failedCount = merged.count { it.status == TestStatus.FAILED },
            skippedCount = merged.count { it.status == TestStatus.SKIPPED }
        )
    }

    fun rediscoverWorkspaceTests() {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val root = File(ws.rootPath)
            val discovered = TestRunnerEngine.discoverWorkspaceTests(root, guardFor(ws))
            _autoTestState.value = _autoTestState.value.copy(
                tests = discovered,
                passedCount = 0,
                failedCount = 0,
                skippedCount = 0,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    fun clearAutoTestLogs() {
        _autoTestState.value = _autoTestState.value.copy(logs = emptyList())
    }

    fun stopAutoTestAgent() {
        autoTestJob?.cancel()
        autoTestJob = null
        appendAutoTestLog("[auto-test] Stopped by user.", isError = true)
        _autoTestState.value = _autoTestState.value.copy(
            phase = if (_autoTestState.value.failedCount > 0) AutoTestAgentPhase.FAILED_NEED_HELP else AutoTestAgentPhase.IDLE,
            lastUpdatedMs = System.currentTimeMillis()
        )
    }

    private fun appendAutoTestLog(line: String, isError: Boolean = false) {
        val cur = _autoTestState.value.logs
        val updated = (cur + AutoTestLogEntry(line = line, isError = isError)).takeLast(600)
        _autoTestState.value = _autoTestState.value.copy(logs = updated)
    }

    fun triggerAutoTestsOnFileModification(modifiedPaths: List<String>) {
        if (suppressAutoTestHook) return
        val s = settings.value
        if (!s.autoTestOnFileChange) return
        val ws = activeWorkspace.value ?: return
        val clean = modifiedPaths.distinct().filter { it.isNotBlank() }
        if (clean.isEmpty()) return

        autoTestJob?.cancel()
        autoTestJob = viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(350L)
            val root = File(ws.rootPath)
            val allTests = TestRunnerEngine.discoverWorkspaceTests(root, guardFor(ws))
            val impacted = TestRunnerEngine.selectImpactedTests(clean.toSet(), allTests)
            executeTestAndRepairFlow(
                ws = ws,
                allTests = allTests,
                targets = impacted,
                triggerFiles = clean,
                clearLogs = true,
                allowAutoRepair = s.autoRepairFailingTests
            )
        }
    }

    fun runWorkspaceTestsAndAutoRepair(
        targets: List<TestCaseItem>? = null,
        clearLogs: Boolean = true,
        allowAutoRepair: Boolean = settings.value.autoRepairFailingTests
    ) {
        val ws = activeWorkspace.value ?: return
        autoTestJob?.cancel()
        autoTestJob = viewModelScope.launch(Dispatchers.IO) {
            val root = File(ws.rootPath)
            val allTests = TestRunnerEngine.discoverWorkspaceTests(root, guardFor(ws))
            val runTargets = targets ?: allTests
            executeTestAndRepairFlow(
                ws = ws,
                allTests = allTests,
                targets = runTargets,
                triggerFiles = emptyList(),
                clearLogs = clearLogs,
                allowAutoRepair = allowAutoRepair
            )
        }
    }

    private suspend fun executeTestAndRepairFlow(
        ws: Workspace,
        allTests: List<TestCaseItem>,
        targets: List<TestCaseItem>,
        triggerFiles: List<String>,
        clearLogs: Boolean,
        allowAutoRepair: Boolean
    ) {
        val maxAttempts = settings.value.maxAutoRepairAttempts.coerceIn(1, 5)
        val mergedInitial = allTests.map { item ->
            if (targets.any { it.id == item.id }) item.copy(status = TestStatus.IDLE)
            else _autoTestState.value.tests.find { it.id == item.id } ?: item
        }
        _autoTestState.value = _autoTestState.value.copy(
            phase = AutoTestAgentPhase.RUNNING_TESTS,
            triggeredByFiles = triggerFiles,
            attempt = 0,
            maxAttempts = maxAttempts,
            tests = mergedInitial,
            logs = if (clearLogs) emptyList() else _autoTestState.value.logs,
            repairSummary = if (triggerFiles.isNotEmpty()) {
                "Running impacted checks for ${triggerFiles.joinToString(", ")}"
            } else {
                "Running ${targets.size} test(s)…"
            },
            proposedRepairCount = 0,
            repairedFiles = emptyList(),
            lastUpdatedMs = System.currentTimeMillis()
        )
        if (triggerFiles.isNotEmpty()) {
            appendAutoTestLog("[auto-test] File change detected (${triggerFiles.joinToString(", ")}) → running ${targets.size} impacted check(s)")
        }

        val failedFromFirst = streamTestBatchLocked(ws, targets)
        if (failedFromFirst.isEmpty()) {
            _autoTestState.value = _autoTestState.value.copy(
                phase = AutoTestAgentPhase.GREEN,
                repairSummary = "All ${targets.size} executed check(s) passed.",
                lastUpdatedMs = System.currentTimeMillis()
            )
            return
        }

        if (!allowAutoRepair) {
            _autoTestState.value = _autoTestState.value.copy(
                phase = AutoTestAgentPhase.FAILED_NEED_HELP,
                repairSummary = "${failedFromFirst.size} failure(s) detected. Enable Auto-Repair or run repair manually.",
                lastUpdatedMs = System.currentTimeMillis()
            )
            showBanner("${failedFromFirst.size} test/check failure(s) detected after edit.")
            return
        }

        var currentFailures = failedFromFirst
        for (attempt in 1..maxAttempts) {
            _autoTestState.value = _autoTestState.value.copy(
                phase = AutoTestAgentPhase.DIAGNOSING,
                attempt = attempt,
                maxAttempts = maxAttempts,
                repairSummary = "Diagnosing ${currentFailures.size} failure(s) (attempt $attempt/$maxAttempts)…",
                lastUpdatedMs = System.currentTimeMillis()
            )
            appendAutoTestLog("[auto-repair] Attempt $attempt/$maxAttempts diagnosing ${currentFailures.size} failure(s)…")

            // Step 1: Try deterministic zero-LLM offline repair (e.g., invalid JSON trailing comma/BOM)
            val offlineSessionId = "auto-repair-${ws.id}-${UUID.randomUUID().toString().take(8)}"
            val offlineFixes = AutonomousTestRepairEngine.tryOfflineSafeRepairs(
                guard = guardFor(ws),
                failedTests = currentFailures,
                sessionId = offlineSessionId,
                workspaceId = ws.id
            )
            if (offlineFixes.isNotEmpty()) {
                val autoApply = settings.value.defaultApprovalMode == ApprovalMode.AUTO_APPROVE_EDITS
                if (autoApply) {
                    suppressAutoTestHook = true
                    try {
                        offlineFixes.forEach { fix ->
                            c.journalService.applyChange(guardFor(ws), fix, fix.proposedContent)
                        }
                    } finally {
                        suppressAutoTestHook = false
                    }
                    val fixedPaths = offlineFixes.map { it.relativePath }.distinct()
                    reloadOpenTabsForPaths(ws, fixedPaths.toSet())
                    refreshWorkspaceData(ws)
                    appendAutoTestLog("[auto-repair] Applied deterministic fix to ${fixedPaths.joinToString(", ")}; re-verifying…")
                    _autoTestState.value = _autoTestState.value.copy(
                        phase = AutoTestAgentPhase.VERIFYING,
                        repairedFiles = (_autoTestState.value.repairedFiles + fixedPaths).distinct(),
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                    currentFailures = streamTestBatchLocked(ws, currentFailures)
                    if (currentFailures.isEmpty()) {
                        _autoTestState.value = _autoTestState.value.copy(
                            phase = AutoTestAgentPhase.GREEN,
                            repairSummary = "Auto-repaired ${fixedPaths.joinToString(", ")} and verified passing.",
                            lastUpdatedMs = System.currentTimeMillis()
                        )
                        showBanner("Auto-Repair fixed ${fixedPaths.joinToString(", ")} — all tests passing!")
                        return
                    }
                    continue
                } else {
                    with(EntityMappers) {
                        offlineFixes.forEach { db.proposedChangeDao().upsert(it.toEntity()) }
                    }
                    _autoTestState.value = _autoTestState.value.copy(
                        phase = AutoTestAgentPhase.AWAITING_REVIEW,
                        proposedRepairCount = offlineFixes.size,
                        repairedFiles = offlineFixes.map { it.relativePath }.distinct(),
                        repairSummary = "Staged ${offlineFixes.size} offline JSON/schema repair(s) in Review. Approve to re-verify.",
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                    appendAutoTestLog("[auto-repair] Staged ${offlineFixes.size} fix(es) for review.")
                    showBanner("Auto-Repair staged ${offlineFixes.size} fix(es) for Review.")
                    return
                }
            }

            // Step 2: Run autonomous LLM repair agent pass
            if (activeAgentJob?.isActive == true) {
                _autoTestState.value = _autoTestState.value.copy(
                    phase = AutoTestAgentPhase.FAILED_NEED_HELP,
                    repairSummary = "Agent is currently busy on another task; tap Auto-Repair in Test Runner once idle.",
                    lastUpdatedMs = System.currentTimeMillis()
                )
                return
            }

            val s = settings.value
            val prov = providers.value.firstOrNull { it.isDefault }
                ?: providers.value.find { it.id == s.defaultProviderId }
                ?: providers.value.firstOrNull()

            if (prov == null) {
                _autoTestState.value = _autoTestState.value.copy(
                    phase = AutoTestAgentPhase.FAILED_NEED_HELP,
                    repairSummary = "${currentFailures.size} failure(s) found — add an LLM provider to enable autonomous repair.",
                    lastUpdatedMs = System.currentTimeMillis()
                )
                appendAutoTestLog("[auto-repair] Skipped LLM repair: no provider configured.", isError = true)
                return
            }

            val repairPrompt = AutonomousTestRepairEngine.buildRepairPrompt(
                failedTests = currentFailures,
                modifiedPaths = triggerFiles,
                attempt = attempt,
                maxAttempts = maxAttempts
            )
            val created = createPersistedSessionLocked(
                ws = ws,
                title = "Auto-Repair: ${currentFailures.first().name.take(26)}",
                providerId = prov.id
            ).copy(
                limits = s.defaultLimits.copy(
                    maxSteps = s.defaultLimits.maxSteps.coerceAtMost(18),
                    maxTokens = s.defaultLimits.maxTokens.coerceAtMost(64_000)
                )
            )
            with(EntityMappers) { db.sessionDao().upsert(created.toEntity()) }
            _activeSessionId.value = created.id

            val userMsg = AgentMessage(
                id = UUID.randomUUID().toString(),
                sessionId = created.id,
                role = MessageRole.USER,
                text = repairPrompt
            )
            with(EntityMappers) { db.messageDao().upsert(userMsg.toEntity()) }

            _autoTestState.value = _autoTestState.value.copy(
                phase = AutoTestAgentPhase.REPAIRING,
                lastSessionId = created.id,
                repairSummary = "Agent repairing ${currentFailures.size} failure(s) with ${prov.displayName}…",
                lastUpdatedMs = System.currentTimeMillis()
            )
            appendAutoTestLog("[auto-repair] Running ${prov.displayName} (${prov.modelName}) in session '${created.title}'…")

            val resultSession = executeAgentLoopBlocking(created, ws, prov)
            val pendingForRepair = pendingChanges.value.filter { it.sessionId == created.id }
            val journalForRepair = db.journalDao().getForSession(created.id).filter { !it.isUndo }

            if (pendingForRepair.isNotEmpty()) {
                val paths = pendingForRepair.map { it.relativePath }.distinct()
                _autoTestState.value = _autoTestState.value.copy(
                    phase = AutoTestAgentPhase.AWAITING_REVIEW,
                    proposedRepairCount = pendingForRepair.size,
                    repairedFiles = (_autoTestState.value.repairedFiles + paths).distinct(),
                    lastSessionId = created.id,
                    repairSummary = "Prepared ${pendingForRepair.size} repair diff(s) across ${paths.joinToString(", ")}. Approve to apply & auto-verify.",
                    lastUpdatedMs = System.currentTimeMillis()
                )
                appendAutoTestLog("[auto-repair] Staged ${pendingForRepair.size} diff(s) for review (${paths.joinToString(", ")}).")
                showBanner("Auto-Repair staged ${pendingForRepair.size} fix(es) for review.")
                return
            }

            if (journalForRepair.isNotEmpty()) {
                val fixedPaths = journalForRepair.map { it.relativePath }.distinct()
                suppressAutoTestHook = true
                try {
                    reloadOpenTabsForPaths(ws, fixedPaths.toSet())
                    refreshWorkspaceData(ws)
                } finally {
                    suppressAutoTestHook = false
                }
                _autoTestState.value = _autoTestState.value.copy(
                    phase = AutoTestAgentPhase.VERIFYING,
                    repairedFiles = (_autoTestState.value.repairedFiles + fixedPaths).distinct(),
                    lastSessionId = created.id,
                    repairSummary = "Applied ${journalForRepair.size} fix(es); re-running failed tests…",
                    lastUpdatedMs = System.currentTimeMillis()
                )
                appendAutoTestLog("[auto-repair] Applied edits to ${fixedPaths.joinToString(", ")}; verifying tests…")
                currentFailures = streamTestBatchLocked(ws, currentFailures)
                if (currentFailures.isEmpty()) {
                    _autoTestState.value = _autoTestState.value.copy(
                        phase = AutoTestAgentPhase.GREEN,
                        lastSessionId = created.id,
                        repairSummary = "Autonomously repaired ${fixedPaths.joinToString(", ")} and verified all tests pass!",
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                    showBanner("Auto-Repair succeeded — tests are green!")
                    return
                }
            } else {
                val errHint = resultSession.lastError ?: "No file changes were produced."
                _autoTestState.value = _autoTestState.value.copy(
                    phase = AutoTestAgentPhase.FAILED_NEED_HELP,
                    lastSessionId = created.id,
                    repairSummary = "Auto-Repair stopped: $errHint",
                    lastUpdatedMs = System.currentTimeMillis()
                )
                appendAutoTestLog("[auto-repair] Stopped without edits: $errHint", isError = true)
                return
            }
        }

        _autoTestState.value = _autoTestState.value.copy(
            phase = AutoTestAgentPhase.FAILED_NEED_HELP,
            repairSummary = "Completed $maxAttempts repair attempt(s); ${currentFailures.size} failure(s) still remain.",
            lastUpdatedMs = System.currentTimeMillis()
        )
        showBanner("Auto-Repair finished $maxAttempts attempt(s); ${currentFailures.size} failure(s) remain.")
    }

    private suspend fun streamTestBatchLocked(
        ws: Workspace,
        targets: List<TestCaseItem>
    ): List<TestCaseItem> {
        val root = File(ws.rootPath)
        val s = settings.value
        val resultsById = mutableMapOf<String, TestCaseItem>()
        TestRunnerEngine.runTestsStream(
            targets = targets,
            workspaceRoot = root,
            allowedCommands = s.allowedCommands,
            deviceBinaries = _deviceBinaries.value
        ).collect { ev ->
            when (ev) {
                is TestRunnerEvent.LogLine -> appendAutoTestLog(ev.line, ev.isError)
                is TestRunnerEvent.TestStarted -> {
                    val curTests = _autoTestState.value.tests.map {
                        if (it.id == ev.testId) it.copy(status = TestStatus.RUNNING) else it
                    }
                    _autoTestState.value = _autoTestState.value.copy(tests = curTests)
                }
                is TestRunnerEvent.TestFinished -> {
                    resultsById[ev.item.id] = ev.item
                    val curTests = _autoTestState.value.tests.map {
                        if (it.id == ev.item.id) ev.item else it
                    }
                    _autoTestState.value = _autoTestState.value.copy(
                        tests = curTests,
                        passedCount = curTests.count { it.status == TestStatus.PASSED },
                        failedCount = curTests.count { it.status == TestStatus.FAILED },
                        skippedCount = curTests.count { it.status == TestStatus.SKIPPED }
                    )
                }
                is TestRunnerEvent.SuiteCompleted -> {
                    _autoTestState.value = _autoTestState.value.copy(
                        lastRunElapsedMs = ev.elapsedMs,
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
            }
        }
        return targets.mapNotNull { t ->
            val res = resultsById[t.id]
            if (res?.status == TestStatus.FAILED) res else null
        }
    }

    private suspend fun executeAgentLoopBlocking(
        session: TaskSession,
        ws: Workspace,
        profile: ProviderProfile
    ): TaskSession {
        AgentForegroundService.notifyRunning(app, session.title, "Auto-Repair • ${profile.modelName}")
        val (selectedVaultKeyId, apiKey) = c.secretVault.resolveActiveApiKey(profile.id, advanceRotation = true)
        var lastRecordedTokens = session.usage.totalTokens

        val persistence = object : AgentPersistence {
            override suspend fun saveSession(session: TaskSession) {
                with(EntityMappers) { db.sessionDao().upsert(session.toEntity()) }
                val delta = (session.usage.totalTokens - lastRecordedTokens).toLong()
                if (delta > 0L) {
                    lastRecordedTokens = session.usage.totalTokens
                    c.secretVault.recordTokenUsage(profile.id, selectedVaultKeyId, delta)
                    refreshVaultStateLocked()
                }
            }

            override suspend fun appendMessage(message: AgentMessage) {
                with(EntityMappers) { db.messageDao().upsert(message.toEntity()) }
            }

            override suspend fun saveProposedChange(change: ProposedChange) {
                with(EntityMappers) { db.proposedChangeDao().upsert(change.toEntity()) }
            }

            override suspend fun saveArtifact(artifact: ArtifactRecord) {
                db.artifactDao().upsert(
                    com.example.core.storage.ArtifactEntity(
                        artifact.id, artifact.sessionId, artifact.name, artifact.content, artifact.sizeBytes, artifact.createdAtMs
                    )
                )
            }

            override suspend fun saveContextSummary(record: ContextSummaryRecord) {
                db.contextSummaryDao().upsert(
                    com.example.core.storage.ContextSummaryEntity(
                        record.id, record.sessionId, record.summarizedMessageCount, record.summaryText, record.createdAtMs
                    )
                )
            }

            override suspend fun applyAutoApprovedChange(change: ProposedChange): String {
                val prevSuppress = suppressAutoTestHook
                suppressAutoTestHook = true
                return try {
                    val entry = c.journalService.applyChange(guardFor(ws), change)
                    refreshWorkspaceData(ws)
                    "Auto-applied ${change.description} (journal id=${entry.id.take(8)})."
                } finally {
                    suppressAutoTestHook = prevSuppress
                }
            }
        }

        val readFileHashes = mutableMapOf<String, String>()
        val toolCtx = ToolContext(
            sessionId = session.id,
            workspace = ws,
            guard = guardFor(ws),
            settings = settings.value,
            readFileHashes = readFileHashes,
            recordNote = { k, v ->
                db.noteDao().upsert(com.example.core.storage.WorkspaceNoteEntity(ws.id, k, v, System.currentTimeMillis()))
                _workspaceNotes.value = db.noteDao().getForWorkspace(ws.id).map { with(EntityMappers) { it.toModel() } }
            },
            readNotes = {
                db.noteDao().getForWorkspace(ws.id).associate { it.key to it.value }
            },
            readArtifact = { id -> db.artifactDao().getById(id)?.content },
            getOriginalForSession = { rel ->
                db.journalDao().getForSession(session.id)
                    .lastOrNull { it.relativePath == rel && !it.isUndo }?.beforeContent
            }
        )

        val bridge = object : AgentToolBridge {
            override fun availableTools(): List<ToolDefinition> = c.toolRegistry.definitions(settings.value, ws)
            override suspend fun executeTool(name: String, argumentsJson: String, toolCallId: String): ToolExecutionOutcome =
                c.toolRegistry.execute(name, argumentsJson, toolCallId, toolCtx)

            override suspend fun executeApprovedCommand(args: List<String>, cwdPath: String, timeoutSeconds: Int): Pair<String, Boolean> {
                val res = CommandRunner.run(args, File(cwdPath), settings.value.allowedCommands, timeoutSeconds)
                return res.fold(
                    onSuccess = { r ->
                        val tag = if (r.timedOut) "[TIMED OUT] " else ""
                        "${tag}Exit code: ${r.exitCode}\n${r.output}" to (r.exitCode != 0 || r.timedOut)
                    },
                    onFailure = { "Command failed: ${it.message}" to true }
                )
            }
        }

        val gate = object : AgentInteractionGate {
            override suspend fun awaitCommandConfirmation(commandLine: String): Boolean {
                val deferred = CompletableDeferred<Boolean>()
                _pendingCommand.value = PendingCommandPrompt(commandLine, deferred)
                return deferred.await()
            }
        }

        val loop = AgentLoop(
            adapter = c.providerRouter.adapterFor(profile),
            persistence = persistence,
            toolBridge = bridge,
            gate = gate
        )

        return try {
            val history = db.messageDao().getForSession(session.id).map { with(EntityMappers) { it.toModel() } }
            val rules = withContext(Dispatchers.IO) { c.workspaceRepo.loadProjectInstructions(ws) }
            withEndpointTelemetry(EndpointOperationKind.AGENT_STEP, "Auto-Repair") {
                loop.run(
                    initialSession = session,
                    initialHistory = history,
                    profile = profile,
                    apiKey = apiKey,
                    projectInstructions = rules
                )
            }
        } finally {
            _streamingText.value = ""
            _streamingReasoning.value = ""
            AgentForegroundService.notifyStopped(app)
        }
    }
}
