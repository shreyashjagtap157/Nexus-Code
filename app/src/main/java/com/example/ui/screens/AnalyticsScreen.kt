package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.ProviderPricingRate
import com.example.core.model.ProviderProfile
import com.example.core.tools.AnalyticsSnapshot
import com.example.core.tools.SessionAnalyticsCalculator
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

@Composable
fun AnalyticsScreen(
    snapshot: AnalyticsSnapshot,
    providers: List<ProviderProfile>,
    customRates: Map<String, ProviderPricingRate>,
    onUpdateRate: (providerId: String, rate: ProviderPricingRate) -> Unit
) {
    val ext = LocalAnvilColors.current
    var editingProvider by remember { mutableStateOf<ProviderProfile?>(null) }

    editingProvider?.let { p ->
        val existing = customRates[p.id] ?: SessionAnalyticsCalculator.defaultRateFor(p)
        var inDraft by remember(p.id) { mutableStateOf(existing.inputPerMillionUsd.toString()) }
        var outDraft by remember(p.id) { mutableStateOf(existing.outputPerMillionUsd.toString()) }
        AlertDialog(
            onDismissRequest = { editingProvider = null },
            title = { Text("Pricing: ${p.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Stored locally on device for estimated cost only. No billing API calls are made.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = inDraft,
                        onValueChange = { inDraft = it },
                        label = { Text("Input USD / 1M tokens") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = outDraft,
                        onValueChange = { outDraft = it },
                        label = { Text("Output & Reasoning USD / 1M") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val inVal = inDraft.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    val outVal = outDraft.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    onUpdateRate(p.id, ProviderPricingRate(inVal, outVal))
                    editingProvider = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingProvider = null }) { Text("Cancel") } }
        )
    }

    val inputColor = MaterialTheme.colorScheme.primary
    val outputColor = ext.success
    val reasoningColor = ext.reasoning

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("analytics_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Session Analytics", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Local token accounting and cost estimates computed strictly from on-device history.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 2x2 KPI Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiCard(
                        label = "TOTAL TOKENS",
                        value = SessionAnalyticsCalculator.formatCompactTokens(snapshot.totalTokens),
                        sub = "${snapshot.totalSessions} session(s)",
                        accent = inputColor,
                        modifier = Modifier.weight(1f)
                    )
                    KpiCard(
                        label = "EST. COST",
                        value = SessionAnalyticsCalculator.formatUsd(snapshot.estimatedTotalCostUsd),
                        sub = "Local rates",
                        accent = outputColor,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiCard(
                        label = "AGENT STEPS",
                        value = "${snapshot.totalSteps}",
                        sub = "${snapshot.completedSessions} completed",
                        accent = reasoningColor,
                        modifier = Modifier.weight(1f)
                    )
                    KpiCard(
                        label = "FILE CHANGES",
                        value = "${snapshot.totalChangesApplied}",
                        sub = "${snapshot.totalUndos} undo(s)",
                        accent = ext.warning,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Token Distribution Stacked Bar Chart
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Token Breakdown", style = MaterialTheme.typography.titleMedium)
                    val total = snapshot.totalTokens.coerceAtLeast(1).toFloat()
                    val trackBg = MaterialTheme.colorScheme.surfaceVariant
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(18.dp)
                    ) {
                        drawRoundRect(color = trackBg, cornerRadius = CornerRadius(9.dp.toPx()))
                        if (snapshot.totalTokens > 0) {
                            val inW = (snapshot.totalInputTokens / total) * size.width
                            val outW = (snapshot.totalOutputTokens / total) * size.width
                            val reasW = (snapshot.totalReasoningTokens / total) * size.width
                            var x = 0f
                            if (inW > 0f) {
                                drawRect(color = inputColor, topLeft = Offset(x, 0f), size = Size(inW, size.height))
                                x += inW
                            }
                            if (outW > 0f) {
                                drawRect(color = outputColor, topLeft = Offset(x, 0f), size = Size(outW, size.height))
                                x += outW
                            }
                            if (reasW > 0f) {
                                drawRect(color = reasoningColor, topLeft = Offset(x, 0f), size = Size(reasW, size.height))
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                        LegendChip("Input", SessionAnalyticsCalculator.formatCompactTokens(snapshot.totalInputTokens), inputColor)
                        LegendChip("Output", SessionAnalyticsCalculator.formatCompactTokens(snapshot.totalOutputTokens), outputColor)
                        LegendChip("Reasoning", SessionAnalyticsCalculator.formatCompactTokens(snapshot.totalReasoningTokens), reasoningColor)
                    }
                }
            }
        }

        // Per-Provider Usage Bars
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Usage by Provider", style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Outlined.AttachMoney, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }

        if (snapshot.byProvider.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
                ) {
                    Text(
                        "Run a task with any provider to see token distribution and estimated spend here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            val maxProvTokens = snapshot.byProvider.maxOf { it.totalTokens }.coerceAtLeast(1).toFloat()
            items(snapshot.byProvider, key = { it.providerId }) { item ->
                val provObj = providers.find { it.id == item.providerId }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${item.modelName} • ${item.sessionsCount} task(s)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    SessionAnalyticsCalculator.formatUsd(item.estimatedCostUsd),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = outputColor,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "${SessionAnalyticsCalculator.formatCompactTokens(item.totalTokens)} tok",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val trackBg = MaterialTheme.colorScheme.surfaceVariant
                        Canvas(modifier = Modifier.fillMaxWidth().height(8.dp)) {
                            drawRoundRect(color = trackBg, cornerRadius = CornerRadius(4.dp.toPx()))
                            val ratio = (item.totalTokens / maxProvTokens).coerceIn(0f, 1f)
                            if (ratio > 0f) {
                                drawRoundRect(
                                    color = inputColor,
                                    size = Size(size.width * ratio, size.height),
                                    cornerRadius = CornerRadius(4.dp.toPx())
                                )
                            }
                        }
                        if (provObj != null) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                OutlinedButton(onClick = { editingProvider = provObj }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Edit Rate")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (snapshot.activeSessionsWithUsage.isNotEmpty()) {
            item {
                HorizontalDivider()
                Spacer(Modifier.height(4.dp))
                Text("Top Sessions by Tokens", style = MaterialTheme.typography.titleMedium)
            }
            items(snapshot.activeSessionsWithUsage, key = { it.id }) { sess ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sess.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Step ${sess.stepCount} • ${sess.usage.inputTokens} in / ${sess.usage.outputTokens} out", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            "${SessionAnalyticsCalculator.formatCompactTokens(sess.usage.totalTokens)} tok",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LegendChip(label: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(modifier = Modifier.size(8.dp)) { drawCircle(color = color) }
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
