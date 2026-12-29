package com.example.core.storage

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keystore-backed encrypted multi-key API Vault with credential rotation,
 * health telemetry ring buffers, quota tracking, and a redacted audit log.
 * Never writes raw secrets to Room, logs, or UI metadata objects.
 */
class SecretVault(context: Context) {

    private val prefs: SharedPreferences = createEncryptedPrefs(context)
    private val keyStoreAlias = "anvil_vault_aes_key_v1"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        return runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "anvil_secret_vault",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            context.getSharedPreferences("anvil_secret_vault_fallback", Context.MODE_PRIVATE)
        }
    }

    // --- Legacy single-key API (auto-synced with multi-key slots) ---

    fun setApiKey(providerId: String, apiKey: String) {
        synchronized(lock) {
            if (apiKey.isBlank()) {
                prefs.edit().remove("api_key_$providerId").apply()
                return@synchronized
            }
            val existingActive = loadMeta().firstOrNull {
                it.providerId == providerId && it.status == KeySlotStatus.ACTIVE
            }
            if (existingActive != null) {
                storeSecretForSlot(existingActive.id, apiKey)
                val now = System.currentTimeMillis()
                val updated = loadMeta().map { meta ->
                    if (meta.id == existingActive.id) {
                        meta.copy(
                            maskedFingerprint = VaultLogic.maskApiKey(apiKey),
                            lastRotatedAtMs = now
                        )
                    } else meta
                }
                saveMeta(updated)
                appendAudit(
                    providerId = providerId,
                    keyLabel = existingActive.label,
                    maskedFingerprint = VaultLogic.maskApiKey(apiKey),
                    eventType = VaultAuditEventType.ROTATED,
                    detail = "Updated active credential via provider editor"
                )
                prefs.edit().putString("api_key_$providerId", encryptFallbackAware(apiKey)).apply()
            } else {
                addCredentialLocked(
                    providerId = providerId,
                    label = "Primary Key",
                    apiKey = apiKey,
                    monthlyQuota = 0L,
                    makeActive = true
                )
            }
        }
    }

    fun getApiKey(providerId: String): String = synchronized(lock) {
        ensureLegacyMigrated(providerId)
        val (_, key) = resolveActiveApiKeyLocked(providerId, advanceRotation = false)
        return key
    }

    fun hasApiKey(providerId: String): Boolean = synchronized(lock) {
        ensureLegacyMigrated(providerId)
        val hasSlot = loadMeta().any {
            it.providerId == providerId &&
                it.status != KeySlotStatus.REVOKED &&
                !prefs.getString("vault_secret_${it.id}", null).isNullOrBlank()
        }
        hasSlot || !prefs.getString("api_key_$providerId", null).isNullOrBlank()
    }

    fun deleteProviderSecrets(providerId: String) {
        synchronized(lock) {
            val metaList = loadMeta()
            val removed = metaList.filter { it.providerId == providerId }
            val editor = prefs.edit()
                .remove("api_key_$providerId")
                .remove("ca_cert_$providerId")
                .remove("vault_policy_$providerId")
                .remove("vault_cursor_$providerId")
            removed.forEach { editor.remove("vault_secret_${it.id}") }
            editor.apply()
            saveMeta(metaList.filterNot { it.providerId == providerId })
        }
    }

    // --- Custom CA certificates ---

    fun setCustomCaPem(alias: String, pem: String) {
        if (pem.isBlank()) {
            prefs.edit().remove("ca_pem_$alias").apply()
        } else {
            prefs.edit().putString("ca_pem_$alias", pem).apply()
        }
    }

    fun getCustomCaPem(alias: String): String? =
        if (alias.isBlank()) null else prefs.getString("ca_pem_$alias", null)

    fun listCustomCaAliases(): List<String> =
        prefs.all.keys.filter { it.startsWith("ca_pem_") }.map { it.removePrefix("ca_pem_") }.sorted()

    // --- Encrypted Git HTTPS Personal Access Token (PAT) storage ---

    fun setGitCredentials(workspaceId: String, username: String, token: String) {
        synchronized(lock) {
            val cleanUser = username.trim().ifBlank { "x-access-token" }
            val editor = prefs.edit().putString("git_user_$workspaceId", cleanUser)
            if (token.isNotBlank()) {
                editor.putString("git_pat_$workspaceId", encryptFallbackAware(token.trim()))
            }
            editor.apply()
        }
    }

    fun getGitCredentials(workspaceId: String): Pair<String, String> = synchronized(lock) {
        val user = prefs.getString("git_user_$workspaceId", null)?.ifBlank { "x-access-token" } ?: "x-access-token"
        val raw = prefs.getString("git_pat_$workspaceId", null)
        val token = raw?.let { decryptFallbackAware(it) }.orEmpty()
        user to token
    }

    fun hasGitToken(workspaceId: String): Boolean = synchronized(lock) {
        !prefs.getString("git_pat_$workspaceId", null).isNullOrBlank()
    }

    fun getGitTokenFingerprint(workspaceId: String): String = synchronized(lock) {
        val token = getGitCredentials(workspaceId).second
        if (token.isBlank()) "" else VaultLogic.maskApiKey(token)
    }

    fun clearGitCredentials(workspaceId: String) {
        synchronized(lock) {
            prefs.edit()
                .remove("git_user_$workspaceId")
                .remove("git_pat_$workspaceId")
                .apply()
        }
    }

    // --- Multi-key Encrypted Vault API ---

    fun listCredentials(providerId: String? = null, knownProviderIds: List<String> = emptyList()): List<VaultCredentialMeta> =
        synchronized(lock) {
            knownProviderIds.forEach { ensureLegacyMigrated(it) }
            val all = loadMeta()
            val filtered = if (providerId != null) all.filter { it.providerId == providerId } else all
            filtered.sortedWith(
                compareBy<VaultCredentialMeta> { it.providerId }
                    .thenBy { it.status.ordinal }
                    .thenByDescending { it.lastRotatedAtMs }
            )
        }

    fun listAuditLog(limit: Int = 40): List<VaultAuditEntry> = synchronized(lock) {
        loadAudit().take(limit.coerceIn(1, VaultLogic.MAX_AUDIT_ENTRIES))
    }

    fun getRotationPolicy(providerId: String): KeyRotationPolicy = synchronized(lock) {
        val raw = prefs.getString("vault_policy_$providerId", null)
        raw?.let { runCatching { KeyRotationPolicy.valueOf(it) }.getOrNull() } ?: KeyRotationPolicy.MANUAL
    }

    fun setRotationPolicy(providerId: String, policy: KeyRotationPolicy) {
        synchronized(lock) {
            prefs.edit().putString("vault_policy_$providerId", policy.name).apply()
            appendAudit(
                providerId = providerId,
                keyLabel = "Policy",
                maskedFingerprint = "—",
                eventType = VaultAuditEventType.POLICY_CHANGED,
                detail = "Rotation set to ${policy.displayName}"
            )
        }
    }

    fun getRotationPolicies(providerIds: List<String>): Map<String, KeyRotationPolicy> = synchronized(lock) {
        providerIds.associateWith { getRotationPolicy(it) }
    }

    fun addCredential(
        providerId: String,
        label: String,
        apiKey: String,
        monthlyQuota: Long = 0L,
        makeActive: Boolean = false
    ): VaultCredentialMeta = synchronized(lock) {
        require(apiKey.isNotBlank()) { "API key cannot be blank." }
        ensureLegacyMigrated(providerId)
        addCredentialLocked(providerId, label, apiKey, monthlyQuota, makeActive)
    }

    private fun addCredentialLocked(
        providerId: String,
        label: String,
        apiKey: String,
        monthlyQuota: Long,
        makeActive: Boolean
    ): VaultCredentialMeta {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val current = loadMeta().toMutableList()
        val hasActive = current.any { it.providerId == providerId && it.status == KeySlotStatus.ACTIVE }
        val shouldActivate = makeActive || !hasActive

        if (shouldActivate) {
            for (idx in current.indices) {
                val item = current[idx]
                if (item.providerId == providerId && item.status == KeySlotStatus.ACTIVE) {
                    current[idx] = item.copy(status = KeySlotStatus.STANDBY)
                }
            }
        }

        val fingerprint = VaultLogic.maskApiKey(apiKey)
        val created = VaultCredentialMeta(
            id = id,
            providerId = providerId,
            label = label.trim().ifBlank { "Key ${current.count { it.providerId == providerId } + 1}" },
            maskedFingerprint = fingerprint,
            status = if (shouldActivate) KeySlotStatus.ACTIVE else KeySlotStatus.STANDBY,
            createdAtMs = now,
            lastRotatedAtMs = now,
            monthlyTokenQuota = monthlyQuota.coerceAtLeast(0L)
        )
        storeSecretForSlot(id, apiKey)
        if (shouldActivate) {
            prefs.edit().putString("api_key_$providerId", encryptFallbackAware(apiKey)).apply()
        }
        current += created
        saveMeta(current)
        appendAudit(
            providerId = providerId,
            keyLabel = created.label,
            maskedFingerprint = fingerprint,
            eventType = VaultAuditEventType.ADDED,
            detail = if (shouldActivate) "Stored encrypted & set Active" else "Stored encrypted as Standby"
        )
        return created
    }

    fun rotateProviderKey(
        providerId: String,
        newLabel: String,
        newApiKey: String,
        retireOld: Boolean
    ): VaultCredentialMeta = synchronized(lock) {
        require(newApiKey.isNotBlank()) { "New API key cannot be blank." }
        ensureLegacyMigrated(providerId)
        val now = System.currentTimeMillis()
        val list = loadMeta().toMutableList()
        val oldActiveIdx = list.indexOfFirst { it.providerId == providerId && it.status == KeySlotStatus.ACTIVE }
        val carriedQuota = if (oldActiveIdx >= 0) list[oldActiveIdx].monthlyTokenQuota else 0L

        if (oldActiveIdx >= 0) {
            val old = list[oldActiveIdx]
            if (retireOld) {
                prefs.edit().remove("vault_secret_${old.id}").apply()
                list[oldActiveIdx] = old.copy(status = KeySlotStatus.REVOKED)
            } else {
                list[oldActiveIdx] = old.copy(status = KeySlotStatus.STANDBY)
            }
        }

        val newId = UUID.randomUUID().toString()
        val fingerprint = VaultLogic.maskApiKey(newApiKey)
        val slot = VaultCredentialMeta(
            id = newId,
            providerId = providerId,
            label = newLabel.trim().ifBlank { "Rotated Key" },
            maskedFingerprint = fingerprint,
            status = KeySlotStatus.ACTIVE,
            createdAtMs = now,
            lastRotatedAtMs = now,
            monthlyTokenQuota = carriedQuota
        )
        storeSecretForSlot(newId, newApiKey)
        prefs.edit().putString("api_key_$providerId", encryptFallbackAware(newApiKey)).apply()
        list += slot
        saveMeta(list)

        appendAudit(
            providerId = providerId,
            keyLabel = slot.label,
            maskedFingerprint = fingerprint,
            eventType = VaultAuditEventType.ROTATED,
            detail = if (retireOld) "Rotated & wiped previous secret" else "Rotated; previous kept as Standby"
        )
        return slot
    }

    fun promoteCredential(providerId: String, keyId: String) {
        synchronized(lock) {
            val list = loadMeta().toMutableList()
            val targetIdx = list.indexOfFirst { it.id == keyId && it.providerId == providerId }
            if (targetIdx < 0) return@synchronized
            val target = list[targetIdx]
            if (target.status == KeySlotStatus.REVOKED) return@synchronized
            val secret = readSecretForSlot(target.id)
            if (secret.isBlank()) return@synchronized

            for (idx in list.indices) {
                val item = list[idx]
                if (item.providerId == providerId && item.status == KeySlotStatus.ACTIVE) {
                    list[idx] = item.copy(status = KeySlotStatus.STANDBY)
                }
            }
            list[targetIdx] = target.copy(status = KeySlotStatus.ACTIVE)
            prefs.edit().putString("api_key_$providerId", encryptFallbackAware(secret)).apply()
            saveMeta(list)
            appendAudit(
                providerId = providerId,
                keyLabel = target.label,
                maskedFingerprint = target.maskedFingerprint,
                eventType = VaultAuditEventType.PROMOTED,
                detail = "Promoted standby credential to Active"
            )
        }
    }

    fun revokeCredential(providerId: String, keyId: String) {
        synchronized(lock) {
            val list = loadMeta().toMutableList()
            val idx = list.indexOfFirst { it.id == keyId && it.providerId == providerId }
            if (idx < 0) return@synchronized
            val target = list[idx]
            prefs.edit().remove("vault_secret_${target.id}").apply()
            list[idx] = target.copy(status = KeySlotStatus.REVOKED, lastErrorRedacted = "Revoked and wiped")

            if (target.status == KeySlotStatus.ACTIVE) {
                val replacementIdx = list.indexOfFirst {
                    it.providerId == providerId && it.id != keyId && it.status == KeySlotStatus.STANDBY
                }
                if (replacementIdx >= 0) {
                    val rep = list[replacementIdx]
                    list[replacementIdx] = rep.copy(status = KeySlotStatus.ACTIVE)
                    val repSecret = readSecretForSlot(rep.id)
                    if (repSecret.isNotBlank()) {
                        prefs.edit().putString("api_key_$providerId", encryptFallbackAware(repSecret)).apply()
                    }
                } else {
                    prefs.edit().remove("api_key_$providerId").apply()
                }
            }
            saveMeta(list)
            appendAudit(
                providerId = providerId,
                keyLabel = target.label,
                maskedFingerprint = target.maskedFingerprint,
                eventType = VaultAuditEventType.REVOKED,
                detail = "Secret permanently wiped from encrypted storage"
            )
        }
    }

    fun updateCredentialQuota(keyId: String, monthlyQuota: Long) {
        synchronized(lock) {
            val list = loadMeta().toMutableList()
            val idx = list.indexOfFirst { it.id == keyId }
            if (idx < 0) return@synchronized
            val target = list[idx]
            val safeQuota = monthlyQuota.coerceAtLeast(0L)
            list[idx] = target.copy(monthlyTokenQuota = safeQuota)
            saveMeta(list)
            appendAudit(
                providerId = target.providerId,
                keyLabel = target.label,
                maskedFingerprint = target.maskedFingerprint,
                eventType = VaultAuditEventType.QUOTA_UPDATED,
                detail = if (safeQuota == 0L) "Set quota to unlimited" else "Set quota to $safeQuota tokens"
            )
        }
    }

    fun getSecretBySlotId(keyId: String): String = synchronized(lock) {
        readSecretForSlot(keyId)
    }

    fun updateCredentialSecret(providerId: String, keyId: String, newApiKey: String): Boolean = synchronized(lock) {
        val clean = newApiKey.trim()
        require(clean.isNotBlank()) { "API key cannot be blank." }
        val list = loadMeta().toMutableList()
        val idx = list.indexOfFirst { it.id == keyId && it.providerId == providerId }
        if (idx < 0) return@synchronized false
        val current = list[idx]
        if (current.status == KeySlotStatus.REVOKED) return@synchronized false
        storeSecretForSlot(current.id, clean)
        val fp = VaultLogic.maskApiKey(clean)
        list[idx] = current.copy(
            maskedFingerprint = fp,
            lastRotatedAtMs = System.currentTimeMillis(),
            lastErrorRedacted = null
        )
        if (current.status == KeySlotStatus.ACTIVE) {
            prefs.edit().putString("api_key_$providerId", encryptFallbackAware(clean)).apply()
        }
        saveMeta(list)
        appendAudit(
            providerId = providerId,
            keyLabel = current.label,
            maskedFingerprint = fp,
            eventType = VaultAuditEventType.ROTATED,
            detail = "Updated encrypted credential value"
        )
        true
    }

    fun verifyKeystoreIntegrity(): Pair<Boolean, String> = synchronized(lock) {
        runCatching {
            val probe = "vault-probe-${System.nanoTime()}"
            val sealed = encryptFallbackAware(probe)
            if (!sealed.startsWith("ENC1:")) {
                return@runCatching false to "Device Keystore unavailable; using app-private EncryptedSharedPreferences"
            }
            val unsealed = decryptFallbackAware(sealed)
            if (unsealed == probe) {
                true to "AndroidKeyStore AES-256-GCM Seal Verified"
            } else {
                false to "Keystore round-trip mismatch"
            }
        }.getOrElse { err ->
            false to "Keystore probe error: ${err.message ?: "unknown"}"
        }
    }

    fun resolveActiveApiKey(providerId: String, advanceRotation: Boolean = false): Pair<String?, String> =
        synchronized(lock) {
            ensureLegacyMigrated(providerId)
            resolveActiveApiKeyLocked(providerId, advanceRotation)
        }

    private fun resolveActiveApiKeyLocked(providerId: String, advanceRotation: Boolean): Pair<String?, String> {
        val slots = loadMeta().filter { it.providerId == providerId }
        if (slots.isEmpty()) {
            val legacy = prefs.getString("api_key_$providerId", null) ?: return null to ""
            return null to decryptFallbackAware(legacy)
        }
        val policy = getRotationPolicy(providerId)
        val cursor = prefs.getInt("vault_cursor_$providerId", 0)
        val selectedId = VaultLogic.selectNextKeyId(slots, policy, cursor) ?: return null to ""
        if (advanceRotation && policy == KeyRotationPolicy.ROUND_ROBIN) {
            prefs.edit().putInt("vault_cursor_$providerId", cursor + 1).apply()
        }
        val secret = readSecretForSlot(selectedId)
        return selectedId to secret
    }

    fun recordHealthPing(
        providerId: String,
        keyId: String?,
        success: Boolean,
        latencyMs: Long,
        httpStatus: Int?,
        errorMessage: String?
    ) {
        synchronized(lock) {
            ensureLegacyMigrated(providerId)
            val now = System.currentTimeMillis()
            val list = loadMeta().toMutableList()
            val idx = when {
                keyId != null -> list.indexOfFirst { it.id == keyId }
                else -> list.indexOfFirst { it.providerId == providerId && it.status == KeySlotStatus.ACTIVE }
                    .takeIf { it >= 0 }
                    ?: list.indexOfFirst { it.providerId == providerId && it.status != KeySlotStatus.REVOKED }
            }
            if (idx < 0) return@synchronized
            val item = list[idx]
            val rawSecret = readSecretForSlot(item.id)
            val safeErr = errorMessage?.let { VaultLogic.redactSecret(it, rawSecret) }?.take(180)
            val sample = VaultHealthSample(
                timestampMs = now,
                latencyMs = latencyMs.coerceAtLeast(0L),
                success = success,
                httpStatus = httpStatus
            )
            val nextStatus = when {
                httpStatus == 429 -> KeySlotStatus.RATE_LIMITED
                success && item.status == KeySlotStatus.RATE_LIMITED -> KeySlotStatus.STANDBY
                else -> item.status
            }
            list[idx] = item.copy(
                status = nextStatus,
                lastCheckedAtMs = now,
                requestCount = item.requestCount + 1,
                errorCount = item.errorCount + if (success) 0 else 1,
                healthHistory = VaultLogic.appendHealthSample(item.healthHistory, sample),
                lastErrorRedacted = if (success) null else safeErr
            )
            saveMeta(list)
            appendAudit(
                providerId = providerId,
                keyLabel = item.label,
                maskedFingerprint = item.maskedFingerprint,
                eventType = if (success) VaultAuditEventType.PING_OK else VaultAuditEventType.PING_FAIL,
                detail = if (success) "${latencyMs}ms (HTTP ${httpStatus ?: 200})" else (safeErr ?: "HTTP ${httpStatus ?: "error"}")
            )
        }
    }

    fun recordTokenUsage(providerId: String, keyId: String?, tokens: Long) {
        synchronized(lock) {
            if (tokens <= 0L) return@synchronized
            ensureLegacyMigrated(providerId)
            val list = loadMeta().toMutableList()
            val idx = when {
                keyId != null -> list.indexOfFirst { it.id == keyId }
                else -> list.indexOfFirst { it.providerId == providerId && it.status == KeySlotStatus.ACTIVE }
            }
            if (idx < 0) return@synchronized
            val item = list[idx]
            list[idx] = item.copy(
                tokensUsed = item.tokensUsed + tokens,
                requestCount = item.requestCount + 1,
                lastUsedAtMs = System.currentTimeMillis(),
                quotaBuckets = VaultLogic.appendQuotaBucket(item.quotaBuckets, tokens)
            )
            saveMeta(list)
        }
    }

    private fun ensureLegacyMigrated(providerId: String) {
        val hasAny = loadMeta().any { it.providerId == providerId }
        if (hasAny) return
        val raw = prefs.getString("api_key_$providerId", null) ?: return
        val plain = decryptFallbackAware(raw)
        if (plain.isBlank()) return
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val slot = VaultCredentialMeta(
            id = id,
            providerId = providerId,
            label = "Primary Key",
            maskedFingerprint = VaultLogic.maskApiKey(plain),
            status = KeySlotStatus.ACTIVE,
            createdAtMs = now,
            lastRotatedAtMs = now
        )
        storeSecretForSlot(id, plain)
        saveMeta(loadMeta() + slot)
    }

    private fun storeSecretForSlot(slotId: String, plain: String) {
        prefs.edit().putString("vault_secret_$slotId", encryptFallbackAware(plain)).apply()
    }

    private fun readSecretForSlot(slotId: String): String {
        val raw = prefs.getString("vault_secret_$slotId", null) ?: return ""
        return decryptFallbackAware(raw)
    }

    private fun loadMeta(): List<VaultCredentialMeta> {
        val raw = prefs.getString("vault_meta_json", null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<VaultCredentialMeta>>(raw) }.getOrDefault(emptyList())
    }

    private fun saveMeta(items: List<VaultCredentialMeta>) {
        prefs.edit().putString("vault_meta_json", json.encodeToString(items)).apply()
    }

    private fun loadAudit(): List<VaultAuditEntry> {
        val raw = prefs.getString("vault_audit_json", null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<VaultAuditEntry>>(raw) }.getOrDefault(emptyList())
    }

    private fun appendAudit(
        providerId: String,
        keyLabel: String,
        maskedFingerprint: String,
        eventType: VaultAuditEventType,
        detail: String
    ) {
        val entry = VaultAuditEntry(
            id = UUID.randomUUID().toString(),
            timestampMs = System.currentTimeMillis(),
            providerId = providerId,
            keyLabel = keyLabel,
            maskedFingerprint = maskedFingerprint,
            eventType = eventType,
            detail = detail.take(160)
        )
        val updated = (listOf(entry) + loadAudit()).take(VaultLogic.MAX_AUDIT_ENTRIES)
        prefs.edit().putString("vault_audit_json", json.encodeToString(updated)).apply()
    }

    private fun encryptFallbackAware(plain: String): String {
        return runCatching {
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            "ENC1:" + Base64.encodeToString(iv + encrypted, Base64.NO_WRAP)
        }.getOrDefault(plain)
    }

    private fun decryptFallbackAware(stored: String): String {
        if (!stored.startsWith("ENC1:")) return stored
        return runCatching {
            val raw = Base64.decode(stored.removePrefix("ENC1:"), Base64.NO_WRAP)
            val iv = raw.copyOfRange(0, 12)
            val ct = raw.copyOfRange(12, raw.size)
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(keyStoreAlias, null) as? SecretKey)?.let { return it }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyStoreAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }
}
