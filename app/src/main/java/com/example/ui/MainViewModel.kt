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
import com.example.core.agent.ArenaResult
import com.example.core.agent.DiffReviewFeedback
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
import com.example.core.storage.WorkspaceTemplate
import com.example.core.tools.AnalyticsSnapshot
import com.example.core.tools.CommandRunner
import com.example.core.tools.DiffEngine
import com.example.core.tools.DiffSummaryCalculator
import com.example.core.tools.FileEncodingUtils
import com.example.core.tools.FileTemplate
import com.example.core.tools.GitCommitDetail
import com.example.core.tools.GitStashInfo
import com.example.core.tools.GitTagInfo
import com.example.core.tools.SessionAnalyticsCalculator
import com.example.core.tools.SymbolSearchEngine
import com.example.core.tools.ToolContext
import com.example.core.tools.ToolExecutionOutcome
import com.example.core.tools.TotalDiffSummary
import com.example.service.AgentForegroundService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class PendingCommandPrompt(
    val commandLine: String,
    val deferred: CompletableDeferred<Boolean>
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
    val redoStack: List<String> = emptyList()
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

    val settings: StateFlow<AppSettings> = c.preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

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
        val isPingingAll: Boolean = false
    )

    private val _vaultState = MutableStateFlow(VaultUiState())
    val vaultState: StateFlow<VaultUiState> = _vaultState.asStateFlow()

    private val _pendingCommand = MutableStateFlow<PendingCommandPrompt?>(null)
    val pendingCommand: StateFlow<PendingCommandPrompt?> = _pendingCommand.asStateFlow()

    private val _deviceBinaries = MutableStateFlow<Map<String, String?>>(emptyMap())
    val deviceBinaries: StateFlow<Map<String, String?>> = _deviceBinaries.asStateFlow()

    private val _exportedPreview = MutableStateFlow<Pair<String, String>?>(null)
    val exportedPreview: StateFlow<Pair<String, String>?> = _exportedPreview.asStateFlow()

    private val _terminalHistory = MutableStateFlow<List<TerminalCommandEntry>>(emptyList())
    val terminalHistory: StateFlow<List<TerminalCommandEntry>> = _terminalHistory.asStateFlow()

    private val _isRunningTerminalCmd = MutableStateFlow(false)
    val isRunningTerminalCmd: StateFlow<Boolean> = _isRunningTerminalCmd.asStateFlow()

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

    private var activeAgentJob: Job? = null
    private var messageObserverJob: Job? = null
    private val readFileHashes = mutableMapOf<String, String>()

    init {
        c.stopActiveTask = { stopActiveTask() }
        viewModelScope.launch {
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
                    upsertOpenTab(
                        OpenFileState(
                            relativePath = relativePath,
                            content = content,
                            originalContent = content,
                            metadata = meta,
                            hexPreview = null,
                            totalLines = meta.lineCount,
                            pageStart = startLine
                        )
                    )
                }
            }.onFailure { showBanner("Cannot open file: ${it.message}") }
        }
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
                upsertOpenTab(cur.copy(originalContent = cur.content, isDirty = false, metadata = meta))
                showBanner("Saved ${cur.relativePath}")
                refreshWorkspaceData(ws)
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
            val prev = _gitState.value
            _gitState.value = prev.copy(
                status = st.getOrNull(),
                log = log.getOrDefault(emptyList()),
                branches = branches.getOrDefault(emptyList()),
                stashes = stashes.getOrDefault(emptyList()),
                tags = tags.getOrDefault(emptyList()),
                error = st.exceptionOrNull()?.message
            )
        }
    }

    fun gitStage(paths: List<String>) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.gitManager.add(File(ws.rootPath), paths).fold(
                onSuccess = { refreshGitState(ws); showBanner(it) },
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
            c.gitManager.mergeBranch(File(ws.rootPath), name).fold(
                onSuccess = { refreshWorkspaceData(ws); showBanner(it) },
                onFailure = { showBanner("Merge failed: ${it.message}") }
            )
        }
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
        _vaultState.value = _vaultState.value.copy(
            credentials = creds,
            policies = policies,
            auditLog = audit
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

    fun runArenaCompare(providerIds: List<String>, prompt: String) {
        val selected = providers.value.filter { it.id in providerIds }.ifEmpty { providers.value.take(2) }
        if (selected.isEmpty() || prompt.isBlank()) {
            showBanner("Select at least one provider and enter a prompt.")
            return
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
                _arenaResults.value = c.orchestrator.runArenaCompare(selected, prompt.trim(), sysContext)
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

    fun runCouncilTask(architectId: String, coderId: String, goal: String) {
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
        val currentSession = activeSession.value ?: startNewSession("Council: ${trimmed.take(36)}") ?: return
        viewModelScope.launch {
            val overview = withContext(Dispatchers.IO) {
                _fileTree.value.take(60).joinToString("\n") { (if (it.isDirectory) "dir  " else "file ") + it.relativePath }
            }
            val rules = withContext(Dispatchers.IO) { c.workspaceRepo.loadProjectInstructions(ws) }
            val userMsg = AgentMessage(
                id = UUID.randomUUID().toString(),
                sessionId = currentSession.id,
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
                        sessionId = currentSession.id,
                        role = MessageRole.ASSISTANT,
                        text = "### Architect Plan (${architect.displayName})\n\n$planText"
                    )
                    withContext(Dispatchers.IO) {
                        with(EntityMappers) {
                            db.messageDao().upsert(archMsg.toEntity())
                            val handoff = AgentMessage(
                                id = UUID.randomUUID().toString(),
                                sessionId = currentSession.id,
                                role = MessageRole.USER,
                                text = "Execute the Architect's plan above step-by-step against the workspace files. Propose clean, minimal edits for user review."
                            )
                            db.messageDao().upsert(handoff.toEntity())
                        }
                    }
                    val updated = currentSession.copy(
                        providerId = coder.id,
                        title = if (currentSession.title == "New Coding Task") "Council: ${trimmed.take(36)}" else currentSession.title,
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
        val prov = providers.value.firstOrNull { it.isDefault } ?: providers.value.firstOrNull()
        val s = settings.value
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

    fun sendUserPrompt(promptText: String) {
        val trimmed = promptText.trim()
        if (trimmed.isEmpty()) return
        checkConnectivity()
        val ws = activeWorkspace.value ?: run {
            showBanner("Open or select a workspace first.")
            return
        }
        val currentSession = activeSession.value ?: startNewSession(trimmed.take(48)) ?: return
        val prov = providers.value.find { it.id == currentSession.providerId }
            ?: providers.value.firstOrNull { it.isDefault }
            ?: providers.value.firstOrNull()
        if (prov == null) {
            showBanner("Add an LLM provider in Providers before starting a task.")
            return
        }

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

    fun resumeActiveSession() {
        val ws = activeWorkspace.value ?: return
        val session = activeSession.value ?: return
        val prov = providers.value.find { it.id == session.providerId }
            ?: providers.value.firstOrNull { it.isDefault }
            ?: providers.value.firstOrNull()
        if (prov == null) {
            showBanner("Configure a provider first.")
            return
        }
        launchAgentRun(session, ws, prov)
    }

    fun stopActiveTask() {
        activeAgentJob?.cancel()
        activeAgentJob = null
        _streamingText.value = ""
        _streamingReasoning.value = ""
        AgentForegroundService.notifyStopped(app)
    }

    fun respondToCommandPrompt(approved: Boolean) {
        val prompt = _pendingCommand.value ?: return
        _pendingCommand.value = null
        prompt.deferred.complete(approved)
    }

    fun clearTerminalHistory() {
        _terminalHistory.value = emptyList()
    }

    fun runTerminalCommand(rawCommand: String) {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return
        val ws = activeWorkspace.value
        val args = parseCommandLine(trimmed)
        if (args.isEmpty()) return
        val executable = args.first()
        val allowed = settings.value.allowedCommands
        val cwdFile = ws?.let { File(it.rootPath) } ?: app.filesDir
        val start = System.currentTimeMillis()

        if (executable !in allowed) {
            val entry = TerminalCommandEntry(
                id = UUID.randomUUID().toString(),
                commandLine = trimmed,
                cwd = cwdFile.name,
                exitCode = 126,
                timedOut = false,
                durationMs = 0L,
                output = "Blocked: '$executable' is not enabled in Settings → Sandboxed Commands."
            )
            _terminalHistory.value = (_terminalHistory.value + entry).takeLast(50)
            showBanner("Enable '$executable' in Settings → Sandboxed Commands first.")
            return
        }

        viewModelScope.launch {
            val deferred = CompletableDeferred<Boolean>()
            _pendingCommand.value = PendingCommandPrompt(trimmed, deferred)
            val approved = deferred.await()
            if (!approved) {
                val denied = TerminalCommandEntry(
                    id = UUID.randomUUID().toString(),
                    commandLine = trimmed,
                    cwd = cwdFile.name,
                    exitCode = -2,
                    timedOut = false,
                    durationMs = 0L,
                    output = "Cancelled by user."
                )
                _terminalHistory.value = (_terminalHistory.value + denied).takeLast(50)
                return@launch
            }
            _isRunningTerminalCmd.value = true
            try {
                val res = CommandRunner.run(args, cwdFile, allowed, timeoutSeconds = 20)
                val elapsed = System.currentTimeMillis() - start
                val entry = res.fold(
                    onSuccess = { r ->
                        TerminalCommandEntry(
                            id = UUID.randomUUID().toString(),
                            commandLine = trimmed,
                            cwd = cwdFile.name,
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
                            cwd = cwdFile.name,
                            exitCode = -1,
                            timedOut = false,
                            durationMs = elapsed,
                            output = err.message ?: "Command failed."
                        )
                    }
                )
                _terminalHistory.value = (_terminalHistory.value + entry).takeLast(50)
            } finally {
                _isRunningTerminalCmd.value = false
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

        val persistence = object : AgentPersistence {
            override suspend fun saveSession(session: TaskSession) {
                with(EntityMappers) { db.sessionDao().upsert(session.toEntity()) }
                val delta = (session.usage.totalTokens - lastRecordedTokens).toLong()
                if (delta > 0L) {
                    lastRecordedTokens = session.usage.totalTokens
                    c.secretVault.recordTokenUsage(profile.id, selectedVaultKeyId, delta)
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
                        }
                    )
                )
            } finally {
                _streamingText.value = ""
                _streamingReasoning.value = ""
                AgentForegroundService.notifyStopped(app)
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
                refreshWorkspaceData(ws)
                showBanner("Applied: ${change.description}")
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

    fun launchTaskWithPrompt(prompt: String) {
        startNewSession(prompt.take(40).ifBlank { "New Task" })
        sendUserPrompt(prompt)
    }
}
