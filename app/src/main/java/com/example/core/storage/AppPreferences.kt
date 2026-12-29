package com.example.core.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.AppSettings
import com.example.core.model.ApprovalMode
import com.example.core.model.BudgetAlertConfig
import com.example.core.model.GlassThemeConfig
import com.example.core.model.ProviderPricingRate
import com.example.core.model.TaskLimits
import com.example.core.model.ThemeAccent
import com.example.core.model.ThemeMode
import com.example.core.model.UiStylePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val Context.anvilDataStore by preferencesDataStore(name = "anvil_settings")

class AppPreferences(private val context: Context) {

    private object Keys {
        const val BOOT_SEEDED = "boot_seeded"
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_ACCENT = stringPreferencesKey("theme_accent")
        val STYLE_PRESET = stringPreferencesKey("style_preset")
        val GLASS_BLUR_DP = intPreferencesKey("glass_blur_dp")
        val OBSIDIAN_TINT_HEX = stringPreferencesKey("obsidian_tint_hex")
        val OBSIDIAN_TINT_OPACITY = intPreferencesKey("obsidian_tint_opacity")
        val HAIRLINE_ACCENT_HEX = stringPreferencesKey("hairline_accent_hex")
        val HAIRLINE_OPACITY = intPreferencesKey("hairline_opacity")
        val HAIRLINE_WIDTH_DP = floatPreferencesKey("hairline_width_dp")
        val AMBIENT_GLOW_INTENSITY = intPreferencesKey("ambient_glow_intensity")
        val AMBIENT_GLOW_HEX = stringPreferencesKey("ambient_glow_hex")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val EDITOR_FONT_SIZE = intPreferencesKey("editor_font_size")
        val EDITOR_SOFT_WRAP = booleanPreferencesKey("editor_soft_wrap")
        val SHOW_MINIMAP = booleanPreferencesKey("show_minimap")
        val ZEN_MODE = booleanPreferencesKey("zen_mode")
        val EPHEMERAL_MODE = booleanPreferencesKey("ephemeral_mode")
        val FONT_SCALE_PERCENT = intPreferencesKey("font_scale_percent")
        val ACTIVE_PERSONA_ID = stringPreferencesKey("active_persona_id")
        val RBAC_ROLE = stringPreferencesKey("rbac_role")
        val APPROVAL_MODE = stringPreferencesKey("approval_mode")
        val MAX_STEPS = intPreferencesKey("max_steps")
        val MAX_TOKENS = intPreferencesKey("max_tokens")
        val MAX_WALL_CLOCK = intPreferencesKey("max_wall_clock")
        val MAX_CONSEC_ERRORS = intPreferencesKey("max_consec_errors")
        val ALLOWED_COMMANDS = stringSetPreferencesKey("allowed_commands")
        val APPROVED_CMD_SIGS = stringSetPreferencesKey("approved_cmd_sigs")
        val WEB_TOOLS_ENABLED = booleanPreferencesKey("web_tools_enabled")
        val WEB_DOMAINS = stringSetPreferencesKey("web_domains")
        val PROTECTED_PATHS = stringPreferencesKey("protected_paths")
        val IGNORE_PATTERNS = stringPreferencesKey("ignore_patterns")
        val ALLOW_CLEARTEXT_LOCAL = booleanPreferencesKey("allow_cleartext_local")
        val DEFAULT_PROVIDER_ID = stringPreferencesKey("default_provider_id")
        val MAX_EXPORT_BYTES = intPreferencesKey("max_export_bytes")
        val INCLUDE_LARGE_EXPORT = booleanPreferencesKey("include_large_export")
        val PRICING_RATES = stringPreferencesKey("pricing_rates")
        val BUDGET_ENABLED = booleanPreferencesKey("budget_enabled")
        val BUDGET_PRERUN_CONFIRM = booleanPreferencesKey("budget_prerun_confirm")
        val BUDGET_SYSTEM_NOTIF = booleanPreferencesKey("budget_system_notif")
        val BUDGET_TASK_WARN_USD = doublePreferencesKey("budget_task_warn_usd")
        val BUDGET_MONTHLY_WARN_USD = doublePreferencesKey("budget_monthly_warn_usd")
        val BUDGET_WARN_TOKEN_PCT = intPreferencesKey("budget_warn_token_pct")
        val BUDGET_PRERUN_TOKENS_WARN = intPreferencesKey("budget_prerun_tokens_warn")
        val AUTO_TEST_ON_FILE_CHANGE = booleanPreferencesKey("auto_test_on_file_change")
        val AUTO_REPAIR_FAILING_TESTS = booleanPreferencesKey("auto_repair_failing_tests")
        val MAX_AUTO_REPAIR_ATTEMPTS = intPreferencesKey("max_auto_repair_attempts")
        val HAPTIC_FEEDBACK_ENABLED = booleanPreferencesKey("haptic_feedback_enabled")
    }

    private val bootPrefs: SharedPreferences =
        context.getSharedPreferences("anvil_settings_boot", Context.MODE_PRIVATE)

    private val writeMutex = Mutex()

    val settingsFlow: Flow<AppSettings> = context.anvilDataStore.data.map(::decodePreferences)

    private val _settingsState = MutableStateFlow(readInitialSync())
    val settingsState: StateFlow<AppSettings> = _settingsState.asStateFlow()

    fun currentSync(): AppSettings = _settingsState.value

    suspend fun current(): AppSettings = _settingsState.value

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        writeMutex.withLock {
            val next = sanitizeSettings(transform(_settingsState.value))
            _settingsState.value = next
            withContext(Dispatchers.IO) {
                writeBootSnapshot(next, commit = true)
                context.anvilDataStore.edit { p ->
                    p[Keys.THEME_MODE] = next.themeMode.name
                    p[Keys.THEME_ACCENT] = next.themeAccent.name
                    p[Keys.STYLE_PRESET] = next.stylePreset.name
                    val glass = next.glassTheme.normalized()
                    p[Keys.GLASS_BLUR_DP] = glass.blurIntensityDp
                    p[Keys.OBSIDIAN_TINT_HEX] = glass.obsidianTintHex
                    p[Keys.OBSIDIAN_TINT_OPACITY] = glass.obsidianTintOpacity
                    if (glass.hairlineAccentHex != null) p[Keys.HAIRLINE_ACCENT_HEX] = glass.hairlineAccentHex
                    else p.remove(Keys.HAIRLINE_ACCENT_HEX)
                    p[Keys.HAIRLINE_OPACITY] = glass.hairlineOpacity
                    p[Keys.HAIRLINE_WIDTH_DP] = glass.hairlineWidthDp
                    p[Keys.AMBIENT_GLOW_INTENSITY] = glass.ambientGlowIntensity
                    if (glass.ambientGlowHex != null) p[Keys.AMBIENT_GLOW_HEX] = glass.ambientGlowHex
                    else p.remove(Keys.AMBIENT_GLOW_HEX)
                    p[Keys.DYNAMIC_COLOR] = next.dynamicColor
                    p[Keys.HIGH_CONTRAST] = next.highContrast
                    p[Keys.EDITOR_FONT_SIZE] = next.editorFontSizeSp
                    p[Keys.EDITOR_SOFT_WRAP] = next.editorSoftWrap
                    p[Keys.SHOW_MINIMAP] = next.showMinimap
                    p[Keys.ZEN_MODE] = next.zenMode
                    p[Keys.EPHEMERAL_MODE] = next.ephemeralMode
                    p[Keys.FONT_SCALE_PERCENT] = next.fontScalePercent
                    p[Keys.ACTIVE_PERSONA_ID] = next.activePersonaId
                    p[Keys.RBAC_ROLE] = next.rbacRole
                    p[Keys.APPROVAL_MODE] = next.defaultApprovalMode.name
                    p[Keys.MAX_STEPS] = next.defaultLimits.maxSteps
                    p[Keys.MAX_TOKENS] = next.defaultLimits.maxTokens
                    p[Keys.MAX_WALL_CLOCK] = next.defaultLimits.maxWallClockMinutes
                    p[Keys.MAX_CONSEC_ERRORS] = next.defaultLimits.maxConsecutiveErrors
                    p[Keys.ALLOWED_COMMANDS] = next.allowedCommands
                    p[Keys.APPROVED_CMD_SIGS] = next.approvedCommandSignatures
                    p[Keys.WEB_TOOLS_ENABLED] = next.webToolsEnabled
                    p[Keys.WEB_DOMAINS] = next.webDomainAllowlist
                    p[Keys.PROTECTED_PATHS] = next.protectedPaths.joinToString("\n")
                    p[Keys.IGNORE_PATTERNS] = next.ignorePatterns.joinToString("\n")
                    p[Keys.ALLOW_CLEARTEXT_LOCAL] = next.allowCleartextLocalHosts
                    if (next.defaultProviderId != null) p[Keys.DEFAULT_PROVIDER_ID] = next.defaultProviderId
                    else p.remove(Keys.DEFAULT_PROVIDER_ID)
                    p[Keys.MAX_EXPORT_BYTES] = next.maxExportFileBytes
                    p[Keys.INCLUDE_LARGE_EXPORT] = next.includeLargeFilesInExport
                    p[Keys.PRICING_RATES] = encodePricingRates(next.pricingRates)
                    p[Keys.BUDGET_ENABLED] = next.budgetConfig.enabled
                    p[Keys.BUDGET_PRERUN_CONFIRM] = next.budgetConfig.preRunConfirmEnabled
                    p[Keys.BUDGET_SYSTEM_NOTIF] = next.budgetConfig.systemNotificationsEnabled
                    p[Keys.BUDGET_TASK_WARN_USD] = next.budgetConfig.taskWarnCostUsd
                    p[Keys.BUDGET_MONTHLY_WARN_USD] = next.budgetConfig.monthlySpendWarnUsd
                    p[Keys.BUDGET_WARN_TOKEN_PCT] = next.budgetConfig.warnTokenPercent
                    p[Keys.BUDGET_PRERUN_TOKENS_WARN] = next.budgetConfig.preRunProjectedTokensWarn
                    p[Keys.AUTO_TEST_ON_FILE_CHANGE] = next.autoTestOnFileChange
                    p[Keys.AUTO_REPAIR_FAILING_TESTS] = next.autoRepairFailingTests
                    p[Keys.MAX_AUTO_REPAIR_ATTEMPTS] = next.maxAutoRepairAttempts
                    p[Keys.HAPTIC_FEEDBACK_ENABLED] = next.hapticFeedbackEnabled
                }
            }
        }
    }

    private fun readInitialSync(): AppSettings {
        if (bootPrefs.getBoolean(Keys.BOOT_SEEDED, false)) {
            return readBootSnapshot(bootPrefs)
        }
        val migrated = runCatching {
            runBlocking(Dispatchers.IO) {
                decodePreferences(context.anvilDataStore.data.first())
            }
        }.getOrDefault(AppSettings())
        val sanitized = sanitizeSettings(migrated)
        writeBootSnapshot(sanitized, commit = false)
        return sanitized
    }

    private fun readBootSnapshot(sp: SharedPreferences): AppSettings {
        val protectedRaw = if (sp.contains(Keys.PROTECTED_PATHS.name)) sp.getString(Keys.PROTECTED_PATHS.name, null) else null
        val ignoreRaw = if (sp.contains(Keys.IGNORE_PATTERNS.name)) sp.getString(Keys.IGNORE_PATTERNS.name, null) else null
        return sanitizeSettings(
            AppSettings(
                themeMode = sp.getString(Keys.THEME_MODE.name, null)?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
                themeAccent = sp.getString(Keys.THEME_ACCENT.name, null)?.let { runCatching { ThemeAccent.valueOf(it) }.getOrNull() } ?: ThemeAccent.CYAN,
                stylePreset = sp.getString(Keys.STYLE_PRESET.name, null)?.let { runCatching { UiStylePreset.valueOf(it) }.getOrNull() } ?: UiStylePreset.OBSIDIAN_GLASS,
                glassTheme = GlassThemeConfig(
                    blurIntensityDp = sp.getInt(Keys.GLASS_BLUR_DP.name, GlassThemeConfig.Default.blurIntensityDp),
                    obsidianTintHex = sp.getString(Keys.OBSIDIAN_TINT_HEX.name, null) ?: GlassThemeConfig.Default.obsidianTintHex,
                    obsidianTintOpacity = sp.getInt(Keys.OBSIDIAN_TINT_OPACITY.name, GlassThemeConfig.Default.obsidianTintOpacity),
                    hairlineAccentHex = sp.getString(Keys.HAIRLINE_ACCENT_HEX.name, null),
                    hairlineOpacity = sp.getInt(Keys.HAIRLINE_OPACITY.name, GlassThemeConfig.Default.hairlineOpacity),
                    hairlineWidthDp = sp.getFloat(Keys.HAIRLINE_WIDTH_DP.name, GlassThemeConfig.Default.hairlineWidthDp),
                    ambientGlowIntensity = sp.getInt(Keys.AMBIENT_GLOW_INTENSITY.name, GlassThemeConfig.Default.ambientGlowIntensity),
                    ambientGlowHex = sp.getString(Keys.AMBIENT_GLOW_HEX.name, null)
                ).normalized(),
                dynamicColor = sp.getBoolean(Keys.DYNAMIC_COLOR.name, false),
                highContrast = sp.getBoolean(Keys.HIGH_CONTRAST.name, false),
                editorFontSizeSp = sp.getInt(Keys.EDITOR_FONT_SIZE.name, 13),
                editorSoftWrap = sp.getBoolean(Keys.EDITOR_SOFT_WRAP.name, false),
                showMinimap = sp.getBoolean(Keys.SHOW_MINIMAP.name, false),
                zenMode = sp.getBoolean(Keys.ZEN_MODE.name, false),
                ephemeralMode = sp.getBoolean(Keys.EPHEMERAL_MODE.name, false),
                fontScalePercent = sp.getInt(Keys.FONT_SCALE_PERCENT.name, 100),
                activePersonaId = sp.getString(Keys.ACTIVE_PERSONA_ID.name, null) ?: "generalist",
                rbacRole = sp.getString(Keys.RBAC_ROLE.name, null) ?: "DEVELOPER",
                defaultApprovalMode = sp.getString(Keys.APPROVAL_MODE.name, null)?.let { runCatching { ApprovalMode.valueOf(it) }.getOrNull() } ?: ApprovalMode.ASK_EVERY_TIME,
                defaultLimits = TaskLimits(
                    maxSteps = sp.getInt(Keys.MAX_STEPS.name, 60),
                    maxTokens = sp.getInt(Keys.MAX_TOKENS.name, 200_000),
                    maxWallClockMinutes = sp.getInt(Keys.MAX_WALL_CLOCK.name, 20),
                    maxConsecutiveErrors = sp.getInt(Keys.MAX_CONSEC_ERRORS.name, 5)
                ),
                allowedCommands = sp.getStringSet(Keys.ALLOWED_COMMANDS.name, null)?.toSet() ?: emptySet(),
                approvedCommandSignatures = sp.getStringSet(Keys.APPROVED_CMD_SIGS.name, null)?.toSet() ?: emptySet(),
                webToolsEnabled = sp.getBoolean(Keys.WEB_TOOLS_ENABLED.name, false),
                webDomainAllowlist = sp.getStringSet(Keys.WEB_DOMAINS.name, null)?.toSet() ?: emptySet(),
                protectedPaths = protectedRaw?.split("\n")?.map { it.trim() }?.filter { it.isNotEmpty() }
                    ?: AppSettings.defaultProtectedPaths,
                ignorePatterns = ignoreRaw?.split("\n")?.map { it.trim() }?.filter { it.isNotEmpty() }
                    ?: AppSettings.defaultIgnorePatterns,
                allowCleartextLocalHosts = sp.getBoolean(Keys.ALLOW_CLEARTEXT_LOCAL.name, true),
                defaultProviderId = sp.getString(Keys.DEFAULT_PROVIDER_ID.name, null),
                maxExportFileBytes = sp.getInt(Keys.MAX_EXPORT_BYTES.name, 32_768),
                includeLargeFilesInExport = sp.getBoolean(Keys.INCLUDE_LARGE_EXPORT.name, false),
                pricingRates = decodePricingRates(sp.getString(Keys.PRICING_RATES.name, null)),
                budgetConfig = BudgetAlertConfig(
                    enabled = sp.getBoolean(Keys.BUDGET_ENABLED.name, true),
                    preRunConfirmEnabled = sp.getBoolean(Keys.BUDGET_PRERUN_CONFIRM.name, true),
                    systemNotificationsEnabled = sp.getBoolean(Keys.BUDGET_SYSTEM_NOTIF.name, true),
                    taskWarnCostUsd = sp.getFloat(Keys.BUDGET_TASK_WARN_USD.name, 0.25f).toDouble(),
                    monthlySpendWarnUsd = sp.getFloat(Keys.BUDGET_MONTHLY_WARN_USD.name, 10.0f).toDouble(),
                    warnTokenPercent = sp.getInt(Keys.BUDGET_WARN_TOKEN_PCT.name, 80),
                    preRunProjectedTokensWarn = sp.getInt(Keys.BUDGET_PRERUN_TOKENS_WARN.name, 80_000)
                ),
                autoTestOnFileChange = sp.getBoolean(Keys.AUTO_TEST_ON_FILE_CHANGE.name, true),
                autoRepairFailingTests = sp.getBoolean(Keys.AUTO_REPAIR_FAILING_TESTS.name, true),
                maxAutoRepairAttempts = sp.getInt(Keys.MAX_AUTO_REPAIR_ATTEMPTS.name, 2),
                hapticFeedbackEnabled = sp.getBoolean(Keys.HAPTIC_FEEDBACK_ENABLED.name, true)
            )
        )
    }

    private fun writeBootSnapshot(settings: AppSettings, commit: Boolean) {
        val glass = settings.glassTheme.normalized()
        val editor = bootPrefs.edit()
            .putBoolean(Keys.BOOT_SEEDED, true)
            .putString(Keys.THEME_MODE.name, settings.themeMode.name)
            .putString(Keys.THEME_ACCENT.name, settings.themeAccent.name)
            .putString(Keys.STYLE_PRESET.name, settings.stylePreset.name)
            .putInt(Keys.GLASS_BLUR_DP.name, glass.blurIntensityDp)
            .putString(Keys.OBSIDIAN_TINT_HEX.name, glass.obsidianTintHex)
            .putInt(Keys.OBSIDIAN_TINT_OPACITY.name, glass.obsidianTintOpacity)
            .putInt(Keys.HAIRLINE_OPACITY.name, glass.hairlineOpacity)
            .putFloat(Keys.HAIRLINE_WIDTH_DP.name, glass.hairlineWidthDp)
            .putInt(Keys.AMBIENT_GLOW_INTENSITY.name, glass.ambientGlowIntensity)
            .putBoolean(Keys.DYNAMIC_COLOR.name, settings.dynamicColor)
            .putBoolean(Keys.HIGH_CONTRAST.name, settings.highContrast)
            .putInt(Keys.EDITOR_FONT_SIZE.name, settings.editorFontSizeSp)
            .putBoolean(Keys.EDITOR_SOFT_WRAP.name, settings.editorSoftWrap)
            .putBoolean(Keys.SHOW_MINIMAP.name, settings.showMinimap)
            .putBoolean(Keys.ZEN_MODE.name, settings.zenMode)
            .putBoolean(Keys.EPHEMERAL_MODE.name, settings.ephemeralMode)
            .putInt(Keys.FONT_SCALE_PERCENT.name, settings.fontScalePercent)
            .putString(Keys.ACTIVE_PERSONA_ID.name, settings.activePersonaId)
            .putString(Keys.RBAC_ROLE.name, settings.rbacRole)
            .putString(Keys.APPROVAL_MODE.name, settings.defaultApprovalMode.name)
            .putInt(Keys.MAX_STEPS.name, settings.defaultLimits.maxSteps)
            .putInt(Keys.MAX_TOKENS.name, settings.defaultLimits.maxTokens)
            .putInt(Keys.MAX_WALL_CLOCK.name, settings.defaultLimits.maxWallClockMinutes)
            .putInt(Keys.MAX_CONSEC_ERRORS.name, settings.defaultLimits.maxConsecutiveErrors)
            .putStringSet(Keys.ALLOWED_COMMANDS.name, settings.allowedCommands.toSet())
            .putStringSet(Keys.APPROVED_CMD_SIGS.name, settings.approvedCommandSignatures.toSet())
            .putBoolean(Keys.WEB_TOOLS_ENABLED.name, settings.webToolsEnabled)
            .putStringSet(Keys.WEB_DOMAINS.name, settings.webDomainAllowlist.toSet())
            .putString(Keys.PROTECTED_PATHS.name, settings.protectedPaths.joinToString("\n"))
            .putString(Keys.IGNORE_PATTERNS.name, settings.ignorePatterns.joinToString("\n"))
            .putBoolean(Keys.ALLOW_CLEARTEXT_LOCAL.name, settings.allowCleartextLocalHosts)
            .putInt(Keys.MAX_EXPORT_BYTES.name, settings.maxExportFileBytes)
            .putBoolean(Keys.INCLUDE_LARGE_EXPORT.name, settings.includeLargeFilesInExport)
            .putString(Keys.PRICING_RATES.name, encodePricingRates(settings.pricingRates))
            .putBoolean(Keys.BUDGET_ENABLED.name, settings.budgetConfig.enabled)
            .putBoolean(Keys.BUDGET_PRERUN_CONFIRM.name, settings.budgetConfig.preRunConfirmEnabled)
            .putBoolean(Keys.BUDGET_SYSTEM_NOTIF.name, settings.budgetConfig.systemNotificationsEnabled)
            .putFloat(Keys.BUDGET_TASK_WARN_USD.name, settings.budgetConfig.taskWarnCostUsd.toFloat())
            .putFloat(Keys.BUDGET_MONTHLY_WARN_USD.name, settings.budgetConfig.monthlySpendWarnUsd.toFloat())
            .putInt(Keys.BUDGET_WARN_TOKEN_PCT.name, settings.budgetConfig.warnTokenPercent)
            .putInt(Keys.BUDGET_PRERUN_TOKENS_WARN.name, settings.budgetConfig.preRunProjectedTokensWarn)
            .putBoolean(Keys.AUTO_TEST_ON_FILE_CHANGE.name, settings.autoTestOnFileChange)
            .putBoolean(Keys.AUTO_REPAIR_FAILING_TESTS.name, settings.autoRepairFailingTests)
            .putInt(Keys.MAX_AUTO_REPAIR_ATTEMPTS.name, settings.maxAutoRepairAttempts)
            .putBoolean(Keys.HAPTIC_FEEDBACK_ENABLED.name, settings.hapticFeedbackEnabled)

        if (glass.hairlineAccentHex != null) {
            editor.putString(Keys.HAIRLINE_ACCENT_HEX.name, glass.hairlineAccentHex)
        } else {
            editor.remove(Keys.HAIRLINE_ACCENT_HEX.name)
        }
        if (glass.ambientGlowHex != null) {
            editor.putString(Keys.AMBIENT_GLOW_HEX.name, glass.ambientGlowHex)
        } else {
            editor.remove(Keys.AMBIENT_GLOW_HEX.name)
        }
        if (settings.defaultProviderId != null) {
            editor.putString(Keys.DEFAULT_PROVIDER_ID.name, settings.defaultProviderId)
        } else {
            editor.remove(Keys.DEFAULT_PROVIDER_ID.name)
        }
        if (commit) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    private fun decodePreferences(p: Preferences): AppSettings {
        val protectedRaw = p[Keys.PROTECTED_PATHS]
        val ignoreRaw = p[Keys.IGNORE_PATTERNS]
        return sanitizeSettings(
            AppSettings(
                themeMode = p[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
                themeAccent = p[Keys.THEME_ACCENT]?.let { runCatching { ThemeAccent.valueOf(it) }.getOrNull() } ?: ThemeAccent.CYAN,
                stylePreset = p[Keys.STYLE_PRESET]?.let { runCatching { UiStylePreset.valueOf(it) }.getOrNull() } ?: UiStylePreset.OBSIDIAN_GLASS,
                glassTheme = GlassThemeConfig(
                    blurIntensityDp = p[Keys.GLASS_BLUR_DP] ?: GlassThemeConfig.Default.blurIntensityDp,
                    obsidianTintHex = p[Keys.OBSIDIAN_TINT_HEX] ?: GlassThemeConfig.Default.obsidianTintHex,
                    obsidianTintOpacity = p[Keys.OBSIDIAN_TINT_OPACITY] ?: GlassThemeConfig.Default.obsidianTintOpacity,
                    hairlineAccentHex = p[Keys.HAIRLINE_ACCENT_HEX],
                    hairlineOpacity = p[Keys.HAIRLINE_OPACITY] ?: GlassThemeConfig.Default.hairlineOpacity,
                    hairlineWidthDp = p[Keys.HAIRLINE_WIDTH_DP] ?: GlassThemeConfig.Default.hairlineWidthDp,
                    ambientGlowIntensity = p[Keys.AMBIENT_GLOW_INTENSITY] ?: GlassThemeConfig.Default.ambientGlowIntensity,
                    ambientGlowHex = p[Keys.AMBIENT_GLOW_HEX]
                ).normalized(),
                dynamicColor = p[Keys.DYNAMIC_COLOR] ?: false,
                highContrast = p[Keys.HIGH_CONTRAST] ?: false,
                editorFontSizeSp = p[Keys.EDITOR_FONT_SIZE] ?: 13,
                editorSoftWrap = p[Keys.EDITOR_SOFT_WRAP] ?: false,
                showMinimap = p[Keys.SHOW_MINIMAP] ?: false,
                zenMode = p[Keys.ZEN_MODE] ?: false,
                ephemeralMode = p[Keys.EPHEMERAL_MODE] ?: false,
                fontScalePercent = p[Keys.FONT_SCALE_PERCENT] ?: 100,
                activePersonaId = p[Keys.ACTIVE_PERSONA_ID] ?: "generalist",
                rbacRole = p[Keys.RBAC_ROLE] ?: "DEVELOPER",
                defaultApprovalMode = p[Keys.APPROVAL_MODE]?.let { runCatching { ApprovalMode.valueOf(it) }.getOrNull() } ?: ApprovalMode.ASK_EVERY_TIME,
                defaultLimits = TaskLimits(
                    maxSteps = p[Keys.MAX_STEPS] ?: 60,
                    maxTokens = p[Keys.MAX_TOKENS] ?: 200_000,
                    maxWallClockMinutes = p[Keys.MAX_WALL_CLOCK] ?: 20,
                    maxConsecutiveErrors = p[Keys.MAX_CONSEC_ERRORS] ?: 5
                ),
                allowedCommands = p[Keys.ALLOWED_COMMANDS] ?: emptySet(),
                approvedCommandSignatures = p[Keys.APPROVED_CMD_SIGS] ?: emptySet(),
                webToolsEnabled = p[Keys.WEB_TOOLS_ENABLED] ?: false,
                webDomainAllowlist = p[Keys.WEB_DOMAINS] ?: emptySet(),
                protectedPaths = protectedRaw?.split("\n")?.map { it.trim() }?.filter { it.isNotEmpty() }
                    ?: AppSettings.defaultProtectedPaths,
                ignorePatterns = ignoreRaw?.split("\n")?.map { it.trim() }?.filter { it.isNotEmpty() }
                    ?: AppSettings.defaultIgnorePatterns,
                allowCleartextLocalHosts = p[Keys.ALLOW_CLEARTEXT_LOCAL] ?: true,
                defaultProviderId = p[Keys.DEFAULT_PROVIDER_ID],
                maxExportFileBytes = p[Keys.MAX_EXPORT_BYTES] ?: 32_768,
                includeLargeFilesInExport = p[Keys.INCLUDE_LARGE_EXPORT] ?: false,
                pricingRates = decodePricingRates(p[Keys.PRICING_RATES]),
                budgetConfig = BudgetAlertConfig(
                    enabled = p[Keys.BUDGET_ENABLED] ?: true,
                    preRunConfirmEnabled = p[Keys.BUDGET_PRERUN_CONFIRM] ?: true,
                    systemNotificationsEnabled = p[Keys.BUDGET_SYSTEM_NOTIF] ?: true,
                    taskWarnCostUsd = p[Keys.BUDGET_TASK_WARN_USD] ?: 0.25,
                    monthlySpendWarnUsd = p[Keys.BUDGET_MONTHLY_WARN_USD] ?: 10.0,
                    warnTokenPercent = p[Keys.BUDGET_WARN_TOKEN_PCT] ?: 80,
                    preRunProjectedTokensWarn = p[Keys.BUDGET_PRERUN_TOKENS_WARN] ?: 80_000
                ),
                autoTestOnFileChange = p[Keys.AUTO_TEST_ON_FILE_CHANGE] ?: true,
                autoRepairFailingTests = p[Keys.AUTO_REPAIR_FAILING_TESTS] ?: true,
                maxAutoRepairAttempts = p[Keys.MAX_AUTO_REPAIR_ATTEMPTS] ?: 2,
                hapticFeedbackEnabled = p[Keys.HAPTIC_FEEDBACK_ENABLED] ?: true
            )
        )
    }

    private fun sanitizeSettings(s: AppSettings): AppSettings = s.copy(
        glassTheme = s.glassTheme.normalized(),
        editorFontSizeSp = s.editorFontSizeSp.coerceIn(10, 24),
        fontScalePercent = s.fontScalePercent.coerceIn(85, 130),
        defaultLimits = TaskLimits(
            maxSteps = s.defaultLimits.maxSteps.coerceIn(5, 300),
            maxTokens = s.defaultLimits.maxTokens.coerceIn(5_000, 2_000_000),
            maxWallClockMinutes = s.defaultLimits.maxWallClockMinutes.coerceIn(1, 120),
            maxConsecutiveErrors = s.defaultLimits.maxConsecutiveErrors.coerceIn(1, 20)
        ),
        budgetConfig = BudgetAlertConfig(
            enabled = s.budgetConfig.enabled,
            preRunConfirmEnabled = s.budgetConfig.preRunConfirmEnabled,
            systemNotificationsEnabled = s.budgetConfig.systemNotificationsEnabled,
            taskWarnCostUsd = s.budgetConfig.taskWarnCostUsd.coerceIn(0.01, 500.0),
            monthlySpendWarnUsd = s.budgetConfig.monthlySpendWarnUsd.coerceIn(0.25, 10_000.0),
            warnTokenPercent = s.budgetConfig.warnTokenPercent.coerceIn(40, 99),
            preRunProjectedTokensWarn = s.budgetConfig.preRunProjectedTokensWarn.coerceIn(5_000, 1_500_000)
        ),
        maxAutoRepairAttempts = s.maxAutoRepairAttempts.coerceIn(1, 5)
    )

    private fun encodePricingRates(map: Map<String, ProviderPricingRate>): String =
        map.entries.joinToString("\n") { (id, r) -> "$id|${r.inputPerMillionUsd}|${r.outputPerMillionUsd}" }

    private fun decodePricingRates(raw: String?): Map<String, ProviderPricingRate> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.lines().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size != 3) return@mapNotNull null
            val inp = parts[1].toDoubleOrNull() ?: return@mapNotNull null
            val out = parts[2].toDoubleOrNull() ?: return@mapNotNull null
            parts[0] to ProviderPricingRate(inp.coerceAtLeast(0.0), out.coerceAtLeast(0.0))
        }.toMap()
    }
}
