package com.example.ui.screens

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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import com.example.core.agent.ArenaResult
import com.example.core.model.AgentMessage
import com.example.core.model.ApprovalMode
import com.example.core.model.BudgetAlertConfig
import com.example.core.model.ChangeType
import com.example.core.model.ContextSummaryRecord
import com.example.core.model.FileNode
import com.example.core.model.MessageRole
import com.example.core.model.ProposedChange
import com.example.core.model.ProviderPricingRate
import com.example.core.model.ProviderProfile
import com.example.core.model.SessionStatus
import com.example.core.model.TaskLimits
import com.example.core.model.TaskSession
import com.example.core.model.ToolCallRecord
import com.example.core.tools.BudgetThresholdEvaluator
import com.example.core.tools.DiffSummaryCalculator
import com.example.core.tools.MultiProviderTelemetryState
import com.example.core.tools.SessionAnalyticsCalculator
import com.example.enterprise.PromptTemplates
import com.example.ui.PendingCommandPrompt
import com.example.ui.SessionCheckpoint
import com.example.ui.components.AppHapticTrigger
import com.example.ui.components.CollapsibleReasoningCard
import com.example.ui.components.StatusBadge
import com.example.ui.components.StreamingTelemetryHud
import com.example.ui.components.SyntaxHighlightedDiffBlock
import com.example.ui.components.rememberAppHapticPerformer
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import kotlinx.coroutines.delay

private val slashCommands = listOf(
    "/plan" to "Ask the agent to draft an implementation plan first",
    "/review" to "Open Review queue for pending edits",
    "/diff" to "Open Git diff view",
    "/git" to "Open Git version control console",
    "/symbols" to "Inspect workspace symbols in Files",
    "/grep" to "Search across workspace files",
    "/stream" to "Open dedicated live Agent & FS Stream monitor",
    "/notes" to "Open ANVIL.md rules & workspace notes",
    "/council" to "Switch to Architect → Coder Council mode",
    "/arena" to "Switch to multi-provider Arena comparison",
    "/undo" to "Undo the last applied file change",
    "/clear" to "Clear current conversation messages",
    "/help" to "Show available slash commands"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskScreen(
    session: TaskSession?,
    messages: List<AgentMessage>,
    summaries: List<ContextSummaryRecord>,
    providers: List<ProviderProfile>,
    workspaceFiles: List<FileNode>,
    checkpoints: List<SessionCheckpoint>,
    arenaResults: List<ArenaResult>,
    isRunningArena: Boolean,
    streamingText: String,
    streamingReasoning: String,
    pendingReviewCount: Int,
    pendingChanges: List<ProposedChange> = emptyList(),
    pendingCommand: PendingCommandPrompt?,
    activePersonaId: String = "generalist",
    onSelectPersona: (String) -> Unit = {},
    onSendPrompt: (String) -> Unit,
    onRunCouncil: (architectId: String, coderId: String, goal: String) -> Unit,
    onRunArena: (providerIds: List<String>, prompt: String) -> Unit,
    onAdoptArena: (ArenaResult) -> Unit,
    onClearArena: () -> Unit,
    onSaveCheckpoint: (String) -> Unit,
    onRestoreCheckpoint: (SessionCheckpoint) -> Unit,
    onClearMessages: () -> Unit,
    onUndoLast: () -> Unit,
    onStop: () -> Unit,
    onResume: () -> Unit,
    onSwitchProvider: (String) -> Unit,
    onChangeApprovalMode: (ApprovalMode) -> Unit,
    onUpdateLimits: (TaskLimits) -> Unit,
    onOpenReview: () -> Unit,
    onApproveChange: (ProposedChange) -> Unit = {},
    onRejectChange: (ProposedChange) -> Unit = {},
    onOpenGit: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenStream: () -> Unit = {},
    onCommandResponse: (Boolean) -> Unit,
    pricingRates: Map<String, ProviderPricingRate> = emptyMap(),
    budgetConfig: BudgetAlertConfig = BudgetAlertConfig(),
    telemetryState: MultiProviderTelemetryState = MultiProviderTelemetryState(),
    hapticEnabled: Boolean = true
) {
    val ext = LocalAnvilColors.current
    val triggerHaptic = rememberAppHapticPerformer(hapticEnabled)
    var mode by remember { mutableIntStateOf(0) } // 0=Agent, 1=Council, 2=Arena
    var prompt by remember { mutableStateOf("") }
    var attachedFiles by remember { mutableStateOf<List<String>>(emptyList()) }
    var showAttachDialog by remember { mutableStateOf(false) }
    var showCheckpointDialog by remember { mutableStateOf(false) }
    var showProviderMenu by remember { mutableStateOf(false) }
    var showModeMenu by remember { mutableStateOf(false) }
    var showPersonaMenu by remember { mutableStateOf(false) }
    var showTaskMenu by remember { mutableStateOf(false) }
    var showLimitsDialog by remember { mutableStateOf(false) }
    val activePersona = remember(activePersonaId) { PromptTemplates.byId(activePersonaId) }
    var architectId by remember(providers) { mutableStateOf(providers.firstOrNull()?.id.orEmpty()) }
    var coderId by remember(providers) { mutableStateOf(providers.getOrNull(1)?.id ?: providers.firstOrNull()?.id.orEmpty()) }
    var arenaSelected by remember(providers) { mutableStateOf(providers.take(3).map { it.id }.toSet()) }
    val listState = rememberLazyListState()

    val isRunning = session?.status == SessionStatus.RUNNING
    val activeProvider = providers.find { it.id == session?.providerId } ?: providers.firstOrNull { it.isDefault } ?: providers.firstOrNull()
    var streamStartMs by remember { mutableLongStateOf(0L) }
    var elapsedStreamMs by remember { mutableLongStateOf(0L) }
    var ttftMs by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(isRunning) {
        if (isRunning) {
            streamStartMs = System.currentTimeMillis()
            ttftMs = null
            while (true) {
                elapsedStreamMs = (System.currentTimeMillis() - streamStartMs).coerceAtLeast(100L)
                delay(200L)
            }
        }
    }
    LaunchedEffect(isRunning, streamingText.length, streamingReasoning.length) {
        if (isRunning && ttftMs == null && (streamingText.isNotEmpty() || streamingReasoning.isNotEmpty())) {
            ttftMs = (System.currentTimeMillis() - streamStartMs).coerceAtLeast(1L)
        }
    }
    val approxStreamTokens = remember(streamingText, streamingReasoning, session?.usage?.totalTokens) {
        val live = (streamingText.length + streamingReasoning.length) / 4
        if (isRunning && live > 0) live else (session?.usage?.totalTokens ?: 0)
    }
    val liveTps = if (elapsedStreamMs > 0L) (approxStreamTokens * 1000f) / elapsedStreamMs else 0f
    val matchingSlash = remember(prompt) {
        if (prompt.startsWith("/") && !prompt.contains(' ')) {
            slashCommands.filter { it.first.startsWith(prompt.lowercase()) }
        } else emptyList()
    }

    LaunchedEffect(messages.size, streamingText.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    if (pendingCommand != null) {
        AlertDialog(
            onDismissRequest = { onCommandResponse(false) },
            title = { Text("Confirm Command Execution") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "The agent wants to run this whitelisted command inside the Android app sandbox:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Surface(
                        color = ext.codeSurface,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = pendingCommand.commandLine,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    Text(
                        "Sandbox limit: cannot access other apps' data or root utilities.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.warning
                    )
                }
            },
            confirmButton = {
                Button(onClick = { onCommandResponse(true) }, modifier = Modifier.testTag("confirm_cmd_allow")) {
                    Text("Run")
                }
            },
            dismissButton = {
                TextButton(onClick = { onCommandResponse(false) }, modifier = Modifier.testTag("confirm_cmd_deny")) {
                    Text("Deny")
                }
            }
        )
    }

    if (showLimitsDialog && session != null) {
        LimitsDialog(
            current = session.limits,
            onDismiss = { showLimitsDialog = false },
            onSave = { onUpdateLimits(it); showLimitsDialog = false }
        )
    }

    if (showAttachDialog) {
        val filesOnly = workspaceFiles.filter { !it.isDirectory }
        AlertDialog(
            onDismissRequest = { showAttachDialog = false },
            title = { Text("Attach @file Context") },
            text = {
                LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(filesOnly, key = { it.relativePath }) { f ->
                        val picked = f.relativePath in attachedFiles
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    attachedFiles = if (picked) attachedFiles - f.relativePath else (attachedFiles + f.relativePath).take(6)
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (picked) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(f.relativePath, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAttachDialog = false }) { Text("Done") } }
        )
    }

    if (showCheckpointDialog && session != null) {
        var label by remember { mutableStateOf("") }
        val sessionCps = checkpoints.filter { it.sessionId == session.id }
        AlertDialog(
            onDismissRequest = { showCheckpointDialog = false },
            title = { Text("Session Checkpoints") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label (optional)") }, singleLine = true, modifier = Modifier.weight(1f))
                        Button(onClick = { onSaveCheckpoint(label); label = "" }) { Text("Save") }
                    }
                    if (sessionCps.isEmpty()) {
                        Text("No checkpoints saved for this task yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        sessionCps.reversed().forEach { cp ->
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(cp.label, style = MaterialTheme.typography.labelLarge)
                                        Text("${cp.messageCount} messages", style = MaterialTheme.typography.labelSmall)
                                    }
                                    TextButton(onClick = { onRestoreCheckpoint(cp); showCheckpointDialog = false }) {
                                        Text("Rewind")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCheckpointDialog = false }) { Text("Close") } }
        )
    }

    fun dispatchInput(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        when (text.lowercase()) {
            "/review" -> { onOpenReview(); prompt = ""; return }
            "/diff", "/git" -> { onOpenGit(); prompt = ""; return }
            "/symbols", "/grep" -> { onOpenFiles(); prompt = ""; return }
            "/stream" -> { onOpenStream(); prompt = ""; return }
            "/notes" -> { onOpenRules(); prompt = ""; return }
            "/council" -> { mode = 1; prompt = ""; return }
            "/arena" -> { mode = 2; prompt = ""; return }
            "/undo" -> { onUndoLast(); prompt = ""; return }
            "/clear" -> { onClearMessages(); prompt = ""; return }
            "/help" -> {
                onSendPrompt("List the slash commands available in Nexus Code: " + slashCommands.joinToString(", ") { it.first })
                prompt = ""
                return
            }
        }
        val finalPrompt = buildString {
            if (attachedFiles.isNotEmpty()) {
                appendLine("Focus on these workspace files first: ${attachedFiles.joinToString(", ") { "@$it" }}")
                appendLine()
            }
            if (text.startsWith("/plan")) {
                appendLine("Start by inspecting the workspace and calling update_plan with a clear step-by-step plan before proposing edits.")
                append(text.removePrefix("/plan").trim())
            } else {
                append(text)
            }
        }.trim()

        when (mode) {
            1 -> onRunCouncil(architectId, coderId, finalPrompt)
            2 -> onRunArena(arenaSelected.toList(), finalPrompt)
            else -> onSendPrompt(finalPrompt)
        }
        prompt = ""
        attachedFiles = emptyList()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header strip: mode selector + status + checkpoints + limits
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                        FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Agent") }, modifier = Modifier.testTag("task_mode_agent"))
                        FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Council") }, modifier = Modifier.testTag("task_mode_council"))
                        FilterChip(selected = mode == 2, onClick = { mode = 2 }, label = { Text("Arena") }, modifier = Modifier.testTag("task_mode_arena"))
                    }
                    if (session != null) {
                        Box {
                            IconButton(onClick = { showTaskMenu = true }, modifier = Modifier.testTag("task_overflow_menu")) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Task options")
                            }
                            DropdownMenu(expanded = showTaskMenu, onDismissRequest = { showTaskMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Checkpoints") },
                                    leadingIcon = { Icon(Icons.Outlined.BookmarkAdd, contentDescription = null) },
                                    onClick = { showTaskMenu = false; showCheckpointDialog = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("Task Limits") },
                                    leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                                    onClick = { showTaskMenu = false; showLimitsDialog = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("Live Agent & FS Stream") },
                                    leadingIcon = { Icon(Icons.Outlined.Terminal, contentDescription = null) },
                                    onClick = { showTaskMenu = false; onOpenStream() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Session Analytics") },
                                    leadingIcon = { Icon(Icons.Outlined.Analytics, contentDescription = null) },
                                    onClick = { showTaskMenu = false; onOpenAnalytics() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Clear Messages") },
                                    leadingIcon = { Icon(Icons.Outlined.DeleteSweep, contentDescription = null) },
                                    onClick = { showTaskMenu = false; onClearMessages() }
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (session != null) {
                        val estSessionCost = BudgetThresholdEvaluator.estimateSessionCostUsd(session, activeProvider, pricingRates)
                        val costWarn = budgetConfig.enabled && budgetConfig.taskWarnCostUsd > 0.0 && estSessionCost >= budgetConfig.taskWarnCostUsd
                        StatusBadge(session.status)
                        Text(
                            text = "Step ${session.stepCount}/${session.limits.maxSteps} • ${session.usage.totalTokens} tok • ${SessionAnalyticsCalculator.formatUsd(estSessionCost)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (costWarn) ext.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (session != null) {
                    val budget = session.limits.maxTokens.coerceAtLeast(1)
                    val usedRatio = (session.usage.totalTokens.toFloat() / budget).coerceIn(0f, 1f)
                    val pct = (usedRatio * 100f).toInt()
                    val gaugeColor = when {
                        usedRatio >= 0.85f -> ext.danger
                        usedRatio >= 0.60f -> ext.warning
                        else -> ext.success
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().testTag("task_context_gauge"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "CTX",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LinearProgressIndicator(
                            progress = { usedRatio },
                            color = gaugeColor,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f).height(5.dp)
                        )
                        Text(
                            text = "$pct% (${session.usage.totalTokens}/${budget})",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = gaugeColor
                        )
                    }
                }
                if (isRunning || elapsedStreamMs > 0L) {
                    StreamingTelemetryHud(
                        elapsedMs = elapsedStreamMs,
                        tokenCount = approxStreamTokens,
                        tokensPerSec = liveTps,
                        isStreaming = isRunning,
                        ttftMs = ttftMs
                    )
                }
                if (telemetryState.totalRequests > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("task_multi_provider_telemetry_strip"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = if (telemetryState.totalActiveCalls > 0) ext.successContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .border(0.5.dp, if (telemetryState.totalActiveCalls > 0) ext.success.copy(alpha = 0.45f) else ext.borderSubtle, RoundedCornerShape(8.dp))
                                .clickable { onOpenAnalytics() }
                        ) {
                            Text(
                                text = (if (telemetryState.totalActiveCalls > 0) "LIVE ${telemetryState.totalActiveCalls} • " else "ENDPOINTS • ") +
                                    "${SessionAnalyticsCalculator.formatCompactTokens(telemetryState.totalSessionTokens)} tok • ${SessionAnalyticsCalculator.formatUsd(telemetryState.totalSessionCostUsd)}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (telemetryState.totalActiveCalls > 0) ext.success else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        telemetryState.endpointSummaries.take(4).forEach { ep ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .border(0.5.dp, if (ep.activeCallCount > 0) ext.success.copy(alpha = 0.45f) else ext.borderSubtle, RoundedCornerShape(8.dp))
                                    .clickable { onOpenAnalytics() }
                            ) {
                                Text(
                                    text = "${ep.providerName}: ${SessionAnalyticsCalculator.formatCompactTokens(ep.totalTokens)} • ${SessionAnalyticsCalculator.formatUsd(ep.estimatedCostUsd)}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = if (ep.activeCallCount > 0) ext.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
                when (mode) {
                    0 -> FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box {
                            OutlinedButton(onClick = { showProviderMenu = true }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                Text(
                                    activeProvider?.let { "${it.displayName} • ${it.modelName}" } ?: "No Provider",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            DropdownMenu(expanded = showProviderMenu, onDismissRequest = { showProviderMenu = false }) {
                                providers.forEach { p ->
                                    DropdownMenuItem(
                                        text = { Text("${p.displayName} (${p.modelName})") },
                                        onClick = {
                                            onSwitchProvider(p.id)
                                            showProviderMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        if (session != null) {
                            Box {
                                OutlinedButton(onClick = { showModeMenu = true }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                    Text(session.approvalMode.displayName, style = MaterialTheme.typography.labelSmall)
                                }
                                DropdownMenu(expanded = showModeMenu, onDismissRequest = { showModeMenu = false }) {
                                    ApprovalMode.entries.forEach { m ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(m.displayName, style = MaterialTheme.typography.labelLarge)
                                                    Text(m.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            },
                                            onClick = {
                                                onChangeApprovalMode(m)
                                                showModeMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        Box {
                            OutlinedButton(
                                onClick = { showPersonaMenu = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("task_persona_pill")
                            ) {
                                Text(
                                    activePersona.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            DropdownMenu(expanded = showPersonaMenu, onDismissRequest = { showPersonaMenu = false }) {
                                PromptTemplates.personas.forEach { persona ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(persona.name, style = MaterialTheme.typography.labelLarge, fontWeight = if (persona.id == activePersonaId) FontWeight.Bold else FontWeight.Normal)
                                                Text(persona.roleHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        },
                                        onClick = {
                                            onSelectPersona(persona.id)
                                            showPersonaMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                    1 -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Architect drafts plan, then Coder executes against workspace tools:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            providers.forEach { p ->
                                FilterChip(
                                    selected = architectId == p.id,
                                    onClick = { architectId = p.id },
                                    label = { Text("Arch: ${p.displayName}", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            providers.forEach { p ->
                                FilterChip(
                                    selected = coderId == p.id,
                                    onClick = { coderId = p.id },
                                    label = { Text("Coder: ${p.displayName}", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                    2 -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Select providers to run in parallel and compare side-by-side:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            providers.forEach { p ->
                                val sel = p.id in arenaSelected
                                FilterChip(
                                    selected = sel,
                                    onClick = { arenaSelected = if (sel) arenaSelected - p.id else arenaSelected + p.id },
                                    label = { Text(p.displayName, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Plan checklist
        if (session != null && session.planSteps.isNotEmpty() && mode != 2) {
            val done = session.planSteps.count { it.completed }
            val total = session.planSteps.size
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Plan ($done/$total)", style = MaterialTheme.typography.labelLarge)
                    LinearProgressIndicator(progress = { done.toFloat() / total.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth().height(4.dp))
                    session.planSteps.forEach { step ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                if (step.completed) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                contentDescription = if (step.completed) "Completed" else "Pending",
                                tint = if (step.completed) ext.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(step.title, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        if (session?.status == SessionStatus.INTERRUPTED || session?.status == SessionStatus.STOPPED || session?.status == SessionStatus.ERROR) {
            Surface(color = ext.warningContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(session.lastError ?: "Task ${session.status.name.lowercase()}.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    FilledTonalButton(onClick = onResume, modifier = Modifier.testTag("task_resume_button")) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Resume")
                    }
                }
            }
        }

        if (pendingReviewCount > 0) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "$pendingReviewCount proposed change(s) waiting for review.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = onOpenReview, modifier = Modifier.testTag("task_open_review_button")) {
                        Text("Review")
                    }
                }
            }
        }

        // Main Body: Arena results OR Transcript timeline
        if (mode == 2) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isRunningArena) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Running parallel comparison across selected providers…", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (arenaResults.isNotEmpty()) {
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Arena Comparison (${arenaResults.size})", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = onClearArena) { Text("Clear") }
                        }
                    }
                    items(arenaResults, key = { it.provider.id }) { res ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${res.provider.displayName} • ${res.provider.modelName}", style = MaterialTheme.typography.titleSmall)
                                        Text("${res.latencyMs} ms • ${res.usage.totalTokens} tok", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (res.error == null) {
                                        FilledTonalButton(onClick = { onAdoptArena(res); mode = 0 }) {
                                            Text("Adopt")
                                        }
                                    }
                                }
                                if (res.reasoningText.isNotBlank()) {
                                    CollapsibleReasoningCard(res.reasoningText)
                                }
                                Text(
                                    text = res.error?.let { "Error: $it" } ?: res.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (res.error != null) ext.danger else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                } else if (!isRunningArena) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Multi-Provider Arena", style = MaterialTheme.typography.headlineSmall)
                            Text(
                                "Send one coding prompt to multiple configured providers at once, compare speed, tokens, and answers, then adopt the winner into your session.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            val sessionPending = remember(pendingChanges, session?.id) {
                val sid = session?.id
                if (sid == null) pendingChanges else pendingChanges.filter { it.sessionId == sid }.ifEmpty { pendingChanges }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (summaries.isNotEmpty()) {
                    item {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Context compacted ${summaries.size} time(s) (${summaries.sumOf { it.summarizedMessageCount }} older turns summarized).",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                if (messages.isEmpty() && streamingText.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Describe your coding task", style = MaterialTheme.typography.headlineSmall)
                            Text(
                                "Type / for slash commands, tap @ to attach workspace files, or pick a template:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PromptTemplates.quickTaskTemplates.forEach { (label, template) ->
                                    OutlinedButton(onClick = { prompt = template }) {
                                        Text(label, style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    }
                }

                items(messages, key = { it.id }) { msg ->
                    MessageTimelineItem(msg)
                }

                if (streamingReasoning.isNotBlank() || streamingText.isNotBlank()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (streamingReasoning.isNotBlank()) {
                                CollapsibleReasoningCard(streamingReasoning, initiallyExpanded = true, isStreaming = isRunning)
                            }
                            if (streamingText.isNotBlank()) {
                                Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(streamingText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
                                }
                            }
                        }
                    }
                }

                if (sessionPending.isNotEmpty()) {
                    items(sessionPending, key = { "inline_diff_${it.id}" }) { change ->
                        InlineTaskDiffCard(
                            change = change,
                            onApprove = { onApproveChange(change) },
                            onReject = { onRejectChange(change) },
                            onOpenReview = onOpenReview
                        )
                    }
                }

                val ask = session?.pendingAskUser
                if (ask != null) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = ext.warningContainer), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Agent asks:", style = MaterialTheme.typography.labelLarge, color = ext.warning)
                                Text(ask.question, style = MaterialTheme.typography.bodyMedium)
                                if (ask.options.isNotEmpty()) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ask.options.forEach { opt ->
                                            Button(onClick = { onSendPrompt(opt) }) { Text(opt) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Slash command autocomplete popover
        if (matchingSlash.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle)
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    matchingSlash.take(6).forEach { (cmd, desc) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    triggerHaptic(AppHapticTrigger.CODE_COMPLETION)
                                    if (cmd in setOf("/plan")) prompt = "$cmd "
                                    else dispatchInput(cmd)
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(cmd, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Attached @file chips + Composer bar
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (attachedFiles.isNotEmpty()) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        attachedFiles.forEach { f ->
                            InputChip(
                                selected = true,
                                onClick = { attachedFiles = attachedFiles - f },
                                label = { Text("@${f.substringAfterLast('/')}", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall) },
                                trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = "Remove $f", modifier = Modifier.size(14.dp)) }
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = { showAttachDialog = true }, modifier = Modifier.testTag("task_attach_file_button")) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = "Attach workspace files")
                    }
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        placeholder = {
                            Text(
                                when (mode) {
                                    1 -> "Goal for Architect → Coder Council…"
                                    2 -> "Prompt to compare in Arena…"
                                    else -> "Task or /command…"
                                }
                            )
                        },
                        maxLines = 4,
                        modifier = Modifier.weight(1f).testTag("task_prompt_input")
                    )
                    if (isRunning) {
                        Button(
                            onClick = onStop,
                            colors = ButtonDefaults.buttonColors(containerColor = ext.danger),
                            modifier = Modifier.height(52.dp).testTag("task_stop_button")
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = "Stop running task")
                            Spacer(Modifier.width(4.dp))
                            Text("Stop")
                        }
                    } else {
                        Button(
                            onClick = { dispatchInput(prompt) },
                            modifier = Modifier.height(52.dp).testTag("task_send_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send prompt")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageTimelineItem(msg: AgentMessage) {
    val ext = LocalAnvilColors.current
    when (msg.role) {
        MessageRole.USER -> {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
                    modifier = Modifier.fillMaxWidth(0.88f)
                ) {
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
        MessageRole.ASSISTANT -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (msg.reasoningText.isNotBlank()) {
                    CollapsibleReasoningCard(msg.reasoningText)
                }
                if (msg.text.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                            if (msg.usage.totalTokens > 0) {
                                Text(
                                    "${msg.usage.inputTokens} in / ${msg.usage.outputTokens} out tok",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
        MessageRole.TOOL -> {
            val rec = msg.toolCalls.firstOrNull()
            if (rec != null) ToolCallCard(rec)
        }
        MessageRole.SYSTEM -> {
            Surface(color = ext.reasoningContainer.copy(alpha = 0.4f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Text(msg.text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(10.dp))
            }
        }
    }
}

@Composable
private fun ToolCallCard(call: ToolCallRecord) {
    val ext = LocalAnvilColors.current
    var expanded by remember { mutableStateOf(false) }
    val statusColor = if (call.isError) ext.danger else ext.success

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (call.isError) ext.danger.copy(alpha = 0.5f) else ext.borderSubtle, RoundedCornerShape(12.dp))
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Build, contentDescription = null, tint = statusColor, modifier = Modifier.size(16.dp))
                Text(
                    call.name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text("${call.durationMs}ms", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse tool call" else "Expand tool call",
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ext.codeSurface)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Input", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(call.argumentsJson, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp)
                    if (call.resultOutput.isNotBlank()) {
                        Text("Output (${call.approvalState.name})", style = MaterialTheme.typography.labelSmall, color = statusColor)
                        Text(call.resultOutput.take(2500), fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LimitsDialog(
    current: TaskLimits,
    onDismiss: () -> Unit,
    onSave: (TaskLimits) -> Unit
) {
    var steps by remember { mutableStateOf(current.maxSteps.toString()) }
    var tokens by remember { mutableStateOf(current.maxTokens.toString()) }
    var minutes by remember { mutableStateOf(current.maxWallClockMinutes.toString()) }
    var errors by remember { mutableStateOf(current.maxConsecutiveErrors.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Task Limits") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = steps, onValueChange = { steps = it.filter(Char::isDigit) }, label = { Text("Max steps") })
                OutlinedTextField(value = tokens, onValueChange = { tokens = it.filter(Char::isDigit) }, label = { Text("Max tokens") })
                OutlinedTextField(value = minutes, onValueChange = { minutes = it.filter(Char::isDigit) }, label = { Text("Max wall-clock minutes") })
                OutlinedTextField(value = errors, onValueChange = { errors = it.filter(Char::isDigit) }, label = { Text("Max consecutive tool errors") })
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    TaskLimits(
                        maxSteps = steps.toIntOrNull()?.coerceIn(5, 300) ?: 60,
                        maxTokens = tokens.toIntOrNull()?.coerceIn(5_000, 2_000_000) ?: 200_000,
                        maxWallClockMinutes = minutes.toIntOrNull()?.coerceIn(1, 120) ?: 20,
                        maxConsecutiveErrors = errors.toIntOrNull()?.coerceIn(1, 20) ?: 5
                    )
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineTaskDiffCard(
    change: ProposedChange,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onOpenReview: () -> Unit
) {
    val ext = LocalAnvilColors.current
    var expanded by remember(change.id) { mutableStateOf(true) }
    var confirmDelete by remember(change.id) { mutableStateOf(false) }
    val diffSummary = remember(change.unifiedDiff, change.hunks, change.id) {
        DiffSummaryCalculator.fromProposedChanges(listOf(change))
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Confirm File Delete") },
            text = { Text("Move '${change.relativePath}' to workspace trash? This can be undone from Change Journal or Files Trash.") },
            confirmButton = {
                Button(
                    onClick = { confirmDelete = false; onApprove() },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .testTag("task_inline_diff_${change.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = change.changeType.name,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = change.relativePath,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "+${diffSummary.totalAdded} / -${diffSummary.totalRemoved} • ${change.description.take(48)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse inline diff" else "Expand inline diff"
                    )
                }
            }
            if (!change.validationWarning.isNullOrBlank()) {
                Text(change.validationWarning, style = MaterialTheme.typography.labelSmall, color = ext.danger)
            }
            if (change.staleDiskWarning) {
                Text("Warning: File changed on disk after agent read it.", style = MaterialTheme.typography.labelSmall, color = ext.warning)
            }
            AnimatedVisibility(visible = expanded) {
                val previewLines = remember(change.unifiedDiff) {
                    change.unifiedDiff.lines().take(28).joinToString("\n")
                }
                SyntaxHighlightedDiffBlock(
                    diffText = previewLines.ifBlank { change.unifiedDiff }
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = {
                        if (change.changeType == ChangeType.DELETE_FILE) confirmDelete = true else onApprove()
                    },
                    modifier = Modifier.testTag("inline_diff_approve_${change.id}")
                ) { Text("Apply") }
                OutlinedButton(
                    onClick = onReject,
                    modifier = Modifier.testTag("inline_diff_reject_${change.id}")
                ) { Text("Reject") }
                TextButton(
                    onClick = onOpenReview,
                    modifier = Modifier.testTag("inline_diff_inspect_${change.id}")
                ) { Text("Inspect Split") }
            }
        }
    }
}

