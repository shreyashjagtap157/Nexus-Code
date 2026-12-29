package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.DiffHunk
import com.example.core.model.DiffLineKind
import com.example.core.model.HunkDecision
import com.example.core.model.SessionStatus
import com.example.ui.syntax.SyntaxHighlighter
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

@Composable
fun StatusBadge(status: SessionStatus, modifier: Modifier = Modifier) {
    val ext = LocalAnvilColors.current
    val (bg, fg, label) = when (status) {
        SessionStatus.IDLE -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, "Idle")
        SessionStatus.RUNNING -> Triple(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary, "Running")
        SessionStatus.WAITING_INPUT -> Triple(ext.warningContainer, ext.warning, "Needs Input")
        SessionStatus.WAITING_APPROVAL -> Triple(ext.warningContainer, ext.warning, "Review")
        SessionStatus.COMPLETED -> Triple(ext.successContainer, ext.success, "Done")
        SessionStatus.STOPPED -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, "Stopped")
        SessionStatus.INTERRUPTED -> Triple(ext.dangerContainer, ext.danger, "Interrupted")
        SessionStatus.ERROR -> Triple(ext.dangerContainer, ext.danger, "Error")
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun OfflineBanner(
    modifier: Modifier = Modifier,
    onOpenAst: (() -> Unit)? = null,
    onOpenRag: (() -> Unit)? = null,
    onOpenSnippets: (() -> Unit)? = null,
    onOpenGit: (() -> Unit)? = null
) {
    val ext = LocalAnvilColors.current
    val hasQuickActions = onOpenAst != null || onOpenRag != null || onOpenSnippets != null || onOpenGit != null
    Surface(
        color = ext.warningContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.WifiOff,
                    contentDescription = "Offline mode",
                    tint = ext.warning,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Offline — local browsing, editing, review, and journal still work.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (hasQuickActions) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val chipActions = buildList {
                        onOpenAst?.let { add("AST" to it) }
                        onOpenRag?.let { add("RAG" to it) }
                        onOpenSnippets?.let { add("Snippets" to it) }
                        onOpenGit?.let { add("Git" to it) }
                    }
                    chipActions.forEach { (label, action) ->
                        Surface(
                            onClick = action,
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            modifier = Modifier
                                .border(1.dp, ext.warning.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                                .testTag("offline_chip_${label.lowercase()}")
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = ext.warning,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CollapsibleReasoningCard(
    reasoningText: String,
    initiallyExpanded: Boolean = false,
    isStreaming: Boolean = false,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val pulseAlpha = if (isStreaming) {
        val transition = rememberInfiniteTransition(label = "reasoning_pulse")
        val animated by transition.animateFloat(
            initialValue = 0.3f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "reasoning_dot_alpha"
        )
        animated
    } else 1f
    Surface(
        color = ext.reasoningContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, ext.reasoning.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Psychology,
                    contentDescription = "Reasoning",
                    tint = ext.reasoning,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                if (isStreaming) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(ext.reasoning.copy(alpha = pulseAlpha))
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = if (isStreaming) "Thinking… (${reasoningText.length} chars)" else "Reasoning (${reasoningText.length} chars)",
                    style = MaterialTheme.typography.labelLarge,
                    color = ext.reasoning,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse reasoning" else "Expand reasoning",
                    tint = ext.reasoning
                )
            }
            AnimatedVisibility(visible = expanded) {
                Text(
                    text = reasoningText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                )
            }
        }
    }
}

@Composable
fun UnifiedDiffHunkCard(
    hunk: DiffHunk,
    filePath: String,
    interactive: Boolean,
    onAccept: () -> Unit = {},
    onReject: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val language = remember(filePath) { SyntaxHighlighter.detectLanguage(filePath) }
    val borderColor = when (hunk.decision) {
        HunkDecision.ACCEPTED -> ext.success
        HunkDecision.REJECTED -> ext.danger
        HunkDecision.PENDING -> ext.borderSubtle
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .background(ext.codeSurface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ext.diffHeaderBg)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = hunk.header,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (interactive) {
                TextButton(
                    onClick = onAccept,
                    modifier = Modifier.testTag("accept_hunk_${hunk.index}")
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Accept hunk", tint = ext.success, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Accept", color = ext.success, style = MaterialTheme.typography.labelLarge)
                }
                TextButton(
                    onClick = onReject,
                    modifier = Modifier.testTag("reject_hunk_${hunk.index}")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Reject hunk", tint = ext.danger, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reject", color = ext.danger, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp)
        ) {
            hunk.lines.forEach { line ->
                val bg = when (line.kind) {
                    DiffLineKind.ADD -> ext.diffAddBg
                    DiffLineKind.REMOVE -> ext.diffRemoveBg
                    else -> Color.Transparent
                }
                val prefix = when (line.kind) {
                    DiffLineKind.ADD -> "+"
                    DiffLineKind.REMOVE -> "-"
                    else -> " "
                }
                val lineNumOld = line.oldLineNumber?.toString()?.padStart(4) ?: "    "
                val lineNumNew = line.newLineNumber?.toString()?.padStart(4) ?: "    "
                val highlighted = remember(line.text, language, ext.isDark) {
                    SyntaxHighlighter.highlight(line.text, language, ext.isDark)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bg)
                        .padding(horizontal = 8.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "$lineNumOld $lineNumNew $prefix ",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = when (line.kind) {
                            DiffLineKind.ADD -> ext.diffAddText
                            DiffLineKind.REMOVE -> ext.diffRemoveText
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Text(
                        text = highlighted,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
fun KeyboardShortcutsDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Keyboard, contentDescription = null) },
        title = { Text("Keyboard Shortcuts") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val shortcuts = listOf(
                    "Ctrl + K" to "Open Command Palette",
                    "Ctrl + 1" to "Open Home",
                    "Ctrl + 2" to "Open Task timeline",
                    "Ctrl + 3" to "Open Files & Editor",
                    "Ctrl + 4" to "Open Review queue",
                    "Ctrl + Shift + H" to "Workspace Find & Replace (Diff Preview)",
                    "Ctrl + S" to "Save active file",
                    "Ctrl + Z" to "Undo in editor",
                    "Ctrl + Shift + Z" to "Redo in editor",
                    "Ctrl + Enter" to "Send task prompt",
                    "Esc" to "Stop active task or close dialog"
                )
                shortcuts.forEach { (key, desc) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(key, style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(desc, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
