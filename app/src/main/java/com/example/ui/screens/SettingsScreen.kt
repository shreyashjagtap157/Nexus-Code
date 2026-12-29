package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.AppSettings
import com.example.core.model.ApprovalMode
import com.example.core.model.ProviderPricingRate
import com.example.core.model.ProviderProfile
import com.example.core.model.ThemeAccent
import com.example.core.model.ThemeMode
import com.example.core.model.UiStylePreset
import com.example.core.tools.SessionAnalyticsCalculator
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    providers: List<ProviderProfile>,
    deviceBinaries: Map<String, String?>,
    exportedPreview: Pair<String, String>?,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onClearCache: () -> Unit,
    onExportMarkdown: () -> Unit,
    onExportJson: () -> Unit,
    onDismissExport: () -> Unit,
    onOpenShortcuts: () -> Unit,
    onOpenGlassThemeDialog: () -> Unit,
    monthToDateSpendUsd: Double = 0.0,
    onTestBudgetNotification: () -> Unit = {}
) {
    val ext = LocalAnvilColors.current
    var protectedDraft by remember(settings.protectedPaths) { mutableStateOf(settings.protectedPaths.joinToString("\n")) }
    var ignoreDraft by remember(settings.ignorePatterns) { mutableStateOf(settings.ignorePatterns.joinToString("\n")) }
    var webDomainInput by remember { mutableStateOf("") }

    if (exportedPreview != null) {
        AlertDialog(
            onDismissRequest = onDismissExport,
            title = { Text("Exported: ${exportedPreview.first}") },
            text = {
                OutlinedTextField(
                    value = exportedPreview.second.take(6000),
                    onValueChange = {},
                    readOnly = true,
                    maxLines = 14,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = { TextButton(onClick = onDismissExport) { Text("Done") } }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineSmall)
        }

        item {
            CollapsibleSettingsSection("Appearance", Icons.Outlined.Palette, initiallyExpanded = true) {
                Text("Theme", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                            label = { Text(mode.displayName) }
                        )
                    }
                }
                Text("Visual Style Philosophy", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    UiStylePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = settings.stylePreset == preset,
                            onClick = { onUpdateSettings { it.copy(stylePreset = preset) } },
                            label = { Text(preset.displayName) },
                            modifier = Modifier.testTag("style_preset_${preset.name.lowercase()}")
                        )
                    }
                }
                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "${settings.stylePreset.displayName} Preview",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        settings.stylePreset.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "fun nexus() = \"${settings.themeAccent.displayName}\"",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Blur ${settings.glassTheme.blurIntensityDp}dp • Glow ${settings.glassTheme.ambientGlowIntensity}% • Editor ${settings.editorFontSizeSp}sp • UI ${settings.fontScalePercent}%",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onOpenGlassThemeDialog,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_glass_theme_dialog")
                ) {
                    Icon(Icons.Outlined.Palette, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Customize Theme, Glow & Editor Scale…")
                }
                Text("Accent Color", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ThemeAccent.entries.forEach { accent ->
                        FilterChip(
                            selected = settings.themeAccent == accent,
                            onClick = { onUpdateSettings { it.copy(themeAccent = accent) } },
                            label = { Text(accent.displayName) }
                        )
                    }
                }
                SettingsToggle("Dynamic color (Android 12+)", settings.dynamicColor) { v ->
                    onUpdateSettings { it.copy(dynamicColor = v) }
                }
                SettingsToggle("High contrast mode", settings.highContrast) { v ->
                    onUpdateSettings { it.copy(highContrast = v) }
                }
                SettingsToggle("Show code minimap in editor", settings.showMinimap) { v ->
                    onUpdateSettings { it.copy(showMinimap = v) }
                }
                SettingsToggle("Zen Mode (hide top/bottom chrome)", settings.zenMode) { v ->
                    onUpdateSettings { it.copy(zenMode = v) }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().testTag("settings_haptic_toggle")
                ) {
                    Text(
                        "Subtle haptic feedback (completions, commits, terminal)",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = settings.hapticFeedbackEnabled,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(hapticFeedbackEnabled = v) } }
                    )
                }
                Text("Editor font size: ${settings.editorFontSizeSp} sp", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = settings.editorFontSizeSp.toFloat(),
                    onValueChange = { sz -> onUpdateSettings { it.copy(editorFontSizeSp = sz.toInt()) } },
                    valueRange = 10f..22f,
                    steps = 11
                )
                Text("UI Font Scale hint: ${settings.fontScalePercent}%", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = settings.fontScalePercent.toFloat(),
                    onValueChange = { pct -> onUpdateSettings { it.copy(fontScalePercent = pct.toInt()) } },
                    valueRange = 85f..130f,
                    steps = 8
                )
                OutlinedButton(onClick = onOpenShortcuts) {
                    Icon(Icons.Outlined.Keyboard, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Keyboard Shortcuts Help")
                }
            }
        }

        item {
            CollapsibleSettingsSection("Approval & Safety", Icons.Outlined.Security, initiallyExpanded = true) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ApprovalMode.entries.forEach { m ->
                        FilterChip(
                            selected = settings.defaultApprovalMode == m,
                            onClick = { onUpdateSettings { it.copy(defaultApprovalMode = m) } },
                            label = { Text(m.displayName) }
                        )
                    }
                }
                Text("RBAC Security Role", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.example.enterprise.RbacRole.entries.forEach { role ->
                        FilterChip(
                            selected = settings.rbacRole == role.name,
                            onClick = { onUpdateSettings { it.copy(rbacRole = role.name) } },
                            label = { Text(role.displayName) }
                        )
                    }
                }
                SettingsToggle("Ephemeral session mode (in-memory wipeable buffer)", settings.ephemeralMode) { v ->
                    onUpdateSettings { it.copy(ephemeralMode = v) }
                }
                SettingsToggle("Allow HTTP for local hosts (Ollama, LM Studio)", settings.allowCleartextLocalHosts) { v ->
                    onUpdateSettings { it.copy(allowCleartextLocalHosts = v) }
                }
                OutlinedTextField(
                    value = protectedDraft,
                    onValueChange = { protectedDraft = it },
                    label = { Text("Protected paths (one glob per line)") },
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = {
                    val list = protectedDraft.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    onUpdateSettings { it.copy(protectedPaths = list) }
                }) { Text("Save Protected Paths") }
            }
        }

        item {
            val cfg = settings.budgetConfig
            var taskWarnDraft by remember(cfg.taskWarnCostUsd) { mutableStateOf(cfg.taskWarnCostUsd.toString()) }
            var monthlyCapDraft by remember(cfg.monthlySpendWarnUsd) { mutableStateOf(cfg.monthlySpendWarnUsd.toString()) }
            CollapsibleSettingsSection("Budget Threshold Alerts", Icons.Outlined.NotificationsActive, initiallyExpanded = true) {
                Text(
                    "Warns before expensive agent runs and fires system notifications when live token or spend limits cross configured thresholds.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SettingsToggle("Enable budget threshold alerts", cfg.enabled) { v ->
                    onUpdateSettings { it.copy(budgetConfig = it.budgetConfig.copy(enabled = v)) }
                }
                SettingsToggle("Warn before expensive task runs", cfg.preRunConfirmEnabled) { v ->
                    onUpdateSettings { it.copy(budgetConfig = it.budgetConfig.copy(preRunConfirmEnabled = v)) }
                }
                SettingsToggle("Post Android system notifications", cfg.systemNotificationsEnabled) { v ->
                    onUpdateSettings { it.copy(budgetConfig = it.budgetConfig.copy(systemNotificationsEnabled = v)) }
                }
                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Month-to-Date Est. Spend", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "${SessionAnalyticsCalculator.formatUsd(monthToDateSpendUsd)} / ${SessionAnalyticsCalculator.formatUsd(cfg.monthlySpendWarnUsd)}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                color = if (monthToDateSpendUsd >= cfg.monthlySpendWarnUsd) ext.danger else MaterialTheme.colorScheme.primary
                            )
                        }
                        OutlinedButton(
                            onClick = onTestBudgetNotification,
                            modifier = Modifier.testTag("budget_test_notification_button")
                        ) { Text("Test Alert") }
                    }
                }
                Text("Per-Task Warning Threshold (USD)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.10, 0.25, 0.50, 1.00, 2.50).forEach { amt ->
                        FilterChip(
                            selected = kotlin.math.abs(cfg.taskWarnCostUsd - amt) < 0.005,
                            onClick = { onUpdateSettings { it.copy(budgetConfig = it.budgetConfig.copy(taskWarnCostUsd = amt)) } },
                            label = { Text(SessionAnalyticsCalculator.formatUsd(amt), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = taskWarnDraft,
                        onValueChange = { taskWarnDraft = it },
                        label = { Text("Task Warn USD") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("budget_task_warn_input")
                    )
                    Button(onClick = {
                        val parsed = taskWarnDraft.toDoubleOrNull()?.coerceIn(0.01, 500.0) ?: cfg.taskWarnCostUsd
                        onUpdateSettings { it.copy(budgetConfig = it.budgetConfig.copy(taskWarnCostUsd = parsed)) }
                    }) { Text("Save") }
                }
                Text("Monthly Spend Alert Limit (USD)", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = monthlyCapDraft,
                        onValueChange = { monthlyCapDraft = it },
                        label = { Text("Monthly Cap USD") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("budget_monthly_cap_input")
                    )
                    Button(onClick = {
                        val parsed = monthlyCapDraft.toDoubleOrNull()?.coerceIn(0.25, 10_000.0) ?: cfg.monthlySpendWarnUsd
                        onUpdateSettings { it.copy(budgetConfig = it.budgetConfig.copy(monthlySpendWarnUsd = parsed)) }
                    }) { Text("Save") }
                }
                Text("Mid-run token alert: ${cfg.warnTokenPercent}% of task budget", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = cfg.warnTokenPercent.toFloat(),
                    onValueChange = { pct -> onUpdateSettings { it.copy(budgetConfig = it.budgetConfig.copy(warnTokenPercent = pct.toInt())) } },
                    valueRange = 50f..95f,
                    steps = 8
                )
                Text("Pre-run projected token threshold", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(40_000, 80_000, 150_000, 300_000).forEach { tok ->
                        FilterChip(
                            selected = cfg.preRunProjectedTokensWarn == tok,
                            onClick = { onUpdateSettings { it.copy(budgetConfig = it.budgetConfig.copy(preRunProjectedTokensWarn = tok)) } },
                            label = { Text(SessionAnalyticsCalculator.formatCompactTokens(tok), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        item {
            CollapsibleSettingsSection("Ignore & Filter Rules", Icons.Outlined.FilterAlt, initiallyExpanded = false) {
                OutlinedTextField(
                    value = ignoreDraft,
                    onValueChange = { ignoreDraft = it },
                    label = { Text("Custom ignore patterns (.gitignore + custom)") },
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = {
                    val list = ignoreDraft.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    onUpdateSettings { it.copy(ignorePatterns = list) }
                }) { Text("Save Ignore Rules") }
            }
        }

        item {
            CollapsibleSettingsSection("Autonomous Test Runner", Icons.Outlined.Science, initiallyExpanded = false) {
                SettingsToggle(
                    label = "Auto-run tests when files change",
                    checked = settings.autoTestOnFileChange
                ) { enabled ->
                    onUpdateSettings { it.copy(autoTestOnFileChange = enabled) }
                }
                SettingsToggle(
                    label = "Auto-repair failing tests with Agent",
                    checked = settings.autoRepairFailingTests
                ) { enabled ->
                    onUpdateSettings { it.copy(autoRepairFailingTests = enabled) }
                }
                Text(
                    "Max auto-repair attempts per failure cycle: ${settings.maxAutoRepairAttempts}",
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3, 5).forEach { count ->
                        FilterChip(
                            selected = settings.maxAutoRepairAttempts == count,
                            onClick = { onUpdateSettings { it.copy(maxAutoRepairAttempts = count) } },
                            label = { Text("$count×", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("auto_repair_attempts_$count")
                        )
                    }
                }
                Text(
                    "Respects your Approval Mode: edits auto-apply and re-verify when auto-approve is active, or stage to Review when Ask Every Time is active.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            CollapsibleSettingsSection("Sandbox & Web Tools", Icons.Outlined.Terminal, initiallyExpanded = false) {
                Text(
                    "Commands run inside the Android app sandbox and cannot access other apps' data or root binaries. Only binaries present on this device can be enabled.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.warning
                )
                deviceBinaries.forEach { (cmd, path) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(
                            checked = cmd in settings.allowedCommands,
                            enabled = path != null,
                            onCheckedChange = { checked ->
                                onUpdateSettings { s ->
                                    val next = if (checked) s.allowedCommands + cmd else s.allowedCommands - cmd
                                    s.copy(allowedCommands = next)
                                }
                            }
                        )
                        Column {
                            Text(cmd, style = MaterialTheme.typography.titleSmall)
                            Text(
                                path ?: "Not installed on this device",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider()
                SettingsToggle("Enable fetch_url (HTTPS GET only)", settings.webToolsEnabled) { v ->
                    onUpdateSettings { it.copy(webToolsEnabled = v) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = webDomainInput,
                        onValueChange = { webDomainInput = it },
                        label = { Text("Allow domain (e.g. docs.kotlinlang.org)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = {
                        val d = webDomainInput.trim().lowercase()
                        if (d.isNotEmpty()) {
                            onUpdateSettings { it.copy(webDomainAllowlist = it.webDomainAllowlist + d) }
                            webDomainInput = ""
                        }
                    }) { Text("Add") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    settings.webDomainAllowlist.forEach { domain ->
                        FilterChip(
                            selected = true,
                            onClick = { onUpdateSettings { it.copy(webDomainAllowlist = it.webDomainAllowlist - domain) } },
                            label = { Text("$domain ×", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        item {
            CollapsibleSettingsSection("Local Token Pricing Rates", Icons.Outlined.AttachMoney, initiallyExpanded = false) {
                Text(
                    "Editable USD per 1M tokens used solely by Analytics for offline cost estimates. Local servers default to $0.00.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (providers.isEmpty()) {
                    Text("No providers configured yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                providers.forEach { p ->
                    val rate = settings.pricingRates[p.id] ?: SessionAnalyticsCalculator.defaultRateFor(p)
                    var inDraft by remember(p.id, rate.inputPerMillionUsd) { mutableStateOf(rate.inputPerMillionUsd.toString()) }
                    var outDraft by remember(p.id, rate.outputPerMillionUsd) { mutableStateOf(rate.outputPerMillionUsd.toString()) }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${p.displayName} (${p.modelName})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = inDraft,
                                onValueChange = { inDraft = it },
                                label = { Text("In $/1M") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = outDraft,
                                onValueChange = { outDraft = it },
                                label = { Text("Out $/1M") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = {
                                val next = ProviderPricingRate(
                                    inputPerMillionUsd = inDraft.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                                    outputPerMillionUsd = outDraft.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                                )
                                onUpdateSettings { s -> s.copy(pricingRates = s.pricingRates + (p.id to next)) }
                            }) { Text("Save") }
                        }
                    }
                }
            }
        }

        item {
            CollapsibleSettingsSection("Session Export & Storage", Icons.Outlined.Save, initiallyExpanded = false) {
                SettingsToggle("Include large file bodies in export", settings.includeLargeFilesInExport) { v ->
                    onUpdateSettings { it.copy(includeLargeFilesInExport = v) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onExportMarkdown, modifier = Modifier.testTag("export_markdown_button")) { Text("Export MD") }
                    OutlinedButton(onClick = onExportJson, modifier = Modifier.testTag("export_json_button")) { Text("Export JSON") }
                    TextButton(onClick = onClearCache) { Text("Clear Cache") }
                }
                Text(
                    "Privacy: Zero analytics, zero crash reporting off-device. Network calls go only to providers you configure (and allowlisted web domains when enabled).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CollapsibleSettingsSection(
    title: String,
    icon: ImageVector,
    initiallyExpanded: Boolean,
    content: @Composable () -> Unit
) {
    val ext = LocalAnvilColors.current
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = ext.borderSubtle)
                    content()
                }
            }
        }
    }
}

@Composable
private fun SettingsToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
