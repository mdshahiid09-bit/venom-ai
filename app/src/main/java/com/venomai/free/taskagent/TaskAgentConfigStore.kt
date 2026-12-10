package com.venomai.free.taskagent

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Bulletproof per-provider API key vault + persistent config/history store for Task Agent.
 * - Stores an isolated API key per TaskAiProvider (OpenRouter, Groq, Gemini, OpenAI, DeepSeek, Custom)
 * - Strips invisible Unicode, whitespace, newlines, quotes, and duplicate "Bearer " prefixes
 * - Uses synchronous commit() and automatic recovery if Android Keystore/AEAD fails
 */
class TaskAgentConfigStore(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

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

    companion object {
        private const val KEY_CONFIG_JSON = "task_agent_config_json"
        private const val KEY_HISTORY_JSON = "task_agent_history_json"
        private const val KEY_LEGACY_PRIMARY_API = "primary_api_key"
        private const val KEY_FALLBACK_API = "fallback_api_key"
        private const val KEY_IMAGE_API = "image_api_key"
        private const val KEY_VIDEO_API = "video_api_key"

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
        runCatching {
            val trimmed = messages.takeLast(80)
            plainPrefs.edit().putString(KEY_HISTORY_JSON, json.encodeToString(trimmed)).commit()
        }
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        plainPrefs.edit().remove(KEY_HISTORY_JSON).commit()
    }

    // ─── PER-PROVIDER API KEYS ───────────────────────────────────────────────────

    fun getProviderApiKey(provider: TaskAiProvider): String {
        val specific = readKeyInternal(providerKeyName(provider))
        if (specific.isNotBlank()) return specific
        // Graceful one-time fallback to legacy single primary key slot if present
        return readKeyInternal(KEY_LEGACY_PRIMARY_API)
    }

    fun saveProviderApiKey(provider: TaskAiProvider, key: String) {
        writeKeyInternal(providerKeyName(provider), key)
        // Also clear legacy slot if user explicitly cleared this key
        if (sanitizeApiKey(key).isBlank()) {
            writeKeyInternal(KEY_LEGACY_PRIMARY_API, "")
        }
    }

    fun clearProviderApiKey(provider: TaskAiProvider) {
        writeKeyInternal(providerKeyName(provider), "")
        writeKeyInternal(KEY_LEGACY_PRIMARY_API, "")
    }

    fun getSavedProvidersSet(): Set<TaskAiProvider> {
        return TaskAiProvider.entries.filter { readKeyInternal(providerKeyName(it)).isNotBlank() }.toSet()
    }

    fun getMaskedProviderKey(provider: TaskAiProvider): String = maskKey(getProviderApiKey(provider))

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
}
