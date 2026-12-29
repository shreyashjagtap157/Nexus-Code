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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.AgentMessage
import com.example.core.model.JournalEntry
import com.example.core.model.ProposedChange
import com.example.core.model.SessionStatus
import com.example.core.model.TaskSession
import com.example.core.tools.AgentStreamCategory
import com.example.core.tools.AgentStreamLine
import com.example.core.tools.AgentStreamMonitor
import com.example.ui.PendingCommandPrompt
import com.example.ui.TerminalCommandEntry
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class StreamFilter(val label: String) {
    ALL("All"),
    STEPS("Steps"),
    TOOLS("Tools"),
    FS("FS Mods")
}

private val ansiRegex = Regex("\u001B\\[([0-9;]*)m")

fun parseAnsiToAnnotatedString(raw: String, isDark: Boolean): AnnotatedString {
    if (!raw.contains('\u001B')) return AnnotatedString(raw)
    return buildAnnotatedString {
        var currentColor: Color? = null
        var currentBg: Color? = null
        var bold = false
        var underline = false
        var lastIndex = 0

        fun colorForCode(code: Int, bright: Boolean): Color? = when (code) {
            0 -> if (isDark) Color(0xFF475569) else Color(0xFF1E293B)
            1 -> if (bright) Color(0xFFF87171) else Color(0xFFEF4444)
            2 -> if (bright) Color(0xFF4ADE80) else Color(0xFF22C55E)
            3 -> if (bright) Color(0xFFFACC15) else Color(0xFFEAB308)
            4 -> if (bright) Color(0xFF60A5FA) else Color(0xFF3B82F6)
            5 -> if (bright) Color(0xFFC084FC) else Color(0xFFA855F7)
            6 -> if (bright) Color(0xFF22D3EE) else Color(0xFF06B6D4)
            7 -> if (isDark) Color(0xFFE2E8F0) else Color(0xFF0F172A)
            else -> null
        }

        ansiRegex.findAll(raw).forEach { m ->
            if (m.range.first > lastIndex) {
                val segment = raw.substring(lastIndex, m.range.first)
                val start = length
                append(segment)
                if (currentColor != null || currentBg != null || bold || underline) {
                    addStyle(
                        SpanStyle(
                            color = currentColor ?: Color.Unspecified,
                            background = currentBg ?: Color.Unspecified,
                            fontWeight = if (bold) FontWeight.Bold else null,
                            textDecoration = if (underline) TextDecoration.Underline else null
                        ),
                        start,
                        length
                    )
                }
            }
            val codes = m.groupValues[1]
                .split(';')
                .mapNotNull { it.toIntOrNull() }
                .ifEmpty { listOf(0) }
            for (c in codes) {
                when (c) {
                    0 -> {
                        currentColor = null
                        currentBg = null
                        bold = false
                        underline = false
                    }
                    1 -> bold = true
                    4 -> underline = true
                    22 -> bold = false
                    24 -> underline = false
                    39 -> currentColor = null
                    49 -> currentBg = null
                    in 30..37 -> currentColor = colorForCode(c - 30, bright = false)
                    in 90..97 -> currentColor = colorForCode(c - 90, bright = true)
                    in 40..47 -> currentBg = colorForCode(c - 40, bright = false)?.copy(alpha = 0.25f)
                    in 100..107 -> currentBg = colorForCode(c - 100, bright = true)?.copy(alpha = 0.25f)
                }
            }
            lastIndex = m.range.last + 1
        }
        if (lastIndex < raw.length) {
            val start = length
            append(raw.substring(lastIndex))
            if (currentColor != null || currentBg != null || bold || underline) {
                addStyle(
                    SpanStyle(
                        color = currentColor ?: Color.Unspecified,
                        background = currentBg ?: Color.Unspecified,
                        fontWeight = if (bold) FontWeight.Bold else null,
                        textDecoration = if (underline) TextDecoration.Underline else null
                    ),
                    start,
                    length
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalDrawer(
    workspaceName: String,
    cwdRelative: String = "",
    allowedCommands: Set<String>,
    history: List<TerminalCommandEntry>,
    isRunning: Boolean,
    activeCommand: String? = null,
    streamingOutput: String = "",
    pendingCommand: PendingCommandPrompt? = null,
    activeSession: TaskSession? = null,
    activeMessages: List<AgentMessage> = emptyList(),
    pendingChanges: List<ProposedChange> = emptyList(),
    journalEntries: List<JournalEntry> = emptyList(),
    streamingText: String = "",
    streamingReasoning: String = "",
    onOpenFile: (String) -> Unit = {},
    onExpandFullView: () -> Unit = {},
    onRunCommand: (String) -> Unit,
    onStopCommand: () -> Unit = {},
    onApproveCommand: (Boolean) -> Unit = {},
    onWhitelistAndApproveCommand: () -> Unit = {},
    onClearHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalAnvilColors.current
    val copyToClipboard = rememberCopyToClipboard()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var input by remember { mutableStateOf("") }
    var historyCursor by remember { mutableIntStateOf(-1) }

    val streamLines = remember(
        activeSession,
        activeMessages,
        pendingChanges,
        journalEntries,
        streamingText,
        streamingReasoning
    ) {
        AgentStreamMonitor.buildStream(
            session = activeSession,
            messages = activeMessages,
            pendingChanges = pendingChanges,
            journalEntries = journalEntries,
            streamingText = streamingText,
            streamingReasoning = streamingReasoning
        )
    }
    val agentRunning = activeSession?.status == SessionStatus.RUNNING
    var selectedTab by remember {
        mutableIntStateOf(if (isRunning || pendingCommand != null || (history.isNotEmpty() && !agentRunning)) 1 else if (agentRunning || streamLines.isNotEmpty()) 0 else 1)
    }
    var streamFilter by remember { mutableStateOf(StreamFilter.ALL) }
    val streamListState = rememberLazyListState()
    val shellListState = rememberLazyListState()

    val filteredStream = remember(streamLines, streamFilter) {
        when (streamFilter) {
            StreamFilter.ALL -> streamLines
            StreamFilter.STEPS -> streamLines.filter { it.category == AgentStreamCategory.STEP || it.category == AgentStreamCategory.REASONING }
            StreamFilter.TOOLS -> streamLines.filter { it.category == AgentStreamCategory.TOOL || it.category == AgentStreamCategory.ERROR }
            StreamFilter.FS -> streamLines.filter { it.category == AgentStreamCategory.FS_PROPOSED || it.category == AgentStreamCategory.FS_APPLIED }
        }
    }

    LaunchedEffect(filteredStream.size, selectedTab) {
        if (selectedTab == 0 && filteredStream.isNotEmpty()) {
            streamListState.animateScrollToItem(filteredStream.lastIndex)
        }
    }
    LaunchedEffect(history.size, streamingOutput, isRunning) {
        if (selectedTab == 1 && (history.isNotEmpty() || isRunning)) {
            val totalItems = history.size + (if (isRunning) 1 else 0)
            if (totalItems > 0) shellListState.animateScrollToItem(totalItems - 1)
        }
    }

    fun submitInput() {
        val cmd = input.trim()
        if (cmd.isNotEmpty()) {
            onRunCommand(cmd)
            input = ""
            historyCursor = -1
        }
    }

    val cwdLabel = if (cwdRelative.isBlank()) workspaceName else "$workspaceName/$cwdRelative"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .padding(horizontal = 14.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(
                    Icons.Outlined.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Interactive Terminal & Agent Stream", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (agentRunning || isRunning) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(ext.success)
                            )
                        }
                    }
                    Text(
                        "cwd: $cwdLabel",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selectedTab == 0) {
                    IconButton(
                        onClick = onExpandFullView,
                        modifier = Modifier.testTag("terminal_expand_stream")
                    ) {
                        Icon(Icons.Rounded.OpenInFull, contentDescription = "Open dedicated stream view")
                    }
                    IconButton(
                        onClick = {
                            val dump = filteredStream.joinToString("\n") { line ->
                                "[${line.tag}] ${line.title}" + if (line.detail.isNotBlank()) " — ${line.detail}" else ""
                            }
                            copyToClipboard(dump, "Agent stream log")
                        },
                        enabled = filteredStream.isNotEmpty(),
                        modifier = Modifier.testTag("terminal_copy_stream")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy agent stream")
                    }
                } else {
                    if (isRunning) {
                        IconButton(
                            onClick = onStopCommand,
                            modifier = Modifier.testTag("terminal_stop_button")
                        ) {
                            Icon(Icons.Outlined.StopCircle, contentDescription = "Stop running process (Ctrl+C)", tint = ext.danger)
                        }
                    }
                    IconButton(onClick = onClearHistory, enabled = history.isNotEmpty(), modifier = Modifier.testTag("terminal_clear")) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear terminal history")
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close terminal")
                }
            }

            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = {
                        Text(
                            if (agentRunning) "Agent Stream • LIVE (${streamLines.size})"
                            else "Agent & FS (${streamLines.size})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("terminal_tab_stream")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        Text(
                            if (isRunning) "Terminal • RUNNING" else "Terminal Shell (${history.size})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("terminal_tab_shell")
                )
            }

            if (selectedTab == 0) {
                if (activeSession != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, ext.borderSubtle, RoundedCornerShape(10.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                activeSession.status.name,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (agentRunning) ext.success else MaterialTheme.colorScheme.primary
                            )
                            Text(
                                activeSession.title,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "Step ${activeSession.stepCount}/${activeSession.limits.maxSteps} • ${activeSession.usage.totalTokens} tok",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StreamFilter.entries.forEach { f ->
                        FilterChip(
                            selected = streamFilter == f,
                            onClick = { streamFilter = f },
                            label = { Text(f.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("stream_filter_${f.name.lowercase(Locale.ROOT)}")
                        )
                    }
                }

                LazyColumn(
                    state = streamListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 180.dp, max = 380.dp)
                        .background(ext.codeSurface, RoundedCornerShape(12.dp))
                        .border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                        .testTag("agent_stream_list"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (filteredStream.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "Start or resume an autonomous task to stream steps, tool calls, and file modifications live.",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(filteredStream, key = { it.id }) { line ->
                            AgentStreamRow(
                                line = line,
                                onOpenFile = onOpenFile
                            )
                        }
                    }
                }
            } else {
                // Inline confirmation prompt for shell / Gradle execution
                pendingCommand?.let { prompt ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .testTag("terminal_inline_confirm_card")
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (prompt.canWhitelist) "Confirm & Whitelist Sandbox Command" else "Confirm Sandbox Command",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "$ ${prompt.commandLine}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                "Runs inside the app's Android process sandbox; cannot access other apps' data.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                            ) {
                                TextButton(onClick = { onApproveCommand(false) }) {
                                    Text("Cancel")
                                }
                                if (prompt.canWhitelist) {
                                    FilledTonalButton(onClick = onWhitelistAndApproveCommand) {
                                        Text("Whitelist '${prompt.executableKey}' & Run")
                                    }
                                } else {
                                    Button(onClick = { onApproveCommand(true) }) {
                                        Text("Run Command")
                                    }
                                }
                            }
                        }
                    }
                }

                // Honest Android sandbox notice
                Surface(
                    color = ext.warningContainer.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ext.warning.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ext.warning, modifier = Modifier.size(16.dp))
                        Text(
                            text = if (allowedCommands.isEmpty())
                                "Sandbox ready: type `help`, `cd`, `pwd`, `./gradlew`, or enable binaries in Settings."
                            else
                                "Allowed = ${allowedCommands.sorted().joinToString(", ")} • Built-ins: cd, pwd, clear, which, help",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = false,
                            onClick = { onDismiss(); onOpenSettings() },
                            label = { Text("Settings") }
                        )
                    }
                }

                // Interactive Shell Console (History + Live Stream)
                LazyColumn(
                    state = shellListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 140.dp, max = 310.dp)
                        .background(ext.codeSurface, RoundedCornerShape(12.dp))
                        .border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                        .testTag("terminal_output_list"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (history.isEmpty() && !isRunning) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "Interactive ANSI terminal ready. Type `help` or run `./gradlew tasks`, `ls -la`, `sh`.",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    items(history, key = { it.id }) { entry ->
                        val ok = entry.exitCode == 0 && !entry.timedOut
                        val ansiText = remember(entry.output, ext.isDark) {
                            parseAnsiToAnnotatedString(entry.output, ext.isDark)
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, ext.borderSubtle, RoundedCornerShape(10.dp))
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(
                                        color = if (ok) ext.successContainer else ext.dangerContainer,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                entry.timedOut -> "TIMEOUT"
                                                ok -> "0 OK"
                                                else -> "EXIT ${entry.exitCode}"
                                            },
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (ok) ext.success else ext.danger,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = "${entry.cwd} $ ${entry.commandLine}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${entry.durationMs}ms",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = ansiText,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                )
                                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                    IconButton(onClick = { copyToClipboard(entry.output, "Terminal output") }) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy output", modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { input = entry.commandLine; onRunCommand(entry.commandLine) }) {
                                        Icon(Icons.Outlined.Replay, contentDescription = "Re-run command", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                    if (isRunning) {
                        item(key = "live_streaming_terminal_item") {
                            val liveAnsi = remember(streamingOutput, ext.isDark) {
                                parseAnsiToAnnotatedString(streamingOutput.ifBlank { "Executing…" }, ext.isDark)
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        Text(
                                            text = "$ ${activeCommand.orEmpty()}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedButton(
                                            onClick = onStopCommand,
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.danger),
                                            modifier = Modifier.height(36.dp)
                                        ) {
                                            Text("Ctrl+C", fontSize = 11.sp)
                                        }
                                    }
                                    Text(
                                        text = liveAnsi,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick Command Presets (Gradle + Shell)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "./gradlew assembleDebug",
                        "./gradlew test",
                        "./gradlew tasks",
                        "ls -la",
                        "pwd",
                        "help",
                        "clear"
                    ).forEach { snippet ->
                        FilterChip(
                            selected = false,
                            onClick = { input = snippet },
                            label = { Text(snippet, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp) }
                        )
                    }
                    allowedCommands.sorted().forEach { cmd ->
                        val snippet = when (cmd) {
                            "ls", "gradlew", "gradle", "pwd" -> null
                            "git" -> "git status"
                            "echo" -> "echo ready"
                            else -> "$cmd --version"
                        }
                        if (snippet != null) {
                            FilterChip(
                                selected = false,
                                onClick = { input = snippet },
                                label = { Text(snippet, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                HorizontalDivider()

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = {
                            input = it
                            historyCursor = -1
                        },
                        placeholder = { Text("Enter shell or Gradle command (↑/↓ history)…") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitInput() }),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier
                            .weight(1f)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when {
                                    ev.key == Key.DirectionUp && history.isNotEmpty() -> {
                                        val nextIdx = if (historyCursor == -1) history.lastIndex else (historyCursor - 1).coerceAtLeast(0)
                                        historyCursor = nextIdx
                                        input = history[nextIdx].commandLine
                                        true
                                    }
                                    ev.key == Key.DirectionDown && historyCursor != -1 -> {
                                        if (historyCursor >= history.lastIndex) {
                                            historyCursor = -1
                                            input = ""
                                        } else {
                                            historyCursor++
                                            input = history[historyCursor].commandLine
                                        }
                                        true
                                    }
                                    ev.isCtrlPressed && ev.key == Key.C && isRunning -> {
                                        onStopCommand()
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .testTag("terminal_command_input")
                    )
                    Button(
                        onClick = { submitInput() },
                        enabled = input.isNotBlank() && !isRunning,
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("terminal_run_button")
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Run command")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentStreamRow(
    line: AgentStreamLine,
    onOpenFile: (String) -> Unit
) {
    val ext = LocalAnvilColors.current
    val badgeColor: Color = when (line.category) {
        AgentStreamCategory.STEP -> MaterialTheme.colorScheme.primary
        AgentStreamCategory.TOOL -> ext.success
        AgentStreamCategory.FS_PROPOSED -> ext.warning
        AgentStreamCategory.FS_APPLIED -> MaterialTheme.colorScheme.tertiary
        AgentStreamCategory.REASONING -> ext.reasoning
        AgentStreamCategory.ERROR -> ext.danger
    }
    val timeText = remember(line.timestampMs) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(line.timestampMs))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (line.isLive) 0.9f else 0.55f))
            .border(
                width = if (line.isLive) 1.dp else 0.5.dp,
                color = if (line.isLive) badgeColor.copy(alpha = 0.6f) else ext.borderSubtle.copy(alpha = 0.5f),
                shape = RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                timeText,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                color = badgeColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(5.dp)
            ) {
                Text(
                    line.tag,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            val fp = line.filePath
            if (!fp.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onOpenFile(fp) }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        "Open",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.5.sp,
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline
                    )
                    Icon(
                        Icons.Outlined.OpenInNew,
                        contentDescription = "Open modified file $fp",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
        Text(
            text = line.title,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = if (line.category == AgentStreamCategory.ERROR) ext.danger else MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        if (line.detail.isNotBlank()) {
            Text(
                text = line.detail,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 9.5.sp,
                lineHeight = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
