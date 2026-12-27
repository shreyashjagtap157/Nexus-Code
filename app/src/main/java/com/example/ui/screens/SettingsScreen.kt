package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.AppSettings
import com.example.core.model.ApprovalMode
import com.example.core.model.ThemeMode
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    deviceBinaries: Map<String, String?>,
    exportedPreview: Pair<String, String>?,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onClearCache: () -> Unit,
    onExportMarkdown: () -> Unit,
    onExportJson: () -> Unit,
    onDismissExport: () -> Unit,
    onOpenShortcuts: () -> Unit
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
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineSmall)
        }

        // Appearance
        item {
            SettingsCard("Appearance") {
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
                SettingsToggle("Dynamic color (Android 12+)", settings.dynamicColor) { v ->
                    onUpdateSettings { it.copy(dynamicColor = v) }
                }
                SettingsToggle("High contrast mode", settings.highContrast) { v ->
                    onUpdateSettings { it.copy(highContrast = v) }
                }
                Text("Editor font size: ${settings.editorFontSizeSp} sp", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = settings.editorFontSizeSp.toFloat(),
                    onValueChange = { sz -> onUpdateSettings { it.copy(editorFontSizeSp = sz.toInt()) } },
                    valueRange = 10f..22f,
                    steps = 11
                )
                OutlinedButton(onClick = onOpenShortcuts) {
                    Icon(Icons.Outlined.Keyboard, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Keyboard Shortcuts Help")
                }
            }
        }

        // Approval & Safety
        item {
            SettingsCard("Approval & Safety") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ApprovalMode.entries.forEach { m ->
                        FilterChip(
                            selected = settings.defaultApprovalMode == m,
                            onClick = { onUpdateSettings { it.copy(defaultApprovalMode = m) } },
                            label = { Text(m.displayName) }
                        )
                    }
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

        // Ignore rules
        item {
            SettingsCard("Ignore Rules (.gitignore + custom)") {
                OutlinedTextField(
                    value = ignoreDraft,
                    onValueChange = { ignoreDraft = it },
                    label = { Text("Custom ignore patterns") },
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = {
                    val list = ignoreDraft.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    onUpdateSettings { it.copy(ignorePatterns = list) }
                }) { Text("Save Ignore Rules") }
            }
        }

        // Allowed Commands + Sandbox Notice
        item {
            SettingsCard("Sandboxed Commands") {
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
            }
        }

        // Web tools
        item {
            SettingsCard("Web Tools (off by default)") {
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

        // Export & Cache
        item {
            SettingsCard("Session Export & Storage") {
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
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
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
