package com.venomai.free.imagegen

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class ImageGenerateTarget(
    val id: String,
    val displayName: String,
    val defaultPackage: String,
    val subtitle: String
) {
    CHATGPT(
        id = "chatgpt",
        displayName = "ChatGPT App",
        defaultPackage = "com.openai.chatgpt",
        subtitle = "Auto-generate in ChatGPT via Accessibility + live analyze"
    ),
    GEMINI(
        id = "gemini",
        displayName = "Gemini App",
        defaultPackage = "com.google.android.apps.bard",
        subtitle = "Auto-generate in Google Gemini app + live analyze"
    ),
    CUSTOM_APP(
        id = "custom_app",
        displayName = "Custom App",
        defaultPackage = "",
        subtitle = "Use any installed AI image app on your phone"
    ),
    TASKS_TAB(
        id = "tasks_tab",
        displayName = "Tasks Tab (In-App API)",
        defaultPackage = "",
        subtitle = "Generate directly inside Chat -> Tasks tab with preview & download"
    );

    companion object {
        fun fromId(raw: String?): ImageGenerateTarget? {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return when {
                clean.contains("chatgpt") || clean.contains("gpt") -> CHATGPT
                clean.contains("gemini") || clean.contains("bard") -> GEMINI
                clean.contains("custom") -> CUSTOM_APP
                clean.contains("task") || clean.contains("in_app") || clean.contains("api") -> TASKS_TAB
                else -> entries.firstOrNull { it.id == clean }
            }
        }
    }
}

@Serializable
data class ImageGenerateConfig(
    val activeTarget: ImageGenerateTarget = ImageGenerateTarget.CHATGPT,
    val customAppName: String = "",
    val customAppPackage: String = "",
    val askIdeasAndSuggestStyles: Boolean = true,
    val announceLiveProgress: Boolean = true,
    val autoAnalyzeAfterGenerate: Boolean = true,
    val smartFallbackToTasksTab: Boolean = true,
    val externalWaitSeconds: Int = 25
) {
    fun effectiveTargetLabel(): String = when (activeTarget) {
        ImageGenerateTarget.CUSTOM_APP -> customAppName.ifBlank { customAppPackage.ifBlank { "Custom App" } }
        else -> activeTarget.displayName
    }
}

data class ImageGenerateStatus(
    val isGenerating: Boolean = false,
    val statusText: String = "Idle",
    val lastPrompt: String? = null,
    val lastTargetLabel: String? = null,
    val lastImagePath: String? = null,
    val lastAnalysis: String? = null
)

class ImageGenerateConfigStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("venom_image_generate_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    companion object {
        private const val KEY_CONFIG = "image_generate_config_json"
    }

    fun load(): ImageGenerateConfig {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return ImageGenerateConfig()
        return runCatching { json.decodeFromString<ImageGenerateConfig>(raw) }.getOrDefault(ImageGenerateConfig())
    }

    fun save(config: ImageGenerateConfig) {
        runCatching {
            prefs.edit().putString(KEY_CONFIG, json.encodeToString(config)).apply()
        }
    }
}
