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

    /**
     * Selects the credential slot ID to use according to the provider's rotation policy.
     * Revoked slots are never returned.
     */
    fun selectNextKeyId(
        slots: List<VaultCredentialMeta>,
        policy: KeyRotationPolicy,
        rotationCursor: Int = 0
    ): String? {
        val usable = slots.filter { it.status != KeySlotStatus.REVOKED }
        if (usable.isEmpty()) return null
        val active = usable.firstOrNull { it.status == KeySlotStatus.ACTIVE }

        return when (policy) {
            KeyRotationPolicy.MANUAL -> (active ?: usable.first()).id
            KeyRotationPolicy.ROUND_ROBIN -> {
                val healthy = usable.filter { it.status != KeySlotStatus.RATE_LIMITED }.ifEmpty { usable }
                val idx = ((rotationCursor % healthy.size) + healthy.size) % healthy.size
                healthy[idx].id
            }
            KeyRotationPolicy.FAILOVER_ON_ERROR -> {
                val activeHealthy = active != null &&
                    active.status == KeySlotStatus.ACTIVE &&
                    (active.healthHistory.lastOrNull()?.success != false)
                if (activeHealthy && active != null) {
                    active.id
                } else {
                    usable.firstOrNull {
                        it.id != active?.id &&
                            it.status != KeySlotStatus.RATE_LIMITED &&
                            it.healthHistory.lastOrNull()?.success != false
                    }?.id ?: usable.firstOrNull { it.status != KeySlotStatus.RATE_LIMITED }?.id
                        ?: active?.id
                        ?: usable.first().id
                }
            }
            KeyRotationPolicy.LEAST_USED -> {
                val healthy = usable.filter { it.status != KeySlotStatus.RATE_LIMITED }.ifEmpty { usable }
                healthy.minByOrNull { it.tokensUsed }?.id
            }
        }
    }
}
