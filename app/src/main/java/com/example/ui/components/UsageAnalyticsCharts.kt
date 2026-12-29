package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.tools.ProviderUsageBreakdown
import com.example.core.tools.SessionAnalyticsCalculator
import com.example.core.tools.SessionUsagePoint
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import java.util.Locale
import kotlin.math.roundToInt

enum class AnalyticsChartMode(val label: String) {
    TOKENS("Tokens"),
    COST("API Cost"),
    COMPARE("Dual")
}

/**
 * Interactive multi-provider stacked/grouped bar chart for token consumption & API costs
 * built natively with Jetpack Compose Canvas (Android equivalent to Recharts ResponsiveContainer + BarChart).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProviderUsageComboChartCard(
    breakdowns: List<ProviderUsageBreakdown>,
    onEditRate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    var mode by remember { mutableIntStateOf(0) } // 0=Tokens, 1=Cost, 2=Dual
    var selectedIdx by remember(breakdowns.size) { mutableIntStateOf(0) }
    val chartMode = AnalyticsChartMode.entries[mode]

    val inputColor = MaterialTheme.colorScheme.primary
    val outputColor = ext.success
    val reasoningColor = ext.reasoning
    val costColor = ext.warning
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)
    val highlightBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)

    val safeSelectedIdx = selectedIdx.coerceIn(0, (breakdowns.size - 1).coerceAtLeast(0))
    val selected = breakdowns.getOrNull(safeSelectedIdx)

    GlassSurfaceCard(modifier = modifier.fillMaxWidth().testTag("analytics_provider_chart")) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.BarChart, contentDescription = null, tint = inputColor, modifier = Modifier.size(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Provider Token & Cost Chart", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${breakdowns.size} configured provider(s) • tap any bar to inspect",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnalyticsChartMode.entries.forEachIndexed { idx, entry ->
                    FilterChip(
                        selected = mode == idx,
                        onClick = { mode = idx },
                        label = { Text(entry.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("analytics_chart_mode_${entry.name.lowercase(Locale.ROOT)}")
                    )
                }
            }

            if (breakdowns.isEmpty()) {
                Text(
                    "Add an LLM provider profile to visualize token consumption and cost comparison.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val maxTokens = breakdowns.maxOf { it.totalTokens }.coerceAtLeast(1).toFloat()
                val maxCost = breakdowns.maxOf { it.estimatedCostUsd }.coerceAtLeast(0.0001).toFloat()

                val topAxisLabel = when (chartMode) {
                    AnalyticsChartMode.TOKENS -> SessionAnalyticsCalculator.formatCompactTokens(maxTokens.toInt())
                    AnalyticsChartMode.COST -> SessionAnalyticsCalculator.formatUsd(maxCost.toDouble())
                    AnalyticsChartMode.COMPARE -> "100%"
                }
                val midAxisLabel = when (chartMode) {
                    AnalyticsChartMode.TOKENS -> SessionAnalyticsCalculator.formatCompactTokens((maxTokens / 2f).toInt())
                    AnalyticsChartMode.COST -> SessionAnalyticsCalculator.formatUsd(maxCost / 2.0)
                    AnalyticsChartMode.COMPARE -> "50%"
                }

                // Y-axis + horizontally scrollable bar plot
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(
                        modifier = Modifier
                            .width(46.dp)
                            .height(142.dp)
                            .padding(end = 4.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(topAxisLabel, fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        Text(midAxisLabel, fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        Text("0", fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    val colWidth = 68.dp
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        breakdowns.forEachIndexed { idx, item ->
                            val isSelected = idx == safeSelectedIdx
                            Column(
                                modifier = Modifier
                                    .width(colWidth)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) highlightBg else Color.Transparent)
                                    .clickable { selectedIdx = idx }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                ) {
                                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                                    listOf(0.05f, 0.5f, 0.96f).forEach { frac ->
                                        val y = size.height * frac
                                        drawLine(
                                            color = gridColor,
                                            start = Offset(0f, y),
                                            end = Offset(size.width, y),
                                            strokeWidth = 1.dp.toPx(),
                                            pathEffect = if (frac < 0.95f) dashEffect else null
                                        )
                                    }

                                    val usableH = size.height * 0.90f
                                    val baselineY = size.height * 0.96f
                                    val barRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                                    when (chartMode) {
                                        AnalyticsChartMode.TOKENS -> {
                                            val barW = (size.width * 0.52f).coerceAtLeast(14.dp.toPx())
                                            val x = (size.width - barW) / 2f
                                            val totalH = if (item.totalTokens == 0) 3.dp.toPx()
                                            else ((item.totalTokens / maxTokens) * usableH).coerceAtLeast(6.dp.toPx())
                                            val inH = if (item.totalTokens > 0) totalH * (item.inputTokens.toFloat() / item.totalTokens) else 0f
                                            val outH = if (item.totalTokens > 0) totalH * (item.outputTokens.toFloat() / item.totalTokens) else 0f
                                            val reasH = (totalH - inH - outH).coerceAtLeast(0f)

                                            if (item.totalTokens == 0) {
                                                drawRoundRect(
                                                    color = gridColor,
                                                    topLeft = Offset(x, baselineY - totalH),
                                                    size = Size(barW, totalH),
                                                    cornerRadius = barRadius
                                                )
                                            } else {
                                                var curTop = baselineY
                                                if (inH > 0f) {
                                                    curTop -= inH
                                                    drawRect(color = inputColor, topLeft = Offset(x, curTop), size = Size(barW, inH))
                                                }
                                                if (outH > 0f) {
                                                    curTop -= outH
                                                    drawRect(color = outputColor, topLeft = Offset(x, curTop), size = Size(barW, outH))
                                                }
                                                if (reasH > 0f) {
                                                    curTop -= reasH
                                                    drawRoundRect(
                                                        color = reasoningColor,
                                                        topLeft = Offset(x, curTop),
                                                        size = Size(barW, reasH),
                                                        cornerRadius = barRadius
                                                    )
                                                }
                                            }
                                        }
                                        AnalyticsChartMode.COST -> {
                                            val barW = (size.width * 0.52f).coerceAtLeast(14.dp.toPx())
                                            val x = (size.width - barW) / 2f
                                            val totalH = if (item.estimatedCostUsd <= 0.0) 3.dp.toPx()
                                            else ((item.estimatedCostUsd.toFloat() / maxCost) * usableH).coerceAtLeast(6.dp.toPx())
                                            val inShare = if (item.estimatedCostUsd > 0.0) (item.inputCostUsd / item.estimatedCostUsd).toFloat() else 0f
                                            val inH = totalH * inShare
                                            val outH = (totalH - inH).coerceAtLeast(0f)
                                            if (item.estimatedCostUsd <= 0.0) {
                                                drawRoundRect(
                                                    color = gridColor,
                                                    topLeft = Offset(x, baselineY - totalH),
                                                    size = Size(barW, totalH),
                                                    cornerRadius = barRadius
                                                )
                                            } else {
                                                var curTop = baselineY
                                                if (inH > 0f) {
                                                    curTop -= inH
                                                    drawRect(color = inputColor, topLeft = Offset(x, curTop), size = Size(barW, inH))
                                                }
                                                if (outH > 0f) {
                                                    curTop -= outH
                                                    drawRoundRect(
                                                        color = costColor,
                                                        topLeft = Offset(x, curTop),
                                                        size = Size(barW, outH),
                                                        cornerRadius = barRadius
                                                    )
                                                }
                                            }
                                        }
                                        AnalyticsChartMode.COMPARE -> {
                                            val gap = 4.dp.toPx()
                                            val singleW = ((size.width * 0.72f - gap) / 2f).coerceAtLeast(8.dp.toPx())
                                            val startX = (size.width - (singleW * 2f + gap)) / 2f
                                            val tokH = if (item.totalTokens == 0) 3.dp.toPx()
                                            else ((item.totalTokens / maxTokens) * usableH).coerceAtLeast(6.dp.toPx())
                                            val usdH = if (item.estimatedCostUsd <= 0.0) 3.dp.toPx()
                                            else ((item.estimatedCostUsd.toFloat() / maxCost) * usableH).coerceAtLeast(6.dp.toPx())
                                            drawRoundRect(
                                                color = if (item.totalTokens > 0) inputColor else gridColor,
                                                topLeft = Offset(startX, baselineY - tokH),
                                                size = Size(singleW, tokH),
                                                cornerRadius = barRadius
                                            )
                                            drawRoundRect(
                                                color = if (item.estimatedCostUsd > 0.0) costColor else gridColor,
                                                topLeft = Offset(startX + singleW + gap, baselineY - usdH),
                                                size = Size(singleW, usdH),
                                                cornerRadius = barRadius
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = item.label,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 9.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Chart Legend
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    when (chartMode) {
                        AnalyticsChartMode.TOKENS -> {
                            ChartLegendDot("Input", inputColor)
                            ChartLegendDot("Output", outputColor)
                            ChartLegendDot("Reasoning", reasoningColor)
                        }
                        AnalyticsChartMode.COST -> {
                            ChartLegendDot("Input $", inputColor)
                            ChartLegendDot("Output/Reason $", costColor)
                        }
                        AnalyticsChartMode.COMPARE -> {
                            ChartLegendDot("Tokens (rel.)", inputColor)
                            ChartLegendDot("Spend USD (rel.)", costColor)
                        }
                    }
                }

                // Recharts-style Interactive Hover/Tap Tooltip Card
                if (selected != null) {
                    Surface(
                        color = ext.codeSurface,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                            .testTag("analytics_chart_tooltip")
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(selected.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${selected.modelName} • ${selected.sessionsCount} task(s)",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (selected.isConfigured) {
                                    TextButton(onClick = { onEditRate(selected.providerId) }) {
                                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Rate", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.6f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "In ${SessionAnalyticsCalculator.formatCompactTokens(selected.inputTokens)} • Out ${SessionAnalyticsCalculator.formatCompactTokens(selected.outputTokens)} • Reas ${SessionAnalyticsCalculator.formatCompactTokens(selected.reasoningTokens)}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    SessionAnalyticsCalculator.formatUsd(selected.estimatedCostUsd),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.success
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Donut share chart comparing provider share of tokens or API spend.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProviderShareDonutCard(
    breakdowns: List<ProviderUsageBreakdown>,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    var byCost by remember { mutableIntStateOf(0) } // 0=Tokens, 1=Cost
    val palette = listOf(
        MaterialTheme.colorScheme.primary,
        ext.success,
        ext.warning,
        ext.reasoning,
        MaterialTheme.colorScheme.tertiary,
        ext.danger
    )
    val nonZero = remember(breakdowns, byCost) {
        breakdowns.filter { if (byCost == 1) it.estimatedCostUsd > 0.0 else it.totalTokens > 0 }
    }
    val totalValue = remember(nonZero, byCost) {
        if (byCost == 1) nonZero.sumOf { it.estimatedCostUsd } else nonZero.sumOf { it.totalTokens.toDouble() }
    }

    GlassSurfaceCard(modifier = modifier.fillMaxWidth().testTag("analytics_share_donut")) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.PieChart, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("Provider Share", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = byCost == 0, onClick = { byCost = 0 }, label = { Text("Tokens", style = MaterialTheme.typography.labelSmall) })
                    FilterChip(selected = byCost == 1, onClick = { byCost = 1 }, label = { Text("Cost", style = MaterialTheme.typography.labelSmall) })
                }
            }

            if (nonZero.isEmpty() || totalValue <= 0.0) {
                Text(
                    if (byCost == 1) "No estimated API spend recorded yet across providers."
                    else "Run a task with any provider to see token share.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier.size(116.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val trackBg = MaterialTheme.colorScheme.surfaceVariant
                        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                            val strokeW = 16.dp.toPx()
                            drawArc(
                                color = trackBg,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(width = strokeW)
                            )
                            var startAngle = -90f
                            val gapDeg = if (nonZero.size > 1) 2.5f else 0f
                            nonZero.forEachIndexed { idx, item ->
                                val raw = if (byCost == 1) item.estimatedCostUsd else item.totalTokens.toDouble()
                                val sweep = ((raw / totalValue) * 360.0).toFloat()
                                val drawSweep = (sweep - gapDeg).coerceAtLeast(1.5f)
                                drawArc(
                                    color = palette[idx % palette.size],
                                    startAngle = startAngle,
                                    sweepAngle = drawSweep,
                                    useCenter = false,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Butt)
                                )
                                startAngle += sweep
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (byCost == 1) SessionAnalyticsCalculator.formatUsd(totalValue)
                                else SessionAnalyticsCalculator.formatCompactTokens(totalValue.roundToInt()),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (byCost == 1) "total $" else "tokens",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        nonZero.take(5).forEachIndexed { idx, item ->
                            val raw = if (byCost == 1) item.estimatedCostUsd else item.totalTokens.toDouble()
                            val pct = ((raw / totalValue) * 100.0).roundToInt()
                            val valLabel = if (byCost == 1) SessionAnalyticsCalculator.formatUsd(item.estimatedCostUsd)
                            else SessionAnalyticsCalculator.formatCompactTokens(item.totalTokens)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(palette[idx % palette.size])
                                )
                                Text(
                                    item.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "$pct% • $valLabel",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Area / Line trend chart showing recent session token consumption & cost trajectory.
 */
@Composable
fun SessionTrendAreaChartCard(
    points: List<SessionUsagePoint>,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) return
    val ext = LocalAnvilColors.current
    var selectedIndex by remember(points.size) { mutableIntStateOf((points.size - 1).coerceAtLeast(0)) }
    val safeIdx = selectedIndex.coerceIn(0, points.lastIndex)
    val activePoint = points[safeIdx]
    val lineColor = ext.success
    val activeDotColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)

    GlassSurfaceCard(modifier = modifier.fillMaxWidth().testTag("analytics_session_trend")) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.ShowChart, contentDescription = null, tint = lineColor, modifier = Modifier.size(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Session Usage Trajectory", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Tap chart points to inspect recent session tokens & cost",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val maxTok = points.maxOf { it.totalTokens }.coerceAtLeast(1).toFloat()
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .pointerInput(points.size) {
                        detectTapGestures { tap ->
                            if (points.size == 1) {
                                selectedIndex = 0
                            } else {
                                val pad = 12.dp.toPx()
                                val usableW = (size.width - pad * 2).coerceAtLeast(1f)
                                val normX = ((tap.x - pad) / usableW).coerceIn(0f, 1f)
                                selectedIndex = (normX * (points.size - 1)).roundToInt().coerceIn(0, points.lastIndex)
                            }
                        }
                    }
            ) {
                val padX = 12.dp.toPx()
                val padY = 10.dp.toPx()
                val usableW = (size.width - padX * 2).coerceAtLeast(1f)
                val usableH = (size.height - padY * 2).coerceAtLeast(1f)
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                drawLine(gridColor, Offset(padX, padY), Offset(size.width - padX, padY), strokeWidth = 1f, pathEffect = dash)
                drawLine(gridColor, Offset(padX, size.height - padY), Offset(size.width - padX, size.height - padY), strokeWidth = 1f)

                val coords = points.mapIndexed { idx, pt ->
                    val x = if (points.size == 1) size.width / 2f else padX + usableW * (idx.toFloat() / (points.size - 1))
                    val y = size.height - padY - ((pt.totalTokens / maxTok).coerceIn(0.04f, 1f) * usableH)
                    Offset(x, y)
                }

                if (coords.size > 1) {
                    val linePath = Path().apply {
                        moveTo(coords.first().x, coords.first().y)
                        coords.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    val areaPath = Path().apply {
                        addPath(linePath)
                        lineTo(coords.last().x, size.height - padY)
                        lineTo(coords.first().x, size.height - padY)
                        close()
                    }
                    drawPath(
                        path = areaPath,
                        brush = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.28f), Color.Transparent))
                    )
                    drawPath(
                        path = linePath,
                        color = lineColor,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                val selCoord = coords[safeIdx]
                drawLine(
                    color = lineColor.copy(alpha = 0.45f),
                    start = Offset(selCoord.x, padY),
                    end = Offset(selCoord.x, size.height - padY),
                    strokeWidth = 1.2.dp.toPx(),
                    pathEffect = dash
                )
                coords.forEachIndexed { idx, pt ->
                    drawCircle(
                        color = if (idx == safeIdx) activeDotColor else lineColor,
                        radius = if (idx == safeIdx) 4.5.dp.toPx() else 2.8.dp.toPx(),
                        center = pt
                    )
                }
            }

            Surface(
                color = ext.codeSurface,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(activePoint.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${activePoint.providerLabel} • Step ${activePoint.stepCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "${SessionAnalyticsCalculator.formatCompactTokens(activePoint.totalTokens)} tok",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            SessionAnalyticsCalculator.formatUsd(activePoint.estimatedCostUsd),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = ext.success
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
