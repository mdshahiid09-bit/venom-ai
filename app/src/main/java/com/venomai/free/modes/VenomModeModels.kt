package com.venomai.free.modes

import android.content.Context
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.model.VoiceCatalog

enum class VenomExecutionMode(
    val id: String,
    val label: String,
    val subtitle: String
) {
    NORMAL(
        id = "normal",
        label = "Normal Mode",
        subtitle = "Fast, expressive daily assistant with selectable presets"
    ),
    ADVANCED_AGENTIC(
        id = "advanced_agentic",
        label = "Advanced Agentic",
        subtitle = "Multi-step planning, auto tool chaining, live step progress & smart confirmations"
    );

    companion object {
        fun fromId(id: String?): VenomExecutionMode =
            entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

enum class VenomNormalPreset(
    val id: String,
    val title: String,
    val tagline: String,
    val description: String,
    val targetLiveModel: String,
    val systemPromptDirective: String
) {
    SWIFT(
        id = "venom_swift",
        title = "Venom Swift",
        tagline = "Fastest",
        description = "Ultra-low latency, crisp, instant replies for rapid commands.",
        targetLiveModel = "gemini-3.1-flash-live-preview",
        systemPromptDirective = "MODE: VENOM SWIFT. Reply ultra-fast, concise, and direct in 1-2 punchy sentences with zero filler."
    ),
    SOUL(
        id = "venom_soul",
        title = "Venom Soul",
        tagline = "Warm & Expressive",
        description = "Warm, expressive, human-like emotional pacing with native audio.",
        targetLiveModel = "gemini-2.5-flash-native-audio-preview-12-2025",
        systemPromptDirective = "MODE: VENOM SOUL. Speak at a calm, unhurried, deeply empathetic pace with genuine human warmth, natural pauses, and real emotional presence."
    ),
    VENOM(
        id = "venom_deep",
        title = "Venom",
        tagline = "Deep Reasoning",
        description = "Deep reasoning, sharper planning, and thorough analytical answers.",
        targetLiveModel = "gemini-2.5-flash-native-audio-preview-12-2025",
        systemPromptDirective = "MODE: VENOM (DEEP REASONING). Think carefully before answering, break down complex problems clearly, and give high-precision, insightful answers."
    );

    companion object {
        fun fromId(id: String?): VenomNormalPreset =
            entries.firstOrNull { it.id == id } ?: SWIFT
    }
}

data class AgenticStepItem(
    val index: Int,
    val title: String,
    val status: String // "pending", "running", "done", "awaiting_confirm", "failed"
)

data class AgenticProgressState(
    val active: Boolean = false,
    val goalTitle: String = "",
    val steps: List<AgenticStepItem> = emptyList(),
    val pendingConfirmationPrompt: String? = null
)

data class VenomModeConfig(
    val executionMode: VenomExecutionMode = VenomExecutionMode.NORMAL,
    val normalPreset: VenomNormalPreset = VenomNormalPreset.SWIFT,
    val smartConfirmSensitiveActions: Boolean = true,
    val showHomeStepPill: Boolean = true,
    val selectedVoiceId: String = VoiceCatalog.DEFAULT_VOICE_ID
)

class VenomModeStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): VenomModeConfig = VenomModeConfig(
        executionMode = VenomExecutionMode.fromId(prefs.getString(KEY_EXECUTION_MODE, null)),
        normalPreset = VenomNormalPreset.fromId(prefs.getString(KEY_NORMAL_PRESET, null)),
        smartConfirmSensitiveActions = prefs.getBoolean(KEY_SMART_CONFIRM, true),
        showHomeStepPill = prefs.getBoolean(KEY_SHOW_STEP_PILL, true),
        selectedVoiceId = prefs.getString(KEY_VOICE_ID, VoiceCatalog.DEFAULT_VOICE_ID)
            ?: VoiceCatalog.DEFAULT_VOICE_ID
    )

    fun save(config: VenomModeConfig) {
        prefs.edit()
            .putString(KEY_EXECUTION_MODE, config.executionMode.id)
            .putString(KEY_NORMAL_PRESET, config.normalPreset.id)
            .putBoolean(KEY_SMART_CONFIRM, config.smartConfirmSensitiveActions)
            .putBoolean(KEY_SHOW_STEP_PILL, config.showHomeStepPill)
            .putString(KEY_VOICE_ID, config.selectedVoiceId)
            .apply()
    }

    fun buildPromptBlock(config: VenomModeConfig): String {
        return buildString {
            appendLine("=== VENOM ACTIVE BRAIN MODE ===")
            if (config.executionMode == VenomExecutionMode.ADVANCED_AGENTIC) {
                appendLine("EXECUTION MODE: ADVANCED AGENTIC MODE")
                appendLine("- Break multi-part user goals into ordered steps and chain available tools automatically.")
                appendLine("- Announce concise progress briefly as you move across steps.")
                if (config.smartConfirmSensitiveActions) {
                    appendLine("- SMART CONFIRMATION GUARD ACTIVE: Before executing sensitive actions (sending WhatsApp messages, making phone calls, sending emails, deleting data, or publishing social posts), ask a brief confirmation first.")
                }
            } else {
                appendLine("EXECUTION MODE: NORMAL MODE (${config.normalPreset.title} — ${config.normalPreset.tagline})")
                appendLine(config.normalPreset.systemPromptDirective)
            }
        }.trim()
    }

    companion object {
        private const val PREFS_NAME = "venom_mode_voices_prefs"
        private const val KEY_EXECUTION_MODE = "execution_mode"
        private const val KEY_NORMAL_PRESET = "normal_preset"
        private const val KEY_SMART_CONFIRM = "smart_confirm"
        private const val KEY_SHOW_STEP_PILL = "show_step_pill"
        private const val KEY_VOICE_ID = "selected_voice_id"
    }
}

/**
 * Pure-Kotlin entitlement & safety policy for Normal (FREE) vs Advanced Agentic (PAID) modes.
 * Zero Android Local TTS: voice previews always stream through Gemini Live API.
 */
object VenomModePolicy {

    private val SENSITIVE_ACTION_KEYWORDS = listOf(
        "whatsapp_send",
        "send_whatsapp",
        "send_email",
        "email_send",
        "make_call",
        "phone_call",
        "place_call",
        "delete_",
        "remove_file",
        "clear_all"
    )

    fun isAdvancedAgenticAllowed(planTier: PlanTier, isAdmin: Boolean): Boolean =
        isAdmin || planTier == PlanTier.PRO || planTier == PlanTier.MAX

    fun resolveEffectiveMode(
        requested: VenomExecutionMode,
        planTier: PlanTier,
        isAdmin: Boolean
    ): VenomExecutionMode {
        return if (requested == VenomExecutionMode.ADVANCED_AGENTIC && !isAdvancedAgenticAllowed(planTier, isAdmin)) {
            VenomExecutionMode.NORMAL
        } else {
            requested
        }
    }

    fun isSensitiveAgenticAction(toolName: String): Boolean {
        val norm = toolName.trim().lowercase()
        return SENSITIVE_ACTION_KEYWORDS.any { norm.contains(it) }
    }
}
