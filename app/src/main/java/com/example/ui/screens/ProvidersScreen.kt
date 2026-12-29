package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.ApiStyle
import com.example.core.model.AuthScheme
import com.example.core.model.ConnectionTestResult
import com.example.core.model.ProviderPresets
import com.example.core.model.ProviderProfile
import com.example.core.model.ReasoningEffort
import com.example.core.storage.KeyRotationPolicy
import com.example.core.storage.VaultAuditEntry
import com.example.core.storage.VaultCredentialMeta
import com.example.core.storage.VaultEndpointValidationResult
import com.example.core.tools.MultiProviderTelemetryState
import com.example.core.tools.SessionAnalyticsCalculator
import com.example.enterprise.ReliabilityTelemetrySuite
import com.example.ui.components.ApiKeyVaultPanel
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.MaskedCredentialField
import com.example.ui.components.StudioEmptyState
import com.example.ui.components.insertClipboardIntoField
import com.example.ui.components.pasteKeyHandler
import com.example.ui.components.readClipboardTextCompat
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProvidersScreen(
    providers: List<ProviderProfile>,
    testResult: Pair<String, ConnectionTestResult>?,
    fetchedModels: Pair<String, List<String>>?,
    onSaveProvider: (ProviderProfile, String?, String?) -> Unit,
    onSetDefault: (String) -> Unit,
    onDelete: (String) -> Unit,
    onTestConnection: (ProviderProfile, String?) -> Unit,
    onFetchModels: (ProviderProfile, String?) -> Unit,
    onRunLiveDiagnostics: (ProviderProfile, String?) -> Unit,
    onRunOfflineSelfTest: () -> Unit,
    vaultCredentials: List<VaultCredentialMeta> = emptyList(),
    vaultPolicies: Map<String, KeyRotationPolicy> = emptyMap(),
    vaultAuditLog: List<VaultAuditEntry> = emptyList(),
    isPingingAllVault: Boolean = false,
    keystoreVerified: Boolean = true,
    keystoreStatus: String = "AndroidKeyStore AES-256-GCM",
    endpointValidations: Map<String, VaultEndpointValidationResult> = emptyMap(),
    validatingKeyIds: Set<String> = emptySet(),
    draftValidation: VaultEndpointValidationResult? = null,
    isValidatingDraft: Boolean = false,
    initialTab: Int = 0,
    onRefreshVault: () -> Unit = {},
    onAddVaultKey: (String, String, String, Long, Boolean) -> Unit = { _, _, _, _, _ -> },
    onRotateVaultKey: (String, String, String, Boolean) -> Unit = { _, _, _, _ -> },
    onPromoteVaultKey: (String, String) -> Unit = { _, _ -> },
    onRevokeVaultKey: (String, String) -> Unit = { _, _ -> },
    onUpdateVaultPolicy: (String, KeyRotationPolicy) -> Unit = { _, _ -> },
    onUpdateVaultQuota: (String, Long) -> Unit = { _, _ -> },
    onPingVaultKey: (ProviderProfile, String) -> Unit = { _, _ -> },
    onPingAllVault: () -> Unit = {},
    onValidateVaultDraft: (ProviderProfile, String) -> Unit = { _, _ -> },
    onClearVaultDraftValidation: () -> Unit = {},
    onValidateVaultSlot: (ProviderProfile, String) -> Unit = { _, _ -> },
    onValidateAllVaultEndpoints: () -> Unit = {},
    onUpdateVaultSlotSecret: (String, String, String) -> Unit = { _, _, _ -> },
    telemetryState: MultiProviderTelemetryState = MultiProviderTelemetryState()
) {
    val ext = LocalAnvilColors.current
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var editing by remember { mutableStateOf<ProviderProfile?>(null) }
    val benchmarkResults = remember { mutableStateMapOf<String, ConnectionTestResult>() }

    LaunchedEffect(Unit) { onRefreshVault() }
    LaunchedEffect(testResult) {
        testResult?.let { (id, res) -> benchmarkResults[id] = res }
    }

    editing?.let { currentEdit ->
        ProviderEditorDialog(
            initial = currentEdit,
            fetchedModels = if (fetchedModels?.first == currentEdit.id) fetchedModels.second else emptyList(),
            testResult = if (testResult?.first == currentEdit.id) testResult.second else null,
            onDismiss = { editing = null },
            onSave = { prof, key, ca ->
                onSaveProvider(prof, key, ca)
                editing = null
            },
            onTest = onTestConnection,
            onFetchModels = onFetchModels,
            onRunDiagnostics = onRunLiveDiagnostics
        )
    }

    val breakerState = remember(testResult) { ReliabilityTelemetrySuite.providerBreaker.currentState() }

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Providers (${providers.size})") },
                modifier = Modifier.testTag("providers_tab_profiles")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = {
                    selectedTab = 1
                    onRefreshVault()
                },
                text = {
                    val activeKeyCount = vaultCredentials.count { it.status != com.example.core.storage.KeySlotStatus.REVOKED }
                    Text("Key Vault ($activeKeyCount)")
                },
                modifier = Modifier.testTag("providers_tab_vault")
            )
        }
        if (selectedTab == 1) {
            ApiKeyVaultPanel(
                providers = providers,
                credentials = vaultCredentials,
                policies = vaultPolicies,
                auditLog = vaultAuditLog,
                isPingingAll = isPingingAllVault,
                keystoreVerified = keystoreVerified,
                keystoreStatus = keystoreStatus,
                endpointValidations = endpointValidations,
                validatingKeyIds = validatingKeyIds,
                draftValidation = draftValidation,
                isValidatingDraft = isValidatingDraft,
                onAddKey = onAddVaultKey,
                onRotateKey = onRotateVaultKey,
                onPromoteKey = onPromoteVaultKey,
                onRevokeKey = onRevokeVaultKey,
                onUpdatePolicy = onUpdateVaultPolicy,
                onUpdateQuota = onUpdateVaultQuota,
                onPingKey = onPingVaultKey,
                onPingAll = onPingAllVault,
                onValidateDraft = onValidateVaultDraft,
                onClearDraftValidation = onClearVaultDraftValidation,
                onValidateSlot = onValidateVaultSlot,
                onValidateAllEndpoints = onValidateAllVaultEndpoints,
                onUpdateSlotSecret = onUpdateVaultSlotSecret,
                modifier = Modifier.weight(1f)
            )
        } else {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("LLM Providers", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "19 presets across OpenAI Chat, OpenAI Responses, Anthropic Messages, Google Gemini, gateways, and local servers. Keys stay encrypted in Android Keystore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("DIAGNOSTICS • BREAKER: ${breakerState.name}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text("Offline 4-Adapter Loopback Self-Test", style = MaterialTheme.typography.bodySmall)
                            }
                            FilledTonalButton(
                                onClick = onRunOfflineSelfTest,
                                modifier = Modifier.testTag("providers_offline_selftest_button")
                            ) {
                                Icon(Icons.Outlined.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Run")
                            }
                        }
                    }

                    if (benchmarkResults.isNotEmpty()) {
                        val maxLatency = benchmarkResults.values.maxOf { it.latencyMs }.coerceAtLeast(1L).toFloat()
                        val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                            Text("LATENCY BENCHMARK", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(6.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                providers.filter { it.id in benchmarkResults }.forEach { prov ->
                                    val res = benchmarkResults[prov.id] ?: return@forEach
                                    val barColor = if (res.success) ext.success else ext.danger
                                    val ratio = (res.latencyMs / maxLatency).coerceIn(0.05f, 1f)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            prov.displayName,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            modifier = Modifier.width(88.dp)
                                        )
                                        Canvas(modifier = Modifier.weight(1f).height(8.dp)) {
                                            drawRoundRect(color = trackColor, cornerRadius = CornerRadius(4.dp.toPx()))
                                            drawRoundRect(
                                                color = barColor,
                                                size = Size(size.width * ratio, size.height),
                                                cornerRadius = CornerRadius(4.dp.toPx())
                                            )
                                        }
                                        Text(
                                            "${res.latencyMs}ms",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = barColor,
                                            modifier = Modifier.width(54.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Outlined.RocketLaunch, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Text("QUICK START TEMPLATES", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                "Tap a preset below to pre-fill URL, API style, auth header, and model — just paste your key (or start local).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val featuredTemplates = remember {
                                val priority = listOf("OpenAI (Chat)", "Anthropic", "Google Gemini", "DeepSeek", "OpenRouter", "Ollama", "LM Studio", "vLLM", "NVIDIA NIM")
                                val byName = ProviderPresets.all.associateBy { it.label }
                                priority.mapNotNull { byName[it] }
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth().testTag("providers_quickstart_carousel")
                            ) {
                                items(featuredTemplates, key = { it.label }) { preset ->
                                    Surface(
                                        onClick = {
                                            editing = ProviderProfile(
                                                id = UUID.randomUUID().toString(),
                                                displayName = preset.label,
                                                baseUrl = preset.baseUrl,
                                                apiStyle = preset.apiStyle,
                                                authScheme = preset.authScheme,
                                                modelName = preset.defaultModel,
                                                allowCleartextLocal = preset.allowCleartextLocal,
                                                isDefault = providers.isEmpty()
                                            )
                                        },
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .width(178.dp)
                                            .border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
                                            .testTag("provider_template_${preset.label}")
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(preset.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                                                CapabilityPill(
                                                    text = if (preset.allowCleartextLocal) "LOCAL" else "CLOUD",
                                                    tint = if (preset.allowCleartextLocal) ext.warning else MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Text(preset.defaultModel, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                                            Text(preset.apiStyle.displayName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (telemetryState.totalRequests > 0) {
                        GlassSurfaceCard(
                            accentBorder = if (telemetryState.totalActiveCalls > 0) ext.success.copy(alpha = 0.5f) else null,
                            modifier = Modifier.fillMaxWidth().testTag("providers_session_telemetry_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (telemetryState.totalActiveCalls > 0) "LIVE ENDPOINT SESSION • ${telemetryState.totalActiveCalls} ACTIVE" else "ACTIVE SESSION ENDPOINT TOTALS",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (telemetryState.totalActiveCalls > 0) ext.success else MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${telemetryState.totalRequests} req • ${SessionAnalyticsCalculator.formatCompactTokens(telemetryState.totalSessionTokens)} tok" +
                                            if (telemetryState.totalCachedTokens > 0) " (${SessionAnalyticsCalculator.formatCompactTokens(telemetryState.totalCachedTokens)} cached)" else "",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        SessionAnalyticsCalculator.formatUsd(telemetryState.totalSessionCostUsd),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = ext.success
                                    )
                                    if (telemetryState.combinedHourlyBurnUsd > 0.0) {
                                        Text(
                                            "${SessionAnalyticsCalculator.formatUsd(telemetryState.combinedHourlyBurnUsd)}/h",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        "CONFIGURED PROFILES (${providers.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (providers.isEmpty()) {
                item {
                    GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                        StudioEmptyState(
                            icon = Icons.Outlined.Hub,
                            title = "No providers configured",
                            subtitle = "Tap + to pick from OpenAI, Anthropic, Gemini, DeepSeek, Groq, xAI Grok, Mistral, OpenRouter, NVIDIA NIM, Ollama, LM Studio, or vLLM."
                        )
                    }
                }
            }

            items(providers, key = { it.id }) { p ->
                var showDetails by remember { mutableStateOf(false) }
                val tr = benchmarkResults[p.id]
                val provTelemetry = telemetryState.endpointSummaries.filter { it.providerId == p.id }
                val provActiveCalls = provTelemetry.sumOf { it.activeCallCount }
                val provRequests = provTelemetry.sumOf { it.totalRequests }
                val provTokens = provTelemetry.sumOf { it.totalTokens }
                val provCached = provTelemetry.sumOf { it.cachedTokens }
                val provCostUsd = provTelemetry.sumOf { it.estimatedCostUsd }
                val provBurnUsd = provTelemetry.sumOf { it.hourlyBurnRateUsd }
                val provAvgLatency = provTelemetry.mapNotNull { if (it.avgLatencyMs > 0) it.avgLatencyMs else null }
                    .takeIf { it.isNotEmpty() }?.average()?.toLong() ?: 0L

                GlassSurfaceCard(
                    accentBorder = when {
                        provActiveCalls > 0 -> ext.success
                        p.isDefault -> MaterialTheme.colorScheme.primary
                        else -> null
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(p.displayName, style = MaterialTheme.typography.titleMedium)
                                    if (p.isDefault) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Default provider", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Text("${p.apiStyle.displayName} • ${p.modelName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(p.baseUrl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { editing = p }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit provider")
                            }
                            IconButton(onClick = { onDelete(p.id) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete provider")
                            }
                        }

                        // Capability & Health Badge Matrix
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            CapabilityPill(if (p.streamingEnabled) "SSE" else "SYNC", MaterialTheme.colorScheme.primary)
                            if (p.reasoningEffort != ReasoningEffort.NONE) {
                                CapabilityPill("REASON:${p.reasoningEffort.name}", ext.reasoning)
                            }
                            CapabilityPill(if (p.hasApiKey) "KEY OK" else "NO KEY", if (p.hasApiKey) ext.success else ext.warning)
                            CapabilityPill(if (p.allowCleartextLocal) "LOCAL HTTP" else "TLS", if (p.allowCleartextLocal) ext.warning else ext.success)
                            if (tr != null) {
                                CapabilityPill(
                                    text = if (tr.success) "${tr.latencyMs}ms OK" else "ERR ${tr.httpStatus ?: ""}".trim(),
                                    tint = if (tr.success) ext.success else ext.danger
                                )
                            }
                            if (provActiveCalls > 0) {
                                CapabilityPill("LIVE ($provActiveCalls)", ext.success)
                            }
                            if (provRequests > 0) {
                                CapabilityPill(
                                    "${SessionAnalyticsCalculator.formatCompactTokens(provTokens)} tok",
                                    MaterialTheme.colorScheme.primary
                                )
                                CapabilityPill(
                                    SessionAnalyticsCalculator.formatUsd(provCostUsd),
                                    ext.success
                                )
                                if (provBurnUsd > 0.0) {
                                    CapabilityPill(
                                        "${SessionAnalyticsCalculator.formatUsd(provBurnUsd)}/h",
                                        ext.warning
                                    )
                                }
                            }
                        }

                        if (provRequests > 0) {
                            Text(
                                text = "Session: $provRequests req" +
                                    (if (provAvgLatency > 0L) " • avg ${provAvgLatency}ms" else "") +
                                    (if (provCached > 0) " • ${SessionAnalyticsCalculator.formatCompactTokens(provCached)} cached" else ""),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { onTestConnection(p, null) }) {
                                Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Ping")
                            }
                            OutlinedButton(onClick = { onRunLiveDiagnostics(p, null) }) {
                                Icon(Icons.Outlined.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Diagnostics")
                            }
                            OutlinedButton(onClick = { onFetchModels(p, null) }) {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Models")
                            }
                            if (!p.isDefault) {
                                TextButton(onClick = { onSetDefault(p.id) }) { Text("Set Default") }
                            }
                        }

                        if (tr != null) {
                            Surface(
                                color = if (tr.success) ext.successContainer else ext.dangerContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().clickable { showDetails = !showDetails }
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("${tr.message} (HTTP ${tr.httpStatus ?: "—"})", style = MaterialTheme.typography.bodySmall)
                                    AnimatedVisibility(visible = showDetails) {
                                        Text(
                                            tr.rawBodyRedacted.ifBlank { "(no body)" },
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            modifier = Modifier.padding(top = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editing = ProviderProfile(
                    id = UUID.randomUUID().toString(),
                    displayName = "OpenAI",
                    baseUrl = "https://api.openai.com/v1",
                    apiStyle = ApiStyle.OPENAI_CHAT_COMPLETIONS,
                    modelName = "gpt-4.1"
                )
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("providers_add_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add provider")
        }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderEditorDialog(
    initial: ProviderProfile,
    fetchedModels: List<String>,
    testResult: ConnectionTestResult?,
    onDismiss: () -> Unit,
    onSave: (ProviderProfile, String?, String?) -> Unit,
    onTest: (ProviderProfile, String?) -> Unit,
    onFetchModels: (ProviderProfile, String?) -> Unit,
    onRunDiagnostics: (ProviderProfile, String?) -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    var displayName by remember { mutableStateOf(TextFieldValue(initial.displayName, TextRange(initial.displayName.length))) }
    var baseUrl by remember { mutableStateOf(TextFieldValue(initial.baseUrl, TextRange(initial.baseUrl.length))) }
    var apiStyle by remember { mutableStateOf(initial.apiStyle) }
    var pathOverride by remember { mutableStateOf(TextFieldValue(initial.pathOverride, TextRange(initial.pathOverride.length))) }
    var modelName by remember { mutableStateOf(TextFieldValue(initial.modelName, TextRange(initial.modelName.length))) }
    var authScheme by remember { mutableStateOf(initial.authScheme) }
    var customAuthHeader by remember { mutableStateOf(TextFieldValue(initial.customAuthHeader, TextRange(initial.customAuthHeader.length))) }
    var apiKey by remember { mutableStateOf(TextFieldValue("")) }
    var timeout by remember { mutableStateOf(initial.timeoutSeconds.toString()) }
    var retries by remember { mutableStateOf(initial.maxRetries.toString()) }
    var streaming by remember { mutableStateOf(initial.streamingEnabled) }
    var usePrevResp by remember { mutableStateOf(initial.usePreviousResponseId) }
    var reasoningEffort by remember { mutableStateOf(initial.reasoningEffort) }
    var allowCleartext by remember { mutableStateOf(initial.allowCleartextLocal) }
    var customCaAlias by remember { mutableStateOf(TextFieldValue(initial.customCaAlias, TextRange(initial.customCaAlias.length))) }
    var customCaPem by remember { mutableStateOf(TextFieldValue("")) }
    var presetFilter by remember { mutableStateOf("") }
    var showModelMenu by remember { mutableStateOf(false) }

    val filteredPresets = remember(presetFilter) {
        val q = presetFilter.trim().lowercase()
        if (q.isEmpty()) ProviderPresets.all else ProviderPresets.all.filter { it.label.lowercase().contains(q) }
    }

    fun currentProfile() = initial.copy(
        displayName = displayName.text.trim().ifBlank { "Provider" },
        baseUrl = baseUrl.text.trim(),
        apiStyle = apiStyle,
        pathOverride = pathOverride.text.trim(),
        modelName = modelName.text.trim(),
        authScheme = authScheme,
        customAuthHeader = customAuthHeader.text.trim(),
        timeoutSeconds = timeout.toIntOrNull()?.coerceIn(5, 300) ?: 60,
        maxRetries = retries.toIntOrNull()?.coerceIn(0, 6) ?: 3,
        streamingEnabled = streaming,
        usePreviousResponseId = usePrevResp,
        reasoningEffort = reasoningEffort,
        allowCleartextLocal = allowCleartext,
        customCaAlias = customCaAlias.text.trim()
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure Provider") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = presetFilter,
                    onValueChange = { presetFilter = it },
                    label = { Text("Filter ${ProviderPresets.all.size} presets…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    filteredPresets.forEach { preset ->
                        FilterChip(
                            selected = baseUrl.text == preset.baseUrl && apiStyle == preset.apiStyle,
                            onClick = {
                                displayName = TextFieldValue(preset.label, TextRange(preset.label.length))
                                baseUrl = TextFieldValue(preset.baseUrl, TextRange(preset.baseUrl.length))
                                apiStyle = preset.apiStyle
                                authScheme = preset.authScheme
                                modelName = TextFieldValue(preset.defaultModel, TextRange(preset.defaultModel.length))
                                allowCleartext = preset.allowCleartextLocal
                            },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pasteKeyHandler(clipboardManager, context, { displayName }) { displayName = it }
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                readClipboardTextCompat(clipboardManager, context)?.let { pasted ->
                                    baseUrl = insertClipboardIntoField(baseUrl, pasted)
                                }
                            },
                            modifier = Modifier.testTag("provider_paste_base_url_button")
                        ) {
                            Icon(Icons.Outlined.ContentPaste, contentDescription = "Paste Base URL")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .pasteKeyHandler(clipboardManager, context, { baseUrl }) { baseUrl = it }
                        .testTag("provider_base_url_input")
                )
                OutlinedTextField(
                    value = pathOverride,
                    onValueChange = { pathOverride = it },
                    label = { Text("Path override (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pasteKeyHandler(clipboardManager, context, { pathOverride }) { pathOverride = it }
                )

                Text("API Style", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ApiStyle.entries.forEach { style ->
                        FilterChip(selected = apiStyle == style, onClick = { apiStyle = style }, label = { Text(style.displayName, style = MaterialTheme.typography.labelSmall) })
                    }
                }

                Text("Auth Scheme", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AuthScheme.entries.forEach { s ->
                        FilterChip(selected = authScheme == s, onClick = { authScheme = s }, label = { Text(s.displayName, style = MaterialTheme.typography.labelSmall) })
                    }
                }
                if (authScheme == AuthScheme.CUSTOM_HEADER) {
                    OutlinedTextField(
                        value = customAuthHeader,
                        onValueChange = { customAuthHeader = it },
                        label = { Text("Custom Header Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pasteKeyHandler(clipboardManager, context, { customAuthHeader }) { customAuthHeader = it }
                    )
                }

                MaskedCredentialField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = if (initial.hasApiKey) "API Key (blank keeps Keystore secret)" else "API Key",
                    providerHint = displayName.text,
                    allowOptionalLocal = allowCleartext,
                    fieldTestTag = "provider_api_key_input",
                    pasteTestTag = "provider_paste_api_key_button"
                )

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedTextField(
                            value = modelName,
                            onValueChange = { modelName = it },
                            label = { Text("Model Name") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .pasteKeyHandler(clipboardManager, context, { modelName }) { modelName = it }
                        )
                        DropdownMenu(expanded = showModelMenu && fetchedModels.isNotEmpty(), onDismissRequest = { showModelMenu = false }) {
                            fetchedModels.take(40).forEach { m ->
                                DropdownMenuItem(text = { Text(m) }, onClick = { modelName = TextFieldValue(m, TextRange(m.length)); showModelMenu = false })
                            }
                        }
                    }
                    OutlinedButton(onClick = { onFetchModels(currentProfile(), apiKey.text.trim().ifBlank { null }); showModelMenu = true }) {
                        Text("Fetch")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = timeout, onValueChange = { timeout = it.filter(Char::isDigit) }, label = { Text("Timeout (s)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = retries, onValueChange = { retries = it.filter(Char::isDigit) }, label = { Text("Max Retries") }, modifier = Modifier.weight(1f))
                }

                Text("Reasoning Effort", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ReasoningEffort.entries.forEach { e ->
                        FilterChip(selected = reasoningEffort == e, onClick = { reasoningEffort = e }, label = { Text(e.displayName, style = MaterialTheme.typography.labelSmall) })
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Streaming (SSE)", modifier = Modifier.weight(1f))
                    Switch(checked = streaming, onCheckedChange = { streaming = it })
                }
                if (apiStyle == ApiStyle.OPENAI_RESPONSES) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Use previous_response_id", modifier = Modifier.weight(1f))
                        Switch(checked = usePrevResp, onCheckedChange = { usePrevResp = it })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Allow HTTP for local hosts", modifier = Modifier.weight(1f))
                    Switch(checked = allowCleartext, onCheckedChange = { allowCleartext = it })
                }

                OutlinedTextField(
                    value = customCaAlias,
                    onValueChange = { customCaAlias = it },
                    label = { Text("Custom CA alias (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pasteKeyHandler(clipboardManager, context, { customCaAlias }) { customCaAlias = it }
                )
                if (customCaAlias.text.isNotBlank()) {
                    OutlinedTextField(
                        value = customCaPem,
                        onValueChange = { customCaPem = it },
                        label = { Text("Paste PEM certificate") },
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pasteKeyHandler(clipboardManager, context, { customCaPem }) { customCaPem = it }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { onTest(currentProfile(), apiKey.text.trim().ifBlank { null }) }, modifier = Modifier.weight(1f)) {
                        Text("1-Token Ping")
                    }
                    FilledTonalButton(onClick = { onRunDiagnostics(currentProfile(), apiKey.text.trim().ifBlank { null }) }, modifier = Modifier.weight(1f)) {
                        Text("Full Probe")
                    }
                }
                if (testResult != null) {
                    Text(
                        "${testResult.message}\n${testResult.rawBodyRedacted.take(400)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(currentProfile(), apiKey.text.trim().ifBlank { null }, customCaPem.text.trim().ifBlank { null }) },
                modifier = Modifier.testTag("provider_save_button")
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CapabilityPill(text: String, tint: Color) {
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.border(0.5.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
    ) {
        Text(
            text = text,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
