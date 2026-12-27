package com.example.enterprise

import android.content.Context
import android.os.StatFs
import com.example.core.model.SessionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.io.File
import java.io.FileOutputStream

/**
 * Tier 7: Space-Grade Reliability, Circuit Breaker, State Machine,
 * Memory Profiler, Disk Guardian & Crash Analyzer (Features 73–84).
 */
enum class BreakerState { CLOSED, OPEN, HALF_OPEN }

data class MemorySnapshot(val usedMb: Float, val freeMb: Float, val maxMb: Float, val usedPercent: Float, val leakTrendWarning: Boolean)

data class DiskHealthReport(val availableMb: Long, val cacheMb: Float, val recommendation: String)

data class CrashDiagnosis(val exceptionType: String, val message: String, val offendingFrame: String, val remediationHint: String)

class CircuitBreaker(
    private val failureThreshold: Int = 3,
    private val resetCooldownMs: Long = 30_000L,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private var state: BreakerState = BreakerState.CLOSED
    private var consecutiveFailures = 0
    private var openedAtMs = 0L

    @Synchronized
    fun currentState(): BreakerState {
        if (state == BreakerState.OPEN && clock() - openedAtMs >= resetCooldownMs) {
            state = BreakerState.HALF_OPEN
        }
        return state
    }

    @Synchronized
    fun allowRequest(): Boolean = currentState() != BreakerState.OPEN

    @Synchronized
    fun recordSuccess() {
        consecutiveFailures = 0
        state = BreakerState.CLOSED
    }

    @Synchronized
    fun recordFailure() {
        consecutiveFailures++
        if (consecutiveFailures >= failureThreshold) {
            state = BreakerState.OPEN
            openedAtMs = clock()
        }
    }

    @Synchronized
    fun failureCount(): Int = consecutiveFailures

    @Synchronized
    fun reset() {
        consecutiveFailures = 0
        openedAtMs = 0L
        state = BreakerState.CLOSED
    }
}

object ReliabilityTelemetrySuite {
    val providerBreaker = CircuitBreaker()
    private val heapHistoryMb = ArrayDeque<Float>()

    @OptIn(ExperimentalCoroutinesApi::class)
    val boundedIoDispatcher = Dispatchers.IO.limitedParallelism(6)

    @OptIn(ExperimentalCoroutinesApi::class)
    val boundedCpuDispatcher = Dispatchers.Default.limitedParallelism(4)

    /** Feature 78: Deterministic finite state machine verifying legal SessionStatus transitions. */
    fun canTransition(from: SessionStatus, to: SessionStatus): Boolean {
        if (from == to) return true
        return when (from) {
            SessionStatus.IDLE -> to in setOf(SessionStatus.RUNNING, SessionStatus.STOPPED)
            SessionStatus.RUNNING -> to in setOf(
                SessionStatus.WAITING_APPROVAL, SessionStatus.WAITING_INPUT,
                SessionStatus.COMPLETED, SessionStatus.STOPPED,
                SessionStatus.ERROR, SessionStatus.INTERRUPTED
            )
            SessionStatus.WAITING_APPROVAL, SessionStatus.WAITING_INPUT ->
                to in setOf(SessionStatus.RUNNING, SessionStatus.STOPPED, SessionStatus.INTERRUPTED, SessionStatus.ERROR)
            SessionStatus.COMPLETED, SessionStatus.STOPPED, SessionStatus.ERROR,
            SessionStatus.INTERRUPTED ->
                to in setOf(SessionStatus.RUNNING, SessionStatus.IDLE)
        }
    }

    /** Feature 75: Real-time JVM heap profiler with monotonic leak-trend heuristic. */
    @Synchronized
    fun sampleMemory(): MemorySnapshot {
        val rt = Runtime.getRuntime()
        val used = (rt.totalMemory() - rt.freeMemory()) / (1024f * 1024f)
        val max = rt.maxMemory() / (1024f * 1024f)
        val free = (max - used).coerceAtLeast(0f)
        val pct = if (max > 0f) (used / max) * 100f else 0f
        heapHistoryMb.addLast(used)
        if (heapHistoryMb.size > 10) heapHistoryMb.removeFirst()
        val trendUp = heapHistoryMb.size >= 5 && heapHistoryMb.last() - heapHistoryMb.first() > 24f && pct > 75f
        return MemorySnapshot(used, free, max, pct, trendUp)
    }

    /** Feature 82: Disk Space Guardian inspecting app storage & cache footprint. */
    fun inspectDiskHealth(context: Context): DiskHealthReport {
        val availMb = runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            stat.availableBytes / (1024L * 1024L)
        }.getOrDefault(0L)
        val cacheBytes = dirSizeBytes(context.cacheDir)
        val cacheMb = cacheBytes / (1024f * 1024f)
        val rec = when {
            availMb in 1..250 -> "Low storage (<250 MB). Clear artifact & embedding caches immediately."
            cacheMb > 80f -> "Cache exceeds 80 MB. Consider pruning temporary files."
            else -> "Storage healthy ($availMb MB free, ${"%.1f".format(cacheMb)} MB cache)."
        }
        return DiskHealthReport(availMb, cacheMb, rec)
    }

    /** Feature 84: Automated crash stacktrace parser & diagnostic advisor. */
    fun analyzeCrashDump(stacktrace: String): CrashDiagnosis {
        val lines = stacktrace.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val head = lines.firstOrNull().orEmpty()
        val exType = head.substringBefore(":").substringAfterLast('.').ifEmpty { "UnknownException" }
        val msg = head.substringAfter(":", "").trim()
        val appFrame = lines.firstOrNull { it.startsWith("at com.example") }
            ?: lines.firstOrNull { it.startsWith("at ") }
            ?: "No frame available"
        val hint = when {
            exType.contains("NullPointer") -> "Guard nullable values with safe calls (?.), requireNotNull, or explicit defaults."
            exType.contains("OutOfMemory") -> "Avoid loading full large files/bitmaps into RAM; stream in chunks and shrink caches."
            exType.contains("SecurityException") -> "Verify AndroidManifest permission or persisted SAF URI grants."
            exType.contains("IOException") || exType.contains("SocketTimeout") -> "Check connectivity, TLS CA config, retry policy, and circuit breaker state."
            exType.contains("IllegalState") -> "Validate lifecycle/state-machine preconditions before mutating state."
            exType.contains("IndexOutOfBounds") -> "Use getOrNull() or coerceIn() before indexing collections or strings."
            else -> "Inspect the offending frame above and add a targeted regression unit test."
        }
        return CrashDiagnosis(exType, msg, appFrame, hint)
    }

    /** Feature 81: Graceful degradation policy recommender. */
    fun degradationAdvice(isOnline: Boolean, httpStatus: Int?): String = when {
        !isOnline -> "Offline mode active: local browsing, AST intel, RAG search, Git, Review & Undo stay fully available."
        httpStatus == 429 -> "Rate limited (429): backing off with jitter and recommending switch to secondary provider profile."
        httpStatus != null && httpStatus >= 500 -> "Upstream 5xx error: retry with backoff or fail over to backup adapter."
        !providerBreaker.allowRequest() -> "Circuit breaker OPEN: pausing outbound probes briefly to prevent request storm."
        else -> "Nominal operation."
    }

    /** Feature 77: Atomic file replacement (write temp -> fsync -> rename). */
    fun atomicWriteBytes(target: File, bytes: ByteArray): Result<Unit> = runCatching {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.${System.nanoTime()}.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.flush()
            runCatching { out.fd.sync() }
        }
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
    }

    /** Feature 79: Redacted JSON telemetry & diagnostic report bundle. */
    fun buildTelemetryBundle(
        workspaceName: String,
        activeProviderCount: Int,
        auditEntryCount: Int,
        lastError: String? = null
    ): String {
        val mem = sampleMemory()
        val auditOk = ZeroTrustVault.verifyAuditChain().first
        val sanitizedErr = lastError?.let { ZeroTrustVault.sanitizeLog(it) }.orEmpty()
        return """
            {
              "schema": "anvil-telemetry-v1",
              "timestampMs": ${System.currentTimeMillis()},
              "workspace": "${workspaceName.replace("\"", "'")}",
              "providersConfigured": $activeProviderCount,
              "circuitBreakerState": "${providerBreaker.currentState().name}",
              "memoryUsedMb": ${"%.2f".format(mem.usedMb)},
              "memoryMaxMb": ${"%.2f".format(mem.maxMb)},
              "memoryLeakWarning": ${mem.leakTrendWarning},
              "auditChainEntries": $auditEntryCount,
              "auditChainIntact": $auditOk,
              "lastErrorRedacted": "${sanitizedErr.replace("\"", "'").replace("\n", " ")}"
            }
        """.trimIndent()
    }

    private fun dirSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { if (it.isFile) total += it.length() }
        return total
    }
}
