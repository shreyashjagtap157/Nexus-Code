package com.example.core.model

enum class WorkspaceKind {
    LOCAL_PRIVATE,
    SAF_TREE
}

data class Workspace(
    val id: String,
    val name: String,
    val kind: WorkspaceKind,
    val rootPath: String,
    val treeUri: String? = null,
    val isGitRepo: Boolean = false,
    val remoteGitEnabled: Boolean = false,
    val lastOpenedAtMs: Long = System.currentTimeMillis(),
    val createdAtMs: Long = System.currentTimeMillis()
)

data class FileNode(
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val lastModifiedMs: Long = 0L,
    val isIgnored: Boolean = false,
    val isProtected: Boolean = false,
    val childrenLoaded: Boolean = false,
    val depth: Int = 0
)

enum class FileEncoding(val label: String) {
    UTF_8("UTF-8"),
    UTF_16_LE("UTF-16 LE"),
    UTF_16_BE("UTF-16 BE"),
    LATIN_1("Latin-1")
}

enum class LineEnding(val label: String, val sequence: String) {
    LF("LF", "\n"),
    CRLF("CRLF", "\r\n")
}

data class FileMetadata(
    val relativePath: String,
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val mimeType: String,
    val lineCount: Int,
    val encoding: FileEncoding,
    val lineEnding: LineEnding,
    val isBinary: Boolean,
    val sha256: String,
    val isProtected: Boolean = false
)

enum class ChangeType {
    CREATE_FILE,
    MODIFY_FILE,
    DELETE_FILE,
    MOVE_PATH,
    CREATE_DIR,
    GIT_COMMIT
}

enum class DiffLineKind {
    CONTEXT, ADD, REMOVE, HEADER
}

data class DiffLine(
    val kind: DiffLineKind,
    val text: String,
    val oldLineNumber: Int? = null,
    val newLineNumber: Int? = null
)

data class DiffHunk(
    val index: Int,
    val header: String,
    val oldStart: Int,
    val oldCount: Int,
    val newStart: Int,
    val newCount: Int,
    val lines: List<DiffLine>,
    val decision: HunkDecision = HunkDecision.PENDING
)

enum class HunkDecision {
    PENDING, ACCEPTED, REJECTED
}

enum class ProposedChangeStatus {
    PENDING, APPLIED, REJECTED
}

data class ProposedChange(
    val id: String,
    val sessionId: String,
    val workspaceId: String,
    val toolCallId: String,
    val changeType: ChangeType,
    val relativePath: String,
    val targetPath: String? = null,
    val originalContent: String? = null,
    val proposedContent: String? = null,
    val originalHash: String? = null,
    val unifiedDiff: String = "",
    val hunks: List<DiffHunk> = emptyList(),
    val status: ProposedChangeStatus = ProposedChangeStatus.PENDING,
    val validationWarning: String? = null,
    val staleDiskWarning: Boolean = false,
    val commitMessage: String? = null,
    val description: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

data class JournalEntry(
    val id: String,
    val sessionId: String,
    val workspaceId: String,
    val changeType: ChangeType,
    val relativePath: String,
    val targetPath: String? = null,
    val beforeContent: String? = null,
    val afterContent: String? = null,
    val beforeExisted: Boolean = false,
    val isUndo: Boolean = false,
    val undoneByEntryId: String? = null,
    val description: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class WorkspaceNote(
    val workspaceId: String,
    val key: String,
    val value: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class ArtifactRecord(
    val id: String,
    val sessionId: String,
    val name: String,
    val content: String,
    val sizeBytes: Long,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class GitStatusSummary(
    val branch: String,
    val isClean: Boolean,
    val staged: List<String>,
    val modified: List<String>,
    val untracked: List<String>,
    val deleted: List<String>,
    val diffText: String = ""
)

data class GitCommitInfo(
    val shortId: String,
    val fullId: String,
    val author: String,
    val message: String,
    val timestampMs: Long
)

data class GitBranchInfo(
    val name: String,
    val isCurrent: Boolean,
    val isRemote: Boolean = false
)

enum class ThemeMode(val displayName: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

enum class ThemeAccent(val displayName: String) {
    CYAN("Cyan"),
    EMERALD("Emerald"),
    AMBER("Amber"),
    VIOLET("Violet"),
    ROSE("Rose"),
    SUNSET("Sunset")
}

enum class UiStylePreset(val displayName: String, val subtitle: String) {
    OBSIDIAN_GLASS("Obsidian Glass", "Frosted layers & crisp hairlines"),
    SWISS_MONO("Swiss Mono", "Sharp architectural monochrome grid"),
    EXPRESSIVE_FLUID("Expressive Fluid", "Bold M3 pills & lively depth"),
    TACTICAL_HUD("Tactical HUD", "Cyber-industrial micro-accents")
}

data class ProviderPricingRate(
    val inputPerMillionUsd: Double = 0.0,
    val outputPerMillionUsd: Double = 0.0
)

data class BudgetAlertConfig(
    val enabled: Boolean = true,
    val preRunConfirmEnabled: Boolean = true,
    val systemNotificationsEnabled: Boolean = true,
    val taskWarnCostUsd: Double = 0.25,
    val monthlySpendWarnUsd: Double = 10.0,
    val warnTokenPercent: Int = 80,
    val preRunProjectedTokensWarn: Int = 80_000
)

/**
 * Dynamic spatial glassmorphic theme configuration (persisted in DataStore).
 * Uses pure-Kotlin hex parsing so validation & clamping are JVM-testable.
 */
data class GlassThemeConfig(
    val blurIntensityDp: Int = 16,
    val obsidianTintHex: String = DEFAULT_OBSIDIAN_TINT_HEX,
    val obsidianTintOpacity: Int = 86,
    val hairlineAccentHex: String? = null,
    val hairlineOpacity: Int = 65,
    val hairlineWidthDp: Float = 1.0f,
    val ambientGlowIntensity: Int = 55,
    val ambientGlowHex: String? = null
) {
    fun normalized(): GlassThemeConfig = copy(
        blurIntensityDp = blurIntensityDp.coerceIn(0, 32),
        obsidianTintHex = normalizeHexColor(obsidianTintHex) ?: DEFAULT_OBSIDIAN_TINT_HEX,
        obsidianTintOpacity = obsidianTintOpacity.coerceIn(35, 98),
        hairlineAccentHex = hairlineAccentHex?.let { normalizeHexColor(it) },
        hairlineOpacity = hairlineOpacity.coerceIn(10, 100),
        hairlineWidthDp = hairlineWidthDp.coerceIn(0.5f, 2.5f),
        ambientGlowIntensity = ambientGlowIntensity.coerceIn(0, 100),
        ambientGlowHex = ambientGlowHex?.let { normalizeHexColor(it) }
    )

    companion object {
        const val DEFAULT_OBSIDIAN_TINT_HEX = "#0B1224"
        val Default = GlassThemeConfig()

        val obsidianTintPresets = listOf(
            "Obsidian" to "#0B1224",
            "Void" to "#05070D",
            "Midnight" to "#0F172A",
            "Graphite" to "#111827",
            "Abyss" to "#071318",
            "Cosmic" to "#160D21"
        )

        val hairlineAccentPresets = listOf(
            "Cyan" to "#38BDF8",
            "Emerald" to "#34D399",
            "Amber" to "#FBBF24",
            "Violet" to "#A78BFA",
            "Rose" to "#FB7185",
            "Sunset" to "#FB923C",
            "Ice" to "#E2E8F0",
            "Matrix" to "#4ADE80"
        )

        val ambientGlowPresets = listOf(
            "Nexus Cyan" to "#38BDF8",
            "Ultraviolet" to "#8B5CF6",
            "Emerald" to "#10B981",
            "Solar" to "#F59E0B",
            "Crimson" to "#F43F5E",
            "Indigo" to "#6366F1"
        )

        /**
         * Normalizes `#RGB`, `#RRGGBB`, or `#AARRGGBB` (with or without leading `#`)
         * into canonical uppercase `#RRGGBB`, or returns null if invalid.
         */
        fun normalizeHexColor(raw: String?): String? {
            val cleaned = raw?.trim()?.removePrefix("#")?.uppercase() ?: return null
            val isHex = cleaned.all { it in "0123456789ABCDEF" }
            if (!isHex) return null
            return when (cleaned.length) {
                3 -> "#" + buildString {
                    cleaned.forEach { ch -> append(ch).append(ch) }
                }
                6 -> "#$cleaned"
                8 -> "#${cleaned.substring(2)}"
                else -> null
            }
        }

        /**
         * Parses a hex color string to an opaque ARGB Long (`0xFFRRGGBB`), or null if invalid.
         */
        fun parseArgbLong(raw: String?): Long? {
            val normalized = normalizeHexColor(raw) ?: return null
            val rgb = normalized.removePrefix("#").toLongOrNull(16) ?: return null
            return 0xFF000000L or rgb
        }
    }
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val themeAccent: ThemeAccent = ThemeAccent.CYAN,
    val stylePreset: UiStylePreset = UiStylePreset.OBSIDIAN_GLASS,
    val glassTheme: GlassThemeConfig = GlassThemeConfig.Default,
    val dynamicColor: Boolean = false,
    val highContrast: Boolean = false,
    val editorFontSizeSp: Int = 13,
    val editorSoftWrap: Boolean = false,
    val showMinimap: Boolean = false,
    val zenMode: Boolean = false,
    val ephemeralMode: Boolean = false,
    val fontScalePercent: Int = 100,
    val activePersonaId: String = "generalist",
    val rbacRole: String = "DEVELOPER",
    val defaultApprovalMode: ApprovalMode = ApprovalMode.ASK_EVERY_TIME,
    val defaultLimits: TaskLimits = TaskLimits(),
    val allowedCommands: Set<String> = emptySet(),
    val approvedCommandSignatures: Set<String> = emptySet(),
    val webToolsEnabled: Boolean = false,
    val webDomainAllowlist: Set<String> = emptySet(),
    val protectedPaths: List<String> = defaultProtectedPaths,
    val ignorePatterns: List<String> = defaultIgnorePatterns,
    val allowCleartextLocalHosts: Boolean = true,
    val defaultProviderId: String? = null,
    val maxExportFileBytes: Int = 32_768,
    val includeLargeFilesInExport: Boolean = false,
    val pricingRates: Map<String, ProviderPricingRate> = emptyMap(),
    val budgetConfig: BudgetAlertConfig = BudgetAlertConfig(),
    val autoTestOnFileChange: Boolean = true,
    val autoRepairFailingTests: Boolean = true,
    val maxAutoRepairAttempts: Int = 2,
    val hapticFeedbackEnabled: Boolean = true
) {
    companion object {
        val defaultProtectedPaths = listOf(
            ".git/**",
            "*.jks",
            "*.keystore",
            "*.p12",
            "*.pfx",
            "debug.keystore",
            ".env",
            ".env.*"
        )
        val defaultIgnorePatterns = listOf(
            ".git",
            "node_modules",
            "build",
            ".gradle",
            "__pycache__",
            ".DS_Store",
            "*.class",
            "*.dex"
        )
    }
}
