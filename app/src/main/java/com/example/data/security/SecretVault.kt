package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AiProviderType
import com.example.data.model.CustomRouterConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.routerDataStore by preferencesDataStore(name = "abhi_router_config")

/**
 * Hardware-backed Android Keystore AES-256-GCM secret vault.
 * Secret API keys are encrypted locally on-device and never stored in Firestore or exported ZIPs.
 */
class SecretVault(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val buffer = ByteBuffer.allocate(4 + iv.size + ciphertext.size)
        buffer.putInt(iv.size)
        buffer.put(iv)
        buffer.put(ciphertext)
        return Base64.encodeToString(buffer.array(), Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String? {
        return try {
            val raw = Base64.decode(encoded, Base64.NO_WRAP)
            val buffer = ByteBuffer.wrap(raw)
            val ivLength = buffer.int
            if (ivLength !in 12..16 || ivLength > buffer.remaining()) return null
            val iv = ByteArray(ivLength)
            buffer.get(iv)
            val ciphertext = ByteArray(buffer.remaining())
            buffer.get(ciphertext)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to decrypt stored secret entry", e)
            null
        }
    }

    private fun storageKey(scope: String, keyName: String): String =
        "${scope.trim()}::${keyName.trim().uppercase()}"

    fun saveSecret(scope: String, keyName: String, value: String): Boolean {
        val clean = value.trim()
        if (clean.isEmpty()) return false
        return try {
            val encrypted = encrypt(clean)
            prefs.edit().putString(storageKey(scope, keyName), encrypted).commit()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to encrypt secret for key=$keyName", e)
            false
        }
    }

    fun getSecret(scope: String, keyName: String): String? {
        val encoded = prefs.getString(storageKey(scope, keyName), null) ?: return null
        return decrypt(encoded)
    }

    fun hasSecret(scope: String, keyName: String): Boolean =
        prefs.contains(storageKey(scope, keyName))

    fun removeSecret(scope: String, keyName: String) {
        prefs.edit().remove(storageKey(scope, keyName)).commit()
    }

    fun removeAllForScope(scope: String) {
        val prefix = "${scope.trim()}::"
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        editor.commit()
    }

    fun getConfiguredKeyNames(scope: String): Set<String> {
        val prefix = "${scope.trim()}::"
        return prefs.all.keys
            .filter { it.startsWith(prefix) }
            .map { it.removePrefix(prefix) }
            .toSet()
    }

    /**
     * Returns decrypted values scoped to a project solely for in-memory ZIP redaction scanning.
     * Never expose or log these values.
     */
    fun getValuesForRedaction(scope: String): List<String> {
        val prefix = "${scope.trim()}::"
        return prefs.all.entries
            .filter { it.key.startsWith(prefix) }
            .mapNotNull { (_, value) -> (value as? String)?.let(::decrypt) }
            .filter { it.length >= 8 }
    }

    companion object {
        private const val TAG = "SecretVault"
        private const val PREFS_NAME = "abhi_encrypted_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "abhi_ai_builder_vault_aes256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val ROUTER_SCOPE = "__custom_router__"
        const val ROUTER_API_KEY_NAME = "CUSTOM_ROUTER_API_KEY"
        const val OPENROUTER_API_KEY_NAME = "OPENROUTER_API_KEY"
    }
}

class RouterConfigStore(
    private val context: Context,
    private val vault: SecretVault
) {
    private val keyProvider = stringPreferencesKey("provider_type")
    private val keyGeminiModel = stringPreferencesKey("gemini_model_name")
    private val keyOpenRouterModel = stringPreferencesKey("openrouter_model_name")
    private val keyOpenRouterBaseUrl = stringPreferencesKey("openrouter_base_url")
    private val keyBaseUrl = stringPreferencesKey("base_url")
    private val keyAuthHeader = stringPreferencesKey("auth_header")
    private val keyAuthScheme = stringPreferencesKey("auth_scheme")
    private val keyModel = stringPreferencesKey("model_name")
    private val keyTimeout = intPreferencesKey("timeout_seconds")
    private val keyRetries = intPreferencesKey("max_retries")

    val configFlow: Flow<CustomRouterConfig> = context.applicationContext.routerDataStore.data.map { prefs ->
        val rawProvider = prefs[keyProvider]
        val provider = AiProviderType.entries.firstOrNull { it.name == rawProvider }
            ?: AiProviderType.FIREBASE_GEMINI
        val geminiModel = prefs[keyGeminiModel].orEmpty()
            .ifBlank { com.example.data.model.GeminiModelOption.HYDROGEN.modelId }
        val envOpenRouterConfigured = com.example.data.ai.OpenRouterEnvConfig.envApiKey.isNotBlank()
        CustomRouterConfig(
            providerType = provider,
            geminiModelName = geminiModel,
            openRouterModelName = prefs[keyOpenRouterModel].orEmpty(),
            openRouterBaseUrl = prefs[keyOpenRouterBaseUrl].orEmpty(),
            baseUrl = prefs[keyBaseUrl].orEmpty(),
            authHeaderName = prefs[keyAuthHeader].orEmpty().ifBlank { "Authorization" },
            authScheme = prefs[keyAuthScheme].orEmpty().ifBlank { "Bearer" },
            modelName = prefs[keyModel].orEmpty(),
            timeoutSeconds = (prefs[keyTimeout] ?: 45).coerceIn(10, 120),
            maxRetries = (prefs[keyRetries] ?: 1).coerceIn(0, 3),
            hasRouterKey = vault.hasSecret(SecretVault.ROUTER_SCOPE, SecretVault.ROUTER_API_KEY_NAME),
            hasOpenRouterKey = envOpenRouterConfigured || vault.hasSecret(SecretVault.ROUTER_SCOPE, SecretVault.OPENROUTER_API_KEY_NAME)
        )
    }

    suspend fun saveConfig(
        config: CustomRouterConfig,
        newApiKey: String?,
        newOpenRouterKey: String? = null
    ) {
        if (!newApiKey.isNullOrBlank()) {
            vault.saveSecret(SecretVault.ROUTER_SCOPE, SecretVault.ROUTER_API_KEY_NAME, newApiKey)
        }
        if (!newOpenRouterKey.isNullOrBlank()) {
            vault.saveSecret(SecretVault.ROUTER_SCOPE, SecretVault.OPENROUTER_API_KEY_NAME, newOpenRouterKey)
        }
        context.applicationContext.routerDataStore.edit { prefs ->
            prefs[keyProvider] = config.providerType.name
            prefs[keyGeminiModel] = config.geminiModelName.trim()
                .ifBlank { com.example.data.model.GeminiModelOption.HYDROGEN.modelId }
            prefs[keyOpenRouterModel] = config.openRouterModelName.trim()
            prefs[keyOpenRouterBaseUrl] = config.openRouterBaseUrl.trim()
            prefs[keyBaseUrl] = config.baseUrl.trim()
            prefs[keyAuthHeader] = config.authHeaderName.trim().ifBlank { "Authorization" }
            prefs[keyAuthScheme] = config.authScheme.trim()
            prefs[keyModel] = config.modelName.trim()
            prefs[keyTimeout] = config.timeoutSeconds.coerceIn(10, 120)
            prefs[keyRetries] = config.maxRetries.coerceIn(0, 3)
        }
    }

    fun clearRouterKey() {
        vault.removeSecret(SecretVault.ROUTER_SCOPE, SecretVault.ROUTER_API_KEY_NAME)
    }

    fun getRouterKey(): String? =
        vault.getSecret(SecretVault.ROUTER_SCOPE, SecretVault.ROUTER_API_KEY_NAME)

    fun clearOpenRouterKey() {
        vault.removeSecret(SecretVault.ROUTER_SCOPE, SecretVault.OPENROUTER_API_KEY_NAME)
    }

    fun getOpenRouterKey(): String? =
        vault.getSecret(SecretVault.ROUTER_SCOPE, SecretVault.OPENROUTER_API_KEY_NAME)
}

private val Context.multiAgentDataStore by preferencesDataStore(name = "abhi_multi_agent_config")

class MultiAgentConfigStore(private val context: Context) {
    private val keyGrounding = androidx.datastore.preferences.core.booleanPreferencesKey("enable_google_search")
    private val keyCompare = androidx.datastore.preferences.core.booleanPreferencesKey("enable_multi_compare")
    private val keyCompareIds = stringPreferencesKey("compare_model_ids")
    private val keyRoleOverrides = stringPreferencesKey("role_model_overrides")
    private val keyMaxCalls = intPreferencesKey("max_requests_per_run")
    private val keyAllowFilesBackup = androidx.datastore.preferences.core.booleanPreferencesKey("allow_files_backup")

    val settingsFlow: Flow<com.example.data.ai.MultiAgentSettings> =
        context.applicationContext.multiAgentDataStore.data.map { prefs ->
            val compareIds = prefs[keyCompareIds]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?.take(4)
                ?.takeIf { it.isNotEmpty() }
                ?: listOf("gemini-4-hydrogen", "openai/gpt-4o-mini")

            val overrides = prefs[keyRoleOverrides]
                ?.split(";")
                ?.mapNotNull { pair ->
                    val idx = pair.indexOf('=')
                    if (idx <= 0) return@mapNotNull null
                    val role = com.example.data.ai.SpecialistRole.entries
                        .firstOrNull { it.name == pair.substring(0, idx).trim() }
                        ?: return@mapNotNull null
                    val modelId = pair.substring(idx + 1).trim().takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    role to modelId
                }
                ?.toMap()
                ?: emptyMap()

            com.example.data.ai.MultiAgentSettings(
                enableGoogleSearchGrounding = prefs[keyGrounding] ?: true,
                enableMultiModelCompare = prefs[keyCompare] ?: false,
                compareModelIds = compareIds,
                roleModelOverrides = overrides,
                maxRequestsPerRun = (prefs[keyMaxCalls] ?: 12).coerceIn(4, 30),
                allowSendingFilesToBackupProviders = prefs[keyAllowFilesBackup] ?: false
            )
        }

    suspend fun saveSettings(settings: com.example.data.ai.MultiAgentSettings) {
        context.applicationContext.multiAgentDataStore.edit { prefs ->
            prefs[keyGrounding] = settings.enableGoogleSearchGrounding
            prefs[keyCompare] = settings.enableMultiModelCompare
            prefs[keyCompareIds] = settings.compareModelIds.distinct().take(4).joinToString(",")
            prefs[keyRoleOverrides] = settings.roleModelOverrides.entries
                .filter { it.value.isNotBlank() }
                .joinToString(";") { "${it.key.name}=${it.value.trim()}" }
            prefs[keyMaxCalls] = settings.maxRequestsPerRun.coerceIn(4, 30)
            prefs[keyAllowFilesBackup] = settings.allowSendingFilesToBackupProviders
        }
    }
}

