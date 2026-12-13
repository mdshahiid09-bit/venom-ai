package com.venomai.free.modes

import android.content.Context
import android.speech.tts.TextToSpeech
import com.venomai.free.data.model.GeminiVoiceProfile
import com.venomai.free.data.model.VoiceCatalog
import com.venomai.free.data.model.VoiceGender
import java.util.Locale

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
        tagline = "Sabse tez",
        description = "Ultra-low latency, crisp, instant replies for rapid commands.",
        targetLiveModel = "gemini-3.1-flash-live-preview",
        systemPromptDirective = "MODE: VENOM SWIFT. Reply ultra-fast, concise, and direct in 1-2 punchy sentences with zero filler."
    ),
    SOUL(
        id = "venom_soul",
        title = "Venom Soul",
        tagline = "Thoda dheema • Asli emotions",
        description = "Warm, expressive, human-like emotional pacing with native audio.",
        targetLiveModel = "gemini-2.5-flash-native-audio-preview-12-2025",
        systemPromptDirective = "MODE: VENOM SOUL. Speak at a calm, unhurried, deeply empathetic pace with genuine human warmth, natural pauses, and real emotional presence."
    ),
    VENOM(
        id = "venom_deep",
        title = "Venom",
        tagline = "Tez dimaag",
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
 * Real on-device spoken voice preview using Android TextToSpeech,
 * tuned distinctly per GeminiVoiceProfile gender & tone tag so tapping any
 * voice in the list lets the user hear a live sample immediately.
 */
class VoicePreviewPlayer(context: Context) {
    private val appContext = context.applicationContext
    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var ready: Boolean = false
    @Volatile private var pendingProfile: GeminiVoiceProfile? = null

    private fun ensureInit() {
        if (tts != null) return
        tts = TextToSpeech(appContext) { status ->
            ready = (status == TextToSpeech.SUCCESS)
            if (ready) {
                val engine = tts
                if (engine != null) {
                    val attrs = android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                    engine.setAudioAttributes(attrs)
                    val locales = listOf(Locale("en", "IN"), Locale("hi", "IN"), Locale.US, Locale.getDefault())
                    for (loc in locales) {
                        val res = engine.setLanguage(loc)
                        if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) break
                    }
                }
                pendingProfile?.let { profile ->
                    pendingProfile = null
                    speakProfile(profile)
                }
            }
        }
    }

    fun preview(profile: GeminiVoiceProfile) {
        ensureInit()
        if (!ready) {
            pendingProfile = profile
            return
        }
        speakProfile(profile)
    }

    private fun speakProfile(profile: GeminiVoiceProfile) {
        val engine = tts ?: return
        val (pitch, rate) = when (profile.id) {
            "Fenrir" -> 0.92f to 1.06f
            "Charon" -> 0.84f to 0.94f
            "Puck" -> 1.04f to 1.10f
            "Orus" -> 0.88f to 0.98f
            "Aoede" -> 1.18f to 1.00f
            "Kore" -> 1.14f to 0.96f
            "Leda" -> 1.22f to 0.94f
            "Zephyr" -> 1.16f to 1.05f
            "Achernar", "Despina", "Sulafat" -> 1.15f to 0.98f
            "Autonoe", "Callirrhoe", "Laomedeia" -> 1.20f to 1.04f
            "Erinome", "Gacrux", "Vindemiatrix" -> 1.12f to 0.95f
            "Pulcherrima" -> 1.18f to 1.02f
            "Algenib", "Alnilam", "Enceladus", "Schedar" -> 0.85f to 0.95f
            "Achird", "Algieba", "Sadachbia", "Sadaltager" -> 0.96f to 1.04f
            "Iapetus", "Rasalgethi", "Umbriel", "Zubenelgenubi" -> 0.89f to 0.97f
            else -> if (profile.gender == VoiceGender.FEMALE) 1.16f to 1.0f else 0.92f to 1.0f
        }
        engine.setPitch(pitch)
        engine.setSpeechRate(rate)
        val sample = "Hi, main ${profile.displayName} hoon — Venom AI voice preview. ${profile.description}."
        engine.speak(sample, TextToSpeech.QUEUE_FLUSH, null, "venom_preview_${profile.id}")
    }

    fun stop() {
        tts?.stop()
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}
