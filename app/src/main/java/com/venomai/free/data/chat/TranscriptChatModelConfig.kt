package com.venomai.free.data.chat

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class TranscriptChatModelConfig(
    val primaryModel: String = "",
    val fallbackEnabled: Boolean = true,
    val fallbackModels: List<String> = emptyList()
) {
    fun effectivePrimaryModel(): String =
        primaryModel.trim().removePrefix("models/").takeUnless { isRetiredChatModel(it) }.orEmpty()

    fun effectiveFallbacks(): List<String> = if (!fallbackEnabled) {
        emptyList()
    } else {
        fallbackModels
            .map { it.trim().removePrefix("models/") }
            .filter { it.isNotBlank() && !isRetiredChatModel(it) }
            .distinct()
    }

    companion object {
        val RETIRED_CHAT_MODELS = setOf(
            "gemini-2.0-flash",
            "gemini-2.0-flash-lite",
            "gemini-2.5-pro",
            "gemini-2.5-pro-preview-03-25",
            "gemini-2.5-pro-preview-05-06",
            "gemini-2.5-pro-preview-06-05"
        )

        fun isRetiredChatModel(modelId: String): Boolean {
            val clean = modelId.trim().removePrefix("models/").lowercase()
            return clean in RETIRED_CHAT_MODELS ||
                clean.startsWith("gemini-2.0-flash") ||
                clean == "gemini-2.5-pro"
        }
    }
}

class TranscriptChatModelStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("venom_transcript_chat_model_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    companion object {
        private const val KEY_CONFIG = "transcript_chat_model_config_json"
    }

    fun load(): TranscriptChatModelConfig {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return TranscriptChatModelConfig()
        val parsed = runCatching { json.decodeFromString<TranscriptChatModelConfig>(raw) }
            .getOrDefault(TranscriptChatModelConfig())
        // Auto-migrate away from retired/404 models so live model discovery takes over cleanly
        val cleanPrimary = parsed.effectivePrimaryModel()
        val cleanFallbacks = parsed.effectiveFallbacks()
        return parsed.copy(
            primaryModel = cleanPrimary,
            fallbackModels = cleanFallbacks
        )
    }

    fun save(config: TranscriptChatModelConfig) {
        runCatching {
            prefs.edit().putString(KEY_CONFIG, json.encodeToString(config)).commit()
        }
    }
}
