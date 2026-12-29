package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.agent.AiCodeLintEngine
import com.example.core.agent.AiLintReport
import com.example.core.agent.LintIssue
import com.example.core.agent.LintSeverity
import com.example.core.model.ProviderProfile
import com.example.core.provider.ProviderRouter
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AiLintAnalysisDialog(
    filePath: String,
    codeContent: String,
    activeProvider: ProviderProfile?,
    providerRouter: ProviderRouter?,
    initialReport: AiLintReport? = null,
    apiKeyLookup: suspend (String) -> String,
    onApplyFix: (String) -> Unit,
    onReportUpdated: (AiLintReport) -> Unit = {},
    onDismiss: () -> Unit
) {
    val ext = LocalAnvilColors.current
    val scope = rememberCoroutineScope()
    var currentCode by remember(filePath, codeContent) { mutableStateOf(codeContent) }
    var isLoading by remember { mutableStateOf(initialReport == null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var report by remember(filePath) { mutableStateOf(initialReport) }

    fun runAnalysis() {
        val prov = activeProvider ?: run {
            isLoading = false
            errorMessage = "Configure an active LLM provider in Providers to run AI static code analysis."
            return
        }
        val router = providerRouter ?: return
        isLoading = true
        errorMessage = null
        scope.launch {
            val key = withContext(Dispatchers.IO) { apiKeyLookup(prov.id) }
            AiCodeLintEngine.analyzeCode(
                router = router,
                provider = prov,
                apiKey = key,
                code = currentCode,
                filePath = filePath
            ).fold(
                onSuccess = { res ->
                    report = res
                    onReportUpdated(res)
                    isLoading = false
                },
                onFailure = { t ->
                    errorMessage = t.message ?: "Static analysis failed"
                    isLoading = false
                }
            )
        }
    }

    LaunchedEffect(filePath) {
        if (report == null) {
            if (activeProvider != null && providerRouter != null && currentCode.isNotBlank()) {
                runAnalysis()
            } else {
                isLoading = false
                errorMessage = if (currentCode.isBlank()) "Open a non-empty source file to analyze."
                else "No LLM provider configured for static analysis."
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ObsidianGlassDialogSurface(
            maxHeight = 700.dp,
            cornerRadius = 20.dp,
            modifier = Modifier.testTag("ai_lint_analysis_dialog")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.BugReport,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "AI Static Code Lint & Quick-Fixes",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "File: $filePath • ${activeProvider?.displayName ?: "No Provider"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { runAnalysis() },
                        enabled = !isLoading && activeProvider != null,
                        modifier = Modifier.testTag("ai_lint_refresh_btn")
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Re-run AI static analysis")
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close lint dialog")
                    }
                }

                if (isLoading) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(36.dp))
                        Text(
                            "Running AI static code analysis and lint check…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (errorMessage != null) {
                    Surface(
                        color = ext.dangerContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Analysis Error", fontWeight = FontWeight.Bold, color = ext.danger)
                            Text(errorMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = ext.danger)
                            Button(onClick = ::runAnalysis) { Text("Retry Analysis") }
                        }
                    }
                } else {
                    report?.let { rep ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("SUMMARY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(rep.summary, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "Tokens used: ${rep.usage.totalTokens}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Text(
                            "Detected Issues (${rep.issues.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )

                        if (rep.issues.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = ext.success, modifier = Modifier.size(36.dp))
                                Text(
                                    "No lint errors or warnings found! Code looks clean.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ext.success
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false)
                                    .heightIn(min = 150.dp, max = 380.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(rep.issues) { issue ->
                                    LintIssueCard(
                                        issue = issue,
                                        onApply = {
                                            val updated = AiCodeLintEngine.applyQuickFix(currentCode, issue)
                                            currentCode = updated
                                            onApplyFix(updated)
                                            val remaining = rep.issues.filterNot { it == issue }
                                            val updatedReport = rep.copy(issues = remaining)
                                            report = updatedReport
                                            onReportUpdated(updatedReport)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LintIssueCard(
    issue: LintIssue,
    onApply: () -> Unit
) {
    val ext = LocalAnvilColors.current
    val sevColor = when (issue.severity) {
        LintSeverity.ERROR -> ext.danger
        LintSeverity.WARNING -> ext.warning
        LintSeverity.INFO -> MaterialTheme.colorScheme.primary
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
                    color = sevColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        issue.severity.label.uppercase(),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = sevColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    if (issue.endLine > issue.line) "Lines ${issue.line}-${issue.endLine}" else "Line ${issue.line}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                if (issue.suggestedFix.isNotBlank()) {
                    OutlinedButton(
                        onClick = onApply,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(issue.fixTitle.ifBlank { "Apply Fix" }, fontSize = 11.sp)
                    }
                }
            }
            Text(
                text = issue.message,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
            if (issue.originalCode.isNotBlank()) {
                Text(
                    text = "- ${issue.originalCode}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = ext.danger,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(ext.dangerContainer.copy(alpha = 0.45f))
                        .padding(6.dp)
                )
            }
            if (issue.suggestedFix.isNotBlank()) {
                Text(
                    text = "+ ${issue.suggestedFix}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = ext.success,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(ext.successContainer.copy(alpha = 0.45f))
                        .padding(6.dp)
                )
            }
        }
    }
}
