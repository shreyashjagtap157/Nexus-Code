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
    val estimatedCostUsd: Double
) {
    val totalTokens: Int get() = inputTokens + outputTokens + reasoningTokens
}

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
    val activeSessionsWithUsage: List<TaskSession>
) {
    val totalTokens: Int get() = totalInputTokens + totalOutputTokens + totalReasoningTokens
}

object SessionAnalyticsCalculator {

    fun defaultRateFor(provider: ProviderProfile): ProviderPricingRate {
        val url = provider.baseUrl.lowercase()
        val model = provider.modelName.lowercase()
        return when {
            url.contains("localhost") || url.contains("127.0.0.1") || url.contains("10.0.2.2") || url.contains("192.168.") ->
                ProviderPricingRate(0.0, 0.0)
            model.contains("opus") -> ProviderPricingRate(15.0, 75.0)
            model.contains("sonnet") -> ProviderPricingRate(3.0, 15.0)
            model.contains("haiku") -> ProviderPricingRate(0.8, 4.0)
            model.contains("gpt-4.1-mini") || model.contains("gpt-4o-mini") -> ProviderPricingRate(0.4, 1.6)
            model.contains("gpt-4.1") || model.contains("gpt-4o") -> ProviderPricingRate(2.0, 8.0)
            model.contains("o3") || model.contains("o4") -> ProviderPricingRate(2.0, 8.0)
            model.contains("gemini") && model.contains("flash") -> ProviderPricingRate(0.15, 0.6)
            model.contains("gemini") -> ProviderPricingRate(1.25, 10.0)
            model.contains("deepseek") -> ProviderPricingRate(0.27, 1.1)
            else -> ProviderPricingRate(1.0, 3.0)
        }
    }

    fun compute(
        sessions: List<TaskSession>,
        providers: List<ProviderProfile>,
        journalEntries: List<JournalEntry>,
        customRates: Map<String, ProviderPricingRate>
    ): AnalyticsSnapshot {
        val providerMap = providers.associateBy { it.id }

        val grouped = sessions.groupBy { it.providerId }
        val breakdowns = grouped.map { (pid, list) ->
            val p = providerMap[pid]
            val rate = customRates[pid] ?: p?.let { defaultRateFor(it) } ?: ProviderPricingRate(0.0, 0.0)
            val inTok = list.sumOf { it.usage.inputTokens }
            val outTok = list.sumOf { it.usage.outputTokens }
            val reasTok = list.sumOf { it.usage.reasoningTokens }
            val cost = (inTok / 1_000_000.0) * rate.inputPerMillionUsd +
                ((outTok + reasTok) / 1_000_000.0) * rate.outputPerMillionUsd
            ProviderUsageBreakdown(
                providerId = pid,
                label = p?.displayName ?: "Unlinked Provider",
                modelName = p?.modelName ?: "—",
                sessionsCount = list.size,
                inputTokens = inTok,
                outputTokens = outTok,
                reasoningTokens = reasTok,
                estimatedCostUsd = cost
            )
        }.sortedByDescending { it.totalTokens }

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
                .take(8)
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
