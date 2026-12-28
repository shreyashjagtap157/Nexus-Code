package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.storage.PathGuard
import com.example.core.tools.TestCaseItem
import com.example.core.tools.TestRunnerEngine
import com.example.core.tools.TestRunnerEvent
import com.example.core.tools.TestStatus
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class RunnerLogEntry(val line: String, val isError: Boolean)

/**
 * Interactive local test runner panel with test discovery, streaming live logs,
 * expandable stack trace inspection with clickable file:line frames, and one-click failure reruns.
 */
@Composable
fun TestRunnerPanel(
    workspaceRoot: File?,
    allowedCommands: Set<String>,
    deviceBinaries: Map<String, String?>,
    isExpanded: Boolean = false,
    showExpandToggle: Boolean = false,
    onToggleExpand: () -> Unit = {},
    onJumpToLocation: (filePath: String, line: Int) -> Unit,
    onAskAgentToFix: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val scope = rememberCoroutineScope()
    val copyToClipboard = rememberCopyToClipboard()
    val logListState = rememberLazyListState()

    val tests = remember { mutableStateListOf<TestCaseItem>() }
    val logs = remember { mutableStateListOf<RunnerLogEntry>() }
    var activeTab by remember { mutableIntStateOf(0) } // 0=Tests, 1=Live Logs
    var filterStatus by remember { mutableStateOf<TestStatus?>(null) }
    var isRunning by remember { mutableStateOf(false) }
    var runJob by remember { mutableStateOf<Job?>(null) }
    var completedCount by remember { mutableIntStateOf(0) }
    var totalTargetCount by remember { mutableIntStateOf(0) }
    var lastElapsedMs by remember { mutableLongStateOf(0L) }
    var expandedTraceId by remember { mutableStateOf<String?>(null) }

    fun discover() {
        scope.launch {
            val discovered = withContext(Dispatchers.IO) {
                val guard = workspaceRoot?.takeIf { it.exists() }?.let { PathGuard(it) }
                TestRunnerEngine.discoverWorkspaceTests(workspaceRoot, guard)
            }
            tests.clear()
            tests.addAll(discovered)
        }
    }

    LaunchedEffect(workspaceRoot) { discover() }

    LaunchedEffect(logs.size) {
        if (activeTab == 1 && logs.isNotEmpty()) {
            logListState.animateScrollToItem(logs.lastIndex)
        }
    }

    fun startRun(targets: List<TestCaseItem>, clearLogsFirst: Boolean) {
        if (targets.isEmpty() || isRunning) return
        if (clearLogsFirst) logs.clear()
        isRunning = true
        completedCount = 0
        totalTargetCount = targets.size
        val targetIds = targets.map { it.id }.toSet()
        for (i in tests.indices) {
            if (tests[i].id in targetIds) {
                tests[i] = tests[i].copy(status = TestStatus.IDLE)
            }
        }
        runJob = scope.launch {
            try {
                TestRunnerEngine.runTestsStream(
                    targets = targets,
                    workspaceRoot = workspaceRoot,
                    allowedCommands = allowedCommands,
                    deviceBinaries = deviceBinaries
                ).collect { ev ->
                    when (ev) {
                        is TestRunnerEvent.LogLine -> {
                            if (logs.size >= 600) logs.removeAt(0)
                            logs += RunnerLogEntry(ev.line, ev.isError)
                        }
                        is TestRunnerEvent.TestStarted -> {
                            val idx = tests.indexOfFirst { it.id == ev.testId }
                            if (idx >= 0) tests[idx] = tests[idx].copy(status = TestStatus.RUNNING)
                        }
                        is TestRunnerEvent.TestFinished -> {
                            completedCount++
                            val idx = tests.indexOfFirst { it.id == ev.item.id }
                            if (idx >= 0) tests[idx] = ev.item
                            if (ev.item.status == TestStatus.FAILED && expandedTraceId == null) {
                                expandedTraceId = ev.item.id
                            }
                        }
                        is TestRunnerEvent.SuiteCompleted -> {
                            lastElapsedMs = ev.elapsedMs
                        }
                    }
                }
            } finally {
                isRunning = false
                runJob = null
            }
        }
    }

    val passedCount = tests.count { it.status == TestStatus.PASSED }
    val failedCount = tests.count { it.status == TestStatus.FAILED }
    val skippedCount = tests.count { it.status == TestStatus.SKIPPED }
    val filteredTests = remember(tests.toList(), filterStatus) {
        if (filterStatus == null) tests.toList() else tests.filter { it.status == filterStatus }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        // Header Bar
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Science, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Test Runner", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                SummaryPill("${passedCount}✓", ext.success)
                Spacer(Modifier.width(4.dp))
                SummaryPill("${failedCount}✗", if (failedCount > 0) ext.danger else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
                SummaryPill("${skippedCount}↷", ext.warning)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { discover() }, enabled = !isRunning, modifier = Modifier.testTag("test_runner_refresh")) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Rediscover tests", modifier = Modifier.size(18.dp))
                }
                if (showExpandToggle) {
                    IconButton(onClick = onToggleExpand, modifier = Modifier.testTag("test_runner_toggle_expand")) {
                        Icon(
                            if (isExpanded) Icons.Rounded.UnfoldLess else Icons.Rounded.OpenInFull,
                            contentDescription = if (isExpanded) "Collapse test runner" else "Expand test runner",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.testTag("test_runner_close")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close test runner", modifier = Modifier.size(18.dp))
                }
            }
        }
        HorizontalDivider()

        // Action Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isRunning) {
                Button(
                    onClick = {
                        runJob?.cancel()
                        isRunning = false
                        logs += RunnerLogEntry("[runner] Stopped by user.", true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("test_runner_stop")
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stop")
                }
            } else {
                Button(
                    onClick = { startRun(tests.toList(), clearLogsFirst = true) },
                    enabled = tests.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("test_runner_run_all")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Run All (${tests.size})")
                }
            }
            if (failedCount > 0 && !isRunning) {
                OutlinedButton(
                    onClick = { startRun(tests.filter { it.status == TestStatus.FAILED }, clearLogsFirst = false) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("test_runner_rerun_failed")
                ) {
                    Icon(Icons.Rounded.Replay, contentDescription = null, tint = ext.danger, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Rerun Failed ($failedCount)", color = ext.danger)
                }
            }
            if (lastElapsedMs > 0L && !isRunning) {
                Text(
                    "${lastElapsedMs}ms",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (isRunning && totalTargetCount > 0) {
            LinearProgressIndicator(
                progress = { (completedCount.toFloat() / totalTargetCount.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }

        PrimaryTabRow(selectedTabIndex = activeTab) {
            Tab(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                text = { Text("Tests (${tests.size})") },
                modifier = Modifier.testTag("test_runner_tab_tests")
            )
            Tab(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                text = { Text("Live Logs (${logs.size})") },
                modifier = Modifier.testTag("test_runner_tab_logs")
            )
        }

        if (activeTab == 0) {
            // Status Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = filterStatus == null,
                    onClick = { filterStatus = null },
                    label = { Text("All", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = filterStatus == TestStatus.FAILED,
                    onClick = { filterStatus = if (filterStatus == TestStatus.FAILED) null else TestStatus.FAILED },
                    label = { Text("Failed ($failedCount)", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = filterStatus == TestStatus.PASSED,
                    onClick = { filterStatus = if (filterStatus == TestStatus.PASSED) null else TestStatus.PASSED },
                    label = { Text("Passed ($passedCount)", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = filterStatus == TestStatus.SKIPPED,
                    onClick = { filterStatus = if (filterStatus == TestStatus.SKIPPED) null else TestStatus.SKIPPED },
                    label = { Text("Skipped ($skippedCount)", style = MaterialTheme.typography.labelSmall) }
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (filteredTests.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                            Text(
                                "No tests match this filter.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(filteredTests, key = { it.id }) { item ->
                        TestCaseRowCard(
                            item = item,
                            expanded = expandedTraceId == item.id,
                            isRunnerBusy = isRunning,
                            onToggleExpand = {
                                expandedTraceId = if (expandedTraceId == item.id) null else item.id
                            },
                            onRerun = { startRun(listOf(item), clearLogsFirst = false) },
                            onJumpToFrame = { path, line -> onJumpToLocation(path, line) },
                            onCopy = { text, label -> copyToClipboard(text, label) },
                            onAskAgentToFix = {
                                val prompt = buildString {
                                    appendLine("Fix failing test/check `${item.name}` in `${item.filePath}`:")
                                    appendLine(item.summary)
                                    if (item.stackTrace.isNotBlank()) {
                                        appendLine()
                                        appendLine("Stack trace:")
                                        appendLine(item.stackTrace.take(2500))
                                    }
                                }
                                onAskAgentToFix(prompt)
                            }
                        )
                    }
                }
            }
        } else {
            // Streaming Live Log Console
            Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        "Streaming stdout/stderr",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        copyToClipboard(logs.joinToString("\n") { it.line }, "Test runner logs")
                    }) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy all logs", modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { logs.clear() }) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear logs", modifier = Modifier.size(16.dp))
                    }
                }
                LazyColumn(
                    state = logListState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(ext.codeSurface),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (logs.isEmpty()) {
                        item {
                            Text(
                                "Press Run All to stream live test output here.",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(logs) { entry ->
                            val color = when {
                                entry.isError -> ext.danger
                                entry.line.contains("[syntax]") || entry.line.contains("[schema]") || entry.line.contains("[security]") -> ext.success
                                entry.line.startsWith("$ ") || entry.line.startsWith("[runner]") -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            Text(
                                text = entry.line,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                color = color
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TestCaseRowCard(
    item: TestCaseItem,
    expanded: Boolean,
    isRunnerBusy: Boolean,
    onToggleExpand: () -> Unit,
    onRerun: () -> Unit,
    onJumpToFrame: (String, Int) -> Unit,
    onCopy: (String, String) -> Unit,
    onAskAgentToFix: () -> Unit
) {
    val ext = LocalAnvilColors.current
    val statusColor = when (item.status) {
        TestStatus.PASSED -> ext.success
        TestStatus.FAILED -> ext.danger
        TestStatus.SKIPPED -> ext.warning
        TestStatus.RUNNING -> MaterialTheme.colorScheme.primary
        TestStatus.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    GlassSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        accentBorder = if (item.status == TestStatus.FAILED) ext.danger.copy(alpha = 0.55f) else null,
        onClick = onToggleExpand
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (item.status) {
                TestStatus.RUNNING -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                TestStatus.PASSED -> Icon(Icons.Rounded.CheckCircle, contentDescription = "Passed", tint = statusColor, modifier = Modifier.size(18.dp))
                TestStatus.FAILED -> Icon(Icons.Rounded.ErrorOutline, contentDescription = "Failed", tint = statusColor, modifier = Modifier.size(18.dp))
                TestStatus.SKIPPED -> Icon(Icons.Rounded.SkipNext, contentDescription = "Skipped", tint = statusColor, modifier = Modifier.size(18.dp))
                TestStatus.IDLE -> Icon(Icons.Rounded.RadioButtonUnchecked, contentDescription = "Not run", tint = statusColor, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.name,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SummaryPill(item.kind.badge, MaterialTheme.colorScheme.primary)
                    Text(
                        "${item.suiteName}${if (item.durationMs > 0L) " • ${item.durationMs}ms" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onRerun,
                enabled = !isRunnerBusy,
                modifier = Modifier.testTag("test_rerun_${item.id}")
            ) {
                Icon(
                    Icons.Rounded.Replay,
                    contentDescription = "Rerun ${item.name}",
                    tint = if (item.status == TestStatus.FAILED) ext.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (item.summary.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                item.summary,
                style = MaterialTheme.typography.bodySmall,
                fontSize = 11.sp,
                color = if (item.status == TestStatus.FAILED) ext.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) 8 else 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        AnimatedVisibility(visible = expanded && (item.stackTrace.isNotBlank() || item.hostCommand.isNotBlank())) {
            Column(
                modifier = Modifier.padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (item.stackTrace.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(ext.codeSurface)
                            .border(1.dp, ext.danger.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.BugReport, contentDescription = null, tint = ext.danger, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("STACK TRACE", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = ext.danger, fontWeight = FontWeight.Bold)
                        }
                        val frames = item.stackFrames.ifEmpty { TestRunnerEngine.parseStackFrames(item.stackTrace) }
                        frames.forEach { frame ->
                            val hasLoc = frame.filePath != null && frame.lineNumber != null
                            Text(
                                text = frame.rawLine,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = if (hasLoc) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                textDecoration = if (hasLoc) TextDecoration.Underline else TextDecoration.None,
                                modifier = if (hasLoc) {
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val fp = frame.filePath
                                            val ln = frame.lineNumber
                                            if (fp != null && ln != null) onJumpToFrame(fp, ln)
                                        }
                                        .padding(vertical = 1.dp)
                                } else Modifier
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onCopy(item.stackTrace, "Stack trace") }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy Trace", style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(onClick = onAskAgentToFix, modifier = Modifier.testTag("test_ask_agent_${item.id}")) {
                            Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ask Agent to Fix", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (item.hostCommand.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            item.hostCommand,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onCopy(item.hostCommand, "CLI command") }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy CLI command", modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryPill(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}
