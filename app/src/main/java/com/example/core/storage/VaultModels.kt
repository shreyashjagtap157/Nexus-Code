package com.example.core.storage

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

enum class KeyRotationPolicy(val displayName: String, val description: String) {
    MANUAL("Manual", "Always use the active slot"),
    ROUND_ROBIN("Round Robin", "Cycle across ready slots"),
    FAILOVER_ON_ERROR("Failover", "Switch slot after failed ping"),
    LEAST_USED("Least Used", "Pick lowest token usage slot")
}

enum class KeySlotStatus(val displayName: String) {
    ACTIVE("Active"),
    STANDBY("Standby"),
    RATE_LIMITED("Rate Limited"),
    REVOKED("Revoked")
}

enum class VaultAuditEventType(val label: String) {
    ADDED("Key Added"),
    ROTATED("Key Rotated"),
    PROMOTED("Slot Promoted"),
    REVOKED("Key Revoked"),
    QUOTA_UPDATED("Quota Updated"),
    POLICY_CHANGED("Policy Updated"),
    PING_OK("Health OK"),
    PING_FAIL("Health Failed")
}

@Serializable
data class VaultHealthSample(
    val timestampMs: Long,
    val latencyMs: Long,
    val success: Boolean,
    val httpStatus: Int? = null
)

/**
 * Non-secret metadata for an encrypted API key slot stored in SecretVault.
 * Raw API keys are NEVER placed in this object or persisted outside EncryptedSharedPreferences.
 */
@Serializable
data class VaultCredentialMeta(
    val id: String,
    val providerId: String,
    val label: String,
    val maskedFingerprint: String,
    val status: KeySlotStatus = KeySlotStatus.ACTIVE,
    val createdAtMs: Long = 0L,
    val lastRotatedAtMs: Long = 0L,
    val lastUsedAtMs: Long = 0L,
    val lastCheckedAtMs: Long = 0L,
    val monthlyTokenQuota: Long = 0L,
    val tokensUsed: Long = 0L,
    val requestCount: Long = 0L,
    val errorCount: Long = 0L,
    val healthHistory: List<VaultHealthSample> = emptyList(),
    val quotaBuckets: List<Long> = emptyList(),
    val lastErrorRedacted: String? = null
)

@Serializable
data class VaultAuditEntry(
    val id: String,
    val timestampMs: Long,
    val providerId: String,
    val keyLabel: String,
    val maskedFingerprint: String,
    val eventType: VaultAuditEventType,
    val detail: String
)

/**
 * Pure-Kotlin helper logic for key masking, redaction, rotation selection,
 * key-age alerts, and telemetry aggregations.
 */
object VaultLogic {
    const val MAX_HEALTH_SAMPLES = 16
    const val MAX_QUOTA_BUCKETS = 12
    const val MAX_AUDIT_ENTRIES = 60

    fun maskApiKey(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "(empty)"
        if (trimmed.length <= 8) return "••••"
        val prefix = trimmed.take(3)
        val suffix = trimmed.takeLast(4)
        return "$prefix…$suffix"
    }

    fun redactSecret(message: String, secret: String): String {
        val cleanSecret = secret.trim()
        if (cleanSecret.length < 6) return message
        return message.replace(cleanSecret, "[REDACTED]")
    }

    fun keyAgeDays(lastRotatedAtMs: Long, nowMs: Long = System.currentTimeMillis()): Int {
        if (lastRotatedAtMs <= 0L || nowMs <= lastRotatedAtMs) return 0
        return ((nowMs - lastRotatedAtMs) / 86_400_000L).toInt()
    }

    fun rotationHealthLabel(ageDays: Int): String = when {
        ageDays >= 90 -> "Rotate Due"
        ageDays >= 45 -> "Aging"
        ageDays >= 14 -> "Healthy"
        else -> "Fresh"
    }

    fun successRatePercent(samples: List<VaultHealthSample>): Int? {
        if (samples.isEmpty()) return null
        val ok = samples.count { it.success }
        return ((ok * 100.0) / samples.size).roundToInt()
    }

    fun averageLatencyMs(samples: List<VaultHealthSample>): Long? {
        if (samples.isEmpty()) return null
        return (samples.sumOf { it.latencyMs } / samples.size).coerceAtLeast(0L)
    }

    fun quotaUtilizationPercent(tokensUsed: Long, monthlyQuota: Long): Int? {
        if (monthlyQuota <= 0L) return null
        return (((tokensUsed.coerceAtLeast(0L) * 100.0) / monthlyQuota)).roundToInt().coerceIn(0, 999)
    }

    fun appendHealthSample(
        history: List<VaultHealthSample>,
        sample: VaultHealthSample
    ): List<VaultHealthSample> = (history + sample).takeLast(MAX_HEALTH_SAMPLES)

    fun appendQuotaBucket(
        buckets: List<Long>,
        tokensDelta: Long
    ): List<Long> {
        val safeDelta = tokensDelta.coerceAtLeast(0L)
        return (buckets + safeDelta).takeLast(MAX_QUOTA_BUCKETS)
    }

    fun isUnderQuota(slot: VaultCredentialMeta): Boolean =
        slot.monthlyTokenQuota <= 0L || slot.tokensUsed < slot.monthlyTokenQuota

    /**
     * Selects the credential slot ID to use according to the provider's rotation policy.
     * Revoked slots are never returned, and under-quota healthy slots are preferred.
     */
    fun selectNextKeyId(
        slots: List<VaultCredentialMeta>,
        policy: KeyRotationPolicy,
        rotationCursor: Int = 0
    ): String? {
        val usable = slots.filter { it.status != KeySlotStatus.REVOKED }
        if (usable.isEmpty()) return null
        val withinQuota = usable.filter(::isUnderQuota).ifEmpty { usable }
        val active = withinQuota.firstOrNull { it.status == KeySlotStatus.ACTIVE }
            ?: usable.firstOrNull { it.status == KeySlotStatus.ACTIVE }

        return when (policy) {
            KeyRotationPolicy.MANUAL -> (active?.takeIf(::isUnderQuota) ?: withinQuota.first()).id
            KeyRotationPolicy.ROUND_ROBIN -> {
                val healthy = withinQuota.filter { it.status != KeySlotStatus.RATE_LIMITED }.ifEmpty { withinQuota }
                val idx = ((rotationCursor % healthy.size) + healthy.size) % healthy.size
                healthy[idx].id
            }
            KeyRotationPolicy.FAILOVER_ON_ERROR -> {
                if (active != null &&
                    isUnderQuota(active) &&
                    active.status == KeySlotStatus.ACTIVE &&
                    (active.healthHistory.lastOrNull()?.success != false)
                ) {
                    active.id
                } else {
                    withinQuota.firstOrNull {
                        it.id != active?.id &&
                            it.status != KeySlotStatus.RATE_LIMITED &&
                            it.healthHistory.lastOrNull()?.success != false
                    }?.id ?: withinQuota.firstOrNull { it.status != KeySlotStatus.RATE_LIMITED }?.id
                        ?: active?.id
                        ?: withinQuota.first().id
                }
            }
            KeyRotationPolicy.LEAST_USED -> {
                val healthy = withinQuota.filter { it.status != KeySlotStatus.RATE_LIMITED }.ifEmpty { withinQuota }
                healthy.minByOrNull { it.tokensUsed }?.id
            }
        }
    }

    data class CredentialFormatAssessment(
        val detectedFamily: String,
        val isPlausible: Boolean,
        val warning: String? = null
    )

    fun assessCredentialFormat(
        rawSecret: String,
        providerHint: String = "",
        allowOptionalLocal: Boolean = false
    ): CredentialFormatAssessment {
        val trimmed = rawSecret.trim()
        if (trimmed.isEmpty()) {
            return if (allowOptionalLocal) {
                CredentialFormatAssessment("Local / No Key", isPlausible = true, warning = null)
            } else {
                CredentialFormatAssessment("Empty", isPlausible = false, warning = "Enter or paste a credential")
            }
        }
        val hasEdgeWhitespace = rawSecret != trimmed || trimmed.any { it == '\n' || it == '\r' }
        val family = when {
            trimmed.startsWith("sk-ant-") -> "Anthropic Key"
            trimmed.startsWith("sk-or-") -> "OpenRouter Key"
            trimmed.startsWith("sk-proj-") -> "OpenAI Project Key"
            trimmed.startsWith("sk-") -> "OpenAI-style Key"
            trimmed.startsWith("AIza") -> "Google AIza Key"
            trimmed.startsWith("nvapi-") -> "NVIDIA NIM Key"
            trimmed.startsWith("gsk_") -> "Groq Key"
            trimmed.startsWith("xai-") -> "xAI Grok Key"
            trimmed.startsWith("github_pat_") || trimmed.startsWith("ghp_") -> "GitHub PAT"
            trimmed.length >= 16 -> "Custom Secret"
            else -> "Short Token"
        }
        val warn = when {
            hasEdgeWhitespace -> "Contains newline or edge spaces (will trim on save)"
            trimmed.length < 8 -> "Too short for standard API token"
            providerHint.contains("anthropic", ignoreCase = true) &&
                !trimmed.startsWith("sk-ant-") && !allowOptionalLocal ->
                "Anthropic keys usually start with sk-ant-"
            providerHint.contains("gemini", ignoreCase = true) &&
                !trimmed.startsWith("AIza") && !allowOptionalLocal ->
                "Gemini keys usually start with AIza"
            else -> null
        }
        return CredentialFormatAssessment(
            detectedFamily = family,
            isPlausible = trimmed.length >= 8 || allowOptionalLocal,
            warning = warn
        )
    }
}

@Serializable
data class VaultEndpointValidationResult(
    val providerId: String,
    val keyId: String? = null,
    val providerName: String,
    val apiStyleLabel: String,
    val endpointUrl: String,
    val urlTlsOk: Boolean,
    val modelsOk: Boolean,
    val modelsCount: Int = 0,
    val pingOk: Boolean,
    val httpStatus: Int? = null,
    val latencyMs: Long = 0L,
    val summary: String,
    val redactedDetails: String = "",
    val checkedAtMs: Long = System.currentTimeMillis()
) {
    val overallPassed: Boolean get() = urlTlsOk && pingOk
}
