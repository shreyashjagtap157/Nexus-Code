package com.example.core.storage

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.AppSettings
import com.example.core.model.ApprovalMode
import com.example.core.model.GlassThemeConfig
import com.example.core.model.ProviderPricingRate
import com.example.core.model.TaskLimits
import com.example.core.model.ThemeAccent
import com.example.core.model.ThemeMode
import com.example.core.model.UiStylePreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.anvilDataStore by preferencesDataStore(name = "anvil_settings")

class AppPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_ACCENT = stringPreferencesKey("theme_accent")
        val STYLE_PRESET = stringPreferencesKey("style_preset")
        val GLASS_BLUR_DP = intPreferencesKey("glass_blur_dp")
        val OBSIDIAN_TINT_HEX = stringPreferencesKey("obsidian_tint_hex")
        val OBSIDIAN_TINT_OPACITY = intPreferencesKey("obsidian_tint_opacity")
        val HAIRLINE_ACCENT_HEX = stringPreferencesKey("hairline_accent_hex")
        val HAIRLINE_OPACITY = intPreferencesKey("hairline_opacity")
        val HAIRLINE_WIDTH_DP = floatPreferencesKey("hairline_width_dp")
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
    }

    val settingsFlow: Flow<AppSettings> = context.anvilDataStore.data.map { p ->
        val protectedRaw = p[Keys.PROTECTED_PATHS]
        val ignoreRaw = p[Keys.IGNORE_PATTERNS]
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
                hairlineWidthDp = p[Keys.HAIRLINE_WIDTH_DP] ?: GlassThemeConfig.Default.hairlineWidthDp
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
            pricingRates = decodePricingRates(p[Keys.PRICING_RATES])
        )
    }

    suspend fun current(): AppSettings = settingsFlow.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(current())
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
            p[Keys.DYNAMIC_COLOR] = next.dynamicColor
            p[Keys.HIGH_CONTRAST] = next.highContrast
            p[Keys.EDITOR_FONT_SIZE] = next.editorFontSizeSp.coerceIn(10, 24)
            p[Keys.EDITOR_SOFT_WRAP] = next.editorSoftWrap
            p[Keys.SHOW_MINIMAP] = next.showMinimap
            p[Keys.ZEN_MODE] = next.zenMode
            p[Keys.EPHEMERAL_MODE] = next.ephemeralMode
            p[Keys.FONT_SCALE_PERCENT] = next.fontScalePercent.coerceIn(85, 130)
            p[Keys.ACTIVE_PERSONA_ID] = next.activePersonaId
            p[Keys.RBAC_ROLE] = next.rbacRole
            p[Keys.APPROVAL_MODE] = next.defaultApprovalMode.name
            p[Keys.MAX_STEPS] = next.defaultLimits.maxSteps.coerceIn(5, 300)
            p[Keys.MAX_TOKENS] = next.defaultLimits.maxTokens.coerceIn(5_000, 2_000_000)
            p[Keys.MAX_WALL_CLOCK] = next.defaultLimits.maxWallClockMinutes.coerceIn(1, 120)
            p[Keys.MAX_CONSEC_ERRORS] = next.defaultLimits.maxConsecutiveErrors.coerceIn(1, 20)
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
        }
    }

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
