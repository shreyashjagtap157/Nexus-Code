package com.example

import com.example.core.storage.KeyRotationPolicy
import com.example.core.storage.KeySlotStatus
import com.example.core.storage.VaultCredentialMeta
import com.example.core.storage.VaultHealthSample
import com.example.core.storage.VaultLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultLogicTest {

    @Test
    fun maskAndRedact_neverExposeSecret() {
        assertEquals("(empty)", VaultLogic.maskApiKey(""))
        assertEquals("••••", VaultLogic.maskApiKey("short1"))
        assertEquals("sk-…9z4Q", VaultLogic.maskApiKey("sk-example-token-9z4Q"))

        val redacted = VaultLogic.redactSecret(
            message = "HTTP 401 rejected token sk-secret-value-12345 on header",
            secret = "sk-secret-value-12345"
        )
        assertFalse(redacted.contains("sk-secret-value-12345"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun keyAgeAndRotationLabels_classifyThresholds() {
        val dayMs = 86_400_000L
        val now = 1_000L * dayMs
        assertEquals(0, VaultLogic.keyAgeDays(now, now))
        assertEquals("Fresh", VaultLogic.rotationHealthLabel(5))
        assertEquals("Healthy", VaultLogic.rotationHealthLabel(20))
        assertEquals("Aging", VaultLogic.rotationHealthLabel(50))
        assertEquals("Rotate Due", VaultLogic.rotationHealthLabel(95))
    }

    @Test
    fun selectNextKeyId_respectsAllPoliciesAndSkipsRevoked() {
        val slots = listOf(
            VaultCredentialMeta("k1", "p1", "Primary", "sk-…1111", KeySlotStatus.ACTIVE, tokensUsed = 900L, healthHistory = listOf(VaultHealthSample(1L, 120L, false, 500))),
            VaultCredentialMeta("k2", "p1", "Backup", "sk-…2222", KeySlotStatus.STANDBY, tokensUsed = 100L, healthHistory = listOf(VaultHealthSample(2L, 80L, true, 200))),
            VaultCredentialMeta("k3", "p1", "Old", "sk-…3333", KeySlotStatus.REVOKED, tokensUsed = 0L)
        )

        assertEquals("k1", VaultLogic.selectNextKeyId(slots, KeyRotationPolicy.MANUAL))
        assertEquals("k2", VaultLogic.selectNextKeyId(slots, KeyRotationPolicy.FAILOVER_ON_ERROR))
        assertEquals("k2", VaultLogic.selectNextKeyId(slots, KeyRotationPolicy.LEAST_USED))
        assertEquals("k1", VaultLogic.selectNextKeyId(slots, KeyRotationPolicy.ROUND_ROBIN, rotationCursor = 0))
        assertEquals("k2", VaultLogic.selectNextKeyId(slots, KeyRotationPolicy.ROUND_ROBIN, rotationCursor = 1))
        assertEquals("k1", VaultLogic.selectNextKeyId(slots, KeyRotationPolicy.ROUND_ROBIN, rotationCursor = 2))
    }

    @Test
    fun healthAndQuotaMetrics_computeAccuratelyAndCapBuffers() {
        val samples = listOf(
            VaultHealthSample(1L, 100L, true, 200),
            VaultHealthSample(2L, 200L, true, 200),
            VaultHealthSample(3L, 300L, false, 429)
        )
        assertEquals(67, VaultLogic.successRatePercent(samples))
        assertEquals(200L, VaultLogic.averageLatencyMs(samples))
        assertNull(VaultLogic.successRatePercent(emptyList()))
        assertNull(VaultLogic.quotaUtilizationPercent(500L, 0L))
        assertEquals(50, VaultLogic.quotaUtilizationPercent(500L, 1000L))

        var history = emptyList<VaultHealthSample>()
        repeat(25) { i -> history = VaultLogic.appendHealthSample(history, VaultHealthSample(i.toLong(), 50L, true)) }
        assertEquals(VaultLogic.MAX_HEALTH_SAMPLES, history.size)

        var buckets = emptyList<Long>()
        repeat(20) { i -> buckets = VaultLogic.appendQuotaBucket(buckets, i.toLong()) }
        assertEquals(VaultLogic.MAX_QUOTA_BUCKETS, buckets.size)
    }

    @Test
    fun selectNextKeyId_skipsQuotaExhaustedSlotWhenFallbackHasQuota() {
        val slots = listOf(
            VaultCredentialMeta("k1", "p1", "Primary", "sk-…1111", KeySlotStatus.ACTIVE, monthlyTokenQuota = 1000L, tokensUsed = 1000L),
            VaultCredentialMeta("k2", "p1", "Reserve", "sk-…2222", KeySlotStatus.STANDBY, monthlyTokenQuota = 5000L, tokensUsed = 250L)
        )
        assertEquals("k2", VaultLogic.selectNextKeyId(slots, KeyRotationPolicy.MANUAL))
        assertEquals("k2", VaultLogic.selectNextKeyId(slots, KeyRotationPolicy.FAILOVER_ON_ERROR))
        assertEquals("k2", VaultLogic.selectNextKeyId(slots, KeyRotationPolicy.LEAST_USED))
    }
}
