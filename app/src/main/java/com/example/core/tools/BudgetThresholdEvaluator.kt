package com.example.core.tools

import com.example.core.model.AgentMessage
import com.example.core.model.BudgetAlertConfig
import com.example.core.model.JsonUtils
import com.example.core.model.ProviderPricingRate
import com.example.core.model.ProviderProfile
import com.example.core.model.TaskLimits
import com.example.core.model.TaskSession
import com.example.core.storage.VaultCredentialMeta
import java.util.Calendar
import kotlin.math.roundToInt

enum class BudgetAlertSeverity {
    NONE,
    WARNING,
    CRITICAL
}

enum class BudgetReasonCategory(val label: String) {
    RUN_COST("Projected Cost"),
    TOKEN_VOLUME("Token Volume"),
    MONTHLY_CAP("Monthly Spend"),
    VAULT_QUOTA("Key Quota"),
    SESSION_PRESSURE("Task Budget")
}

enum class BudgetRunKind(val label: String) {
    AGENT("Agent Run"),
    RESUME("Resume Task"),
    COUNCIL("Architect → Coder Council"),
    ARENA("Multi-Provider Arena")
}

data class BudgetAlertReason(
    val category: BudgetReasonCategory,
    val title: String,
    val detail: String,
    val severity: BudgetAlertSeverity
)

data class BudgetPreflightAssessment(
    val severity: BudgetAlertSeverity,
    val shouldConfirmBeforeRun: Boolean,
    val estimatedPromptTokens: Int,
    val estimatedProjectedRunTokens: Int,
    val projectedRunCostUsd: Double,
    val projectedMaxRunCostUsd: Double,
    val monthToDateSpendUsd: Double,
    val reasons: List<BudgetAlertReason>,
    val recommendedProvider: ProviderProfile? = null,
    val recommendedProviderCostUsd: Double = 0.0
)

data class RuntimeBudgetAlert(
    val milestoneKey: String,
    val severity: BudgetAlertSeverity,
    val title: String,
    val message: String,
    val sessionCostUsd: Double,
    val tokenUsagePercent: Int
)

/**
 * Pure Kotlin cost/token budget estimator and threshold evaluator.
 * Inspects projected agent loop consumption before dispatch and live usage mid-run.
 */
object BudgetThresholdEvaluator {

    fun effectiveRate(
        provider: ProviderProfile?,
        customRates: Map<String, ProviderPricingRate>
    ): ProviderPricingRate {
        if (provider == null) return ProviderPricingRate(0.0, 0.0)
        return customRates[provider.id] ?: SessionAnalyticsCalculator.defaultRateFor(provider)
    }

    fun estimateSessionCostUsd(
        session: TaskSession,
        provider: ProviderProfile?,
        customRates: Map<String, ProviderPricingRate>
    ): Double {
        val rate = effectiveRate(provider, customRates)
        val inCost = (session.usage.inputTokens / 1_000_000.0) * rate.inputPerMillionUsd
        val outCost = ((session.usage.outputTokens + session.usage.reasoningTokens) / 1_000_000.0) * rate.outputPerMillionUsd
        return inCost + outCost
    }

    fun computeMonthToDateSpendUsd(
        sessions: List<TaskSession>,
        providers: List<ProviderProfile>,
        customRates: Map<String, ProviderPricingRate>,
        nowMs: Long = System.currentTimeMillis()
    ): Double {
        val calNow = Calendar.getInstance().apply { timeInMillis = nowMs }
        val targetYear = calNow.get(Calendar.YEAR)
        val targetMonth = calNow.get(Calendar.MONTH)
        val providerMap = providers.associateBy { it.id }
        val calItem = Calendar.getInstance()
        return sessions.sumOf { s ->
            calItem.timeInMillis = s.updatedAtMs
            val sameMonth = calItem.get(Calendar.YEAR) == targetYear &&
                calItem.get(Calendar.MONTH) == targetMonth
            if (sameMonth) estimateSessionCostUsd(s, providerMap[s.providerId], customRates) else 0.0
        }
    }

    fun evaluatePreflight(
        config: BudgetAlertConfig,
        runKind: BudgetRunKind,
        promptText: String,
        primaryProvider: ProviderProfile,
        allProviders: List<ProviderProfile>,
        customRates: Map<String, ProviderPricingRate>,
        limits: TaskLimits,
        session: TaskSession? = null,
        existingHistory: List<AgentMessage> = emptyList(),
        sessionsHistory: List<TaskSession> = emptyList(),
        activeVaultCredential: VaultCredentialMeta? = null,
        secondaryProvider: ProviderProfile? = null,
        arenaProviders: List<ProviderProfile> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): BudgetPreflightAssessment {
        val attachedFileMentions = Regex("""@[^\s,]+""").findAll(promptText).count()
        val promptTok = JsonUtils.estimateTokens(promptText) + (attachedFileMentions * 1_200)
        val historyTok = existingHistory.sumOf {
            JsonUtils.estimateTokens(it.text + it.reasoningText + it.toolCalls.joinToString("") { t -> t.resultOutput.take(2000) })
        }
        val mtdSpend = computeMonthToDateSpendUsd(sessionsHistory, allProviders, customRates, nowMs)

        val est = estimateRunFootprint(
            runKind = runKind,
            promptText = promptText,
            promptTok = promptTok,
            historyTok = historyTok,
            primaryProvider = primaryProvider,
            secondaryProvider = secondaryProvider,
            arenaProviders = arenaProviders,
            customRates = customRates,
            limits = limits
        )

        if (!config.enabled) {
            return BudgetPreflightAssessment(
                severity = BudgetAlertSeverity.NONE,
                shouldConfirmBeforeRun = false,
                estimatedPromptTokens = promptTok,
                estimatedProjectedRunTokens = est.totalTokens,
                projectedRunCostUsd = est.expectedCostUsd,
                projectedMaxRunCostUsd = est.maxCeilingCostUsd,
                monthToDateSpendUsd = mtdSpend,
                reasons = emptyList()
            )
        }

        val reasons = mutableListOf<BudgetAlertReason>()

        // 1. Projected run cost threshold
        if (est.expectedCostUsd >= config.taskWarnCostUsd && config.taskWarnCostUsd > 0.0) {
            val isCrit = est.expectedCostUsd >= (config.taskWarnCostUsd * 2.5)
            reasons.add(
                BudgetAlertReason(
                    category = BudgetReasonCategory.RUN_COST,
                    title = "High projected run cost (${SessionAnalyticsCalculator.formatUsd(est.expectedCostUsd)})",
                    detail = "Multi-turn ${runKind.label} with ${primaryProvider.modelName} may spend ~${SessionAnalyticsCalculator.formatUsd(est.expectedCostUsd)} (threshold ${SessionAnalyticsCalculator.formatUsd(config.taskWarnCostUsd)}; ceiling ${SessionAnalyticsCalculator.formatUsd(est.maxCeilingCostUsd)}).",
                    severity = if (isCrit) BudgetAlertSeverity.CRITICAL else BudgetAlertSeverity.WARNING
                )
            )
        }

        // 2. Projected token volume threshold
        if (est.totalTokens >= config.preRunProjectedTokensWarn && config.preRunProjectedTokensWarn > 0) {
            val isCrit = est.totalTokens >= (config.preRunProjectedTokensWarn * 2)
            reasons.add(
                BudgetAlertReason(
                    category = BudgetReasonCategory.TOKEN_VOLUME,
                    title = "Large context/token footprint (~${SessionAnalyticsCalculator.formatCompactTokens(est.totalTokens)} tok)",
                    detail = "Prompt + multi-step tool loop exceeds pre-run token threshold (${SessionAnalyticsCalculator.formatCompactTokens(config.preRunProjectedTokensWarn)} tok).",
                    severity = if (isCrit) BudgetAlertSeverity.CRITICAL else BudgetAlertSeverity.WARNING
                )
            )
        }

        // 3. Monthly cumulative spend threshold (skip when both MTD and run are zero-cost)
        val projectedMtd = mtdSpend + est.expectedCostUsd
        if (est.expectedCostUsd > 0.0 && config.monthlySpendWarnUsd > 0.0 && projectedMtd >= config.monthlySpendWarnUsd) {
            val alreadyOver = mtdSpend >= config.monthlySpendWarnUsd
            reasons.add(
                BudgetAlertReason(
                    category = BudgetReasonCategory.MONTHLY_CAP,
                    title = if (alreadyOver) {
                        "Monthly spend budget exceeded (${SessionAnalyticsCalculator.formatUsd(mtdSpend)} / ${SessionAnalyticsCalculator.formatUsd(config.monthlySpendWarnUsd)})"
                    } else {
                        "Run crosses monthly spend threshold (${SessionAnalyticsCalculator.formatUsd(projectedMtd)} / ${SessionAnalyticsCalculator.formatUsd(config.monthlySpendWarnUsd)})"
                    },
                    detail = "Month-to-date local estimated spend plus this task exceeds your ${SessionAnalyticsCalculator.formatUsd(config.monthlySpendWarnUsd)} alert ceiling.",
                    severity = if (alreadyOver) BudgetAlertSeverity.CRITICAL else BudgetAlertSeverity.WARNING
                )
            )
        }

        // 4. Existing session approaching task maxTokens budget
        if (session != null && limits.maxTokens > 0) {
            val currentPct = ((session.usage.totalTokens.toDouble() / limits.maxTokens) * 100.0).roundToInt()
            if (currentPct >= config.warnTokenPercent) {
                reasons.add(
                    BudgetAlertReason(
                        category = BudgetReasonCategory.SESSION_PRESSURE,
                        title = "Session already at $currentPct% of token limit",
                        detail = "${SessionAnalyticsCalculator.formatCompactTokens(session.usage.totalTokens)} / ${SessionAnalyticsCalculator.formatCompactTokens(limits.maxTokens)} tokens consumed in this task.",
                        severity = if (currentPct >= 95) BudgetAlertSeverity.CRITICAL else BudgetAlertSeverity.WARNING
                    )
                )
            }
        }

        // 5. Vault key monthly token quota check
        if (activeVaultCredential != null && activeVaultCredential.monthlyTokenQuota > 0L) {
            val quota = activeVaultCredential.monthlyTokenQuota.toDouble()
            val projectedPct = (((activeVaultCredential.tokensUsed + est.totalTokens).toDouble() / quota) * 100.0).roundToInt()
            if (projectedPct >= config.warnTokenPercent) {
                reasons.add(
                    BudgetAlertReason(
                        category = BudgetReasonCategory.VAULT_QUOTA,
                        title = "Vault key '${activeVaultCredential.label}' nearing quota ($projectedPct%)",
                        detail = "Projected run pushes active API key usage to ~$projectedPct% of its ${SessionAnalyticsCalculator.formatCompactTokens(activeVaultCredential.monthlyTokenQuota.toInt())} monthly quota.",
                        severity = if (projectedPct >= 100) BudgetAlertSeverity.CRITICAL else BudgetAlertSeverity.WARNING
                    )
                )
            }
        }

        val overallSeverity = when {
            reasons.any { it.severity == BudgetAlertSeverity.CRITICAL } -> BudgetAlertSeverity.CRITICAL
            reasons.isNotEmpty() -> BudgetAlertSeverity.WARNING
            else -> BudgetAlertSeverity.NONE
        }

        // Suggest cheaper alternative if another configured provider cuts estimated run cost meaningfully
        var bestAlt: ProviderProfile? = null
        var bestAltCost = est.expectedCostUsd
        if (overallSeverity != BudgetAlertSeverity.NONE && runKind != BudgetRunKind.ARENA && est.expectedCostUsd > 0.01) {
            allProviders.filter { it.id != primaryProvider.id }.forEach { candidate ->
                val altEst = estimateRunFootprint(
                    runKind = runKind,
                    promptText = promptText,
                    promptTok = promptTok,
                    historyTok = historyTok,
                    primaryProvider = candidate,
                    secondaryProvider = null,
                    arenaProviders = emptyList(),
                    customRates = customRates,
                    limits = limits
                )
                if (altEst.expectedCostUsd < bestAltCost * 0.6) {
                    bestAltCost = altEst.expectedCostUsd
                    bestAlt = candidate
                }
            }
        }

        return BudgetPreflightAssessment(
            severity = overallSeverity,
            shouldConfirmBeforeRun = config.preRunConfirmEnabled && overallSeverity != BudgetAlertSeverity.NONE,
            estimatedPromptTokens = promptTok,
            estimatedProjectedRunTokens = est.totalTokens,
            projectedRunCostUsd = est.expectedCostUsd,
            projectedMaxRunCostUsd = est.maxCeilingCostUsd,
            monthToDateSpendUsd = mtdSpend,
            reasons = reasons,
            recommendedProvider = bestAlt,
            recommendedProviderCostUsd = if (bestAlt != null) bestAltCost else 0.0
        )
    }

    fun evaluateRuntimeStep(
        config: BudgetAlertConfig,
        session: TaskSession,
        provider: ProviderProfile,
        customRates: Map<String, ProviderPricingRate>,
        otherSessionsMonthSpendUsd: Double,
        alreadyTriggeredKeys: Set<String>
    ): List<RuntimeBudgetAlert> {
        if (!config.enabled) return emptyList()
        val alerts = mutableListOf<RuntimeBudgetAlert>()
        val sessionCost = estimateSessionCostUsd(session, provider, customRates)
        val tokenBudget = session.limits.maxTokens.coerceAtLeast(1)
        val tokenPct = ((session.usage.totalTokens.toDouble() / tokenBudget) * 100.0).roundToInt()

        if (tokenPct >= config.warnTokenPercent && "TOKEN_PCT" !in alreadyTriggeredKeys) {
            val isCrit = tokenPct >= 95
            alerts.add(
                RuntimeBudgetAlert(
                    milestoneKey = "TOKEN_PCT",
                    severity = if (isCrit) BudgetAlertSeverity.CRITICAL else BudgetAlertSeverity.WARNING,
                    title = "Task reached $tokenPct% of token budget",
                    message = "'${session.title}' has used ${SessionAnalyticsCalculator.formatCompactTokens(session.usage.totalTokens)} / ${SessionAnalyticsCalculator.formatCompactTokens(tokenBudget)} tokens (${SessionAnalyticsCalculator.formatUsd(sessionCost)}).",
                    sessionCostUsd = sessionCost,
                    tokenUsagePercent = tokenPct
                )
            )
        }

        if (config.taskWarnCostUsd > 0.0 && sessionCost >= config.taskWarnCostUsd && "TASK_COST" !in alreadyTriggeredKeys) {
            val isCrit = sessionCost >= (config.taskWarnCostUsd * 2.5)
            alerts.add(
                RuntimeBudgetAlert(
                    milestoneKey = "TASK_COST",
                    severity = if (isCrit) BudgetAlertSeverity.CRITICAL else BudgetAlertSeverity.WARNING,
                    title = "Task spend crossed ${SessionAnalyticsCalculator.formatUsd(config.taskWarnCostUsd)}",
                    message = "'${session.title}' estimated spend is now ${SessionAnalyticsCalculator.formatUsd(sessionCost)} on ${provider.modelName}.",
                    sessionCostUsd = sessionCost,
                    tokenUsagePercent = tokenPct
                )
            )
        }

        val totalMonthly = otherSessionsMonthSpendUsd + sessionCost
        if (sessionCost > 0.0 && config.monthlySpendWarnUsd > 0.0 && totalMonthly >= config.monthlySpendWarnUsd && "MONTHLY_CAP" !in alreadyTriggeredKeys) {
            alerts.add(
                RuntimeBudgetAlert(
                    milestoneKey = "MONTHLY_CAP",
                    severity = BudgetAlertSeverity.CRITICAL,
                    title = "Monthly spend limit reached (${SessionAnalyticsCalculator.formatUsd(totalMonthly)})",
                    message = "Cumulative monthly spend reached your ${SessionAnalyticsCalculator.formatUsd(config.monthlySpendWarnUsd)} budget threshold while running '${session.title}'.",
                    sessionCostUsd = sessionCost,
                    tokenUsagePercent = tokenPct
                )
            )
        }

        return alerts
    }

    private data class FootprintEstimate(
        val totalTokens: Int,
        val expectedCostUsd: Double,
        val maxCeilingCostUsd: Double
    )

    private fun estimateRunFootprint(
        runKind: BudgetRunKind,
        promptText: String,
        promptTok: Int,
        historyTok: Int,
        primaryProvider: ProviderProfile,
        secondaryProvider: ProviderProfile?,
        arenaProviders: List<ProviderProfile>,
        customRates: Map<String, ProviderPricingRate>,
        limits: TaskLimits
    ): FootprintEstimate {
        if (runKind == BudgetRunKind.ARENA) {
            val targets = arenaProviders.ifEmpty { listOf(primaryProvider) }
            val perIn = (800 + promptTok + historyTok).coerceAtMost(primaryProvider.contextWindowTokens)
            val perOut = 1_400
            var totalTok = 0
            var totalCost = 0.0
            targets.forEach { p ->
                val rate = effectiveRate(p, customRates)
                totalTok += perIn + perOut
                totalCost += (perIn / 1_000_000.0) * rate.inputPerMillionUsd + (perOut / 1_000_000.0) * rate.outputPerMillionUsd
            }
            return FootprintEstimate(totalTok, totalCost, totalCost * 1.5)
        }

        val turns = when {
            runKind == BudgetRunKind.COUNCIL -> 6.coerceAtMost(limits.maxSteps.coerceAtLeast(1))
            promptText.length > 240 || "@" in promptText || historyTok > 4_000 -> 8
            promptText.length > 75 -> 5
            else -> 3
        }.coerceAtMost(limits.maxSteps.coerceAtLeast(1))

        val baseContext = 1_600 + promptTok + historyTok
        var totalIn = 0
        for (i in 0 until turns) {
            totalIn += (baseContext + i * 1_100).coerceAtMost(primaryProvider.contextWindowTokens)
        }
        val totalOut = turns * 850
        val cappedTotalTokens = (totalIn + totalOut).coerceAtMost(limits.maxTokens.coerceAtLeast(1_000))
        val ratio = if ((totalIn + totalOut) > 0) cappedTotalTokens.toDouble() / (totalIn + totalOut).toDouble() else 1.0
        val effIn = (totalIn * ratio).toInt()
        val effOut = (totalOut * ratio).toInt()

        val rate = effectiveRate(primaryProvider, customRates)
        var expectedUsd = (effIn / 1_000_000.0) * rate.inputPerMillionUsd +
            (effOut / 1_000_000.0) * rate.outputPerMillionUsd

        var extraArchTok = 0
        if (runKind == BudgetRunKind.COUNCIL && secondaryProvider != null) {
            val archRate = effectiveRate(secondaryProvider, customRates)
            val archIn = baseContext + 1_200
            val archOut = 1_200
            extraArchTok = archIn + archOut
            expectedUsd += (archIn / 1_000_000.0) * archRate.inputPerMillionUsd +
                (archOut / 1_000_000.0) * archRate.outputPerMillionUsd
        }

        val ceilingIn = (limits.maxTokens * 0.72).toInt()
        val ceilingOut = limits.maxTokens - ceilingIn
        val ceilingUsd = (ceilingIn / 1_000_000.0) * rate.inputPerMillionUsd +
            (ceilingOut / 1_000_000.0) * rate.outputPerMillionUsd

        return FootprintEstimate(
            totalTokens = cappedTotalTokens + extraArchTok,
            expectedCostUsd = expectedUsd,
            maxCeilingCostUsd = maxOf(expectedUsd, ceilingUsd)
        )
    }
}
