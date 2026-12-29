package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.DiffHunk
import com.example.core.model.DiffLineKind
import com.example.core.model.HunkDecision
import com.example.core.tools.DiffEngine
import com.example.core.tools.SplitDiffCell
import com.example.core.tools.SplitDiffRow
import com.example.ui.syntax.SyntaxHighlighter
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

@Composable
fun SplitDiffHunkCard(
    hunk: DiffHunk,
    filePath: String,
    interactive: Boolean,
    softWrap: Boolean = false,
    zoomScale: Float = 1f,
    onZoomChange: ((Float) -> Unit)? = null,
    syncHorizontalScroll: Boolean = true,
    scrollResetNonce: Int = 0,
    onAccept: () -> Unit = {},
    onReject: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val language = remember(filePath) { SyntaxHighlighter.detectLanguage(filePath) }
    val splitRows = remember(hunk) { DiffEngine.pairHunkForSplitView(hunk) }
    val addedCount = remember(hunk) { hunk.lines.count { it.kind == DiffLineKind.ADD } }
    val removedCount = remember(hunk) { hunk.lines.count { it.kind == DiffLineKind.REMOVE } }
    val clampedZoom = zoomScale.coerceIn(0.75f, 2.25f)
    val codeFontSize = (11f * clampedZoom).sp
    val codeLineHeight = (15.5f * clampedZoom).sp
    val latestZoom by rememberUpdatedState(clampedZoom)
    val latestOnZoomChange by rememberUpdatedState(onZoomChange)

    val pinchModifier = if (onZoomChange != null) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent()
                    val pressedCount = event.changes.count { it.pressed }
                    if (pressedCount >= 2) {
                        val zoomFactor = event.calculateZoom()
                        if (zoomFactor != 1f) {
                            latestOnZoomChange?.invoke((latestZoom * zoomFactor).coerceIn(0.75f, 2.25f))
                        }
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }
    } else {
        Modifier
    }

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
            .testTag("split_diff_hunk_card_${hunk.index}")
    ) {
        // Hunk header with decision badge and actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ext.diffHeaderBg)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = hunk.header,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (addedCount > 0 || removedCount > 0) {
                Text(
                    text = "+$addedCount / -$removedCount",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (hunk.decision != HunkDecision.PENDING) {
                val (badgeBg, badgeFg, badgeLabel) = if (hunk.decision == HunkDecision.ACCEPTED) {
                    Triple(ext.successContainer, ext.success, "Accepted")
                } else {
                    Triple(ext.dangerContainer, ext.danger, "Rejected")
                }
                Surface(color = badgeBg, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (interactive) {
                TextButton(
                    onClick = onAccept,
                    modifier = Modifier.testTag("accept_hunk_${hunk.index}")
                ) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "Accept hunk",
                        tint = ext.success,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Accept", color = ext.success, style = MaterialTheme.typography.labelLarge)
                }
                TextButton(
                    onClick = onReject,
                    modifier = Modifier.testTag("reject_hunk_${hunk.index}")
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Reject hunk",
                        tint = ext.danger,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Reject", color = ext.danger, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Old / New column header strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "−",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = ext.diffRemoveText
                )
                Text(
                    text = "Original",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            VerticalDivider(modifier = Modifier.fillMaxHeight(), color = ext.borderSubtle)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "+",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = ext.diffAddText
                )
                Text(
                    text = "Proposed",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        HorizontalDivider(color = ext.borderSubtle)

        if (softWrap) {
            WrappedSplitBody(
                rows = splitRows,
                language = language,
                codeFontSize = codeFontSize,
                codeLineHeight = codeLineHeight,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(pinchModifier)
                    .padding(vertical = 4.dp)
            )
        } else {
            AlignedScrollSplitBody(
                rows = splitRows,
                language = language,
                codeFontSize = codeFontSize,
                codeLineHeight = codeLineHeight,
                syncHorizontalScroll = syncHorizontalScroll,
                scrollResetNonce = scrollResetNonce,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(pinchModifier)
                    .padding(vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun AlignedScrollSplitBody(
    rows: List<SplitDiffRow>,
    language: SyntaxHighlighter.Language,
    codeFontSize: TextUnit,
    codeLineHeight: TextUnit,
    syncHorizontalScroll: Boolean,
    scrollResetNonce: Int,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val leftHScroll = rememberScrollState()
    val rightHScroll = rememberScrollState()

    LaunchedEffect(scrollResetNonce) {
        if (scrollResetNonce > 0) {
            leftHScroll.scrollTo(0)
            rightHScroll.scrollTo(0)
        }
    }

    LaunchedEffect(syncHorizontalScroll) {
        if (syncHorizontalScroll) {
            rightHScroll.scrollTo(leftHScroll.value.coerceAtMost(rightHScroll.maxValue))
        }
    }

    // Lockstep horizontal scrolling across Original and Proposed panes when sync is enabled
    LaunchedEffect(leftHScroll, syncHorizontalScroll) {
        snapshotFlow { leftHScroll.value to leftHScroll.isScrollInProgress }
            .collect { (value, dragging) ->
                if (syncHorizontalScroll && dragging && !rightHScroll.isScrollInProgress) {
                    rightHScroll.scrollTo(value.coerceAtMost(rightHScroll.maxValue))
                }
            }
    }
    LaunchedEffect(rightHScroll, syncHorizontalScroll) {
        snapshotFlow { rightHScroll.value to rightHScroll.isScrollInProgress }
            .collect { (value, dragging) ->
                if (syncHorizontalScroll && dragging && !leftHScroll.isScrollInProgress) {
                    leftHScroll.scrollTo(value.coerceAtMost(leftHScroll.maxValue))
                }
            }
    }

    val emptyFillerBg = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.55f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        // Left (Original) half
        SplitScrollablePane(
            cells = rows.map { it.left },
            language = language,
            scrollState = leftHScroll,
            emptyFillerBg = emptyFillerBg,
            codeFontSize = codeFontSize,
            codeLineHeight = codeLineHeight,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
        VerticalDivider(
            modifier = Modifier.fillMaxHeight(),
            thickness = 1.dp,
            color = ext.borderSubtle
        )
        // Right (Proposed) half
        SplitScrollablePane(
            cells = rows.map { it.right },
            language = language,
            scrollState = rightHScroll,
            emptyFillerBg = emptyFillerBg,
            codeFontSize = codeFontSize,
            codeLineHeight = codeLineHeight,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
    }
}

@Composable
private fun SplitScrollablePane(
    cells: List<SplitDiffCell?>,
    language: SyntaxHighlighter.Language,
    scrollState: androidx.compose.foundation.ScrollState,
    emptyFillerBg: Color,
    codeFontSize: TextUnit,
    codeLineHeight: TextUnit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current

    Row(modifier = modifier) {
        // Pinned line-number + diff sign gutter
        Column {
            cells.forEach { cell ->
                val bg = cellBackground(cell, emptyFillerBg)
                val (gutterText, gutterColor) = cellGutterLabelAndColor(cell)
                Box(
                    modifier = Modifier
                        .background(bg)
                        .padding(start = 6.dp, end = 4.dp, top = 1.dp, bottom = 1.dp)
                ) {
                    Text(
                        text = gutterText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = codeFontSize,
                        lineHeight = codeLineHeight,
                        maxLines = 1,
                        softWrap = false,
                        color = gutterColor
                    )
                }
            }
        }

        // Horizontally scrollable code column
        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val minPaneWidth = maxWidth
            Column(
                modifier = Modifier
                    .horizontalScroll(scrollState)
                    .widthIn(min = minPaneWidth)
                    .width(IntrinsicSize.Max)
            ) {
                cells.forEach { cell ->
                    val bg = cellBackground(cell, emptyFillerBg)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bg)
                            .padding(end = 8.dp, top = 1.dp, bottom = 1.dp)
                    ) {
                        if (cell == null) {
                            Text(
                                text = " ",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = codeFontSize,
                                lineHeight = codeLineHeight,
                                maxLines = 1,
                                softWrap = false
                            )
                        } else {
                            val highlighted = remember(cell.text, language, ext.isDark) {
                                SyntaxHighlighter.highlight(cell.text, language, ext.isDark)
                            }
                            Text(
                                text = if (cell.text.isEmpty()) androidx.compose.ui.text.AnnotatedString(" ") else highlighted,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = codeFontSize,
                                lineHeight = codeLineHeight,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WrappedSplitBody(
    rows: List<SplitDiffRow>,
    language: SyntaxHighlighter.Language,
    codeFontSize: TextUnit,
    codeLineHeight: TextUnit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val emptyFillerBg = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.55f)

    Column(modifier = modifier.fillMaxWidth()) {
        rows.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
            ) {
                WrappedSplitCell(
                    cell = row.left,
                    language = language,
                    emptyFillerBg = emptyFillerBg,
                    codeFontSize = codeFontSize,
                    codeLineHeight = codeLineHeight,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                VerticalDivider(
                    modifier = Modifier.fillMaxHeight(),
                    thickness = 1.dp,
                    color = ext.borderSubtle
                )
                WrappedSplitCell(
                    cell = row.right,
                    language = language,
                    emptyFillerBg = emptyFillerBg,
                    codeFontSize = codeFontSize,
                    codeLineHeight = codeLineHeight,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun WrappedSplitCell(
    cell: SplitDiffCell?,
    language: SyntaxHighlighter.Language,
    emptyFillerBg: Color,
    codeFontSize: TextUnit,
    codeLineHeight: TextUnit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val bg = cellBackground(cell, emptyFillerBg)
    val (gutterText, gutterColor) = cellGutterLabelAndColor(cell)

    Row(
        modifier = modifier
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 1.dp)
    ) {
        Text(
            text = gutterText,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = codeFontSize,
            lineHeight = codeLineHeight,
            maxLines = 1,
            softWrap = false,
            color = gutterColor
        )
        Spacer(Modifier.width(4.dp))
        if (cell == null) {
            Text(
                text = " ",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = codeFontSize,
                lineHeight = codeLineHeight,
                modifier = Modifier.weight(1f)
            )
        } else {
            val highlighted = remember(cell.text, language, ext.isDark) {
                SyntaxHighlighter.highlight(cell.text, language, ext.isDark)
            }
            Text(
                text = if (cell.text.isEmpty()) androidx.compose.ui.text.AnnotatedString(" ") else highlighted,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = codeFontSize,
                lineHeight = codeLineHeight,
                softWrap = true,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun cellBackground(cell: SplitDiffCell?, emptyFillerBg: Color): Color {
    val ext = LocalAnvilColors.current
    return when (cell?.kind) {
        DiffLineKind.ADD -> ext.diffAddBg
        DiffLineKind.REMOVE -> ext.diffRemoveBg
        DiffLineKind.HEADER -> ext.diffHeaderBg
        DiffLineKind.CONTEXT -> Color.Transparent
        null -> emptyFillerBg
    }
}

@Composable
private fun cellGutterLabelAndColor(cell: SplitDiffCell?): Pair<String, Color> {
    val ext = LocalAnvilColors.current
    if (cell == null) {
        return "     " to MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    }
    val num = cell.lineNumber?.toString()?.padStart(4) ?: "    "
    val sign = when (cell.kind) {
        DiffLineKind.ADD -> "+"
        DiffLineKind.REMOVE -> "-"
        DiffLineKind.HEADER -> "@"
        DiffLineKind.CONTEXT -> " "
    }
    val color = when (cell.kind) {
        DiffLineKind.ADD -> ext.diffAddText
        DiffLineKind.REMOVE -> ext.diffRemoveText
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    return "$num$sign" to color
}
