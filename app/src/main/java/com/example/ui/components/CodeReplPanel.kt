package com.example.ui.components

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Input
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.tools.ExprInterpreter
import com.example.core.tools.ReplExecutionResult
import com.example.core.tools.ReplLanguage
import com.example.core.tools.SnippetSandboxEngine
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import kotlinx.coroutines.launch
import java.io.File

/**
 * Interactive sandboxed multi-language code snippet REPL & evaluator docked inside the editor
 * (wide screens) or presented as a modal sheet (phones).
 */
@Composable
fun CodeReplPanel(
    openFilePath: String?,
    openFileContent: String?,
    allowedCommands: Set<String>,
    deviceBinaries: Map<String, String?>,
    sandboxCacheDir: File?,
    isExpanded: Boolean = false,
    showExpandToggle: Boolean = false,
    onToggleExpand: () -> Unit = {},
    onInsertOutput: (String) -> Unit,
    onSaveSnippet: ((title: String, language: String, code: String) -> Unit)? = null,
    onOpenSettings: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val copyToClipboard = rememberCopyToClipboard()
    val interpreter = remember { ExprInterpreter() }

    val defaultLang = remember(openFilePath) { ReplLanguage.fromFilePath(openFilePath) }
    var selectedLang by remember { mutableStateOf(defaultLang) }
    var codeInput by remember { mutableStateOf(SnippetSandboxEngine.defaultCodeFor(defaultLang)) }
    var isRunning by remember { mutableStateOf(false) }
    var scopeVars by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val history = remember { mutableStateListOf<ReplExecutionResult>() }
    var confirmedRuntimes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingConfirmRun by remember { mutableStateOf<Pair<ReplLanguage, String>?>(null) }

    val runtimeBin = selectedLang.runtimeBinary
    val binAvailable = runtimeBin == null || deviceBinaries[runtimeBin] != null
    val binAllowed = runtimeBin == null || runtimeBin in allowedCommands
    val statusBadge: Pair<String, Color> = when {
        selectedLang.isBuiltIn -> "Built-in Sandbox" to ext.success
        !binAvailable -> "Not on Device" to ext.danger
        !binAllowed -> "Whitelist in Settings" to ext.warning
        else -> "Device: $runtimeBin" to MaterialTheme.colorScheme.primary
    }

    fun executeNow(lang: ReplLanguage, code: String) {
        if (code.isBlank()) return
        if (lang.isBuiltIn) {
            val res = SnippetSandboxEngine.evaluateBuiltIn(
                language = lang,
                input = code,
                exprInterpreter = interpreter,
                openFileContent = openFileContent,
                openFileName = openFilePath?.substringAfterLast('/')
            )
            history.add(0, res)
            if (lang == ReplLanguage.EXPR) {
                scopeVars = interpreter.snapshotScope()
            }
        } else {
            val cacheDir = sandboxCacheDir ?: context.cacheDir
            isRunning = true
            scope.launch {
                val res = SnippetSandboxEngine.evaluateDeviceRuntime(
                    language = lang,
                    code = code,
                    sandboxBaseDir = cacheDir,
                    allowedCommands = allowedCommands
                )
                history.add(0, res)
                isRunning = false
            }
        }
    }

    fun onRunClicked() {
        val trimmed = codeInput.trim()
        if (trimmed.isEmpty() || isRunning) return
        val bin = selectedLang.runtimeBinary
        if (bin != null && binAvailable && binAllowed && bin !in confirmedRuntimes) {
            pendingConfirmRun = selectedLang to trimmed
        } else {
            executeNow(selectedLang, trimmed)
        }
    }

    pendingConfirmRun?.let { (lang, code) ->
        AlertDialog(
            onDismissRequest = { pendingConfirmRun = null },
            title = { Text("Run with ${lang.label}?") },
            text = {
                Text(
                    "This runs inside Nexus Code's app sandbox using the device binary '${lang.runtimeBinary}'. " +
                        "It executes in an auto-cleaned temp directory with a 10s timeout and cannot access other apps' data.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        lang.runtimeBinary?.let { confirmedRuntimes = confirmedRuntimes + it }
                        pendingConfirmRun = null
                        executeNow(lang, code)
                    },
                    modifier = Modifier.testTag("repl_confirm_runtime_run")
                ) { Text("Run") }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmRun = null }) { Text("Cancel") }
            }
        )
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
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Snippet REPL",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = statusBadge.second.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.border(1.dp, statusBadge.second.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                ) {
                    Text(
                        text = statusBadge.first,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusBadge.second,
                        fontSize = 10.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                if (openFileContent != null) {
                    IconButton(
                        onClick = {
                            codeInput = when (selectedLang) {
                                ReplLanguage.JSON -> "stats"
                                ReplLanguage.REGEX -> "pattern: \\b\\w{6,}\\b\nflags: i"
                                else -> openFileContent.take(3_000)
                            }
                        },
                        modifier = Modifier.testTag("repl_load_file")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = "Load from open file", modifier = Modifier.size(18.dp))
                    }
                }
                if (selectedLang == ReplLanguage.EXPR && scopeVars.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            interpreter.resetScope()
                            scopeVars = emptyMap()
                        },
                        modifier = Modifier.testTag("repl_reset_scope")
                    ) {
                        Icon(Icons.Outlined.RestartAlt, contentDescription = "Reset REPL variable scope", modifier = Modifier.size(18.dp))
                    }
                }
                if (history.isNotEmpty()) {
                    IconButton(
                        onClick = { history.clear() },
                        modifier = Modifier.testTag("repl_clear_history")
                    ) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear REPL history", modifier = Modifier.size(18.dp))
                    }
                }
                if (showExpandToggle) {
                    IconButton(
                        onClick = onToggleExpand,
                        modifier = Modifier.testTag("repl_toggle_expand")
                    ) {
                        Icon(
                            if (isExpanded) Icons.Rounded.UnfoldLess else Icons.Rounded.OpenInFull,
                            contentDescription = if (isExpanded) "Collapse REPL height" else "Expand REPL height",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("repl_close")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close snippet REPL", modifier = Modifier.size(18.dp))
                }
            }
        }
        HorizontalDivider()

        // Language selector strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ReplLanguage.entries.forEach { lang ->
                val available = lang.isBuiltIn || (lang.runtimeBinary != null && deviceBinaries[lang.runtimeBinary] != null)
                FilterChip(
                    selected = selectedLang == lang,
                    onClick = {
                        selectedLang = lang
                        val matchingTpl = SnippetSandboxEngine.defaultCodeFor(lang)
                        if (matchingTpl.isNotEmpty()) codeInput = matchingTpl
                    },
                    label = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            lang.isBuiltIn -> ext.success
                                            available && lang.runtimeBinary in allowedCommands -> MaterialTheme.colorScheme.primary
                                            available -> ext.warning
                                            else -> ext.danger.copy(alpha = 0.6f)
                                        }
                                    )
                            )
                            Text(lang.label, style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    modifier = Modifier.testTag("repl_lang_${lang.id}")
                )
            }
        }

        // Quick templates for active language
        val langTemplates = remember(selectedLang) {
            SnippetSandboxEngine.templates.filter { it.language == selectedLang }
        }
        if (langTemplates.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Templates:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                langTemplates.forEach { tpl ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, ext.borderSubtle, RoundedCornerShape(8.dp))
                            .clickable { codeInput = tpl.code }
                    ) {
                        Text(
                            text = tpl.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        // Runtime unavailable/locked honest callout
        if (!selectedLang.isBuiltIn && (!binAvailable || !binAllowed)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (!binAvailable) ext.dangerContainer.copy(alpha = 0.45f) else ext.warningContainer.copy(alpha = 0.45f))
                    .border(
                        1.dp,
                        (if (!binAvailable) ext.danger else ext.warning).copy(alpha = 0.4f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (!binAvailable) {
                        "${selectedLang.label} ('${selectedLang.runtimeBinary}') is not installed on this device. Use built-in Expr, JSON, Regex, or Markdown offline."
                    } else {
                        "Enable '${selectedLang.runtimeBinary}' in Settings → Allowed Commands to run snippets."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (!binAvailable) ext.danger else ext.warning,
                    modifier = Modifier.weight(1f)
                )
                if (binAvailable && !binAllowed) {
                    OutlinedButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Settings", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        // Input Editor + Run Action
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 68.dp, max = 132.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ext.codeSurface)
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                if (codeInput.isEmpty()) {
                    Text(
                        text = when (selectedLang) {
                            ReplLanguage.JSON -> "Enter JSON path (e.g. \$.items[*].name, stats, keys)…"
                            ReplLanguage.REGEX -> "pattern: …\nflags: i\ntext: …"
                            else -> "Write a quick snippet to evaluate…"
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
                BasicTextField(
                    value = codeInput,
                    onValueChange = { codeInput = it },
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("repl_code_input")
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Button(
                    onClick = { onRunClicked() },
                    enabled = codeInput.isNotBlank() && !isRunning && (selectedLang.isBuiltIn || (binAvailable && binAllowed)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("repl_run_button")
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text("Run")
                }
                if (onSaveSnippet != null && codeInput.isNotBlank()) {
                    IconButton(
                        onClick = {
                            val title = "${selectedLang.label} REPL #${history.size + 1}"
                            onSaveSnippet(title, selectedLang.snippetLang, codeInput)
                        },
                        modifier = Modifier.testTag("repl_save_input_snippet")
                    ) {
                        Icon(
                            Icons.Outlined.BookmarkAdd,
                            contentDescription = "Save snippet to library",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Persistent Scope Inspector (Expr mode)
        if (selectedLang == ReplLanguage.EXPR && scopeVars.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Scope:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                scopeVars.entries.take(12).forEach { (k, v) ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "$k = ${v.take(24)}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.height(6.dp))
        }

        HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.6f))

        // Output History Timeline
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (history.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Tap Run to evaluate expressions, JSON paths, regexes, Markdown, or whitelisted scripts in a safe local sandbox.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                itemsIndexed(history) { idx, entry ->
                    ReplHistoryCard(
                        index = history.size - idx,
                        entry = entry,
                        onCopy = { copyToClipboard(entry.output.ifBlank { entry.error.orEmpty() }, "REPL output") },
                        onInsert = { onInsertOutput(entry.output.ifBlank { entry.error.orEmpty() }) },
                        onSave = onSaveSnippet?.let { cb ->
                            {
                                cb(
                                    "${entry.language.label} #${history.size - idx}",
                                    entry.language.snippetLang,
                                    entry.input
                                )
                            }
                        }
                    )
                }
            }
        }

        // Honest Sandbox Notice Footer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "Local sandbox • zero dynamic code loading • 10k step / 8KB output cap",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ReplHistoryCard(
    index: Int,
    entry: ReplExecutionResult,
    onCopy: () -> Unit,
    onInsert: () -> Unit,
    onSave: (() -> Unit)?
) {
    val ext = LocalAnvilColors.current
    val hasError = entry.error != null
    val accent = if (hasError) ext.danger else ext.success

    GlassSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        accentBorder = accent.copy(alpha = 0.45f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "In[$index] • ${entry.language.label}",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "${entry.engineBadge} • ${entry.durationMs}ms",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = entry.input,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        if (entry.stdout.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(ext.codeSurface)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                entry.stdout.forEach { line ->
                    Text(
                        text = "› $line",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        if (entry.markdownPreview != null) {
            Spacer(Modifier.height(6.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ext.borderSubtle, RoundedCornerShape(8.dp))
            ) {
                Box(modifier = Modifier.heightIn(max = 180.dp)) {
                    MarkdownPreviewPane(
                        markdown = entry.markdownPreview,
                        fontSizeSp = 12,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        if (entry.output.isNotBlank() && entry.markdownPreview == null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "=> ${entry.output}",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        entry.error?.let { err ->
            Spacer(Modifier.height(4.dp))
            Text(
                text = err,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                color = ext.danger
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onCopy) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy REPL output", modifier = Modifier.size(16.dp))
            }
            if (entry.output.isNotBlank()) {
                IconButton(onClick = onInsert) {
                    Icon(Icons.AutoMirrored.Rounded.Input, contentDescription = "Insert output into editor", modifier = Modifier.size(16.dp))
                }
            }
            if (onSave != null) {
                IconButton(onClick = onSave) {
                    Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Save snippet", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
