package com.venomai.free.data.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.venomai.free.BuildConfig
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.VenomSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class SecurePreferences(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val encryptedPrefs: SharedPreferences = createSecurePrefs(appContext)
    private val configPrefs: SharedPreferences =
        appContext.getSharedPreferences(CONFIG_PREFS_NAME, Context.MODE_PRIVATE)
    private val transcriptFile = File(appContext.filesDir, "venom_transcripts.json")

    private fun createSecurePrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                SECURE_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            // Safe fallback on OEM devices with broken Keystore implementations
            context.getSharedPreferences(SECURE_PREFS_FALLBACK, Context.MODE_PRIVATE)
        }
    }

    fun loadSettings(): VenomSettings {
        val apiKey = encryptedPrefs.getString(KEY_API_KEY, "") ?: ""
        val modelId = configPrefs.getString(KEY_MODEL_ID, BuildConfig.DEFAULT_LIVE_MODEL)
            ?: BuildConfig.DEFAULT_LIVE_MODEL
        val voiceName = configPrefs.getString(KEY_VOICE_NAME, "Fenrir") ?: "Fenrir"
        val languageCode = configPrefs.getString(KEY_LANGUAGE_CODE, "en-US") ?: "en-US"
        val systemInstruction = configPrefs.getString(
            KEY_SYSTEM_INSTRUCTION,
            VenomSettings.DEFAULT_SYSTEM_INSTRUCTION
        ) ?: VenomSettings.DEFAULT_SYSTEM_INSTRUCTION
        val bargeIn = configPrefs.getBoolean(KEY_BARGE_IN, true)

        return VenomSettings(
            apiKey = apiKey.trim(),
            modelId = modelId,
            voiceName = voiceName,
            languageCode = languageCode,
            systemInstruction = systemInstruction,
            bargeInEnabled = bargeIn
        )
    }

    fun saveApiKey(apiKey: String) {
        encryptedPrefs.edit().putString(KEY_API_KEY, apiKey.trim()).apply()
    }

    fun saveSettings(settings: VenomSettings) {
        encryptedPrefs.edit().putString(KEY_API_KEY, settings.apiKey.trim()).apply()
        configPrefs.edit()
            .putString(KEY_MODEL_ID, settings.modelId)
            .putString(KEY_VOICE_NAME, settings.voiceName)
            .putString(KEY_LANGUAGE_CODE, settings.languageCode)
            .putString(KEY_SYSTEM_INSTRUCTION, settings.systemInstruction)
            .putBoolean(KEY_BARGE_IN, settings.bargeInEnabled)
            .apply()
    }

    fun clearAll() {
        encryptedPrefs.edit().clear().apply()
        configPrefs.edit().clear().apply()
        if (transcriptFile.exists()) {
            transcriptFile.delete()
        }
    }

    fun loadTranscripts(): List<TranscriptMessage> {
        return try {
            if (!transcriptFile.exists()) return emptyList()
            val raw = transcriptFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList() else json.decodeFromString(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveTranscripts(messages: List<TranscriptMessage>) {
        try {
            val trimmed = if (messages.size > MAX_STORED_MESSAGES) {
                messages.takeLast(MAX_STORED_MESSAGES)
            } else {
                messages
            }
            transcriptFile.writeText(json.encodeToString(trimmed), Charsets.UTF_8)
        } catch (_: Exception) {
            // Non-fatal persistence failure
        }
    }

    fun clearTranscripts() {
        try {
            if (transcriptFile.exists()) transcriptFile.delete()
        } catch (_: Exception) {
            // Ignore
        }
    }

    companion object {
        private const val SECURE_PREFS_NAME = "venom_ai_secure_vault"
        private const val SECURE_PREFS_FALLBACK = "venom_ai_secure_vault_fb"
        private const val CONFIG_PREFS_NAME = "venom_ai_config"

        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_MODEL_ID = "gemini_live_model_id"
        private const val KEY_VOICE_NAME = "gemini_live_voice"
        private const val KEY_LANGUAGE_CODE = "gemini_live_locale"
        private const val KEY_SYSTEM_INSTRUCTION = "gemini_system_instruction"
        private const val KEY_BARGE_IN = "gemini_barge_in"

        private const val MAX_STORED_MESSAGES = 250
    }
}
