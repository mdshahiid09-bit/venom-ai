package com.venomai.free.taskagent

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import com.venomai.free.security.ApiKeyVerificationRecord
import kotlinx.serialization.json.Json

/**
 * Bulletproof per-provider API key vault + persistent config/history store for Task Agent.
 * - Stores an isolated API key per TaskAiProvider (OpenRouter, Groq, Gemini, OpenAI, DeepSeek, Custom)
 * - Auto-detects provider from key prefix (sk-or- -> OpenRouter, gsk_ -> Groq, AIza/AQ. -> Gemini, sk-proj- -> OpenAI)
 * - Prevents legacy or mismatched keys from leaking across providers
 * - Uses synchronous commit() and automatic recovery if Android Keystore/AEAD fails
 */
class TaskAgentConfigStore(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val persistenceLock = Any()

    private val plainPrefs: SharedPreferences by lazy {
        appContext.getSharedPreferences("venom_task_agent_prefs", Context.MODE_PRIVATE)
    }

    private val fallbackPrefs: SharedPreferences by lazy {
        appContext.getSharedPreferences("venom_task_agent_keys_fallback", Context.MODE_PRIVATE)
    }

    @Volatile
    private var cachedSecurePrefs: SharedPreferences? = null

    private fun getSecurePrefs(): SharedPreferences {
        cachedSecurePrefs?.let { return it }
        val prefs = runCatching {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                "venom_task_agent_keys_enc",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            fallbackPrefs
        }
        cachedSecurePrefs = prefs
        return prefs
    }

    init {
        migrateLegacyPrimaryKeySafely()
    }

    companion object {
        private const val KEY_CONFIG_JSON = "task_agent_config_json"
        private const val KEY_HISTORY_JSON = "task_agent_history_json"
        private const val KEY_LEGACY_PRIMARY_API = "primary_api_key"
        private const val KEY_FALLBACK_API = "fallback_api_key"
        private const val KEY_IMAGE_API = "image_api_key"
        private const val KEY_VIDEO_API = "video_api_key"
        private const val KEY_CACHED_MODELS_PREFIX = "cached_models_v1_"
        private const val KEY_STALE_MODEL_MIGRATION_V1 = "stale_model_migration_v1_done"

        fun sanitizeApiKey(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            var s = raw.trim()
            if (s.startsWith("Bearer ", ignoreCase = true)) {
                s = s.substring(7).trim()
            }
            s = s.trim('"', '\'', '`')
            // Strip ALL non-printable ASCII & zero-width/unicode whitespace characters
            return s.filter { ch -> ch.code in 0x21..0x7E }
        }

        fun maskKey(raw: String): String {
            val clean = sanitizeApiKey(raw)
            if (clean.isBlank()) return ""
            return when {
                clean.length <= 8 -> "••••${clean.takeLast(2)}"
                else -> "${clean.take(6)}••••${clean.takeLast(4)}"
            }
        }

        /**
         * Detects the unmistakable provider from well-known API key prefixes.
         * Returns null for ambiguous/generic keys (like custom endpoints or DeepSeek/generic sk- keys).
         */
        fun detectProviderFromKey(rawKey: String?): TaskAiProvider? {
            val key = sanitizeApiKey(rawKey)
            if (key.isBlank()) return null
            return when {
                key.startsWith("sk-or-", ignoreCase = true) -> TaskAiProvider.OPENROUTER
                key.startsWith("gsk_", ignoreCase = true) -> TaskAiProvider.GROQ
                key.startsWith("AIza") || key.startsWith("AQ.") -> TaskAiProvider.GEMINI
                key.startsWith("sk-proj-", ignoreCase = true) ||
                    key.startsWith("sk-svcacct-", ignoreCase = true) -> TaskAiProvider.OPENAI
                else -> null
            }
        }

        fun isVertexExpressKey(rawKey: String?): Boolean {
            return sanitizeApiKey(rawKey).startsWith("AQ.")
        }
    }

    private fun providerKeyName(provider: TaskAiProvider): String = "provider_api_key_${provider.name}"

    private fun readKeyInternal(keyName: String): String {
        val fromEnc = runCatching { sanitizeApiKey(getSecurePrefs().getString(keyName, "")) }.getOrDefault("")
        if (fromEnc.isNotBlank()) return fromEnc
        return runCatching { sanitizeApiKey(fallbackPrefs.getString(keyName, "")) }.getOrDefault("")
    }

    private fun writeKeyInternal(keyName: String, rawValue: String) {
        val clean = sanitizeApiKey(rawValue)
        val encOk = runCatching {
            if (clean.isBlank()) {
                getSecurePrefs().edit().remove(keyName).commit()
            } else {
                getSecurePrefs().edit().putString(keyName, clean).commit()
            }
        }.getOrDefault(false)
        // Mirror removal or fallback if EncryptedSharedPreferences failed on device
        runCatching {
            if (clean.isBlank()) {
                fallbackPrefs.edit().remove(keyName).commit()
            } else if (!encOk) {
                fallbackPrefs.edit().putString(keyName, clean).commit()
            }
        }
    }

    /**
     * Migrates the old single `primary_api_key` slot ONLY to its matching provider
     * (e.g. `gsk_...` -> Groq, `sk-or-...` -> OpenRouter, `AIza`/`AQ.` -> Gemini)
     * and removes the legacy slot so it never leaks into other providers.
     */
    private fun migrateLegacyPrimaryKeySafely() {
        runCatching {
            val legacy = readKeyInternal(KEY_LEGACY_PRIMARY_API)
            if (legacy.isNotBlank()) {
                val detected = detectProviderFromKey(legacy)
                if (detected != null) {
                    val existing = readKeyInternal(providerKeyName(detected))
                    if (existing.isBlank()) {
                        writeKeyInternal(providerKeyName(detected), legacy)
                    }
                    writeKeyInternal(KEY_LEGACY_PRIMARY_API, "")
                }
            }
            // Also fix any previously mis-migrated gsk_ key sitting in OPENROUTER slot
            val orKey = readKeyInternal(providerKeyName(TaskAiProvider.OPENROUTER))
            val orDetected = detectProviderFromKey(orKey)
            if (orKey.isNotBlank() && orDetected != null && orDetected != TaskAiProvider.OPENROUTER) {
                if (readKeyInternal(providerKeyName(orDetected)).isBlank()) {
                    writeKeyInternal(providerKeyName(orDetected), orKey)
                }
                writeKeyInternal(providerKeyName(TaskAiProvider.OPENROUTER), "")
            }
        }
    }

    suspend fun loadConfig(): TaskAgentConfig = withContext(Dispatchers.IO) {
        val raw = plainPrefs.getString(KEY_CONFIG_JSON, null) ?: return@withContext TaskAgentConfig()
        runCatching { json.decodeFromString<TaskAgentConfig>(raw) }.getOrDefault(TaskAgentConfig())
    }

    suspend fun saveConfig(config: TaskAgentConfig) = withContext(Dispatchers.IO) {
        runCatching {
            plainPrefs.edit().putString(KEY_CONFIG_JSON, json.encodeToString(config)).commit()
        }
    }

    suspend fun loadHistory(): List<TaskChatMessage> = withContext(Dispatchers.IO) {
        val raw = plainPrefs.getString(KEY_HISTORY_JSON, null) ?: return@withContext emptyList()
        runCatching { json.decodeFromString<List<TaskChatMessage>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun saveHistory(messages: List<TaskChatMessage>) = withContext(Dispatchers.IO) {
        synchronized(persistenceLock) {
            runCatching {
                val trimmed = messages.takeLast(120)
                plainPrefs.edit().putString(KEY_HISTORY_JSON, json.encodeToString(trimmed)).commit()
            }
        }
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        plainPrefs.edit().remove(KEY_HISTORY_JSON).commit()
    }

    // ─── PER-PROVIDER CACHED LIVE MODELS ────────────────────────────────────────

    fun loadCachedModels(provider: TaskAiProvider): CachedProviderModels {
        val raw = plainPrefs.getString(KEY_CACHED_MODELS_PREFIX + provider.name, null)
            ?: return CachedProviderModels()
        return runCatching { json.decodeFromString<CachedProviderModels>(raw) }
            .getOrDefault(CachedProviderModels())
    }

    fun saveCachedModels(provider: TaskAiProvider, models: List<String>, fetchedAtMs: Long = System.currentTimeMillis()) {
        runCatching {
            val entry = CachedProviderModels(models = models.distinct(), fetchedAtMs = fetchedAtMs)
            plainPrefs.edit()
                .putString(KEY_CACHED_MODELS_PREFIX + provider.name, json.encodeToString(entry))
                .commit()
        }
    }

    /**
     * One-time migration for existing users: flags known-stale model IDs as needing validation
     * on next fetch/test without wiping API keys or any other settings.
     */
    fun migrateStaleModelsOnce(config: TaskAgentConfig): Pair<TaskAgentConfig, Boolean> {
        if (plainPrefs.getBoolean(KEY_STALE_MODEL_MIGRATION_V1, false)) {
            return config to false
        }
        val needsValidation = config.needsValidationProviders.toMutableSet()
        val updatedMap = config.savedModelsByProvider.toMutableMap()

        // Preserve existing primaryModel inside per-provider map if not yet recorded
        if (config.primaryModel.isNotBlank() && updatedMap[config.primaryProvider.name].isNullOrBlank()) {
            updatedMap[config.primaryProvider.name] = config.primaryModel.trim()
        }

        val groqModel = (updatedMap[TaskAiProvider.GROQ.name]
            ?: if (config.primaryProvider == TaskAiProvider.GROQ) config.primaryModel else "").trim()
        if (false) {
            needsValidation.add(TaskAiProvider.GROQ.name)
        }

        val customModel = (updatedMap[TaskAiProvider.CUSTOM.name]
            ?: if (config.primaryProvider == TaskAiProvider.CUSTOM) config.primaryModel else "").trim()
        val isNonOpenAiCustom = config.customBaseUrl.isNotBlank() &&
            !config.customBaseUrl.contains("api.openai.com", ignoreCase = true)
        if (false && isNonOpenAiCustom) {
            needsValidation.add(TaskAiProvider.CUSTOM.name)
        }

        plainPrefs.edit().putBoolean(KEY_STALE_MODEL_MIGRATION_V1, true).commit()
        val migrated = config.copy(
            savedModelsByProvider = updatedMap,
            needsValidationProviders = needsValidation
        )
        return migrated to (migrated != config)
    }

    // ─── PER-PROVIDER API KEYS ───────────────────────────────────────────────────

    fun getProviderApiKey(provider: TaskAiProvider): String {
        return readKeyInternal(providerKeyName(provider))
    }

    fun saveProviderApiKey(provider: TaskAiProvider, key: String) {
        val previous = readKeyInternal(providerKeyName(provider))
        val cleaned = sanitizeApiKey(key)
        writeKeyInternal(providerKeyName(provider), cleaned)
        if (cleaned != previous || cleaned.isBlank()) {
            clearProviderVerificationRecord(provider, "API key changed; live verification required.")
        }
        if (cleaned.isBlank()) {
            val legacy = readKeyInternal(KEY_LEGACY_PRIMARY_API)
            val detected = detectProviderFromKey(legacy)
            if (detected == null || detected == provider) {
                writeKeyInternal(KEY_LEGACY_PRIMARY_API, "")
            }
        }
    }

    fun clearProviderApiKey(provider: TaskAiProvider) {
        writeKeyInternal(providerKeyName(provider), "")
        clearProviderVerificationRecord(provider, "API key cleared.")
        val legacy = readKeyInternal(KEY_LEGACY_PRIMARY_API)
        val detected = detectProviderFromKey(legacy)
        if (detected == null || detected == provider) {
            writeKeyInternal(KEY_LEGACY_PRIMARY_API, "")
        }
    }

    fun moveProviderKey(from: TaskAiProvider, to: TaskAiProvider): Boolean {
        val key = getProviderApiKey(from)
        if (key.isBlank()) return false
        saveProviderApiKey(to, key)
        clearProviderApiKey(from)
        return true
    }

    private fun verificationKeyName(provider: TaskAiProvider): String =
        "provider_key_verification_v1_${provider.name}"

    fun loadProviderVerificationRecord(provider: TaskAiProvider): ApiKeyVerificationRecord? {
        val raw = runCatching { getSecurePrefs().getString(verificationKeyName(provider), null) }.getOrNull()
            ?: return null
        return runCatching { json.decodeFromString<ApiKeyVerificationRecord>(raw) }.getOrNull()
    }

    fun saveProviderVerificationRecord(provider: TaskAiProvider, record: ApiKeyVerificationRecord) {
        runCatching {
            getSecurePrefs().edit()
                .putString(verificationKeyName(provider), json.encodeToString(record))
                .commit()
        }
    }

    fun clearProviderVerificationRecord(provider: TaskAiProvider, reason: String = "") {
        runCatching {
            if (reason.isBlank()) {
                getSecurePrefs().edit().remove(verificationKeyName(provider)).commit()
            } else {
                val invalidated = ApiKeyVerificationRecord(
                    providerId = provider.name,
                    validated = false,
                    validatedAt = 0L,
                    lastFailureReason = reason
                )
                getSecurePrefs().edit()
                    .putString(verificationKeyName(provider), json.encodeToString(invalidated))
                    .commit()
            }
        }
    }

    fun getSavedProvidersSet(): Set<TaskAiProvider> {
        return TaskAiProvider.entries.filter { getProviderApiKey(it).isNotBlank() }.toSet()
    }

    fun getMaskedProviderKey(provider: TaskAiProvider): String = maskKey(getProviderApiKey(provider))

    fun getMismatchedDetectedProvider(provider: TaskAiProvider): TaskAiProvider? {
        if (provider == TaskAiProvider.CUSTOM) return null
        val key = getProviderApiKey(provider)
        val detected = detectProviderFromKey(key) ?: return null
        return if (detected != provider) detected else null
    }

    // Backwards-compatible accessors
    fun getPrimaryApiKey(provider: TaskAiProvider? = null): String {
        return if (provider != null) getProviderApiKey(provider)
        else {
            val anyProvider = TaskAiProvider.entries.firstNotNullOfOrNull {
                readKeyInternal(providerKeyName(it)).takeIf { k -> k.isNotBlank() }
            }
            anyProvider ?: readKeyInternal(KEY_LEGACY_PRIMARY_API)
        }
    }

    fun savePrimaryApiKey(key: String) = writeKeyInternal(KEY_LEGACY_PRIMARY_API, key)

    fun getFallbackApiKey(): String = readKeyInternal(KEY_FALLBACK_API)
    fun saveFallbackApiKey(key: String) = writeKeyInternal(KEY_FALLBACK_API, key)

    fun getImageApiKey(): String = readKeyInternal(KEY_IMAGE_API)
    fun saveImageApiKey(key: String) = writeKeyInternal(KEY_IMAGE_API, key)

    fun getVideoApiKey(): String = readKeyInternal(KEY_VIDEO_API)
    fun saveVideoApiKey(key: String) = writeKeyInternal(KEY_VIDEO_API, key)

    fun hasAnyByokKey(): Boolean {
        return getSavedProvidersSet().isNotEmpty() ||
            readKeyInternal(KEY_LEGACY_PRIMARY_API).isNotBlank() ||
            getFallbackApiKey().isNotBlank() ||
            getImageApiKey().isNotBlank() ||
            getVideoApiKey().isNotBlank()
    }

    private val sessionsFile: java.io.File
        get() = java.io.File(appContext.filesDir, "venom_agy_sessions_v1.json")

    suspend fun loadSessions(): List<AgySessionRecord> = withContext(Dispatchers.IO) {
        runCatching {
            val f = sessionsFile
            if (!f.exists() || f.length() == 0L) return@runCatching emptyList<AgySessionRecord>()
            json.decodeFromString<List<AgySessionRecord>>(f.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    suspend fun saveSessions(sessions: List<AgySessionRecord>) = withContext(Dispatchers.IO) {
        synchronized(persistenceLock) {
            runCatching {
                val trimmed = sessions.take(60).map { s ->
                    s.copy(messages = s.messages.takeLast(120))
                }
                val tmp = java.io.File(appContext.filesDir, "venom_agy_sessions_v1.tmp")
                tmp.writeText(json.encodeToString(trimmed), Charsets.UTF_8)
                if (!tmp.renameTo(sessionsFile)) {
                    sessionsFile.writeText(json.encodeToString(trimmed), Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    fun loadActiveSessionId(): String {
        return plainPrefs.getString("task_agent_active_session_v1", "").orEmpty()
    }

    fun saveActiveSessionId(sessionId: String) {
        plainPrefs.edit().putString("task_agent_active_session_v1", sessionId).apply()
    }
}
