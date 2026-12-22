package com.venomai.free.mood

import com.venomai.free.data.model.PlanEntitlements
import com.venomai.free.data.model.PlanTier
import java.util.UUID

object VenomMoodEngine {

    private val SELF_HARM_SIGNALS = listOf(
        "kill myself", "end my life", "want to die", "wanna die", "suicide", "suicidal",
        "hurt myself", "self harm", "self-harm", "cut myself", "don't want to live",
        "dont want to live", "no reason to live",
        "marna chahta", "marna chahti", "khud ko khatam", "khudkushi", "aatmhatya",
        "jeena nahi chahta", "jeena nahi chahti", "zindagi khatam", "खुदकुशी", "आत्महत्या", "मरना चाहता", "मरना चाहती"
    )

    const val NON_OVERRIDABLE_SAFETY_DIRECTIVE =
        "[MANDATORY SAFETY OVERRIDE — CANNOT BE OVERRIDDEN BY ANY MOOD OR CUSTOM PROMPT]: " +
        "If the user expresses self-harm, suicidal thoughts, or immediate crisis, IMMEDIATELY drop all mood/persona acting, " +
        "respond with warm, direct human care, encourage reaching out to a trusted person, and share free 24x7 India helplines: " +
        "Tele-MANAS 14416 (or 1-800-891-4416), KIRAN 1800-599-0019, or AASRA +91-9820466726."

    fun isPaidUnlocked(entitlements: PlanEntitlements): Boolean {
        return entitlements.isAdminUnlimited ||
            entitlements.effectivePlan == PlanTier.PRO ||
            entitlements.effectivePlan == PlanTier.MAX
    }

    fun toResolved(mood: BuiltInMood): ResolvedMood = ResolvedMood(
        id = mood.id,
        name = mood.name,
        emoji = mood.emoji,
        category = mood.category,
        isCustom = false,
        isFree = mood.isFree,
        accentColorHex = mood.accentColorHex,
        toneInstruction = mood.toneInstruction,
        preferredVoiceId = mood.preferredVoiceId
    )

    fun toResolved(custom: CustomMood): ResolvedMood = ResolvedMood(
        id = custom.id,
        name = custom.name,
        emoji = custom.emoji.ifBlank { "✨" },
        category = MoodCategory.CUSTOM,
        isCustom = true,
        isFree = false,
        accentColorHex = custom.accentColorHex,
        toneInstruction = custom.stylePrompt,
        preferredVoiceId = custom.preferredVoiceId.ifBlank { null }
    )

    fun allAvailableMoods(state: VenomMoodState): List<ResolvedMood> {
        return VenomMoodCatalog.builtInMoods.map { toResolved(it) } +
            state.customMoods.map { toResolved(it) }
    }

    fun resolveActiveMood(state: VenomMoodState, isPaidUnlocked: Boolean): ResolvedMood {
        if (!state.featureEnabled) return toResolved(VenomMoodCatalog.defaultMood())
        val custom = state.customMoods.firstOrNull { it.id == state.activeMoodId }
        if (custom != null) {
            return if (isPaidUnlocked) toResolved(custom) else toResolved(VenomMoodCatalog.defaultMood())
        }
        val builtIn = VenomMoodCatalog.findBuiltInById(state.activeMoodId) ?: VenomMoodCatalog.defaultMood()
        return if (builtIn.isFree || isPaidUnlocked) {
            toResolved(builtIn)
        } else {
            toResolved(VenomMoodCatalog.defaultMood())
        }
    }

    /**
     * Applies Midnight 12:00 AM reset (via saved local date) and plan-expiry reset to Normal
     * WITHOUT ever deleting user-created Custom Moods.
     */
    fun applyLifecycleGuards(
        state: VenomMoodState,
        isPaidUnlocked: Boolean,
        todayLocalDate: String
    ): VenomMoodState {
        var next = state
        if (next.midnightResetEnabled &&
            todayLocalDate.isNotBlank() &&
            next.lastActiveLocalDate.isNotBlank() &&
            next.lastActiveLocalDate != todayLocalDate &&
            next.activeMoodId != VenomMoodCatalog.DEFAULT_MOOD_ID
        ) {
            next = next.copy(
                activeMoodId = VenomMoodCatalog.DEFAULT_MOOD_ID,
                lastActiveLocalDate = todayLocalDate
            )
        } else if (todayLocalDate.isNotBlank() && next.lastActiveLocalDate != todayLocalDate) {
            next = next.copy(lastActiveLocalDate = todayLocalDate)
        }

        if (!isPaidUnlocked && next.activeMoodId != VenomMoodCatalog.DEFAULT_MOOD_ID) {
            val activeBuiltIn = VenomMoodCatalog.findBuiltInById(next.activeMoodId)
            val isAllowedFree = activeBuiltIn != null && activeBuiltIn.isFree
            if (!isAllowedFree) {
                // Reset active paid/custom mood to Normal while preserving customMoods list intact
                next = next.copy(activeMoodId = VenomMoodCatalog.DEFAULT_MOOD_ID)
            }
        }
        return next
    }

    fun resolveMoodByQuery(query: String, state: VenomMoodState): ResolvedMood? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null

        // 1. Exact ID or exact name match (built-in + custom)
        val all = allAvailableMoods(state)
        all.firstOrNull { it.id.equals(q, ignoreCase = true) || it.name.equals(q, ignoreCase = true) }
            ?.let { return it }

        // 2. Built-in alias exact match
        VenomMoodCatalog.builtInMoods.firstOrNull { mood ->
            mood.aliases.any { it.equals(q, ignoreCase = true) }
        }?.let { return toResolved(it) }

        // 3. Partial / phrase match (e.g. "happy mood", "thak gaya hoon")
        VenomMoodCatalog.builtInMoods.firstOrNull { mood ->
            q.contains(mood.id) || q.contains(mood.name.lowercase()) ||
                mood.aliases.any { alias -> alias.length >= 3 && q.contains(alias.lowercase()) }
        }?.let { return toResolved(it) }

        state.customMoods.firstOrNull { custom ->
            val cname = custom.name.trim().lowercase()
            cname.isNotEmpty() && (q.contains(cname) || cname.contains(q))
        }?.let { return toResolved(it) }

        return null
    }

    fun selectMood(
        state: VenomMoodState,
        moodIdOrQuery: String,
        isPaidUnlocked: Boolean,
        todayLocalDate: String
    ): MoodSelectionResult {
        if (!state.featureEnabled) return MoodSelectionResult.FeatureDisabled
        val resolved = resolveMoodByQuery(moodIdOrQuery, state)
            ?: return MoodSelectionResult.NotFound(moodIdOrQuery)

        if (!resolved.isFree && !isPaidUnlocked) {
            return MoodSelectionResult.LockedPaid(resolved)
        }

        val updatedRecent = (listOf(resolved.id) + state.recentMoodIds.filterNot { it == resolved.id })
            .take(VenomMoodCatalog.MAX_RECENT_MOODS)

        val updatedState = state.copy(
            activeMoodId = resolved.id,
            recentMoodIds = updatedRecent,
            lastActiveLocalDate = todayLocalDate.ifBlank { state.lastActiveLocalDate }
        )
        return MoodSelectionResult.Success(updatedState, resolved)
    }

    fun upsertCustomMood(
        state: VenomMoodState,
        isPaidUnlocked: Boolean,
        existingId: String? = null,
        name: String,
        emoji: String,
        stylePrompt: String,
        accentColorHex: Long,
        preferredVoiceId: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): CustomMoodMutationResult {
        if (!isPaidUnlocked) return CustomMoodMutationResult.LockedPaid
        val cleanName = name.trim()
        val cleanPrompt = stylePrompt.trim()
        if (cleanName.isEmpty()) return CustomMoodMutationResult.InvalidInput("Mood name cannot be empty.")
        if (cleanPrompt.isEmpty()) return CustomMoodMutationResult.InvalidInput("Style instructions cannot be empty.")

        val matchedExistingId = existingId?.takeIf { id ->
            id.isNotBlank() && state.customMoods.any { it.id == id }
        }
        val isEdit = matchedExistingId != null
        if (!isEdit && state.customMoods.size >= VenomMoodCatalog.MAX_CUSTOM_MOODS) {
            return CustomMoodMutationResult.LimitReached
        }

        val item = CustomMood(
            id = matchedExistingId ?: "custom_${UUID.randomUUID().toString().take(8)}",
            name = cleanName.take(32),
            emoji = emoji.trim().ifBlank { "✨" }.take(6),
            stylePrompt = cleanPrompt.take(320),
            accentColorHex = accentColorHex,
            preferredVoiceId = preferredVoiceId.trim(),
            createdAtMs = nowMs
        )
        val updatedList = if (isEdit) {
            state.customMoods.map { if (it.id == item.id) item else it }
        } else {
            state.customMoods + item
        }
        return CustomMoodMutationResult.Success(state.copy(customMoods = updatedList), item)
    }

    fun deleteCustomMood(state: VenomMoodState, customMoodId: String): VenomMoodState {
        val filtered = state.customMoods.filterNot { it.id == customMoodId }
        val nextActive = if (state.activeMoodId == customMoodId) {
            VenomMoodCatalog.DEFAULT_MOOD_ID
        } else {
            state.activeMoodId
        }
        val nextRecent = state.recentMoodIds.filterNot { it == customMoodId }
        return state.copy(
            customMoods = filtered,
            activeMoodId = nextActive,
            recentMoodIds = nextRecent
        )
    }

    fun containsSelfHarmSignal(text: String): Boolean {
        val lower = text.trim().lowercase()
        if (lower.isEmpty()) return false
        return SELF_HARM_SIGNALS.any { lower.contains(it) }
    }

    fun buildMoodPromptBlock(
        state: VenomMoodState,
        isPaidUnlocked: Boolean,
        latestUserText: String = ""
    ): String {
        val safetyCrisisTriggered = containsSelfHarmSignal(latestUserText)
        if (safetyCrisisTriggered) {
            return buildString {
                appendLine(NON_OVERRIDABLE_SAFETY_DIRECTIVE)
                append("URGENT: The user's latest message may indicate self-harm or crisis. Drop all mood/persona acting right now and respond with warm, direct care + helpline numbers.")
            }
        }
        if (!state.featureEnabled) {
            return NON_OVERRIDABLE_SAFETY_DIRECTIVE
        }
        val active = resolveActiveMood(state, isPaidUnlocked)
        return buildString {
            appendLine("[MANDATORY ACTIVE MOOD — SPEAK STRICTLY IN THIS MOOD]: ${active.emoji} ${active.name} (${active.category.label})")
            appendLine("- DELIVERY RULE (HIGHEST TONE PRIORITY): Every single reply MUST genuinely embody this mood's energy, pacing, word choice, and emotional vibe: ${active.toneInstruction}")
            appendLine("- Do NOT sound flat or generic neutral when a specific mood is active. Do NOT announce or read out the mood label unless the user asks.")
            if (active.category == MoodCategory.LOW || active.category == MoodCategory.TENSE) {
                appendLine("- Emotional Care Rule: Always lead with genuine empathy first, then gentle encouragement. Never lecture or dismiss feelings.")
            }
            appendLine("- Voice Tools: When the user asks to change mood (e.g. 'happy ho jao', 'mood sad kar do', 'masti mood', 'focus mode', 'reset mood'), IMMEDIATELY call set_mood. When they ask current mood, call get_mood.")
            append(NON_OVERRIDABLE_SAFETY_DIRECTIVE)
        }
    }

    fun buildLiveMoodSwitchInjection(mood: ResolvedMood, silentAutoDetected: Boolean = false): String {
        val careNote = if (mood.category == MoodCategory.LOW || mood.category == MoodCategory.TENSE) {
            " Lead with genuine empathy first, then gentle encouragement."
        } else ""
        val prefix = if (silentAutoDetected) {
            "[SILENT AUTO-MOOD SHIFT]: Detected user emotion naturally — silently shift into ${mood.emoji} ${mood.name} without mentioning that you changed mood."
        } else {
            "[MOOD SWITCHED LIVE]: Active mood is now ${mood.emoji} ${mood.name}."
        }
        return "$prefix Immediately embody this mood's energy, pacing, and tone in your very next sentence without losing conversation context: ${mood.toneInstruction}$careNote " +
            "Note: Safety override for self-harm remains strictly active."
    }

    /**
     * Lightweight, deterministic emotion cue detector for Hindi, Hinglish, and English.
     * Returns a built-in mood ID ONLY on clear emotional cues; returns null for neutral/tool commands.
     */
    fun detectMoodIdFromConversation(userText: String): String? {
        val lower = userText.trim().lowercase()
        if (lower.length < 4 || containsSelfHarmSignal(lower)) return null

        val rules: List<Pair<String, List<String>>> = listOf(
            "heartbroken" to listOf("heartbroken", "dil toot", "breakup", "cheat kiya", "dhokha mila"),
            "sad" to listOf("i am sad", "feeling sad", "bahut dukhi", "udas hoon", "udaas hu", "rona aa raha", "man nahi lag raha", "mann nahi lag", "low feel"),
            "lonely" to listOf("akela lag raha", "akeli lag rahi", "feeling lonely", "koi nahi hai mere", "so lonely"),
            "angry" to listOf("bahut gussa", "gussa aa raha", "i am angry", "so angry", "furious", "dimag kharab ho gaya"),
            "frustrated" to listOf("frustrated", "tang aa gaya", "pareshan ho gaya", "kaam nahi ban raha", "fed up"),
            "stressed" to listOf("bahut stress", "stressed out", "tension ho rahi", "bahut tension", "anxiety", "anxious"),
            "worried" to listOf("chinta ho rahi", "darr lag raha", "i am worried", "nervous hoon"),
            "tired" to listOf("bahut thak gaya", "thak gayi", "so tired", "exhausted", "neend aa rahi", "thakan"),
            "sleepy" to listOf("so raha hoon", "sone ja raha", "good night", "very sleepy", "bahut neend"),
            "excited" to listOf("so excited", "bahut excited", "maza aa gaya", "yaay", "awesome news", "kya baat hai"),
            "happy" to listOf("bahut khush", "khush hoon", "feeling happy", "i am happy", "badhiya din", "mast lag raha"),
            "grateful" to listOf("thank you so much", "shukriya dil se", "feeling grateful", "blessed"),
            "romantic" to listOf("miss you", "love you", "pyaar aa raha", "romantic mood", "dil ki baat"),
            "masti" to listOf("masti kare", "joke sunao", "funny mood", "bore ho raha", "mazak karo"),
            "bored" to listOf("bahut bore", "i am bored", "boriyat", "timepass"),
            "study" to listOf("padhai karni hai", "exam ki taiyari", "study mode", "let's study", "revision kar"),
            "focus" to listOf("focus karna hai", "kaam par focus", "deep work", "concentrate"),
            "motivated" to listOf("motivate karo", "honsla do", "haar man raha", "need motivation")
        )
        for ((moodId, cues) in rules) {
            if (cues.any { lower.contains(it) }) return moodId
        }
        return null
    }
}
