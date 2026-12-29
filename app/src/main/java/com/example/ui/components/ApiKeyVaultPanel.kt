package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.model.ProviderProfile
import com.example.core.storage.KeyRotationPolicy
import com.example.core.storage.KeySlotStatus
import com.example.core.storage.VaultAuditEntry
import com.example.core.storage.VaultAuditEventType
import com.example.core.storage.VaultCredentialMeta
import com.example.core.storage.VaultEndpointValidationResult
import com.example.core.storage.VaultHealthSample
import com.example.core.storage.VaultLogic
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApiKeyVaultPanel(
    providers: List<ProviderProfile>,
    credentials: List<VaultCredentialMeta>,
    policies: Map<String, KeyRotationPolicy>,
    auditLog: List<VaultAuditEntry>,
    isPingingAll: Boolean,
    keystoreVerified: Boolean = true,
    keystoreStatus: String = "AndroidKeyStore AES-256-GCM",
    endpointValidations: Map<String, VaultEndpointValidationResult> = emptyMap(),
    validatingKeyIds: Set<String> = emptySet(),
    draftValidation: VaultEndpointValidationResult? = null,
    isValidatingDraft: Boolean = false,
    onAddKey: (providerId: String, label: String, apiKey: String, monthlyQuota: Long, makeActive: Boolean) -> Unit,
    onRotateKey: (providerId: String, newLabel: String, newApiKey: String, retireOld: Boolean) -> Unit,
    onPromoteKey: (providerId: String, keyId: String) -> Unit,
    onRevokeKey: (providerId: String, keyId: String) -> Unit,
    onUpdatePolicy: (providerId: String, policy: KeyRotationPolicy) -> Unit,
    onUpdateQuota: (keyId: String, monthlyQuota: Long) -> Unit,
    onPingKey: (provider: ProviderProfile, keyId: String) -> Unit,
    onPingAll: () -> Unit,
    onValidateDraft: (provider: ProviderProfile, rawKey: String) -> Unit = { _, _ -> },
    onClearDraftValidation: () -> Unit = {},
    onValidateSlot: (provider: ProviderProfile, keyId: String) -> Unit = { _, _ -> },
    onValidateAllEndpoints: () -> Unit = {},
    onUpdateSlotSecret: (providerId: String, keyId: String, newApiKey: String) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    var addForProviderId by remember { mutableStateOf<String?>(null) }
    var rotateTarget by remember { mutableStateOf<Pair<ProviderProfile, VaultCredentialMeta?>?>(null) }
    var editSecretTarget by remember { mutableStateOf<Pair<ProviderProfile, VaultCredentialMeta>?>(null) }
    var quotaTarget by remember { mutableStateOf<VaultCredentialMeta?>(null) }
    var revokeTarget by remember { mutableStateOf<VaultCredentialMeta?>(null) }
    var showAudit by remember { mutableStateOf(false) }

    val activeSlots = remember(credentials) { credentials.filter { it.status != KeySlotStatus.REVOKED } }
    val rotateDueCount = remember(activeSlots) {
        activeSlots.count { VaultLogic.keyAgeDays(it.lastRotatedAtMs) >= 90 }
    }
    val allSamples = remember(activeSlots) {
        activeSlots.flatMap { it.healthHistory }.sortedBy { it.timestampMs }
    }
    val overallHealthPct = remember(allSamples) { VaultLogic.successRatePercent(allSamples) }
    val totalTokens = remember(credentials) { credentials.sumOf { it.tokensUsed } }

    // Dialogs
    addForProviderId?.let { initialProvId ->
        AddVaultKeyDialog(
            providers = providers,
            initialProviderId = initialProvId,
            draftValidation = draftValidation,
            isValidatingDraft = isValidatingDraft,
            onValidateDraft = onValidateDraft,
            onDismiss = {
                onClearDraftValidation()
                addForProviderId = null
            },
            onSave = { provId, label, key, quota, active ->
                onClearDraftValidation()
                onAddKey(provId, label, key, quota, active)
                addForProviderId = null
            }
        )
    }

    rotateTarget?.let { (prov, existing) ->
        RotateVaultKeyDialog(
            provider = prov,
            currentFingerprint = existing?.maskedFingerprint,
            draftValidation = draftValidation,
            isValidatingDraft = isValidatingDraft,
            onValidateDraft = { rawKey -> onValidateDraft(prov, rawKey) },
            onDismiss = {
                onClearDraftValidation()
                rotateTarget = null
            },
            onRotate = { label, newKey, retireOld ->
                onClearDraftValidation()
                onRotateKey(prov.id, label, newKey, retireOld)
                rotateTarget = null
            }
        )
    }

    editSecretTarget?.let { (prov, slot) ->
        UpdateVaultSecretDialog(
            provider = prov,
            slot = slot,
            draftValidation = draftValidation,
            isValidatingDraft = isValidatingDraft,
            onValidateDraft = { rawKey -> onValidateDraft(prov, rawKey) },
            onDismiss = {
                onClearDraftValidation()
                editSecretTarget = null
            },
            onSave = { newKey ->
                onClearDraftValidation()
                onUpdateSlotSecret(prov.id, slot.id, newKey)
                editSecretTarget = null
            }
        )
    }

    quotaTarget?.let { slot ->
        EditQuotaDialog(
            slot = slot,
            onDismiss = { quotaTarget = null },
            onSave = { quota ->
                onUpdateQuota(slot.id, quota)
                quotaTarget = null
            }
        )
    }

    revokeTarget?.let { slot ->
        AlertDialog(
            onDismissRequest = { revokeTarget = null },
            title = { Text("Revoke & Wipe Secret?") },
            text = {
                Text(
                    "Permanently erase '${slot.label}' (${slot.maskedFingerprint}) from encrypted Keystore storage? " +
                        if (slot.status == KeySlotStatus.ACTIVE) "If a Standby key exists, it will be promoted automatically."
                        else "This action cannot be undone.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRevokeKey(slot.providerId, slot.id)
                        revokeTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger),
                    modifier = Modifier.testTag("vault_confirm_revoke")
                ) {
                    Text("Wipe Secret")
                }
            },
            dismissButton = {
                TextButton(onClick = { revokeTarget = null }) { Text("Cancel") }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Overview Header Card
        item {
            GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = if (keystoreVerified) ext.success else ext.warning,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Encrypted API Key Vault",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            keystoreStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (keystoreVerified) ext.success else ext.warning
                        )
                    }
                    VaultBadge(
                        text = if (keystoreVerified) "SEALED" else "APP-ENC",
                        color = if (keystoreVerified) ext.success else ext.warning
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VaultStatTile("Active Keys", "${activeSlots.size}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    VaultStatTile("Rotate Due", "$rotateDueCount", if (rotateDueCount > 0) ext.warning else ext.success, Modifier.weight(1f))
                    VaultStatTile("Health", overallHealthPct?.let { "$it%" } ?: "—", if ((overallHealthPct ?: 100) >= 85) ext.success else ext.warning, Modifier.weight(1f))
                    VaultStatTile("Tokens", formatCompactTokens(totalTokens), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onValidateAllEndpoints,
                        enabled = !isPingingAll && activeSlots.isNotEmpty(),
                        modifier = Modifier.testTag("vault_validate_all")
                    ) {
                        if (isPingingAll) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isPingingAll) "Validating…" else "Validate All")
                    }
                    OutlinedButton(
                        onClick = onPingAll,
                        enabled = !isPingingAll && activeSlots.isNotEmpty(),
                        modifier = Modifier.testTag("vault_ping_all")
                    ) {
                        Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ping All")
                    }
                    Button(
                        onClick = {
                            onClearDraftValidation()
                            addForProviderId = providers.firstOrNull()?.id.orEmpty()
                        },
                        enabled = providers.isNotEmpty(),
                        modifier = Modifier.testTag("vault_add_key")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Key")
                    }
                }
            }
        }

        if (providers.isEmpty()) {
            item {
                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    StudioEmptyState(
                        icon = Icons.Outlined.Security,
                        title = "No providers configured",
                        subtitle = "Switch to the Providers tab to add an LLM profile, then manage rotated credentials and quota sparklines here."
                    )
                }
            }
        }

        // Per-Provider Vault Cards
        items(providers, key = { "vault_${it.id}" }) { prov ->
            val slots = credentials.filter { it.providerId == prov.id }
            val usableSlots = slots.filter { it.status != KeySlotStatus.REVOKED }
            val policy = policies[prov.id] ?: KeyRotationPolicy.MANUAL
            val provHealthSamples = remember(slots) {
                slots.flatMap { it.healthHistory }.sortedBy { it.timestampMs }.takeLast(16)
            }
            val provQuotaBuckets = remember(slots) {
                slots.flatMap { it.quotaBuckets }.takeLast(12)
            }
            val provTokensUsed = slots.sumOf { it.tokensUsed }
            val provQuotaLimit = usableSlots.sumOf { it.monthlyTokenQuota }
            val avgLatency = VaultLogic.averageLatencyMs(provHealthSamples)
            val successPct = VaultLogic.successRatePercent(provHealthSamples)

            GlassSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                accentBorder = if (prov.isDefault) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else null
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(prov.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${prov.modelName} • ${usableSlots.size} active slot(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val active = usableSlots.firstOrNull { it.status == KeySlotStatus.ACTIVE }
                            rotateTarget = prov to active
                        },
                        modifier = Modifier.testTag("vault_rotate_${prov.id}")
                    ) {
                        Icon(Icons.Rounded.Autorenew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Rotate")
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Rotation Policy Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Outlined.Sync,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    KeyRotationPolicy.entries.forEach { p ->
                        FilterChip(
                            selected = policy == p,
                            onClick = { onUpdatePolicy(prov.id, p) },
                            label = { Text(p.displayName, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("vault_policy_${prov.id}_${p.name.lowercase(Locale.ROOT)}")
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Dual Sparklines: Health Latency + Quota Usage
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SparklineBox(
                        title = "HEALTH LATENCY",
                        headline = avgLatency?.let { "${it}ms" } ?: "No pings",
                        subtitle = successPct?.let { "$it% ok" } ?: "Tap Ping",
                        accentColor = if ((successPct ?: 100) >= 85) ext.success else ext.danger,
                        modifier = Modifier.weight(1f)
                    ) {
                        HealthLatencySparkline(
                            samples = provHealthSamples,
                            lineColor = MaterialTheme.colorScheme.primary,
                            okColor = ext.success,
                            failColor = ext.danger,
                            modifier = Modifier.fillMaxWidth().height(36.dp)
                        )
                    }
                    val quotaPct = VaultLogic.quotaUtilizationPercent(provTokensUsed, provQuotaLimit)
                    val quotaColor = when {
                        quotaPct == null -> MaterialTheme.colorScheme.primary
                        quotaPct >= 95 -> ext.danger
                        quotaPct >= 80 -> ext.warning
                        else -> ext.success
                    }
                    SparklineBox(
                        title = "QUOTA USAGE",
                        headline = formatCompactTokens(provTokensUsed),
                        subtitle = if (provQuotaLimit > 0L) "$quotaPct% of ${formatCompactTokens(provQuotaLimit)}" else "No limit",
                        accentColor = quotaColor,
                        modifier = Modifier.weight(1f)
                    ) {
                        QuotaUsageSparkline(
                            buckets = provQuotaBuckets,
                            barColor = quotaColor,
                            modifier = Modifier.fillMaxWidth().height(36.dp)
                        )
                    }
                }

                if (provQuotaLimit > 0L) {
                    val ratio = (provTokensUsed.toFloat() / provQuotaLimit.toFloat()).coerceIn(0f, 1f)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { ratio },
                        color = if (ratio >= 0.95f) ext.danger else if (ratio >= 0.8f) ext.warning else ext.success,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.6f))
                Spacer(Modifier.height(6.dp))

                // Credential Slots
                if (slots.isEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "No encrypted keys stored for this provider.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { addForProviderId = prov.id }) { Text("Add") }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        slots.forEach { slot ->
                            VaultSlotRow(
                                slot = slot,
                                validationResult = endpointValidations[slot.id],
                                isValidating = slot.id in validatingKeyIds,
                                onPing = { onPingKey(prov, slot.id) },
                                onValidate = { onValidateSlot(prov, slot.id) },
                                onEditSecret = {
                                    onClearDraftValidation()
                                    editSecretTarget = prov to slot
                                },
                                onPromote = { onPromoteKey(prov.id, slot.id) },
                                onEditQuota = { quotaTarget = slot },
                                onRevoke = { revokeTarget = slot }
                            )
                        }
                    }
                }
            }
        }

        // Collapsible Audit Log
        item {
            GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable { showAudit = !showAudit }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(
                        "Rotation & Health Audit Log (${auditLog.size})",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        if (showAudit) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (showAudit) "Collapse audit log" else "Expand audit log"
                    )
                }
                AnimatedVisibility(visible = showAudit) {
                    if (auditLog.isEmpty()) {
                        Text(
                            "No vault events recorded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    } else {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            auditLog.take(25).forEach { entry ->
                                val tint = when (entry.eventType) {
                                    VaultAuditEventType.PING_FAIL, VaultAuditEventType.REVOKED -> ext.danger
                                    VaultAuditEventType.ROTATED, VaultAuditEventType.PROMOTED -> MaterialTheme.colorScheme.primary
                                    VaultAuditEventType.PING_OK, VaultAuditEventType.ADDED -> ext.success
                                    else -> ext.warning
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "${entry.eventType.label} • ${entry.keyLabel} (${entry.maskedFingerprint})",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tint,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            entry.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        formatShortTime(entry.timestampMs),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VaultSlotRow(
    slot: VaultCredentialMeta,
    validationResult: VaultEndpointValidationResult? = null,
    isValidating: Boolean = false,
    onPing: () -> Unit,
    onValidate: () -> Unit,
    onEditSecret: () -> Unit,
    onPromote: () -> Unit,
    onEditQuota: () -> Unit,
    onRevoke: () -> Unit
) {
    val ext = LocalAnvilColors.current
    var showValidationDetails by remember { mutableStateOf(false) }
    val ageDays = VaultLogic.keyAgeDays(slot.lastRotatedAtMs)
    val ageLabel = VaultLogic.rotationHealthLabel(ageDays)
    val statusColor = when (slot.status) {
        KeySlotStatus.ACTIVE -> ext.success
        KeySlotStatus.STANDBY -> MaterialTheme.colorScheme.primary
        KeySlotStatus.RATE_LIMITED -> ext.warning
        KeySlotStatus.REVOKED -> ext.danger
    }
    val ageColor = when {
        ageDays >= 90 -> ext.danger
        ageDays >= 45 -> ext.warning
        else -> ext.success
    }
    val lastSample = slot.healthHistory.lastOrNull()

    Surface(
        color = ext.codeSurface.copy(alpha = if (slot.status == KeySlotStatus.REVOKED) 0.45f else 0.9f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, statusColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.Key, contentDescription = null, tint = statusColor, modifier = Modifier.size(16.dp))
                Text(
                    slot.label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    slot.maskedFingerprint,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                VaultBadge(slot.status.displayName.uppercase(Locale.ROOT), statusColor)
                if (slot.status != KeySlotStatus.REVOKED) {
                    VaultBadge("$ageLabel • ${ageDays}d", ageColor)
                }
                VaultBadge("${slot.requestCount} req / ${slot.errorCount} err", MaterialTheme.colorScheme.onSurfaceVariant)
                if (lastSample != null) {
                    VaultBadge(
                        if (lastSample.success) "${lastSample.latencyMs}ms OK" else "FAIL ${lastSample.httpStatus ?: ""}".trim(),
                        if (lastSample.success) ext.success else ext.danger
                    )
                }
            }
            slot.lastErrorRedacted?.let { err ->
                Text(
                    err,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = ext.danger,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (validationResult != null) {
                EndpointValidationSummaryCard(
                    result = validationResult,
                    expanded = showValidationDetails,
                    onToggleExpand = { showValidationDetails = !showValidationDetails }
                )
            }
            if (slot.status != KeySlotStatus.REVOKED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onValidate,
                        enabled = !isValidating,
                        modifier = Modifier.testTag("vault_validate_${slot.id}")
                    ) {
                        if (isValidating) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.FactCheck, contentDescription = "Validate endpoint & credential", modifier = Modifier.size(18.dp))
                        }
                    }
                    IconButton(onClick = onPing, modifier = Modifier.testTag("vault_ping_${slot.id}")) {
                        Icon(Icons.Rounded.NetworkCheck, contentDescription = "Ping credential", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onEditSecret, modifier = Modifier.testTag("vault_edit_${slot.id}")) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit encrypted credential", modifier = Modifier.size(18.dp))
                    }
                    if (slot.status != KeySlotStatus.ACTIVE) {
                        IconButton(onClick = onPromote, modifier = Modifier.testTag("vault_promote_${slot.id}")) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Promote to active", modifier = Modifier.size(18.dp))
                        }
                    }
                    IconButton(onClick = onEditQuota, modifier = Modifier.testTag("vault_quota_${slot.id}")) {
                        Icon(Icons.Outlined.Tune, contentDescription = "Edit token quota", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onRevoke, modifier = Modifier.testTag("vault_revoke_${slot.id}")) {
                        Icon(Icons.Outlined.DeleteForever, contentDescription = "Revoke and wipe secret", tint = ext.danger, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultStatTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, fontFamily = JetBrainsMonoFontFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun VaultBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
    ) {
        Text(
            text = text,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SparklineBox(
    title: String,
    headline: String,
    subtitle: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    chart: @Composable () -> Unit
) {
    val ext = LocalAnvilColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ext.codeSurface)
            .border(1.dp, ext.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Outlined.Speed, contentDescription = null, tint = accentColor, modifier = Modifier.size(12.dp))
        }
        Text(headline, fontFamily = JetBrainsMonoFontFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accentColor, maxLines = 1)
        chart()
        Text(subtitle, fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun HealthLatencySparkline(
    samples: List<VaultHealthSample>,
    lineColor: Color,
    okColor: Color,
    failColor: Color,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
    Canvas(modifier = modifier) {
        val midY = size.height * 0.5f
        drawLine(gridColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1f)
        if (samples.isEmpty()) return@Canvas
        val maxLat = samples.maxOf { it.latencyMs }.coerceAtLeast(100L).toFloat()
        val pad = 4.dp.toPx()
        val usableW = (size.width - pad * 2).coerceAtLeast(1f)
        val usableH = (size.height - pad * 2).coerceAtLeast(1f)

        val points = samples.mapIndexed { idx, s ->
            val x = if (samples.size == 1) size.width / 2f else pad + usableW * (idx.toFloat() / (samples.size - 1))
            val norm = (s.latencyMs / maxLat).coerceIn(0.05f, 1f)
            val y = size.height - pad - norm * usableH
            Offset(x, y) to s.success
        }
        if (points.size > 1) {
            val linePath = Path().apply {
                moveTo(points.first().first.x, points.first().first.y)
                points.drop(1).forEach { (pt, _) -> lineTo(pt.x, pt.y) }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(points.last().first.x, size.height)
                lineTo(points.first().first.x, size.height)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.28f), Color.Transparent))
            )
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        points.forEach { (pt, ok) ->
            drawCircle(color = if (ok) okColor else failColor, radius = 2.8.dp.toPx(), center = pt)
        }
    }
}

@Composable
private fun QuotaUsageSparkline(
    buckets: List<Long>,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f)
    Canvas(modifier = modifier) {
        drawLine(trackColor, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), strokeWidth = 1f)
        if (buckets.isEmpty()) return@Canvas
        val count = buckets.size.coerceAtMost(12)
        val gap = 3.dp.toPx()
        val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
        val maxVal = buckets.maxOrNull()?.coerceAtLeast(1L)?.toFloat() ?: 1f
        buckets.takeLast(count).forEachIndexed { idx, value ->
            val ratio = (value / maxVal).coerceIn(0.08f, 1f)
            val barH = ratio * (size.height - 2.dp.toPx())
            val x = idx * (barW + gap)
            val y = size.height - barH
            drawRoundRect(
                color = barColor.copy(alpha = 0.45f + ratio * 0.5f),
                topLeft = Offset(x, y),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
        }
    }
}

@Composable
private fun EndpointValidationSummaryCard(
    result: VaultEndpointValidationResult,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val tint = if (result.overallPassed) ext.success else ext.danger
    Surface(
        color = tint.copy(alpha = 0.10f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, tint.copy(alpha = 0.38f), RoundedCornerShape(10.dp))
            .clickable { onToggleExpand() }
            .testTag("vault_validation_card")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    imageVector = if (result.overallPassed) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = result.summary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tint,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Hide validation details" else "Show validation details",
                    tint = tint,
                    modifier = Modifier.size(16.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VaultBadge("TLS ${if (result.urlTlsOk) "OK" else "FAIL"}", if (result.urlTlsOk) ext.success else ext.danger)
                VaultBadge(
                    if (result.modelsOk) "${result.modelsCount} MODELS" else "MODELS N/A",
                    if (result.modelsOk) ext.success else ext.warning
                )
                VaultBadge(
                    if (result.pingOk) "AUTH OK ${result.latencyMs}ms" else "AUTH FAIL",
                    if (result.pingOk) ext.success else ext.danger
                )
            }
            AnimatedVisibility(visible = expanded && result.redactedDetails.isNotBlank()) {
                Text(
                    text = result.redactedDetails,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddVaultKeyDialog(
    providers: List<ProviderProfile>,
    initialProviderId: String,
    draftValidation: VaultEndpointValidationResult?,
    isValidatingDraft: Boolean,
    onValidateDraft: (ProviderProfile, String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (providerId: String, label: String, apiKey: String, monthlyQuota: Long, makeActive: Boolean) -> Unit
) {
    var selectedProvId by remember { mutableStateOf(initialProviderId.ifBlank { providers.firstOrNull()?.id.orEmpty() }) }
    var label by remember { mutableStateOf("Backup Key") }
    var apiKey by remember { mutableStateOf(TextFieldValue("")) }
    var quotaRaw by remember { mutableStateOf("") }
    var makeActive by remember { mutableStateOf(false) }
    var expandValidation by remember { mutableStateOf(true) }
    val selectedProvider = remember(providers, selectedProvId) {
        providers.find { it.id == selectedProvId }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ObsidianGlassDialogSurface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Add Encrypted Credential", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close add key dialog")
                    }
                }
                Text("Target LLM Provider Endpoint", style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    providers.forEach { p ->
                        FilterChip(
                            selected = selectedProvId == p.id,
                            onClick = { selectedProvId = p.id },
                            label = { Text(p.displayName, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                selectedProvider?.let { p ->
                    Text(
                        "${p.apiStyle.displayName} • ${p.baseUrl}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Slot label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                MaskedCredentialField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = "API Key (masked & AES-256-GCM encrypted)",
                    providerHint = selectedProvider?.displayName.orEmpty(),
                    allowOptionalLocal = selectedProvider?.allowCleartextLocal == true,
                    fieldTestTag = "vault_add_key_input",
                    pasteTestTag = "vault_add_key_paste"
                )
                OutlinedTextField(
                    value = quotaRaw,
                    onValueChange = { quotaRaw = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Monthly token quota (blank = unlimited)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Set as Active immediately", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = makeActive, onCheckedChange = { makeActive = it })
                }
                if (draftValidation != null) {
                    EndpointValidationSummaryCard(
                        result = draftValidation,
                        expanded = expandValidation,
                        onToggleExpand = { expandValidation = !expandValidation }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = selectedProvider != null && !isValidatingDraft && (apiKey.text.isNotBlank() || selectedProvider.allowCleartextLocal),
                        onClick = { selectedProvider?.let { onValidateDraft(it, apiKey.text.trim()) } },
                        modifier = Modifier.weight(1f).testTag("vault_add_validate_button")
                    ) {
                        if (isValidatingDraft) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isValidatingDraft) "Testing…" else "Validate Endpoint")
                    }
                    Button(
                        onClick = {
                            val quota = quotaRaw.toLongOrNull() ?: 0L
                            onSave(selectedProvId, label, apiKey.text.trim(), quota, makeActive)
                        },
                        enabled = selectedProvId.isNotBlank() && apiKey.text.isNotBlank(),
                        modifier = Modifier.weight(1f).testTag("vault_add_key_confirm")
                    ) { Text("Encrypt & Save") }
                }
            }
        }
    }
}

@Composable
private fun RotateVaultKeyDialog(
    provider: ProviderProfile,
    currentFingerprint: String?,
    draftValidation: VaultEndpointValidationResult?,
    isValidatingDraft: Boolean,
    onValidateDraft: (String) -> Unit,
    onDismiss: () -> Unit,
    onRotate: (newLabel: String, newApiKey: String, retireOld: Boolean) -> Unit
) {
    var newLabel by remember { mutableStateOf("Rotated Key") }
    var newKey by remember { mutableStateOf(TextFieldValue("")) }
    var retireOld by remember { mutableStateOf(false) }
    var expandValidation by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ObsidianGlassDialogSurface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Autorenew, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Rotate ${provider.displayName} Key", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close rotate dialog")
                    }
                }
                Text(
                    if (currentFingerprint != null) "Replacing active slot $currentFingerprint (${provider.apiStyle.displayName})."
                    else "Adding a fresh active encrypted key slot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(value = newLabel, onValueChange = { newLabel = it }, label = { Text("New slot label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                MaskedCredentialField(
                    value = newKey,
                    onValueChange = { newKey = it },
                    label = "New API Key",
                    providerHint = provider.displayName,
                    allowOptionalLocal = provider.allowCleartextLocal,
                    fieldTestTag = "vault_rotate_key_input"
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Wipe old secret immediately", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = retireOld, onCheckedChange = { retireOld = it })
                }
                if (draftValidation != null) {
                    EndpointValidationSummaryCard(
                        result = draftValidation,
                        expanded = expandValidation,
                        onToggleExpand = { expandValidation = !expandValidation }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = !isValidatingDraft && newKey.text.isNotBlank(),
                        onClick = { onValidateDraft(newKey.text.trim()) },
                        modifier = Modifier.weight(1f).testTag("vault_rotate_validate_button")
                    ) {
                        if (isValidatingDraft) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isValidatingDraft) "Testing…" else "Validate")
                    }
                    Button(
                        onClick = { onRotate(newLabel, newKey.text.trim(), retireOld) },
                        enabled = newKey.text.isNotBlank(),
                        modifier = Modifier.weight(1f).testTag("vault_rotate_confirm")
                    ) { Text("Rotate Now") }
                }
            }
        }
    }
}

@Composable
private fun UpdateVaultSecretDialog(
    provider: ProviderProfile,
    slot: VaultCredentialMeta,
    draftValidation: VaultEndpointValidationResult?,
    isValidatingDraft: Boolean,
    onValidateDraft: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var updatedKey by remember { mutableStateOf(TextFieldValue("")) }
    var expandValidation by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ObsidianGlassDialogSurface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Update '${slot.label}'", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close update dialog")
                    }
                }
                Text(
                    "Current fingerprint: ${slot.maskedFingerprint} • ${provider.displayName}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MaskedCredentialField(
                    value = updatedKey,
                    onValueChange = { updatedKey = it },
                    label = "New Encrypted Credential",
                    providerHint = provider.displayName,
                    allowOptionalLocal = provider.allowCleartextLocal,
                    fieldTestTag = "vault_update_key_input"
                )
                if (draftValidation != null) {
                    EndpointValidationSummaryCard(
                        result = draftValidation,
                        expanded = expandValidation,
                        onToggleExpand = { expandValidation = !expandValidation }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !isValidatingDraft && updatedKey.text.isNotBlank(),
                        onClick = { onValidateDraft(updatedKey.text.trim()) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isValidatingDraft) "Testing…" else "Validate")
                    }
                    Button(
                        enabled = updatedKey.text.isNotBlank(),
                        onClick = { onSave(updatedKey.text.trim()) },
                        modifier = Modifier.weight(1f).testTag("vault_update_key_confirm")
                    ) {
                        Text("Save Secret")
                    }
                }
            }
        }
    }
}

@Composable
private fun EditQuotaDialog(
    slot: VaultCredentialMeta,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit
) {
    var quotaRaw by remember { mutableStateOf(if (slot.monthlyTokenQuota > 0L) slot.monthlyTokenQuota.toString() else "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Token Quota • ${slot.label}") },
        text = {
            OutlinedTextField(
                value = quotaRaw,
                onValueChange = { quotaRaw = it.filter { ch -> ch.isDigit() } },
                label = { Text("Monthly token limit (0 or blank = unlimited)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onSave(quotaRaw.toLongOrNull() ?: 0L) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun formatCompactTokens(tokens: Long): String = when {
    tokens >= 1_000_000L -> String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
    tokens >= 1_000L -> String.format(Locale.US, "%.1fk", tokens / 1_000.0)
    else -> tokens.toString()
}

private fun formatShortTime(ts: Long): String {
    if (ts <= 0L) return "—"
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
}
