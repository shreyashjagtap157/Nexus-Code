package com.example.core.tools

import com.example.core.model.ProviderPricingRate
import com.example.core.model.ProviderProfile
import com.example.core.model.TokenUsage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

enum class EndpointOperationKind(val label: String) {
    AGENT_STEP("Agent Step"),
    ARENA("Arena Compare"),
    COUNCIL("Council Architect"),
    AI_LINT("AI Lint"),
    AI_REFACTOR("AI Refactor"),
    AI_UNIT_TEST("AI Unit Tests"),
    STAGED_AUDIT("Staged Git Audit"),
    AI_COMMIT("AI Commit Draft"),
    DIFF_REVIEW("Diff Review"),
    INLINE_COMPLETION("Code Completion"),
    PROVIDER_CHECK("Endpoint Check"),
    LLM_REQUEST("LLM Request")
}

data class EndpointTelemetryContext(
    val kind: EndpointOperationKind,
    val label: String = ""
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<EndpointTelemetryContext>
}

suspend inline fun <T> withEndpointTelemetry(
    kind: EndpointOperationKind,
    label: String = "",
    crossinline block: suspend () -> T
): T = withContext(EndpointTelemetryContext(kind, label)) { block() }

data class ActiveEndpointCallRecord(
    val callId: String,
    val providerId: String,
    val providerName: String,
    val modelName: String,
    val endpointUrl: String,
    val apiStyleLabel: String,
    val streaming: Boolean,
    val kind: EndpointOperationKind,
    val label: String,
    val startedAtMs: Long,
    val updatedAtMs: Long,
    val isActive: Boolean,
    val streamedChars: Int = 0,
    val usage: TokenUsage = TokenUsage(),
    val estimatedCostUsd: Double = 0.0,
    val latencyMs: Long = 0L,
    val error: String? = null
) {
    val effectiveInputTokens: Int get() = usage.inputTokens
    val effectiveOutputTokens: Int
        get() = if (usage.outputTokens > 0) usage.outputTokens else if (isActive && streamedChars > 0) (streamedChars / 4).coerceAtLeast(1) else 0
    val effectiveTotalTokens: Int
        get() = effectiveInputTokens + effectiveOutputTokens + usage.reasoningTokens
}

data class EndpointSessionSummary(
    val providerId: String,
    val providerName: String,
    val modelName: String,
    val endpointUrl: String,
    val apiStyleLabel: String,
    val activeCallCount: Int,
    val totalRequests: Int,
    val failedRequests: Int,
    val inputTokens: Int,
    val outputTokens: Int,
    val reasoningTokens: Int,
    val cachedTokens: Int,
    val liveEstimatedTokens: Int,
    val estimatedCostUsd: Double,
    val hourlyBurnRateUsd: Double,
    val avgLatencyMs: Long,
    val tokensPerSecond: Double,
    val lastUpdatedAtMs: Long,
    val recentOperations: List<String> = emptyList()
) {
    val totalTokens: Int get() = inputTokens + outputTokens + reasoningTokens + liveEstimatedTokens
}

data class MultiProviderTelemetryState(
    val activeCalls: List<ActiveEndpointCallRecord> = emptyList(),
    val recentCalls: List<ActiveEndpointCallRecord> = emptyList(),
    val endpointSummaries: List<EndpointSessionSummary> = emptyList(),
    val totalRequests: Int = 0,
    val totalActiveCalls: Int = 0,
    val totalInputTokens: Int = 0,
    val totalOutputTokens: Int = 0,
    val totalReasoningTokens: Int = 0,
    val totalCachedTokens: Int = 0,
    val totalSessionTokens: Int = 0,
    val totalSessionCostUsd: Double = 0.0,
    val combinedHourlyBurnUsd: Double = 0.0,
    val sessionStartedAtMs: Long = System.currentTimeMillis()
)

object EndpointCostEstimator {

    fun isLocalEndpoint(endpointUrl: String): Boolean {
        val url = endpointUrl.lowercase()
        return url.contains("localhost") ||
            url.contains("127.0.0.1") ||
            url.contains("10.0.2.2") ||
            url.contains("192.168.") ||
            url.contains("::1")
    }

    fun resolveRateByModel(modelName: String, endpointUrl: String): ProviderPricingRate {
        if (isLocalEndpoint(endpointUrl)) return ProviderPricingRate(0.0, 0.0)
        val model = modelName.lowercase()
        return when {
            model.contains("opus") -> ProviderPricingRate(15.0, 75.0)
            model.contains("sonnet") -> ProviderPricingRate(3.0, 15.0)
            model.contains("haiku") -> ProviderPricingRate(0.8, 4.0)
            model.contains("gpt-5-mini") || model.contains("gpt-5-nano") -> ProviderPricingRate(0.25, 2.0)
            model.contains("gpt-5") -> ProviderPricingRate(1.25, 10.0)
            model.contains("gpt-4.1-mini") || model.contains("gpt-4o-mini") -> ProviderPricingRate(0.4, 1.6)
            model.contains("gpt-4.1-nano") -> ProviderPricingRate(0.1, 0.4)
            model.contains("gpt-4.1") || model.contains("gpt-4o") -> ProviderPricingRate(2.0, 8.0)
            model.contains("o3-mini") || model.contains("o4-mini") -> ProviderPricingRate(1.1, 4.4)
            model.contains("o3") || model.contains("o4") -> ProviderPricingRate(2.0, 8.0)
            model.contains("gemini") && model.contains("flash-lite") -> ProviderPricingRate(0.075, 0.30)
            model.contains("gemini") && model.contains("flash") -> ProviderPricingRate(0.15, 0.60)
            model.contains("gemini") -> ProviderPricingRate(1.25, 10.0)
            model.contains("deepseek-reasoner") -> ProviderPricingRate(0.55, 2.19)
            model.contains("deepseek") -> ProviderPricingRate(0.27, 1.10)
            model.contains("grok") -> ProviderPricingRate(3.0, 15.0)
            model.contains("codestral") || model.contains("mistral") -> ProviderPricingRate(0.30, 0.90)
            model.contains("llama-3.3-70b") || model.contains("llama-3.1-70b") -> ProviderPricingRate(0.59, 0.79)
            model.contains("qwen") -> ProviderPricingRate(0.20, 0.60)
            else -> ProviderPricingRate(1.0, 3.0)
        }
    }

    fun resolveRate(
        provider: ProviderProfile,
        customRates: Map<String, ProviderPricingRate> = emptyMap()
    ): ProviderPricingRate {
        return customRates[provider.id] ?: resolveRateByModel(provider.modelName, provider.baseUrl)
    }

    fun estimateUsageCostUsd(
        usage: TokenUsage,
        rate: ProviderPricingRate,
        streamedOutputCharsFallback: Int = 0
    ): Double {
        val cached = usage.cachedTokens.coerceIn(0, usage.inputTokens.coerceAtLeast(0))
        val uncachedInput = (usage.inputTokens - cached).coerceAtLeast(0)
        val effectiveOutput = if (usage.outputTokens > 0) usage.outputTokens
        else if (streamedOutputCharsFallback > 0) (streamedOutputCharsFallback / 4).coerceAtLeast(1) else 0

        val inputCost = (uncachedInput / 1_000_000.0) * rate.inputPerMillionUsd
        val cachedCost = (cached / 1_000_000.0) * (rate.inputPerMillionUsd * 0.25)
        val outputCost = ((effectiveOutput + usage.reasoningTokens) / 1_000_000.0) * rate.outputPerMillionUsd
        return (inputCost + cachedCost + outputCost).coerceAtLeast(0.0)
    }
}

class EndpointSessionTelemetryTracker(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private data class InternalCall(
        val profile: ProviderProfile,
        val record: ActiveEndpointCallRecord
    )

    private val lock = Any()
    private val sessionStartedAtMs: Long = clockMs()
    private val activeMap = linkedMapOf<String, InternalCall>()
    private val historyList = ArrayList<InternalCall>()
    private var customRates: Map<String, ProviderPricingRate> = emptyMap()

    private val _state = MutableStateFlow(MultiProviderTelemetryState(sessionStartedAtMs = sessionStartedAtMs))
    val state: StateFlow<MultiProviderTelemetryState> = _state.asStateFlow()

    fun updateCustomRates(rates: Map<String, ProviderPricingRate>) {
        synchronized(lock) {
            customRates = rates
            activeMap.entries.forEach { entry ->
                val call = entry.value
                val rate = EndpointCostEstimator.resolveRate(call.profile, customRates)
                val cost = EndpointCostEstimator.estimateUsageCostUsd(
                    usage = call.record.usage,
                    rate = rate,
                    streamedOutputCharsFallback = call.record.streamedChars
                )
                entry.setValue(call.copy(record = call.record.copy(estimatedCostUsd = cost)))
            }
            for (i in historyList.indices) {
                val call = historyList[i]
                val rate = EndpointCostEstimator.resolveRate(call.profile, customRates)
                val cost = EndpointCostEstimator.estimateUsageCostUsd(call.record.usage, rate)
                historyList[i] = call.copy(record = call.record.copy(estimatedCostUsd = cost))
            }
            recomputeLocked()
        }
    }

    fun beginCall(
        provider: ProviderProfile,
        streaming: Boolean,
        kind: EndpointOperationKind,
        label: String = ""
    ): String {
        val now = clockMs()
        val callId = UUID.randomUUID().toString()
        val endpointUrl = provider.resolveEndpointUrl(streaming)
        val record = ActiveEndpointCallRecord(
            callId = callId,
            providerId = provider.id,
            providerName = provider.displayName,
            modelName = provider.modelName,
            endpointUrl = endpointUrl,
            apiStyleLabel = provider.apiStyle.displayName,
            streaming = streaming,
            kind = kind,
            label = label.ifBlank { kind.label },
            startedAtMs = now,
            updatedAtMs = now,
            isActive = true
        )
        synchronized(lock) {
            activeMap[callId] = InternalCall(provider, record)
            recomputeLocked()
        }
        return callId
    }

    fun onStreamDelta(callId: String, deltaChars: Int) {
        if (deltaChars <= 0) return
        val now = clockMs()
        synchronized(lock) {
            val existing = activeMap[callId] ?: return
            val nextChars = existing.record.streamedChars + deltaChars
            val rate = EndpointCostEstimator.resolveRate(existing.profile, customRates)
            val estCost = EndpointCostEstimator.estimateUsageCostUsd(
                usage = existing.record.usage,
                rate = rate,
                streamedOutputCharsFallback = nextChars
            )
            activeMap[callId] = existing.copy(
                record = existing.record.copy(
                    streamedChars = nextChars,
                    updatedAtMs = now,
                    estimatedCostUsd = estCost,
                    latencyMs = (now - existing.record.startedAtMs).coerceAtLeast(0L)
                )
            )
            recomputeLocked()
        }
    }

    fun completeCall(callId: String, usage: TokenUsage, latencyMs: Long) {
        val now = clockMs()
        synchronized(lock) {
            val existing = activeMap.remove(callId) ?: return
            val rate = EndpointCostEstimator.resolveRate(existing.profile, customRates)
            val cost = EndpointCostEstimator.estimateUsageCostUsd(usage, rate)
            val finished = existing.record.copy(
                updatedAtMs = now,
                isActive = false,
                usage = usage,
                estimatedCostUsd = cost,
                latencyMs = latencyMs.coerceAtLeast(0L),
                error = null
            )
            historyList.add(0, existing.copy(record = finished))
            if (historyList.size > 120) {
                historyList.subList(120, historyList.size).clear()
            }
            recomputeLocked()
        }
    }

    fun failCall(callId: String, error: String, latencyMs: Long) {
        val now = clockMs()
        synchronized(lock) {
            val existing = activeMap.remove(callId) ?: return
            val rate = EndpointCostEstimator.resolveRate(existing.profile, customRates)
            val partialCost = EndpointCostEstimator.estimateUsageCostUsd(
                usage = existing.record.usage,
                rate = rate,
                streamedOutputCharsFallback = existing.record.streamedChars
            )
            val finished = existing.record.copy(
                updatedAtMs = now,
                isActive = false,
                estimatedCostUsd = partialCost,
                latencyMs = latencyMs.coerceAtLeast(0L),
                error = error.take(240)
            )
            historyList.add(0, existing.copy(record = finished))
            if (historyList.size > 120) {
                historyList.subList(120, historyList.size).clear()
            }
            recomputeLocked()
        }
    }

    fun clearSessionTelemetry() {
        synchronized(lock) {
            historyList.clear()
            recomputeLocked()
        }
    }

    private fun recomputeLocked() {
        val now = clockMs()
        val activeRecords = activeMap.values
            .map { it.record }
            .sortedByDescending { it.startedAtMs }
        val completedRecords = historyList.map { it.record }
        val allRecords = activeRecords + completedRecords

        val byEndpoint = allRecords.groupBy { "${it.providerId}|${it.modelName}|${it.endpointUrl}" }
        val summaries = byEndpoint.values.map { recs ->
            val head = recs.first()
            val activeCount = recs.count { it.isActive }
            val failedCount = recs.count { !it.isActive && !it.error.isNullOrBlank() }
            val inTok = recs.sumOf { it.usage.inputTokens }
            val outTok = recs.sumOf { it.usage.outputTokens }
            val reasTok = recs.sumOf { it.usage.reasoningTokens }
            val cachedTok = recs.sumOf { it.usage.cachedTokens }
            val liveEstTok = recs.filter { it.isActive && it.usage.outputTokens == 0 }
                .sumOf { if (it.streamedChars > 0) (it.streamedChars / 4).coerceAtLeast(1) else 0 }
            val totalCost = recs.sumOf { it.estimatedCostUsd }
            val completedWithLatency = recs.filter { !it.isActive && it.latencyMs > 0L }
            val avgLatency = if (completedWithLatency.isNotEmpty()) {
                completedWithLatency.map { it.latencyMs }.average().toLong()
            } else {
                recs.firstOrNull { it.isActive }?.latencyMs ?: 0L
            }
            val totalLatencySec = (completedWithLatency.sumOf { it.latencyMs } / 1000.0).coerceAtLeast(0.001)
            val totalCompletedOut = completedWithLatency.sumOf { it.usage.outputTokens + it.usage.reasoningTokens }
            val tps = if (completedWithLatency.isNotEmpty() && totalCompletedOut > 0) {
                totalCompletedOut / totalLatencySec
            } else 0.0

            val firstStart = recs.minOf { it.startedAtMs }
            val lastUpd = recs.maxOf { it.updatedAtMs }
            val isRecentlyActive = activeCount > 0 || (now - lastUpd) <= 15 * 60_000L
            val burnRate = if (isRecentlyActive && totalCost > 0.0) {
                val windowMs = (now - firstStart).coerceAtLeast(15_000L)
                totalCost / (windowMs / 3_600_000.0)
            } else 0.0

            EndpointSessionSummary(
                providerId = head.providerId,
                providerName = head.providerName,
                modelName = head.modelName,
                endpointUrl = head.endpointUrl,
                apiStyleLabel = head.apiStyleLabel,
                activeCallCount = activeCount,
                totalRequests = recs.size,
                failedRequests = failedCount,
                inputTokens = inTok,
                outputTokens = outTok,
                reasoningTokens = reasTok,
                cachedTokens = cachedTok,
                liveEstimatedTokens = liveEstTok,
                estimatedCostUsd = totalCost,
                hourlyBurnRateUsd = burnRate,
                avgLatencyMs = avgLatency,
                tokensPerSecond = tps,
                lastUpdatedAtMs = lastUpd,
                recentOperations = recs.map { it.kind.label }.distinct().take(4)
            )
        }.sortedWith(
            compareByDescending<EndpointSessionSummary> { it.activeCallCount }
                .thenByDescending { it.lastUpdatedAtMs }
        )

        val totalIn = summaries.sumOf { it.inputTokens }
        val totalOut = summaries.sumOf { it.outputTokens + it.liveEstimatedTokens }
        val totalReas = summaries.sumOf { it.reasoningTokens }
        val totalCached = summaries.sumOf { it.cachedTokens }
        val totalCost = summaries.sumOf { it.estimatedCostUsd }
        val totalBurn = summaries.sumOf { it.hourlyBurnRateUsd }

        _state.value = MultiProviderTelemetryState(
            activeCalls = activeRecords,
            recentCalls = completedRecords.take(40),
            endpointSummaries = summaries,
            totalRequests = allRecords.size,
            totalActiveCalls = activeRecords.size,
            totalInputTokens = totalIn,
            totalOutputTokens = totalOut,
            totalReasoningTokens = totalReas,
            totalCachedTokens = totalCached,
            totalSessionTokens = totalIn + totalOut + totalReas,
            totalSessionCostUsd = totalCost,
            combinedHourlyBurnUsd = totalBurn,
            sessionStartedAtMs = sessionStartedAtMs
        )
    }
}
