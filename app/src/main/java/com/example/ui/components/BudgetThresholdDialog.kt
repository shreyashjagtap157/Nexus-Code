package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.tools.BudgetAlertSeverity
import com.example.core.tools.SessionAnalyticsCalculator
import com.example.ui.PendingBudgetPrompt
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetThresholdDialog(
    pending: PendingBudgetPrompt,
    onConfirmRun: () -> Unit,
    onSwitchProvider: (String) -> Unit,
    onCapTokensAndRun: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalAnvilColors.current
    val assess = pending.assessment
    val isCritical = assess.severity == BudgetAlertSeverity.CRITICAL
    val accentColor = if (isCritical) ext.danger else ext.warning

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .border(1.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
                .testTag("budget_threshold_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .heightIn(max = 580.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = accentColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            Icons.Outlined.WarningAmber,
                            contentDescription = "Budget threshold warning",
                            tint = accentColor,
                            modifier = Modifier.padding(8.dp).size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isCritical) "Critical Budget Alert" else "Expensive Run Warning",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                        Text(
                            "${pending.runKind.label} • ${pending.primaryProvider.displayName} (${pending.primaryProvider.modelName})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Cost & token forecast summary row
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MetricColumn(
                            label = "EST. COST",
                            value = SessionAnalyticsCalculator.formatUsd(assess.projectedRunCostUsd),
                            tint = accentColor
                        )
                        MetricColumn(
                            label = "MAX CEILING",
                            value = SessionAnalyticsCalculator.formatUsd(assess.projectedMaxRunCostUsd),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        MetricColumn(
                            label = "EST. TOKENS",
                            value = "~${SessionAnalyticsCalculator.formatCompactTokens(assess.estimatedProjectedRunTokens)}",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        MetricColumn(
                            label = "MONTH SPEND",
                            value = SessionAnalyticsCalculator.formatUsd(assess.monthToDateSpendUsd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Prompt preview
                if (pending.promptText.isNotBlank()) {
                    Text(
                        "Task: ${pending.promptText.take(140)}${if (pending.promptText.length > 140) "…" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Threshold reasons
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    assess.reasons.forEach { r ->
                        val reasonTint = if (r.severity == BudgetAlertSeverity.CRITICAL) ext.danger else ext.warning
                        Surface(
                            color = reasonTint.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, reasonTint.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    "${r.category.label.uppercase()} • ${r.title}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = reasonTint
                                )
                                Text(
                                    r.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Cost-saving alternative or token cap actions
                val alt = assess.recommendedProvider
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (alt != null) {
                        FilledTonalButton(
                            onClick = { onSwitchProvider(alt.id) },
                            modifier = Modifier.testTag("budget_switch_provider_button")
                        ) {
                            Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Use ${alt.displayName} (~${SessionAnalyticsCalculator.formatUsd(assess.recommendedProviderCostUsd)})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (assess.estimatedProjectedRunTokens > 45_000) {
                        OutlinedButton(
                            onClick = { onCapTokensAndRun(40_000) },
                            modifier = Modifier.testTag("budget_cap_tokens_button")
                        ) {
                            Text("Cap @ 40k Tok & Run")
                        }
                    }
                }

                // Primary Confirm / Cancel footer
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("budget_cancel_run_button")
                    ) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onConfirmRun,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isCritical) ext.danger else MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("budget_confirm_run_button")
                    ) {
                        Text("Proceed Anyway")
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricColumn(
    label: String,
    value: String,
    tint: androidx.compose.ui.graphics.Color
) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 9.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = tint
        )
    }
}
