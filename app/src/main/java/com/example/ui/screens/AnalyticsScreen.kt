package com.example.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import com.example.core.model.BudgetAlertConfig
import com.example.core.model.ProviderPricingRate
import com.example.core.model.ProviderProfile
import com.example.core.tools.AnalyticsSnapshot
import com.example.core.tools.MultiProviderTelemetryState
import com.example.core.tools.SessionAnalyticsCalculator
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.ProviderShareDonutCard
import com.example.ui.components.ProviderUsageComboChartCard
import com.example.ui.components.SessionTrendAreaChartCard
import com.example.ui.components.StudioEmptyState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyticsScreen(
    snapshot: AnalyticsSnapshot,
    providers: List<ProviderProfile>,
    customRates: Map<String, ProviderPricingRate>,
    onUpdateRate: (providerId: String, rate: ProviderPricingRate) -> Unit,
    budgetConfig: BudgetAlertConfig = BudgetAlertConfig(),
    monthToDateSpendUsd: Double = snapshot.estimatedTotalCostUsd,
    onOpenBudgetSettings: () -> Unit = {},
    telemetryState: MultiProviderTelemetryState = MultiProviderTelemetryState(),
    onClearLiveTelemetry: () -> Unit = {}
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

        // Active Multi-Provider Endpoint Session Telemetry
        item {
            val pulseTransition = rememberInfiniteTransition(label = "endpoint_live_pulse")
            val pulseAlpha by pulseTransition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(750),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "pulse_alpha"
            )
            GlassSurfaceCard(
                accentBorder = if (telemetryState.totalActiveCalls > 0) ext.success.copy(alpha = 0.65f) else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("analytics_live_endpoint_card")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    if (telemetryState.totalActiveCalls > 0) ext.success.copy(alpha = pulseAlpha)
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                )
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Active Multi-Provider Endpoints",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                if (telemetryState.totalActiveCalls > 0) {
                                    "${telemetryState.totalActiveCalls} live request(s) across ${telemetryState.endpointSummaries.size} endpoint(s)"
                                } else {
                                    "${telemetryState.endpointSummaries.size} endpoint(s) tracked this app session"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (telemetryState.totalActiveCalls > 0) ext.success else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (telemetryState.recentCalls.isNotEmpty()) {
                            TextButton(
                                onClick = onClearLiveTelemetry,
                                modifier = Modifier.testTag("analytics_clear_live_telemetry")
                            ) { Text("Clear") }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LiveMetricBox(
                            label = "SESSION TOK",
                            value = SessionAnalyticsCalculator.formatCompactTokens(telemetryState.totalSessionTokens),
                            sub = if (telemetryState.totalCachedTokens > 0) {
                                "${SessionAnalyticsCalculator.formatCompactTokens(telemetryState.totalCachedTokens)} cached"
                            } else {
                                "${telemetryState.totalRequests} req"
                            },
                            tint = inputColor,
                            modifier = Modifier.weight(1f)
                        )
                        LiveMetricBox(
                            label = "EST. SPEND",
                            value = SessionAnalyticsCalculator.formatUsd(telemetryState.totalSessionCostUsd),
                            sub = "With cache disc.",
                            tint = outputColor,
                            modifier = Modifier.weight(1f)
                        )
                        LiveMetricBox(
                            label = "BURN RATE",
                            value = "${SessionAnalyticsCalculator.formatUsd(telemetryState.combinedHourlyBurnUsd)}/h",
                            sub = "${telemetryState.totalActiveCalls} active",
                            tint = if (telemetryState.combinedHourlyBurnUsd > 0.5) ext.warning else reasoningColor,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (telemetryState.endpointSummaries.isEmpty()) {
                        Text(
                            "No endpoint calls recorded yet in this app run. Every Agent, Arena, Council, Lint, Refactor, and Test generation request appears here live.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        telemetryState.endpointSummaries.forEach { ep ->
                            val epProvider = providers.find { it.id == ep.providerId }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = 0.8.dp,
                                        color = if (ep.activeCallCount > 0) ext.success.copy(alpha = 0.5f) else ext.borderSubtle,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    "${ep.providerName} • ${ep.modelName}",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (ep.activeCallCount > 0) {
                                                    Surface(
                                                        color = ext.success.copy(alpha = 0.16f),
                                                        shape = RoundedCornerShape(6.dp)
                                                    ) {
                                                        Text(
                                                            "${ep.activeCallCount} LIVE",
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = ext.success,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                "${ep.apiStyleLabel} • ${ep.endpointUrl}",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                SessionAnalyticsCalculator.formatUsd(ep.estimatedCostUsd),
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = outputColor,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                "${SessionAnalyticsCalculator.formatCompactTokens(ep.totalTokens)} tok",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            "In ${SessionAnalyticsCalculator.formatCompactTokens(ep.inputTokens)} • Out ${SessionAnalyticsCalculator.formatCompactTokens(ep.outputTokens + ep.liveEstimatedTokens)}" +
                                                (if (ep.reasoningTokens > 0) " • Reas ${SessionAnalyticsCalculator.formatCompactTokens(ep.reasoningTokens)}" else "") +
                                                (if (ep.cachedTokens > 0) " • Cache ${SessionAnalyticsCalculator.formatCompactTokens(ep.cachedTokens)}" else ""),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val perfLabel = buildString {
                                            append("${ep.totalRequests} req")
                                            if (ep.avgLatencyMs > 0L) append(" • ${ep.avgLatencyMs}ms")
                                            if (ep.tokensPerSecond > 0.1) append(String.format(Locale.US, " • %.1f tok/s", ep.tokensPerSecond))
                                            if (ep.hourlyBurnRateUsd > 0.0) append(" • ${SessionAnalyticsCalculator.formatUsd(ep.hourlyBurnRateUsd)}/h")
                                            if (ep.failedRequests > 0) append(" • ${ep.failedRequests} err")
                                        }
                                        Text(
                                            perfLabel,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    if (ep.recentOperations.isNotEmpty() || epProvider != null) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                ep.recentOperations.joinToString(" • "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (epProvider != null) {
                                                TextButton(
                                                    onClick = { editingProvider = epProvider },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                ) {
                                                    Text("Edit Rate", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val ledgerCalls = (telemetryState.activeCalls + telemetryState.recentCalls).take(6)
                        if (ledgerCalls.isNotEmpty()) {
                            HorizontalDivider(color = ext.borderSubtle)
                            Text(
                                "RECENT ENDPOINT CALLS",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            ledgerCalls.forEach { call ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (call.isActive) "LIVE" else if (call.error != null) "ERR" else "OK",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = when {
                                            call.isActive -> ext.success
                                            call.error != null -> ext.danger
                                            else -> MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.width(34.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "${call.kind.label} • ${call.providerName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            call.error ?: "${call.modelName} • ${if (call.streaming) "SSE" else "SYNC"} • ${call.latencyMs}ms",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            color = if (call.error != null) ext.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            "${SessionAnalyticsCalculator.formatCompactTokens(call.effectiveTotalTokens)} tok",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            SessionAnalyticsCalculator.formatUsd(call.estimatedCostUsd),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            color = outputColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            val cap = budgetConfig.monthlySpendWarnUsd.coerceAtLeast(0.01)
            val ratio = (monthToDateSpendUsd / cap).toFloat().coerceIn(0f, 1f)
            val ratioColor = when {
                !budgetConfig.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                ratio >= 1f -> ext.danger
                ratio >= 0.8f -> ext.warning
                else -> ext.success
            }
            GlassSurfaceCard(
                accentBorder = if (budgetConfig.enabled && ratio >= 0.8f) ratioColor.copy(alpha = 0.55f) else null,
                modifier = Modifier.fillMaxWidth().testTag("analytics_budget_guard_card")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Budget Threshold Guard", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (budgetConfig.enabled) {
                                "Month-to-date ${SessionAnalyticsCalculator.formatUsd(monthToDateSpendUsd)} / ${SessionAnalyticsCalculator.formatUsd(cap)} • Task warn ${SessionAnalyticsCalculator.formatUsd(budgetConfig.taskWarnCostUsd)}"
                            } else {
                                "Budget alerts currently paused in Settings."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onOpenBudgetSettings) { Text("Alerts") }
                }
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { ratio },
                    color = ratioColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                )
            }
        }

        // Token Distribution Stacked Bar Chart
        item {
            GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

        // Interactive Multi-Provider Consumption & Cost Chart
        item {
            ProviderUsageComboChartCard(
                breakdowns = snapshot.byProvider,
                onEditRate = { pid -> editingProvider = providers.find { it.id == pid } }
            )
        }

        // Provider Share Donut & Session Trend Area Chart
        item {
            ProviderShareDonutCard(breakdowns = snapshot.byProvider)
        }

        if (snapshot.sessionTrend.isNotEmpty()) {
            item {
                SessionTrendAreaChartCard(points = snapshot.sessionTrend)
            }
        }

        // Per-Provider Usage Bars & Rate Editor
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Configured Providers (${snapshot.byProvider.size})", style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Outlined.AttachMoney, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }

        if (snapshot.byProvider.isEmpty()) {
            item {
                StudioEmptyState(
                    icon = Icons.Outlined.AttachMoney,
                    title = "No provider usage yet",
                    subtitle = "Run a task with any provider to see token distribution and estimated spend here."
                )
            }
        } else {
            val maxProvTokens = snapshot.byProvider.maxOf { it.totalTokens }.coerceAtLeast(1).toFloat()
            items(snapshot.byProvider, key = { it.providerId }) { item ->
                val provObj = providers.find { it.id == item.providerId }
                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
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
    GlassSurfaceCard(modifier = modifier, accentBorder = accent.copy(alpha = 0.28f)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
private fun LiveMetricBox(
    label: String,
    value: String,
    sub: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.border(0.5.dp, tint.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = tint,
                maxLines = 1
            )
            Text(sub, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
