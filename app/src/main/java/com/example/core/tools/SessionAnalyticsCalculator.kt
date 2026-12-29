package com.example.core.tools

import com.example.core.model.JournalEntry
import com.example.core.model.ProviderPricingRate
import com.example.core.model.ProviderProfile
import com.example.core.model.SessionStatus
import com.example.core.model.TaskSession

data class ProviderUsageBreakdown(
    val providerId: String,
    val label: String,
    val modelName: String,
    val sessionsCount: Int,
    val inputTokens: Int,
    val outputTokens: Int,
    val reasoningTokens: Int,
    val estimatedCostUsd: Double,
    val inputCostUsd: Double = 0.0,
    val outputCostUsd: Double = 0.0,
    val isConfigured: Boolean = true
) {
    val totalTokens: Int get() = inputTokens + outputTokens + reasoningTokens
}

data class SessionUsagePoint(
    val sessionId: String,
    val title: String,
    val providerLabel: String,
    val totalTokens: Int,
    val estimatedCostUsd: Double,
    val stepCount: Int,
    val updatedAtMs: Long
)

data class AnalyticsSnapshot(
    val totalSessions: Int,
    val completedSessions: Int,
    val totalSteps: Int,
    val totalInputTokens: Int,
    val totalOutputTokens: Int,
    val totalReasoningTokens: Int,
    val totalChangesApplied: Int,
    val totalUndos: Int,
    val estimatedTotalCostUsd: Double,
    val byProvider: List<ProviderUsageBreakdown>,
    val activeSessionsWithUsage: List<TaskSession>,
    val sessionTrend: List<SessionUsagePoint> = emptyList()
) {
    val totalTokens: Int get() = totalInputTokens + totalOutputTokens + totalReasoningTokens
}

object SessionAnalyticsCalculator {

    fun defaultRateFor(provider: ProviderProfile): ProviderPricingRate =
        EndpointCostEstimator.resolveRateByModel(provider.modelName, provider.baseUrl)

    fun compute(
        sessions: List<TaskSession>,
        providers: List<ProviderProfile>,
        journalEntries: List<JournalEntry>,
        customRates: Map<String, ProviderPricingRate>
    ): AnalyticsSnapshot {
        val providerMap = providers.associateBy { it.id }
        val grouped = sessions.groupBy { it.providerId }
        val allProviderIds = (providers.map { it.id } + grouped.keys).distinct()

        val breakdowns = allProviderIds.map { pid ->
            val list = grouped[pid].orEmpty()
            val p = providerMap[pid]
            val rate = customRates[pid] ?: p?.let { defaultRateFor(it) } ?: ProviderPricingRate(0.0, 0.0)
            val inTok = list.sumOf { it.usage.inputTokens }
            val outTok = list.sumOf { it.usage.outputTokens }
            val reasTok = list.sumOf { it.usage.reasoningTokens }
            val cachedTok = list.sumOf { it.usage.cachedTokens.coerceIn(0, it.usage.inputTokens.coerceAtLeast(0)) }
            val uncachedIn = (inTok - cachedTok).coerceAtLeast(0)
            val inCost = (uncachedIn / 1_000_000.0) * rate.inputPerMillionUsd +
                (cachedTok / 1_000_000.0) * (rate.inputPerMillionUsd * 0.25)
            val outCost = ((outTok + reasTok) / 1_000_000.0) * rate.outputPerMillionUsd
            ProviderUsageBreakdown(
                providerId = pid,
                label = p?.displayName ?: "Unlinked Provider",
                modelName = p?.modelName ?: "—",
                sessionsCount = list.size,
                inputTokens = inTok,
                outputTokens = outTok,
                reasoningTokens = reasTok,
                estimatedCostUsd = inCost + outCost,
                inputCostUsd = inCost,
                outputCostUsd = outCost,
                isConfigured = p != null
            )
        }.sortedWith(
            compareByDescending<ProviderUsageBreakdown> { it.totalTokens }
                .thenByDescending { it.estimatedCostUsd }
                .thenBy { it.label.lowercase() }
        )

        val trend = sessions
            .filter { it.usage.totalTokens > 0 || it.stepCount > 0 }
            .sortedBy { it.updatedAtMs }
            .takeLast(12)
            .map { sess ->
                val p = providerMap[sess.providerId]
                val rate = customRates[sess.providerId] ?: p?.let { defaultRateFor(it) } ?: ProviderPricingRate(0.0, 0.0)
                val cost = EndpointCostEstimator.estimateUsageCostUsd(sess.usage, rate)
                SessionUsagePoint(
                    sessionId = sess.id,
                    title = sess.title,
                    providerLabel = p?.displayName ?: "Provider",
                    totalTokens = sess.usage.totalTokens,
                    estimatedCostUsd = cost,
                    stepCount = sess.stepCount,
                    updatedAtMs = sess.updatedAtMs
                )
            }

        return AnalyticsSnapshot(
            totalSessions = sessions.size,
            completedSessions = sessions.count { it.status == SessionStatus.COMPLETED },
            totalSteps = sessions.sumOf { it.stepCount },
            totalInputTokens = breakdowns.sumOf { it.inputTokens },
            totalOutputTokens = breakdowns.sumOf { it.outputTokens },
            totalReasoningTokens = breakdowns.sumOf { it.reasoningTokens },
            totalChangesApplied = journalEntries.count { !it.isUndo },
            totalUndos = journalEntries.count { it.isUndo },
            estimatedTotalCostUsd = breakdowns.sumOf { it.estimatedCostUsd },
            byProvider = breakdowns,
            activeSessionsWithUsage = sessions.filter { it.usage.totalTokens > 0 }
                .sortedByDescending { it.usage.totalTokens }
                .take(8),
            sessionTrend = trend
        )
    }

    fun formatUsd(amount: Double): String = when {
        amount <= 0.0 -> "$0.00"
        amount < 0.01 -> String.format(java.util.Locale.US, "$%.4f", amount)
        else -> String.format(java.util.Locale.US, "$%.2f", amount)
    }

    fun formatCompactTokens(tokens: Int): String = when {
        tokens >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", tokens / 1_000_000.0)
        tokens >= 1_000 -> String.format(java.util.Locale.US, "%.1fk", tokens / 1_000.0)
        else -> "$tokens"
    }
}
