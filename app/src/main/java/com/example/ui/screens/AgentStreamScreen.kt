package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VerticalAlignBottom
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.core.model.AgentMessage
import com.example.core.model.ChangeType
import com.example.core.model.DiffLineKind
import com.example.core.model.JournalEntry
import com.example.core.model.ProposedChange
import com.example.core.model.ProposedChangeStatus
import com.example.core.model.SessionStatus
import com.example.core.model.TaskSession
import com.example.core.tools.AgentStreamCategory
import com.example.core.tools.AgentStreamLine
import com.example.core.tools.AgentStreamMonitor
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.rememberCopyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class StreamViewFilter(val label: String) {
    ALL("All"),
    STEPS("Steps"),
    TOOLS("Tools"),
    FS("FS Mods"),
    THINK("Reasoning"),
    ERRORS("Errors")
}

private data class TouchedFileSummary(
    val path: String,
    val badge: String,
    val colorKey: Int, // 0=staged, 1=applied, 2=undo/delete
    val detail: String,
    val isPending: Boolean
)

/**
 * Dedicated full-screen real-time terminal stream monitor for autonomous agent
 * execution steps, tool calls, streaming output, and file-system modifications.
 */
@Composable
fun AgentStreamScreen(
    workspaceName: String,
    session: TaskSession?,
    messages: List<AgentMessage>,
    pendingChanges: List<ProposedChange>,
    journalEntries: List<JournalEntry>,
    streamingText: String,
    streamingReasoning: String,
    onStopTask: () -> Unit,
    onResumeTask: () -> Unit,
    onOpenFile: (String) -> Unit,
    onOpenReview: () -> Unit,
    onOpenTask: () -> Unit
) {
    val ext = LocalAnvilColors.current
    val copyToClipboard = rememberCopyToClipboard()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(StreamViewFilter.ALL) }
    var followTail by remember { mutableStateOf(true) }
    var expandedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val listState = rememberLazyListState()

    val isRunning = session?.status == SessionStatus.RUNNING
    val streamLines = remember(
        session,
        messages,
        pendingChanges,
        journalEntries,
        streamingText,
        streamingReasoning
    ) {
        AgentStreamMonitor.buildStream(
            session = session,
            messages = messages,
            pendingChanges = pendingChanges,
            journalEntries = journalEntries,
            streamingText = streamingText,
            streamingReasoning = streamingReasoning
        )
    }

    val filteredLines = remember(streamLines, filter, query) {
        val q = query.trim().lowercase(Locale.ROOT)
        streamLines.filter { line ->
            val catMatch = when (filter) {
                StreamViewFilter.ALL -> true
                StreamViewFilter.STEPS -> line.category == AgentStreamCategory.STEP
                StreamViewFilter.TOOLS -> line.category == AgentStreamCategory.TOOL
                StreamViewFilter.FS -> line.category == AgentStreamCategory.FS_PROPOSED || line.category == AgentStreamCategory.FS_APPLIED
                StreamViewFilter.THINK -> line.category == AgentStreamCategory.REASONING
                StreamViewFilter.ERRORS -> line.category == AgentStreamCategory.ERROR
            }
            val qMatch = q.isEmpty() ||
                line.title.lowercase(Locale.ROOT).contains(q) ||
                line.tag.lowercase(Locale.ROOT).contains(q) ||
                line.detail.lowercase(Locale.ROOT).contains(q) ||
                (line.filePath?.lowercase(Locale.ROOT)?.contains(q) == true)
            catMatch && qMatch
        }
    }

    val touchedFiles = remember(session, pendingChanges, journalEntries) {
        val map = linkedMapOf<String, TouchedFileSummary>()
        val relPending = if (session != null) pendingChanges.filter { it.sessionId == session.id } else pendingChanges
        relPending.forEach { ch ->
            val adds = ch.hunks.sumOf { h -> h.lines.count { it.kind == DiffLineKind.ADD } }
            val dels = ch.hunks.sumOf { h -> h.lines.count { it.kind == DiffLineKind.REMOVE } }
            val stat = if (adds > 0 || dels > 0) "+$adds/-$dels" else ch.changeType.name
            val statusTxt = when (ch.status) {
                ProposedChangeStatus.PENDING -> "STAGED"
                ProposedChangeStatus.APPLIED -> "APPLIED"
                ProposedChangeStatus.REJECTED -> "REJECTED"
            }
            map[ch.relativePath] = TouchedFileSummary(
                path = ch.relativePath,
                badge = "$statusTxt • $stat",
                colorKey = if (ch.status == ProposedChangeStatus.PENDING) 0 else 1,
                detail = ch.description,
                isPending = ch.status == ProposedChangeStatus.PENDING
            )
        }
        val relJournal = if (session != null) {
            journalEntries.filter { it.sessionId == session.id || it.workspaceId == session.workspaceId }
        } else journalEntries
        relJournal.take(30).forEach { entry ->
            if (!map.containsKey(entry.relativePath)) {
                val badge = if (entry.isUndo) "UNDONE" else when (entry.changeType) {
                    ChangeType.CREATE_FILE -> "CREATED"
                    ChangeType.MODIFY_FILE -> "MODIFIED"
                    ChangeType.DELETE_FILE -> "DELETED"
                    ChangeType.MOVE_PATH -> "MOVED"
                    ChangeType.CREATE_DIR -> "MKDIR"
                    ChangeType.GIT_COMMIT -> "COMMIT"
                }
                map[entry.relativePath] = TouchedFileSummary(
                    path = entry.relativePath,
                    badge = badge,
                    colorKey = if (entry.isUndo || entry.changeType == ChangeType.DELETE_FILE) 2 else 1,
                    detail = entry.description,
                    isPending = false
                )
            }
        }
        map.values.toList()
    }

    val stagedCount = pendingChanges.count { it.status == ProposedChangeStatus.PENDING }
    val appliedCount = journalEntries.count { !it.isUndo }
    val undoCount = journalEntries.count { it.isUndo }

    LaunchedEffect(filteredLines.size, followTail) {
        if (followTail && filteredLines.isNotEmpty()) {
            listState.animateScrollToItem(filteredLines.lastIndex)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("agent_stream_screen")
    ) {
        val wideLayout = maxWidth >= 720.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Top Live Telemetry Header
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        if (isRunning) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(ext.success)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session?.title ?: "No Active Agent Task",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(workspaceName)
                                    session?.let {
                                        append(" • ${it.status.name}")
                                        append(" • Step ${it.stepCount}/${it.limits.maxSteps}")
                                        append(" • ${it.usage.totalTokens} tok")
                                    }
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                                color = if (isRunning) ext.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isRunning) {
                            Button(
                                onClick = onStopTask,
                                colors = ButtonDefaults.buttonColors(containerColor = ext.danger),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("stream_stop_task")
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Stop")
                            }
                        } else if (session?.status == SessionStatus.INTERRUPTED) {
                            Button(
                                onClick = onResumeTask,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("stream_resume_task")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Resume")
                            }
                        } else {
                            OutlinedButton(
                                onClick = onOpenTask,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("Task View", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    if (isRunning && session != null && session.limits.maxSteps > 0) {
                        LinearProgressIndicator(
                            progress = { (session.stepCount.toFloat() / session.limits.maxSteps.toFloat()).coerceIn(0.03f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // FS Modification KPI strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StreamStatChip("Events", "${streamLines.size}", MaterialTheme.colorScheme.primary)
                        StreamStatChip("Staged FS", "$stagedCount", if (stagedCount > 0) ext.warning else MaterialTheme.colorScheme.onSurfaceVariant)
                        StreamStatChip("Applied FS", "$appliedCount", ext.success)
                        StreamStatChip("Undos", "$undoCount", MaterialTheme.colorScheme.tertiary)
                        if (stagedCount > 0) {
                            TextButton(onClick = onOpenReview, modifier = Modifier.testTag("stream_open_review")) {
                                Icon(Icons.AutoMirrored.Outlined.FactCheck, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Review ($stagedCount)", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
            HorizontalDivider()

            if (wideLayout) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    StreamConsolePane(
                        filteredLines = filteredLines,
                        query = query,
                        filter = filter,
                        followTail = followTail,
                        expandedIds = expandedIds,
                        listState = listState,
                        onQueryChange = { query = it },
                        onFilterChange = { filter = it },
                        onToggleFollow = { followTail = !followTail },
                        onToggleExpand = { id ->
                            expandedIds = if (id in expandedIds) expandedIds - id else expandedIds + id
                        },
                        onCopyAll = {
                            val text = filteredLines.joinToString("\n") { l ->
                                "[${l.tag}] ${l.title}" + if (l.detail.isNotBlank()) "\n  ${l.detail}" else ""
                            }
                            copyToClipboard(text, "Agent execution stream")
                        },
                        onOpenFile = onOpenFile,
                        modifier = Modifier.weight(1.45f).fillMaxHeight()
                    )
                    HorizontalDivider(modifier = Modifier.width(1.dp).fillMaxHeight())
                    FileSystemActivityPane(
                        touchedFiles = touchedFiles,
                        onOpenFile = onOpenFile,
                        onOpenReview = onOpenReview,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            } else {
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (touchedFiles.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "FS (${touchedFiles.size}):",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            touchedFiles.take(10).forEach { tf ->
                                val tint = when (tf.colorKey) {
                                    0 -> ext.warning
                                    2 -> ext.danger
                                    else -> ext.success
                                }
                                Surface(
                                    color = tint.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                        .clickable { if (tf.isPending) onOpenReview() else onOpenFile(tf.path) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Outlined.Description, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
                                        Text(
                                            tf.path.substringAfterLast('/'),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.5.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            tf.badge,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 9.sp,
                                            color = tint,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                    StreamConsolePane(
                        filteredLines = filteredLines,
                        query = query,
                        filter = filter,
                        followTail = followTail,
                        expandedIds = expandedIds,
                        listState = listState,
                        onQueryChange = { query = it },
                        onFilterChange = { filter = it },
                        onToggleFollow = { followTail = !followTail },
                        onToggleExpand = { id ->
                            expandedIds = if (id in expandedIds) expandedIds - id else expandedIds + id
                        },
                        onCopyAll = {
                            val text = filteredLines.joinToString("\n") { l ->
                                "[${l.tag}] ${l.title}" + if (l.detail.isNotBlank()) "\n  ${l.detail}" else ""
                            }
                            copyToClipboard(text, "Agent execution stream")
                        },
                        onOpenFile = onOpenFile,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamConsolePane(
    filteredLines: List<AgentStreamLine>,
    query: String,
    filter: StreamViewFilter,
    followTail: Boolean,
    expandedIds: Set<String>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onQueryChange: (String) -> Unit,
    onFilterChange: (StreamViewFilter) -> Unit,
    onToggleFollow: () -> Unit,
    onToggleExpand: (String) -> Unit,
    onCopyAll: () -> Unit,
    onOpenFile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current

    Column(modifier = modifier.background(ext.codeSurface)) {
        // Filter + Search Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Filter steps, tools, or paths…", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier.weight(1f).testTag("stream_search_input")
                )
                IconButton(onClick = onToggleFollow, modifier = Modifier.testTag("stream_follow_toggle")) {
                    Icon(
                        Icons.Outlined.VerticalAlignBottom,
                        contentDescription = if (followTail) "Auto-scroll enabled" else "Auto-scroll paused",
                        tint = if (followTail) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onCopyAll, enabled = filteredLines.isNotEmpty(), modifier = Modifier.testTag("stream_copy_all")) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy execution stream")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StreamViewFilter.entries.forEach { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { onFilterChange(f) },
                        label = { Text(f.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("stream_view_filter_${f.name.lowercase(Locale.ROOT)}")
                    )
                }
            }
        }
        HorizontalDivider()

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("stream_console_list"),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (filteredLines.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 42.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No execution or file-system events match the current filter.",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(filteredLines, key = { it.id }) { line ->
                    val badgeColor: Color = when (line.category) {
                        AgentStreamCategory.STEP -> MaterialTheme.colorScheme.primary
                        AgentStreamCategory.TOOL -> ext.success
                        AgentStreamCategory.FS_PROPOSED -> ext.warning
                        AgentStreamCategory.FS_APPLIED -> MaterialTheme.colorScheme.tertiary
                        AgentStreamCategory.REASONING -> ext.reasoning
                        AgentStreamCategory.ERROR -> ext.danger
                    }
                    val expanded = line.id in expandedIds || line.isLive
                    val timeText = remember(line.timestampMs) {
                        SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date(line.timestampMs))
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (line.isLive) 0.92f else 0.52f))
                            .border(
                                width = if (line.isLive) 1.dp else 0.5.dp,
                                color = if (line.isLive) badgeColor.copy(alpha = 0.65f) else ext.borderSubtle.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable(enabled = line.detail.isNotBlank()) { onToggleExpand(line.id) }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(timeText, fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Surface(color = badgeColor.copy(alpha = 0.16f), shape = RoundedCornerShape(5.dp)) {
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
                                    Icon(Icons.Outlined.OpenInNew, contentDescription = "Open $fp", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                        Text(
                            text = line.title,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = if (line.category == AgentStreamCategory.ERROR) ext.danger else MaterialTheme.colorScheme.onSurface
                        )
                        AnimatedVisibility(visible = expanded && line.detail.isNotBlank()) {
                            Text(
                                text = line.detail,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileSystemActivityPane(
    touchedFiles: List<TouchedFileSummary>,
    onOpenFile: (String) -> Unit,
    onOpenReview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("File System Activity (${touchedFiles.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onOpenReview) {
                Text("Review Queue", style = MaterialTheme.typography.labelSmall)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (touchedFiles.isEmpty()) {
                item {
                    GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "No workspace files modified in this session yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(touchedFiles, key = { it.path }) { item ->
                    val tint = when (item.colorKey) {
                        0 -> ext.warning
                        2 -> ext.danger
                        else -> ext.success
                    }
                    GlassSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentBorder = tint.copy(alpha = 0.4f),
                        onClick = { if (item.isPending) onOpenReview() else onOpenFile(item.path) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.Description, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                            Text(
                                item.path,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Surface(color = tint.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    item.badge,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = tint,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                if (item.isPending) "Tap to review" else "Tap to open",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamStatChip(label: String, value: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color)
        }
    }
}
