package com.example.core.storage

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keystore-backed encrypted vault for API keys, secret headers, and imported CA certificates.
 * Never writes secrets to Room or logs.
 */
class SecretVault(context: Context) {

    private val prefs: SharedPreferences = createEncryptedPrefs(context)
    private val keyStoreAlias = "anvil_vault_aes_key_v1"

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

    fun setApiKey(providerId: String, apiKey: String) {
        if (apiKey.isBlank()) {
            prefs.edit().remove("api_key_$providerId").apply()
        } else {
            prefs.edit().putString("api_key_$providerId", encryptFallbackAware(apiKey)).apply()
        }
    }

    fun getApiKey(providerId: String): String {
        val raw = prefs.getString("api_key_$providerId", null) ?: return ""
        return decryptFallbackAware(raw)
    }

    fun hasApiKey(providerId: String): Boolean = !prefs.getString("api_key_$providerId", null).isNullOrBlank()

    fun deleteProviderSecrets(providerId: String) {
        prefs.edit()
            .remove("api_key_$providerId")
            .remove("ca_cert_$providerId")
            .apply()
    }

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
