package com.venomai.free.data.chat

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class TranscriptChatModelConfig(
    val primaryModel: String = "gemini-2.5-flash",
    val fallbackEnabled: Boolean = true,
    val fallbackModels: List<String> = listOf(
        "gemini-2.5-flash-lite",
        "gemini-3.5-flash-lite",
        "gemini-2.5-pro"
    )
) {
    fun effectivePrimaryModel(): String =
        primaryModel.trim().removePrefix("models/").ifBlank { "gemini-2.5-flash" }

    fun effectiveFallbacks(): List<String> = if (!fallbackEnabled) {
        emptyList()
    } else {
        fallbackModels
            .map { it.trim().removePrefix("models/") }
            .filter { it.isNotBlank() && it != "gemini-2.0-flash" && it != "gemini-2.0-flash-lite" }
            .distinct()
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
        // Auto-migrate away from retired Gemini 2.0 Flash / Lite models if ever stored
        val cleanPrimary = parsed.effectivePrimaryModel().let {
            if (it == "gemini-2.0-flash" || it == "gemini-2.0-flash-lite") "gemini-2.5-flash" else it
        }
        return parsed.copy(
            primaryModel = cleanPrimary,
            fallbackModels = parsed.effectiveFallbacks().ifEmpty {
                listOf("gemini-2.5-flash-lite", "gemini-3.5-flash-lite", "gemini-2.5-pro")
            }
        )
    }

    fun save(config: TranscriptChatModelConfig) {
        runCatching {
            prefs.edit().putString(KEY_CONFIG, json.encodeToString(config)).commit()
        }
    }
}
