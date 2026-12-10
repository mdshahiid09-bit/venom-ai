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
 * Isolated persistent storage for Task Agent configuration, encrypted BYOK API keys,
 * and Task chat history. Zero coupling with existing SecureKeyStore or SettingsDataStore.
 */
class TaskAgentConfigStore(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val plainPrefs: SharedPreferences by lazy {
        appContext.getSharedPreferences("venom_task_agent_prefs", Context.MODE_PRIVATE)
    }

    private val securePrefs: SharedPreferences by lazy {
        runCatching {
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
            appContext.getSharedPreferences("venom_task_agent_keys_fallback", Context.MODE_PRIVATE)
        }
    }

    companion object {
        private const val KEY_CONFIG_JSON = "task_agent_config_json"
        private const val KEY_HISTORY_JSON = "task_agent_history_json"
        private const val KEY_PRIMARY_API = "primary_api_key"
        private const val KEY_FALLBACK_API = "fallback_api_key"
        private const val KEY_IMAGE_API = "image_api_key"
        private const val KEY_VIDEO_API = "video_api_key"
    }

    suspend fun loadConfig(): TaskAgentConfig = withContext(Dispatchers.IO) {
        val raw = plainPrefs.getString(KEY_CONFIG_JSON, null) ?: return@withContext TaskAgentConfig()
        runCatching { json.decodeFromString<TaskAgentConfig>(raw) }.getOrDefault(TaskAgentConfig())
    }

    suspend fun saveConfig(config: TaskAgentConfig) = withContext(Dispatchers.IO) {
        runCatching {
            plainPrefs.edit().putString(KEY_CONFIG_JSON, json.encodeToString(config)).apply()
        }
    }

    suspend fun loadHistory(): List<TaskChatMessage> = withContext(Dispatchers.IO) {
        val raw = plainPrefs.getString(KEY_HISTORY_JSON, null) ?: return@withContext emptyList()
        runCatching { json.decodeFromString<List<TaskChatMessage>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun saveHistory(messages: List<TaskChatMessage>) = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = messages.takeLast(80)
            plainPrefs.edit().putString(KEY_HISTORY_JSON, json.encodeToString(trimmed)).apply()
        }
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        plainPrefs.edit().remove(KEY_HISTORY_JSON).apply()
    }

    fun getPrimaryApiKey(): String = securePrefs.getString(KEY_PRIMARY_API, "")?.trim().orEmpty()
    fun savePrimaryApiKey(key: String) {
        securePrefs.edit().putString(KEY_PRIMARY_API, key.trim()).apply()
    }

    fun getFallbackApiKey(): String = securePrefs.getString(KEY_FALLBACK_API, "")?.trim().orEmpty()
    fun saveFallbackApiKey(key: String) {
        securePrefs.edit().putString(KEY_FALLBACK_API, key.trim()).apply()
    }

    fun getImageApiKey(): String = securePrefs.getString(KEY_IMAGE_API, "")?.trim().orEmpty()
    fun saveImageApiKey(key: String) {
        securePrefs.edit().putString(KEY_IMAGE_API, key.trim()).apply()
    }

    fun getVideoApiKey(): String = securePrefs.getString(KEY_VIDEO_API, "")?.trim().orEmpty()
    fun saveVideoApiKey(key: String) {
        securePrefs.edit().putString(KEY_VIDEO_API, key.trim()).apply()
    }

    fun hasAnyByokKey(): Boolean {
        return getPrimaryApiKey().isNotBlank() ||
            getFallbackApiKey().isNotBlank() ||
            getImageApiKey().isNotBlank() ||
            getVideoApiKey().isNotBlank()
    }
}
