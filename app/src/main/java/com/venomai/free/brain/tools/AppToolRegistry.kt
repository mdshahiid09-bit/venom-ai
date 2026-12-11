package com.venomai.free.brain.tools

import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.GlobalCustomInstructionsConfig
import com.venomai.free.data.model.LocaleOption
import com.venomai.free.data.model.ModelOption
import com.venomai.free.data.model.OrbStyle
import com.venomai.free.data.model.PersonaPreset
import com.venomai.free.data.model.VenomPresets
import com.venomai.free.data.model.VoicePersonalityOption
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class ToolExecutionStatus {
    PENDING,
    RUNNING,
    SUCCESS,
    FAILED
}

data class ToolParameterSpec(
    val name: String,
    val type: String,
    val description: String,
    val required: Boolean = false,
    val enumValues: List<String> = emptyList()
)

data class ApprovedToolDefinition(
    val name: String,
    val description: String,
    val parameters: List<ToolParameterSpec>,
    val requiresConfirmation: Boolean = false
) {
    fun toFunctionDeclarationJson(): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        if (parameters.isNotEmpty()) {
            put("parameters", buildJsonObject {
                put("type", "OBJECT")
                put("properties", buildJsonObject {
                    parameters.forEach { param ->
                        put(param.name, buildJsonObject {
                            put("type", param.type)
                            put("description", param.description)
                            if (param.enumValues.isNotEmpty()) {
                                put("enum", buildJsonArray {
                                    param.enumValues.forEach { add(JsonPrimitive(it)) }
                                })
                            }
                        })
                    }
                })
                val requiredParams = parameters.filter { it.required }
                if (requiredParams.isNotEmpty()) {
                    put("required", buildJsonArray {
                        requiredParams.forEach { add(JsonPrimitive(it.name)) }
                    })
                }
            })
        }
    }
}

data class LanguageSelection(
    val locale: LocaleOption,
    val companionLanguageLabel: String,
    val displayLabel: String
)

data class PersonaSelection(
    val personaPreset: PersonaPreset? = null,
    val voicePersonality: VoicePersonalityOption? = null
) {
    val label: String
        get() = personaPreset?.name ?: voicePersonality?.label ?: "Unknown"
}

sealed interface CustomInstructionMutationResult {
    data class Success(
        val updatedConfig: GlobalCustomInstructionsConfig,
        val summary: String
    ) : CustomInstructionMutationResult

    data class NeedsConfirmation(
        val targetPreview: String,
        val promptMessage: String
    ) : CustomInstructionMutationResult

    data class NeedsClarification(
        val message: String
    ) : CustomInstructionMutationResult

    data class Error(
        val message: String
    ) : CustomInstructionMutationResult
}

/**
 * Centralized Tool Registry for Venom AI's 8 approved App-Control Tools.
 * Shared identically by both AI Chat (Gemini REST Function Calling) and Gemini Live (WebSocket).
 */
object AppToolRegistry {

    const val TOOL_CHANGE_ORB = "change_orb"
    const val TOOL_CHANGE_LANGUAGE = "change_language"
    const val TOOL_MANAGE_CUSTOM_INSTRUCTIONS = "manage_custom_instructions"
    const val TOOL_SWITCH_LIVE_MODEL = "switch_live_model"
    const val TOOL_MANAGE_APP_UPDATE = "manage_app_update"
    const val TOOL_MANAGE_PERSONA_STUDIO = "manage_persona_studio"
    const val TOOL_TOGGLE_GIRLFRIEND_MODE = "toggle_girlfriend_mode"
    const val TOOL_MANAGE_GF_NAME = "manage_gf_name"

    val approvedTools: List<ApprovedToolDefinition> = listOf(
        ApprovedToolDefinition(
            name = TOOL_CHANGE_ORB,
            description = "Switch, list, or restore the previous Venom AI live Orb visual design. Supported styles: neon_pulse (blue/cyan neon), aurora (emerald/cyan), plasma (magenta/purple), holographic (prism), cosmic (space nebula), crystal (icy diamond), minimal_glow (clean), energy_wave (sonar).",
            parameters = listOf(
                ToolParameterSpec(
                    name = "action",
                    type = "STRING",
                    description = "Operation: 'set' to apply a style, 'restore_previous' to revert to previous Orb design, or 'list' to inspect supported styles.",
                    required = true,
                    enumValues = listOf("set", "restore_previous", "list")
                ),
                ToolParameterSpec(
                    name = "style",
                    type = "STRING",
                    description = "Target Orb style ID or name when action='set' (e.g. neon_pulse, aurora, plasma, holographic, cosmic, crystal, minimal_glow, energy_wave).",
                    required = false
                )
            )
        ),
        ApprovedToolDefinition(
            name = TOOL_CHANGE_LANGUAGE,
            description = "Change, inspect, or list the assistant's supported voice/response language across 108+ Indian and world languages (Default: Hinglish, plus Hindi, English, Urdu, Bengali, Tamil, Telugu, Marathi, Gujarati, Arabic, Spanish, French, German, Japanese, Korean, Chinese, Russian, Swahili, and more). App UI labels remain English.",
            parameters = listOf(
                ToolParameterSpec(
                    name = "action",
                    type = "STRING",
                    description = "Operation: 'set' to switch language, 'get_current' to check active language, or 'list' to list supported languages.",
                    required = true,
                    enumValues = listOf("set", "get_current", "list")
                ),
                ToolParameterSpec(
                    name = "language",
                    type = "STRING",
                    description = "Target supported language or locale code when action='set' (e.g. Hinglish, Hindi, English, hi-IN, en-IN, en-US, en-GB, en-AU).",
                    required = false
                )
            )
        ),
        ApprovedToolDefinition(
            name = TOOL_MANAGE_CUSTOM_INSTRUCTIONS,
            description = "Manage persistent Global Custom Instructions applied to AI Chat & Gemini Live: add a new instruction without overwriting existing ones, view current instructions, edit/delete a specific instruction (requires confirm=true for destructive deletes), or enable/disable instructions.",
            parameters = listOf(
                ToolParameterSpec(
                    name = "action",
                    type = "STRING",
                    description = "Operation to perform on Global Custom Instructions.",
                    required = true,
                    enumValues = listOf("add", "view", "edit", "delete", "enable", "disable")
                ),
                ToolParameterSpec(
                    name = "content",
                    type = "STRING",
                    description = "Instruction text to add (when action='add') or replacement text (when action='edit').",
                    required = false
                ),
                ToolParameterSpec(
                    name = "target",
                    type = "STRING",
                    description = "Which instruction to edit or delete: 'last', a 1-based line number, or a keyword/phrase identifying the instruction.",
                    required = false
                ),
                ToolParameterSpec(
                    name = "confirm",
                    type = "BOOLEAN",
                    description = "Set true ONLY after the user explicitly confirms deleting an instruction.",
                    required = false
                )
            ),
            requiresConfirmation = true
        ),
        ApprovedToolDefinition(
            name = TOOL_SWITCH_LIVE_MODEL,
            description = "Switch, list, inspect, or restore the previous Gemini Live voice model (default gemini-3.8-live). Does not alter standalone Chat AI configuration.",
            parameters = listOf(
                ToolParameterSpec(
                    name = "action",
                    type = "STRING",
                    description = "Operation: 'set' to switch live model, 'list' to show available models, 'get_current' to inspect active model, or 'restore_previous' to revert.",
                    required = true,
                    enumValues = listOf("set", "list", "get_current", "restore_previous")
                ),
                ToolParameterSpec(
                    name = "model",
                    type = "STRING",
                    description = "Target Gemini Live model ID or label when action='set' (e.g. gemini-3.8-live, gemini-4-live, gemini-3.8-live-extended-thinking, gemini-3.1-flash-live-preview, gemini-2.5-flash-native-audio-preview-12-2025).",
                    required = false
                )
            )
        ),
        ApprovedToolDefinition(
            name = TOOL_MANAGE_APP_UPDATE,
            description = "Check GitHub Releases for a newer Venom AI app update, download it in the background with notification progress, report download progress/status, or launch the Android system installer after user confirmation.",
            parameters = listOf(
                ToolParameterSpec(
                    name = "action",
                    type = "STRING",
                    description = "Operation: 'check' for latest release, 'download' to start background APK download, 'status' to check download progress, or 'install' to open Android installer for a downloaded APK.",
                    required = true,
                    enumValues = listOf("check", "download", "status", "install")
                )
            )
        ),
        ApprovedToolDefinition(
            name = TOOL_MANAGE_PERSONA_STUDIO,
            description = "Open the Persona Studio screen, list available personas, switch to a supported persona preset (JARVIS Tactical, Ultra-Concise, Technical Architect, Friendly Companion) or speaking style (Professional Jarvis, Funny Jarvis, Calm Jarvis, Confident Jarvis), or restore the previous persona.",
            parameters = listOf(
                ToolParameterSpec(
                    name = "action",
                    type = "STRING",
                    description = "Operation: 'open' to navigate to Persona Studio (optionally also pass persona to apply first), 'set' to switch persona, 'restore_previous' to revert, 'list' to view options, or 'get_current' to check active persona.",
                    required = true,
                    enumValues = listOf("open", "set", "restore_previous", "list", "get_current")
                ),
                ToolParameterSpec(
                    name = "persona",
                    type = "STRING",
                    description = "Supported persona name when action='set' (or optional when action='open').",
                    required = false
                )
            )
        ),
        ApprovedToolDefinition(
            name = TOOL_TOGGLE_GIRLFRIEND_MODE,
            description = "Turn Venom AI Girlfriend Mode ON (enabled=true) or OFF (enabled=false to restore normal Venom AI assistant mode).",
            parameters = listOf(
                ToolParameterSpec(
                    name = "enabled",
                    type = "BOOLEAN",
                    description = "true to enable Girlfriend Mode, false to disable it and restore normal assistant mode.",
                    required = true
                ),
                ToolParameterSpec(
                    name = "action",
                    type = "STRING",
                    description = "Optional alias ('enable', 'disable', 'on', 'off') when enabled boolean is not specified directly.",
                    required = false,
                    enumValues = listOf("enable", "disable", "on", "off")
                )
            )
        ),
        ApprovedToolDefinition(
            name = TOOL_MANAGE_GF_NAME,
            description = "Get, set/update, or reset the Girlfriend Mode AI companion display name (default Aanya).",
            parameters = listOf(
                ToolParameterSpec(
                    name = "action",
                    type = "STRING",
                    description = "Operation: 'get' to read current GF name, 'set' to change it, or 'reset' to restore default 'Aanya'.",
                    required = true,
                    enumValues = listOf("get", "set", "reset")
                ),
                ToolParameterSpec(
                    name = "name",
                    type = "STRING",
                    description = "New companion name when action='set' (2-30 chars, cannot be Venom AI or Shahid).",
                    required = false
                )
            )
        )
    )

    val approvedToolNames: Set<String> = approvedTools.map { it.name }.toSet()

    fun isApprovedAppTool(name: String): Boolean = name in approvedToolNames

    fun definitionByName(name: String): ApprovedToolDefinition? =
        approvedTools.firstOrNull { it.name == name }

    fun buildFunctionDeclarationsList(): List<JsonObject> =
        approvedTools.map { it.toFunctionDeclarationJson() }

    fun buildFunctionDeclarationsJson(): JsonArray = buildJsonArray {
        approvedTools.forEach { add(it.toFunctionDeclarationJson()) }
    }

    fun validateArgs(name: String, args: JsonObject): String? {
        fun str(key: String) = args[key]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        fun hasBoolean(key: String) = args[key]?.jsonPrimitive?.booleanOrNull != null

        return when (name) {
            TOOL_CHANGE_ORB -> {
                val action = str("action").lowercase()
                when {
                    action !in setOf("set", "restore_previous", "list") ->
                        "action must be one of: set, restore_previous, list"
                    action == "set" && str("style").isEmpty() ->
                        "'style' is required when action is 'set'"
                    else -> null
                }
            }
            TOOL_CHANGE_LANGUAGE -> {
                val action = str("action").lowercase()
                when {
                    action !in setOf("set", "get_current", "list") ->
                        "action must be one of: set, get_current, list"
                    action == "set" && str("language").isEmpty() ->
                        "'language' is required when action is 'set'"
                    else -> null
                }
            }
            TOOL_MANAGE_CUSTOM_INSTRUCTIONS -> {
                val action = str("action").lowercase()
                when {
                    action !in setOf("add", "view", "edit", "delete", "enable", "disable") ->
                        "action must be one of: add, view, edit, delete, enable, disable"
                    action == "add" && str("content").isEmpty() ->
                        "'content' is required when action is 'add'"
                    action == "edit" && str("content").isEmpty() ->
                        "'content' is required when action is 'edit'"
                    else -> null
                }
            }
            TOOL_SWITCH_LIVE_MODEL -> {
                val action = str("action").lowercase()
                when {
                    action !in setOf("set", "list", "get_current", "restore_previous") ->
                        "action must be one of: set, list, get_current, restore_previous"
                    action == "set" && str("model").isEmpty() ->
                        "'model' is required when action is 'set'"
                    else -> null
                }
            }
            TOOL_MANAGE_APP_UPDATE -> {
                val action = str("action").lowercase()
                if (action !in setOf("check", "download", "status", "install")) {
                    "action must be one of: check, download, status, install"
                } else {
                    null
                }
            }
            TOOL_MANAGE_PERSONA_STUDIO -> {
                val action = str("action").lowercase()
                when {
                    action !in setOf("open", "set", "restore_previous", "restore", "list", "get_current") ->
                        "action must be one of: open, set, restore_previous, list, get_current"
                    action == "set" && str("persona").isEmpty() ->
                        "'persona' is required when action is 'set'"
                    else -> null
                }
            }
            TOOL_TOGGLE_GIRLFRIEND_MODE -> {
                if (resolveGirlfriendToggleEnabled(args) == null) {
                    "'enabled' boolean (true/false) is required"
                } else {
                    null
                }
            }
            TOOL_MANAGE_GF_NAME -> {
                val action = str("action").lowercase()
                when {
                    action !in setOf("get", "set", "reset") ->
                        "action must be one of: get, set, reset"
                    action == "set" && str("name").isEmpty() ->
                        "'name' is required when action is 'set'"
                    else -> null
                }
            }
            else -> null
        }
    }

    /**
     * Resolves an Orb style from ID, display name, or verified color/visual descriptor.
     * Returns null for unsupported styles — never silently defaults.
     */
    fun resolveOrbStyle(raw: String?): OrbStyle? {
        val cleaned = raw?.trim()?.lowercase().orEmpty()
        if (cleaned.isEmpty()) return null
        val normalizedUnderscore = cleaned.replace(Regex("[\\s-]+"), "_")

        OrbStyle.entries.firstOrNull {
            it.id.equals(normalizedUnderscore, ignoreCase = true) ||
                it.displayName.equals(cleaned, ignoreCase = true)
        }?.let { return it }

        return when {
            cleaned == "neon" || cleaned == "blue" || cleaned == "blue neon" || cleaned == "neon blue" || cleaned == "default" ->
                OrbStyle.NEON_PULSE
            cleaned == "green" || cleaned == "emerald" || cleaned == "northern lights" ->
                OrbStyle.AURORA
            cleaned == "purple" || cleaned == "magenta" || cleaned == "violet" ->
                OrbStyle.PLASMA
            cleaned == "prism" || cleaned == "rainbow" || cleaned == "holo" ->
                OrbStyle.HOLOGRAPHIC
            cleaned == "space" || cleaned == "nebula" || cleaned == "galaxy" ->
                OrbStyle.COSMIC
            cleaned == "ice" || cleaned == "diamond" || cleaned == "icy" || cleaned == "icy cyan" ->
                OrbStyle.CRYSTAL
            cleaned == "minimal" || cleaned == "minimal glow" || cleaned == "minimal flow" || cleaned == "clean" || cleaned == "matte" || cleaned == "halo" ->
                OrbStyle.MINIMAL_GLOW
            cleaned == "wave" || cleaned == "sonar" || cleaned == "ripple" || cleaned == "ripples" ->
                OrbStyle.ENERGY_WAVE
            cleaned.contains("quantum") || cleaned.contains("singularity") || cleaned.contains("black hole") ->
                OrbStyle.QUANTUM_SINGULARITY
            cleaned.contains("tesseract") || cleaned.contains("cybernetic") ->
                OrbStyle.CYBERNETIC_TESSERACT
            cleaned.contains("solar") || cleaned.contains("corona") ->
                OrbStyle.SOLAR_FLARE_CORONA
            cleaned.contains("jelly") || cleaned.contains("bioluminescent") ->
                OrbStyle.BIOLUMINESCENT_JELLY
            cleaned.contains("hyperdrive") || cleaned.contains("warp") ->
                OrbStyle.HYPERDRIVE_WARP
            cleaned.contains("mercury") || cleaned.contains("chrome") ->
                OrbStyle.LIQUID_MERCURY
            cleaned.contains("arcane") || cleaned.contains("runic") ->
                OrbStyle.ARCANE_RUNIC_CIRCLE
            cleaned.contains("refraction") ->
                OrbStyle.PRISM_REFRACTION
            cleaned.contains("lightning") || cleaned.contains("thunder") || cleaned.contains("storm") ->
                OrbStyle.LIGHTNING_STORM_CORE
            cleaned.contains("sakura") || cleaned.contains("cherry") ->
                OrbStyle.SAKURA_VORTEX
            cleaned.contains("obsidian") || cleaned.contains("magma") || cleaned.contains("lava") ->
                OrbStyle.OBSIDIAN_MAGMA
            cleaned.contains("supernova") ->
                OrbStyle.NEBULA_SUPERNOVA
            cleaned.contains("neural") || cleaned.contains("synapse") ->
                OrbStyle.NEURAL_SYNAPSE
            cleaned.contains("matrix") || cleaned.contains("digital rain") ->
                OrbStyle.MATRIX_DIGITAL_RAIN
            cleaned.contains("arctic") ->
                OrbStyle.ARCTIC_DIAMOND
            cleaned.contains("phoenix") ->
                OrbStyle.PHOENIX_REBIRTH
            cleaned.contains("abyss") ->
                OrbStyle.SONAR_ABYSS
            cleaned.contains("synthwave") || cleaned.contains("retro sun") ->
                OrbStyle.SYNTHWAVE_SUN
            cleaned.contains("spectrum") || cleaned.contains("equalizer") ->
                OrbStyle.AUDIO_SPECTRUM_CROWN
            cleaned.contains("eclipse") || cleaned.contains("void") ->
                OrbStyle.VOID_ECLIPSE
            cleaned.contains("astrolabe") || cleaned.contains("celestial") ->
                OrbStyle.CELESTIAL_ASTROLABE
            cleaned.contains("dna") || cleaned.contains("helix") ->
                OrbStyle.DNA_HELIX_CORE
            else -> null
        }
    }

    /**
     * Resolves supported Venom AI speech/response locales without silently falling back on unsupported languages.
     */
    fun resolveLanguageSelection(raw: String?): LanguageSelection? {
        val cleaned = raw?.trim()?.lowercase().orEmpty()
        if (cleaned.isEmpty()) return null

        VenomPresets.locales.firstOrNull {
            it.code.equals(cleaned, ignoreCase = true) ||
                it.label.equals(cleaned, ignoreCase = true)
        }?.let { loc ->
            val gfLang = if (loc.code == "hi-IN") "Hinglish" else "English"
            return LanguageSelection(loc, gfLang, loc.label)
        }

        val byCode: Pair<String, String>? = when (cleaned) {
            "hinglish", "hindi", "hi", "indian hindi", "hindi india", "roman hindi" ->
                "hi-IN" to if (cleaned == "hindi" || cleaned == "hi") "Hindi" else "Hinglish"
            "english", "en", "indian english", "english india", "en in" ->
                "en-IN" to "English"
            "us english", "english us", "american english", "en us", "usa" ->
                "en-US" to "English"
            "uk english", "english uk", "british english", "en gb", "uk" ->
                "en-GB" to "English"
            "australian english", "english australia", "en au", "australia" ->
                "en-AU" to "English"
            else -> null
        }

        val (code, gfLang) = byCode ?: return null
        val locale = VenomPresets.locales.first { it.code == code }
        return LanguageSelection(
            locale = locale,
            companionLanguageLabel = gfLang,
            displayLabel = if (gfLang == "Hindi") "Hindi (hi-IN)" else locale.label
        )
    }

    /**
     * Resolves supported Gemini Live models strictly from VenomPresets.models.
     */
    fun resolveLiveModel(raw: String?): ModelOption? {
        val cleaned = raw?.trim()?.lowercase().orEmpty()
        if (cleaned.isEmpty()) return null

        VenomPresets.models.firstOrNull {
            it.id.equals(cleaned, ignoreCase = true) ||
                it.label.equals(cleaned, ignoreCase = true)
        }?.let { return it }

        return when {
            cleaned.contains("4") && cleaned.contains("live") || cleaned == "gemini 4" || cleaned == "fastest" ->
                VenomPresets.models.firstOrNull { it.id == "gemini-4-live" }
            cleaned.contains("extended") || cleaned.contains("thinking") ->
                VenomPresets.models.firstOrNull { it.id == "gemini-3.8-live-extended-thinking" }
            cleaned.contains("3.8") || cleaned == "default" ->
                VenomPresets.models.firstOrNull { it.id == "gemini-3.8-live" }
            cleaned.contains("3.1") || cleaned.contains("flash live") ->
                VenomPresets.models.firstOrNull { it.id == "gemini-3.1-flash-live-preview" }
            cleaned.contains("2.5") || cleaned.contains("native audio") ->
                VenomPresets.models.firstOrNull { it.id == "gemini-2.5-flash-native-audio-preview-12-2025" }
            else -> null
        }
    }

    /**
     * Parses Girlfriend Mode toggle intent cleanly from JSON boolean literals, string booleans
     * ("true"/"false", "on"/"off", "enable"/"disable"), or fallback action/mode/state parameters.
     */
    fun resolveGirlfriendToggleEnabled(args: JsonObject): Boolean? {
        fun parseToken(key: String): Boolean? {
            val prim = args[key]?.jsonPrimitive ?: return null
            prim.booleanOrNull?.let { return it }
            return when (prim.contentOrNull?.trim()?.lowercase()) {
                "true", "yes", "on", "enable", "enabled", "1", "chalu", "start", "activate" -> true
                "false", "no", "off", "disable", "disabled", "0", "band", "stop", "deactivate", "normal" -> false
                else -> null
            }
        }
        return parseToken("enabled")
            ?: parseToken("action")
            ?: parseToken("mode")
            ?: parseToken("state")
    }

    /**
     * Resolves supported Persona Studio presets & speaking personalities strictly from VenomPresets.
     */
    fun resolvePersona(raw: String?): PersonaSelection? {
        val cleaned = raw?.trim()?.lowercase().orEmpty()
        if (cleaned.isEmpty()) return null
        val stripped = cleaned
            .replace(Regex("\\b(persona|preset|mode|style)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val candidates = listOf(cleaned, stripped).filter { it.isNotEmpty() }.distinct()
        for (candidate in candidates) {
            VenomPresets.personaPresets.firstOrNull {
                it.name.equals(candidate, ignoreCase = true) ||
                    it.name.lowercase().replace("-", " ") == candidate.replace("-", " ")
            }?.let { return PersonaSelection(personaPreset = it) }

            VenomPresets.voicePersonalities.firstOrNull {
                it.id.equals(candidate, ignoreCase = true) ||
                    it.label.equals(candidate, ignoreCase = true)
            }?.let { return PersonaSelection(voicePersonality = it) }
        }

        val norm = stripped.ifEmpty { cleaned }
        return when {
            norm == "jarvis" || norm == "tactical" || norm == "default" || norm == "normal" ||
                norm == "normal assistant" || norm == "reset" || norm == "professional" || norm == "professional jarvis" ->
                PersonaSelection(personaPreset = VenomPresets.personaPresets.first { it.name == "JARVIS Tactical" })
            norm == "concise" || norm == "short" || norm == "brief" || norm == "ultra concise" ->
                PersonaSelection(personaPreset = VenomPresets.personaPresets.first { it.name == "Ultra-Concise" })
            norm == "technical" || norm == "architect" || norm == "developer" || norm == "coding" ->
                PersonaSelection(personaPreset = VenomPresets.personaPresets.first { it.name == "Technical Architect" })
            norm == "friendly" || norm == "companion" || norm == "friendly assistant" ->
                PersonaSelection(personaPreset = VenomPresets.personaPresets.first { it.name == "Friendly Companion" })
            norm == "funny" || norm == "witty" || norm == "humorous" ->
                PersonaSelection(voicePersonality = VenomPresets.voicePersonalities.first { it.id == "Funny Jarvis" })
            norm == "calm" || norm == "peaceful" ->
                PersonaSelection(voicePersonality = VenomPresets.voicePersonalities.first { it.id == "Calm Jarvis" })
            norm == "confident" || norm == "direct" ->
                PersonaSelection(voicePersonality = VenomPresets.voicePersonalities.first { it.id == "Confident Jarvis" })
            else -> null
        }
    }

    /**
     * Pure, testable state machine for Global Custom Instructions management.
     * Never overwrites existing instructions on add, protects against identity/security bypasses,
     * detects ambiguous edit/delete targets, and requires confirm=true before destructive removal.
     */
    fun applyCustomInstructionMutation(
        current: GlobalCustomInstructionsConfig,
        action: String,
        content: String = "",
        target: String = "",
        confirm: Boolean = false,
        maxChars: Int = GlobalCustomInstructionsConfig.MAX_CHARS
    ): CustomInstructionMutationResult {
        val normAction = action.trim().lowercase()
        val lines = current.text
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toMutableList()

        return when (normAction) {
            "view" -> {
                if (lines.isEmpty()) {
                    CustomInstructionMutationResult.Success(
                        updatedConfig = current,
                        summary = "Custom Instructions are currently empty (enabled=${current.enabled})."
                    )
                } else {
                    val numbered = lines.mapIndexed { idx, line -> "${idx + 1}. $line" }.joinToString("\n")
                    CustomInstructionMutationResult.Success(
                        updatedConfig = current,
                        summary = "Custom Instructions (${if (current.enabled) "ENABLED" else "DISABLED"}, ${current.characterCount()}/$maxChars chars):\n$numbered"
                    )
                }
            }
            "enable" -> {
                val updated = current.copy(enabled = true).normalized()
                CustomInstructionMutationResult.Success(
                    updatedConfig = updated,
                    summary = if (lines.isEmpty()) {
                        "Custom Instructions enabled (no instruction text saved yet)."
                    } else {
                        "Custom Instructions enabled (${lines.size} instruction(s), ${updated.characterCount()} chars active)."
                    }
                )
            }
            "disable" -> {
                val updated = current.copy(enabled = false).normalized()
                CustomInstructionMutationResult.Success(
                    updatedConfig = updated,
                    summary = "Custom Instructions temporarily disabled (your ${lines.size} saved instruction(s) are preserved)."
                )
            }
            "add" -> {
                val cleanNew = content.trim()
                if (cleanNew.isEmpty()) {
                    return CustomInstructionMutationResult.Error("Instruction content cannot be empty.")
                }
                if (DeveloperIdentity.isProtectedIdentityOverrideAttempt(cleanNew) ||
                    GlobalCustomInstructionsConfig.isSecurityOrPriorityBypassAttempt(cleanNew)
                ) {
                    return CustomInstructionMutationResult.Error(
                        "Rejected instruction that attempts to override official Venom AI / Shahid identity or safety rules."
                    )
                }
                if (lines.any { it.equals(cleanNew, ignoreCase = true) }) {
                    val existing = current.copy(enabled = true).normalized()
                    return CustomInstructionMutationResult.Success(
                        updatedConfig = existing,
                        summary = "That instruction is already saved in Custom Instructions."
                    )
                }
                val combined = (lines + cleanNew).joinToString("\n")
                if (combined.length > maxChars) {
                    return CustomInstructionMutationResult.Error(
                        "Cannot add instruction: exceeds $maxChars character limit (current ${current.characterCount()}/$maxChars)."
                    )
                }
                val updated = GlobalCustomInstructionsConfig(text = combined, enabled = true).normalized()
                CustomInstructionMutationResult.Success(
                    updatedConfig = updated,
                    summary = "Added to Custom Instructions: \"$cleanNew\" (${lines.size + 1} total, ${updated.characterCount()}/$maxChars chars)."
                )
            }
            "edit", "delete" -> {
                if (lines.isEmpty()) {
                    return CustomInstructionMutationResult.Error("Custom Instructions are empty — nothing to $normAction.")
                }
                val targetIndex = when (val resolved = resolveInstructionIndex(lines, target)) {
                    is InstructionIndexResolution.Found -> resolved.index
                    is InstructionIndexResolution.Ambiguous ->
                        return CustomInstructionMutationResult.NeedsClarification(resolved.message)
                    is InstructionIndexResolution.NotFound ->
                        return CustomInstructionMutationResult.NeedsClarification(resolved.message)
                }
                val targetLine = lines[targetIndex]

                if (normAction == "delete") {
                    if (!confirm) {
                        return CustomInstructionMutationResult.NeedsConfirmation(
                            targetPreview = targetLine,
                            promptMessage = "Confirmation required before deleting Custom Instruction #${targetIndex + 1}: \"$targetLine\". Ask the user to confirm deletion, then call manage_custom_instructions with action='delete', target='${targetIndex + 1}', confirm=true."
                        )
                    }
                    lines.removeAt(targetIndex)
                    val nextText = lines.joinToString("\n")
                    val updated = GlobalCustomInstructionsConfig(
                        text = nextText,
                        enabled = if (nextText.isEmpty()) current.enabled else current.enabled
                    ).normalized()
                    CustomInstructionMutationResult.Success(
                        updatedConfig = updated,
                        summary = "Removed Custom Instruction: \"$targetLine\". Remaining: ${lines.size} instruction(s)."
                    )
                } else {
                    val cleanNew = content.trim()
                    if (cleanNew.isEmpty()) {
                        return CustomInstructionMutationResult.Error("New instruction text is required when editing.")
                    }
                    if (DeveloperIdentity.isProtectedIdentityOverrideAttempt(cleanNew) ||
                        GlobalCustomInstructionsConfig.isSecurityOrPriorityBypassAttempt(cleanNew)
                    ) {
                        return CustomInstructionMutationResult.Error(
                            "Rejected instruction edit that attempts to override Venom AI / Shahid identity or safety rules."
                        )
                    }
                    lines[targetIndex] = cleanNew
                    val nextText = lines.joinToString("\n")
                    if (nextText.length > maxChars) {
                        return CustomInstructionMutationResult.Error(
                            "Edited Custom Instructions exceed the $maxChars character limit."
                        )
                    }
                    val updated = GlobalCustomInstructionsConfig(text = nextText, enabled = current.enabled).normalized()
                    CustomInstructionMutationResult.Success(
                        updatedConfig = updated,
                        summary = "Updated Custom Instruction #${targetIndex + 1} from \"$targetLine\" to \"$cleanNew\"."
                    )
                }
            }
            else -> CustomInstructionMutationResult.Error("Unsupported Custom Instructions action '$action'.")
        }
    }

    private sealed interface InstructionIndexResolution {
        data class Found(val index: Int) : InstructionIndexResolution
        data class Ambiguous(val message: String) : InstructionIndexResolution
        data class NotFound(val message: String) : InstructionIndexResolution
    }

    private fun resolveInstructionIndex(lines: List<String>, rawTarget: String): InstructionIndexResolution {
        val cleaned = rawTarget.trim()
        if (cleaned.isEmpty()) {
            if (lines.size == 1) return InstructionIndexResolution.Found(0)
            val listText = lines.mapIndexed { idx, l -> "${idx + 1}. $l" }.joinToString(" | ")
            return InstructionIndexResolution.Ambiguous(
                "Clarification needed: you have ${lines.size} instructions ($listText). Specify which number, phrase, or 'last' to modify."
            )
        }
        val lower = cleaned.lowercase()
        if (lower == "last" || lower == "latest" || lower == "aakhri" || lower == "pichla") {
            return InstructionIndexResolution.Found(lines.lastIndex)
        }
        if (lower == "first" || lower == "pehla") {
            return InstructionIndexResolution.Found(0)
        }
        val asNumber = cleaned.removePrefix("#").toIntOrNull()
        if (asNumber != null) {
            return if (asNumber in 1..lines.size) {
                InstructionIndexResolution.Found(asNumber - 1)
            } else {
                InstructionIndexResolution.NotFound(
                    "Instruction #$asNumber not found; you currently have ${lines.size} instruction(s)."
                )
            }
        }
        val matches = lines.mapIndexedNotNull { idx, line ->
            if (line.contains(cleaned, ignoreCase = true)) idx to line else null
        }
        return when {
            matches.size == 1 -> InstructionIndexResolution.Found(matches.first().first)
            matches.size > 1 -> {
                val options = matches.joinToString(" | ") { "${it.first + 1}. ${it.second}" }
                InstructionIndexResolution.Ambiguous(
                    "Ambiguous target '$cleaned' matches multiple instructions: $options. Ask the user which one to update."
                )
            }
            else -> InstructionIndexResolution.NotFound(
                "No saved Custom Instruction matched '$cleaned'. Current instructions: ${
                    lines.mapIndexed { i, l -> "${i + 1}. $l" }.joinToString(" | ")
                }"
            )
        }
    }
}
