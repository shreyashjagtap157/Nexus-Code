package com.example.core.storage

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.AppSettings
import com.example.core.model.ApprovalMode
import com.example.core.model.TaskLimits
import com.example.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.anvilDataStore by preferencesDataStore(name = "anvil_settings")

class AppPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val EDITOR_FONT_SIZE = intPreferencesKey("editor_font_size")
        val EDITOR_SOFT_WRAP = booleanPreferencesKey("editor_soft_wrap")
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
    }

    val settingsFlow: Flow<AppSettings> = context.anvilDataStore.data.map { p ->
        val protectedRaw = p[Keys.PROTECTED_PATHS]
        val ignoreRaw = p[Keys.IGNORE_PATTERNS]
        AppSettings(
            themeMode = p[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: false,
            highContrast = p[Keys.HIGH_CONTRAST] ?: false,
            editorFontSizeSp = p[Keys.EDITOR_FONT_SIZE] ?: 13,
            editorSoftWrap = p[Keys.EDITOR_SOFT_WRAP] ?: false,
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
            includeLargeFilesInExport = p[Keys.INCLUDE_LARGE_EXPORT] ?: false
        )
    }

    suspend fun current(): AppSettings = settingsFlow.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(current())
        context.anvilDataStore.edit { p ->
            p[Keys.THEME_MODE] = next.themeMode.name
            p[Keys.DYNAMIC_COLOR] = next.dynamicColor
            p[Keys.HIGH_CONTRAST] = next.highContrast
            p[Keys.EDITOR_FONT_SIZE] = next.editorFontSizeSp.coerceIn(10, 24)
            p[Keys.EDITOR_SOFT_WRAP] = next.editorSoftWrap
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
        }
    }
}
